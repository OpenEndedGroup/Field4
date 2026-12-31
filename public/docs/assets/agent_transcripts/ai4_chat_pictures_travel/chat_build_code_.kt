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
