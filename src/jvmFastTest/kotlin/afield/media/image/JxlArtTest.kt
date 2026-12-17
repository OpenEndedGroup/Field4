package afield.media.image

import java.security.MessageDigest
import kotlin.math.abs
import kotlin.test.*

/**
 * The `jxl_from_tree` interpreter against libjxl. Each gallery fixture is a [JxlArtGallery] piece;
 * its digest is the SHA-256 of the samples `djxl` 0.12.0
 * decodes from the `.jxl` that `jxl_from_tree` 0.12.0 encodes from the same text (display order,
 * interleaved, each sample as a big-endian 16-bit integer). A match means the interpreter reproduces
 * the real decoder bit for bit.
 */
class JxlArtTest {

    private fun digest(p: JxlArtProgram): Triple<String, Int, Int> {
        val (s, w, h) = p.displaySamples()
        val bytes = ByteArray(s.size * 2)
        for (i in s.indices) {
            bytes[2 * i] = (s[i] shr 8).toByte()
            bytes[2 * i + 1] = s[i].toByte()
        }
        val hex = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return Triple(hex, w, h)
    }

    private fun assertMatchesDjxl(piece: JxlArtPiece, width: Int, height: Int, sha256: String) {
        val p = piece.program()
        assertEquals(emptyList(), p.unsupported)
        val (hex, w, h) = digest(p)
        assertEquals(width to height, w to h)
        assertEquals(sha256, hex)
    }

    @Test
    fun oneLeafIsAFlatColour() {
        val img = jxlArt("Width 4 Height 3 - Set 128")
        assertEquals(4, img.width)
        assertEquals(3, img.height)
        assertTrue(img.data.all { abs(it - 128f / 255f) < 1e-6f })
    }

    @Test
    fun aSplitOnTheChannelColoursThePicture() {
        // c > 1 is blue, c > 0 green, else red.
        val img = jxlArt("Width 2 Height 2 if c > 1 - Set 255 if c > 0 - Set 0 - Set 51")
        assertEquals(51f / 255f, img.at(0, 0, 0), 1e-6f)
        assertEquals(0f, img.at(1, 1, 1))
        assertEquals(1f, img.at(1, 0, 2))
    }

    @Test
    fun predictorsReadTheNeighbours() {
        // The first row counts up from the left; every later row copies the one above plus one.
        val p = parseJxlArt("Width 5 Height 3 if y > 0 - N 1 - W 1")
        val raw = p.decodeSamples()[0]
        assertEquals(listOf(1, 2, 3, 4, 5), raw.slice(0 until 5))
        assertEquals(listOf(3, 4, 5, 6, 7), raw.slice(10 until 15))
    }

    @Test
    fun commentsAndHeadersCanSitBetweenNodes() {
        val p = parseJxlArt("Width 8 /* a comment */ Height 8 Bitdepth 10 if x > 3 /* right */ - Set 1023 - Set 0")
        assertEquals(10, p.bitDepth)
        assertEquals(8, p.canvasWidth)
        val root = assertIs<JxlNode.Split>(p.tree)
        assertEquals("x", root.name)
        assertEquals(1023, assertIs<JxlNode.Leaf>(root.greater).offset)
    }

    @Test
    fun badInputSaysWhatIsWrong() {
        assertFailsWith<IllegalArgumentException> { parseJxlArt("if q > 0 - Set 0 - Set 1") }.also {
            assertTrue(it.message!!.contains("property"))
        }
        assertFailsWith<IllegalArgumentException> { parseJxlArt("if x > 0 - Set 0") }
    }

    @Test
    fun unsupportedFeaturesAreReported() {
        val p = parseJxlArt("Squeeze Upsample 2 - Set 0")
        assertEquals(listOf("Squeeze", "Upsample"), p.unsupported)
    }

    @Test
    fun leafMapNumbersLeavesInReadingOrder() {
        val p = parseJxlArt("Width 4 Height 1 if x > 1 - Set 0 - Set 9")
        assertEquals(2, p.frames.first().leafCount)
        val img = p.renderLeaves()
        assertNotEquals(img.at(0, 0, 0) to img.at(0, 0, 1), img.at(3, 0, 0) to img.at(3, 0, 1))
    }

    @Test
    fun tropicalIslandSunset() = assertMatchesDjxl(JxlArtGallery.tropicalIslandSunset, 924, 1386, "ade239ab66e7992f1d8d9e1d62820c37969f4e6927977ecaf469a3780454ceff")

    @Test
    fun sunsetInParadise() = assertMatchesDjxl(JxlArtGallery.sunsetInParadise, 576, 1024, "b0628fd70a709ee3c63c9d0dba8e34b654abdb2bb253c86be68d18e46b3ac567")

    @Test
    fun rainbowCubicles() = assertMatchesDjxl(JxlArtGallery.rainbowCubicles, 1024, 1024, "c2d999f63471a5ce0acf3468ec4aec38e3f852105d5c949234d25a632bf1f7b9")

    @Test
    fun interference() = assertMatchesDjxl(JxlArtGallery.interference, 1024, 1024, "cdddd1b399097a0fb57ca5c0158e9ec9602a3e0a03c9217930b360f8020eebf4")

    @Test
    fun lovestorm() = assertMatchesDjxl(JxlArtGallery.lovestorm, 1024, 1024, "5a79da029c0643c1119c40785b3257737e21a8eeb45fffa03f7bdac34193d9bf")

    @Test
    fun microRoughSurface() = assertMatchesDjxl(JxlArtGallery.microRoughSurface, 1024, 1024, "2fdc607b6b07f71ab7d6402c547841078c3cba76dcfcc57b20b4e68b0d662912")

    @Test
    fun reticula() = assertMatchesDjxl(JxlArtGallery.reticula, 1024, 1024, "72dab19ea9b73289f899427a4bc24478c7f93ada803b3e709e72d1642b5eafff")

    @Test
    fun stairsMutating() = assertMatchesDjxl(JxlArtGallery.stairsMutating, 1024, 1024, "ec9f2b8c95b37adb5aa767a6988d1a4e6461706a20a67006d5a3b1b199f32d74")

    @Test
    fun colorLeakage() = assertMatchesDjxl(JxlArtGallery.colorLeakage, 1024, 1024, "68b3eba01a46623db605a943e4dd37e163277b3c24cf85a73188a690904adc0d")

    @Test
    fun frozenSierpinski() = assertMatchesDjxl(JxlArtGallery.frozenSierpinski, 1024, 1024, "b0206bb4dcf9556293918b1d86e1059075cfe9806c796286e074088b5d88dced")

    @Test
    fun binaryTrees() = assertMatchesDjxl(JxlArtGallery.binaryTrees, 1024, 1024, "93b5d18033d8a021c339061458a63f868dc88cbf88a00883210273d1cb4d9964")

    @Test
    fun lucifersDominion() = assertMatchesDjxl(JxlArtGallery.lucifersDominion, 1024, 1024, "e6739af5af712ed603ddf3544ca2d0804e9fc7387dfca6fdb909abb04372806e")
}
