# Field Document: paper_surfaces

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 - A twisted strip under sliders

<!-- field-box id="paper_twist" index="0" -->

```edn [field-box id="paper_twist" role="properties"]
{"id" "paper_twist" "index" 0 "name" "2 - A twisted strip under sliders" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - A twisted strip under sliders" "_tombstone" false "frame" #afield/rect [560.0 60.0 440.0 136.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "paper_twist_code_.kt" "lines" 46 "characters" 1345 "sha256" "36f5cdb9d52d265f893bb0165395fd74a55914dfe45512fc212136f6387dac89"}]}
```

```kotlin [field-property box="paper_twist" name="code" path="paper_twist_code_.kt"]
import afield.geometry.paper.PaperStrip

var lift = 40.0
var twist = 0.5
var sway = 40.0

fun redraw() {
    // the lower rail sways in the plane; the upper one rises by lift and its ends turn by ±twist
    val railA = fline {
        moveTo(vec(0, 0, 0))
        cubicTo(vec(70, sway, 0), vec(150, -sway, 0), vec(220, 0, 0))
    }
    val railB = fline {
        moveTo(vec(0, 60 * cos(twist), 60 * sin(twist)))
        cubicTo(
            vec(70, 60 + sway * 0.3, lift),
            vec(150, 60 - sway * 0.3, lift),
            vec(220, 60 * cos(twist), -60 * sin(twist)),
        )
    }

    val strip = PaperStrip.between(railA, railB, samples = 30)
    val pattern = strip.unfold()

    threeLines(strip.surfaceLines(), channel = "surface", height = 340)
    lines(*pattern.patternLines().toTypedArray(), channel = "pattern", w = 520.0, h = 260.0, fitToSize = true)
    markdown(
        "facts",
        "%d panels · paper %.0f in 3D, %.0f flat · bending %.3f"
            .format(strip.panels.size, strip.area(), pattern.area(), strip.bendingEnergy()),
    )
}

slider("lift", 0.0, 120.0, 1.0, lift, channel = "lift") {
    lift = it
    redraw()
}
slider("twist", -1.5, 1.5, 0.01, twist, channel = "twist") {
    twist = it
    redraw()
}
slider("sway", 0.0, 120.0, 1.0, sway, channel = "sway") {
    sway = it
    redraw()
}
redraw()
```

## 2. 3 - The cutting file

<!-- field-box id="paper_svg" index="1" -->

```edn [field-box id="paper_svg" role="properties"]
{"id" "paper_svg" "index" 1 "name" "3 - The cutting file" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - The cutting file" "_tombstone" false "frame" #afield/rect [1060.0 60.0 440.0 136.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "paper_svg_code_.kt" "lines" 9 "characters" 493 "sha256" "2faed80323a44ab39d43e8b430deb3f06e788be1f32438ea7f07f097e962f4a7"}]}
```

```kotlin [field-property box="paper_svg" name="code" path="paper_svg_code_.kt"]
import afield.geometry.paper.PaperStrip

// the cutting file for the lampshade: red outline to cut, blue rulings to score (dashed folds the other way)
val (bottom, top) = PaperStrip.coneRails(60.0, 25.0, 50.0, 1.5 * PI, 37)
val pattern = PaperStrip.between(bottom, top).unfold()
val svg = pattern.toSvg(unitsPerMm = 1.0)

display("svg", "<div style='background:white'>$svg</div>")
println("%.0f × %.0f mm, %d characters of SVG".format(pattern.size().first, pattern.size().second, svg.length))
```

## 3. 1 - A lampshade, rolled out

<!-- field-box id="paper_cone" index="2" -->

```edn [field-box id="paper_cone" role="properties"]
{"id" "paper_cone" "index" 2 "name" "1 - A lampshade, rolled out" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - A lampshade, rolled out" "_tombstone" false "frame" #afield/rect [60.0 60.0 440.0 136.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "paper_cone_code_.kt" "lines" 10 "characters" 544 "sha256" "762a30b2f9a0664a34ec24cd77e25d7dd0972c0c28a6a8a1708c9dbe18e859a1"}]}
```

```kotlin [field-property box="paper_cone" name="code" path="paper_cone_code_.kt"]
import afield.geometry.paper.PaperStrip

// a lampshade: radius 60 at the bottom, 25 at the top, 50 tall, three quarters of the way round
val (bottom, top) = PaperStrip.coneRails(60.0, 25.0, 50.0, 1.5 * PI, 37)
val shade = PaperStrip.between(bottom, top)
val pattern = shade.unfold()

threeLines(shade.surfaceLines(), channel = "shade", height = 320)
lines(*pattern.patternLines().toTypedArray(), channel = "pattern", w = 520.0, h = 300.0, fitToSize = true)
markdown("area", "paper: %.1f in 3D, %.1f flat".format(shade.area(), pattern.area()))
```

