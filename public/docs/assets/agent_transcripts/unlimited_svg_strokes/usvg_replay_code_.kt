import afield.graphics.nile.*
import java.io.File

// A real decode, replayed at 20x its recorded pace: each element appears when its tag closed.
val decode = UnlimitedSvg.read(File("public/docs/assets/unlimited_svg/baidu_decode.jsonl"))
val speed = 20.0
val s = SvgStream()
// Its own thread, sleeping between chunks, so the replay never holds up the runloop.
Thread {
    var t = 0.0
    for (c in decode) {
        Thread.sleep(((c.seconds - t) * 1000 / speed).toLong())
        t = c.seconds
        if (s.feed(c.text).isNotEmpty()) {
            lines(s.lines, w = 640.0, h = 160.0, fitToSize = true)
            markdown("progress", "%d elements at %.0f s".format(s.elements, t))
        }
    }
}.start()
