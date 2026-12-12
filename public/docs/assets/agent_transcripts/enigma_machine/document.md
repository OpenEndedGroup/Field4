# Field Document: enigma_machine

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. one rotor

<!-- field-box id="enigma_rotor" index="0" -->

```edn [field-box id="enigma_rotor" role="properties"]
{"id" "enigma_rotor" "index" 0 "name" "one rotor" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "one rotor" "_tombstone" false "frame" #afield/rect [40.0 360.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "enigma_rotor_code_.kt" "lines" 11 "characters" 337 "sha256" "376aeed1664c51366feb4ae73557ca3824484ec77d353db8b8413066b8f28739"}]}
```

```kotlin [field-property box="enigma_rotor" name="code" path="enigma_rotor_code_.kt"]
import afield.lang.emu.*

fun draw(position: Int) = lines(Enigma.rotorFigure("I", position = 'A' + position, key = 'A'), w = 720.0, h = 250.0)

controlGroup("Rotor I") {
    slider("position", min = 0.0, max = 25.0, step = 1.0, initialValue = 1.0, significantDigits = 0) {
        draw(it.toInt())
    }
}
displayOpen("Rotor I")
draw(1)
```

## 2. the double step

<!-- field-box id="enigma_stepping" index="1" -->

```edn [field-box id="enigma_stepping" role="properties"]
{"id" "enigma_stepping" "index" 1 "name" "the double step" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "the double step" "_tombstone" false "frame" #afield/rect [40.0 520.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "enigma_stepping_code_.kt" "lines" 4 "characters" 181 "sha256" "65004f3eca9e859698566f582b5d33493754da0c818c4eb8109d101ed899d2e7"}]}
```

```kotlin [field-property box="enigma_stepping" name="code" path="enigma_stepping_code_.kt"]
import afield.lang.emu.*

lines(Enigma.steppingFigure("ADU", presses = 6), w = 420.0, h = 260.0)
println("rotor positions before they repeat: " + Enigma.period(["I", "II", "III"]))
```

## 3. sliding a crib

<!-- field-box id="enigma_crib" index="2" -->

```edn [field-box id="enigma_crib" role="properties"]
{"id" "enigma_crib" "index" 2 "name" "sliding a crib" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "sliding a crib" "_tombstone" false "frame" #afield/rect [40.0 680.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "enigma_crib_code_.kt" "lines" 11 "characters" 511 "sha256" "1338c53873d1d8a0ebbdf466ab4c23782a7bb1e951f91199915ba836884e0363"}]}
```

```kotlin [field-property box="enigma_crib" name="code" path="enigma_crib_code_.kt"]
import afield.lang.emu.*

val plain = "KEINEBESONDERENEREIGNISSEWETTERBERICHT"
val cipher = Enigma.Machine(["I", "II", "III"], positions = "QEV").encipher(plain)
val crib = "WETTERBERICHT"

lines(Enigma.cribFigure(cipher, crib), w = 720.0, h = 500.0)

val survivors = Enigma.cribAlignments(cipher, crib).filter { it.possible }.map { it.offset }
println("offsets that survive: " + survivors)
for (offset in survivors) println("offset " + offset + ": start positions " + Enigma.searchStart(cipher, crib, offset))
```

## 4. typing a message

<!-- field-box id="enigma_typing" index="3" -->

```edn [field-box id="enigma_typing" role="properties"]
{"id" "enigma_typing" "index" 3 "name" "typing a message" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "typing a message" "_tombstone" false "frame" #afield/rect [40.0 200.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "enigma_typing_code_.kt" "lines" 27 "characters" 722 "sha256" "53dff377c050e5479ab06eed51dff4dd1e3e941e48b4ddcef9d4bf9a52e6ae3e"}]}
```

```kotlin [field-property box="enigma_typing" name="code" path="enigma_typing_code_.kt"]
import afield.lang.emu.*

val message = "WETTERBERICHT"
val machine = Enigma.Machine(["I", "II", "III"], positions = "ADU")
val presses = message.map { machine.press(it) }
println("cipher " + presses.map { it.lamp }.joinToString(""))

fun draw(n: Int) {
    val p = presses[n]
    println("press " + (n + 1) + ": windows " + p.before + " -> " + p.after + ", " + p.key + " lights " + p.lamp)
    lines(Enigma.pathFigure(p), w = 720.0, h = 520.0)
}

controlGroup("Typing") {
    slider(
        "key press",
        min = 0.0,
        max = (message.length - 1).toDouble(),
        step = 1.0,
        initialValue = 2.0,
        significantDigits = 0,
    ) {
        draw(it.toInt())
    }
}
displayOpen("Typing")
draw(2)
```

