package afield.graphics.three

import afield.ai.conversation.outputAreaLine
import afield.app.server.SessionInformation
import afield.document.graph.Box
import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.icosphereMesh
import afield.ui.output.outputAreaNotes
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A Three.js viewer describing itself to the agent ([threeViewNote]): the view id and revision the
 * geometry tools ask for, its open notes, the person's selection, and the tools that go on from there,
 * down to reading a cut as numbers.
 */
class ThreeViewNoteTest {
    private fun document(): Box {
        val box = Box("note-${System.nanoTime()}")
        box.name = "Bracket"
        val info = SessionInformation(Files.createTempDirectory("three-note-").toString(), documentName = "note", root = box, ephemeral = true)
        box.inside = info; info.boxes[box.id] = box
        box.output.displayProxy = { channel, value -> box.output.retainedAreas.put(channel, value.toString()) }
        return box
    }

    private val ball = icosphereMesh(2, 0.5).let { TriMesh(it.positions, it.indices) }

    @Test
    fun aViewerNamesItsViewRevisionAndTheToolsThatGoOn() {
        val box = document()
        // Without inspect() the view can be looked at, not cut, and its line says what would change that.
        val plain = box.three(name = "plain") { mesh(ball, id = "lid") }
        val plainNote = outputAreaNotes(box).single().second
        val plainRevision = plain.reviews()["revision"]!!.jsonPrimitive.contentOrNull!!
        assertEquals("a Three.js geometry view, viewId `${plain.uid}`, revision `$plainRevision`, 1 part; it has no inspector, " +
            "so it can be looked at but not measured, cut or exploded until its three { } block calls inspect()", plainNote.text)
        assertTrue(plainNote.tools.none { "sectionLoops" in it }, plainNote.tools.toString())

        val view = box.three(name = "study") { mesh(ball, id = "lid"); inspect(units = "mm", renderUpAxis = ThreeUpAxis.Z) }
        val revision = view.reviews()["revision"]!!.jsonPrimitive.contentOrNull!!
        val (channel, note) = outputAreaNotes(box).single()
        assertEquals("main", channel)
        assertEquals("a Three.js geometry view, viewId `${view.uid}`, revision `$revision`, 1 part (model in mm, Z up)", note.text)

        val all = outputAreaLine(box, channel, note, { true }, { if (it == "InspectGeometryViewRequest") null else "geometry" })
        assertTrue("sectionLoops returns the cut as model-space loops" in all, all)
        assertTrue(all.endsWith("Load deferred ones with DescribeToolsRequest(namespace = `geometry`)."), all)
        val inspectOnly = outputAreaLine(box, channel, note, { it == "InspectGeometryViewRequest" })
        assertTrue("ReadGeometryReviewsRequest" !in inspectOnly && "DescribeToolsRequest" !in inspectOnly, inspectOnly)

        // The person's pick, as the viewer's Pick control sends it.
        val feature = buildJsonObject {
            put("artifactDigest", revision); put("kind", "face"); put("partId", "lid")
            put("point", buildJsonArray { add(0.25); add(0.5); add(-0.125) })
        }
        view.reviewInbox.receive(buildJsonObject {
            put("viewId", view.uid); put("artifactDigest", revision); put("partLabel", "lid")
            put("selection", feature)
            put("view", buildJsonObject { put("artifactDigest", revision); put("selection", feature) })
        }, note = false)
        assertEquals("a Three.js geometry view, viewId `${view.uid}`, revision `$revision`, 1 part (model in mm, Z up); " +
            "the person has selected a face on 'lid' at (0.25, 0.5, -0.125)", outputAreaNotes(box).single().second.text)

        // Another display into the channel retires the viewer's line.
        box.display("main", "<div>something else</div>")
        assertTrue(outputAreaNotes(box).isEmpty())
    }
}

/** What a capture error says once the browser's wrapping is gone. */
class ViewerErrorTest {
    @Test
    fun theViewersOwnWordsSurvive() {
        val wrapped = "Error {\n  message='Error: This view has no inspector; add inspect() to the scene\n    at Object.sectionAt (https://localhost:9483/threejs?uid=x:8170:39)\n    at eval"
        assertEquals("This view has no inspector; add inspect() to the scene", afield.ai.agent.viewerError(wrapped))
        assertEquals("Timeout 20000ms exceeded.", afield.ai.agent.viewerError("Timeout 20000ms exceeded.\nCall log:"))
    }
}
