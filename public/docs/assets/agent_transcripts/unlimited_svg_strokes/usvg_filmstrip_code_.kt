import afield.graphics.nile.*
import java.io.File

// The same decode cut into six frames, each the drawing as it stood at that moment.
val decode = UnlimitedSvg.read(File("public/docs/assets/unlimited_svg/baidu_decode.jsonl"))
val s = SvgStream()
val stops = [0.2, 0.35, 0.5, 0.65, 0.8, 1.0].map { (it * decode.size).toInt() }
val frames = ArrayList<FLine>()
var row = 0
for ((i, c) in decode.withIndex()) {
    s.feed(c.text)
    if (i + 1 in stops) {
        val dy = row * 200f
        for (l in s.lines) frames.add(l.transform { Vec3(it.x, it.y + dy, it.z) })
        row++
    }
}
println("${s.elements} elements, ${s.lines.size} FLines; filmstrip of $row frames")
lines(frames, w = 640.0, h = 760.0, fitToSize = true)
