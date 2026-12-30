package afield.geometry.terrain

import afield.graphics.scene.fabricated.PathTracingRenderer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `ReliefLightCheck.kt`: the comparison the GPU check runs, here against terrain whose light is known
 * without any grid — a cone's shadow by continuous ray casting and a ridge's sky by integrating its
 * skyline in closed form — plus the integrator rewrite the tracer loads.
 */
class ReliefLightCheckTest {

    private val size = 81

    // the cone of ReliefTest: plain at 0.1, peak 1.0 at the centre, radius 12
    private fun coneHeight(x: Double, y: Double) = 0.1 + 0.9 * (1.0 - hypot(x - size / 2.0, y - size / 2.0) / 12.0).coerceAtLeast(0.0)
    private fun cone() = Heightmap(size, size, FloatArray(size * size) { coneHeight((it % size).toDouble(), (it / size).toDouble()).toFloat() })

    /** Lit or not by a point sun, cast through the continuous cone rather than the grid. */
    private fun analyticConeShadow(zScale: Double, azimuth: Double, altitude: Double): FloatArray {
        val dx = sin(Math.toRadians(azimuth)); val dy = -cos(Math.toRadians(azimuth)); val rise = tan(Math.toRadians(altitude))
        return FloatArray(size * size) { k ->
            val x = (k % size).toDouble(); val y = (k / size).toDouble()
            val h0 = coneHeight(x, y) * zScale
            var t = 0.01
            var lit = 1f
            while (t < 60.0) {
                if (coneHeight(x + dx * t, y + dy * t) * zScale > h0 + rise * t + 1e-9) { lit = 0f; break }
                t += 0.01
            }
            lit
        }
    }

    @Test
    fun theShadowMarchAgreesWithAContinuousConeShadow() {
        for ((azimuth, altitude) in listOf(270.0 to 20.0, 315.0 to 30.0, 135.0 to 12.0)) {
            val relief = Relief(cone(), ReliefStyle(sunAzimuth = azimuth, sunAltitude = altitude, sunSize = 0.0, zScale = 10.0))
            val agreement = compareLight(relief.shadows, analyticConeShadow(10.0, azimuth, altitude), size, size, margin = 2)
            println("cone, sun $azimuth/$altitude: $agreement")
            assertTrue(agreement.classAgreement > 0.98, "sun $azimuth/$altitude: $agreement")
        }
    }

    @Test
    fun ambientOcclusionMatchesARidgesSkylineIntegral() {
        // a ridge running north-south down the middle: half-width 6, 0.5 high, on a plain at 0; long
        // enough north-south that the tile's end does not cut the skyline
        val w = 81; val h = 401; val zScale = 10.0
        val map = Heightmap(w, h, FloatArray(w * h) { k -> (0.5 * (1.0 - abs(k % w - 40.0) / 6.0).coerceAtLeast(0.0)).toFloat() })
        val peak = 0.5 * zScale
        fun skyAt(distanceFromFoot: Double): Double {
            // horizon toward azimuth phi is the peak, tan = peak * |cos phi| / (distance to the crest)
            val n = 20000
            var sum = 0.0
            for (s in 0 until n) {
                val c = cos(2 * PI * (s + 0.5) / n)
                val hz = if (c > 0) atan(peak * c / (distanceFromFoot + 6.0)) else 0.0
                sum += 1.0 - sin(hz)
            }
            return sum / n
        }
        for (directions in listOf(16, 64)) {
            val relief = Relief(map, ReliefStyle(zScale = zScale, aoDirections = directions, aoRadius = 400.0))
            val worst = (4..30 step 2).maxOf { d ->
                val i = 40 - 6 - d
                abs(relief.ambientOcclusion[(h / 2) * w + i] - skyAt(d.toDouble()))
            }
            println("ridge sky, $directions directions: worst |Δ| %.4f".format(worst))
            assertTrue(worst < if (directions == 16) 0.02 else 0.01, "$directions directions: worst $worst")
        }
    }

    @Test
    fun theIntegratorRewriteCastsDownAtEverySampleAndReadsBack() {
        val relief = Relief(cone(), ReliefStyle(sunAzimuth = 315.0, sunAltitude = 30.0))
        val sun = relief.sunInBlockSpace()
        assertEquals(1.0, sun[0] * sun[0] + sun[1] * sun[1] + sun[2] * sun[2], 1e-12)
        assertTrue(sun[0] < 0 && sun[1] > 0 && sun[2] < 0, "a north-west sun is west (−x), up and north (−z)")
        val source = reliefLightIntegrator(PathTracingRenderer.packagedIntegrator(), relief, top = 20.0)
        assertTrue("vec4 reliefLight(ivec2 pixel)" in source && "value=reliefLight(pixel)" in source)
        assertTrue("tracePath(origin,normalize(direction)" !in source, "the path call is gone")

        // a readback: all hit, the sun half visible, the sky fully visible
        val n = size * size
        val linear = FloatArray(n * 4) { if (it % 4 == 0) 0.5f else 1f }
        val traced = relief.tracedLight(linear)
        assertTrue(traced.hit.all { it })
        assertEquals(0.5f, traced.sun[0]); assertEquals(1f, traced.sky[n - 1])
        val agreement = compareLight(FloatArray(n) { 1f }, traced.sky, size, size, hit = traced.hit)
        assertEquals(0.0, agreement.meanAbsolute, 1e-9); assertEquals(1.0, agreement.classAgreement)
        val picture = lightDifferenceImage(FloatArray(n) { 1f }, traced.sun, size, size)
        assertEquals(size, picture.width)
        assertEquals(-1, greyImage(traced.sky, size, size).pixels[0], "a fully visible sky is white")
        assertTrue((picture.pixels[0] shr 16 and 255) > (picture.pixels[0] and 255), "too bright reads red")
    }
}
