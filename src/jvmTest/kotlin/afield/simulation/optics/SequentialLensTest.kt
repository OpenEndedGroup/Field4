package afield.simulation.optics

import afield.math.linalg.Vec4
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SequentialLensTest {
    /** A thick singlet's paraxial focal length is the thick-lens lensmaker's formula, and a very thin one is the thin lens. */
    @Test
    fun singletFocalLengthMatchesTheLensmakersFormula() {
        val (r1, r2, t, n) = listOf(10.0, -15.0, 3.0, 1.5)
        val c1 = 1 / r1
        val c2 = 1 / r2
        val expected = 1 / ((n - 1) * (c1 - c2 + (n - 1) * t * c1 * c2 / n))
        assertEquals(expected, LensPrescription.singlet(r1, r2, t, n, 10.0, 1.0).paraxialFocalLength(), 1e-9)

        val thin = LensPrescription.singlet(r1, r2, 1e-6, n, 10.0, 1.0).paraxialFocalLength()
        assertEquals(1 / ((n - 1) * (c1 - c2)), thin, 1e-4)
        // And a source at 30 comes to focus where the thin lens says.
        assertEquals(1 / (1 / thin - 1 / 30.0), ThinLens.imageDistance(thin, 30.0), 1e-9)
    }

    /** Real rays close to the axis cross the axis at the paraxial focus; rays through the rim cross short of it (spherical aberration). */
    @Test
    fun realRaysNearTheAxisMeetAtTheParaxialFocus() {
        val lens = LensPrescription.singlet(10.0, -15.0, 3.0, 1.5, 20.0, 3.0).focused()
        val near = lens.trace(0.0, 0.0, 0.01)
        assertTrue(abs(near.image!![1]) < 1e-5, "paraxial ray lands at ${near.image!![1]}")
        val rim = lens.trace(0.0, 0.0, 1.0)
        assertTrue(rim.image!![1] < -1e-3, "a positive spherical lens over-bends its rim rays: ${rim.image!![1]}")
    }

    /** One A₄ term on the back face of a spherical singlet cancels its spherical aberration: the docs' asphere figure. */
    @Test
    fun anAsphereTermCorrectsASinglet() {
        fun rms(a4: Double) = LensPrescription(
            "s", listOf(LensSurface(7.0, 3.0, 1.545), LensSurface(-16.0, 8.0, 1.0, asphere = listOf(a4))), 2.5,
        ).focused().rmsSpotRadius(0.0)
        assertTrue(rms(0.0009) < 0.05 * rms(0.0), "spherical ${rms(0.0)} mm vs aspheric ${rms(0.0009)} mm")
    }

    /** The even-asphere sag adds A₄ρ⁴ + A₆ρ⁶ to the conic, and a k = −1 conic is a paraboloid. */
    @Test
    fun evenAsphereSag() {
        val s = LensSurface(2.0, 1.0, 1.5, conic = -1.0, asphere = listOf(0.01, -0.002))
        val rho = 0.7
        assertEquals(rho * rho / 4 + 0.01 * Math.pow(rho, 4.0) - 0.002 * Math.pow(rho, 6.0), s.sag(rho), 1e-12)
        val h = 1e-6
        assertEquals((s.sag(rho + h) - s.sag(rho - h)) / (2 * h), s.slope(rho), 1e-8)
    }

    /** The patent states f = 4 mm for lens system 110; the prescription as transcribed gives that within 1%, and it focuses on its sensor. */
    @Test
    fun smartphoneLensMatchesThePatent() {
        val lens = LensPrescription.smartphone()
        assertEquals(4.0, lens.paraxialFocalLength(), 0.04)
        for (field in listOf(0.0, 20.0, 30.0)) {
            val rms = lens.rmsSpotRadius(field)
            assertTrue(rms < 0.01, "field $field: rms spot $rms mm")
        }
    }

    /** At the same focal length, the triplet's tangential focus at 20° is far further off a flat sensor than the phone lens's at 30°: the flat field the aspheres buy. */
    @Test
    fun smartphoneLensHasTheFlatterField() {
        val phone = LensPrescription.smartphone()
        // Geiser's published triplet is a 50 mm lens; at 4 mm it covers the phone lens's sensor.
        // So scaling it to 50 mm barely changes the published radii.
        assertEquals(23.713, LensPrescription.cookeTriplet(50.0).surfaces[0].radius, 0.25)
        val triplet = LensPrescription.cookeTriplet(4.0)
        assertEquals(4.0, triplet.paraxialFocalLength(), 1e-6)
        // Its published image distance is the paraxial focus to within a few hundredths of a millimetre at 50 mm.
        assertTrue(abs(LensPrescription.cookeTriplet(50.0).focusShift(0.0, tangential = true, eps = 0.01)) < 0.3)
        val tripletShift = abs(triplet.focusShift(20.0, tangential = true))
        val phoneShift = abs(phone.focusShift(30.0, tangential = true))
        assertTrue(tripletShift > 3 * phoneShift, "triplet $tripletShift mm vs phone $phoneShift mm")
    }

    /** Taking the aspheres away blurs the phone lens; the side view draws its elements, stop, sensor and one line per traced ray. */
    @Test
    fun asphereStrengthAndSideView() {
        val phone = LensPrescription.smartphone()
        val spherical = phone.withAsphereStrength(0.0)
        assertTrue(spherical.rmsSpotRadius(28.0) > 5 * phone.rmsSpotRadius(28.0), "spherical ${spherical.rmsSpotRadius(28.0)}, aspheric ${phone.rmsSpotRadius(28.0)}")
        assertEquals(phone.rmsSpotRadius(15.0), phone.withAsphereStrength(1.0).rmsSpotRadius(15.0), 1e-12)
        val lines = phone.sideView(listOf(0.0, 20.0), listOf(Vec4(1f, 1f, 1f, 1f)), scale = 75.0, left = 90.0, axis = 180.0, rays = 5)
        // 6 lens elements + the filter, 2 stop marks, the sensor, and 2 fans of 5 rays.
        assertEquals(7 + 2 + 1 + 10, lines.size)
    }

    /**
     * A thin lens with its stop in contact and no rims: the image falls off as cos⁴ of the field angle.
     * It is thick enough at the middle (0.2 mm) that its faces cross at a height of 6.3 mm, outside the
     * 5 mm stop; any thinner and its own edge would cut the beam.
     */
    @Test
    fun thinLensAtItsStopFallsOffAsCosFourth() {
        val lens = LensPrescription(
            "thin",
            listOf(
                LensSurface(Double.POSITIVE_INFINITY, 0.0, 1.0, stop = true),
                LensSurface(200.0, 0.2, 1.5),
                LensSurface(-200.0, 200.0, 1.0),
            ),
            5.0,
        ).focused()
        assertEquals(PI * 25, lens.pupilArea(0.0, grid = 128), PI * 25 * 0.01)
        for (deg in listOf(10.0, 20.0, 30.0)) {
            val c = cos(deg * PI / 180)
            val ri = lens.relativeIllumination(deg, grid = 128)
            assertEquals(c * c * c * c, ri, 0.02, "at $deg°")
            assertEquals(0.0, lens.vignetting(deg))
        }
        assertTrue(lens.relativeIllumination(30.0, grid = 96) < lens.relativeIllumination(15.0, grid = 96))
    }

    /**
     * Past the triplet's 20° design field, rays far up the front element used to reach a surface
     * *behind* the one before it, through glass that has run out (the element's two faces cross at its
     * edge), and still pass the stop: the beam doubled and relative illumination climbed to 1.6 at 28°.
     * A ray must move forward from one surface to the next, so that light is stopped and the
     * illumination stays below 1 out to 30°. What remains above cos⁴ is the entrance pupil growing off
     * axis (pupil aberration of the glass in front of the stop), which is real.
     */
    @Test
    fun relativeIlluminationStaysBelowOnePastTheDesignField() {
        val triplet = LensPrescription.cookeTriplet(focalLength = 4.0)
        for (deg in listOf(22.0, 24.0, 26.0, 28.0, 30.0)) {
            val ri = triplet.relativeIllumination(deg, grid = 64)
            println("triplet RI at $deg°: $ri")
            assertTrue(ri < 1.0, "triplet RI at $deg°: $ri")
        }
        val area28 = triplet.pupilArea(28.0) / triplet.pupilArea(0.0)
        assertTrue(area28 < 1.4, "pupil area at 28° against the axis: $area28")
    }

    /** Rims on the triplet's outer elements leave the centre alone and cut the beam off axis: vignetting, and darker corners than the bare triplet. */
    @Test
    fun rimsVignetteOffAxisOnly() {
        val bare = LensPrescription.cookeTriplet(50.0)
        val rimmed = LensPrescription(
            "rimmed",
            bare.surfaces.mapIndexed { i, s -> if (i in listOf(0, 1, 5, 6)) s.copy(semiDiameter = 7.0) else s },
            bare.stopSemiDiameter,
        )
        assertEquals(0.0, rimmed.vignetting(0.0))
        assertEquals(1.0, rimmed.pupilArea(0.0) / bare.pupilArea(0.0), 1e-9)
        val v = rimmed.vignetting(15.0)
        assertTrue(v > 0.1, "vignetting at 15°: $v")
        assertTrue(rimmed.relativeIllumination(15.0) < 0.95 * bare.relativeIllumination(15.0))
        // A stopped ray says where, and stops there.
        val r = rimmed.trace(20.0, 0.0, 1.0)
        assertTrue(r.clipped && !r.ok && r.clippedAt in listOf(0, 1, 5, 6), "clipped at ${r.clippedAt}")
        assertEquals(r.clippedAt + 2, r.points.size)
        assertTrue(rimmed.trace(20.0, 0.0, 1.0, clip = false).ok)
    }

    /**
     * The clear semi-apertures are the rims a lens can have without vignetting: they grow with the
     * field, rims just outside them stop almost nothing at 20°, and the outer elements' rims cut to
     * 80% of them, as the cameras explainer's "Rims" figure draws, stop part of the 20° beam and none
     * of the axial one.
     */
    @Test
    fun clearSemiAperturesAreTheRimsThatStopNothing() {
        val bare = LensPrescription.cookeTriplet(50.0)
        val axial = bare.clearSemiApertures(0.0)
        val wide = bare.clearSemiApertures(20.0)
        assertEquals(bare.surfaces.size, wide.size)
        wide.indices.forEach { i ->
            assertTrue(wide[i] > 0.0 && wide[i] >= axial[i] - 1e-9, "surface $i: ${axial[i]} on axis, ${wide[i]} at 20°")
        }
        fun rimmed(fraction: Double, which: Collection<Int> = wide.indices.toList()) = LensPrescription(
            "rimmed",
            bare.surfaces.mapIndexed { i, s -> if (i in which) s.copy(semiDiameter = wide[i] * fraction) else s },
            bare.stopSemiDiameter,
        )
        assertTrue(rimmed(1.01).vignetting(20.0) < 0.02, "rims just outside the clear apertures: ${rimmed(1.01).vignetting(20.0)}")
        val outer = listOf(0, 1, 5, 6)
        assertTrue(rimmed(0.8, outer).vignetting(20.0) > 0.1, "outer rims at 80%: ${rimmed(0.8, outer).vignetting(20.0)}")
        assertEquals(0.0, rimmed(0.8, outer).vignetting(0.0), 1e-9)
    }

    /** A prism in front of the triplet folds the light by 90° without changing its focal length or its spots; uncoated, a low-index prism leaks. */
    @Test
    fun aFoldPreservesTheLens() {
        val triplet = LensPrescription.cookeTriplet(15.0)
        val folded = LensPrescription.periscope(triplet, prismSide = 6.0)
        assertEquals(triplet.paraxialFocalLength(), folded.paraxialFocalLength(), 1e-9)
        assertEquals(triplet.rmsSpotRadius(5.0), folded.rmsSpotRadius(5.0), 1e-6)
        // Drawn folded, the light leaves the prism going up (+y) and reaches the sensor square to how it came in.
        val path = folded.foldedPath(folded.trace(0.0, 0.0, 0.0))
        val a = path[path.size - 2]
        val b = path.last()
        assertEquals(0.0, b[0] - a[0], 1e-9)
        assertTrue(b[1] - a[1] > 10)
        // Two opposite folds make a periscope: out parallel to the way in, shifted sideways.
        val twice = LensPrescription(
            "two folds",
            listOf(
                LensSurface(Double.POSITIVE_INFINITY, 5.0, 1.0, fold = Fold(90.0)),
                LensSurface(Double.POSITIVE_INFINITY, 5.0, 1.0, fold = Fold(-90.0)),
            ) + triplet.surfaces,
            triplet.stopSemiDiameter,
        )
        val p2 = twice.foldedPath(twice.trace(0.0, 0.0, 0.0))
        assertEquals(0.0, p2.last()[1] - p2[p2.size - 2][1], 1e-9)
        assertEquals(5.0, p2.last()[1], 1e-9)
        // 45° of incidence inside n = 1.517 is past the critical angle (41°): total reflection. Inside 1.3 it is not.
        assertTrue(folded.trace(0.0, 0.0, 0.5).ok)
        val leaky = LensPrescription.periscope(triplet, prismSide = 6.0, prismIndex = 1.3)
        assertEquals(1, leaky.trace(0.0, 0.0, 0.5).clippedAt)
        assertTrue(LensPrescription.periscope(triplet, prismSide = 6.0, prismIndex = 1.3, mirrored = true).trace(0.0, 0.0, 0.5).ok)
    }
}
