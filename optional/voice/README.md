# Optional voice front end

Talk to an AI4 chat (or to the Pi coding agent) and hear it answer. The user guide is
[public/docs/voice.md](../../public/docs/voice.md); Field starts all of this from `/welcome#voice`.
Nothing here is installed or started by Field startup or by ordinary builds and tests.

| File | Runs on | Does |
| --- | --- | --- |
| `voice_helper.py` | the computer you sit at | owns the microphone, speakers and browser; stdlib Python plus sox |
| `field-voice.ts` | the machine running Field | follows one box's AI4 chat over Field's websocket and presents it to `voice.ts` |
| `voice.ts` | the same | the voice itself: turn-taking, transcription, cleanup, spoken replies and progress updates. Also loads as a Pi extension |

`field-voice.ts` needs Node 23.5 or newer (it runs TypeScript directly and uses `module.registerHooks`).
Speech-to-text (`gpt-transcribe`), the cleanup model (`gpt-6-luna`) and text-to-speech
(`gpt-4o-mini-tts`) are OpenAI's; Field passes the AI panel's OpenAI key as `OPENAI_API_KEY`.

## How it fits together

```
mic ─▶ voice_helper.py ─(HTTP, token)─▶ voice.ts ─▶ OpenAI: transcribe, clean up ─▶ field-voice.ts ─▶ ai-assist (dictated)
speakers ◀─ voice_helper.py ◀─ spoken reply / progress update ◀─ voice.ts ◀─ field-voice.ts ◀─ set-output ai-chat (streamed)
```

`field-voice.ts` attaches to Field's loopback HTTP port (`--port`, default 19092) like
`tools/field_backdoor.py`, opens the document with `agent-open-document`, and turns the streamed chat
transcript into the agent and tool events `voice.ts` expects from Pi: a new `<<you>>` block starts a
run, finished `<<progress>>` rows feed the progress updates, the last `<<ai>>` block is the reply, and a
question row becomes a spoken choice. `voice.ts` loads unchanged, so it can't drift from the Pi
version. Field has no message for stopping a running AI4 turn, so "stop" sends the turn a message
asking it to stop.

`VoiceFrontEnd.kt` supervises both processes for `/welcome` (settings in `~/.afield/voice.properties`)
and `voicePage.kt` serves the panel's `/api/voice-*` routes.

## The helper's platforms

macOS plays with `afplay` (pitch-kept speed) and records through CoreAudio, where `--mic builtin`
and `--mic airpods` pick the laptop's or a Bluetooth headset's microphone. Linux and Windows play
and record with sox (`play`, `tempo`, `-d`). A Linux sox without `libsox-fmt-mp3`, and Windows sox,
can't read mp3, so the helper says so in `/health` and `voice.ts` asks OpenAI for wav instead.
Windows has no SIGSTOP, so pausing a reply stops it and resuming starts it again from where it was.
Only macOS has been tried with real audio; Linux has been tried with the bridge and a remote helper.

## Running it by hand

```sh
python3 optional/voice/voice_helper.py --host 127.0.0.1          # prints a token
PI_VOICE_AUDIO=http://127.0.0.1:7788 PI_VOICE_TOKEN=... OPENAI_API_KEY=... \
  node optional/voice/field-voice.ts --listen --document myDocument
```

Keys in the terminal: space talks (or mic on/off when hands-free), `l` hands-free, `v` spoken replies,
`n` progress updates, `c` chimes, `r` repeat, `b` switch chat, `q` quit. `--box NAME` pins a chat;
`--scratch` attaches to a throwaway document with one empty box, for testing.

As a Pi extension, copy `voice.ts` to `~/.pi/agent/extensions/` and run `pi --voice` (or `--listen`).

## Settings

| var | default |
|---|---|
| `PI_VOICE_KEY` | `ctrl+space` (macOS may use this for switching input source: change one or the other) |
| `PI_VOICE_LUNA_MODEL` | `gpt-6-luna` |
| `PI_VOICE_STT_MODEL` | `gpt-transcribe` (push-to-talk) |
| `PI_VOICE_TURNS` | `local` (level-based, on your machine) or `server` (OpenAI streaming) |
| `PI_VOICE_END_SILENCE` | `1.1`. Seconds of quiet that end a turn (local) |
| `PI_VOICE_VAD_LEVEL` | `0.006`. Minimum speech level (local). Raise it if background noise counts as speech |
| `PI_VOICE_RT_MODEL` / `PI_VOICE_EAGERNESS` | `gpt-transcribe` / `medium` (server only) |
| `PI_VOICE_MIC` | `builtin` (the Mac's own mic), `airpods` (any Bluetooth mic), `default`, or a device name from System Settings → Sound |
| `PI_VOICE_SPEED` | playback speed for all speech, pitch kept: `1` (default), `1.5` = 50% faster |
| `PI_VOICE_IDLE_MINUTES` | `10`. Hands-free turns the mic off after this long without speech; `0` = never |
| `PI_VOICE_LANG` | `en`. The language you speak (ISO code), or `auto` to detect it. Transcripts with no letters in your language's script are dropped as noise (Latin-script languages only) |
| `PI_VOICE_TTS` | `openai`, `say` (macOS voices; pick one with `PI_VOICE_TTS_VOICE`, list them with `say -v ?`), or `none` |
| `PI_VOICE_TTS_MODEL` | `gpt-4o-mini-tts` |
| `PI_VOICE_TTS_VOICE` / `PI_VOICE_TTS_MOOD` | `marin` / warm and conversational, like a colleague talking you through it |
| `PI_VOICE_NARRATE` | `on` or `off`: progress updates while Pi works |
| `PI_VOICE_NARRATE_GAP` | `10`. Minimum seconds between updates |
| `PI_VOICE_ASIDE_VOICE` / `PI_VOICE_ASIDE_MOOD` | `cedar` / quiet and low-key, like someone murmuring while they work |
| `PI_VOICE_ASIDE_VOLUME` | `0.6`. Updates' volume relative to replies |
| `PI_VOICE_CHIMES` | `on` or `off` |
| `PI_VOICE_OPENER` | `open` (try `code -g` or `cursor -g` to jump to the line) |
| `PI_VOICE_WORDS` | your vocabulary file, one term per line (default `~/.config/pi-voice/words`) |
| `PI_VOICE_DEBUG` | path to a JSON log of every stage |

