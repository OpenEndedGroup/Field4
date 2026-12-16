# Field Document: intel_8087_logarithm

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. CORDIC rotation

<!-- field-box id="cordic_rotation" index="0" -->

```edn [field-box id="cordic_rotation" role="properties"]
{"id" "cordic_rotation" "index" 0 "name" "CORDIC rotation" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "CORDIC rotation" "_tombstone" false "frame" #afield/rect [40.0 680.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "cordic_rotation_code_.kt" "lines" 14 "characters" 521 "sha256" "0e69d7c4fca690d44a68deb07ed7a0a2731b3fa2bab4a9f7dc05ccece89acf7e"}]}
```

```kotlin [field-property box="cordic_rotation" name="code" path="cordic_rotation_code_.kt"]
import afield.lang.emu.*

val theta = 1.0

fun draw(shown: Int) = lines(Briggs8087.rotationDrawing(theta, shown = shown, stages = 24), w = 380.0, h = 380.0)

controlGroup("CORDIC rotation") {
    slider("stage", min = 0.0, max = 24.0, step = 1.0, initialValue = 6.0, significantDigits = 0) { draw(it.toInt()) }
}
displayOpen("CORDIC rotation")
draw(6)

val (s, c) = Briggs8087.sinCos(theta, stages = 50)
println("50 stages: sin " + s + " (error " + (s - sin(theta)) + "), cos " + c + " (error " + (c - cos(theta)) + ")")
```

## 2. pseudo-division staircase

<!-- field-box id="briggs_staircase" index="1" -->

```edn [field-box id="briggs_staircase" role="properties"]
{"id" "briggs_staircase" "index" 1 "name" "pseudo-division staircase" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "pseudo-division staircase" "_tombstone" false "frame" #afield/rect [40.0 200.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "briggs_staircase_code_.kt" "lines" 20 "characters" 666 "sha256" "19c2e800a69b3e49018f4afda311082d39f98994279c5fa2c1da94e752a7129d"}]}
```

```kotlin [field-property box="briggs_staircase" name="code" path="briggs_staircase_code_.kt"]
import afield.lang.emu.*

val x = 0.73
val run = Briggs8087.trace(x, stages = 16)

println("factors used, k = 1..16: " + run.factors)
println("table sum alone   " + run.cordicOnly + "   (remainder e = " + run.remainder + ")")
println("with correction   " + run.corrected)
println("kotlin ln         " + ln(x))
println("64-bit result     0x" + run.correctedFixed.toString(16))

fun draw(shown: Int) = lines(run.staircase(shown), w = 620.0, h = 380.0)

controlGroup("Pseudo-division") {
    slider("stages shown", min = 0.0, max = 16.0, step = 1.0, initialValue = 10.0, significantDigits = 0) {
        draw(it.toInt())
    }
}
displayOpen("Pseudo-division")
draw(10)
```

## 3. error with and without the rational step

<!-- field-box id="briggs_error" index="2" -->

```edn [field-box id="briggs_error" role="properties"]
{"id" "briggs_error" "index" 2 "name" "error with and without the rational step" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "error with and without the rational step" "_tombstone" false "frame" #afield/rect [40.0 520.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "briggs_error_code_.kt" "lines" 9 "characters" 382 "sha256" "dd19aca1bf9a7aa6c16c3fea66f1b026f24bcac45c47971907e311b4741d3692"}]}
```

```kotlin [field-property box="briggs_error" name="code" path="briggs_error_code_.kt"]
import afield.lang.emu.*

lines(Briggs8087.errorCurve(maxStages = 24, samples = 40), w = 620.0, h = 320.0)

for (stages in [4, 8, 16]) {
    val raw = Briggs8087.errorUlps(0.61, stages, correct = false)
    val corrected = Briggs8087.errorUlps(0.61, stages, correct = true)
    println("ln 0.61, $stages stages: sum alone off by $raw, corrected off by $corrected units of 2^-64")
}
```

## 4. the table

<!-- field-box id="briggs_table" index="3" -->

```edn [field-box id="briggs_table" role="properties"]
{"id" "briggs_table" "index" 3 "name" "the table" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "the table" "_tombstone" false "frame" #afield/rect [40.0 360.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "briggs_table_code_.kt" "lines" 10 "characters" 405 "sha256" "ef7a0531c855ba7f08c4f5a49ce8f02426f9014a6ddb7dc6f02334edf5d084ab"}]}
```

```kotlin [field-property box="briggs_table" name="code" path="briggs_table_code_.kt"]
import afield.lang.emu.*
import java.util.Locale

val rows =
    (1..16).joinToString("\n") { k ->
        val factor = 1.0 + Math.scalb(1.0, -k)
        val entry = Briggs8087.tableValue(k)
        "| $k | $factor | ${"%.20f".format(Locale.ROOT, entry)} | ${(entry / Math.scalb(1.0, -k)).f6} |"
    }
markdown("table", "| k | 1 + 2^-k | ln(1 + 2^-k) | ln(1 + 2^-k) / 2^-k |\n|---|---|---|---|\n" + rows)
```

