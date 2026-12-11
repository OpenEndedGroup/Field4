/*
Walk on Spheres on the GPU, with the boundary taken from the drawing layer.

Every pixel of a 640 x 640 float target runs random walks and adds them to what earlier frames found,
so the Laplace solution sharpens while you watch. Red holds the running sum, alpha the walk count;
`wos view` divides them.

The square's edges are FLines in this code: top held at +1, bottom at -1, sides at 0. The disks are
drawn: open the drawing layer (Alt+D) and every ellipse or stroke inside the frame this box draws
becomes boundary, red ones held at +1, blue ones at -1, any other colour at 0. Drag one, draw one,
delete one: the boundary is uploaded again and the sums start from zero. Running this box again puts
the two starting disks back where they began.
*/
import afield.simulation.pde.*
import afield.ui.notation.*
import org.lwjgl.vulkan.VK10.*

prop<PingPongRenderToTexture>(wosTarget) = PingPongRenderToTexture {
    width = 640
    height = 640
    format = VK_FORMAT_R32G32B32A32_SFLOAT
    clearFirst = false
    useDepth = false
}

// last frame's sums, read by this box's fragment shader as `sampler2D wosPrevious`
prop<HasImageView>(wosPrevious) = wosTarget.otherImageView
renderer.renderList += "wosTarget" to wosTarget

val module = moduleHere {
    +wosTarget
    // alpha holds the walk count, not coverage, so write it straight through
    blend = false
}
val mesh = Mesh()
module += "wosMesh" to mesh
wosTarget += "wos" to module

// How many walks each pixel gets per second; a GPU could do far more, but then the
// noise is gone before you see it. Set it to 0 to run as fast as the GPU allows.
var walksPerSecond = 40.0

// Restart from zero every this many seconds (0: never), and move the hot disk to its next
// place every this many seconds (0: leave it where it is drawn).
var restartEvery = 0.0
var moveEvery = 0.0

// The fixed walls of the square [-1, 1]², each held at one value.
val walls = [
    FLine().moveTo(-1, 1).lineTo(1, 1) to 1.0,
    FLine().moveTo(-1, -1).lineTo(1, -1) to -1.0,
    FLine().moveTo(-1, -1).lineTo(-1, 1) to 0.0,
    FLine().moveTo(1, -1).lineTo(1, 1) to 0.0,
]

// Where the square sits in the drawing layer, in world coordinates, beside this box.
val pad = Rect(frame.x + frame.w + 60, frame.y, 360.0, 360.0)
val space = notation.space(pad, x = -1.0..1.0, y = 1.0..-1.0)

// The frame, and the two starting disks unless something is already drawn inside it.
notation("wos frame") {
    rect(pad.x, pad.y, pad.w, pad.h, stroke = "#868e96")
}
fun drawnInside() = notation.marks.filter {
    val c = it.center
    it.kind != MarkType.RECTANGLE && c.x >= pad.x && c.x <= pad.x + pad.w && c.y >= pad.y && c.y <= pad.y + pad.h
}
if (drawnInside().isEmpty()) {
    notation("wos disks") {
        val hot = space.toWorld(0.35, -0.2)
        val cold = space.toWorld(-0.45, 0.4)
        ellipse(hot.x - 0.28 * 180, hot.y - 0.28 * 180, 0.56 * 180, 0.56 * 180, name = "hot", stroke = "#e03131")
        ellipse(cold.x - 0.15 * 180, cold.y - 0.15 * 180, 0.3 * 180, 0.3 * 180, name = "cold", stroke = "#1971c2")
    }
}

// red (+1), blue (-1) or anything else (0), from a mark's stroke colour
fun valueOf(stroke: String): Double {
    val hex = stroke.removePrefix("#")
    if (hex.length < 6) return 0.0
    val r = hex.substring(0, 2).toInt(16)
    val b = hex.substring(4, 6).toInt(16)
    return if (r > b + 40) 1.0 else if (b > r + 40) -1.0 else 0.0
}

// a drawn mark as an FLine in the square's coordinates, closed if it is a shape
fun inSquare(mark: Mark): FLine {
    val points = mark.toFLine().sampleByDistance(3f)
    val line = FLine()
    points.forEachIndexed { i, p ->
        val q = space.toSpace(vec(p.x.toDouble(), p.y.toDouble()))
        if (i == 0) line.moveTo(q.x, q.y) else line.lineTo(q.x, q.y)
    }
    if (mark.kind != MarkType.STROKE && points.isNotEmpty()) {
        val q = space.toSpace(vec(points[0].x.toDouble(), points[0].y.toDouble()))
        line.lineTo(q.x, q.y)
    }
    return line
}

var needsReset = true

// Write the walls and every drawn mark into the shader's `Boundary` buffer, and restart the sums.
fun upload() {
    val boundary = WosBoundary.pieces(walls + drawnInside().map { inSquare(it) to valueOf(it.stroke) })
    module.Boundary.mapAndWrite {
        add(minOf(boundary.size, 1024), 0, 0, 0)
        var n = 0
        boundary.forEachSegment { ax, ay, bx, by, va, vb ->
            if (n++ < 1024) add(ax, ay, bx, by, va, vb, 0, 0)
        }
    }
    needsReset = true
}
upload()

// a hand edit in the drawing layer: upload the new boundary
notation.onChange { upload() }

// Walks this frame: enough to keep up with walksPerSecond since the last reset.
var startedAt = 0L
var startNanos = 0L
var walksDone = 0L
var walksNow = 0
var lastFrame = -1L
mesh.state = {
    val f = renderer.frameCounter
    if (f != lastFrame) {
        lastFrame = f
        val now = System.nanoTime()
        if (restartEvery > 0 && now - startNanos > restartEvery * 1e9) needsReset = true
        if (needsReset) {
            needsReset = false
            startedAt = f
            startNanos = now
            walksDone = 0
        }
        val due = if (walksPerSecond <= 0) walksDone + 4 else 1 + ((now - startNanos) / 1e9 * walksPerSecond).toLong()
        walksNow = (due - walksDone).coerceIn(0, 8).toInt()
        walksDone += walksNow
    }
    vec(f - startedAt, walksNow, 0, 0)
}

// one triangle covering the target
mesh.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}

/*
This box is launched, not run once: the loop below runs every frame for as long as it is running.
Optionally move the hot disk around a circle through the drawing layer, which is the same path
a drag takes: edit the mark, then upload what is drawn.
*/
val stops = [vec(0.35, -0.2), vec(-0.35, -0.45), vec(0.05, 0.05), vec(0.45, 0.45)]
var stop = 0
var movedAt = System.nanoTime()
loop {
    if (moveEvery > 0 && System.nanoTime() - movedAt > moveEvery * 1e9) {
        movedAt = System.nanoTime()
        stop = (stop + 1) % stops.size
        // the first red mark inside the square
        val hot = drawnInside().firstOrNull { valueOf(it.stroke) > 0 }
        if (hot != null) {
            val at = space.toWorld(stops[stop].x.d, stops[stop].y.d)
            notation.edit(hot) {
                x = at.x.d - width / 2
                y = at.y.d - height / 2
            }
            upload()
            println("moved the hot disk to ${stops[stop]}")
        }
    }
}