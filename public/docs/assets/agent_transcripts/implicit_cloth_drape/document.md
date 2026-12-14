# Field Document: implicit_cloth_drape

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. implicit drape

<!-- field-box id="cloth_implicit_drape" index="0" -->

```edn [field-box id="cloth_implicit_drape" role="properties"]
{"id" "cloth_implicit_drape" "index" 0 "name" "implicit drape" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "implicit drape" "_tombstone" false "frame" #afield/rect [20.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "cloth_implicit_drape_code_.kt" "lines" 133 "characters" 4683 "sha256" "359bd9d2e812b0d106c29318ee6375ba4f02772f6107b19bedc42eedf7a25fef"}]}
```

```kotlin [field-property box="cloth_implicit_drape" name="code" path="cloth_implicit_drape_code_.kt"]
import afield.simulation.physics.*

// A 20 x 20 sheet held flat above a ball, stepped by implicit Euler. The ball and the floor are
// ordinary SimdVerlet colliders; in the implicit solve they are energy terms the step minimises.
val n = 20
val s = 0.1f
val ball = SphereCollider(0f, 0.7f, 0f, radius = 0.5f).also { it.margin = 0.03f }
val floor = PlaneCollider(0f, 1f, 0f, offset = 0f).also { it.margin = 0.01f }

fun drop(): Cloth {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val c = sim.addCloth(
        width = n,
        height = n,
        spacing = s,
        position = { col, row -> vec(col * s - 0.95f, 1.6f, row * s - 0.95f) },
        pinned = { _, _ -> false },
    )
    c.useImplicit(ball, floor)
    return c
}

var cloth = drop()
var sweeps = 12
var frame = 0
// set by a hand's drag; the scripted lift below runs only until somebody drags
var handled = false
var handZ = 0f

slider("VBD sweeps per step", min = 1.0, max = 40.0, step = 1.0, initialValue = 12.0) { sweeps = it.toInt() }

// an oblique view: x to the right, y up, z receding up and to the right
fun sx(x: Double, z: Double) = x + 0.5 * z
fun sy(y: Double, z: Double) = -(y + 0.3 * z)

fun grabAt(px: Double, py: Double) {
    var best = -1 to -1
    var bestD = 0.15
    for (r in 0 until n) for (c in 0 until n) {
        val p = cloth.position(c, r)
        val d = Math.hypot(sx(p.x.toDouble(), p.z.toDouble()) - px, sy(p.y.toDouble(), p.z.toDouble()) - py)
        if (d < bestD) {
            bestD = d
            best = c to r
        }
    }
    if (best.first < 0) return
    val p = cloth.position(best.first, best.second)
    cloth.grabNearest(p.x, p.y, p.z)
    handZ = p.z
}

loop {
    // scripted: lift one corner up and away, let go, drop the sheet again
    if (!handled) {
        val t = frame % 420
        if (t == 0 && frame > 0) cloth = drop()
        if (t == 150) {
            val p = cloth.position(0, 0)
            cloth.grabNearest(p.x, p.y, p.z)
            handZ = p.z
        }
        if (t in 151 until 340) {
            val u = minOf(1.0, (t - 150) / 150.0)
            cloth.moveGrabbed((-0.95 - 0.2 * u).toFloat(), (0.3 + 1.9 * u).toFloat(), handZ)
        }
        if (t == 340) cloth.releaseGrabbed()
    }
    frame++
    val t0 = System.nanoTime()
    cloth.step(dt = 1f / 60f, damping = 1f, gravity = -9.8f, iterations = sweeps)
    val ms = (System.nanoTime() - t0) * 1e-6

    val picture = ArrayList<FLine>()
    val ground = FLine()
    for ((k, xz) in [-1.6 to -1.6, 1.6 to -1.6, 1.6 to 1.6, -1.6 to 1.6, -1.6 to -1.6].withIndex()) {
        if (k == 0) ground.moveTo(sx(xz.first, xz.second), sy(0.0, xz.second))
        else ground.lineTo(sx(xz.first, xz.second), sy(0.0, xz.second))
    }
    ground.color = vec(0.55, 0.55, 0.6, 1.0)
    picture += ground
    val disc = FLine()
    for (k in 0..64) {
        val a = 2 * PI * k / 64
        val x = sx(0.0, 0.0) + 0.5 * cos(a)
        val y = sy(0.7, 0.0) + 0.5 * sin(a)
        if (k == 0) disc.moveTo(x, y) else disc.lineTo(x, y)
    }
    disc.color = vec(1.0, 0.72, 0.28, 1.0)
    disc.thickness = 2.0
    picture += disc
    val sheet = FLine()
    for (r in 0 until n) for (c in 0 until n) {
        val p = cloth.position(c, r)
        val x = sx(p.x.toDouble(), p.z.toDouble())
        val y = sy(p.y.toDouble(), p.z.toDouble())
        if (c + 1 < n) {
            val q = cloth.position(c + 1, r)
            sheet.moveTo(x, y)
            sheet.lineTo(sx(q.x.toDouble(), q.z.toDouble()), sy(q.y.toDouble(), q.z.toDouble()))
        }
        if (r + 1 < n) {
            val q = cloth.position(c, r + 1)
            sheet.moveTo(x, y)
            sheet.lineTo(sx(q.x.toDouble(), q.z.toDouble()), sy(q.y.toDouble(), q.z.toDouble()))
        }
    }
    sheet.color = vec(0.35, 0.75, 1.0, 1.0)
    picture += sheet

    lines(
        picture,
        channel = "drape",
        w = 600.0,
        h = 372.0,
        framing = LinesFraming.Fixed(-2.5, -2.5, 5.0, 3.1),
        onDrag = { e ->
            handled = true
            when (e.phase) {
                LinesDragEvent.Phase.START -> grabAt(e.x, e.y)
                LinesDragEvent.Phase.MOVE ->
                    cloth.moveGrabbed((e.x - 0.5 * handZ).toFloat(), (-e.y - 0.3 * handZ).toFloat(), handZ)
                else -> cloth.releaseGrabbed()
            }
        },
    )
    val held = if (cloth.grabbedIndex >= 0) "holding a node" else "drag the sheet to pick it up"
    display(
        "stats",
        "<div style='font:13px monospace'>implicit Euler, $sweeps VBD sweeps per step, ${ms.f1} ms &nbsp; " +
            "contact energy ${cloth.implicit!!.contactEnergy.f2} &nbsp; $held</div>",
    )
}
```

