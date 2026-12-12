# Field Document: implicit_cloth_solvers

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. race

<!-- field-box id="cloth_race" index="0" -->

```edn [field-box id="cloth_race" role="properties"]
{"id" "cloth_race" "index" 0 "name" "race" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "race" "_tombstone" false "frame" #afield/rect [20.0 170.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "cloth_race_code_.kt" "lines" 18 "characters" 773 "sha256" "0ce08d1c2125af8bede08681c180741bb720830b886f4d0762d2414f978aee45"}]}
```

```kotlin [field-property box="cloth_race" name="code" path="cloth_race_code_.kt"]
import afield.simulation.physics.*

// One implicit step of a moving 16 x 16 sheet, solved from the same state both ways.
val curves = ClothSolverRace.race()
var residual = Chart(title = "one step: residual against time", xLabel = "seconds", yLabel = "|grad E|")
var gap = Chart(title = "one step: energy above the minimum against time", xLabel = "seconds", yLabel = "E - E*")
for (chart in [residual, gap]) {
    chart.xKind = ScaleKind.LOG
    chart.yKind = ScaleKind.LOG
}
for (c in curves) {
    // drop the starting point, which sits at zero seconds
    val t = c.seconds.drop(1)
    residual = residual.line(c.name, t, c.residual.drop(1))
    gap = gap.line(c.name, t, c.energyGap.drop(1).map { maxOf(it, 1e-16) })
}
display("residual", residual)
display("gap", gap)
```

## 2. drape

<!-- field-box id="cloth_drape" index="1" -->

```edn [field-box id="cloth_drape" role="properties"]
{"id" "cloth_drape" "index" 1 "name" "drape" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "drape" "_tombstone" false "frame" #afield/rect [20.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "cloth_drape_code_.kt" "lines" 55 "characters" 2096 "sha256" "c65cd913a3bdd2b2d30d74bd5d7684cfa2b5e7982548f093d14091f1d4764c9a"}]}
```

```kotlin [field-property box="cloth_drape" name="code" path="cloth_drape_code_.kt"]
import afield.graphics.render.color
import afield.simulation.physics.*

// a sheet lying flat, pinned at its two far corners, so it falls and swings
fun sheet(): ImplicitCloth {
    val cloth = ImplicitCloth.grid(14, 14, spacing = 0.08, stiffness = 800.0)
    for (i in 0 until cloth.n) {
        cloth.x[3 * i + 2] = -cloth.x[3 * i + 1]
        cloth.x[3 * i + 1] = 0.0
    }
    return cloth
}

val names = ["VBD", "Newton-CG"]
val tints = [vec(0.35, 0.75, 1.0, 1.0), vec(1.0, 0.6, 0.25, 1.0)]
var cloths = names.map { sheet() }
var budget = 4
var frame = 0

slider("iterations per step", min = 1.0, max = 30.0, step = 1.0, initialValue = 4.0) { budget = it.toInt() }

loop {
    // start again every 240 steps so the fall is seen again
    if (frame % 240 == 0) cloths = names.map { sheet() }
    frame++
    val picture = ArrayList<FLine>()
    val stats = ArrayList<String>()
    for ((k, cloth) in cloths.withIndex()) {
        val t0 = System.nanoTime()
        cloth.beginStep()
        repeat(budget) { if (k == 0) cloth.vbdIteration() else cloth.newtonIteration() }
        val residual = cloth.residual()
        cloth.endStep()
        val ms = (System.nanoTime() - t0) * 1e-6
        // seen from the front and a little from the side, the sheets side by side
        val f = FLine()
        for (s in 0 until cloth.springs.size / 2) {
            if (cloth.stiffness[s] < 100.0) continue
            val a = cloth.springs[2 * s]
            val b = cloth.springs[2 * s + 1]
            f.moveTo(k * 280 + 120 * (cloth.x[3 * a] + 0.5 * cloth.x[3 * a + 2]), -120 * cloth.x[3 * a + 1])
            f.lineTo(k * 280 + 120 * (cloth.x[3 * b] + 0.5 * cloth.x[3 * b + 2]), -120 * cloth.x[3 * b + 1])
        }
        f.color = tints[k]
        picture += f
        stats += "${names[k]}: |grad E| ${"%.1e".format(residual)}, ${ms.f1} ms"
    }
    lines(picture, channel = "drape", w = 560.0, h = 420.0)
    display(
        "stats",
        "<div style='font:13px monospace'>$budget iterations per step &nbsp; " +
            stats.joinToString(" &nbsp; ") +
            "</div>",
    )
}
```

