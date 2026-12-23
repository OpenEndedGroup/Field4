package afield.ai.tools

import afield.ai.agent.jpegDataUrl
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImageOriginalsTest {
    private val property = "afield.ai4.imageOriginals.path"
    private val before = System.getProperty(property)
    private lateinit var dir: File

    @BeforeTest
    fun useATemporaryStore() {
        dir = Files.createTempDirectory("image-originals").toFile()
        System.setProperty(property, dir.path)
    }

    @AfterTest
    fun removeIt() {
        if (before == null) System.clearProperty(property) else System.setProperty(property, before)
        dir.deleteRecursively()
    }

    /** Dark grey with a red square of [side] pixels in the top right corner. */
    private fun picture(w: Int, h: Int, side: Int = 100, type: Int = BufferedImage.TYPE_INT_RGB, background: Color? = Color.DARK_GRAY) =
        BufferedImage(w, h, type).apply {
            createGraphics().apply {
                if (background != null) { color = background; fillRect(0, 0, w, h) }
                color = Color.RED; fillRect(w - side, 0, side, side); dispose()
            }
        }

    private fun url(image: BufferedImage, format: String = "png") = "data:image/$format;base64," +
        Base64.getEncoder().encodeToString(ByteArrayOutputStream().also { ImageIO.write(image, format, it) }.toByteArray())

    private fun read(dataUrl: String): BufferedImage = ImageIO.read(Base64.getDecoder().decode(dataUrl.substringAfter(',')).inputStream())
    private fun isRed(rgb: Int) = Color(rgb).let { it.red > 200 && it.green < 60 && it.blue < 60 }

    private class Pictured(override val toolImages: List<ToolImage>) : CarriesToolImages

    @Test
    fun aLargePictureIsReducedAndAnyPartOfItCanBeSeenInFull() {
        val sent = imagesForModel(Pictured(listOf(ToolImage(url(picture(4112, 2524), "jpeg"), "Is the cube lit?")))).single()
        assertEquals(2048 to 1257, read(sent.dataUrl).let { it.width to it.height })
        assertTrue(sent.caption.startsWith("Is the cube lit? Shown at 2048 x 1257, reduced from 4112 x 2524."), sent.caption)
        assertEquals("Is the cube lit?", sent.chatCaption, "the person's caption stays as it was")

        val id = Regex("ai4full:[0-9a-f]{24}").find(sent.caption)!!.value
        val crop = ImageOriginals.crop(CropImageRequest(id, x = 0.75, y = 0.0, width = 0.25, height = 0.25, note = "the corner"))
        assertTrue(crop.success, crop.message)
        assertEquals(listOf(3084, 0, 1028, 631), listOf(crop.left, crop.top, crop.width, crop.height))
        val part = read(crop.toolImages.single().dataUrl)
        assertEquals(1028 to 631, part.width to part.height)
        assertTrue(isRed(part.getRGB(1020, 5)) && isRed(part.getRGB(935, 90)) && !isRed(part.getRGB(920, 5)), "original pixels, in place")
        assertTrue(crop.message.endsWith("at full resolution."), crop.message)
        assertEquals(crop.toolImages, imagesForModel(crop), "a crop is not reduced again")
    }

    @Test
    fun aPictureThatFitsIsUntouched() {
        val small = url(picture(2048, 300))
        assertEquals(small, ImageOriginals.fit(small))
        assertNull(ImageOriginals.sourceOf(small))
        assertEquals("", attachedImagesNote(listOf(small)))
        for (other in listOf("https://example.com/a.png", "data:image/png;base64,AAAA")) assertEquals(other, ImageOriginals.fit(other))
        assertEquals(0, dir.listFiles().orEmpty().size)
    }

    @Test
    fun aHeavyPictureThatFitsIsEncodedAgainAtItsOwnSize() {
        val random = java.util.Random(1)
        val noise = BufferedImage(1300, 1100, BufferedImage.TYPE_INT_RGB).apply {
            for (y in 0 until height) for (x in 0 until width) setRGB(x, y, random.nextInt(0x1000000))
        }
        val heavy = url(noise)
        assertTrue(heavy.length > ImageOriginals.MAX_SENT_BYTES * 4 / 3, "a PNG over the limit")
        val sent = ImageOriginals.fit(heavy)
        assertTrue(sent.length < ImageOriginals.MAX_SENT_BYTES * 4 / 3)
        assertEquals(1300 to 1100, read(sent).let { it.width to it.height })
        assertNull(ImageOriginals.sourceOf(sent), "no pixels were left out, so there is nothing to crop")
    }

    @Test
    fun aPastedPictureIsNamedByItsPosition() {
        val urls = listOf(url(picture(300, 300)), url(picture(1000, 4096))).map(ImageOriginals::fit)
        val note = attachedImagesNote(urls)
        assertTrue(note.startsWith("Attached picture 2 of 2: Shown at 500 x 2048, reduced from 1000 x 4096."), note)
        assertEquals(1, note.lines().size)
    }

    @Test
    fun transparencySurvives() {
        val fitted = ImageOriginals.fit(url(picture(3000, 1000, type = BufferedImage.TYPE_INT_ARGB, background = null)))
        assertTrue(fitted.startsWith("data:image/png"))
        assertEquals(0, read(fitted).getRGB(10, 600) ushr 24)
    }

    @Test
    fun aBoxCaptureReducedFurtherCanBeCroppedToo() {
        val sent = imagesForModel(Pictured(listOf(ToolImage(jpegDataUrl(picture(1800, 900)))))).single()
        assertTrue(sent.caption.startsWith("Shown at 1200 x 600, reduced from 1800 x 900."), sent.caption)
        assertNull(ImageOriginals.sourceOf(jpegDataUrl(picture(900, 900))))
    }

    @Test
    fun aCropSaysWhatIsWrongWithItsArguments() {
        val id = ImageOriginals.sourceOf(ImageOriginals.fit(url(picture(4000, 3000))))!!.id
        val pixels = ImageOriginals.crop(CropImageRequest(id, 1000.0, 0.0, 500.0, 500.0))
        assertFalse(pixels.success)
        assertTrue(pixels.message.contains("fractions") && pixels.message.contains("4000 x 3000"), pixels.message)
        assertFalse(ImageOriginals.crop(CropImageRequest(id, 0.0, 0.0, 0.0, 1.0)).success)
        val whole = ImageOriginals.crop(CropImageRequest(id, 0.0, 0.0, 1.0, 1.0))
        assertTrue(whole.success && whole.message.contains("reduced to 2048 x 1536"), whole.message)
        assertFalse(ImageOriginals.crop(CropImageRequest("../../etc/passwd", 0.0, 0.0, 1.0, 1.0)).success)
    }

    @Test
    fun theOldestOriginalsGoAndTheirNotesWithThem() {
        val fitted = ImageOriginals.fit(url(picture(4000, 3000)))
        val source = ImageOriginals.sourceOf(fitted)!!
        ImageOriginals.prune(dir, 0)
        assertNull(ImageOriginals.sourceOf(fitted), "no crop is offered once the original is gone")
        assertTrue(ImageOriginals.crop(CropImageRequest(source.id, 0.0, 0.0, 1.0, 1.0)).message.contains("not available"))
    }
}
