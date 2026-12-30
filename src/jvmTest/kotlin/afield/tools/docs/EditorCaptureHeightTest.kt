package afield.tools.docs

import java.io.File
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * An editor capture of a short program is short.
 *
 * Screenshot prep sizes the editor pane for a window capture (840–1200 CSS px) and a line note sits at
 * the pane's foot, so until 2026-09-30 an editor-only capture taken while a note showed was the whole
 * pane: lua.md's four-line `box.png` was 2440 device pixels tall, code at the top and the note at the
 * bottom with nothing between. `fitEditorPaneToContentAndNote` (Main.kt) now sizes the pane to the text,
 * its output and the note first. This holds every committed `capture="editor"` figure to a height its
 * fence can explain: [BASE] device pixels plus [PER_LINE] for each line of the fence, which is loose
 * enough for inline output (the tallest honest one, dataframe-typed-columns, is 1150 px for 18 lines)
 * and far below a pane-sized figure. A fence that names its own `clip` is held to that rectangle instead:
 * its body can be a stub whose code comes from a macro document, so its line count says nothing.
 */
class EditorCaptureHeightTest {

    private val docs = File("public/docs")

    private fun allowed(lines: Int) = BASE + PER_LINE * lines

    /** The device-pixel height of the `clip="x,y,w,h"` (CSS pixels) a fence asks for, or null without one. */
    private fun clipHeight(attrs: String): Int? =
        Regex("""\bclip="[^",]+,[^",]+,[^",]+,\s*([0-9.]+)\s*"""").find(attrs)?.let { ceil(it.groupValues[1].toDouble() * DEVICE_SCALE).toInt() }

    @Test
    fun everyEditorCaptureIsNoTallerThanItsFenceExplains() {
        val fence = Regex("""(?ms)^```diffstatic_runner \{([^\n]*)\}\n(.*?)^```""")
        val checked = ArrayList<String>()
        val tooTall = ArrayList<String>()
        docs.walkTopDown().filter { it.isFile && it.extension == "md" && "assets" !in it.path.split(File.separatorChar) }.forEach { page ->
            for (m in fence.findAll(page.readText())) {
                val attrs = m.groupValues[1]
                if ("""capture="editor"""" !in attrs) continue
                val shot = Regex("""screenshot="([^"]+)"""").find(attrs)?.groupValues?.get(1) ?: continue
                val png = File(page.parentFile, shot)
                if (!png.isFile) continue
                val height = ImageIO.read(png)?.height ?: continue
                val lines = m.groupValues[2].trim('\n').lines().size
                checked += "${png.path} ${height}px/$lines lines"
                val limit = clipHeight(attrs) ?: allowed(lines)
                if (height > limit) tooTall += "${png.path}: $height device px for a $lines-line fence (allowed $limit)"
            }
        }
        println("editor captures checked: ${checked.size}\n  " + checked.joinToString("\n  "))
        assertTrue(checked.size >= 18, "the fence scan looks broken: found only $checked")
        assertTrue(tooTall.isEmpty(), "editor captures a whole pane tall — is a line note pushing the clip to the pane's foot?\n" + tooTall.joinToString("\n"))
    }

    /** The negative control: the figure this exists for would have failed it. */
    @Test
    fun thePaneTallFigureThatPromptedThisFails() {
        assertFalse(2440 <= allowed(4), "lua.md's box.png before the fix: 2440 px for 4 lines")
    }

    /** A clip is a limit, not an exemption: it allows its own height and nothing more. */
    @Test
    fun aClippedFenceIsHeldToItsClip() {
        assertEquals(1112, clipHeight("""capture="editor" clip="0,528,842,556" embed=true"""))
        assertEquals(null, clipHeight("""capture="editor" embed=true"""))
    }

    companion object {
        const val DEVICE_SCALE = 2
        const val BASE = 600
        const val PER_LINE = 120
    }
}
