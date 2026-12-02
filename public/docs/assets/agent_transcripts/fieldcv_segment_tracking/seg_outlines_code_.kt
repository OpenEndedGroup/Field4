val outlines = NumpyShared.lines("outlines")

var module = moduleHere {}
var m = Mesh()
module += m named "overlay"
renderer += module

val width = 0.004 // half the line's width, in NDC: about four pixels across a 1000-pixel window

fun segments(l: List<FLine>) = l.flatMap { it.nodes.zipWithNext() }

frames {
    while (frame()) {
        val segs = segments(outlines.lines()).map { it to vec(1.0, 0.85, 0.2, 1.0) }
        if (segs.isEmpty()) {
            // Empty detections must clear the previous frame's overlay.
            m.resize(0, 0)
            continue
        }
        // each segment is a thin quad, two triangles, since GPU lines are a single pixel wide
        m.set(4 * segs.size, 2 * segs.size) {
            for ((i, s) in segs.withIndex()) {
                val (ab, c) = s
                // image (u, v), v down, to Field's y-up NDC (2u - 1, 1 - 2v)
                val ax = 2 * ab.first.to.x - 1
                val ay = 1 - 2 * ab.first.to.y
                val bx = 2 * ab.second.to.x - 1
                val by = 1 - 2 * ab.second.to.y
                val len = maxOf(Math.hypot((bx - ax).toDouble(), (by - ay).toDouble()), 1e-6)
                val nx = -(by - ay) / len * width
                val ny = (bx - ax) / len * width
                pos.add(ax + nx, ay + ny, 0.1)
                pos.add(ax - nx, ay - ny, 0.1)
                pos.add(bx - nx, by - ny, 0.1)
                pos.add(bx + nx, by + ny, 0.1)
                4 { col.add(c.x, c.y, c.z, c.w) }
                tri.add(4 * i, 4 * i + 1, 4 * i + 2)
                tri.add(4 * i, 4 * i + 2, 4 * i + 3)
            }
        }
    }
}