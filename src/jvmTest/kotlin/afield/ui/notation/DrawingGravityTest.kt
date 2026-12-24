package afield.ui.notation

import afield.app.protocol.Rect
import afield.math.linalg.Vec2
import afield.math.linalg.vec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * [DrawingPhysics] on a fixture drawing: shapes fall and land on a locked floor, a bound arrow holds what
 * hangs from it until it is deleted, bound text rides with its shape, and freeze/restore round-trip. The
 * second half is about ropes: they sag, catch, run over things, read their tension, snap and join in late.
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

    // ── ropes ───────────────────────────────────────────────────────────────────────────────────

    private fun rope(id: String, from: String?, to: String?, vararg p: Pair<Double, Double>, type: String = "arrow", extra: Map<String, JsonElement> = emptyMap()): JsonObject {
        val (x, y) = p.first()
        val all = listOfNotNull(
            "points" to pts(*p.map { it.first - x to it.second - y }.toTypedArray()),
            from?.let { "startBinding" to bind(it) }, to?.let { "endBinding" to bind(it) },
        ) + extra.toList()
        return el(id, type, x, y, p.maxOf { it.first } - p.minOf { it.first }, p.maxOf { it.second } - p.minOf { it.second }, *all.toTypedArray())
    }

    private fun scene(vararg e: JsonObject) = NotationScene.parse(buildJsonObject { put("elements", JsonArray(e.toList())) }.toString())
    private val locked = "locked" to JsonPrimitive(true)
    private fun posts() = arrayOf(el("left", "rectangle", 80.0, 80.0, 20.0, 40.0, locked), el("right", "rectangle", 500.0, 80.0, 20.0, 40.0, locked))
    private val slack = arrayOf(100.0 to 100.0, 200.0 to 200.0, 300.0 to 230.0, 400.0 to 200.0, 500.0 to 100.0)
    private fun length(p: List<Vec2>) = p.zipWithNext { a, b -> hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) }.sum()
    private fun DrawingPhysics.y(id: String) = pose(id)!!.second

    @Test
    fun aSlackRopeSagsAndKeepsItsLength() {
        // drawn above its posts, so it has to fall through them to sag
        val scene = scene(*posts(), rope("r", "left", "right", 100.0 to 100.0, 200.0 to 20.0, 400.0 to 20.0, 500.0 to 100.0))
        val p = DrawingPhysics(scene)
        run(p, 6.0)
        val path = p.ropePath("r")!!
        val drawn = 2 * hypot(100.0, 80.0) + 200
        assertEquals(drawn, length(path), drawn * 0.04)
        val lowest = path.maxBy { it.y }
        assertEquals(300.0, lowest.x.toDouble(), 15.0)
        assertTrue(lowest.y > 180, "sags to ${lowest.y}")
        // a catenary: the rope falls from the left post to the middle and climbs to the right one
        assertTrue(path.takeWhile { it !== lowest }.zipWithNext().all { (a, b) -> b.y > a.y }, "$path")
        val written = p.applyTo(scene)["r"]!!
        assertEquals(path.size, written.worldPoints().size)
        assertEquals("2", written.obj("roundness")!!["type"].toString())
        assertTrue(written["points"].toString().length < 1500, "a rope's points take ${written["points"].toString().length} characters")
    }

    @Test
    fun aMarkDroppedOnARopeIsHeld() {
        val p = DrawingPhysics(scene(*posts(), rope("r", "left", "right", *slack), el("block", "rectangle", 260.0, -60.0, 80.0, 60.0), el("floor", "rectangle", 0.0, 700.0, 600.0, 20.0, locked)))
        var landed = false
        var highest = Double.MAX_VALUE
        repeat(8 * 60) {
            p.step(1.0 / 60)
            if (p.y("block") > 150) landed = true
            if (landed) highest = minOf(highest, p.y("block"))
        }
        assertTrue(p.y("block") in 150.0..320.0, "held at ${p.y("block")}")
        assertTrue(highest > 100, "bounced back to $highest from a start of -30")
        val before = p.y("block")
        run(p, 1.0)
        assertEquals(before, p.y("block"), 1.0, "has come to rest")
        // and without the rope it falls
        val q = DrawingPhysics(scene(*posts(), el("block", "rectangle", 260.0, -60.0, 80.0, 60.0), el("floor", "rectangle", 0.0, 700.0, 600.0, 20.0, locked)))
        run(q, 3.0)
        assertEquals(670.0, q.y("block"), 2.0)
    }

    @Test
    fun aRopeRunsOverAMarkItMeets() {
        val p = DrawingPhysics(scene(
            el("peg", "ellipse", 350.0, 200.0, 100.0, 100.0, locked), el("a", "rectangle", 200.0, 380.0, 100.0, 60.0), el("b", "rectangle", 500.0, 380.0, 100.0, 60.0),
            rope("r", "a", "b", 250.0 to 380.0, 250.0 to 250.0, 300.0 to 180.0, 400.0 to 150.0, 500.0 to 180.0, 550.0 to 250.0, 550.0 to 380.0),
        ))
        run(p, 8.0)
        assertEquals(p.y("a"), p.y("b"), 60.0)
        assertTrue(p.y("a") in 420.0..620.0, "hangs at ${p.y("a")}")
        assertTrue(p.ropePath("r")!!.minOf { it.y } in 185f..201f, "over the top of the peg: ${p.ropePath("r")}")
    }

    /** Within 2%: the rope's own weight is left out, and body damping takes a little from gravity. */
    @Test
    fun aHangingMarksTensionIsItsWeight() {
        for (size in listOf(40.0, 100.0, 400.0)) {
            val p = DrawingPhysics(scene(el("nail", "rectangle", -500.0, 0.0, 10.0, 10.0, locked), el("m", "rectangle", 0.0, 200.0, size, size), rope("r", null, "m", size / 2 to 0.0, size / 2 to 200.0)))
            run(p, 4.0)
            val weight = size * size * 1e-4 * 9.8
            assertEquals(weight, p.tension("r")!!, weight * 0.02, "a mark $size across")
            assertTrue(p.ropeEnds("r")!!.second.y < 206, "a mark $size across stretched its rope to ${p.ropeEnds("r")}")
        }
        // two marks in a chain: the upper rope carries both
        val chain = DrawingPhysics(scene(el("nail", "rectangle", -500.0, 0.0, 10.0, 10.0, locked), el("m", "rectangle", 0.0, 100.0, 100.0, 100.0), el("n", "rectangle", 0.0, 300.0, 100.0, 100.0),
            rope("r", null, "m", 50.0 to 0.0, 50.0 to 100.0), rope("s", "m", "n", 50.0 to 200.0, 50.0 to 300.0)))
        run(chain, 4.0)
        assertEquals(9.8, chain.tension("s")!!, 0.3)
        assertEquals(19.6, chain.tension("r")!!, 0.4) // both marks, and nothing for the lower rope
        assertEquals(null, chain.tension("m"))
    }

    /** A swing never comes back above where it was let go, and dies away. */
    @Test
    fun aSwingLosesHeightAndSettles() {
        val p = DrawingPhysics(scene(el("nail", "rectangle", -900.0, 0.0, 10.0, 10.0, locked), el("m", "rectangle", 200.0, 170.0, 80.0, 60.0), rope("r", null, "m", 0.0 to 0.0, 200.0 to 200.0)))
        val start = p.y("m")
        var highest = start
        repeat(25 * 60) { p.step(1.0 / 60); highest = minOf(highest, p.y("m")) }
        assertTrue(highest > start - 1, "rose from $start to $highest")
        val (x, y, _) = p.pose("m")!!
        var moved = 0.0
        repeat(60) { p.step(1.0 / 60); moved = maxOf(moved, hypot(p.pose("m")!!.first - x, p.y("m") - y)) }
        assertTrue(moved < 12, "still moving by $moved after 25 seconds")
    }

    @Test
    fun aRopeSnapsAboveItsLimitAndHangsFromItsOtherEnd() {
        val scene = scene(el("floor", "rectangle", 0.0, 700.0, 600.0, 20.0, locked), el("m", "rectangle", 0.0, 200.0, 100.0, 100.0), rope("r", null, "m", 50.0 to 0.0, 50.0 to 200.0))
        val strong = DrawingPhysics(scene, options = DrawingGravityOptions(breakAt = 12.0))
        run(strong, 4.0)
        assertTrue(strong.y("m") < 260)
        val weak = DrawingPhysics(scene, options = DrawingGravityOptions(breakAt = 8.0))
        run(weak, 4.0)
        assertEquals(650.0, weak.y("m"), 2.0)
        assertEquals(0.0, weak.tension("r")!!, 0.1)
        val (a, b) = weak.ropeEnds("r")!!
        assertEquals(0f, a.y)
        assertEquals(200.0, b.y.toDouble(), 10.0)
        val after = weak.applyTo(scene)
        assertEquals(JsonNull, after["r"]!!["endBinding"])
        assertEquals(scene["r"]!!["endBinding"], weak.restore(after)["r"]!!["endBinding"])
    }

    @Test
    fun aPenStrokeBetweenTwoMarksIsARope() {
        val stroke = rope("s", null, null, *slack, type = "freedraw", extra = mapOf("pressures" to JsonArray(listOf(0.1, 0.3, 0.5, 0.7, 0.9).map { JsonPrimitive(it) })))
        val scene = scene(*posts(), stroke)
        val p = DrawingPhysics(scene)
        assertEquals(setOf("s"), p.ropeIds)
        run(p, 3.0)
        val after = p.applyTo(scene)["s"]!!
        assertEquals((after["points"] as JsonArray).size, (after["pressures"] as JsonArray).size)
        // one that leads nowhere is still a solid thing that falls
        val loose = DrawingPhysics(scene(*posts(), rope("s", null, null, 100.0 to 100.0, 300.0 to 200.0, type = "freedraw")))
        assertEquals(emptySet(), loose.ropeIds)
        assertTrue("s" in loose.bodies)
    }

    @Test
    fun restoreIsExact() {
        val curved = mapOf("roundness" to JsonNull, "elbowed" to JsonPrimitive(true))
        val scene = scene(*posts(), rope("r", "left", "right", *slack, extra = curved), el("block", "ellipse", 260.0, -60.0, 80.0, 60.0, "angle" to JsonPrimitive(0.3)),
            rope("s", "left", "right", 100.0 to 110.0, 300.0 to 400.0, 500.0 to 110.0), rope("pen", null, null, 95.0 to 90.0, 300.0 to 300.0, 505.0 to 90.0, type = "freedraw"))
        val p = DrawingPhysics(scene)
        run(p, 2.0)
        val after = p.applyTo(scene)
        assertEquals(JsonPrimitive(false), after["r"]!!["elbowed"])
        val back = p.restore(after)
        val stamps = setOf("version", "versionNonce", "updated")
        for (e in scene.live) assertEquals(JsonObject(e - stamps), JsonObject(back[e.string("id")!!]!! - stamps))
    }

    @Test
    fun aMarkDrawnWhileItRunsJoinsInWhenItIsLeftAlone() {
        var scene = scene(el("floor", "rectangle", 0.0, 700.0, 600.0, 20.0, locked), el("m", "rectangle", 0.0, 200.0, 100.0, 100.0), rope("r", null, "m", 50.0 to 0.0, 50.0 to 200.0))
        val p = DrawingPhysics(scene)
        run(p, 1.0)
        // drawn a bit bigger every tenth of a second: not yet
        for (k in 1..10) {
            scene = scene.withElement(el("new", "rectangle", 300.0, 100.0, 5.0 * k, 5.0 * k))
            repeat(6) { p.sync(scene); p.step(1.0 / 60) }
            assertTrue("new" !in p.bodies)
        }
        // then a mark hung from the one that is hanging already
        scene = scene.withElements(listOf(el("low", "rectangle", 0.0, 400.0, 100.0, 50.0), rope("t", "m", "low", 50.0 to 300.0, 50.0 to 400.0)))
        repeat(240) { p.sync(scene); p.step(1.0 / 60) }
        assertEquals(675.0, p.y("new"), 2.0)
        assertEquals(setOf("r", "t"), p.ropeIds)
        assertTrue(p.y("low") < 440, "the new mark hangs at ${p.y("low")}")
        assertEquals(14.7, p.tension("t")!! + 9.8, 0.4)
        assertEquals(14.7, p.tension("r")!!, 0.4)
    }

    @Test
    fun aDrawingFarFromTheOriginBehavesTheSame() {
        fun hang(x: Double): Double {
            val p = DrawingPhysics(scene(el("nail", "rectangle", x - 200, 0.0, 10.0, 10.0, locked), el("m", "rectangle", x, 200.0, 100.0, 100.0), rope("r", null, "m", x + 50 to 0.0, x + 50 to 200.0)))
            run(p, 3.0)
            return p.tension("r")!!
        }
        assertEquals(hang(0.0), hang(80_000.0), 0.02)
    }

    @Test
    fun aSettledDrawingStandsStillUntilSomethingChanges() {
        val scene = scene(*posts(), rope("r", "left", "right", *slack), el("block", "rectangle", 260.0, 60.0, 80.0, 60.0), el("floor", "rectangle", 0.0, 700.0, 600.0, 20.0, locked))
        val p = DrawingPhysics(scene)
        run(p, 1.0)
        assertFalse(p.isSettled)
        run(p, 24.0)
        assertTrue(p.isSettled)
        val pull = p.tension("r")!!
        val before = p.pose("block")
        run(p, 1.0)
        assertEquals(before, p.pose("block"))
        assertEquals(pull, p.tension("r"))
        p.sync(scene.withElement(scene["r"]!!.with("isDeleted" to JsonPrimitive(true))))
        assertFalse(p.isSettled)
        run(p, 3.0)
        assertEquals(670.0, p.y("block"), 2.0)
    }

    /** Two still posts with a slack rope: it weighs a good deal, being made to catch things, and none of that is a load. */
    @Test
    fun anEmptyRopePullsWithNothingAndHolds() {
        fun marks(y: Double) = scene(*posts(), rope("r", "left", "right", *slack), el("block", "rectangle", 260.0, y, 80.0, 60.0), el("floor", "rectangle", 0.0, 700.0, 600.0, 20.0, locked))
        for (limit in listOf(20.0, 1.0)) {
            val p = DrawingPhysics(marks(600.0), options = DrawingGravityOptions(breakAt = limit))
            run(p, 6.0)
            assertEquals(0.0, p.tension("r")!!, 0.05)
            assertEquals(500f, p.ropeEnds("r")!!.second.x, "breakAt = $limit")
        }
        // with the block in it, each half of the rope holds half its weight, along the slope it leaves the post at
        val p = DrawingPhysics(marks(60.0))
        run(p, 15.0)
        val (a, b) = p.ropePath("r")!!.let { it[0] to it[1] }
        val sine = (b.y - a.y) / hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
        val expected = 0.48 * 9.8 / (2 * sine)
        assertEquals(expected, p.tension("r")!!, expected * 0.1)
    }

    /** A rope much heavier than either mark it joins does not decide which of them goes down. */
    @Test
    fun aLongRopesWeightDoesNotTipThePulley() {
        val p = DrawingPhysics(scene(
            el("floor", "rectangle", 0.0, 1500.0, 900.0, 20.0, locked), el("peg", "ellipse", 350.0, 200.0, 100.0, 100.0, locked),
            el("a", "rectangle", 200.0, 500.0, 100.0, 60.0), el("b", "rectangle", 510.0, 900.0, 80.0, 60.0),
            rope("r", "a", "b", 250.0 to 500.0, 250.0 to 250.0, 300.0 to 180.0, 400.0 to 150.0, 500.0 to 180.0, 550.0 to 250.0, 550.0 to 900.0),
        ))
        run(p, 4.0)
        assertTrue(p.y("a") > 600, "the heavier mark, on the shorter side, is at ${p.y("a")}")
    }

    /** A box dragged by hand stays with the hand, before and after the drawing settles, and then swings from there. */
    @Test
    fun aDraggedBoxGoesWithTheHandAndSwingsFromThere() {
        val arrow = el("link", "arrow", 100.0, 60.0, 100.0, 100.0, "points" to pts(0.0 to 0.0, 100.0 to 100.0),
            "customData" to buildJsonObject {
                put("fieldStart", buildJsonObject { put("box", JsonPrimitive("top")) })
                put("fieldEnd", buildJsonObject { put("box", JsonPrimitive("bottom")) })
            })
        val frames = mapOf("top" to Rect(50.0, 0.0, 100.0, 60.0), "bottom" to Rect(150.0, 160.0, 100.0, 60.0))
        val p = DrawingPhysics(scene(arrow), frames, DrawingGravityOptions(pinnedBoxes = setOf("top")))
        fun drag(id: String, to: Rect) {
            val from = p.boxFrames()[id]!!
            for (k in 1..20) {
                val f = Rect(from.x + (to.x - from.x) * k / 20, from.y + (to.y - from.y) * k / 20, to.w, to.h)
                p.moveBox(id, f)
                repeat(2) { p.step(1.0 / 60) }
                val now = p.boxFrames()[id]!!
                assertEquals(f.x, now.x, 1e-3); assertEquals(f.y, now.y, 1e-3)
                val (a, b) = p.ropeEnds("link")!!
                val end = if (id == "top") a else b
                assertEquals(f.x + 50, end.x.toDouble(), 1e-3); assertEquals(f.y + if (id == "top") 60.0 else 0.0, end.y.toDouble(), 1e-3)
            }
        }
        fun hangsBelow(x: Double, y: Double) {
            var seconds = 0
            while (!p.isSettled && seconds++ < 120) run(p, 1.0)
            assertTrue(p.isSettled, "still swinging: ${p.boxFrames()}")
            val f = p.boxFrames()["bottom"]!!
            assertEquals(x, f.x + 50, 3.0); assertEquals(y + hypot(100.0, 100.0), f.y, 4.0)
        }
        run(p, 0.5)
        drag("bottom", Rect(60.0, 120.0, 100.0, 60.0)) // while it swings
        hangsBelow(100.0, 60.0)
        drag("bottom", Rect(0.0, 150.0, 100.0, 60.0)) // once it is still
        hangsBelow(100.0, 60.0)
        drag("bottom", Rect(400.0, 500.0, 100.0, 60.0)) // further than the arrow reaches
        hangsBelow(100.0, 60.0)
        drag("top", Rect(250.0, 100.0, 100.0, 60.0)) // the one that does not fall takes the other along
        assertEquals(Rect(250.0, 100.0, 100.0, 60.0), p.boxFrames()["top"])
        hangsBelow(300.0, 160.0)
        assertEquals(frames, p.originalBoxFrames())
    }
}
