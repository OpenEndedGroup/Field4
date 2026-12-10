# Field Document: manchester_baby

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Altair hello world

<!-- field-box id="altair_hello" index="0" -->

```edn [field-box id="altair_hello" role="properties"]
{"id" "altair_hello" "index" 0 "name" "Altair hello world" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Altair hello world" "_tombstone" false "frame" #afield/rect [40.0 840.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "altair_hello_code_.kt" "lines" 22 "characters" 716 "sha256" "7af98c710dfa7c06329147397d32c4dc5e03eafce6e7915ded6ab8e1a7e3261d"}]}
```

```kotlin [field-property box="altair_hello" name="code" path="altair_hello_code_.kt"]
import afield.lang.emu.*

val source =
    """
            LXI H, msg
    next:   MOV A, M
            ORA A
            JZ done
    wait:   IN 0          ; 88-SIO status: bit 7 low when the terminal can take a byte
            ANI 80h
            JNZ wait
            MOV A, M
            OUT 1         ; 88-SIO data: one character to the terminal
            INX H
            JMP next
    done:   HLT
    msg:    DB "HELLO, WORLD", 13, 10, "THIS IS AN 8080 IN A FIELD BOX", 13, 10, 0
"""
val altair = I8080Machine(I8080.assemble(source))
println("halted after " + altair.run() + " instructions")
markdown("terminal", "~~~text\n" + altair.terminal.toString().replace("\r", "") + "~~~")
println(altair.dump(0, 64))
```

## 2. Baby countdown

<!-- field-box id="baby_countdown" index="1" -->

```edn [field-box id="baby_countdown" role="properties"]
{"id" "baby_countdown" "index" 1 "name" "Baby countdown" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Baby countdown" "_tombstone" false "frame" #afield/rect [40.0 200.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "baby_countdown_code_.kt" "lines" 19 "characters" 501 "sha256" "8973ed0ef1993eca7aebea5ff93ebfa7e9212863888f90b8f1c4f9ebe4992033"}]}
```

```kotlin [field-property box="baby_countdown" name="code" path="baby_countdown_code_.kt"]
import afield.lang.emu.*

val source =
    """
    01 LDN 20   ; A = -count
    02 STO 21
    03 LDN 21   ; A = count
    04 SUB 22   ; A = count - 1
    05 STO 20
    06 CMP      ; skip the jump once A < 0
    07 JMP 23   ; store[23] = 0, and CI is incremented first: back to line 1
    08 STP
    20 NUM 5
    22 NUM 1
    23 NUM 0
"""
val baby = SsemMachine(Ssem.assemble(source))
println("stopped after " + baby.run() + " steps; count = " + baby.store[20])
lines(baby.crt(), w = 340.0, h = 360.0)
```

## 3. Where store[28] came from

<!-- field-box id="baby_trace" index="2" -->

```edn [field-box id="baby_trace" role="properties"]
{"id" "baby_trace" "index" 2 "name" "Where store[28] came from" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Where store[28] came from" "_tombstone" false "frame" #afield/rect [40.0 680.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "baby_trace_code_.kt" "lines" 46 "characters" 883 "sha256" "52c5596a3841470a7942eb3b01f3304206b7da08a77fbd1ebc9f3d0c0947b2a1"}]}
```

```kotlin [field-property box="baby_trace" name="code" path="baby_trace_code_.kt"]
import afield.lang.emu.*

val source =
    """
    01 LDN 27   ; r = N
    02 STO 31
    03 LDN 31
    04 STO 29
    05 LDN 29   ; r = r - b, until r < 0
    06 STO 31
    07 LDN 31
    08 SUB 28
    09 STO 29
    10 CMP
    11 JMP 23
    12 LDN 29   ; A = -(r + b), the remainder negated
    13 SUB 28
    14 CMP
    15 STP      ; remainder 0: b divides N
    16 LDN 28   ; b = b - 1, start again
    17 STO 31
    18 LDN 31
    19 SUB 30
    20 STO 28
    21 JMP 22
    22 NUM 0
    23 NUM 4
    27 NUM 36
    28 NUM 35
    30 NUM 1
"""
val baby = SsemMachine(Ssem.assemble(source))
baby.run()
val w = baby.lastWriteTo(28)!!
println(
    "store[28] = " +
        baby.store[28] +
        ", written by the STO on line " +
        w.fromLine +
        " at step " +
        w.step +
        " (was " +
        w.old +
        ")",
)
lines(baby.crt(trace = w), w = 370.0, h = 360.0)
```

## 4. Baby running

<!-- field-box id="baby_running" index="3" -->

```edn [field-box id="baby_running" role="properties"]
{"id" "baby_running" "index" 3 "name" "Baby running" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Baby running" "_tombstone" false "frame" #afield/rect [40.0 520.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "baby_running_code_.kt" "lines" 40 "characters" 782 "sha256" "1411f8fc6b53127088d1bef0417a1405896553bd7ae00465c66cf63b1754ebf8"}]}
```

```kotlin [field-property box="baby_running" name="code" path="baby_running_code_.kt"]
import afield.lang.emu.*

val source =
    """
    01 LDN 27   ; r = N
    02 STO 31
    03 LDN 31
    04 STO 29
    05 LDN 29   ; r = r - b, until r < 0
    06 STO 31
    07 LDN 31
    08 SUB 28
    09 STO 29
    10 CMP
    11 JMP 23
    12 LDN 29   ; A = -(r + b), the remainder negated
    13 SUB 28
    14 CMP
    15 STP      ; remainder 0: b divides N
    16 LDN 28   ; b = b - 1, start again
    17 STO 31
    18 LDN 31
    19 SUB 30
    20 STO 28
    21 JMP 22
    22 NUM 0
    23 NUM 4
    27 NUM 36
    28 NUM 35
    30 NUM 1
"""
val baby = SsemMachine(Ssem.assemble(source))
println("running the highest-factor search for 36")
frames {
    while (!baby.stopped) {
        repeat(4) { baby.step() }
        lines(baby.crt(), w = 340.0, h = 360.0)
        delay(50)
    }
}
```

## 5. Highest factor of 2^18

<!-- field-box id="baby_factor" index="4" -->

```edn [field-box id="baby_factor" role="properties"]
{"id" "baby_factor" "index" 4 "name" "Highest factor of 2^18" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Highest factor of 2^18" "_tombstone" false "frame" #afield/rect [40.0 360.0 320.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "baby_factor_code_.kt" "lines" 38 "characters" 909 "sha256" "7c53df5979b60b9b5d055862e739f9a7d535dbc63e317009bdfe075dfc5ee5aa"}]}
```

```kotlin [field-property box="baby_factor" name="code" path="baby_factor_code_.kt"]
import afield.lang.emu.*

val source =
    """
    01 LDN 27   ; r = N
    02 STO 31
    03 LDN 31
    04 STO 29
    05 LDN 29   ; r = r - b, until r < 0
    06 STO 31
    07 LDN 31
    08 SUB 28
    09 STO 29
    10 CMP
    11 JMP 23
    12 LDN 29   ; A = -(r + b), the remainder negated
    13 SUB 28
    14 CMP
    15 STP      ; remainder 0: b divides N
    16 LDN 28   ; b = b - 1, start again
    17 STO 31
    18 LDN 31
    19 SUB 30
    20 STO 28
    21 JMP 22
    22 NUM 0
    23 NUM 4
    27 NUM 262144
    28 NUM 262143
    30 NUM 1
"""
val baby = SsemMachine(Ssem.assemble(source))
baby.run(10_000_000)
println("highest factor " + baby.store[28] + " after " + baby.steps + " instructions")
val w = baby.lastWriteTo(28)!!
println("store[28] last written by line " + w.fromLine + " at step " + w.step + ": " + w.old + " -> " + w.value)
println(baby.listing())
lines(baby.crt(), w = 340.0, h = 360.0)
```

