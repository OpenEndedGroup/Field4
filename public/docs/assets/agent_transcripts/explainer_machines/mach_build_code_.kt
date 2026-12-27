import afield.geometry.kinematics.*

// Where the pivots are. Drag any of them: the bars are cut to fit, and the layers are worked out again.
var places =
    ["O" to vec(215, 265), "A" to vec(262, 225), "B" to vec(385, 130), "C" to vec(465, 265), "P" to vec(300, 85)]
        .toMap()

fun machine() = linkage {
    ground("O", places["O"]!!)
    ground("C", places["C"]!!)
    crank("A", about = "O", at = places["A"]!!)
    joint("B", "A", "C", at = places["B"]!!)
    pen("P", on = "A" to "B", at = places["P"]!!)
}

var m = machine()
var ink: TriMesh? = null
var built: LinkageAssembly? = null
var works = false
var shown = m.at(m.start)
var says = ""
var second = false
var turns = 0.0
var held = false

// The pen is a rod that reaches the board. When the plates cannot be stacked, the last machine stays, faded.
fun build() {
    m = machine()
    val frame = if (second) LinkageFrame.BOTH else LinkageFrame.BACK
    try {
        built = m.assemble(width = 16, thickness = 5, pens = true, frame = frame)
        ink = tubeMesh(m.trace("P").transform { vec(it.x, -it.y, 0) }, radius = 1.0, sides = 6, samples = 400)
        works = true
        says = "**${built!!.layers} layers**, the fewest there can be. ${m.lock ?: ""}"
    } catch (e: LinkageUnbuildable) {
        works = false
        says = e.message!!
    }
}

fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        turns = 0.0
        build()
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

controlGroup {
    checkbox("a second board in front", second) {
        second = it
        build()
    }
}
build()

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 5
    last = now
    val pose = m.at(m.angleAt(turns))
    lines(
        pose.drawing(width = 16.0),
        channel = "drawing",
        w = 420.0,
        h = 330.0,
        framing = LinesFraming.fixed(100.0, 30.0, 420.0, 330.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 14.0) },
        onDrag = ::drag,
    )
    built?.let { b ->
        if (works || shown.machine !== b.machine) shown = b.machine.at(b.machine.angleAt(turns))
        three(name = "built", channel = "built", width = 560, height = 420) {
            for (p in b.pieces) {
                val glass = p.name == "front board"
                mesh(
                    p.mesh,
                    id = p.name,
                    wireframe = false,
                    style = if (works) ThreePartStyle.of(p.color) else ThreePartStyle.muted(),
                    opacity = if (glass) 0.15 else 1.0,
                    transform = p.at(shown),
                )
            }
            // What the pen has drawn on the board.
            val pink = ThreePartStyle.of(vec(1.0, 0.1, 0.17, 1.0))
            mesh(ink!!, id = "ink", wireframe = false, style = if (works) pink else ThreePartStyle.muted())
            fitTo(vec(180, -300, 0), vec(480, -60, 20))
            camera(yaw = 28.0, pitch = 24.0)
            studio(ground = false, grid = false)
        }
    }
    markdown("stack", says)
}
