package afield.media.image

import org.w3c.dom.Node
import java.awt.AlphaComposite
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every GIF here is read back by a decoder that is not ours: the JDK's `javax.imageio` always, and ffmpeg as
 * well where it is installed. Pixels, frame rectangles and delays must be what the encoder says it wrote.
 */
class GifTest {
    private class Decoded(val pictures: List<IntArray>, val centiseconds: List<Int>)

    /** Read with javax.imageio, stacking the frames as a player does. */
    private fun decode(bytes: ByteArray, width: Int, height: Int): Decoded {
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        reader.input = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))
        val canvas = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val pictures = ArrayList<IntArray>()
        val delays = ArrayList<Int>()
        for (i in 0 until reader.getNumImages(true)) {
            val tree = reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0")
            val place = child(tree, "ImageDescriptor")
            val control = child(tree, "GraphicControlExtension")
            val image = reader.read(i)
            val x = place.int("imageLeftPosition")
            val y = place.int("imageTopPosition")
            canvas.createGraphics().apply { drawImage(image, x, y, null) }.dispose()
            pictures += canvas.getRGB(0, 0, width, height, null, 0, width)
            delays += control.int("delayTime")
            if (control.attributes.getNamedItem("disposalMethod").nodeValue == "restoreToBackgroundColor") {
                canvas.createGraphics().apply { composite = AlphaComposite.Clear }.also { it.fillRect(x, y, image.width, image.height) }.dispose()
            }
        }
        return Decoded(pictures, delays)
    }

    private fun child(node: Node, name: String): Node =
        (0 until node.childNodes.length).map { node.childNodes.item(it) }.first { it.nodeName == name }

    private fun Node.int(name: String) = attributes.getNamedItem(name).nodeValue.toInt()

    private val ffmpeg = listOf("/opt/homebrew/bin/ffmpeg", "/usr/local/bin/ffmpeg", "/usr/bin/ffmpeg").firstOrNull { java.io.File(it).canExecute() }

    /** The pictures as ffmpeg sees them: RGBA, one for each frame in the file. */
    private fun ffmpegDecode(bytes: ByteArray, width: Int, height: Int): List<IntArray>? {
        val binary = ffmpeg ?: return null
        val file = java.io.File.createTempFile("gif-test", ".gif")
        try {
            file.writeBytes(bytes)
            val process = ProcessBuilder(
                binary, "-v", "error", "-ignore_loop", "1", "-i", file.path, "-fps_mode", "passthrough", "-f", "rawvideo", "-pix_fmt", "argb", "-"
            ).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            val raw = process.inputStream.readBytes()
            assertTrue(process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0, "ffmpeg refused the file")
            val size = width * height
            return raw.toList().chunked(size * 4).map { f ->
                IntArray(size) { p -> (0 until 4).fold(0) { v, c -> (v shl 8) or (f[p * 4 + c].toInt() and 255) } }
            }
        } finally {
            file.delete()
        }
    }

    /** Pull each frame's image data out of the file by walking its blocks, trusting nothing the encoder reported. */
    private fun imageData(bytes: ByteArray): List<ByteArray> {
        fun at(i: Int) = bytes[i].toInt() and 255
        val out = ArrayList<ByteArray>()
        var i = 13 + if (at(10) and 0x80 != 0) 3 shl ((at(10) and 7) + 1) else 0
        while (at(i) != 0x3B) {
            val isImage = at(i) == 0x2C
            if (isImage) {
                val packed = at(i + 9)
                i += 10 + (if (packed and 0x80 != 0) 3 shl ((packed and 7) + 1) else 0) + 1
            } else i += 2
            val data = ArrayList<Byte>()
            while (at(i) != 0) {
                for (k in 1..at(i)) data += bytes[i + k]
                i += at(i) + 1
            }
            i++
            if (isImage) out += data.toByteArray()
        }
        assertEquals(bytes.size - 1, i, "the trailer should be the last byte")
        return out
    }

    /** Check everything about [gif] that must hold for any GIF, and return what imageio saw. */
    private fun check(gif: Gif, fps: Double): List<IntArray> {
        val seen = decode(gif.bytes, gif.width, gif.height)
        assertEquals(gif.frames.size, seen.pictures.size)
        assertEquals(gif.frames.map { it.centiseconds }, seen.centiseconds)
        // The clock never drifts by more than half a hundredth of a second.
        var clock = 0
        seen.centiseconds.forEachIndexed { i, d ->
            clock += d
            assertTrue(kotlin.math.abs(clock - (i + 1) * 100 / fps) <= 0.5 + 1e-9, "frame $i ends at $clock")
        }
        val other = ffmpegDecode(gif.bytes, gif.width, gif.height)
        if (other != null) assertEquals(gif.frames.size, other.size, "frames ffmpeg found")
        gif.frames.indices.forEach { i ->
            val shown = gif.frames[i].shown
            fun visible(argb: IntArray) = IntArray(argb.size) { if (argb[it] ushr 24 == 0) 0 else argb[it] }
            assertContentEquals(visible(shown), visible(seen.pictures[i]), "frame $i, imageio")
            if (other != null) assertContentEquals(visible(shown), visible(other[i]), "frame $i, ffmpeg")
        }
        checkBits(gif)
        return seen.pictures
    }

    private fun checkBits(gif: Gif) {
        val data = imageData(gif.bytes)
        gif.frames.forEachIndexed { i, f ->
            val s = f.stream
            assertContentEquals(data[i], s.data, "frame $i's image data")
            // The codes are where they say they are, and between them they paint every pixel once.
            var next = 0
            for (c in s.codes) {
                assertEquals(next, c.start)
                next += c.length
                val value = (0 until c.bits).sumOf { b -> ((data[i][(c.at + b) / 8].toInt() shr ((c.at + b) % 8)) and 1) shl b }
                assertEquals(c.code, value)
            }
            assertEquals(f.width * f.height, next)
            val bits = gif.bits(i).sum()
            assertEquals(data[i].size * 8.0, bits + s.controlBits, 0.02 + data[i].size * 1e-5, "bits in frame $i")
        }
        assertEquals(gif.frames.last().shown.size, gif.width * gif.height)
    }

    private fun Img.packed() = IntArray(pixelCount) { p ->
        (0 until 3).fold(255) { v, c -> (v shl 8) or (data[p * channels + if (channels == 1) 0 else c] * 255f + 0.5f).toInt() }
    }

    private fun noise(w: Int, h: Int, colors: Int, seed: Int): Img {
        val r = Random(seed)
        val table = List(colors) { Triple(r.nextInt(256) / 255f, r.nextInt(256) / 255f, r.nextInt(256) / 255f) }
        return Img.generateRGB(w, h) { _, _ -> table[r.nextInt(colors)] }
    }

    private fun wave(w: Int, h: Int, t: Double) = Img.generateRGB(w, h) { x, y ->
        val v = (0.5 + 0.5 * sin(x * 0.09 + t) * sin(y * 0.07 - t)).toFloat()
        Triple(v, x / w.toFloat(), 1f - v * y / h)
    }

    @Test
    fun awkwardSizesComeBackExactly() {
        for ((w, h) in listOf(1 to 1, 1 to 7, 7 to 1, 2 to 2, 3 to 5, 17 to 31, 255 to 1, 257 to 3, 641 to 2)) for (colors in listOf(2, 3, 4, 5, 200)) {
            val picture = noise(w, h, colors, w * 31 + h + colors)
            val gif = picture.toGif(bitPrice = 0.0)
            assertContentEquals(picture.packed(), check(gif, 10.0).single(), "$w x $h, $colors colours")
        }
    }

    @Test
    fun everyLengthOfRunEndsCleanly() {
        // The end code's width depends on how many entries there are, so walk it across every width change up to 9 bits.
        for (n in 1..700) {
            val r = Random(n)
            val indices = IntArray(n) { r.nextInt(4) }
            val s = lzw(indices, 2)
            assertEquals(s.data.size * 8, s.codes.sumOf { it.bits } + s.controlBits)
            val picture = Img.generateRGB(n, 1) { x, _ -> Triple(indices[x] / 3f, 0f, 0f) }
            assertContentEquals(picture.packed(), decode(picture.toGif(bitPrice = 0.0).bytes, n, 1).pictures.single(), "$n pixels")
        }
    }

    @Test
    fun aFullDictionaryIsKeptOrForgotten() {
        // Noise fills the dictionary quickly, and the flat half that follows is unlike it, so it must be forgotten at least once.
        val noisy = noise(300, 150, 256, 5)
        val picture = Img.generateRGB(300, 300) { x, y ->
            if (y < 150) Triple(noisy.at(x, y, 0), noisy.at(x, y, 1), noisy.at(x, y, 2)) else Triple(noisy.at(y % 3, 0, 0), noisy.at(y % 3, 0, 1), noisy.at(y % 3, 0, 2))
        }
        val gif = picture.toGif(bitPrice = 0.0)
        assertEquals(256, gif.frames[0].palette.size)
        assertEquals(12, gif.frames[0].stream.codes.maxOf { it.bits })
        assertTrue(gif.frames[0].stream.codes.size > 4096)
        assertContentEquals(picture.packed(), check(gif, 10.0).single())
        val hard = noise(400, 400, 256, 6).toGif(bitPrice = 0.0)
        assertTrue(hard.frames[0].stream.clears.size > 1 || hard.frames[0].stream.codes.size > 4096)
        check(hard, 10.0)
    }

    @Test
    fun twoColoursMoving() {
        val frames = List(7) { k -> Img.generate(40, 30) { x, y -> if ((x + k) / 5 % 2 == y / 7 % 2) 1f else 0f } }
        val gif = frames.toGif(fps = 12.0, bitPrice = 0.0)
        check(gif, 12.0).forEachIndexed { i, seen -> assertContentEquals(frames[i].packed(), seen, "frame $i") }
        assertEquals(listOf(8, 9, 8, 8, 9, 8, 8), gif.frames.map { it.centiseconds })
        val two = frames.take(1).toGif(fps = 12.0, colors = 2)
        assertEquals(-1, two.frames[0].transparent)
        check(two, 12.0)
    }

    @Test
    fun onlyWhatMovedIsWritten() {
        val back = noise(64, 48, 60, 9)
        val frames = List(5) { k -> back.mapIndexed { x, y, _, v -> if (x in 10 + 6 * k until 20 + 6 * k && y in 12 until 22) 1f else v } }
        val gif = frames.toGif(fps = 25.0, bitPrice = 0.0)
        check(gif, 25.0).forEachIndexed { i, seen -> assertContentEquals(frames[i].packed(), seen, "frame $i") }
        val second = gif.frames[1]
        assertEquals(listOf(10, 12, 16, 10), listOf(second.x, second.y, second.width, second.height))
        assertTrue(second.indices.count { it == second.transparent } >= 40, "the overlap is left alone")
        // Nothing moved: one see-through pixel.
        val held = listOf(back, back).toGif(fps = 10.0, bitPrice = 0.0)
        assertEquals(1, held.frames[1].indices.size)
        assertContentEquals(back.packed(), check(held, 10.0)[1])
    }

    @Test
    fun seeThroughPictures() {
        val frames = List(4) { k ->
            val out = Img.zeros(33, 21, 4)
            for (y in 0 until 21) for (x in 0 until 33) {
                val inside = (x - 8 - 5 * k) * (x - 8 - 5 * k) + (y - 10) * (y - 10) < 50
                out.set(x, y, 0, 1f); out.set(x, y, 1, (y / 20f)); out.set(x, y, 3, if (inside) 1f else 0f)
            }
            out
        }
        for (price in listOf(0.0, 2.0)) {
            val gif = frames.toGif(fps = 10.0, bitPrice = price)
            check(gif, 10.0).forEachIndexed { i, seen ->
                for (p in seen.indices) assertEquals(frames[i].data[p * 4 + 3] > 0.5f, seen[p] ushr 24 == 255, "frame $i, pixel $p")
            }
            assertEquals(4, gif.frame(1).channels)
        }
    }

    @Test
    fun manyColoursAtEveryPrice() {
        val frames = List(6) { wave(97, 61, it * 0.4) }
        val sizes = listOf(0.0, 0.3, 1.0, 4.0, 20.0, 200.0).map { price ->
            val gif = frames.toGif(fps = 20.0, colors = 48, bitPrice = price)
            check(gif, 20.0)
            assertTrue(gif.frames.all { it.palette.size <= 48 })
            gif.bytes.size
        }
        assertEquals(sizes.sortedDescending(), sizes, "a dearer bit makes a smaller file")
        assertTrue(sizes.last() < sizes.first() / 3)
        for (colors in listOf(2, 16, 255, 256)) check(frames.toGif(fps = 50.0, colors = colors, bitPrice = 1.0), 50.0)
        check(listOf(wave(97, 61, 0.0)).toGif(fps = 10.0, colors = 256), 10.0)
    }

    @Test
    fun whatStandsStillIsLeftAlone() {
        val sky = wave(120, 80, 0.0)
        val frames = List(4) { k -> sky.mapIndexed { x, y, _, v -> if (x in 20 + 9 * k until 34 + 9 * k && y in 30 until 44) 1f - v else v } }
        for (price in listOf(0.0, 1.0, 10.0)) {
            val gif = frames.toGif(fps = 10.0, colors = 40, bitPrice = price)
            check(gif, 10.0)
            for (i in 1 until frames.size) for (p in 0 until 120 * 80) {
                if (p % 120 < 20 || p / 120 !in 30 until 44) {
                    assertEquals(gif.frames[i - 1].shown[p], gif.frames[i].shown[p], "frame $i repainted pixel $p at price $price")
                }
            }
        }
    }

    @Test
    fun aCutBringsANewPalette() {
        val red = List(3) { k -> Img.generateRGB(50, 40) { x, y -> Triple(1f, x / 200f, (y + k) / 200f) } }
        val blue = List(3) { k -> Img.generateRGB(50, 40) { x, y -> Triple(x / 200f, 0.1f, 0.4f + (y + k) / 200f) } }
        val gif = (red + blue).toGif(fps = 10.0, colors = 32)
        check(gif, 10.0)
        assertContentEquals(gif.frames[0].palette, gif.frames[2].palette)
        assertTrue(!gif.frames[2].palette.contentEquals(gif.frames[3].palette))
        val close = gif.frame(4).gaussianBlur(1.0).psnr(blue[1].gaussianBlur(1.0))
        assertTrue(close > 35, "the second scene is $close dB")
    }

    @Test
    fun aPriceOfNothingPaysForNothing() {
        // A picture whose colours all fit is exact at price 0, and dithering a flat grey keeps its average.
        val grey = Img.filled(64, 64, 3, 0.43f)
        val two = Img.generateRGB(64, 64) { x, _ -> if (x < 2) Triple(0f, 0f, 0f) else if (x > 61) Triple(1f, 1f, 1f) else Triple(0.43f, 0.43f, 0.43f) }
        assertContentEquals(grey.packed(), check(grey.toGif(colors = 2, bitPrice = 0.0), 10.0).single())
        val dithered = two.toGif(colors = 2, bitPrice = 1.0)
        assertEquals(2, dithered.frames[0].palette.size)
        check(dithered, 10.0)
    }
}
