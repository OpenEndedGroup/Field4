# Field Document: unlimited_svg_strokes

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. live decode

<!-- field-box id="usvg_live" index="0" -->

```edn [field-box id="usvg_live" role="properties"]
{"id" "usvg_live" "index" 0 "name" "live decode" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "live decode" "_tombstone" false "frame" #afield/rect [1480.0 40.0 260.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "usvg_live_code_.kt" "lines" 18 "characters" 792 "sha256" "ee10a247faf25c06fdacd967ffa1cd128dc138a3a1a9d3e8b6763f2a7a4c958e"}]}
```

```kotlin [field-property box="usvg_live" name="code" path="usvg_live_code_.kt"]
import afield.graphics.nile.*
import java.io.File

// Decode an image now. Needs the model's environment (python/fieldsvg/README.md): set
// FIELDSVG_PYTHON to its interpreter. About a minute to the first token, then 5-10 tokens/s.
val s = SvgStream()
// The decode blocks while it reads the model's output, so it runs on its own thread.
Thread {
    val log = File("build/unlimited_svg_live.jsonl")
    val stats =
        UnlimitedSvg.decode("public/docs/assets/unlimited_svg/baidu_input.png", log = log) { c ->
            if (s.feed(c.text).isNotEmpty()) {
                lines(s.lines, w = 640.0, h = 160.0, fitToSize = true)
                markdown("progress", "%d elements at %.0f s".format(s.elements, c.seconds))
            }
        }
    markdown("stats", "`$stats`")
}.start()
```

## 2. decode replay

<!-- field-box id="usvg_replay" index="1" -->

```edn [field-box id="usvg_replay" role="properties"]
{"id" "usvg_replay" "index" 1 "name" "decode replay" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "decode replay" "_tombstone" false "frame" #afield/rect [40.0 40.0 260.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "usvg_replay_code_.kt" "lines" 19 "characters" 712 "sha256" "5b25f22ef4e114b0632061cac087059bbd0a2a60d784cf3ad2377aa3d84178e8"}]}
```

```kotlin [field-property box="usvg_replay" name="code" path="usvg_replay_code_.kt"]
import afield.graphics.nile.*
import java.io.File

// A real decode, replayed at 20x its recorded pace: each element appears when its tag closed.
val decode = UnlimitedSvg.read(File("public/docs/assets/unlimited_svg/baidu_decode.jsonl"))
val speed = 20.0
val s = SvgStream()
// Its own thread, sleeping between chunks, so the replay never holds up the runloop.
Thread {
    var t = 0.0
    for (c in decode) {
        Thread.sleep(((c.seconds - t) * 1000 / speed).toLong())
        t = c.seconds
        if (s.feed(c.text).isNotEmpty()) {
            lines(s.lines, w = 640.0, h = 160.0, fitToSize = true)
            markdown("progress", "%d elements at %.0f s".format(s.elements, t))
        }
    }
}.start()
```

## 3. stroke order

<!-- field-box id="usvg_filmstrip" index="2" -->

```edn [field-box id="usvg_filmstrip" role="properties"]
{"id" "usvg_filmstrip" "index" 2 "name" "stroke order" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "stroke order" "_tombstone" false "frame" #afield/rect [760.0 40.0 260.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "usvg_filmstrip_code_.kt" "lines" 19 "characters" 725 "sha256" "fdb9db0b9f10cfffbcdc435e3059de027640f5baa46bbe7f1b199dddec07d6a4"}]}
```

```kotlin [field-property box="usvg_filmstrip" name="code" path="usvg_filmstrip_code_.kt"]
import afield.graphics.nile.*
import java.io.File

// The same decode cut into six frames, each the drawing as it stood at that moment.
val decode = UnlimitedSvg.read(File("public/docs/assets/unlimited_svg/baidu_decode.jsonl"))
val s = SvgStream()
val stops = [0.2, 0.35, 0.5, 0.65, 0.8, 1.0].map { (it * decode.size).toInt() }
val frames = ArrayList<FLine>()
var row = 0
for ((i, c) in decode.withIndex()) {
    s.feed(c.text)
    if (i + 1 in stops) {
        val dy = row * 200f
        for (l in s.lines) frames.add(l.transform { Vec3(it.x, it.y + dy, it.z) })
        row++
    }
}
println("${s.elements} elements, ${s.lines.size} FLines; filmstrip of $row frames")
lines(frames, w = 640.0, h = 760.0, fitToSize = true)
```

