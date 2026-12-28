package afield.ai.learning

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Exact geometry, kernel moments and analytic targets beneath the learned reverse process. */
class ManifoldGeometryTest {

  @Test
  fun sphereExpLogAndInverseTransportRoundTrip() {
    val sphere = SphereManifold(radius = 2.0)
    val random = Random(41)
    repeat(40) {
      val x = sphere.sampleUniform(random)
      val v = sphere.randomTangent(x, random, 0.6)
      val time = 0.5
      val moved = sphere.exp(x, v, time)
      assertArrayClose(v.map { it * time }.toDoubleArray(), sphere.log(x, moved.point), 2e-9)
      assertEquals(2.0, vectorNorm(moved.point), 2e-12)
      assertEquals(vectorNorm(v), vectorNorm(moved.tangent), 2e-9)
      assertTrue(abs(vectorDot(moved.point, moved.tangent)) < 2e-9)

      val back = sphere.inverseExp(moved.point, moved.tangent, time)
      assertArrayClose(x, back.point, 2e-9)
      assertArrayClose(v, back.tangent, 2e-9)
    }
  }

  @Test
  fun sphereLogHandlesCoincidentAndAntipodalPoints() {
    val sphere = SphereManifold()
    val north = doubleArrayOf(0.0, 0.0, 1.0)
    val south = doubleArrayOf(0.0, 0.0, -1.0)
    assertArrayClose(DoubleArray(3), sphere.log(north, north), 0.0)
    val cutLocus = sphere.log(north, south)
    assertEquals(PI, vectorNorm(cutLocus), 1e-12)
    assertTrue(abs(vectorDot(north, cutLocus)) < 1e-12)
    assertArrayClose(south, sphere.exp(north, cutLocus).point, 1e-12)

    // The small-angle branch must retain the displacement rather than dividing by a zero speed.
    val tangent = doubleArrayOf(1e-9, 0.0, 0.0)
    val moved = sphere.exp(north, tangent)
    assertArrayClose(tangent, sphere.log(north, moved.point), 1e-15)
  }

  @Test
  fun torusExpLogUsesTheShortestWayAcrossTheSeam() {
    val torus = FlatTorusManifold()
    val start = doubleArrayOf(PI - 0.05, -2.0)
    val tangent = doubleArrayOf(0.2, 0.3)
    val moved = torus.exp(start, tangent)
    assertTrue(moved.point[0] < -PI + 0.2, "the first coordinate should cross the periodic seam")
    assertArrayClose(tangent, torus.log(start, moved.point), 1e-12)
    val back = torus.inverseExp(moved.point, moved.tangent)
    assertArrayClose(start, back.point, 1e-12)
    assertArrayClose(tangent, back.tangent, 0.0)

    val random = Random(42)
    repeat(40) {
      val x = torus.sampleUniform(random)
      val v = torus.randomTangent(x, random, 0.8)
      val y = torus.exp(x, v, 0.4)
      assertArrayClose(v.map { it * 0.4 }.toDoubleArray(), torus.log(x, y.point), 1e-11)
    }
  }

  @Test
  fun tangentOuKernelHasItsClosedFormMeanAndVariance() {
    val sphere = SphereManifold()
    val point = doubleArrayOf(0.0, 0.0, 1.0)
    val initial = TangentState(point, doubleArrayOf(0.4, -0.25, 0.0))
    val gamma = 0.7
    val time = 0.4
    val sigma = 0.9
    val count = 12_000
    val random = Random(43)
    val mean = DoubleArray(3)
    val second = DoubleArray(3)
    repeat(count) {
      val next = tangentOuStep(sphere, initial, gamma, time, sigma, random)
      assertArrayClose(point, next.point, 0.0)
      assertTrue(abs(vectorDot(next.point, next.tangent)) < 1e-12)
      for (d in 0 until 3) {
        mean[d] += next.tangent[d] / count
        second[d] += next.tangent[d] * next.tangent[d] / count
      }
    }

    val decay = exp(-gamma * time)
    val variance = sigma * sigma * (1.0 - exp(-2.0 * gamma * time))
    for (d in 0 until 2) {
      assertEquals(decay * initial.tangent[d], mean[d], 0.012, "OU mean component $d")
      val observed = second[d] - mean[d] * mean[d]
      assertEquals(variance, observed, 0.015, "OU variance component $d")
    }
    assertEquals(0.0, mean[2], 1e-12, "there is no radial tangent component")
    assertEquals(0.0, second[2], 1e-12)
  }

  @Test
  fun forwardPathsAreSeededAndEveryStateStaysOnTheManifold() {
    val schedule = SplittingSchedule(steps = 24, totalTime = 3.0, friction = 0.8, noise = 0.7)
    for (manifold in listOf(SphereManifold(), FlatTorusManifold())) {
      val start = manifold.sampleUniform(Random(44))
      val a = forwardSplit(manifold, start, schedule, Random(45))
      val b = forwardSplit(manifold, start, schedule, Random(45))
      assertEquals(schedule.steps + 1, a.size)
      for (i in a.indices) {
        assertTrue(a[i].point.contentEquals(b[i].point))
        assertTrue(a[i].tangent.contentEquals(b[i].tangent))
        assertEquals(0.0, manifold.constraintError(a[i].point), 1e-12)
        val tangent = manifold.projectTangent(a[i].point, a[i].tangent)
        assertArrayClose(tangent, a[i].tangent, 1e-11)
        assertTrue(a[i].tangent.all { it.isFinite() })
      }
    }
  }

  @Test
  fun sphericalTargetMatchesItsAnalyticMomentAndNormalizedDensity() {
    val sphere = SphereManifold()
    val kappa = 4.0
    val target =
        SphereMixtureTarget(sphere, listOf(SphereMode(doubleArrayOf(0.0, 0.0, 1.0), kappa)))
    val samples = target.samples(6_000, 46)
    val meanZ = samples.sumOf { it[2] } / samples.size
    assertEquals(1.0 / tanh(kappa) - 1.0 / kappa, meanZ, 0.02)

    // Midpoint integration in (polar angle, azimuth), including the spherical area element.
    val nTheta = 72
    val nPhi = 144
    var integral = 0.0
    for (i in 0 until nTheta) {
      val theta = (i + 0.5) * PI / nTheta
      for (j in 0 until nPhi) {
        val phi = (j + 0.5) * 2.0 * PI / nPhi
        val point = doubleArrayOf(sin(theta) * cos(phi), sin(theta) * sin(phi), cos(theta))
        integral += target.density(point) * sin(theta) * (PI / nTheta) * (2.0 * PI / nPhi)
      }
    }
    assertEquals(1.0, integral, 0.002)
    assertEquals(
        1.0,
        UniformManifoldTarget(sphere).density(doubleArrayOf(1.0, 0.0, 0.0)) * sphere.area,
        1e-12,
    )
  }

  @Test
  fun toroidalTargetMatchesItsCircularCharacteristicAndNormalizedDensity() {
    val torus = FlatTorusManifold()
    val centre = doubleArrayOf(0.4, -0.8)
    val deviation = doubleArrayOf(0.3, 0.5)
    val target = TorusMixtureTarget(torus, listOf(TorusMode(centre, deviation)))
    val samples = target.samples(6_000, 47)
    val meanCos = samples.sumOf { cos(it[0]) } / samples.size
    val meanSin = samples.sumOf { sin(it[0]) } / samples.size
    val attenuation = exp(-deviation[0] * deviation[0] / 2.0)
    assertEquals(attenuation * cos(centre[0]), meanCos, 0.02)
    assertEquals(attenuation * sin(centre[0]), meanSin, 0.02)

    val n = 80
    var integral = 0.0
    for (i in 0 until n) for (j in 0 until n) {
      val point = doubleArrayOf(-PI + (i + 0.5) * 2.0 * PI / n, -PI + (j + 0.5) * 2.0 * PI / n)
      integral += target.density(point) * torus.area / (n * n)
    }
    assertEquals(1.0, integral, 1e-6)
    assertEquals(
        1.0,
        UniformManifoldTarget(torus).density(doubleArrayOf(0.0, 0.0)) * torus.area,
        1e-12,
    )
  }

  @Test
  fun energyDistancePenalizesWrongMixtureWeightsEvenWhenSupportMatches() {
    val torus = FlatTorusManifold()
    val first = TorusMode(doubleArrayOf(-1.2, -0.6), doubleArrayOf(0.3, 0.35))
    val second = TorusMode(doubleArrayOf(1.2, 0.7), doubleArrayOf(0.3, 0.35))
    val target =
        TorusMixtureTarget(torus, listOf(first.copy(weight = 0.8), second.copy(weight = 0.2)))
    val wrong =
        TorusMixtureTarget(torus, listOf(first.copy(weight = 0.2), second.copy(weight = 0.8)))
    val heldOut = target.samples(350, 48)
    val anotherExact = target.samples(350, 49)
    val wrongWeights = wrong.samples(350, 50)
    val exactDistance = manifoldEnergyDistance(torus, anotherExact, heldOut)
    val wrongDistance = manifoldEnergyDistance(torus, wrongWeights, heldOut)
    assertTrue(
        wrongDistance > 2.0 * exactDistance + 0.01,
        "wrong mode weights should be visible: exact $exactDistance, wrong $wrongDistance",
    )
  }

  private fun assertArrayClose(expected: DoubleArray, actual: DoubleArray, tolerance: Double) {
    assertEquals(expected.size, actual.size)
    for (i in expected.indices) {
      assertEquals(
          expected[i],
          actual[i],
          tolerance,
          "array component $i: expected ${expected.toList()}, got ${actual.toList()}",
      )
    }
  }
}
