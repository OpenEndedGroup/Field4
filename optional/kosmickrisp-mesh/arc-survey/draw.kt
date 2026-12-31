// Reference: openendedgroup.com/field4/fline_examples/#a-tree-of-lines-arcs-and-quadratics
// In this box, 'task' makes the tree. 'mesh' draws its cuts. No CPU fit is uploaded.
import afield.graphics.render.MeshModulePointer
import afield.graphics.vulkan.Target
import afield.math.linalg.Vector4f
import kotlin.math.*

val raw = surveyData
val layers = surveyLayers
val targetWindow = window
val study = meshModuleHere {
    depthTest = false
    depthWrite = false
    ssboSizer = { raw.size * 4 }
    ssboResolver = { it }
}
check(study.current.valid)
study.Paths.mapAndWrite { put(raw) }
val work = MeshMesh(renderer, study)
work.x = layers
var tolerance = 1.5
var overstroke = 8.0
var quadraticCost = 1.35
var cap = 6.0
var view = 1
var source = true
var knots = true
var speed = 0.35
var clock = 0.58
var previous = System.nanoTime()

// Animate source positions only. A moving envelope relaxes the bends locally.
// The SSBO still contains just xyz and cumulative distance. No primitive tags.
val moving = raw.copyOf()
var bend = 1.0
var cycle = 0.0
var offset = 0.0
var rate = 0.08
var turnCamera = false
var lastView = -1
var lastPhase = -1.0
var lastBend = -1.0

fun deform(path: Int, dst: FloatArray, phase: Double, amount: Double) {
    val first = raw[4 * path].toInt()
    val count = raw[4 * path + 1].toInt()
    var length = 0.0
    for (i in 0 until count) {
        val j = (first + i) * 4
        val t = i.toDouble() / (count - 1)
        val u = 2 * PI * (t - phase)
        val w = (0.42 + 0.75 * cos(u)).coerceIn(0.0, 1.0)
        val envelope = w * w * (3 - 2 * w)
        val gain = 1.0 - amount * envelope
        val ripple = amount * (1.0 - envelope)
        dst[j + 1] = (raw[j + 1] * gain + 15 * ripple * sin(13 * t + 4 * PI * phase)).toFloat()
        dst[j + 2] = (raw[j + 2] * gain + 14 * ripple * cos(17 * t - 2 * PI * phase)).toFloat()
        if (i > 0) {
            val dx = dst[j] - dst[j - 4]
            val dy = dst[j + 1] - dst[j - 3]
            val dz = dst[j + 2] - dst[j - 2]
            length += sqrt((dx * dx + dy * dy + dz * dz).toDouble())
        }
        dst[j + 3] = length.toFloat()
    }
}

// Update before Field binds the frame's storage buffer. The task and every
// mesh child (including the grey source overlay) read the same positions.
val frameLock = Any()
var frameView = view
renderer.renderList.preTargets["arc input"] = Target { _, _ ->
    val now = System.nanoTime()
    val dt = ((now - previous) * 1e-9).coerceIn(0.0, 0.1)
    previous = now
    if (turnCamera) clock += speed * dt
    cycle = (cycle + rate * dt) % 1.0
    val phase = (offset + cycle) % 1.0
    val amount = bend
    frameView = view
    if (frameView != lastView || amount != lastBend || (amount > 0 && phase != lastPhase && frameView != 0)) {
        synchronized(frameLock) {
            if (frameView != lastView || amount == 0.0) raw.copyInto(moving)
            if (amount > 0 && frameView != 0) {
                val end = if (frameView == 1) 1 else layers + 1
                for (s in frameView..end) deform(s, moving, phase, amount)
            }
            study.Paths.mapAndWrite { put(moving) }
            lastPhase = phase
            lastBend = amount
            lastView = frameView
        }
    }
}
prop<() -> FloatArray>(surveySnapshot) = { synchronized(frameLock) { moving.copyOf() } }

work.fit = { Vector4f(tolerance.toFloat(), quadraticCost.toFloat(), cap.toInt().toFloat(), frameView.toFloat()) }
work.camera = {
    val h = targetWindow.height.coerceAtLeast(1).toFloat()
    val flags = (if (source) 1 else 0) + (if (knots) 2 else 0)
    Vector4f(clock.toFloat(), targetWindow.width / h, flags.toFloat(), 2f / h)
}
work.batch = { Vector4f((overstroke / 100.0).toFloat(), layers.toFloat(), raw.size / 4f, 0f) }
study += "paths" to work
renderer += "arc survey" to study
prop<MeshModulePointer>(surveyModule) = study
prop<() -> Vector4f>(surveySettings) = {
    Vector4f(tolerance.toFloat(), quadraticCost.toFloat(), cap.toInt().toFloat(), 0f)
}

controlGroup("Fit") {
    button("Four cuts", hoverText = "The reference stroke at depths 0, 2, 4 and 6.") { if (it) view = 0 }
    button("Spatial stroke", hoverText = "A deforming 3D stroke. Try depth 2 with Rotate camera off.") {
        if (it) view = 1
    }
    button("64 spatial strokes", hoverText = "A pleated ribbon. Knots are hidden here.") { if (it) view = 2 }
    slider(
        "Tolerance",
        min = 0.05,
        max = 8.0,
        initialValue = tolerance,
        hoverText = "Maximum distance error in source units. Try 1.5, then 6.0.",
    ) {
        tolerance = it
    }
    slider("Depth cap", min = 0.0, max = 6.0, step = 1.0, initialValue = cap) { cap = it }
    slider(
        "Quadratic cost",
        min = 0.6,
        max = 4.0,
        initialValue = quadraticCost,
        hoverText = "Multiplies the quadratic error in the competition with lines and circles.",
    ) {
        quadraticCost = it
    }
    slider(
        "Overstroke",
        min = 0.0,
        max = 50.0,
        step = 0.5,
        initialValue = overstroke,
        unit = "%",
        hoverText =
            "Continue the curve beyond each knot by this percentage of its parameter range. Zero stops exactly at the knots.",
    ) {
        overstroke = it
    }
    checkbox("Source", initialValue = source) { source = it }
    checkbox("Knots", initialValue = knots) { knots = it }
    slider(
        "Bend",
        min = 0.0,
        max = 1.0,
        initialValue = bend,
        hoverText = "Deform the spatial samples. Zero restores the original points. Four cuts stays fixed.",
    ) {
        bend = it
    }
    slider(
        "Bend rate",
        min = 0.0,
        max = 0.25,
        step = 0.005,
        initialValue = rate,
        hoverText = "Cycles per second. Set to zero to freeze the source.",
    ) {
        rate = it
    }
    slider(
        "Phase offset",
        min = 0.0,
        max = 1.0,
        step = 0.001,
        initialValue = offset,
        hoverText = "Scrub the stroke with Bend rate at zero.",
    ) {
        offset = it
    }
    checkbox("Rotate camera", initialValue = turnCamera) { turnCamera = it }
    slider("Turn", min = 0.0, max = 1.0, initialValue = speed, hoverText = "Spatial rotation in radians per second.") {
        speed = it
    }
}
displayOpen("Fit")
println("Depth 0 / 2 / 4 / 6 from the top. Mint lines, amber arcs, blue quadratics, grey input, white joins.")
