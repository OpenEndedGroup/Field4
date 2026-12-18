package afield.geometry.path

import afield.math.linalg.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GaussianSkinTest {
    private fun v(x: Double, y: Double) = Vec3(x.toFloat(), y.toFloat(), 0f)
    private val handles = listOf(v(0.0, 0.0), v(100.0, 0.0), v(50.0, 80.0))

    @Test
    fun weightsAddUpToOneAndFavourTheNearestHandle() {
        for (weighting in SkinWeights.values()) {
            val skin = GaussianSkin(handles, 40.0, weighting)
            for (p in listOf(v(10.0, 5.0), v(60.0, 30.0), v(500.0, -300.0))) {
                val w = skin.weights(p)
                assertEquals(1.0, w.sum(), 1e-9)
            }
            val w = skin.weights(v(10.0, 5.0))
            assertTrue(w[0] > w[1] && w[0] > w[2], "$weighting: ${w.toList()}")
        }
    }

    @Test
    fun aGaussianKernelOwnsItsNeighbourhoodMoreThanInverseDistance() {
        // Halfway between a handle and the next, at a quarter of the way: a narrow Gaussian gives
        // nearly everything to the near handle; Shepard's weights leave the far ones a real share.
        val p = v(25.0, 0.0)
        val gauss = GaussianSkin(handles, 15.0).weights(p)
        val shepard = GaussianSkin(handles, 15.0, SkinWeights.INVERSE_DISTANCE).weights(p)
        assertTrue(gauss[0] > 0.99, gauss.toList().toString())
        assertTrue(shepard[0] < 0.95, shepard.toList().toString())
    }

    @Test
    fun theBindPoseAndACommonMoveGiveTheShapeBackOrMoved() {
        val skin = GaussianSkin(handles, 40.0)
        val shape = FLine().apply { moveTo(10, 10); lineTo(40, 60); lineTo(90, 5) }
        val same = skin.pose(shape, handles)
        val moved = skin.pose(shape, handles.map { v(it.x + 7.0, it.y - 3.0) })
        shape.nodes.zip(same.nodes).forEach { (a, b) -> assertEquals(0.0, a.storage.last().distance(b.storage.last()).toDouble(), 1e-3) }
        shape.nodes.zip(moved.nodes).forEach { (a, b) ->
            assertEquals(a.storage.last().x + 7f, b.storage.last().x, 1e-3f)
            assertEquals(a.storage.last().y - 3f, b.storage.last().y, 1e-3f)
        }
    }

    @Test
    fun aHandleCarriesAndTurnsWhatIsNearIt() {
        val skin = GaussianSkin(handles, 10.0)
        // Turn the first handle a quarter about Z and move it; a point right by it turns with it.
        val poses = listOf(HandlePose.turned(v(0.0, 50.0), Math.PI / 2), HandlePose(handles[1]), HandlePose(handles[2]))
        val q = skin.deform(v(3.0, 0.0), poses)
        assertEquals(0.0, q.x.toDouble(), 1e-3)
        assertEquals(53.0, q.y.toDouble(), 1e-3)
        // The far handle's own point does not move.
        assertEquals(0.0, skin.deform(handles[1], poses).distance(handles[1]).toDouble(), 1e-3)
    }

    @Test
    fun fittingWidthsRecoversTheWidthsThatMadeTheTargets() {
        val truth = GaussianSkin(handles, listOf(25.0, 60.0, 35.0))
        val points = (0..10).flatMap { i -> (0..8).map { j -> v(i * 10.0, j * 10.0) } }
        val poses = listOf(
            listOf(HandlePose(v(0.0, -20.0)), HandlePose(v(120.0, 10.0)), HandlePose.turned(v(50.0, 90.0), 0.4)),
            listOf(HandlePose.turned(v(-10.0, 0.0), -0.3), HandlePose(handles[1]), HandlePose(v(40.0, 60.0))),
        )
        val examples = poses.map { it to points.map { p -> truth.deform(p, it) } }
        val start = GaussianSkin(handles, 40.0)
        val fitted = start.fitWidths(points, examples)
        assertTrue(fitted.error(points, examples) < start.error(points, examples) * 1e-3)
        fitted.widths.zip(truth.widths).forEach { (f, t) -> assertEquals(t, f, t * 0.05) }
    }
}
