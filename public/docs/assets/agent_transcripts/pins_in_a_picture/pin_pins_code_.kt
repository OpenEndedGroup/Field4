import afield.geometry.conformal.*
import afield.graphics.closures.*
import afield.graphics.vulkan.util.*

// The painting is 544 across and 640 down. The window shows this much of the plane around it.
prop<Vector4f>(shown) = vec(-88, -80, 720, 800)
prop<ShaderMap>(bend)
prop(pinned) = listOf<Pair<Vec2, Vec2>>()
prop<MutableList<FLine>>(traced) = mutableListOf() // lines on the sheet, which "the drawing" fills and draws

// triangles over the painting, and a little way past its edge
val mesh = PlanarMesh.outline([-10.0, 554.0, 554.0, -10.0], [-10.0, -10.0, 650.0, 650.0], h = 16.0)

// where a pin goes into the painting, and where it is now
class Pin(val home: Vec2, var at: Vec2 = home)

// which corners of the triangles the pins hold, and where each of those goes
fun places(pins: List<Pin>) = pins.map { mesh.pin(it.home, it.at) }.reduce { a, b -> a + b }

var pins = [Pin(vec(60, 610)), Pin(vec(500, 610)), Pin(vec(300, 90))]
var sheet = PinnedMesh(mesh, places(pins).keys)
var last: MeshMap? = null

var nod = true
var rounds = 4.0
controlGroup("sheet") {
    checkbox("nod", initialValue = nod) { nod = it }
    slider("rounds", min = 1.0, max = 20.0, step = 1.0, initialValue = rounds) { rounds = it }
}

// Run once a frame. Shaders beneath this box get it from #include "maps/bend".
bend = mapHere("bend") {
    val seconds = renderer.frameCounter / 60.0
    if (nod) pins[2].at = pins[2].home + vec(95 * sin(seconds * 1.1), 34 * sin(seconds * 2.2))
    sheet.rigid(places(pins), rounds.i, from = last).also {
        last = it
        pinned = pins.map { p -> p.home to p.at }
    }
}

fun hold(next: List<Pin>) {
    sheet = PinnedMesh(mesh, places(next).keys)
    pins = next
}

// Drag a pin, or click to put one in. Right-click to take one out.
fun place(at: Vec2) = vec(shown.x + at.x * shown.z, shown.y + at.y * shown.w)
fun pinAt(p: Vec2) = pins.filter { it.at.distance(p) < 24 }.minByOrNull { it.at.distance(p) }
var held: Pin? = null
val mouse = MouseEvents(renderer)
mouse.onDown("left", "pins") { e: MouseEvent ->
    nod = false
    val p = place(e.uv)
    // a new pin goes into the painting where the painting is now
    held = pinAt(p) ?: bend.inverse(p)?.let { home -> Pin(home, p).also { hold(pins + it) } }
    DownResult.Keep
}
mouse.onDrag("left", "pins") { e ->
    held?.at = place(e.uv)
    true
}
mouse.onDown("right", "pins") { e: MouseEvent ->
    nod = false
    pinAt(place(e.uv))?.let { if (pins.size > 1) hold(pins - it) }
    DownResult.Keep
}

loop {
    if (renderer.frameCounter % 30 == 0L) markdown("bend", "$bend")
}
