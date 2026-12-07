package afield.graphics.nile

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * One piece of SVG text from a decode, [seconds] after the decoder started.
 */
data class SvgChunk(val seconds: Double, val text: String)

/**
 * Baidu's Unlimited-SVG image-to-SVG model, run through `python -m fieldsvg` (see
 * `python/fieldsvg/README.md`) and read as it decodes: each [SvgChunk] goes to [SvgStream.feed], so
 * a box can redraw the picture element by element.
 *
 * ```
 * val s = SvgStream()
 * UnlimitedSvg.decode("photo.png") { c -> s.feed(c.text); lines(s.lines) }
 * ```
 *
 * The model's own environment conflicts with Field's Python, so it runs as a subprocess of
 * [python] (`FIELDSVG_PYTHON`, else `.venv-svg/bin/python`) with `python/` on its path. A decode
 * writes `[seconds, "text"]` JSON lines; [read] replays a saved one.
 */
object UnlimitedSvg {

    /** The interpreter with the model's pinned dependencies. */
    val python: String get() = System.getenv("FIELDSVG_PYTHON") ?: ".venv-svg/bin/python"

    /**
     * Decode [image], calling [onChunk] for each piece of SVG text as it arrives, on this thread.
     * Returns the decoder's stats (`load_s`, `first_token_s`, `seconds`, `tokens`, `device`) as JSON
     * text. [log], if given, receives every line the decoder printed, for replay with [read].
     */
    fun decode(
        image: String,
        maxTokens: Int = 30000,
        log: File? = null,
        onChunk: (SvgChunk) -> Unit,
    ): String {
        val pb = ProcessBuilder(python, "-m", "fieldsvg", File(image).absolutePath, maxTokens.toString())
        pb.environment()["PYTHONPATH"] = File("python").absolutePath
        pb.redirectError(ProcessBuilder.Redirect.DISCARD)
        val p = pb.start()
        var stats = "{}"
        val out = log?.bufferedWriter()
        try {
            p.inputStream.bufferedReader().forEachLine { line ->
                out?.apply { write(line); write("\n"); flush() }
                parse(line)?.let(onChunk) ?: run { if (line.startsWith("{")) stats = line }
            }
        } finally {
            out?.close()
        }
        val code = p.waitFor()
        check(code == 0) { "python -m fieldsvg exited $code" }
        return stats
    }

    /** The chunks of a saved decode, in order. */
    fun read(file: File): List<SvgChunk> = file.readLines().mapNotNull(::parse)

    /** The stats line of a saved decode, or `{}`. */
    fun stats(file: File): String = file.readLines().lastOrNull { it.startsWith("{") } ?: "{}"

    private fun parse(line: String): SvgChunk? {
        if (!line.startsWith("[")) return null
        val a = Json.parseToJsonElement(line) as? JsonArray ?: return null
        return SvgChunk(a[0].jsonPrimitive.double, a[1].jsonPrimitive.content)
    }
}
