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
