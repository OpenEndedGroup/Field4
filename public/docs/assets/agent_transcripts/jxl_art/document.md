# Field Document: jxl_art

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 5 — Gaborish, EPF, XYB, CbYCr, HiddenChannel, Noise

<!-- field-box id="jxl_filters" index="0" -->

```edn [field-box id="jxl_filters" role="properties"]
{"id" "jxl_filters" "index" 0 "name" "5 — Gaborish, EPF, XYB, CbYCr, HiddenChannel, Noise" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "5 — Gaborish, EPF, XYB, CbYCr, HiddenChannel, Noise" "_tombstone" false "frame" #afield/rect [3600.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "jxl_filters_code_.kt" "lines" 32 "characters" 889 "sha256" "0facbcdb141b250cf95bbe79fbf1f706de329a8efc0ec45546955a2ab68add7b"}]}
```

```kotlin [field-property box="jxl_filters" name="code" path="jxl_filters_code_.kt"]
val pieces = with(JxlArtGallery) {
    listOf(
        rift,
        sunInTheSky,
        flagOfSeychelles,
        minimalism,
        brugesLace,
        theOrgan,
        merryJxlMas,
        relativelyInteresting,
        theRocket,
        corruptionOfOrder,
        howToTameThisThing,
    )
}

fun switches(p: JxlArtProgram): String {
    return listOfNotNull(
        "Gaborish".takeIf { p.gaborish },
        "EPF ${p.epf}".takeIf { p.epf > 0 },
        p.colorTransform.name.replace("YCbCr", "CbYCr").takeIf { p.colorTransform != JxlColorTransform.None },
        "${p.hiddenChannels} hidden".takeIf { p.hiddenChannels > 0 },
        "Noise".takeIf { p.noise != null },
    ).joinToString(", ")
}

showImgGrid(
    *pieces.map { "${switches(it.program())}, ${it.bytes} B" to it.render() }.toTypedArray(),
    columns = 4,
    cellSide = 220,
)
println(pieces.joinToString("\n"))
```

## 2. 3 — mutating a tree

<!-- field-box id="jxl_mutations" index="1" -->

```edn [field-box id="jxl_mutations" role="properties"]
{"id" "jxl_mutations" "index" 1 "name" "3 — mutating a tree" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 — mutating a tree" "_tombstone" false "frame" #afield/rect [1800.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "jxl_mutations_code_.kt" "lines" 42 "characters" 1539 "sha256" "4cbe173f8cde7f24c1b523f5e44982e5272a83ead4f92a1ed5cf667dd870107b"}]}
```

```kotlin [field-property box="jxl_mutations" name="code" path="jxl_mutations_code_.kt"]
import kotlin.random.Random

// "Stairs mutating", Jon Sneyers, 2025.
val parent =
    """
    Bitdepth 8
    RCT 13

    if W+N-NW > 255
      - W -259
      - AvgW+NW 1""".trimIndent()

fun mutate(tree: String, random: Random): String {
    val lines = tree.lines().toMutableList()
    // Only tests and leaves carry numbers worth changing; headers stay as they are.
    val numbered =
        lines.indices.filter { i ->
            val t = lines[i].trim()
            (t.startsWith("if ") || t.startsWith("- ")) && t.substringAfterLast(' ').toIntOrNull() != null
        }
    for (i in numbered.shuffled(random).take(2)) {
        val n = lines[i].trim().substringAfterLast(' ').toInt()
        val nudge = if (lines[i].trim().startsWith("- ")) random.nextInt(1, 3) else abs(n) / 4 + 1
        val sign = if (random.nextBoolean()) 1 else -1
        lines[i] = lines[i].substringBeforeLast(' ') + " " + (n + sign * nudge)
    }
    return lines.joinToString("\n")
}

// A child whose samples all clamp to one value (all black, say) is dead: draw seeds until eight live.
val children =
    generateSequence(1) { it + 1 }
        .map { seed -> mutate(parent, Random(seed)) }
        .filter { tree -> jxlArt(tree).let { it.max() - it.min() > 0.05f } }
        .take(8)
        .toList()
showImgGrid(
    *children.mapIndexed { i, tree -> "child ${i + 1}" to jxlArt(tree) }.toTypedArray(),
    columns = 4,
    cellSide = 220,
)
children.forEachIndexed { i, tree -> println("child ${i + 1}: " + tree.lines().drop(3).joinToString(" ")) }
```

## 3. 1 — JPEG XL art gallery

<!-- field-box id="jxl_gallery" index="2" -->

```edn [field-box id="jxl_gallery" role="properties"]
{"id" "jxl_gallery" "index" 2 "name" "1 — JPEG XL art gallery" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 — JPEG XL art gallery" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "jxl_gallery_code_.kt" "lines" 10 "characters" 282 "sha256" "65826e1b695d9fb9e59867ef500b62d49ce9dfd532447edd1250588ea4618bb6"}]}
```

```kotlin [field-property box="jxl_gallery" name="code" path="jxl_gallery_code_.kt"]
val pieces = JxlArtGallery.pieces.take(9)

showImgGrid(
    *pieces
        .map { "${it.title.substringBefore(" with ").substringBefore(" in the ")}, ${it.bytes} B" to it.render() }
        .toTypedArray(),
    columns = 3,
    cellSide = 260,
)
println(pieces.joinToString("\n"))
```

## 4. 2 — Rainbow Cubicles on sliders

<!-- field-box id="jxl_sliders" index="3" -->

```edn [field-box id="jxl_sliders" role="properties"]
{"id" "jxl_sliders" "index" 3 "name" "2 — Rainbow Cubicles on sliders" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 — Rainbow Cubicles on sliders" "_tombstone" false "frame" #afield/rect [1150.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "jxl_sliders_code_.kt" "lines" 49 "characters" 1201 "sha256" "ac1e019f2319c89350d7153849497dc9b4579d08cacd6b790ddc33b4c4329cb9"}]}
```

```kotlin [field-property box="jxl_sliders" name="code" path="jxl_sliders_code_.kt"]
var edge = 100.0
var fade = 3.0
var orangeTurn = 700.0
var greenTurn = 400.0

fun draw() {
    val tree =
        """
        Bitdepth 10
        RCT 6
        Width 512
        Height 512
        if c > 1
          if x > 0
            if x > ${greenTurn.toInt()}
              - W -2
              - W 3
            - Set -500
          if c > 0
            if x > 0
              if x > ${orangeTurn.toInt()}
                - W 1
                - W -2
              - Set 1000
            if N > ${edge.toInt()}
              - AvgN+NW -${fade.toInt()}
              - AvgW+N +800""".trimIndent()
    display("main", jxlArt(tree).toPngBytes())
}

draw()
controlGroup("Rainbow Cubicles") {
    slider("edge", min = -200.0, max = 600.0, step = 1.0, initialValue = edge) {
        edge = it
        draw()
    }
    slider("fade", min = 0.0, max = 20.0, step = 1.0, initialValue = fade) {
        fade = it
        draw()
    }
    slider("orange turn", min = 0.0, max = 512.0, step = 1.0, initialValue = orangeTurn) {
        orangeTurn = it
        draw()
    }
    slider("green turn", min = 0.0, max = 512.0, step = 1.0, initialValue = greenTurn) {
        greenTurn = it
        draw()
    }
}
```

## 5. 4 — Upsample, Squeeze, DeltaPalette, Spline

<!-- field-box id="jxl_switches" index="4" -->

```edn [field-box id="jxl_switches" role="properties"]
{"id" "jxl_switches" "index" 4 "name" "4 — Upsample, Squeeze, DeltaPalette, Spline" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 — Upsample, Squeeze, DeltaPalette, Spline" "_tombstone" false "frame" #afield/rect [2900.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "jxl_switches_code_.kt" "lines" 30 "characters" 818 "sha256" "cffd5343db6b0939a5e802cdd6d20a4aecdcb1f9d489af17c9f0a0ceb382773c"}]}
```

```kotlin [field-property box="jxl_switches" name="code" path="jxl_switches_code_.kt"]
val pieces = with(JxlArtGallery) {
    listOf(
        brachiosaurus,
        sierpinskiMeteorApocalypse,
        thunderboltsAndLightning,
        cyborgBrain,
        tablecloth,
        unexpectedMarbleAndGold,
        waterfallBrushes,
        peaceFlag,
        theSmilingFace,
    )
}

fun switches(p: JxlArtProgram): String {
    val f = p.frames.first()
    return listOfNotNull(
        "Upsample ${f.upsample}".takeIf { f.upsample > 1 },
        "Squeeze".takeIf { f.squeeze },
        "DeltaPalette".takeIf { f.deltaPalette },
        "${f.splines.size} splines".takeIf { f.splines.isNotEmpty() },
    ).joinToString(", ")
}

showImgGrid(
    *pieces.map { "${switches(it.program())}, ${it.bytes} B" to it.render() }.toTypedArray(),
    columns = 3,
    cellSide = 260,
)
println(pieces.joinToString("\n"))
```

