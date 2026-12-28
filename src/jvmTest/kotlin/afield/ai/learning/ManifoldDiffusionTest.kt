package afield.ai.learning

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Learned reverse samplers graded on fresh target draws, never on denoising loss alone. */
class ManifoldDiffusionTest {

  @Test
  fun trainingScoresAndSamplesAreReproducibleAndTangent() {
    val torus = FlatTorusManifold()
    val target =
        TorusMixtureTarget(
            torus,
            listOf(TorusMode(doubleArrayOf(0.3, -0.4), doubleArrayOf(0.4, 0.3))),
        )
    val options =
        ManifoldDiffusionOptions(
            steps = 120,
            batch = 8,
            hidden = intArrayOf(16, 16),
            timeFeatures = 3,
            schedule = SplittingSchedule(steps = 4, totalTime = 2.0),
            seed = 61,
        )
    val training = target.samples(80, 60)
    val first = manifoldDiffusion(torus, training, options)
    val second = manifoldDiffusion(torus, training, options)
    assertTrue(
        first.losses.contentEquals(second.losses),
        "the seed must include Smile's initial weights",
    )
    assertEquals(120, first.losses.size)
    assertTrue(first.parameterCount > 0)

    val a = first.sample(12, seed = 62)
    val b = first.sample(12, seed = 62)
    for (i in a.indices) assertTrue(a[i].contentEquals(b[i]), "sample $i should be reproducible")

    val sphere = SphereManifold()
    val sphereModel =
        manifoldDiffusion(
            sphere,
            listOf(doubleArrayOf(0.0, 0.0, 1.0)),
            options.copy(steps = 2, batch = 2),
        )
    val point = doubleArrayOf(0.0, 0.0, 1.0)
    val score = sphereModel.score(point, doubleArrayOf(0.2, 0.1, 0.0), 0, 0.2)
    assertTrue(abs(vectorDot(point, score)) < 1e-10, "a learned sphere score must be tangent")
    assertFailsWith<IllegalArgumentException> { sphereModel.score(point, DoubleArray(3), 0, 0.0) }
    assertFailsWith<IllegalArgumentException> { first.sample(1, refinements = 0) }
  }

  @Test
  fun learnedSphereReverseBeatsUniformAndAnAmbientFlowLeavesTheSphere() {
    val sphere = SphereManifold()
    val target =
        SphereMixtureTarget(
            sphere,
            listOf(SphereMode(doubleArrayOf(0.0, 0.0, 1.0), concentration = 4.0)),
        )
    val training = target.samples(600, 70)
    val model =
        manifoldDiffusion(
            sphere,
            training,
            ManifoldDiffusionOptions(
                steps = 5000,
                batch = 32,
                schedule = SplittingSchedule(steps = 16, totalTime = 3.0, noise = 0.8),
                seed = 71,
            ),
        )
    val heldOut = target.samples(260, 72)
    val exactReference = target.samples(260, 73)
    val generated = model.sample(260, refinements = 2, sampler = ReverseSampler.SDE, seed = 74)
    val generatedOde = model.sample(260, refinements = 2, sampler = ReverseSampler.ODE, seed = 74)
    val refined = model.sample(260, refinements = 8, sampler = ReverseSampler.SDE, seed = 74)
    val refinedOde = model.sample(260, refinements = 8, sampler = ReverseSampler.ODE, seed = 74)
    val uniform = UniformManifoldTarget(sphere).samples(260, 75)
    val learnedDistance = manifoldEnergyDistance(sphere, generated, heldOut)
    val odeDistance = manifoldEnergyDistance(sphere, generatedOde, heldOut)
    val refinedDistance = manifoldEnergyDistance(sphere, refined, heldOut)
    val refinedOdeDistance = manifoldEnergyDistance(sphere, refinedOde, heldOut)
    val uniformDistance = manifoldEnergyDistance(sphere, uniform, heldOut)
    val finiteFloor = manifoldEnergyDistance(sphere, exactReference, heldOut)
    val meanZ = generated.sumOf { it[2] } / generated.size

    assertEquals(0.0, maximumConstraintError(sphere, generated), 1e-12)
    assertTrue(
        learnedDistance < uniformDistance,
        "learned reverse SDE ($learnedDistance) should beat exact uniform ($uniformDistance); " +
            "ODE $odeDistance, finite-target floor $finiteFloor, loss ${model.loss(200)}",
    )
    assertTrue(meanZ > 0.35, "the north-pole mode should actually be covered, mean z was $meanZ")
    assertTrue(
        refinedDistance < learnedDistance,
        "eight reverse refinements should reduce integration bias",
    )
    assertTrue(
        refinedOdeDistance < odeDistance,
        "refinement should also improve the probability-flow ODE",
    )

    // A same-data Euclidean flow is the flat-space comparison. Do not project it before measuring
    // the constraint residual; the projected copy is only for a separate distribution distance.
    val flat =
        flowMatch(
            training.map { sphere.embed(it) },
            options = FlowMatchOptions(steps = 3000, batch = 32, seed = 76),
        )
    val flatSamples = flat.sample(260, seed = 77)
    val flatArrays = flatSamples.map {
      doubleArrayOf(it.x.toDouble(), it.y.toDouble(), it.z.toDouble())
    }
    val flatResidual = maximumConstraintError(sphere, flatArrays)
    val projected = flatArrays.map { sphere.canonical(it) }
    val flatDistance = manifoldEnergyDistance(sphere, projected, heldOut)
    assertTrue(
        flatResidual > 1e-4,
        "an unconstrained ambient flow should have a measurable radial residual",
    )
    println(
        "sphere held-out energy: learned SDE $learnedDistance, learned ODE $odeDistance, " +
            "refined SDE $refinedDistance, refined ODE $refinedOdeDistance, " +
            "projected flat flow $flatDistance (max radial residual $flatResidual), " +
            "uniform $uniformDistance, exact-sample floor $finiteFloor; mean z $meanZ",
    )
  }

  @Test
  fun learnedTorusReverseBeatsUniformOnHeldOutEnergy() {
    val torus = FlatTorusManifold()
    val target =
        TorusMixtureTarget(
            torus,
            listOf(
                TorusMode(doubleArrayOf(-1.2, -0.7), doubleArrayOf(0.32, 0.45), weight = 0.65),
                TorusMode(doubleArrayOf(1.3, 0.9), doubleArrayOf(0.40, 0.28), weight = 0.35),
            ),
        )
    val training = target.samples(800, 80)
    val model =
        manifoldDiffusion(
            torus,
            training,
            ManifoldDiffusionOptions(
                steps = 6000,
                batch = 32,
                schedule = SplittingSchedule(steps = 16, totalTime = 3.0, noise = 0.8),
                seed = 81,
            ),
        )
    val heldOut = target.samples(300, 82)
    val exactReference = target.samples(300, 83)
    val generated = model.sample(300, refinements = 2, sampler = ReverseSampler.SDE, seed = 84)
    val generatedOde = model.sample(300, refinements = 2, sampler = ReverseSampler.ODE, seed = 84)
    val refined = model.sample(300, refinements = 8, sampler = ReverseSampler.SDE, seed = 84)
    val refinedOde = model.sample(300, refinements = 8, sampler = ReverseSampler.ODE, seed = 84)
    val uniform = UniformManifoldTarget(torus).samples(300, 85)
    val learnedDistance = manifoldEnergyDistance(torus, generated, heldOut)
    val odeDistance = manifoldEnergyDistance(torus, generatedOde, heldOut)
    val refinedDistance = manifoldEnergyDistance(torus, refined, heldOut)
    val refinedOdeDistance = manifoldEnergyDistance(torus, refinedOde, heldOut)
    val uniformDistance = manifoldEnergyDistance(torus, uniform, heldOut)
    val finiteFloor = manifoldEnergyDistance(torus, exactReference, heldOut)

    assertTrue(generated.all { it.all { x -> x.isFinite() } })
    assertTrue(
        learnedDistance < uniformDistance,
        "learned torus reverse SDE ($learnedDistance) should beat exact uniform ($uniformDistance); " +
            "ODE $odeDistance, finite-target floor $finiteFloor, loss ${model.loss(200)}",
    )
    assertTrue(
        refinedDistance < learnedDistance,
        "eight torus refinements should reduce integration bias",
    )
    assertTrue(refinedOdeDistance < odeDistance, "refinement should also improve the torus ODE")
    println(
        "torus held-out energy: learned SDE $learnedDistance, learned ODE $odeDistance, " +
            "refined SDE $refinedDistance, refined ODE $refinedOdeDistance, " +
            "uniform $uniformDistance, exact-sample floor $finiteFloor; loss ${model.loss(200)}",
    )
  }
}
