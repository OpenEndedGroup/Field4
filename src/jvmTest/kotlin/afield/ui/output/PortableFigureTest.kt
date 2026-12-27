package afield.ui.output

import afield.geometry.path.CurveFit
import afield.geometry.path.constructionFigure
import afield.geometry.path.fitCurveTree
import afield.math.linalg.Vec3
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PortableFigureTest {
    @Test
    fun modelCannotCloseItsScript() {
        val model = JsonPrimitive("</sCrIpT>\nα & \"tail\"")
        val figure = portableFigure("x\" onload=\"bad", "<script type=application/json>FIELD_DATA</script>", model)
        val raw = figure.html.substringAfter('>').substringBefore("</script>")
        assertTrue('<' !in raw)
        assertEquals(model, Json.parseToJsonElement(raw))
        val frame = figure.frame(600, 300)
        assertTrue("title=\"x&quot; onload=&quot;bad\"" in frame)
        assertTrue("sandbox=\"allow-scripts allow-downloads\"" in frame)
        assertTrue("<script" !in frame)
        assertFailsWith<IllegalArgumentException> { portableFigure("bad", "FIELD_DATA FIELD_DATA", model) }
        assertFailsWith<IllegalArgumentException> { portableFigure("bad", "missing", model) }
    }

    @Test
    fun exportPreservesBytesAndProtectsExistingFiles() {
        val dir = Files.createTempDirectory("portable-figure").toFile()
        try {
            val figure = PortableFigure("Hello", "<p>α &amp; β</p>\r\n")
            val file = figure.writeHtml(dir.resolve("nested/one.html"))
            assertEquals(figure.html, file.readText())
            assertFailsWith<FileAlreadyExistsException> { figure.writeHtml(file) }
            PortableFigure("two", "<p>two</p>").writeHtml(file, overwrite = true)
            assertEquals("<p>two</p>", file.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun constructionViewerUsesTheCallersTree() {
        val tree = listOf(Vec3(), Vec3(1f, 2f, 3f), Vec3(2f, 2f, 0f)).fitCurveTree(CurveFit(0.01))
        tree.sourcePoints()[1].zero()
        val html = tree.constructionFigure(spatial = true).html
        val data = html.substringAfter("id=\"data\"").substringAfter('>').substringBefore("</script>")
        val model = Json.parseToJsonElement(data).jsonArray.single().jsonObject
        assertEquals(JsonPrimitive(true), model["spatial"])
        assertEquals(JsonPrimitive(3f), model.getValue("source").jsonArray[1].jsonArray[2])
        assertEquals(2, model.getValue("cuts").jsonArray.size)
    }
}
