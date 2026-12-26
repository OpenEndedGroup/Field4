"""Word times for a recording: the worker behind `hear(...)` in Kotlin.

Runs Cohere Transcribe 2 Nano (Apache-2.0, 450M parameters) through `transformers`. Field
(`afield.audio.synth.WordTimer`) starts it on first use and keeps it alive, so the model loads once.
The protocol is `whisper_worker.py`'s, one JSON object per line in each direction:

    -> {"id": 1, "pcm": "/tmp/clip.f32", "text": "'Twas brillig, and ...", "language": "en"}
    <- {"id": 1, "ok": true, "text": "...", "words": [{"text": "'Twas", "start": 8.64, "end": 8.91}, ...],
        "unaligned": [], "note": "", "millis": 412, "backend": "cohere-transcribe-2.0-nano (mps)"}

`pcm` is raw little-endian float32 mono at 16 kHz. With `text`, the words of that text are timed against
the recording and nothing is transcribed. Speech before the text begins or after it ends (a title, a
credit) is skipped. Without `text`, the model transcribes and times its own words.

On startup the worker prints `{"ready": true, ...}` or `{"ready": false, "error": ...}`. Install with
`uv sync --inexact --group hear`; the weights (912 MB) download on first use, at a pinned revision.
"""

from __future__ import annotations

import json
import os
import sys
import time
import unicodedata

MODEL = "CohereLabs/cohere-transcribe-2.0-nano"
REVISION = "d99838e261282b5198596c33d7a106ca66230ff0"
RATE = 16000

# Mean probability of the text's labels where they were placed: 0.55 or more for the right text over 34
# readings, 0.25 or less for a text nobody said (dev_docs/HEAR_WORD_TIMES.md).
WRONG_TEXT = 0.35

# Log-probability per frame of speech that is not in the text.
FREE = -2.0


def _emit(obj):
    sys.stdout.write(json.dumps(obj) + "\n")
    sys.stdout.flush()


class WordTimer:
    def __init__(self):
        try:
            import torch
            import torchaudio  # noqa: F401  (transformers aligns with it, and says so only when asked to)
            import transformers
            from transformers import AutoModelForSpeechSeq2Seq, AutoProcessor
        except Exception as e:
            raise RuntimeError(
                f"the packages for word times are not installed ({e}). "
                "Run `uv sync --inexact --group hear` in the venv Field uses."
            ) from e
        if tuple(int(n) for n in transformers.__version__.split(".")[:2]) < (5, 27):
            raise RuntimeError(
                f"transformers {transformers.__version__} is too old for {MODEL}; 5.27 or later is needed. "
                "Run `uv sync --inexact --group hear` in the venv Field uses."
            )
        transformers.utils.logging.disable_progress_bar()
        self.torch = torch
        self.device = "cuda" if torch.cuda.is_available() else "mps" if torch.backends.mps.is_available() else "cpu"
        self.processor = AutoProcessor.from_pretrained(MODEL, revision=REVISION)
        self.model = AutoModelForSpeechSeq2Seq.from_pretrained(MODEL, revision=REVISION, dtype=torch.float32)
        self.model.to(self.device).eval()
        self.backend = f"{MODEL.split('/')[1]} ({self.device})"

    def _inputs(self, audio, language):
        inputs = self.processor.apply_transcription_request(audio, language=language)
        return inputs.to(self.device, dtype=self.model.dtype)

    def _encode(self, audio, language):
        inputs = self._inputs(audio, language)
        with self.torch.inference_mode():
            encoded = self.model.model.encoder(
                inputs["input_features"], attention_mask=inputs["attention_mask"], output_hidden_states=True
            )
            logits = self.model.get_alignment_logits(encoded, inputs["input_features"], inputs["attention_mask"])
        return inputs, logits

    def transcribe(self, audio, language):
        inputs = self._inputs(audio, language)
        with self.torch.inference_mode():
            outputs = self.model.generate(**inputs, return_alignment_logits=True)
        rows = self.processor.decode(outputs.sequences, skip_special_tokens=True)
        timed = self.processor.align_word_timestamps(
            rows, outputs.alignment_logits, inputs["attention_mask"], language=language,
            audio_chunk_index=inputs["audio_chunk_index"],
        )
        return self._reply(timed[0], 0.0, "")

    def align(self, audio, text, language):
        inputs, logits = self._encode(audio, language)
        start, end, score = self._where(inputs, logits, text)
        if score < WRONG_TEXT:
            raise ValueError(
                f"the text does not match the recording (its words fit with probability {score:.2f}). "
                "Leave `text` out to see what was said."
            )
        note, offset = "", 0.0
        # Placed as it is, the first word can land in a spoken title and stretch to the second. Cut to where
        # the text is said, and time it there.
        if start > 0.5 or end < len(audio) / RATE - 0.5:
            offset = max(0.0, start - 0.5)
            stop = min(len(audio), int((end + 0.5) * RATE))
            audio = audio[int(offset * RATE):stop]
            inputs, logits = self._encode(audio, language)
            note = f"the text was found from {start:.1f} to {end:.1f} s"
        timed = self.processor.align_word_timestamps(
            text, logits, inputs["attention_mask"], language=language, audio_chunk_index=inputs["audio_chunk_index"]
        )
        return self._reply(timed, offset, note)

    def _where(self, inputs, logits, text):
        """Where the text is said, in seconds, and how well its labels fit there (0 to 1).

        CTC alignment with a free class before and after the text, which takes any speech at no cost."""
        from torchaudio.functional import forced_align, merge_tokens

        torch, p = self.torch, self.processor
        lengths = inputs["attention_mask"].sum(-1).tolist()
        tokenizer = p.alignment_tokenizer
        blank = tokenizer.convert_tokens_to_ids(p.word_start_token)
        rows = [
            logits.word_timestamp_logits[row, : -(-length // p.subsampling_factor)].detach().float().cpu()
            for row, length in enumerate(lengths)
        ]
        hop = p.feature_extractor.hop_length / p.feature_extractor.sampling_rate
        seconds, before = [], 0
        for row, length in zip(rows, lengths):
            seconds += [(before + k * p.subsampling_factor) * hop for k in range(len(row))]
            before += length
        frames = torch.cat(rows)
        labels = [
            label
            for word in text.split()
            for label in tokenizer.encode(unicodedata.normalize("NFKC", word).casefold(), add_special_tokens=False)
            if label != blank
        ]
        repeats = sum(a == b for a, b in zip(labels, labels[1:]))
        if not labels:
            raise ValueError("the text has no words")
        if len(frames) < len(labels) + repeats + 2:
            raise ValueError(f"the text is too long for {before * hop:.1f} s of speech")
        # Only this text's labels and the blank: the head tells those apart, but over its whole vocabulary
        # some classes outscore everything on every frame.
        classes, targets = torch.tensor([*labels, blank]).unique(return_inverse=True)
        free = len(classes)
        log_probs = torch.cat([frames[:, classes].log_softmax(-1), torch.full((len(frames), 1), FREE)], dim=1)
        path, scores = forced_align(log_probs[None], torch.tensor([[free, *targets[:-1].tolist(), free]]), blank=free - 1)
        spans = merge_tokens(path[0], scores[0], blank=free - 1)[1:-1]
        fit = sum(float(torch.exp(scores[0, s.start:s.end]).max()) for s in spans) / len(spans)
        return seconds[spans[0].start], seconds[spans[-1].end - 1] + p.subsampling_factor * hop, fit

    def _reply(self, timed, offset, note):
        if timed["alignment_error"]:
            note = "; ".join(n for n in (note, timed["alignment_error"]) if n)
        return {
            "text": timed["text"],
            "words": [
                {
                    "text": w["text"].strip(),
                    "start": round(w["timestamp"][0] + offset, 3),
                    "end": round(w["timestamp"][1] + offset, 3),
                }
                for w in timed["chunks"]
            ],
            "unaligned": timed["unaligned_words"],
            "note": note,
        }


def main():
    # Libraries print to stdout; the protocol owns it.
    global _emit
    out, sys.stdout = sys.stdout, sys.stderr

    def _emit(obj):
        out.write(json.dumps(obj) + "\n")
        out.flush()

    os.environ.setdefault("PYTORCH_ENABLE_MPS_FALLBACK", "1")
    os.environ.setdefault("HF_HUB_DISABLE_TELEMETRY", "1")
    try:
        import numpy as np

        timer = WordTimer()
    except Exception as e:
        _emit({"ready": False, "error": str(e)})
        return 1
    _emit({"ready": True, "backend": timer.backend, "model": MODEL, "note": ""})

    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        request_id = None
        try:
            request = json.loads(line)
            request_id = request.get("id")
            audio = np.fromfile(request["pcm"], dtype="<f4")
            text = (request.get("text") or "").strip()
            language = request.get("language") or "en"
            started = time.perf_counter()
            result = timer.align(audio, text, language) if text else timer.transcribe(audio, language)
            millis = int((time.perf_counter() - started) * 1000)
            _emit({"id": request_id, "ok": True, **result, "millis": millis, "backend": timer.backend})
        except Exception as e:
            _emit({"id": request_id, "ok": False, "error": str(e) or type(e).__name__})
    return 0


if __name__ == "__main__":
    sys.exit(main())
