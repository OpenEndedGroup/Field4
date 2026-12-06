package afield.geometry.terrain

import afield.geometry.mesh.isWatertight
import afield.geometry.path.FLine
import afield.graphics.render.thickness
import afield.math.linalg.vec
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The light passes of shaded relief (`Relief.kt`) on synthetic terrain whose answer is known. */
class ReliefTest {

    // a sharp cone on a flat plain at height 0.1, peak 1.0 at the centre, radius 12
    private fun cone(size: Int = 81): Heightmap = Heightmap(size, size, FloatArray(size * size) { k ->
        val r = hypot(k % size - size / 2.0, k / size - size / 2.0)
        (0.1 + 0.9 * (1.0 - r / 12.0).coerceAtLeast(0.0)).toFloat()
    })

    @Test
    fun aConeCastsItsShadowAwayFromTheSun() {
        val map = cone()
        // sun in the west (azimuth 270), low: the shadow must lie east of the cone, never west
        val relief = Relief(map, ReliefStyle(sunAzimuth = 270.0, sunAltitude = 20.0, sunSize = 0.0, zScale = 10.0))
        val c = map.width / 2
        fun shadow(i: Int, j: Int) = relief.shadows[j * map.width + i]
        assertEquals(0f, shadow(c + 16, c), "the plain just east of the cone is in shadow")
        assertEquals(1f, shadow(c - 16, c), "the plain west of the cone is lit")
        assertEquals(1f, shadow(c, c + 16), "the plain south of the cone is lit")
        assertEquals(1f, shadow(c, c - 16), "the plain north of the cone is lit")
        // shadow length: peak 9 units above the plain, at 20 degrees, reaches about 9 / tan(20°) ≈ 24.7
        assertEquals(0f, shadow(c + 22, c), "shadow reaches past the foot of the cone")
        assertEquals(1f, shadow(c + 28, c), "and ends about 9 / tan(20°) beyond the peak")
    }

    @Test
    fun aNorthSunCastsSouthAndSlopeLightFacesIt() {
        val map = cone()
        val relief = Relief(map, ReliefStyle(sunAzimuth = 0.0, sunAltitude = 20.0, sunSize = 0.0))
        val c = map.width / 2
        // north is up the map (smaller row): the shadow falls to larger rows
        assertEquals(0f, relief.shadows[(c + 16) * map.width + c])
        assertEquals(1f, relief.shadows[(c - 16) * map.width + c])
        // the north face of the cone faces the sun more squarely than its south face
        assertTrue(relief.lambert[(c - 6) * map.width + c] > relief.lambert[(c + 6) * map.width + c])
    }

    @Test
    fun aSoftSunGivesAPenumbra() {
        val map = cone()
        val relief = Relief(map, ReliefStyle(sunAzimuth = 270.0, sunAltitude = 20.0, sunSize = 8.0))
        val c = map.width / 2
        val row = (c + 14..c + 60).map { relief.shadows[c * map.width + it] }
        assertTrue(row.any { it > 0.05f && it < 0.95f }, "some cells see part of the sun: $row")
    }

    @Test
    fun aPitSeesLessSkyThanARidge() {
        val n = 61
        // a sinusoidal landscape: a ridge along column 15, a pit at column 45
        val map = Heightmap(n, n, FloatArray(n * n) { k ->
            val x = k % n
            val y = k / n
            val ridge = 0.5 * maxOf(0.0, 1.0 - abs(x - 15) / 8.0)
            val pit = -0.4 * maxOf(0.0, 1.0 - hypot(x - 45.0, y - 30.0) / 8.0)
            (0.5 + ridge + pit).toFloat()
        })
        val relief = Relief(map, ReliefStyle(zScale = 20.0, aoRadius = 20.0))
        val ao = relief.ambientOcclusion
        val ridge = ao[30 * n + 15]
        val pit = ao[30 * n + 45]
        val flatOpen = ao[5 * n + 55]
        assertTrue(pit < ridge, "pit $pit sees less sky than the ridge $ridge")
        assertTrue(ridge > 0.99f, "the ridge crest sees all the sky: $ridge")
        assertTrue(pit < 0.6f, "the pit floor is closed in: $pit")
        assertTrue(flatOpen > 0.95f, "open flat ground is unoccluded: $flatOpen")
    }

    @Test
    fun theSameSunKeepsAmbientOcclusion() {
        val relief = Relief(cone())
        val moved = relief.withSun(90.0)
        assertTrue(relief.ambientOcclusion === moved.ambientOcclusion)
    }

    @Test
    fun theMapExtentFollowsCropsAndResamples() {
        // a fake terrarium-style extent: tile (134, 94) at zoom 8, Corsica
        val geo = MapExtent.ofTiles(8, 134, 94)
        val map = Heightmap(256, 256, FloatArray(256 * 256), 0.0, geo)
        val ajaccio = vec(8.7369, 41.9192)
        val p = map.project(ajaccio.x.toDouble(), ajaccio.y.toDouble())
        val cropped = map.cropped(8, 0, 200, 200)
        val q = cropped.project(ajaccio.x.toDouble(), ajaccio.y.toDouble())
        assertEquals(p.x - 8, q.x, 1e-3f)
        assertEquals(p.y, q.y, 1e-3f)
        val half = cropped.resized(100, 100)
        val r = half.project(ajaccio.x.toDouble(), ajaccio.y.toDouble())
        assertEquals(q.x * 99.0 / 199.0, r.x.toDouble(), 1e-3)
        // round trip
        val back = half.geo!!.lonLatAt(r.x.toDouble(), r.y.toDouble())
        assertEquals(ajaccio.x, back.x, 1e-4f)
        assertEquals(ajaccio.y, back.y, 1e-4f)
    }

    @Test
    fun normalisingKeepsTheTrueHeightScale() {
        val geo = MapExtent.ofTiles(8, 134, 94)
        val map = Heightmap(4, 4, FloatArray(16) { it * 100f }, 0.0, geo) // 0..1500 m
        val n = map.normalized()
        assertEquals(1500.0, n.geo!!.metresPerUnit, 1e-6)
        assertEquals(map.trueZScale() * 1500.0, n.trueZScale(), 1e-6)
    }

    @Test
    fun linesDrawOverTheRelief() {
        val relief = Relief(cone(), ReliefStyle())
        val plain = relief.image(ReliefLayer.LIGHT, 2.0)
        val road = FLine().moveTo(5.0, 5.0).lineTo(70.0, 5.0).also { it.thickness = 2.0 }
        val drawn = relief.image(ReliefLayer.LIGHT, 2.0, listOf(road))
        assertEquals(plain.width, drawn.width)
        val k = 11 * plain.width + 60
        assertTrue(plain.pixels[k] != drawn.pixels[k], "the road changed the pixels under it")
    }

    @Test
    fun theBlockIsClosedCentredAndUpright() {
        val map = cone(41)
        val block = map.reliefBlock(zScale = 10.0, base = 3.0)
        assertTrue(block.isWatertight(), "the block is a closed solid")
        var top = -1e9f
        var low = 1e9f
        var topX = 0f
        var topZ = 0f
        for (i in 0 until block.vertexCount) {
            if (block.y(i) > top) { top = block.y(i); topX = block.x(i); topZ = block.z(i) }
            low = minOf(low, block.y(i))
        }
        assertEquals((map[20, 20] * 10.0).toFloat(), top, 1e-4f, "the highest sample stands at height x zScale")
        assertEquals(0f, topX, 1e-4f, "the peak is at the centre")
        assertEquals(0f, topZ, 1e-4f)
        assertEquals(-3f, low, 1e-4f, "the floor is base below the sea")
    }

    @Test
    fun rgbaBytesFollowThePixels() {
        val img = afield.ui.visualization.RasterImage(intArrayOf(0xFF102030.toInt(), 0x80405060.toInt()), 2, 1)
        val b = img.rgba()
        assertEquals(listOf(0x10, 0x20, 0x30, 0xFF, 0x40, 0x50, 0x60, 0x80), (0 until 8).map { b.get(it).toInt() and 255 })
    }
}
