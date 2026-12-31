# Field Document: ai4_chat_pictures_travel

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 · read it back and prune (dry run) · run me

<!-- field-box id="chat_read" index="0" -->

```edn [field-box id="chat_read" role="properties"]
{"id" "chat_read" "index" 0 "name" "2 · read it back and prune (dry run) · run me" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 · read it back and prune (dry run) · run me" "_tombstone" false "frame" #afield/rect [80.0 300.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "chat_read_code_.kt" "lines" 27 "characters" 1141 "sha256" "57c67674875bb5e8992cd83328c6bba1b25cf6e456bdc10129d8f5b3388a38ae"}]}
```

```kotlin [field-property box="chat_read" name="code" path="chat_read_code_.kt"]
import afield.ai.conversation.pruneAiPictures
import java.io.File
import java.util.Base64

val dir = File(inside.filename)
val chat = inside.boxes.values.first { it.name == "Painter chat" }
val file = File(dir, "${chat.id}_ai4_chat_history_.md")
val text = file.readText()
val links = Regex("""!\[[^\]]*]\((ai4_blobs/[^)]+)\)""").findAll(text).map { it.groupValues[1] }.toList()
println("open this in any Markdown viewer: ${file.path} (${file.length()} bytes)")
println(
    "pictures linked: ${links.size}, each a relative link; all resolve from the document folder: ${links.all { File(dir, it).isFile }}",
)
println("inline pictures left in the file: ${Regex("data:image").findAll(text).count()}")
val pruned = chat.pruneAiPictures()
println("pruneAiPictures() dry run: $pruned")
println("would remove: ${pruned?.removed?.joinToString { it.name }}")
display(
    "main",
    "<div style='display:flex;gap:6px'>" +
        links.joinToString("") {
            "<img width=120 src='data:image/png;base64," +
                Base64.getEncoder().encodeToString(File(dir, it).readBytes()) +
                "'>"
        } +
        "</div>",
)
```

## 2. 1 · build the chat · run me

<!-- field-box id="chat_build" index="1" -->

```edn [field-box id="chat_build" role="properties"]
{"id" "chat_build" "index" 1 "name" "1 · build the chat · run me" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 · build the chat · run me" "_tombstone" false "frame" #afield/rect [80.0 160.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "chat_build_code_.kt" "lines" 53 "characters" 2066 "sha256" "4fbe00c9a65dccef463208a197cce14a8ed51dce2dbd662dcb4aac76f290c603"}]}
```

```kotlin [field-property box="chat_build" name="code" path="chat_build_code_.kt"]
import afield.ai.conversation.AiBoxConversation
import afield.document.persistence.SavingContext
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

fun picture(n: Int): String {
    val image = BufferedImage(160, 120, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.paint = GradientPaint(
        0f,
        0f,
        Color.getHSBColor(n / 6f, 0.5f, 0.95f),
        160f,
        120f,
        Color.getHSBColor(n / 6f + 0.15f, 0.7f, 0.45f),
    )
    g.fillRect(0, 0, 160, 120)
    g.dispose()
    val bytes = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    return "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)
}

val chat = inside.boxes.values.first { it.name == "Painter chat" }
val transcript = buildString {
    append("<<you>>\nPaint a harbour at dusk, looking at the canvas as you go.\n")
    for (n in 1..6) {
        append("<<ai>>\n_Output of box 'Easel' (main), stage $n of 6_\n\n![tool image](${picture(n)})\n")
    }
    append("<<ai>>\nHung it as 'Harbour at dusk'.\n")
}
AiBoxConversation.write(chat, transcript)

// Autosave would write the chat's file within seconds; save now so box 2 can read it at once.
val saved = CountDownLatch(1)
SavingContext().save(inside.filename, inside.boxes.values.toSet(), onComplete = { saved.countDown() })
saved.await(20, TimeUnit.SECONDS)

// Two blobs nothing names, two days old: what pruning is for.
val blobs = File(inside.filename, "ai4_blobs").apply { mkdirs() }
for (name in listOf("deadbeefdeadbeef.png", "feedfacefeedface.png")) {
    File(blobs, name).apply {
        writeBytes(ByteArray(40_000))
        setLastModified(System.currentTimeMillis() - 2 * 24 * 3600_000L)
    }
}
println("chat written: ${transcript.length} characters, 6 pictures inline; two stray blobs left in ${blobs.path}")
```

## 3. Painter chat

<!-- field-box id="painter_chat" index="2" -->

### Narrative

From `code`

The chat lives on this box; box 1 writes it.

```edn [field-box id="painter_chat" role="properties"]
{"id" "painter_chat" "index" 2 "name" "Painter chat" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Painter chat" "_tombstone" false "frame" #afield/rect [80.0 60.0 300.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "painter_chat_code_.kt" "lines" 1 "characters" 48 "sha256" "8a6897ed4e1a066d007c4db954f354eec7871f9c313cbf7fb55b5b503984a989"}]}
```

```kotlin [field-property box="painter_chat" name="code" path="painter_chat_code_.kt"]
// The chat lives on this box; box 1 writes it.
```

