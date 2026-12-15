package afield.animation.keyframes

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import afield.math.linalg.Vector3f
import java.nio.file.Files
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [LookTools]: what an agent's `ListLooks`, `SetLookLanes`, `SaveLook`, `RecallLook`, `DiffLook` and `ExportLookCode` do. */
class LookToolsTest {
    private class Sketch {
        var gain = 0.5f
        var position = Vector3f(1f, 2f, 3f)
        var program = StackSLString("#stacksl\n1")
        val scope = KeyframeScope().also { scope ->
            scope.floatTarget("look.gain", { gain }) { gain = it }
            scope.vector3Target("look.position", { position }) { position = Vector3f(it) }
            scope.target("look.program", { program }) { program = it as StackSLString }
        }
        val dir = Files.createTempDirectory("look-tools")
        val looks = LookTools(scope, dir)
        fun lanes(text: String) = Json.parseToJsonElement(text).jsonObject
    }

    @Test
    fun aDiffOfAMultiLineProgramStaysOneLinePerLane() {
        val s = Sketch()
        s.looks.save("before")
        s.program = StackSLString("#stacksl\n2\n3")
        val diff = s.looks.diff("before")
        assertEquals(1, diff.lines.size, diff.lines.toString())
        assertContains(diff.lines.single(), "look.program")
        assertContains(diff.lines.single(), "⏎")
    }

    @Test
    fun listingAFolderThatDoesNotExistIsAnErrorNamingThePathNotAnEmptyList() {
        val s = Sketch()
        val wrong = LookTools(s.scope, s.dir.resolve("files"))
        val error = assertFailsWith<IllegalArgumentException> { wrong.list() }
        assertContains(error.message.orEmpty(), s.dir.resolve("files").toString())
        assertEquals(emptyList(), s.looks.list(), "an existing folder with no looks is simply empty")
    }

    @Test
    fun setConvertsToEachLanesKindWithoutClampingAndRefusesUnknownNamesWithASuggestion() {
        val s = Sketch()
        val result = s.looks.set(s.lanes("""{"look.gain": 2000, "look.position": [-1, 0, 9], "look.program": "#stacksl\n2", "gain": 1}"""))

        assertEquals(listOf("look.gain", "look.position", "look.program"), result.applied)
        assertEquals(2000f, s.gain, "nothing clamps a lane an agent sets")
        assertEquals(Vector3f(-1f, 0f, 9f), s.position)
        assertEquals("#stacksl\n2", s.program.value)
        assertContains(result.refused.getValue("gain"), "look.gain", message = "an unknown name suggests the lane it resembles")
    }

    @Test
    fun aValueOfTheWrongShapeIsRefusedAndTheOtherLanesAreStillWritten() {
        val s = Sketch()
        val result = s.looks.set(s.lanes("""{"look.position": [1, 2], "look.gain": 0.25}"""))
        assertEquals(listOf("look.gain"), result.applied)
        assertContains(result.refused.getValue("look.position"), "vec3")
        assertEquals(0.25f, s.gain)
        assertEquals(Vector3f(1f, 2f, 3f), s.position)
    }

    @Test
    fun saveRecallAndDiffRoundTripByTheNameTheUserSays() {
        val s = Sketch()
        val saved = s.looks.save("Dead Channel", "first")
        assertEquals("dead-channel", saved.name)
        assertTrue(s.dir.resolve("dead-channel.json").exists())

        s.looks.set(s.lanes("""{"look.gain": 7}"""))
        val diff = s.looks.diff("dead channel")
        assertEquals(1, diff.changes)
        assertContains(diff.lines.single(), "look.gain")

        val recalled = s.looks.recall("Dead Channel")
        assertEquals(0.5f, s.gain)
        assertTrue(recalled.withoutTarget.isEmpty())
        assertEquals(0, s.looks.diff("dead-channel", LookTools.LIVE).changes)

        s.looks.save("dead channel", "second")
        assertEquals(listOf("dead-channel"), s.looks.list().map { it.name })
        assertEquals(2, s.looks.list().single().versions, "saving an existing name appends to its history")
    }

    @Test
    fun recallingAnUnknownLookNamesTheNearestSavedOne() {
        val s = Sketch()
        s.looks.save("smooth MST")
        val error = assertFailsWith<IllegalArgumentException> { s.looks.recall("smooth") }
        assertContains(error.message!!, "smooth-mst")
        s.looks.save("dead channel")
        val typo = assertFailsWith<IllegalArgumentException> { s.looks.recall("dead chanel") }
        assertContains(typo.message!!, "dead-channel", message = "a transcriber's near miss gets a suggestion")
        assertEquals(emptyList(), LookTools.nearest("graffiti", listOf("dead-channel", "smooth-mst")))
    }

    @Test
    fun exportUsesTheKeyframeExporterAndSaysWhenLaneCommentsAreMissing() {
        val s = Sketch()
        val bare = s.looks.exportCode()
        assertContains(bare.code, "look.updateAndApply {")
        assertNotNull(bare.warning, "an export with no lane documentation says so instead of silently dropping comments")
        assertEquals(3, bare.undocumentedLanes.size)

        s.scope.documentLanes("Grade", listOf("look.gain", "look.position", "look.program"), mapOf("look.gain" to "overall gain"))
        val target = s.dir.resolve("out/look.kt")
        val documented = s.looks.exportCode(title = "Current look", writeTo = target)
        assertNull(documented.warning)
        assertContains(documented.code, "// overall gain")
        assertContains(documented.code, "// Grade")
        assertEquals(documented.code, target.readText())
    }

    @Test
    fun lanesListsKindsDocumentationAndClipsLongValues() {
        val s = Sketch()
        s.program = StackSLString("#stacksl\n" + "1 ".repeat(200))
        s.scope.documentLanes("Grade", listOf("look.gain"))
        val listing = s.looks.lanes("look.", maxValueChars = 40)
        assertEquals(3, listing.matched)
        assertEquals(2, listing.undocumented)
        val program = listing.lanes.single { it.name == "look.program" }
        assertEquals("stacksl", program.kind)
        assertContains(program.value, "chars)")
        assertEquals("Grade", listing.lanes.single { it.name == "look.gain" }.section)
        assertEquals(s.program.value, s.looks.get(listOf("look.program")).getValue("look.program"))
    }
}
