package afield.geometry.terrain

import afield.geometry.path.FLine
import afield.graphics.render.color
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The hatch generator of the engraved atlas (`Engraving.kt`) on heightmaps whose answer is known. */
class EngravingTest {

    // a cone: land everywhere inside radius 40, height falling linearly from the centre
    private fun cone(size: Int = 101): Heightmap = Heightmap(size, size, FloatArray(size * size) { k ->
        val x = k % size - size / 2.0
        val y = k / size - size / 2.0
        (1.0 - hypot(x, y) / 50.0).coerceAtLeast(0.0).toFloat()
    }, seaLevel = 0.2)

    private fun points(f: FLine) = f.nodes.map { it.to }

    @Test
    fun flatGroundGetsNoHachures() {
        val flat = Heightmap(60, 60, FloatArray(3600) { 0.5f }, seaLevel = 0.1)
        val (h, c) = hatch(flat)
        assertEquals(0, h.size)
        assertEquals(0, c.size)
    }

    @Test
    fun hachuresRunDownhillAndStayOnLand() {
        val map = cone()
        val (h, _) = hatch(map)
        assertTrue(h.size > 50, "a lit cone should carry hachures, got ${h.size}")
        for (f in h) {
            val p = points(f)
            val first = map.at(p.first().x.toDouble(), p.first().y.toDouble())
            val last = map.at(p.last().x.toDouble(), p.last().y.toDouble())
            assertTrue(last < first, "a hachure runs down the fall line")
            assertTrue(p.all { map.at(it.x.toDouble(), it.y.toDouble()) > map.seaLevel }, "no hachure enters the sea")
        }
    }

    @Test
    fun theShadedSideIsDenserThanTheLitSide() {
        val map = cone()
        val (h, _) = hatch(map)
        // light from the north-west (up-left): the south-east flank is in shadow
        val shadowed = h.count { val p = points(it).first(); p.x > 50 && p.y > 50 }
        val lit = h.count { val p = points(it).first(); p.x < 50 && p.y < 50 }
        assertTrue(shadowed > lit * 2, "shadowed $shadowed vs lit $lit")
    }

    @Test
    fun hachuresStandInRowsOnTheContours() {
        val map = cone()
        val style = EngravingStyle()
        val (h, _) = hatch(map, style)
        // every stroke starts on a contour and ends within one interval below it
        for (f in h) {
            val p = points(f)
            val top = map.at(p.first().x.toDouble(), p.first().y.toDouble())
            val k = Math.round((top - map.seaLevel) / style.contourInterval)
            assertEquals(map.seaLevel + k * style.contourInterval, top, 0.01, "a hachure starts on a contour")
            val bottom = map.at(p.last().x.toDouble(), p.last().y.toDouble())
            assertTrue(top - bottom <= style.contourInterval, "a hachure ends before the next contour down")
        }
    }

    @Test
    fun everyAlongSpacesPointsEvenly() {
        val line = [afield.math.linalg.vec(0.0, 0.0), afield.math.linalg.vec(10.0, 0.0)]
        val pts = everyAlong(line, 2.0)
        assertEquals([1.0, 3.0, 5.0, 7.0, 9.0], pts.map { it.x.toDouble() })
    }

    @Test
    fun crossHatchingOnlyOnSteepSlopes() {
        val map = cone()
        // the cone's slope is 1/50 per unit, 0.4 after relief 20: below the default threshold of 2.5
        assertEquals(0, hatch(map).second.size)
        assertTrue(hatch(map, EngravingStyle(crossHatchSlope = 0.3)).second.isNotEmpty())
    }

    @Test
    fun ripplesFollowTheCoastOutToSea() {
        val e = engrave(cone(), EngravingStyle(ripples = 3))
        assertTrue(e.coast.isNotEmpty())
        assertTrue(e.ripples.isNotEmpty())
        // every ripple point lies outside the coast (radius 40)
        for (f in e.ripples) for (p in points(f)) assertTrue(hypot(p.x - 50.5, p.y - 50.5) > 40.0)
    }

    @Test
    fun seaDistanceIsZeroOnLandAndGrowsOffshore() {
        val d = seaDistance(cone())
        assertEquals(0.0, d[50, 50])
        assertTrue(d[95, 50] > d[92, 50])
    }

    @Test
    fun drapeLiftsStrokesOntoTheTerrain() {
        val map = cone()
        val line = FLine().apply { moveTo(50.0, 50.0); lineTo(95.0, 50.0) }
        val draped = drape(listOf(line), map, zScale = 10.0, lift = 0.0).single()
        val top = draped.nodes.first().to
        val offshore = draped.nodes.last().to
        assertEquals(50.0, top.x.toDouble(), 1e-4)
        assertEquals(50.0, top.z.toDouble(), 1e-4)
        assertEquals((map[50, 50] - map.seaLevel) * 10.0, top.y.toDouble(), 1e-3)
        assertEquals(0.0, offshore.y.toDouble(), 1e-6, "the sea is held at sea level")
    }

    @Test
    fun fadedScalesOpacityAndColourZeroIsPaper() {
        val line = FLine().apply { moveTo(0.0, 0.0); lineTo(1.0, 1.0) }
        assertEquals(0.25f, faded(listOf(line), 0.25).single().color.w, 1e-6f)
        val map = cone()
        val paper = terrainColour(map, 50.0, 98.0, WashStyle.HEIGHTENED, colour = 0.0)
        val sea = terrainColour(map, 50.0, 98.0, WashStyle.HEIGHTENED, colour = 1.0)
        assertTrue(sea.z > sea.x && paper.x > paper.z, "colour 1 is the blue sea, colour 0 the warm paper")
    }
}
