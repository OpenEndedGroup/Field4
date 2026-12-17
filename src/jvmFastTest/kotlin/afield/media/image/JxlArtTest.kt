package afield.media.image

import java.security.MessageDigest
import kotlin.math.abs
import kotlin.test.*

/**
 * The `jxl_from_tree` interpreter against libjxl. Each gallery fixture is a [JxlArtGallery] piece;
 * its digest is the SHA-256 of the samples `djxl` 0.12.0 decodes from the piece's file (display
 * order, interleaved, each sample as a big-endian 16-bit integer). For the pieces added on
 * 2026-12-18 the file is the `.jxl` the gallery publishes; for the earlier twelve it is the `.jxl`
 * that `jxl_from_tree` 0.12.0 encodes from the same text, which decodes as the published one does
 * wherever both were checked. The published
 * files matter for two switches where the 0.12 encoder differs from what the artists used: it drops
 * the delta palette under `Squeeze` and writes a spline quantisation adjustment of 0. A match means
 * the interpreter reproduces the real decoder bit for bit.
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
        val p = parseJxlArt("XYB Gaborish Squeeze Upsample 2 - Set 0")
        assertEquals(listOf("XYB", "Gaborish"), p.unsupported)
        assertEquals(2, p.upsample)
        assertTrue(p.frames.first().squeeze)
    }

    @Test
    fun upsampleEnlargesThePicture() {
        val (s, w, h) = parseJxlArt("Width 3 Height 2 Upsample 4 - Set 200").displaySamples()
        assertEquals(12 to 8, w to h)
        // A flat picture stays flat: the kernels are clamped to the 5x5 window's range.
        assertTrue(s.all { it == 200 })
    }

    @Test
    fun deltaPaletteMakesOneIndexChannel() {
        // Channel 0 is the empty palette, channel 1 the indices. Index -2 adds delta 1 (+4 on every
        // channel) to the AvgAll prediction, so the first row climbs in steps of 4.
        val raw = parseJxlArt("Width 8 Height 2 DeltaPalette if c > 0 - Set -2 - Set 0").decodeSamples()
        assertEquals(listOf(4, 8, 12, 16), raw[0].slice(0 until 4))
        assertEquals(raw[0].toList(), raw[2].toList())
    }

    @Test
    fun squeezeStopsAtEightPixels() {
        // Up to 8x8 the luma channel is not squeezed, so the tree paints it directly (the two
        // chroma channels still get libjxl's extra half-resolution squeeze)...
        val small = parseJxlArt("Width 8 Height 8 Squeeze - Set 77").decodeSamples()
        assertTrue(small[0].all { it == 77 })
        // ...beyond that it paints averages and residuals, and 77 in every residual is not flat.
        val big = parseJxlArt("Width 16 Height 16 Squeeze - Set 77").decodeSamples()
        assertTrue(big[0].toSet().size > 1)
    }

    @Test
    fun aSplineDrawsAStroke() {
        val z = List(31) { "0" }.joinToString(" ")
        val p = parseJxlArt("Width 64 Height 24 Spline 0.1 $z 0.1 $z 0.1 $z 2 $z 8 12 56 12 EndSpline - Set 0")
        assertEquals(1, p.frames.first().splines.size)
        val (s, w, _) = p.displaySamples()
        assertTrue(s[(12 * w + 32) * 3] > 0)
        assertEquals(0, s[(0 * w + 32) * 3])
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

    @Test
    fun brachiosaurus() = assertMatchesDjxl(JxlArtGallery.brachiosaurus, 1024, 1024, "289c7aad78079750ac2a4302bf7e1bc0fbcd38c589569cc707cfda8fcadb34b2")

    @Test
    fun sierpinskiMeteorApocalypse() = assertMatchesDjxl(JxlArtGallery.sierpinskiMeteorApocalypse, 1024, 1024, "10fbb5e94c13f0adf848cefa4694d17f831a4b3b63032e72cdd449550f8bf767")

    @Test
    fun diagram() = assertMatchesDjxl(JxlArtGallery.diagram, 1024, 1024, "407a684caa22e039191a8384e2ea3fd18f21ffc0a1e26cc480b2a6f8ea53a82b")

    @Test
    fun thunderboltsAndLightning() = assertMatchesDjxl(JxlArtGallery.thunderboltsAndLightning, 1024, 1024, "772fc5e41e427fee85084391afe3d5a47d3e3ad3495ea80555369e5b83b9f884")

    @Test
    fun cyborgBrain() = assertMatchesDjxl(JxlArtGallery.cyborgBrain, 1024, 1024, "c2ab63f556261ba7558f5bf2fbe83c7952802bfa1a77ea97dee485c0b98c2ddc")

    @Test
    fun tablecloth() = assertMatchesDjxl(JxlArtGallery.tablecloth, 1024, 1024, "938bc592761d706fde277d401d0f6fb484cc9c27c107cf61b8c019b65201b9a6")

    @Test
    fun unexpectedMarbleAndGold() = assertMatchesDjxl(JxlArtGallery.unexpectedMarbleAndGold, 1024, 1024, "47c4ce84f8df9d73f063223190707299eaf57895286e95f7e9859186f8e2fe0c")

    @Test
    fun waterfallBrushes() = assertMatchesDjxl(JxlArtGallery.waterfallBrushes, 1024, 1024, "e7ac5d1cc77091e48915d8da6943d889494ccdab3767c1aa520d7b2dc571c75a")

    @Test
    fun untitledCurlyStuff() = assertMatchesDjxl(JxlArtGallery.untitledCurlyStuff, 1024, 1024, "2c66416abbe5fc0313b1bf2bc05138b74954edf49a064bab2fcd220ee49849bc")

    @Test
    fun approximationOfAPerfectSunset() = assertMatchesDjxl(JxlArtGallery.approximationOfAPerfectSunset, 768, 1024, "dd4be55e56f731db44c0b6a5c1f3e2c2480b022112b1afc2388eedfd5a14da63")

    @Test
    fun peaceFlag() = assertMatchesDjxl(JxlArtGallery.peaceFlag, 900, 600, "01fd933fdc237f14e7d8dd90e71375e882c8e21a368c040d302228a525e9e6f6")

    @Test
    fun theSmilingFace() = assertMatchesDjxl(JxlArtGallery.theSmilingFace, 1024, 1024, "e9cde007a4774015c338f4743861635e26a96e2f051c71eddab3dfe1867921ef")
}
