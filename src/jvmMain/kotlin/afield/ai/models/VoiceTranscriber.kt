package afield.ai.models

import afield.ai.diagnostics.log
import afield.ai.agent.*
import afield.ai.conversation.*
import afield.ai.tools.*
import afield.animation.gesture.*
import afield.animation.interpolation.*
import afield.animation.keyframes.*
import afield.app.diagnostics.*
import afield.app.notifications.*
import afield.app.protocol.*
import afield.app.server.*
import afield.app.settings.*
import afield.audio.synth.*
import afield.data.table.*
import afield.document.context.*
import afield.document.graph.*
import afield.document.history.*
import afield.document.persistence.*
import afield.document.properties.*
import afield.document.workspace.*
import afield.graphics.color.*
import afield.graphics.paint.*
import afield.graphics.vulkan.*
import afield.math.functions.*
import afield.media.capture.*
import afield.media.stream.*
import afield.media.video.*
import afield.runtime.completion.*
import afield.runtime.execution.*
import afield.runtime.kotlin.*
import afield.runtime.lifecycle.*
import afield.tools.automation.*
import afield.tools.docs.*
import afield.ui.controls.*
import afield.ui.layout.*
import afield.ui.notation.*
import afield.ui.output.*
import afield.ui.output.templates.*
import afield.ui.slides.*
import afield.ui.visualization.*
import afield.app.diagnostics.logging.lprintln
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.util.Base64
import java.util.concurrent.Executors

/**
 * Local speech-to-text for AI4 push-to-talk.
 *
 * The browser records while the push-to-talk key is held and sends the clip as `ai-transcribe`;
 * this hands it to `python/fieldvoice/whisper_worker.py`, a Python process started on first use and
 * kept alive so the model loads once (`large-v3-turbo` on a GPU, `small.en` on a CPU). The worker
 * is an optional dependency (`uv sync --inexact --group voice`); without it the reply says how to
 * install it.
 *
 * The interpreter is `FIELD_VOICE_PYTHON` if set, otherwise the one Field's Python boxes resolved
 * (the same venv the `voice` group is installed into), otherwise the checkout's `.venv`
 * (`Scripts\python.exe` on Windows).
 *
 * One clip is transcribed at a time, on a dedicated thread: a second press queues behind the first.
 */

/** The push-to-talk transcriber: owns the Whisper worker process and the thread clips queue on. */
object VoiceTranscriber {
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "field-voice-transcriber").apply { isDaemon = true }
    }
    private var backend = ""

    /** Longest wait for the worker's ready line; the first start downloads the model (~1.6 GB). */
    internal var startupTimeoutMillis = PythonWorker.envMillis("FIELD_VOICE_STARTUP_TIMEOUT_MS", 15 * 60_000L)
    /** Longest wait for one clip's transcript before the worker is presumed hung and restarted. */
    internal var replyTimeoutMillis = PythonWorker.envMillis("FIELD_VOICE_TIMEOUT_MS", 60_000L)
    /** The worker command; tests substitute a fake worker. */
    internal var workerCommand: () -> List<String> = {
        listOf(PythonWorker.executable(), "-u", PythonWorker.script("whisper_worker.py").path)
    }
    internal var notifier: (String) -> Unit = { text -> runCatching { notify(text, "AI4 voice") } }

    private val worker = PythonWorker(
        unavailable = "Voice input unavailable",
        noun = "voice worker",
        restarts = "it will start again on the next press",
        command = { workerCommand() },
        startupMillis = { startupTimeoutMillis },
        replyMillis = { replyTimeoutMillis },
        starting = { notifier("Loading Whisper (the first use downloads the model)...") },
        ready = { hello, python ->
            backend = hello["backend"]?.jsonPrimitive?.content.orEmpty()
            val model = hello["model"]?.jsonPrimitive?.content.orEmpty()
            val note = hello["note"]?.jsonPrimitive?.content.orEmpty()
            lprintln("info,ai4", "Voice worker ready: $backend $model via $python")
            notifier("Voice input ready: $model, $backend" + if (note.isNotBlank()) ". $note" else "")
            if (note.isNotBlank()) lprintln("warning,ai4", "Voice worker: $note")
        },
    )

    /** Registers the `ai-transcribe` and `ai-transcribe-warm` handlers the browser's recorder calls. */
    fun install() {
        handlers["ai-transcribe"] = mutableSetOf({ message, reply ->
            val request = Json.decodeFromJsonElement<AiTranscribeRequest>(message.payload!!)
            executor.execute {
                val response = runCatching { transcribe(request) }.getOrElse {
                    lprintln("warning,ai4", "Voice transcription failed: ${it.message}")
                    AiTranscribeResponse(false, message = it.message ?: it.javaClass.simpleName)
                }
                reply(Message("ai-transcribe").payload(response))
            }
            Handled.yes
        })
        // Sent when push-to-talk is first pressed, so the model loads while you are still talking.
        handlers["ai-transcribe-warm"] = mutableSetOf({ _, reply ->
            executor.execute {
                val response = runCatching { worker.ensure(); AiTranscribeResponse(true, backend = backend) }
                    .getOrElse { AiTranscribeResponse(false, message = it.message ?: it.javaClass.simpleName) }
                reply(Message("ai-transcribe-warm").payload(response))
            }
            Handled.yes
        })
    }

    /** Stops the worker; the next request starts a fresh one. */
    internal fun forceRestart() = worker.stop()

    internal fun transcribe(request: AiTranscribeRequest): AiTranscribeResponse {
        worker.ensure()
        val clip = File.createTempFile("field-voice-", ".f32")
        try {
            clip.writeBytes(Base64.getDecoder().decode(request.pcm))
            val result = worker.ask(buildJsonObject {
                put("pcm", clip.path)
                put("sampleRate", request.sampleRate)
                put("prompt", request.vocabulary)
            })
            PythonWorker.failure(result)?.let {
                return AiTranscribeResponse(false, message = it.ifEmpty { "transcription failed" })
            }
            return AiTranscribeResponse(
                success = true,
                text = result["text"]?.jsonPrimitive?.content.orEmpty(),
                millis = result["millis"]?.jsonPrimitive?.intOrNull ?: 0,
                backend = backend
            )
        } finally {
            clip.delete()
        }
    }
}
