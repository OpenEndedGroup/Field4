import afield.graphics.nile.*
import java.io.File

// Decode an image now. Needs the model's environment (python/fieldsvg/README.md): set
// FIELDSVG_PYTHON to its interpreter. About a minute to the first token, then 5-10 tokens/s.
val s = SvgStream()
// The decode blocks while it reads the model's output, so it runs on its own thread.
Thread {
    val log = File("build/unlimited_svg_live.jsonl")
    val stats =
        UnlimitedSvg.decode("public/docs/assets/unlimited_svg/baidu_input.png", log = log) { c ->
            if (s.feed(c.text).isNotEmpty()) {
                lines(s.lines, w = 640.0, h = 160.0, fitToSize = true)
                markdown("progress", "%d elements at %.0f s".format(s.elements, c.seconds))
            }
        }
    markdown("stats", "`$stats`")
}.start()
