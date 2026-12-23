package afield.ai.tools

import com.fasterxml.jackson.annotation.JsonClassDescription
import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Base64

/**
 * The size of picture a model is sent, and the way back to the pixels that were left out.
 *
 * A window on a high-density display is over 4000 pixels wide, and so is a screenshot someone pastes. Every later
 * request of a conversation carries each picture in it, and so does OpenAI's compaction of the conversation. So no
 * picture goes to a model with a side over [ImageOriginals.MAX_SIDE], whether a person pasted it or a tool took it:
 * a larger one is reduced, its original is kept on this machine, and the text beside the picture gives the id with
 * which [CropImageRequest] shows any part of it at full resolution.
 *
 * Originals live in `~/.afield/logs/ai4_image_originals` (`AFIELD_AI4_IMAGE_ORIGINALS_PATH` or
 * `-Dafield.ai4.imageOriginals.path` to move it), named by content. The oldest are deleted once they pass
 * [ImageOriginals.MAX_BYTES], so a crop of an old picture can be refused.
 */
internal object ImageOriginals {
    const val MAX_SIDE = 2048
    const val MAX_BYTES = 2L shl 30

    /** The most bytes a picture is sent with: under 5 MB as base64, the smallest limit a provider sets for one. */
    const val MAX_SENT_BYTES = 3_500_000
    const val ID_PREFIX = "ai4full:"

    /** The original behind a reduced picture, with both sizes in pixels. */
    data class Source(val id: String, val width: Int, val height: Int, val shownWidth: Int, val shownHeight: Int) {
        /** What the model reads beside the reduced picture. */
        val note: String get() = "Shown at $shownWidth x $shownHeight, reduced from $width x $height. To see any part of it " +
            "at full resolution, call CropImageRequest with image = `$id`."
    }

    private val dir: File
        get() = (System.getProperty("afield.ai4.imageOriginals.path") ?: System.getenv("AFIELD_AI4_IMAGE_ORIGINALS_PATH"))
            ?.trim()?.takeIf { it.isNotEmpty() }?.let(::File)
            ?: File(System.getProperty("user.home"), ".afield/logs/ai4_image_originals")

    /**
     * [dataUrl] with no side over [MAX_SIDE], keeping the original of one that had to be reduced. A smaller picture over
     * [MAX_SENT_BYTES] is only encoded again. Anything else, a picture that cannot be decoded or a remote URL included,
     * comes back as it was.
     */
    fun fit(dataUrl: String): String = runCatching {
        val bytes = decode(dataUrl) ?: return dataUrl
        Image.makeFromEncoded(bytes).use { image ->
            val tooLarge = maxOf(image.width, image.height) > MAX_SIDE
            if (!tooLarge && bytes.size <= MAX_SENT_BYTES) return dataUrl
            val (encoded, w, h) = draw(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()))
            if (tooLarge) link(encoded, bytes, image.width, image.height, w, h)
            encoded
        }
    }.getOrDefault(dataUrl)

    /** Record that [reducedUrl] is a smaller copy of [original], so [sourceOf] can name it. */
    fun link(reducedUrl: String, original: ByteArray, width: Int, height: Int, shownWidth: Int, shownHeight: Int) {
        val folder = dir.apply { mkdirs() }
        val key = sha(original)
        val file = File(folder, "$key.img")
        if (file.isFile) file.setLastModified(System.currentTimeMillis()) else write(file, original)
        write(File(folder, "${sha(reducedUrl.toByteArray())}.link"), "$key $width $height $shownWidth $shownHeight".toByteArray())
        prune(folder, MAX_BYTES)
    }

    /** The original [dataUrl] was reduced from, while it is still kept. */
    fun sourceOf(dataUrl: String): Source? = runCatching {
        val fields = File(dir, "${sha(dataUrl.toByteArray())}.link").takeIf { it.isFile }?.readText()?.split(' ') ?: return null
        val sizes = fields.drop(1).map { it.toInt() }
        Source(ID_PREFIX + fields[0], sizes[0], sizes[1], sizes[2], sizes[3]).takeIf { File(dir, "${fields[0]}.img").isFile }
    }.getOrNull()

    fun crop(request: CropImageRequest): CropImageResult {
        val key = request.image.trim().removePrefix(ID_PREFIX)
        val file = File(dir, "$key.img").takeIf { key.matches(Regex("[0-9a-f]{24}")) && it.isFile }
            ?: return CropImageResult(false, "The original of '${request.image}' is not available: only an id given beside a reduced " +
                "picture works, and old originals are deleted. Capture it again, or ask the person to attach it again.")
        val inUnit = listOf(request.x, request.y, request.width, request.height).all { it in 0.0..1.0 }
        return Image.makeFromEncoded(file.readBytes()).use { image ->
            if (!inUnit || request.width == 0.0 || request.height == 0.0 || request.x >= 1.0 || request.y >= 1.0) {
                return CropImageResult(false, "x, y, width and height are fractions of the picture, 0 to 1, and width and height more than 0. " +
                    "The original is ${image.width} x ${image.height} pixels.")
            }
            val left = (request.x * image.width).toInt().coerceAtMost(image.width - 1)
            val top = (request.y * image.height).toInt().coerceAtMost(image.height - 1)
            val right = Math.ceil((request.x + request.width) * image.width).toInt().coerceIn(left + 1, image.width)
            val bottom = Math.ceil((request.y + request.height) * image.height).toInt().coerceIn(top + 1, image.height)
            file.setLastModified(System.currentTimeMillis())
            val (url, w, h) = draw(image, Rect.makeLTRB(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()))
            val scale = if (w == right - left && h == bottom - top) "at full resolution"
                else "reduced to $w x $h, because a picture is at most $MAX_SIDE pixels on a side; ask for a smaller part for every pixel"
            CropImageResult(true, "Pixels $left..$right across and $top..$bottom down of ${image.width} x ${image.height}, $scale.",
                left, top, right - left, bottom - top, request.note, url)
        }
    }

    /** The oldest files of [folder] go until the rest are within [maxBytes]. */
    internal fun prune(folder: File, maxBytes: Long) {
        val files = folder.listFiles { f -> f.extension == "img" || f.extension == "link" }.orEmpty().sortedByDescending { it.lastModified() }
        var total = 0L
        files.forEach { total += it.length(); if (total > maxBytes) it.delete() }
    }

    private data class Drawn(val dataUrl: String, val width: Int, val height: Int)

    /** The [part] of [image], no larger than [MAX_SIDE]: a JPEG, or a PNG where it has transparency to keep. */
    private fun draw(image: Image, part: Rect): Drawn {
        val scale = minOf(1.0, MAX_SIDE / maxOf(part.width, part.height).toDouble())
        val w = (part.width * scale).toInt().coerceAtLeast(1)
        val h = (part.height * scale).toInt().coerceAtLeast(1)
        return Surface.makeRasterN32Premul(w, h).use { surface ->
            surface.canvas.drawImageRect(image, part, Rect.makeWH(w.toFloat(), h.toFloat()),
                FilterMipmap(FilterMode.LINEAR, if (scale < 1.0) MipmapMode.LINEAR else MipmapMode.NONE), null, true)
            surface.makeImageSnapshot().use { drawn ->
                val opaque = Bitmap.makeFromImage(drawn).use { it.computeIsOpaque() }
                val format = if (opaque) EncodedImageFormat.JPEG else EncodedImageFormat.PNG
                val bytes = checkNotNull(drawn.encodeToData(format, 90)) { "could not encode the picture" }.use { it.bytes }
                Drawn("data:image/${if (opaque) "jpeg" else "png"};base64," + Base64.getEncoder().encodeToString(bytes), w, h)
            }
        }
    }

    private fun decode(dataUrl: String): ByteArray? {
        val comma = dataUrl.indexOf(',')
        if (!dataUrl.startsWith("data:image/") || comma < 0 || !dataUrl.substring(0, comma).endsWith(";base64")) return null
        return Base64.getMimeDecoder().decode(dataUrl.substring(comma + 1))
    }

    private fun write(target: File, bytes: ByteArray) {
        val tmp = File.createTempFile("image-", ".tmp", target.parentFile)
        try {
            tmp.writeBytes(bytes)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }

    private fun sha(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }.take(24)
}

/** The pictures [result] carries as a model is sent them: none too large, and a reduced one's caption saying how to see the rest. */
internal fun imagesForModel(result: Any?): List<ToolImage> =
    (result as? CarriesToolImages)?.toolImages.orEmpty().filter { it.dataUrl.isNotBlank() }.map { image ->
        val url = ImageOriginals.fit(image.dataUrl)
        val note = ImageOriginals.sourceOf(url)?.note
        image.copy(dataUrl = url, caption = listOfNotNull(image.caption.trim().ifEmpty { null }, note).joinToString(" "))
    }

/** What a request says about the pictures attached to it ([urls], already fitted) that were reduced; empty when none was. */
internal fun attachedImagesNote(urls: List<String>): String = urls.mapIndexedNotNull { i, url ->
    ImageOriginals.sourceOf(url)?.let { "Attached picture ${i + 1} of ${urls.size}: ${it.note}" }
}.joinToString("\n")

@JsonClassDescription(
    "Look at part of a picture at full resolution. A large picture, attached by the person or captured by a tool, reaches you " +
        "reduced, and the text beside it gives the id of its original (ai4full:…). Returns that part as a picture. Use it to read " +
        "small text or check fine detail; do not use it on a picture that was not reduced. Fails with success=false when the " +
        "original is no longer kept. e.g. the top right quarter: x = 0.5, y = 0, width = 0.5, height = 0.5."
)
@AgentToolMeta("render", effects = [ToolEffect.FILESYSTEM_READ])
data class CropImageRequest(
    @JsonPropertyDescription("The original's id, ai4full:…, from the text beside the reduced picture.")
    val image: String,
    @JsonPropertyDescription("Left edge of the part, as a fraction of the picture's width from its left, 0 to 1.")
    val x: Double,
    @JsonPropertyDescription("Top edge of the part, as a fraction of the picture's height from its top, 0 to 1.")
    val y: Double,
    @JsonPropertyDescription("Width of the part, as a fraction of the picture's width.")
    val width: Double,
    @JsonPropertyDescription("Height of the part, as a fraction of the picture's height.")
    val height: Double,
    @JsonPropertyDescription("What you are looking for. Travels with the picture as its caption.")
    val note: String = "",
)

/** The part of the original that [CropImageRequest] asked for, in the original's pixels. */
data class CropImageResult(
    val success: Boolean,
    val message: String,
    val left: Int = 0,
    val top: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    @get:JsonIgnore val note: String = "",
    @get:JsonIgnore val dataUrl: String = "",
) : CarriesToolImages {
    @get:JsonIgnore
    override val toolImages: List<ToolImage>
        get() = if (dataUrl.isBlank()) emptyList()
            else listOf(ToolImage(dataUrl, listOf("Detail", note.trim()).filter { it.isNotEmpty() }.joinToString(": ") + ". $message"))
}

internal fun registerImageTools(tools: ToolRegistry) {
    tools.register(CropImageRequest::class.java) { _, req -> ImageOriginals.crop(req) }
}
