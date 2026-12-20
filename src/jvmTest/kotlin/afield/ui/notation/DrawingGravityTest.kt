package afield.ui.notation

import afield.app.protocol.Rect
import afield.math.linalg.vec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [DrawingPhysics] on a fixture drawing: shapes fall and land on a locked floor, a bound arrow holds what
 * hangs from it until it is deleted, bound text rides with its shape, and freeze/restore round-trip.
 */
class DrawingGravityTest {
    private fun el(id: String, type: String, x: Double, y: Double, w: Double, h: Double, vararg extra: Pair<String, JsonElement>): JsonObject =
        buildJsonObject {
            put("id", JsonPrimitive(id)); put("type", JsonPrimitive(type))
            put("x", JsonPrimitive(x)); put("y", JsonPrimitive(y))
            put("width", JsonPrimitive(w)); put("height", JsonPrimitive(h))
            put("angle", JsonPrimitive(0.0)); put("version", JsonPrimitive(1)); put("versionNonce", JsonPrimitive(1))
            put("isDeleted", JsonPrimitive(false))
            extra.forEach { (k, v) -> put(k, v) }
        }

    private fun pts(vararg p: Pair<Double, Double>) = JsonArray(p.map { JsonArray(listOf(JsonPrimitive(it.first), JsonPrimitive(it.second))) })
    private fun bind(id: String) = buildJsonObject { put("elementId", JsonPrimitive(id)); put("focus", JsonPrimitive(0)); put("gap", JsonPrimitive(4)) }

    /** A locked floor, a falling box with a label, a box hanging from a nail by an arrow, and a closed stroke. */
    private fun fixture(): NotationScene {
        val els = listOf(
            el("floor", "rectangle", -500.0, 500.0, 2000.0, 40.0, "locked" to JsonPrimitive(true)),
            el("faller", "rectangle", 0.0, 100.0, 100.0, 60.0,
                "boundElements" to JsonArray(listOf(buildJsonObject { put("id", JsonPrimitive("label")); put("type", JsonPrimitive("text")) }))),
            el("label", "text", 30.0, 120.0, 40.0, 20.0, "text" to JsonPrimitive("hi"), "containerId" to JsonPrimitive("faller")),
            el("hung", "ellipse", 250.0, 200.0, 100.0, 100.0),
            el("rope", "arrow", 300.0, 0.0, 0.0, 196.0, "points" to pts(0.0 to 0.0, 0.0 to 196.0), "endBinding" to bind("hung")),
            el("blob", "freedraw", 600.0, 100.0, 80.0, 80.0, "points" to pts(0.0 to 0.0, 80.0 to 0.0, 80.0 to 80.0, 40.0 to 90.0, 0.0 to 80.0, 1.0 to 1.0)),
        )
        val json = buildJsonObject { put("type", JsonPrimitive("excalidraw")); put("elements", JsonArray(els)) }.toString()
        return NotationScene.parse(json)
    }

    private fun run(p: DrawingPhysics, seconds: Double) { repeat((seconds * 60).toInt()) { p.step(1.0 / 60) } }

    @Test
    fun thingsFallAndTheFloorStopsThem() {
        val p = DrawingPhysics(fixture())
        assertEquals(setOf("floor", "faller", "hung", "blob"), p.bodies)
        assertEquals(setOf("floor"), p.staticIds)
        assertEquals(setOf("rope"), p.ropeIds)
        run(p, 4.0)
        val (_, y, _) = p.pose("faller")!!
        // resting on the floor's top (y = 500): centre half a height above it
        assertTrue(y in 460.0..475.0, "faller centre y = $y")
        val (_, by, _) = p.pose("blob")!!
        assertTrue(by > 400 && by < 500, "blob centre y = $by")
        val (fx, fy, _) = p.pose("floor")!!
        assertEquals(500.0, fx, 1e-6); assertEquals(520.0, fy, 1e-6)
    }

    @Test
    fun theRopeHoldsUntilItIsDeleted() {
        val scene = fixture()
        val p = DrawingPhysics(scene)
        run(p, 2.0)
        val (hx, hy, _) = p.pose("hung")!!
        val (a, b) = p.ropeEnds("rope")!!
        assertEquals(300.0, a.x.toDouble(), 1e-6); assertEquals(0.0, a.y.toDouble(), 1e-6)
        assertTrue(hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) < 196.0 * 1.03, "rope stretched: $a to $b")
        assertTrue(hy < 300.0, "hanging ellipse fell to $hy")
        assertEquals(300.0, hx, 5.0)

        val cut = scene.withElement(scene["rope"]!!.with("isDeleted" to JsonPrimitive(true)))
        p.sync(cut)
        assertTrue(p.ropeIds.isEmpty())
        run(p, 3.0)
        val (_, hy2, _) = p.pose("hung")!!
        assertTrue(hy2 > 420.0, "cut ellipse should drop to the floor, is at $hy2")
    }

    @Test
    fun applyWritesPosesAndTextRidesAlong() {
        val scene = fixture()
        val p = DrawingPhysics(scene)
        run(p, 1.0)
        val after = p.applyTo(scene)
        val faller = after["faller"]!!
        val label = after["label"]!!
        val dy = faller.double("y")!! - 100.0
        assertTrue(dy > 100, "faller moved $dy")
        assertEquals(120.0 + dy, label.double("y")!!, 2.0)
        assertEquals(scene["floor"], after["floor"]) // static marks are not rewritten
        val rope = after["rope"]!!.worldPoints()
        assertEquals(2, rope.size)

        val back = p.restore(after)
        for (id in listOf("faller", "label", "hung", "blob", "rope")) {
            assertEquals(scene[id]!!.double("x"), back[id]!!.double("x"), id)
            assertEquals(scene[id]!!.double("y"), back[id]!!.double("y"), id)
        }
    }

    @Test
    fun arrowsAnchoredToBoxesHangTheBoxes() {
        val arrow = el("link", "arrow", 100.0, 60.0, 100.0, 100.0, "points" to pts(0.0 to 0.0, 100.0 to 100.0),
            "customData" to buildJsonObject {
                put("fieldStart", buildJsonObject { put("box", JsonPrimitive("top")); put("u", JsonPrimitive(0.5)); put("v", JsonPrimitive(1.0)) })
                put("fieldEnd", buildJsonObject { put("box", JsonPrimitive("bottom")); put("u", JsonPrimitive(0.5)); put("v", JsonPrimitive(0.0)) })
            })
        val scene = NotationScene.parse(buildJsonObject { put("elements", JsonArray(listOf(arrow))) }.toString())
        val frames = mapOf("top" to Rect(50.0, 0.0, 100.0, 60.0), "bottom" to Rect(150.0, 160.0, 100.0, 60.0))
        val p = DrawingPhysics(scene, frames, DrawingGravityOptions(pinnedBoxes = setOf("top")))
        assertEquals(setOf("box:top", "box:bottom"), p.boxBodies)
        run(p, 3.0)
        val f = p.boxFrames()
        assertEquals(frames["top"], f["top"])
        val bottom = f["bottom"]!!
        // the rope starts slanted, so the box swings down and under the anchor (100, 60), never further than the rope
        val top = vec(bottom.x + bottom.w / 2, bottom.y)
        assertTrue(bottom.y > 170.0, "bottom box should have swung down, is at ${bottom.y}")
        assertTrue(hypot(top.x - 100.0, top.y - 60.0) < hypot(100.0, 100.0) * 1.03, "rope stretched to $top")
    }
}
