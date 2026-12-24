package afield.simulation.physics

import afield.geometry.path.FLine
import afield.geometry.path.pointInRing2D
import afield.graphics.render.circle
import afield.graphics.render.color
import afield.graphics.render.rect
import afield.graphics.text.layoutText
import afield.graphics.text.toFLines
import afield.graphics.text.typeface
import afield.math.linalg.Vec2
import afield.math.linalg.vec
import org.dyn4j.geometry.Vector2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs [Dyn4jScene]: bodies made from drawn lines, what they do, and what comes back to draw. */
class Dyn4jSceneTest {
    private val dt = 1.0 / 60

    private fun Dyn4jScene.run(seconds: Double) = repeat((seconds * 60).toInt()) { step(dt) }

    private fun FLine.points(): List<Vec2> = nodes.filter { it !is FLine.Close }.map { vec(it.to.x, it.to.y) }

    private fun floor() = FLine().moveTo(-20.0, 10.0).lineTo(20.0, 10.0)

    /** A letter C: a square with a slot cut into its right side. */
    private fun cShape() =
        FLine().moveTo(0, 0).lineTo(3, 0).lineTo(3, 1).lineTo(1, 1).lineTo(1, 2).lineTo(3, 2).lineTo(3, 3).lineTo(0, 3).close()

    @Test
    fun aDrawnBoxFallsAndSettlesOnADrawnFloor() {
        val scene = Dyn4jScene(gravityY = 9.8)
        scene.addLine(floor(), DynBodyKind.STATIC)
        val box = scene.addLine(FLine().rect(1.0, 0.0, 2.0, 1.0))
        scene.run(5.0)
        val state = scene.getBodyState(box)!!
        assertEquals(9.5, state.position.y.toDouble(), 0.02, "half its height above the floor")
        assertEquals(2.0, state.position.x.toDouble(), 0.02, "straight down")
        assertTrue(hypot(state.linearVelocity.x.toDouble(), state.linearVelocity.y.toDouble()) < 1e-3, "at rest: $state")
        val drawn = scene.lineOf(box)!!.points()
        assertEquals(10.0, drawn.maxOf { it.y }.toDouble(), 0.02, "the drawn line sits on the floor")
    }

    @Test
    fun whatComesBackIsTheDrawnLineTurnedAboutItsCentreOfMass() {
        val scene = Dyn4jScene()
        val shape = cShape() + vec(5.0, 5.0)
        shape.color = vec(1.0, 0.5, 0.0, 1.0)
        val h = scene.addLine(shape)
        assertEquals(shape.points(), scene.lineOf(h)!!.points(), "unmoved, it is the line as drawn")

        // The centroid of the C: a 3x3 square less a 2x1 slot centred at (2, 1.5).
        val cx = 5 + (9 * 1.5 - 2 * 2.0) / 7
        val before = scene.getBodyState(h)!!.position
        assertEquals(cx, before.x.toDouble(), 1e-5)
        scene.setBodyVelocity(h, 0.0, 0.0, 2.0)
        scene.run(1.0)
        val state = scene.getBodyState(h)!!
        assertEquals(cx, state.position.x.toDouble(), 1e-4, "spinning in place")
        assertTrue(abs(state.angleRad) > 1.5)
        val c = cos(state.angleRad)
        val s = sin(state.angleRad)
        val now = scene.lineOf(h)!!
        for ((p, q) in shape.points().zip(now.points())) {
            val dx = p.x - before.x
            val dy = p.y - before.y
            assertEquals(state.position.x + c * dx - s * dy, q.x.toDouble(), 1e-4)
            assertEquals(state.position.y + s * dx + c * dy, q.y.toDouble(), 1e-4)
        }
        assertEquals(shape.nodes.size, now.nodes.size, "same nodes, closing node included")
        assertEquals(shape.color, now.color)
    }

    @Test
    fun aConcaveLineKeepsItsSlot() {
        val scene = Dyn4jScene(gravityY = 9.8)
        val c = scene.addLine(cShape(), DynBodyKind.STATIC)
        val ball = scene.addLine(FLine().circle(2.0, 1.5, 0.3))
        scene.run(3.0)
        val p = scene.getBodyState(ball)!!.position
        assertEquals(1.7, p.y.toDouble(), 0.03, "the ball lies on the lower arm, inside the slot")
        val body = scene.world.bodies[0]
        val outline = cShape().points()
        for (i in 0..34) for (j in 0..34) {
            val x = -0.23 + i * 0.1
            val y = -0.23 + j * 0.1
            assertEquals(pointInRing2D(outline, x, y), body.contains(Vector2(x, y)), "solid at ($x, $y)")
        }
        assertEquals(7.0, bodyArea(scene, c), 1e-6)
    }

    /** The area of the body's fixtures, which its mass is at density 1. */
    private fun bodyArea(scene: Dyn4jScene, handle: DynBodyHandle): Double {
        val at = scene.allBodyStates().indexOfFirst { it.handle == handle }
        return scene.world.bodies[at].fixtures.sumOf { it.shape.createMass(1.0).mass }
    }

    @Test
    fun curvesKeepTheirShapeAtAnyScale() {
        for (radius in [0.05, 1.0, 100.0]) {
            val scene = Dyn4jScene()
            val h = scene.addLine(FLine().circle(0.0, 0.0, radius))
            assertEquals(1.0, bodyArea(scene, h) / (PI * radius * radius), 1e-5, "a drawn circle is a true one, radius $radius")
            val egg = scene.addLine(FLine().circle(0.0, 0.0, radius) * vec(1.0, 2.0))
            assertEquals(2.0, bodyArea(scene, egg) / (PI * radius * radius), 0.02, "radius $radius")
        }
    }

    @Test
    fun holesFillInSeparatePiecesTravelTogetherAndCrossingsAreSolid() {
        val scene = Dyn4jScene()
        val ring = scene.addLine(FLine().circle(0.0, 0.0, 1.0).circle(0.0, 0.0, 0.5))
        assertEquals(PI, bodyArea(scene, ring), 0.05, "a hole is filled in")
        val pair = scene.addLine(FLine().rect(0.0, 0.0, 1.0, 1.0).rect(3.0, 0.0, 1.0, 1.0))
        assertEquals(2.0, bodyArea(scene, pair), 1e-6)
        assertEquals(2.0, scene.getBodyState(pair)!!.position.x.toDouble(), 1e-5)
        val bow = scene.addLine(FLine().moveTo(0, 0).lineTo(2, 2).lineTo(2, 0).lineTo(0, 2).close())
        assertEquals(2.0, bodyArea(scene, bow), 1e-6, "a bow tie is its two triangles")
        val triangle = [vec(0, 0), vec(1, 0), vec(0, 1)]
        scene.addBody(DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Concave(triangle)))
    }

    @Test
    fun everyLetterBecomesABodyWithAnArea() {
        val scene = Dyn4jScene(gravityY = 9.8)
        val text = "Sphinx of black quartz, judge my vow! 0123456789 & @ % ?"
        val letters = layoutText(text, typeface("SansSerif", 100.0)).toFLines().map { it * 0.01 }
        assertEquals(text.count { it != ' ' }, letters.size)
        val handles = letters.map { scene.addLine(it) }
        handles.forEach { assertTrue(bodyArea(scene, it) > 0.001) }
        scene.addLine(FLine().rect(-20.0, 10.0, 120.0, 1.0), DynBodyKind.STATIC)
        repeat(4 * 240) { scene.step(1.0 / 240) }
        val lowest = scene.lines().dropLast(1).maxOf { l -> l.points().maxOf { it.y } }
        assertTrue(lowest < 10.05, "nothing went through the floor: $lowest")
    }

    @Test
    fun anOpenLineCatchesThingsButCannotMove() {
        val scene = Dyn4jScene(gravityY = 9.8)
        val bowl = FLine().moveTo(-4.0, 0.0).cubicTo(-4.0, 6.0, 4.0, 6.0, 4.0, 0.0)
        scene.addLine(bowl, DynBodyKind.STATIC)
        val ball = scene.addLine(FLine().circle(-3.0, 0.0, 0.3))
        var lowest = 0.0
        repeat(12 * 60) {
            scene.step(dt)
            lowest = maxOf(lowest, scene.getBodyState(ball)!!.position.y.toDouble())
        }
        // The curve's lowest point is at y = 4.5.
        assertEquals(4.2, lowest, 0.05, "it rolls along the curve, not on a lid across its top")
        assertFailsWith<IllegalArgumentException> { scene.addLine(bowl) }
        assertFailsWith<IllegalArgumentException> { scene.addLine(FLine()) }
        assertEquals(2, scene.allBodyStates().size, "a refused line leaves nothing behind")
    }

    @Test
    fun aFastBallDoesNotPassThroughAWire() {
        val scene = Dyn4jScene(gravityY = 9.8)
        scene.addLine(FLine().moveTo(-20.0, 10.0).lineTo(100.0, 10.0), DynBodyKind.STATIC)
        val balls = (0 until 40).map { scene.addLine(FLine().circle(it * 1.5, -10 - it * 0.037, 0.1)) }
        scene.run(6.0)
        for (b in balls) assertEquals(9.9, scene.getBodyState(b)!!.position.y.toDouble(), 0.02)
    }

    @Test
    fun aRemovedHandleIsHarmless() {
        val scene = Dyn4jScene(gravityY = 9.8)
        scene.addLine(floor(), DynBodyKind.STATIC)
        val gone = scene.addLine(FLine().rect(0.0, 9.0, 1.0, 1.0))
        val rider = scene.addLine(FLine().rect(0.0, 8.0, 1.0, 1.0))
        scene.run(2.0)
        assertTrue(scene.removeBody(gone))
        assertFalse(scene.removeBody(gone))
        assertNull(scene.getBodyState(gone))
        assertNull(scene.lineOf(gone))
        val before = scene.allBodyStates()
        scene.setBodyTransform(gone, 1.0, 1.0, 1.0)
        scene.setBodyVelocity(gone, 1.0, 1.0, 1.0)
        scene.applyForce(gone, 1.0, 1.0)
        scene.applyImpulse(gone, 1.0, 1.0)
        scene.applyTorque(gone, 1.0)
        assertEquals(before, scene.allBodyStates())
        assertTrue(scene.addLine(FLine().rect(9.0, 0.0, 1.0, 1.0)).id > rider.id, "ids are not reused")
        scene.run(2.0)
        assertEquals(9.5, scene.getBodyState(rider)!!.position.y.toDouble(), 0.03, "what stood on it wakes and falls")
        assertEquals(3, scene.lines().size)
        scene.clearBodies()
        assertEquals(0, scene.lines().size)
        assertEquals(0, scene.world.bodyCount)
    }

    @Test
    fun aStaticBodyGivenAVelocityIsAMotorAndZerosPutALineBack() {
        val scene = Dyn4jScene(gravityY = 9.8)
        val paddle = scene.addLine(FLine().rect(-2.0, 1.0, 4.0, 0.3), DynBodyKind.STATIC)
        val ball = scene.addLine(FLine().circle(-1.5, 0.5, 0.3))
        repeat(60) {
            scene.setBodyVelocity(paddle, 0.0, 0.0, 1.0)
            scene.step(dt)
        }
        val state = scene.getBodyState(paddle)!!
        assertEquals(1.0, state.angleRad, 1e-6, "it turns at the speed it is given, whatever leans on it")
        assertEquals(0.0, state.position.x.toDouble(), 1e-6)
        assertEquals(1.15, state.position.y.toDouble(), 1e-6, "and does not fall")
        assertTrue(abs(scene.getBodyState(ball)!!.angleRad) > 0.1, "it set the ball rolling")
        scene.setBodyTransform(ball, 0.0, 0.0, 0.0)
        assertEquals(FLine().circle(-1.5, 0.5, 0.3).points(), scene.lineOf(ball)!!.points())
    }

    @Test
    fun changingGravityWakesWhatHasSettled() {
        val scene = Dyn4jScene(gravityY = 9.8)
        scene.addLine(floor(), DynBodyKind.STATIC)
        val box = scene.addLine(FLine().rect(0.0, 9.0, 1.0, 1.0))
        scene.run(3.0)
        assertTrue(scene.world.bodies[1].isAtRest)
        scene.world.setGravity(0.0, -9.8)
        scene.run(1.0)
        assertTrue(scene.getBodyState(box)!!.position.y < 7f)
    }

    @Test
    fun aShapeGivenAsNumbersHasNoLineToDraw() {
        val scene = Dyn4jScene()
        val h = scene.addBody(DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Box(1.0, 1.0), x = 3.0))
        assertNull(scene.lineOf(h))
        assertNotNull(scene.getBodyState(h))
        assertEquals(0, scene.lines().size)
        // For a centred box the translation is the centre of mass, so a position round-trips.
        scene.setBodyTransform(h, 7.0, 2.0, 0.5)
        assertEquals(vec(7.0, 2.0), scene.getBodyState(h)!!.position)
        val corner = scene.addBody(
            DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Polygon([vec(0, 0), vec(2, 0), vec(2, 2), vec(0, 2)])),
        )
        scene.setBodyTransform(corner, 7.0, 2.0, 0.0)
        assertEquals(vec(8.0, 3.0), scene.getBodyState(corner)!!.position, "a loop drawn off its origin does not")
        assertFailsWith<IllegalStateException> { scene.addBody(DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Polygon(cShape().points()))) }
    }

    /** dyn4j caps a step's movement at 2 units, which is why the docs draw in metres. */
    @Test
    fun aWorldDrawnInPixelsFallsAtTwoUnitsAStep() {
        val scene = Dyn4jScene(gravityY = 980.0)
        val h = scene.addLine(FLine().rect(0.0, 0.0, 50.0, 50.0))
        scene.run(1.0)
        val a = scene.getBodyState(h)!!.position.y
        scene.step(dt)
        assertEquals(2.0, (scene.getBodyState(h)!!.position.y - a).toDouble(), 0.01)
    }

    @Test
    fun anOpenLineWithAThicknessMoves() {
        val scene = Dyn4jScene(gravityY = 9.8)
        scene.addLine(FLine().rect(-5.0, 5.0, 10.0, 1.0), DynBodyKind.STATIC)
        // a table: it lands on its two legs and stands
        val table = scene.addLine(FLine().moveTo(-1, 1).lineTo(-1, 0).lineTo(1, 0).lineTo(1, 1), thickness = 0.1)
        val ball = scene.addLine(FLine().circle(0.0, -1.0, 0.2))
        repeat(4 * 240) { scene.step(1.0 / 240) }
        val nodes = scene.lineOf(table)!!.nodes
        assertEquals(4.95f, nodes[0].to.y, 0.02f)
        assertEquals(3.95f, nodes[1].to.y, 0.02f)
        assertEquals(3.70f, scene.getBodyState(ball)!!.position.y, 0.02f)
    }
}
