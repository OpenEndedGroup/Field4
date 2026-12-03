package afield.geometry.kinematics

import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.icosphereMesh
import afield.geometry.mesh.signedVolume
import afield.geometry.mesh.surfaceArea
import afield.geometry.mesh.topology
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GrowingShellTest {
    private val seed = icosphereMesh(subdivisions = 2)

    private fun assertClosedSphere(mesh: TriMesh) {
        val topology = mesh.topology()
        assertTrue(topology.isWatertight)
        assertTrue(topology.isConsistentlyOriented)
        assertEquals(2, topology.eulerCharacteristic)
    }

    @Test
    fun growthSplitsEdgesAndKeepsAClosedSphere() {
        val shell = GrowingShell(seed, edgeTarget = 0.3)
        val start = shell.triangleCount
        repeat(30) { step ->
            shell.smooth(0.2)
            if (step % 2 == 0) shell.measureCurvature(0.4)
            shell.grow(0.02, 0.5)
            shell.buckle(spacing = 0.6)
            if (step % 3 == 2) shell.remesh()
        }
        val mesh = shell.mesh()
        assertClosedSphere(mesh)
        assertTrue(shell.triangleCount > start)
        assertTrue(mesh.surfaceArea() > 1.3 * seed.surfaceArea())
        assertFalse(shell.saturated)
    }

    @Test
    fun theVolumeFollowsThePowerOfTheArea() {
        val shell = GrowingShell(seed, edgeTarget = 0.3)
        repeat(40) { step ->
            shell.grow(0.01, 0.0)
            shell.buckle(spacing = 0.0, volumeExponent = 0.0, iterations = 3)
            if (step % 4 == 3) shell.remesh()
        }
        assertEquals(seed.signedVolume(), shell.mesh().signedVolume(), 0.05 * seed.signedVolume())
    }

    @Test
    fun theVertexLimitStopsGrowthInsteadOfCoarsening() {
        val shell = GrowingShell(seed, edgeTarget = 0.2, vertexLimit = seed.vertexCount + 10)
        shell.grow(0.6, 0.0)
        shell.remesh()
        assertTrue(shell.saturated)
        assertEquals(seed.vertexCount + 10, shell.vertexCount)
        repeat(20) { shell.buckle(spacing = 0.0, iterations = 4) }
        val before = shell.mesh().surfaceArea()
        shell.grow(0.6, 0.0)
        repeat(20) { shell.buckle(spacing = 0.0, iterations = 4) }
        assertClosedSphere(shell.mesh())
        assertEquals(before, shell.mesh().surfaceArea(), 0.05 * before)
    }

    @Test
    fun laplacianSmoothingPullsASpikeIn() {
        val positions = seed.positions.copyOf()
        for (axis in 0..2) positions[axis] *= 1.6f
        val spiked = TriMesh(positions, seed.indices)
        val shell = GrowingShell(spiked, edgeTarget = 0.3)
        shell.smooth(0.5, iterations = 3)
        val tip = shell.mesh().position(0).length()
        assertTrue(tip < 1.3f)
    }
}
