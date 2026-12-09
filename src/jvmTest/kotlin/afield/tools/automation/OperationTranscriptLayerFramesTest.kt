package afield.tools.automation

import afield.app.protocol.Rect
import afield.app.server.SessionInformation
import afield.app.server.documents
import afield.app.server.thisSessionInfo
import afield.document.graph.Box
import afield.document.graph.layerFrames
import afield.document.graph.layers
import afield.document.graph.needsResync
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A transcript's `create` can give a box a frame per layer. YAML gives `layerFrames` as a map of
 * `{ x, y, w, h }` maps; the box keeps a `Map<String, Rect>`, which is what making a layer active reads
 * (`set-active-layer` in Server.kt). Stored as plain maps, the frames were there and nothing used them.
 */
class OperationTranscriptLayerFramesTest {
    @Test
    fun createTurnsLayerFramesIntoRects() {
        val workspace = Files.createTempDirectory("macro-layer-frames-").toFile()
        val directory = File(workspace, "document").apply { mkdirs() }
        File(directory, "metadata.edn").writeText("{}\n")
        val root = Box("root")
        val session = SessionInformation(directory.absolutePath, directory.name, root = root)
        root.inside = session
        documents[session.filename] = session
        thisSessionInfo.set(session)
        try {
            val run = OperationTranscript.runMacroContent(
                session.filename,
                """
                operations:
                  - create:
                      box: layered
                      name: Layered
                      frame: { x: 10.0, y: 20.0, w: 300.0, h: 100.0 }
                      properties:
                        layers: "build,show"
                        layerFrames:
                          build: { x: 10.0, y: 20.0, w: 300.0, h: 100.0 }
                          show: { x: 400, y: 200, w: 300, h: 100 }
                """.trimIndent(),
                label = "layer_frames",
                initializeCreatedBoxes = false,
            )
            assertTrue(run.success, run.message)
            val box = session.boxes.values.single { it.name == "Layered" }
            assertEquals("build,show", box.layers)
            assertEquals(Rect(400.0, 200.0, 300.0, 100.0), box.layerFrames["show"])
            assertEquals(Rect(10.0, 20.0, 300.0, 100.0), box.layerFrames["build"])
            assertTrue(box.getPropertyRaw("layerFrames") is Map<*, *>)
        } finally {
            documents.remove(session.filename, session)
            thisSessionInfo.remove()
            needsResync.removeAll { it.first.isInsideInitialized() && it.first.inside === session }
            workspace.deleteRecursively()
        }
    }
}
