package afield.simulation.optics

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FilmShotsTest {
    private val figure = ShotFigure.standing()
    private val eyeY = figure.landmarks.getValue(BodyLandmark.Eyes)[1]

    /** A level camera at eye height, [distance] in front of the figure, with a lens of [focal] (sensor height 1). */
    private fun level(distance: Double, focal: Double = 2.0, roll: Double = 0.0) =
        SensorCamera(y = eyeY, z = -distance, lookY = eyeY, lookZ = 0.0, sensorDistance = focal, rollDegrees = roll)

    /** The distance at which a level camera at eye height puts the frame's bottom edge at body fraction [cut]. */
    private fun distanceForCut(cut: Double, focal: Double = 2.0) = (eyeY - cut * 1.75) * 2 * focal

    @Test
    fun everyShotSizeFromAnEyeLevelCamera() {
        val expected = mapOf(
            0.35 to ShotSize.MediumWide,
            0.6 to ShotSize.Medium,
            0.76 to ShotSize.MediumCloseUp,
            0.84 to ShotSize.CloseUp,
            0.9 to ShotSize.ExtremeCloseUp,
        )
        for ((cut, size) in expected) {
            val name = nameShot(level(distanceForCut(cut, focal = 6.0), focal = 6.0), figure)!!
            assertEquals(size, name.size, "cut at $cut: $name")
            assertEquals(cut, name.cut, 1e-6)
            assertEquals(ShotAngle.EyeLevel, name.angle)
        }
    }

    @Test
    fun wideShotsAreNamedByHowMuchOfTheFrameTheBodyFills() {
        // Aimed at the waist, so the feet are in: the body fills 1.75 · focal / distance of the frame.
        fun aimed(distance: Double) = nameShot(SensorCamera(y = 1.0, z = -distance, lookY = 1.0, lookZ = 0.0, sensorDistance = 2.0), figure)!!
        assertEquals(ShotSize.Full, aimed(6.0).size)
        assertEquals(ShotSize.Wide, aimed(12.0).size)
        assertEquals(ShotSize.ExtremeWide, aimed(30.0).size)
    }

    @Test
    fun everyAngleByTheCamerasHeightAboveTheEyes() {
        fun from(elevationDegrees: Double): ShotName {
            val e = elevationDegrees * PI / 180
            val r = 4.0
            return nameShot(SensorCamera(y = eyeY + r * sin(e), z = -r * cos(e), lookY = 1.0, lookZ = 0.0, sensorDistance = 1.0), figure)!!
        }
        assertEquals(ShotAngle.EyeLevel, from(0.0).angle)
        assertEquals(ShotAngle.High, from(30.0).angle)
        assertEquals(ShotAngle.BirdsEye, from(75.0).angle)
        assertEquals(ShotAngle.Low, from(-25.0).angle)
        assertEquals(ShotAngle.WormsEye, from(-70.0).angle)
        // Straight down still names a shot.
        val overhead = nameShot(SensorCamera(y = 8.0, z = 0.0, lookY = 0.0, lookZ = 0.0, sensorDistance = 1.0), figure)!!
        assertEquals(ShotAngle.BirdsEye, overhead.angle)
    }

    @Test
    fun aRolledCameraIsDutchAndKeepsItsSize() {
        val d = distanceForCut(0.6, focal = 6.0)
        val straight = nameShot(level(d, focal = 6.0), figure)!!
        val tilted = nameShot(level(d, focal = 6.0, roll = 20.0), figure)!!
        assertEquals(false, straight.dutch)
        assertEquals(true, tilted.dutch)
        assertEquals(straight.size, tilted.size)
        assertEquals("medium shot, eye level, Dutch", tilted.toString())
    }

    @Test
    fun noSubjectNoName() {
        // Facing away, and pointed off to the side.
        assertNull(nameShot(SensorCamera(y = eyeY, z = -4.0, lookY = eyeY, lookZ = -8.0), figure))
        assertNull(nameShot(SensorCamera(y = eyeY, z = -4.0, lookX = 6.0, lookY = eyeY, lookZ = 0.0), figure))
    }

    /** The dolly zoom: distance and focal length changed together keep the subject the same size, so the name holds. */
    @Test
    fun aDollyZoomKeepsTheShotSize() {
        val cuts = [2.0, 3.0, 5.0, 8.0].map { focal -> nameShot(level(distanceForCut(0.6, focal), focal), figure)!!.cut }
        for (c in cuts) assertEquals(0.6, c, 1e-6)
    }

    /** The roll turns the picture: a horizontal line through the frame's middle comes out tilted by the roll. */
    @Test
    fun rollTiltsTheHorizon() {
        val camera = SensorCamera(y = 1.0, z = -5.0, lookY = 1.0, lookZ = 0.0, rollDegrees = 30.0)
        val c = camera.toCamera(-1.0, 1.0, 0.0)
        assertEquals(-30.0, kotlin.math.atan2(c[1], c[0]) * 180 / PI, 1e-6)
        assertEquals(50.0, SensorCamera(sensorDistance = 50.0 / 24).equivalentFocalLength, 1e-9)
    }

    @Test
    fun aFrameFromAPoseDetectorCanBeNamedDirectly() {
        // Pixel rows of a 1080-row still with the frame cutting at the chest.
        val rows = mapOf(
            BodyLandmark.HeadTop to 80.0, BodyLandmark.Eyes to 260.0, BodyLandmark.Chin to 420.0,
            BodyLandmark.Shoulders to 560.0, BodyLandmark.Waist to 1800.0, BodyLandmark.Knees to 2600.0, BodyLandmark.Feet to 3400.0,
        )
        val size = shotSizeInFrame(rows.mapValues { 1 - it.value / 1080 })
        assertEquals(ShotSize.MediumCloseUp, size)
        assertTrue(ShotSize.entries.size == 8)
    }
}
