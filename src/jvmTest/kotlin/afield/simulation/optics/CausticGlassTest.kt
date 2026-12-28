package afield.simulation.optics

import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.isWatertight
import afield.geometry.mesh.reliefMesh
import afield.geometry.mesh.signedVolume
import afield.geometry.mesh.triMeshFromStl
import afield.graphics.scene.fabricated.PathTraceScene
import afield.graphics.scene.fabricated.liveImage
import afield.media.image.Img
import afield.media.image.imgFromFile
import afield.media.image.luma
import afield.media.image.resize
import afield.media.image.toLinear
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * [causticGlass] judged by [traceLight], which follows rays through the finished triangles by Snell's
 * law and shares nothing with the design. The tracer is itself checked first, on a flat pane and on a
 * lens whose focal length is known.
 */
class CausticGlassTest {
    private fun photo(name: String) = imgFromFile("public/docs/assets/holder_dither/$name.jpg").luma().toLinear()

    private fun correlation(a: Img, b: Img): Double {
        val ma = a.data.average()
        val mb = b.data.average()
        var ab = 0.0
        var aa = 0.0
        var bb = 0.0
        for (i in a.data.indices) {
            val x = a.data[i] - ma
            val y = b.data[i] - mb
            ab += x * y; aa += x * x; bb += y * y
        }
        return ab / sqrt(aa * bb)
    }

    private fun accounted(b: LightBeam) = b.through + b.reflected + b.absorbed + b.trapped + b.missed

    /** A relief plate turned to face -z, as [CausticGlass]'s is: flat side to the light. */
    private fun plate(cells: Int, size: Double, height: (Double, Double) -> Double): TriMesh {
        val m = reliefMesh(cells, cells, size, size, 0.0) { x, z -> height(x.toDouble(), z.toDouble()).toFloat() }
        val p = m.positions
        return TriMesh(FloatArray(p.size) { if (it % 3 == 0) p[it] else if (it % 3 == 1) p[it + 1] else -p[it - 1] }, m.indices)
    }

    @Test
    fun aFlatPaneOnlyDimsTheLight() {
        val beam = traceLight(plate(8, 100.0) { _, _ -> 6.0 }, index = 1.5, rays = 400_000)
        // 4% off each face at normal incidence
        assertEquals(0.96 * 0.96, beam.through, 1e-6)
        assertEquals(1.0, accounted(beam), 1e-6)
        val wall = beam.onWall(300.0, 90.0, pixels = 9)
        println("flat pane: ${wall.min()}..${wall.max()}, expected ${0.96 * 0.96}")
        assertTrue(wall.data.all { abs(it - 0.9216) < 0.02 })
        // the same pane, designed: an even picture needs no ripples at all
        val designed = causticGlass(Img.generate(32, 32) { _, _ -> 1f }, resolution = 33)
        assertTrue(designed.relief < 1e-4, "$designed")
    }

    @Test
    fun aLensFocusesWhereItShould() {
        // Flat side to the light, so all the bending is at the sphere: focus at R / (n - 1) from its vertex.
        val radius = 60.0
        val n = 1.5
        val top = 4.0
        val lens = plate(400, 12.0) { x, y -> top - (radius - sqrt(radius * radius - x * x - y * y)) }
        val beam = traceLight(lens, index = n, rays = 200_000)
        val best = (1000..1500).minByOrNull { beam.spotRadius(it / 10.0) }!! / 10.0
        println("lens: smallest spot ${beam.spotRadius(best)} at $best; paraxial focus ${top + radius / (n - 1)}")
        // the edge of a real lens focuses slightly short
        assertEquals(top + radius / (n - 1), best, 1.5)
        assertTrue(beam.spotRadius(best) < beam.spotRadius(20.0) / 40)
        assertEquals(1.0, accounted(beam), 1e-6)
    }

    @Test
    fun glassThrowsItsPicture() {
        val glass = causticGlass(photo("vermeer_face"), resolution = 384)
        val beam = glass.shine(rays = 3_000_000)
        val wall = glass.picture(pixels = 96, beam = beam)
        val want = glass.target.resize(wall.width, wall.height)
        val r = correlation(wall, want)
        val light = wall.data.average() / want.data.average()
        println("$glass\n$beam\ncorrelation $r, light $light of the target's; design error by round ${glass.refinements}")
        assertTrue(r > 0.99, "correlation $r")
        assertEquals(1.0, accounted(beam), 1e-6)
        assertEquals(beam.through, light, 0.005) // everything that got through is in the picture
        assertTrue(glass.refinements.last() < glass.refinements.first() / 100)

        // controls: another face, and the wall in the wrong place
        val other = photo("lincoln").resize(wall.width, wall.height)
        assertTrue(correlation(wall, other) < 0.5)
        assertTrue(correlation(glass.picture(distance = 80.0, pixels = 96, beam = beam), want) < r - 0.1)
        assertTrue(correlation(glass.picture(distance = 500.0, pixels = 96, beam = beam), want) < r - 0.1)
    }

    @Test
    fun leaningLightAndALampNeedTheCorrection() {
        val face = photo("vermeer_face")
        for (light in listOf(LightSource.Parallel(12.0, -8.0), LightSource.Point(400.0, 30.0, 20.0))) {
            fun score(rounds: Int): Double {
                val glass = causticGlass(face, resolution = 256, light = light, refinements = rounds)
                val beam = glass.shine(rays = 1_500_000)
                assertEquals(1.0, accounted(beam), 1e-6)
                assertTrue(beam.absorbed > 0.01, "light that spreads meets the black edges")
                val wall = glass.picture(pixels = 64, beam = beam)
                return correlation(wall, glass.target.resize(wall.width, wall.height))
            }
            val before = score(0)
            val after = score(3)
            println("$light: correlation $before uncorrected, $after corrected")
            assertTrue(after > 0.975 && after > before, "$light: $before -> $after")
        }
    }

    @Test
    fun thePaneIsASolidThatSurvivesAnStlFile() {
        val glass = causticGlass(photo("lincoln"), width = 60.0, distance = 150.0, resolution = 80, thickness = 3.0)
        assertTrue(glass.mesh.isWatertight())
        assertEquals(glass.thickness.data.average() * glass.width * glass.height, glass.mesh.signedVolume(), glass.mesh.signedVolume() * 0.02)
        assertEquals(3.0, glass.thickness.min().toDouble(), 1e-4)
        val file = File.createTempFile("pane", ".stl")
        try {
            glass.saveStl(file)
            assertEquals(glass.mesh.triangleCount, triMeshFromStl(file).triangleCount)
        } finally {
            file.delete()
        }
    }

    @Test
    fun aWallTooCloseIsRefused() {
        val e = assertFailsWith<IllegalArgumentException> {
            causticGlass(photo("vermeer_face"), distance = 14.0, resolution = 64)
        }
        println(e.message)
    }

    /** glass_pictures.md gives the wall of a path-traced room the light [traceLight] lands on it. */
    @Test
    fun thePathTracersWallTakesTheThrownLightAsItIs() {
        val light = causticGlass(photo("lincoln"), resolution = 48).picture(pixels = 24)
        assertTrue(light.max() > 1f, "brighter than white, so a clamp or a gamma curve would show")
        val wall = PathTraceScene().liveImage(light.width, light.height)
        wall.show(light, linear = true)
        for (i in light.data.indices) assertEquals(light.data[i], wall.picture.texture.pixels[4 * i], 0f)
    }
}
