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

    /**
     * Two frames from the films bundled with fieldcv, with the landmark heights MediaPipe's heavy pose
     * model gave for them (nose, eye, mouth, shoulder, hip, knee, ankle, toe; image y, 0 at the top).
     */
    @Test
    fun mediaPipeLandmarksFromFilmStills() {
        fun pose(nose: Double, eye: Double, mouth: Double, shoulder: Double, hip: Double, knee: Double, ankle: Double, toe: Double) =
            List(33) { i ->
                val y = when (i) {
                    in 1..6 -> eye; 9, 10 -> mouth; 11, 12 -> shoulder; 23, 24 -> hip; 25, 26 -> knee
                    27, 28 -> ankle; in 29..32 -> toe; else -> nose
                }
                doubleArrayOf(0.5, y)
            }
        // Ballet mécanique, the swing: the frame cuts just below the hips.
        val swing = poseLandmarkHeights(pose(0.43, 0.42, 0.47, 0.58, 0.92, 1.18, 1.4, 1.51))
        assertEquals(ShotSize.Medium, shotSizeInFrame(swing))
        // Muybridge, woman dancing: the whole figure, most of the frame high.
        val muybridge = poseLandmarkHeights(pose(0.22, 0.21, 0.23, 0.27, 0.47, 0.64, 0.81, 0.84))
        assertEquals(ShotSize.Full, shotSizeInFrame(muybridge))
    }

    @Test
    fun aStillsAngleComesFromHowTheBodyLeans() {
        // An upright body: shoulders 0.5 m above the hips. Leaning its top 0.2 m towards the camera reads as a camera above.
        fun world(lean: Double) = List(33) { i ->
            when (i) {
                11, 12 -> doubleArrayOf(0.0, -0.5, -lean)
                else -> doubleArrayOf(0.0, 0.0, 0.0)
            }
        }
        val pose = List(33) { i ->
            val y = when (i) { in 1..6 -> 0.2; 9, 10 -> 0.25; 11, 12 -> 0.35; 23, 24 -> 0.7; 25, 26 -> 0.85; else -> if (i >= 27) 1.3 else 0.22 }
            doubleArrayOf(0.5, y)
        }
        assertEquals(ShotAngle.EyeLevel, nameFrame(pose, world(0.0))!!.angle)
        assertEquals(ShotAngle.High, nameFrame(pose, world(0.2))!!.angle)
        assertEquals(ShotAngle.Low, nameFrame(pose, world(-0.2))!!.angle)
        assertNull(nameFrame(pose)!!.angle)
        assertEquals(ShotSize.MediumWide, nameFrame(pose)!!.size)
    }

    @Test
    fun invisibleLandmarksDoNotMoveTheCut() {
        // Night of the Living Dead, shot 3: MediaPipe sees the head and shoulders, and puts the hidden
        // hips below the frame but the hidden knees inside it, so the raw cut lands near the knees.
        val pose = List(33) { i ->
            val y = when (i) { in 1..6 -> 0.39; 9, 10 -> 0.46; 11, 12 -> 0.6; 23, 24 -> 1.17; 25, 26 -> 0.88; else -> if (i >= 27) 1.22 else 0.4 }
            doubleArrayOf(0.5, y)
        }
        val seen = List(33) { i -> if (i <= 12) 0.95 else 0.02 }
        assertEquals(ShotSize.MediumWide, nameFrame(pose)!!.size)
        val named = nameFrame(pose, visibility = seen)!!
        assertEquals(ShotSize.Medium, named.size)
        assertEquals(BodyLandmark.Waist.heightFraction, named.cut, 1e-9)
        // Eyes MediaPipe is unsure of: no name.
        assertNull(nameFrame(pose, visibility = List(33) { 0.3 }))
    }

    @Test
    fun anglesFromTheFrameAgreeOrAreUncertain() {
        assertEquals(ShotAngle.EyeLevel, shotAngleFromCues(cameraPitch = 2.0, headPitch = -9.0))
        assertEquals(ShotAngle.High, shotAngleFromCues(cameraPitch = 25.0, headPitch = null))
        assertEquals(ShotAngle.Low, shotAngleFromCues(cameraPitch = null, headPitch = -30.0))
        assertNull(shotAngleFromCues(cameraPitch = -30.0, headPitch = -8.0))
        assertNull(shotAngleFromCues(cameraPitch = null, headPitch = null))
    }

    /** A pose with the eyes, mouth, shoulders, hips, knees and feet at these image rows (`0` the top), centred at [x]. */
    private fun rows(eye: Double, mouth: Double, shoulder: Double, hip: Double, knee: Double, foot: Double, x: Double = 0.5) =
        List(33) { i ->
            val y = when (i) {
                in 1..6 -> eye; 9, 10 -> mouth; 11, 12 -> shoulder; 23, 24 -> hip; 25, 26 -> knee
                in 27..32 -> foot; else -> eye + 0.01
            }
            doubleArrayOf(x, y)
        }

    /** Head and shoulders seen, everything from the hips down hidden (MediaPipe's visibility under one half). */
    private val upperSeen = List(33) { i -> if (i <= 12) 0.95 else 0.05 }

    /**
     * Seated behind a table: the head and shoulders are seen, and MediaPipe puts the hidden hips, knees
     * and feet inside the frame, behind the table. Read as they are, the feet are in the frame and it
     * is a full shot; the joints are occluded, not cut by the frame, so the cut is extrapolated from the
     * eyes and shoulders with the standing proportions, where the frame's edge would cross a standing body.
     */
    @Test
    fun aSeatedFigureBehindATableIsOccludedNotCut() {
        val pose = rows(eye = 0.15, mouth = 0.22, shoulder = 0.35, hip = 0.7, knee = 0.85, foot = 0.95)
        assertEquals(ShotSize.Full, nameFrame(pose)!!.size)
        val named = nameFrame(pose, visibility = upperSeen)!!
        assertTrue(named.occluded)
        // Eyes at 0.85 and shoulders at 0.65 of the frame: 0.115 of the body is 0.2 of the frame, so the
        // bottom edge is 0.65 · 0.575 below the shoulders' 0.82.
        assertEquals(0.82 - 0.65 * (0.935 - 0.82) / 0.2, named.cut, 1e-9)
        assertEquals(ShotSize.Medium, named.size)
        assertEquals(emptySet(), named.edges)
    }

    /** The same figure with the hidden joints below the frame: cut by the frame, read where they are. */
    @Test
    fun aBodyCutByTheFrameEdgeIsNotOccluded() {
        val pose = rows(eye = 0.15, mouth = 0.22, shoulder = 0.35, hip = 1.1, knee = 1.5, foot = 1.9)
        val named = nameFrame(pose, visibility = upperSeen)!!
        assertEquals(false, named.occluded)
        assertEquals(frameCut(poseLandmarkHeights(pose)), named.cut)
        assertEquals(ShotSize.Medium, named.size)
        assertTrue(FrameEdge.Bottom in named.edges)
        // A hidden hip just inside the bottom edge, within the margin, is cut there too.
        val atEdge = nameFrame(rows(0.15, 0.22, 0.35, 0.97, 1.3, 1.7), visibility = upperSeen)!!
        assertEquals(false, atEdge.occluded)
    }

    @Test
    fun edgesTheFigureTouches() {
        val pose = rows(eye = 0.15, mouth = 0.22, shoulder = 0.35, hip = 1.1, knee = 1.5, foot = 1.9, x = 0.9).toMutableList()
        pose[12] = doubleArrayOf(1.08, 0.35)
        assertEquals(setOf(FrameEdge.Right, FrameEdge.Bottom), frameEdges(pose, upperSeen))
        assertEquals(setOf(FrameEdge.Right, FrameEdge.Bottom, FrameEdge.Left), frameEdges(pose, upperSeen, doubleArrayOf(0.01, 0.1, 1.0, 1.0)))
        // Eyes high in the frame put the top of the head above it: the top edge is reported, the size is the cut's.
        val forehead = rows(eye = 0.06, mouth = 0.14, shoulder = 0.55, hip = 1.4, knee = 1.8, foot = 2.2)
        val named = nameFrame(forehead, visibility = upperSeen)!!
        assertTrue(FrameEdge.Top in named.edges)
        assertTrue(named.size < ShotSize.CloseUp, "${named.size}")
    }

    /** A large shoulder cut by the left edge in the foreground, and the person the shot is of, framed. */
    @Test
    fun overTheShoulderIsNamedByTheFramedFigure() {
        val near = rows(eye = 0.1, mouth = 0.2, shoulder = 0.5, hip = 1.4, knee = 1.9, foot = 2.4, x = 0.1).toMutableList()
        near[11] = doubleArrayOf(-0.15, 0.5)
        val far = rows(eye = 0.3, mouth = 0.34, shoulder = 0.45, hip = 1.05, knee = 1.4, foot = 1.8, x = 0.65)
        val seen = List(33) { 0.95 }
        val alone = nameFramePeople([near])!!
        assertEquals(false, alone.overShoulder)
        val shot = nameFramePeople([near, far], [seen, seen])!!
        assertTrue(shot.overShoulder)
        assertEquals(nameFrame(far, visibility = seen)!!.size, shot.size)
        assertEquals(ShotSize.Medium, shot.size)
    }
}
