package afield.animation.keyframes

import afield.data.collections.invoke
import afield.data.collections.s
import afield.data.collections.times
import afield.data.graph.fragment
import afield.data.graph.main
import afield.document.context.Why
import afield.document.graph.minusAssign
import afield.document.graph.plusAssign
import afield.document.properties.compareTo
import afield.document.workspace.path
import afield.graphics.color.rgb
import afield.graphics.render.label
import afield.graphics.render.rangeTo
import afield.graphics.shader.fragment
import afield.graphics.text.layout
import afield.io.osc.main
import afield.math.autodiff.clamp
import afield.math.autodiff.compareTo
import afield.math.autodiff.cos
import afield.math.autodiff.div
import afield.math.autodiff.minus
import afield.math.autodiff.plus
import afield.math.autodiff.times
import afield.math.control.main
import afield.math.functions.cos
import afield.math.functions.rewrite
import afield.math.linalg.f
import afield.math.linalg.invoke
import afield.math.linalg.remAssign
import afield.math.linalg.rgb
import afield.math.linalg.times
import afield.math.linalg.vec
import afield.math.statistics.main
import afield.math.statistics.noise
import afield.math.units.div
import afield.math.units.minus
import afield.math.units.plus
import afield.math.units.times
import afield.media.image.channel
import afield.runtime.lifecycle.once
import afield.simulation.automata.main
import afield.study.ui.numbers

import afield.ai.learning.glsl
import afield.data.collections.get
import afield.graphics.color.rgba
import afield.lang.stacksl.evolution.render
import afield.math.autodiff.maxOf
import afield.math.linalg.i
import afield.math.linalg.rgba
import afield.math.linalg.set
import afield.math.linalg.x
import afield.simulation.particles.glsl
import afield.study.source.SourceBackedBlock
import afield.study.source.SourceBackedFunction
import afield.graphics.vulkan.buffers.Structure
import afield.lang.stacksl.cpu.CpuRaster
import afield.lang.stacksl.cpu.GlslValue
import afield.lang.stacksl.cpu.StackSLCpu
import afield.math.linalg.Quaternionf
import afield.math.linalg.Vector4f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sqrt
import afield.lang.stacksl.compileStackSL
import afield.graphics.shader.ShaderKind
import afield.graphics.shader.ShaderSPIRVUtils
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Tests for `keyframeCodeBlend.kt` — the structural blend between two *code* keyframes.
 *
 * ## The claim each group of tests holds down
 *
 * The feature makes one strong claim and one weak one, and they need different kinds of test. The
 * weak claim is about the alignment: two sources that differ only in numbers produce a site per
 * number and no divergence, and two that differ in anything else produce a divergence — which steps
 * a StackSL slot, and becomes a fork in a Kotlin one. That is checked directly, by counting, and the
 * place each fork lands is checked against the text it should cover.
 *
 * The strong claim is about the rewrite: a [CodeBlendMode.RUNTIME] program with the blend parameter
 * at 0 must *be* the left keyframe, and at 1 must *be* the right one. Counting cannot see that, and
 * neither can reading the generated text, so [theRuntimeRewriteIsTheEndpointsAtBothEnds] renders all
 * four programs through the CPU StackSL interpreter and compares rasters. That test is the reason
 * `?pc.keyframeBlend .x mix` can be trusted as a substitution for a literal: it is checked against
 * the interpreter rather than against an argument about stack depth.
 *
 * ## Why there is no GPU here
 *
 * `afield.lang.stacksl.cpu.StackSLCpu` compiles the same StackSL through the same
 * `StackSLCompiler.compile` the live `stack.auto` setter uses, then interprets the resulting GLSL,
 * so a program can be *run* — including its push constants — with no device, window or renderer. The
 * push-constant convention is exercised for real here: [BLEND_TEMPLATE] declares
 * `vec4 keyframeBlend` in a block called `pc`, exactly as the convention asks a shader to, and the
 * uniform is supplied under the name `pc.keyframeBlend`.
 *
 * The one part that cannot run headlessly is a Kotlin [CodeBlendMode.RUNTIME] blend actually
 * evaluating: a `SourceBackedBlock` compiles its source inside a live box through K2. The generated
 * text is asserted here, and `dev_docs/agents/transcripts/keyframe_code_blend.yaml` compiles and
 * runs it in a real Field.
 */
class KeyframeCodeBlendTest {

    private companion object {
        /**
         * A fragment shader with the blend push constant the convention describes, and a
         * `stack.auto` slot to put a program in.
         *
         * `pc.keyframeBlend` is a real member of a real push-constant block: the GLSL the blender
         * emits reads it by that name, and [StackSLCpu.renderFragment] supplies it by that name too,
         * so nothing here is stubbed out.
         */
        val BLEND_TEMPLATE = """
            #version 450
            layout(location = 0) in vec2 fragUV;
            layout(location = 0) out vec4 outColor;

            layout(push_constant) uniform Controls {
                vec4 keyframeBlend;
            } pc;

            {{ stack.auto.program }}

            void main() {
                vec4 stackInput = vec4(fragUV, 0.0, 0.0);
                outColor = vec4(clamp(program(stackInput).rgb, 0.0, 1.0), 1.0);
            }
        """.trimIndent()

        const val DIM = 24

        val RUNTIME = CodeBlendOptions(mode = CodeBlendMode.RUNTIME)
        val STATIC = CodeBlendOptions(mode = CodeBlendMode.STATIC)

        /** Render [program] at [blend] on the blend push constant. */
        fun render(program: String, blend: Double): CpuRaster {
            val v = keyframeBlendVector(blend)
            return StackSLCpu.renderFragment(
                StackSLCpu.expandStackAuto(BLEND_TEMPLATE, program),
                DIM,
                DIM,
                uniforms = mapOf("pc.keyframeBlend" to GlslValue.vec4(v.x, v.y, v.z, v.w)),
                parallel = false
            )
        }

        /** The largest per-channel difference between two rasters of the same size. */
        fun maxDifference(a: CpuRaster, b: CpuRaster): Float {
            assertEquals(a.rgba.size, b.rgba.size, "rasters must be the same size to compare")
            var worst = 0f
            for (i in a.rgba.indices) worst = maxOf(worst, abs(a.rgba[i] - b.rgba[i]))
            return worst
        }
    }

    // ---- StackSL: the alignment ------------------------------------------------------------

    @Test
    fun oneChangedNumberIsOneMovingSite() {
        val plan = planStackSLCodeBlend("uv 4.0 * fbm", "uv 9.0 * fbm", STATIC)

        assertEquals(1, plan.sites.size, "one number pair was aligned")
        assertEquals(1, plan.movingSites.size)
        assertTrue(plan.divergences.isEmpty(), "the two programs differ only in that number")
        assertEquals(CodeBlendSiteKind.NUMBER, plan.movingSites[0].kind)
        assertEquals(listOf(4.0), plan.movingSites[0].left)
        assertEquals(listOf(9.0), plan.movingSites[0].right)
        assertEquals(CodeBlendMode.STATIC, plan.effectiveMode)
    }

    @Test
    fun anUnchangedNumberIsAPairedSiteButNotAMovingOne() {
        val plan = planStackSLCodeBlend("uv 4.0 * 0.5 +", "uv 9.0 * 0.5 +", STATIC)

        assertEquals(2, plan.sites.size, "both numbers aligned")
        assertEquals(1, plan.movingSites.size, "only one of them differs")
        // The fixed one is copied through untouched rather than re-formatted.
        assertTrue("0.5 +" in plan.bake(0.5), plan.bake(0.5))
    }

    @Test
    fun aStaticBakeIsTheEndpointsAtTheEndsAndTheMidpointBetween() {
        val plan = planStackSLCodeBlend("uv 4.0 * fbm", "uv 9.0 * fbm", STATIC)

        assertEquals("uv 4.0 * fbm", plan.bake(0.0))
        assertEquals("uv 6.5 * fbm", plan.bake(0.5))
        assertEquals("uv 9.0 * fbm", plan.bake(1.0))
        // Not clamped, for the same reason the numeric lanes are not.
        assertEquals("uv 14.0 * fbm", plan.bake(2.0))
    }

    @Test
    fun commentsAndLayoutSurviveABake() {
        val left = """
            # the warp
            uv 4.0 *   (a note) fbm
        """.trimIndent()
        val right = """
            # the warp
            uv 9.0 *   (a note) fbm
        """.trimIndent()

        val baked = planStackSLCodeBlend(left, right, STATIC).bake(0.5)

        assertEquals(
            """
            # the warp
            uv 6.5 *   (a note) fbm
            """.trimIndent(),
            baked,
            "everything outside a site is copied through byte for byte"
        )
    }

    @Test
    fun aVectorLiteralBlendsComponentWise() {
        val plan = planStackSLCodeBlend("[0.2,0.4,0.6] input *", "[0.8,0.4,0.0] input *", STATIC)

        assertEquals(1, plan.movingSites.size)
        assertEquals(CodeBlendSiteKind.VECTOR, plan.movingSites[0].kind)
        assertEquals("[0.5,0.4,0.3] input *", plan.bake(0.5))
    }

    @Test
    fun aStructuralDifferenceIsADivergenceAndIsForked() {
        val plan = planStackSLCodeBlend("uv 4.0 * fbm", "uv 4.0 * noise", RUNTIME)

        assertTrue(plan.divergences.isNotEmpty(), "fbm and noise do not align")
        assertEquals(1, plan.divergences.size, "one substitution, reported once")
        assertEquals("fbm", plan.divergences[0].left)
        assertEquals("noise", plan.divergences[0].right)
        assertTrue(plan.blendable)
        val fork = plan.forks.single()
        assertEquals("fbm" to "noise", fork.leftText to fork.rightText)
        assertEquals(1, fork.inputs, "each side takes the scaled uv")
        assertEquals("uv 4.0 * dup fbm swap noise ?pc.keyframeBlend .x mix", plan.runtimeSource)
        assertEquals("uv 4.0 * dup fbm swap noise 0.25 mix", plan.bake(0.25))
        assertEquals("uv 4.0 * fbm", plan.bake(0.0))
        assertEquals("uv 4.0 * noise", plan.bake(1.0))
    }

    @Test
    fun aDivergenceInsideADefinitionStillSteps() {
        val plan = planStackSLCodeBlend(": look uv fbm ; look", ": look uv noise ; look", RUNTIME)

        assertTrue(plan.forks.isEmpty(), "a fork never reaches inside a definition")
        assertTrue(!plan.blendable)
        assertEquals(CodeBlendMode.STEP, plan.effectiveMode, "a divergent pair steps whatever was asked")
        assertTrue(plan.downgraded)
        assertTrue("structurally" in plan.downgradeReason, plan.downgradeReason)
    }

    /**
     * The claim a StackSL fork makes, checked the same way as a site's: the one runtime program, at
     * blend 0 and 1, renders exactly as the two keyframes do. The pairs cover a fork that takes no
     * input, one and two; one with numbers moving around it; an inserted word; and a word, `over`,
     * that reads below the value it takes, which the compiler check has to see through.
     */
    @Test
    fun aStackSLForkIsEachKeyframeAtTheEnds() {
        val pairs = listOf(
            "uv 4.0 * fbm" to "uv 4.0 * noise",
            "uv 3.0 * fbm 0.15 + [1.0,0.55,0.2] *" to "uv 8.0 * noise 0.45 + [0.2,0.5,1.0] *",
            "uv fbm" to "uv fbm saturate",
            "uv 2.0 * uv +" to "uv 2.0 * uv *",
            "uv fbm 0.5 *" to "[0.3,0.6] noise 0.5 *",
            "uv 2.0 over *" to "uv 2.0 dup *",
        )
        for ((left, right) in pairs) {
            val plan = planStackSLCodeBlend(left, right, RUNTIME)
            assertTrue(plan.forks.isNotEmpty(), "$left | $right\n${plan.describe()}")
            assertEquals(CodeBlendMode.RUNTIME, plan.effectiveMode, plan.describe())
            val program = plan.runtimeSource
            assertEquals(0f, maxDifference(render(program, 0.0), render(left, 0.0)), "$program at 0 is $left")
            assertEquals(0f, maxDifference(render(program, 1.0), render(right, 1.0)), "$program at 1 is $right")
            assertTrue(compileStackSL(plan.bake(0.5)).ok, plan.bake(0.5))
        }
        assertEquals(2, planStackSLCodeBlend("uv 2.0 * uv +", "uv 2.0 * uv *", RUNTIME).forks.single().inputs)
        assertEquals(0, planStackSLCodeBlend("uv fbm 0.5 *", "[0.3,0.6] noise 0.5 *", RUNTIME).forks.single().inputs)
    }

    @Test
    fun anExtraWordOnOneSideIsReportedWithTheSideItIsMissingFrom() {
        val plan = planStackSLCodeBlend("uv fbm", "uv fbm saturate", RUNTIME)

        assertEquals(1, plan.divergences.size)
        assertEquals("", plan.divergences[0].left)
        assertEquals("saturate", plan.divergences[0].right)
        assertTrue("only the right source" in plan.divergences[0].toString())
    }

    @Test
    fun aStackSelectorsIndicesAreAddressesAndAreNeverBlended() {
        // `[0x,1y]` reads channel x of stack slot 0 and y of slot 1. Interpolating those digits
        // would silently retarget the selector, so the token has to stay opaque.
        val plan = planStackSLCodeBlend("uv dup [0x,1y]", "uv dup [1x,1y]", STATIC)

        assertTrue(plan.sites.none { it.leftText.startsWith("[0x") })
        assertTrue(plan.divergences.isNotEmpty(), "a changed selector is a structural change")
    }

    @Test
    fun anArityVariantsSuffixIsNotANumberToBlend() {
        // `fbm3.2` is the three-dimensional fbm at arity 2, not the number 3.2.
        val plan = planStackSLCodeBlend("uv fbm3.2", "uv fbm4.2", STATIC)

        assertTrue(plan.sites.isEmpty(), "no numeric site inside a word")
        assertEquals(1, plan.divergences.size)
    }

    // ---- StackSL: what a runtime blend can and cannot reach ---------------------------------

    @Test
    fun aModifierChainCanOnlyBeBlendedByRewritingTheSource() {
        val plan = planStackSLCodeBlend("uv 0.5s2 *", "uv 0.9s2 *", RUNTIME)

        assertEquals(1, plan.movingSites.size)
        assertEquals(CodeBlendSiteKind.MODIFIER, plan.movingSites[0].kind)
        assertTrue(!plan.movingSites[0].runtimeCapable)
        assertTrue(!plan.runtimeCapable)
        assertEquals(CodeBlendMode.STATIC, plan.effectiveMode, "RUNTIME falls back rather than pretending")
        assertTrue(plan.downgraded)
        // The frequency `2` is unchanged, so it is written back as `2` rather than as `2.0`.
        assertEquals("uv 0.7s2 *", plan.bake(0.5))
    }

    @Test
    fun aModifierChainsFrequencyAndPhaseBlendToo() {
        val plan = planStackSLCodeBlend("uv 0.5s2p0.0 *", "uv 0.5s4p1.0 *", STATIC)

        assertEquals(1, plan.movingSites.size)
        assertEquals(listOf(0.5, 2.0, 0.0), plan.movingSites[0].left)
        assertEquals(listOf(0.5, 4.0, 1.0), plan.movingSites[0].right)
        assertEquals("uv 0.5s3.0p0.5 *", plan.bake(0.5))
    }

    @Test
    fun aRandomRangeIsLiteralOnlyAsWell() {
        val plan = planStackSLCodeBlend("uv 0.2_0.4 *", "uv 0.6_0.8 *", RUNTIME)

        assertEquals(CodeBlendSiteKind.RANGE, plan.movingSites.single().kind)
        assertEquals(CodeBlendMode.STATIC, plan.effectiveMode)
        assertEquals("uv 0.4_0.6 *", plan.bake(0.5))
    }

    @Test
    fun aRuntimeRewriteReadsThePushConstantAndCompiles() {
        val plan = planStackSLCodeBlend("uv 4.0 * fbm", "uv 9.0 * fbm", RUNTIME)

        assertEquals(CodeBlendMode.RUNTIME, plan.effectiveMode)
        assertEquals("uv 4.0 9.0 ?pc.keyframeBlend .x mix * fbm", plan.runtimeSource)

        val compiled = StackSLCpu.compile(plan.runtimeSource)
        assertTrue(compiled.ok, compiled.diagnostics.joinToString("\n"))
        assertTrue("pc.keyframeBlend" in compiled.glsl, "the external read reaches the GLSL verbatim")
    }

    @Test
    fun theLaneChoosesWhichComponentTheProgramReads() {
        val smooth = planStackSLCodeBlend(
            "uv 4.0 *", "uv 9.0 *",
            CodeBlendOptions(mode = CodeBlendMode.RUNTIME, lane = CodeBlendLane.SMOOTH)
        )
        assertTrue(".z mix" in smooth.runtimeSource, smooth.runtimeSource)

        val renamed = planStackSLCodeBlend(
            "uv 4.0 *", "uv 9.0 *",
            CodeBlendOptions(mode = CodeBlendMode.RUNTIME, stackSLRead = "controls.morph")
        )
        assertTrue("?controls.morph .x mix" in renamed.runtimeSource, renamed.runtimeSource)
    }

    @Test
    fun aRuntimeProgramDoesNotDependOnT() {
        val scope = KeyframeScope()
        val slot = "look"
        var source = "uv 4.0 * fbm"
        scope.target(slot, get = { StackSLString(source) }, set = { source = it.toString() })
        scope.codeBlend = RUNTIME

        val a = scope.Key(mutableMapOf(slot to StackSLString("uv 4.0 * fbm")))
        val b = scope.Key(mutableMapOf(slot to StackSLString("uv 9.0 * fbm")))

        val atQuarter = scope.interpolate(a, b, 0.25)[slot].toString()
        val atThreeQuarters = scope.interpolate(a, b, 0.75)[slot].toString()

        assertEquals(atQuarter, atThreeQuarters, "one program for every t is the whole point")
        assertTrue("mix" in atQuarter, atQuarter)
    }

    /**
     * The endpoint test: rendering the runtime program with the blend at 0 must give the same
     * picture as rendering the left keyframe, and at 1 the same as the right.
     *
     * This is what makes `a b ?blend .x mix` trustworthy as a substitution for a literal. The
     * midpoint is checked as well, but only for being *between* the two — an interpolation of a
     * program is not required to look like anything in particular, only to move.
     */
    @Test
    fun theRuntimeRewriteIsTheEndpointsAtBothEnds() {
        val left = "uv 2.0 * fbm 0.2 +"
        val right = "uv 7.0 * fbm 0.8 +"
        val plan = planStackSLCodeBlend(left, right, RUNTIME)
        assertEquals(CodeBlendMode.RUNTIME, plan.effectiveMode)
        assertEquals(2, plan.movingSites.size)

        val leftRaster = render(left, 0.0)
        val rightRaster = render(right, 0.0)
        val blended = plan.runtimeSource

        assertTrue(
            maxDifference(render(blended, 0.0), leftRaster) < 1e-5f,
            "at blend 0 the runtime program is the left keyframe"
        )
        assertTrue(
            maxDifference(render(blended, 1.0), rightRaster) < 1e-5f,
            "at blend 1 the runtime program is the right keyframe"
        )

        // And it really moves: the midpoint is neither endpoint, and the endpoints are not each other.
        assertTrue(maxDifference(leftRaster, rightRaster) > 0.05f, "the two keyframes look different")
        val middle = render(blended, 0.5)
        assertTrue(maxDifference(middle, leftRaster) > 1e-3f, "the midpoint is not the left keyframe")
        assertTrue(maxDifference(middle, rightRaster) > 1e-3f, "the midpoint is not the right keyframe")
    }

    /**
     * The static bake has to agree with the runtime rewrite: both are the same interpolation, one
     * spent at compile time and one at draw time, so at any given `t` they must render the same
     * picture.
     */
    @Test
    fun theStaticBakeAndTheRuntimeRewriteAgree() {
        val left = "uv 2.0 * fbm 0.2 +"
        val right = "uv 7.0 * fbm 0.8 +"
        val runtime = planStackSLCodeBlend(left, right, RUNTIME).runtimeSource
        val baked = planStackSLCodeBlend(left, right, STATIC).bake(0.35)

        assertTrue(
            maxDifference(render(runtime, 0.35), render(baked, 0.0)) < 1e-5f,
            "the two modes are the same blend, differently paid for"
        )
    }

    // ---- The scope's side: modes, the blend lane and the plan cache -------------------------

    @Test
    fun aScopeStepsCodeUntilItIsToldNotTo() {
        val scope = KeyframeScope()
        val a = scope.Key(mutableMapOf("look" to StackSLString("uv 4.0 * fbm")))
        val b = scope.Key(mutableMapOf("look" to StackSLString("uv 9.0 * fbm")))

        assertEquals(CodeBlendMode.STEP, scope.codeBlend.mode, "stepping is still the default")
        assertEquals("uv 4.0 * fbm", scope.interpolate(a, b, 0.5)["look"].toString())
        assertEquals("uv 9.0 * fbm", scope.interpolate(a, b, 1.0)["look"].toString())
    }

    @Test
    fun aStaticScopeBlendProducesADifferentProgramPerT() {
        val scope = KeyframeScope()
        scope.codeBlend = STATIC
        val a = scope.Key(mutableMapOf("look" to StackSLString("uv 4.0 * fbm")))
        val b = scope.Key(mutableMapOf("look" to StackSLString("uv 9.0 * fbm")))

        assertEquals("uv 6.5 * fbm", scope.interpolate(a, b, 0.5)["look"].toString())
        assertEquals("uv 5.25 * fbm", scope.interpolate(a, b, 0.25)["look"].toString())
        assertTrue(scope.interpolate(a, b, 0.5)["look"] is StackSLString, "still code, not a string")
    }

    @Test
    fun theBlendLaneIsWrittenWhenAndOnlyWhenSomethingWatchesIt() {
        val structure = Structure()
        val scope = KeyframeScope()
        scope.codeBlend = RUNTIME
        val a = scope.Key(mutableMapOf("look" to StackSLString("uv 4.0 *")))
        val b = scope.Key(mutableMapOf("look" to StackSLString("uv 9.0 *")))

        assertNull(scope.interpolate(a, b, 0.5)[keyframeBlendKey], "no target, no lane")

        scope.target(keyframeBlendKey, structure)
        val lane = scope.interpolate(a, b, 0.25)[keyframeBlendKey]
        assertTrue(lane is Vector4f, "the lane is the blend vec4")
        assertEquals(0.25f, lane.x)
        assertEquals(0.25f, lane.y)
        assertEquals(0.75f, lane.w)
    }

    @Test
    fun theBlendLaneIsNotWrittenWhileTheModeIsStep() {
        val scope = KeyframeScope()
        scope.target(keyframeBlendKey, Structure())
        val a = scope.Key(mutableMapOf("look" to StackSLString("uv 4.0 *")))
        val b = scope.Key(mutableMapOf("look" to StackSLString("uv 9.0 *")))

        assertNull(scope.interpolate(a, b, 0.5)[keyframeBlendKey])
    }

    @Test
    fun theBlendLaneOverridesTheLerpOfTwoCapturedVec4s() {
        // Both keys carry the lane, because it is a registered target and so `capture()` reads it.
        // Left to the ordinary vec4 path it would lerp between two stale blend vectors.
        val scope = KeyframeScope()
        scope.codeBlend = RUNTIME
        scope.target(keyframeBlendKey, Structure())
        val a = scope.Key(mutableMapOf(keyframeBlendKey to Vector4f(9f, 9f, 9f, 9f)))
        val b = scope.Key(mutableMapOf(keyframeBlendKey to Vector4f(-9f, -9f, -9f, -9f)))

        assertEquals(0.25f, (scope.interpolate(a, b, 0.25)[keyframeBlendKey] as Vector4f).x)
    }

    @Test
    fun theBlendLaneCanBeRetimedLikeAnyOtherLane() {
        val scope = KeyframeScope()
        scope.codeBlend = RUNTIME
        scope.target(keyframeBlendKey, Structure())
        scope.remap[keyframeBlendKey] = { t -> t * t }
        val a = scope.Key(mutableMapOf("look" to StackSLString("uv 4.0 *")))
        val b = scope.Key(mutableMapOf("look" to StackSLString("uv 9.0 *")))

        assertEquals(0.25f, (scope.interpolate(a, b, 0.5)[keyframeBlendKey] as Vector4f).x)
    }

    @Test
    fun plansAreCachedPerPairOfSourcesAndDroppedWhenTheOptionsChange() {
        val scope = KeyframeScope()
        scope.codeBlend = RUNTIME
        val a = scope.Key(mutableMapOf("look" to StackSLString("uv 4.0 *")))
        val b = scope.Key(mutableMapOf("look" to StackSLString("uv 9.0 *")))

        val first = scope.codeBlendPlans(a, b).getValue("look")
        assertSame(first, scope.codeBlendPlans(a, b).getValue("look"), "the same pair, the same plan")

        scope.codeBlend = STATIC
        val second = scope.codeBlendPlans(a, b).getValue("look")
        assertTrue(first !== second, "new options, new plan")
        assertEquals(CodeBlendMode.STATIC, second.options.mode)
    }

    @Test
    fun aSlotThatIsCodeOnOneSideOnlyHasNoPlan() {
        val scope = KeyframeScope()
        scope.codeBlend = STATIC
        val a = scope.Key(mutableMapOf("look" to StackSLString("uv 4.0 *"), "gain" to 0.5f))
        val b = scope.Key(mutableMapOf("look" to StackSLString("uv 9.0 *"), "gain" to 1.5f))

        assertEquals(setOf("look"), scope.codeBlendPlans(a, b).keys)
    }

    @Test
    fun twoBlocksFromDifferentBoxesStepRatherThanBlend() {
        val scope = KeyframeScope()
        scope.codeBlend = STATIC
        val a = scope.Key(mutableMapOf("fn" to SourceBackedBlock<Any?>("boxA", "0.5f")))
        val b = scope.Key(mutableMapOf("fn" to SourceBackedBlock<Any?>("boxB", "1.5f")))

        val plan = scope.codeBlendPlans(a, b).getValue("fn")
        assertNotNull(plan.refusal, "no box to compile the blend in, and the plan says so")
        assertEquals(CodeBlendMode.STEP, plan.effectiveMode)
        val stepped = scope.interpolate(a, b, 0.5)["fn"] as SourceBackedBlock<*>
        assertEquals("0.5f", stepped.source)
        assertEquals("boxA", stepped.boxId)
    }

    @Test
    fun aRuntimeKotlinBlendReusesOneBlockAndPublishesT() {
        val scope = KeyframeScope()
        scope.codeBlend = RUNTIME
        val a = scope.Key(mutableMapOf("fn" to SourceBackedBlock<Any?>("box1", "0.5f * 2f")))
        val b = scope.Key(mutableMapOf("fn" to SourceBackedBlock<Any?>("box1", "1.5f * 2f")))

        val first = scope.interpolate(a, b, 0.25)["fn"] as SourceBackedBlock<*>
        val second = scope.interpolate(a, b, 0.75)["fn"] as SourceBackedBlock<*>
        assertSame(first, second, "one block, compiled once")
        assertEquals("box1", first.boxId)

        val plan = scope.codeBlendPlans(a, b).getValue("fn")
        assertEquals(0.75, keyframeBlendAmount(plan.runtimeId), "the last t interpolated is the live one")
    }

    @Test
    fun aStaticKotlinBlendBakesTheSourceIntoAFreshBlock() {
        val scope = KeyframeScope()
        scope.codeBlend = STATIC
        val a = scope.Key(mutableMapOf("fn" to SourceBackedBlock<Any?>("box1", "0.5f * 2f")))
        val b = scope.Key(mutableMapOf("fn" to SourceBackedBlock<Any?>("box1", "1.5f * 2f")))

        val blended = scope.interpolate(a, b, 0.5)["fn"] as SourceBackedBlock<*>
        assertEquals("1.0f * 2f", blended.source)
    }

    // ---- Kotlin: the lexer's two pieces of knowledge ----------------------------------------

    @Test
    fun aKotlinLiteralKeepsItsSuffixThroughABake() {
        val plan = planKotlinCodeBlend("radius * 0.5f + 2.0", "radius * 1.5f + 3.0", STATIC)

        assertEquals(2, plan.movingSites.size)
        assertEquals("radius * 1.0f + 2.5", plan.bake(0.5))
    }

    @Test
    fun anIntegerLiteralBlendsToAnInteger() {
        // `2.0` would not compile where an Int is wanted, so an integer literal rounds.
        assertEquals("steps = 2", planKotlinCodeBlend("steps = 1", "steps = 3", STATIC).bake(0.5))
        assertEquals("n = 2L", planKotlinCodeBlend("n = 1L", "n = 3L", STATIC).bake(0.5))
        // Half way between 1 and 4 is 2.5, and rounding is away from zero, so it is 3 and not 2.
        assertEquals("steps = 3", planKotlinCodeBlend("steps = 1", "steps = 4", STATIC).bake(0.5))
        assertEquals("steps = 2", planKotlinCodeBlend("steps = 1", "steps = 4", STATIC).bake(0.25))
    }

    /**
     * An integer literal and a decimal one do not pair, even though both are numbers.
     *
     * A blend rebuilds from the *left* source, so pairing `1` with `2.0` would write the answer back
     * as `1` — an `Int` literal where a `Double` was written, which can change which overload the
     * surrounding expression resolves to. It is a divergence instead, and the fork around it keeps
     * each literal as its own source wrote it.
     */
    @Test
    fun anIntegerLiteralDoesNotPairWithADecimalOne() {
        val plan = planKotlinCodeBlend("steps = 1", "steps = 2.0", STATIC)

        assertTrue(plan.sites.isEmpty())
        assertEquals(1, plan.divergences.size)
        assertEquals("steps = afield.animation.keyframes.kfFork(0.5, { 1 }, { 2.0 })", plan.bake(0.5))

        // Two decimals, or two integers, pair as usual.
        assertEquals(1, planKotlinCodeBlend("steps = 1.0", "steps = 2.0", STATIC).sites.size)
        assertEquals(1, planKotlinCodeBlend("steps = 1", "steps = 2", STATIC).sites.size)
        // A float suffix makes a literal decimal whether or not it has a point.
        assertEquals(1, planKotlinCodeBlend("gain = 1f", "gain = 2.5f", STATIC).sites.size)
    }

    @Test
    fun aPrefixSignBelongsToTheNumberAfterIt() {
        val plan = planKotlinCodeBlend("vec(-1f, 0f)", "vec(1f, 0f)", STATIC)

        assertTrue(plan.blendable, plan.divergences.joinToString("\n"))
        assertEquals(1, plan.movingSites.size)
        assertEquals(CodeBlendSiteKind.VECTOR, plan.movingSites[0].kind)
        assertEquals(listOf(-1.0, 0.0), plan.movingSites[0].left)
        assertEquals("vec(0.0f, 0f)", plan.bake(0.5))
    }

    @Test
    fun aSubtractionIsNotAPrefixSign() {
        // `a - 1f` against `a - 3f` is a blend of `1f` and `3f`, with the operator left alone.
        val plan = planKotlinCodeBlend("a - 1f", "a - 3f", STATIC)

        assertTrue(plan.blendable)
        assertEquals(listOf(1.0), plan.movingSites.single().left)
        assertEquals("a - 2.0f", plan.bake(0.5))
    }

    @Test
    fun aVectorConstructorIsOneSiteRatherThanThree() {
        val plan = planKotlinCodeBlend(
            "Vector3f(0f, 0f, 0f)", "Vector3f(1f, 2f, 3f)", STATIC
        )

        assertEquals(1, plan.sites.size)
        assertEquals(CodeBlendSiteKind.VECTOR, plan.sites[0].kind)
        assertEquals(3, plan.sites[0].left.size)
        assertEquals("Vector3f(0.5f, 1.0f, 1.5f)", plan.bake(0.5))
    }

    /**
     * A quaternion has to slerp, and this checks the value against an independent oracle rather than
     * against a second call: the half-way point between identity and a quarter turn is an eighth
     * turn, and its `w` is `cos(pi/8)` whatever the implementation does.
     */
    @Test
    fun aQuaternionBlendsAlongTheShorterArcRatherThanComponentWise() {
        val quarter = sqrt(0.5).toFloat()
        val plan = planKotlinCodeBlend(
            "Quaternionf(0f, 0f, 0f, 1f)",
            "Quaternionf(0f, 0f, ${quarter}f, ${quarter}f)",
            STATIC
        )

        assertEquals(1, plan.sites.size)
        assertEquals(CodeBlendSiteKind.QUATERNION, plan.sites[0].kind)
        assertEquals(CodeBlendInterpolation.SLERP, plan.sites[0].kind.interpolation)

        val mid = plan.sites[0].blend(0.5)
        val length = sqrt(mid.sumOf { it * it })
        assertTrue(abs(length - 1.0) < 1e-5, "a slerped quaternion stays a unit quaternion; was $length")

        val angle = 2.0 * acos(mid[3].coerceIn(-1.0, 1.0))
        assertTrue(abs(angle - PI / 4) < 1e-4, "half of a quarter turn is an eighth turn; was $angle rad")

        // A component-wise lerp of the same two would not be a unit quaternion, which is the point.
        val naive = (0..3).map { (plan.sites[0].left[it] + plan.sites[0].right[it]) / 2.0 }
        assertTrue(abs(sqrt(naive.sumOf { it * it }) - 1.0) > 1e-3, "the naive answer really is wrong")
    }

    @Test
    fun aDualQuaternionBlendsAsAScrewMotion() {
        val plan = planKotlinCodeBlend(
            "DualQuaternionf(Quaternionf(0f, 0f, 0f, 1f), Quaternionf(0f, 0f, 0f, 0f))",
            "DualQuaternionf(Quaternionf(0f, 0f, 0f, 1f), Quaternionf(1f, 0f, 0f, 0f))",
            STATIC
        )

        assertEquals(1, plan.sites.size)
        assertEquals(CodeBlendSiteKind.DUAL_QUATERNION, plan.sites[0].kind)
        assertEquals(8, plan.sites[0].left.size)
        // Pure translation: the real half is identity throughout and the dual half is half way.
        val mid = plan.sites[0].blend(0.5)
        assertTrue(abs(mid[3] - 1.0) < 1e-5, "the rotation half stays identity; was ${mid[3]}")
        assertTrue(abs(mid[4] - 0.5) < 1e-5, "the translation half is half way; was ${mid[4]}")
    }

    @Test
    fun aStringLiteralIsOpaqueAndAChangedOneIsADivergence() {
        val plan = planKotlinCodeBlend("""label("a", 1f)""", """label("b", 2f)""", STATIC)

        assertEquals(1, plan.divergences.size)
        assertEquals("\"a\"", plan.divergences[0].left)
        // The string is forked on its own, and the number beside it still blends.
        assertEquals(CodeBlendMode.STATIC, plan.effectiveMode)
        assertEquals(
            """label(afield.animation.keyframes.kfFork(0.5, { "a" }, { "b" }), 1.5f)""",
            plan.bake(0.5)
        )
    }

    @Test
    fun hexAndUnsignedLiteralsAreNotBlended() {
        assertTrue(planKotlinCodeBlend("mask = 0x0F", "mask = 0x1F", STATIC).sites.isEmpty())
        assertTrue(planKotlinCodeBlend("n = 1u", "n = 3u", STATIC).sites.isEmpty())
        // ...and a changed one is a divergence rather than a silent no-op.
        assertEquals(1, planKotlinCodeBlend("mask = 0x0F", "mask = 0x1F", STATIC).divergences.size)
    }

    @Test
    fun commentsAreTriviaAndDoNotBreakAnAlignment() {
        val plan = planKotlinCodeBlend(
            "/* the /* nested */ gain */ gain * 0.5f // and a tail",
            "/* the /* nested */ gain */ gain * 1.5f // and a different tail",
            STATIC
        )

        assertTrue(plan.blendable, plan.divergences.joinToString("\n"))
        assertEquals(1, plan.movingSites.size)
        assertTrue(plan.bake(0.5).startsWith("/* the /* nested */ gain */ gain * 1.0"), plan.bake(0.5))
    }

    @Test
    fun aRuntimeKotlinRewriteCallsKfMixAgainstTheRegistry() {
        val plan = planKotlinCodeBlend("gain * 0.5f", "gain * 1.5f", RUNTIME)

        assertEquals(CodeBlendMode.RUNTIME, plan.effectiveMode)
        assertEquals(
            "gain * afield.animation.keyframes.kfMix(0.5f, 1.5f, afield.animation.keyframes.keyframeBlendAmount(${plan.runtimeId}, 0))",
            plan.runtimeSource
        )
        // Fully qualified, so the generated text resolves in a box that imported nothing.
        assertTrue("afield.animation.keyframes." in plan.runtimeSource)
    }

    @Test
    fun aRuntimeKotlinRewritePassesWholeConstructorsToKfMix() {
        val plan = planKotlinCodeBlend(
            "Quaternionf(0f, 0f, 0f, 1f)", "Quaternionf(0f, 0f, 1f, 0f)", RUNTIME
        )

        assertTrue(
            plan.runtimeSource.startsWith(
                "afield.animation.keyframes.kfMix(Quaternionf(0f, 0f, 0f, 1f), Quaternionf(0f, 0f, 1f, 0f), "
            ),
            plan.runtimeSource
        )
    }

    // ---- The parameter itself ----------------------------------------------------------------

    @Test
    fun theBlendVectorIsTheSameTInFourShapes() {
        val v = keyframeBlendVector(0.25)
        assertEquals(0.25f, v.x)
        assertEquals(0.25f, v.y)
        assertEquals(0.15625f, v.z, "smoothstep(0, 1, 0.25)")
        assertEquals(0.75f, v.w)

        val past = keyframeBlendVector(1.5)
        assertEquals(1.5f, past.x, "x is unclamped")
        assertEquals(1.0f, past.y)
        assertEquals(1.0f, past.z)
        assertEquals(0.0f, past.w)
    }

    @Test
    fun theRegistryReadsWhatDriveWroteAndZeroOtherwise() {
        val plan = planKotlinCodeBlend("0.5f", "1.5f", RUNTIME)

        assertEquals(0.0, keyframeBlendAmount(plan.runtimeId), "a fresh slot reads 0")
        plan.drive(0.75)
        assertEquals(0.75, keyframeBlendAmount(plan.runtimeId, CodeBlendLane.RAW.component))
        assertEquals(0.75, keyframeBlendAmount(plan.runtimeId, CodeBlendLane.CLAMPED.component))
        assertEquals(0.0, keyframeBlendAmount(-1), "an unknown slot reads 0 rather than throwing")
        assertEquals(0.0, keyframeBlendAmount(plan.runtimeId, 9), "so does an unknown component")
    }

    @Test
    fun aStackSLPlanIgnoresDrive() {
        // The StackSL parameter travels as a push constant; the registry is the Kotlin half only.
        val plan = planStackSLCodeBlend("uv 4.0 *", "uv 9.0 *", RUNTIME)
        plan.drive(0.5)
        assertEquals(0.0, keyframeBlendAmount(plan.runtimeId))
    }

    @Test
    fun theMixHelpersKeepTheirArgumentTypes() {
        assertEquals(1.0f, kfMix(0.5f, 1.5f, 0.5), "a Float blend stays a Float")
        assertEquals(1.0, kfMix(0.5, 1.5, 0.5))
        assertEquals(2, kfMix(1, 3, 0.5))
        assertEquals(2L, kfMix(1L, 3L, 0.5))
        assertEquals(Vector4f(0.5f, 0.5f, 0.5f, 0.5f), kfMix(Vector4f(0f, 0f, 0f, 0f), Vector4f(1f, 1f, 1f, 1f), 0.5))

        val quarter = sqrt(0.5).toFloat()
        val slerped = kfMix(Quaternionf(0f, 0f, 0f, 1f), Quaternionf(0f, 0f, quarter, quarter), 0.5)
        val length = sqrt((slerped.x * slerped.x + slerped.y * slerped.y +
            slerped.z * slerped.z + slerped.w * slerped.w).toDouble())
        assertTrue(abs(length - 1.0) < 1e-5, "kfMix on quaternions slerps; length was $length")
    }

    // ---- The breakdown -----------------------------------------------------------------------

    @Test
    fun theBreakdownNamesEverySiteAndEveryDivergence() {
        val blended = planStackSLCodeBlend("uv 4.0 * fbm", "uv 9.0 * fbm", RUNTIME)
        val text = blended.describe()
        assertTrue("1 moving site(s) of 1" in text, text)
        assertTrue("RUNTIME -> RUNTIME" in text, text)
        assertTrue("number: 4.0 -> 9.0" in text, text)

        val divergent = planStackSLCodeBlend(": look uv fbm ; look", ": look uv noise ; look", RUNTIME)
        assertTrue("divergence:" in divergent.describe(), divergent.describe())
        assertTrue("downgraded:" in divergent.describe(), divergent.describe())
    }

    @Test
    fun theBreakdownRendersAsHtmlWithTheMidpointAndTheProgram() {
        val html = planStackSLCodeBlend("uv 4.0 * fbm", "uv 9.0 * fbm", RUNTIME).toHTML()

        assertTrue("RUNTIME" in html, html)
        assertTrue("6.5" in html, "the midpoint of the one moving site is shown")
        assertTrue("runtime program" in html)
        assertTrue("?pc.keyframeBlend" in html)
        // A divergence's text goes through the escaper, so a program with angle brackets is safe.
        val escaped = planStackSLCodeBlend("uv <", "uv >", RUNTIME).toHTML()
        assertTrue("&lt;" in escaped, escaped)
        assertTrue("`<` vs" !in escaped, "the raw character must not reach the page")
    }

    @Test
    fun aPlanWithNothingToBlendSaysSoRatherThanRewriting() {
        val plan = planStackSLCodeBlend("uv 4.0 * fbm", "uv 4.0 * fbm", RUNTIME)

        assertTrue(plan.blendable)
        assertTrue(plan.movingSites.isEmpty())
        assertEquals("uv 4.0 * fbm", plan.runtimeSource, "no sites, no rewrite")
        assertEquals("uv 4.0 * fbm", plan.bake(0.5))
        assertTrue("nothing to blend" in plan.toHTML())
    }

    @Test
    fun aPlanReportsItselfInOneLine() {
        val plan = planStackSLCodeBlend("uv 4.0 *", "uv 9.0 *", RUNTIME)
        assertEquals("CodeBlendPlan(stacksl, RUNTIME->RUNTIME, 1/1 moving, 0 divergent)", plan.toString())
        assertNotNull(plan.leftSource)
        assertEquals("uv 9.0 *", plan.rightSource)
        assertEquals(CodeBlendLanguage.STACKSL, plan.language)
    }

    // ---- Kotlin: forks around a structural difference --------------------------------------

    /** The two wave looks from the docs, with one `if` leg that differs by a factor of `envelope`. */
    private val calmWave = """
        (0..300).map { i ->
            val x = i * 2 * PI / 300
            val carrier = 0.6 * sin(2.0 * x)
            val ripple = 0.15 * sin(7.0 * x + 0.3)
            val envelope = exp(-0.1 * x)
            if (envelope<0.5)
                (carrier + ripple) * envelope * envelope + 0.1
            else
                (carrier + ripple) * envelope * envelope + 0.1
        }
    """.trimIndent()

    private val restlessWave = """
        (0..200).map { i ->
            val x = i * 2 * PI / 300
            val carrier = 0.9 * sin(3.0 * x)
            val ripple = 0.4 * sin(11.0 * x + 1.2)
            val envelope = exp(-0.35 * x)
            if (envelope<0.5)
                (carrier + ripple) * envelope + 0.3
            else
                (carrier + ripple) * envelope * envelope + 0.2
        }
    """.trimIndent()

    /**
     * The case that motivated forks: one `if` leg loses a factor. Only that leg is run twice; the
     * carrier, ripple and envelope are computed once from blended numbers, and the offsets after the
     * leg are ordinary sites.
     */
    @Test
    fun aDivergenceForksOnlyTheSmallestExpressionAroundIt() {
        val plan = planKotlinCodeBlend(calmWave, restlessWave, STATIC)

        assertTrue(plan.blendable, plan.describe())
        assertEquals(CodeBlendMode.STATIC, plan.effectiveMode)
        val fork = plan.forks.single()
        assertEquals("(carrier + ripple) * envelope * envelope", fork.leftText)
        assertEquals("(carrier + ripple) * envelope", fork.rightText)
        assertEquals(7, fork.line)
        assertEquals(2, fork.divergences.size, "the `*` and the `envelope` it multiplies by")

        val baked = plan.bake(0.5)
        assertTrue("(0..250)" in baked, baked)
        assertTrue("val carrier = 0.75 * sin(2.5 * x)" in baked, baked)
        assertTrue(
            "afield.animation.keyframes.kfFork(0.5, { (carrier + ripple) * envelope * envelope }, " +
                "{ (carrier + ripple) * envelope }) + 0.2" in baked,
            baked
        )
        // The else leg agrees in structure, so it is blended number by number.
        assertTrue("(carrier + ripple) * envelope * envelope + 0.15\n}" in baked, baked)
    }

    @Test
    fun aForkIsTheLeftCodeAtZeroAndTheRightCodeAtOne() {
        val left = "2.0f * 3.0f + 1.0f"
        val right = "8.0f * 3.0f - 5.0f"
        val plan = planKotlinCodeBlend(left, right, STATIC)

        // `+` against `-` has no smaller expression around it than the whole body.
        assertEquals(left, plan.forks.single().leftText)
        assertTrue(plan.sites.isEmpty(), "numbers inside a fork belong to its two sides")
        assertEquals(left, plan.bake(0.0))
        assertEquals(right, plan.bake(1.0))
        assertEquals("afield.animation.keyframes.kfFork(0.5, { $left }, { $right })", plan.bake(0.5))
    }

    @Test
    fun aForkBindsAsTightlyAsTheOperatorsAroundIt() {
        val plan = planKotlinCodeBlend(
            "y = 0.6 * sin(2.0 * x) + 1.0",
            "y = 0.9 * cos(3.0 * x) + 1.0",
            STATIC
        )
        // `sin(...)` is an operand of `*`, so it can be forked alone and `0.6` still blends.
        assertEquals("sin(2.0 * x)", plan.forks.single().leftText)
        assertEquals(
            "y = 0.75 * afield.animation.keyframes.kfFork(0.5, { sin(2.0 * x) }, { cos(3.0 * x) }) + 1.0",
            plan.bake(0.5)
        )

        // `b * c` is not a subexpression of `a * b * c`, which parses as `(a * b) * c`.
        val chained = planKotlinCodeBlend("y = a * b * c", "y = a * b", STATIC)
        assertEquals("a * b * c", chained.forks.single().leftText)
    }

    @Test
    fun aChangedConditionForksTheWholeIfRatherThanTheBoolean() {
        val plan = planKotlinCodeBlend(
            "val y = if (x < 0.5) 1.0 else 2.0\ny",
            "val y = if (x > 0.5) 1.0 else 2.0\ny",
            STATIC
        )
        assertEquals("if (x < 0.5) 1.0 else 2.0", plan.forks.single().leftText)
    }

    @Test
    fun aForkAroundStatementsReachesTheEndOfTheirBlock() {
        // A new `val` cannot be forked on its own: the lines after it read what it declares.
        val plan = planKotlinCodeBlend(
            "items.map { v ->\n    val a = v * 2.0\n    a + 1.0\n}",
            "items.map { v ->\n    val a = v * 2.0\n    val b = a * a\n    b + 1.0\n}",
            STATIC
        )
        val fork = plan.forks.single()
        assertEquals("a + 1.0", fork.leftText)
        assertEquals("val b = a * a\n    b + 1.0", fork.rightText)
    }

    @Test
    fun aRuntimeForkReadsTheBlendParameter() {
        val plan = planKotlinCodeBlend("y = 0.6 * sin(x)", "y = 0.9 * cos(x)", RUNTIME)
        assertEquals(CodeBlendMode.RUNTIME, plan.effectiveMode)
        val amount = "afield.animation.keyframes.keyframeBlendAmount(${plan.runtimeId}, 0)"
        assertEquals(
            "y = afield.animation.keyframes.kfMix(0.6, 0.9, $amount) * " +
                "afield.animation.keyframes.kfFork($amount, { sin(x) }, { cos(x) })",
            plan.runtimeSource
        )
        assertTrue("fork: line 1: `sin(x)` | `cos(x)`" in plan.describe(), plan.describe())
        assertTrue("forks" in plan.toHTML())
    }

    // ---- Kotlin: what a fork does when it runs ---------------------------------------------

    @Test
    fun kfForkRunsOnlyTheEndpointItNeedsAtEitherEnd() {
        var lefts = 0
        var rights = 0
        assertEquals(1.0, kfFork(0.0, { lefts++; 1.0 }, { rights++; 3.0 }))
        assertEquals(3.0, kfFork(1.0, { lefts++; 1.0 }, { rights++; 3.0 }))
        assertEquals(1 to 1, lefts to rights)
        assertEquals(1.5, kfFork(0.25, { lefts++; 1.0 }, { rights++; 3.0 }))
        assertEquals(2 to 2, lefts to rights)
    }

    @Test
    fun kfForkHoldsTheLeftValueWhenItCannotBeMixed() {
        var rights = 0
        assertEquals("calm", kfFork(0.75, { "calm" }, { rights++; "restless" }))
        assertEquals(0, rights, "a value that cannot be mixed does not run the right side at all")
        assertEquals("restless", kfFork(1.0, { "calm" }, { "restless" }))
    }

    @Test
    fun kfMixValuesKeepsTheLeftTypeAndRecursesIntoLists() {
        assertEquals(2, kfMixValues(1, 3, 0.5))
        assertEquals(2.0f, kfMixValues(1.0f, 3.0f, 0.5))
        assertEquals(listOf(2.0, 20.0), kfMixValues(listOf(1.0, 10.0), listOf(3.0, 30.0), 0.5))
        val v = kfMixValues(afield.math.linalg.Vector3f(0f, 0f, 0f), afield.math.linalg.Vector3f(2f, 4f, 6f), 0.5)
            as afield.math.linalg.Vector3f
        assertEquals(listOf(1f, 2f, 3f), listOf(v.x, v.y, v.z))
        // Different lengths blend their length: shared elements mix, the rest come from the longer side.
        assertEquals(listOf(2.0, 20.0, 5.0), kfMixValues(listOf(1.0, 10.0), listOf(3.0, 30.0, 5.0, 7.0), 0.5))
        assertEquals(listOf(2.0, 20.0, 5.0), kfMixValues(listOf(3.0, 30.0, 5.0, 7.0), listOf(1.0, 10.0), 0.5))
        assertEquals(listOf(-1.0, -10.0), kfMixValues(listOf(1.0, 10.0), listOf(3.0, 30.0, 5.0, 7.0), -1.0), "the length never leaves the two")
        val d = kfMixValues(doubleArrayOf(0.0), doubleArrayOf(2.0, 4.0, 6.0), 0.5) as DoubleArray
        assertEquals(listOf(1.0, 4.0), d.toList())
    }

    // ---- MIX: both whole programs, outputs mixed --------------------------------------------

    @Test
    fun aKotlinMixIsOneForkOverBothWholeSources() {
        val left = "(0..2).map { it * 1.0 }"
        val right = "(0..2).map { it * 3.0 + 1.0 }"
        val plan = planKotlinCodeBlend(left, right, CodeBlendOptions(mode = CodeBlendMode.MIX))

        assertEquals(CodeBlendMode.MIX, plan.effectiveMode, plan.describe())
        assertTrue(plan.sites.isEmpty(), "a mix aligns nothing")
        val fork = plan.forks.single()
        assertEquals(left to right, fork.leftText to fork.rightText)
        assertEquals(left, plan.bake(0.0))
        assertEquals(right, plan.bake(1.0))
        assertEquals(
            "afield.animation.keyframes.kfFork(" +
                "afield.animation.keyframes.keyframeBlendAmount(${plan.runtimeId}, 0), { $left }, { $right })",
            plan.runtimeSource,
        )
        // What that program does at t = 0.5, written out: both lists, mixed element by element.
        assertEquals(listOf(0.5, 2.5, 4.5), kfFork(0.5, { (0..2).map { it * 1.0 } }, { (0..2).map { it * 3.0 + 1.0 } }))
    }

    @Test
    fun aMixOfIdenticalSourcesIsTheSourceItself() {
        val plan = planKotlinCodeBlend("1.0 + 2.0", "1.0 + 2.0", CodeBlendOptions(mode = CodeBlendMode.MIX))

        assertTrue(plan.forks.isEmpty())
        assertEquals(CodeBlendMode.MIX, plan.effectiveMode)
        assertEquals("1.0 + 2.0", plan.runtimeSource)
    }

    @Test
    fun aStackSLMixIsEachKeyframeAtTheEnds() {
        val left = "uv 3.0 * fbm 0.15 + [1.0,0.55,0.2] *"
        val right = "uv 8.0 * noise"
        val plan = planStackSLCodeBlend(left, right, CodeBlendOptions(mode = CodeBlendMode.MIX))

        assertEquals(CodeBlendMode.MIX, plan.effectiveMode, plan.describe())
        val fork = plan.forks.single()
        assertEquals(left to right, fork.leftText to fork.rightText)
        val program = plan.runtimeSource
        assertEquals(0f, maxDifference(render(program, 0.0), render(left, 0.0)), "$program at 0 is $left")
        assertEquals(0f, maxDifference(render(program, 1.0), render(right, 1.0)), "$program at 1 is $right")
    }

    @Test
    fun aStackSLMixWithADefinitionSteps() {
        val plan = planStackSLCodeBlend(": look uv fbm ; look", "uv noise", CodeBlendOptions(mode = CodeBlendMode.MIX))

        assertTrue(plan.forks.isEmpty())
        assertEquals(CodeBlendMode.STEP, plan.effectiveMode)
        assertTrue("definition" in plan.downgradeReason, plan.downgradeReason)
    }

    /** The baked text of the wave fork, written out as Kotlin, so the compiler checks its shape. */
    @Test
    fun aBakedForkIsKotlinThatCompiles() {
        val carrier = 0.5
        val ripple = 0.25
        val envelope = 0.5
        val y = kfFork(0.5, { (carrier + ripple) * envelope * envelope }, { (carrier + ripple) * envelope }) + 0.2
        assertEquals((0.1875 + 0.375) / 2 + 0.2, y, 1e-12)
    }

    // ---- one design across languages: every mode × every code type ------------------------

    /** Interpolate one slot holding [left] / [right] under [mode] at t = 0.5. */
    private fun blendAt(mode: CodeBlendMode, left: Any, right: Any, t: Double = 0.5): Any? {
        val scope = KeyframeScope()
        scope.codeBlend = CodeBlendOptions(mode = mode)
        return scope.interpolate(scope.Key(mutableMapOf("slot" to left)), scope.Key(mutableMapOf("slot" to right)), t)["slot"]
    }

    @Test
    fun stepHoldsTheLeftCodeInEveryLanguage() {
        val pairs = listOf(
            StackSLString("uv 2.0 * fbm") to StackSLString("uv 9.0 * fbm"),
            SourceBackedBlock<Any?>("box1", "0.5f * 2f") to SourceBackedBlock<Any?>("box1", "1.5f * 2f"),
            SourceBackedFunction<Any?, Any?>("box1", "{ i: Int -> i * 0.5 }") to
                SourceBackedFunction<Any?, Any?>("box1", "{ i: Int -> i * 1.5 }"),
        )
        pairs.forEach { (a, b) ->
            assertSame(a, blendAt(CodeBlendMode.STEP, a, b, 0.5), "STEP holds the left value before t = 1")
            assertSame(b, blendAt(CodeBlendMode.STEP, a, b, 1.0), "and takes the right one at t = 1")
        }
    }

    @Test
    fun staticBakesTheNumbersInEveryLanguage() {
        assertEquals(
            "uv 5.5 * fbm",
            blendAt(CodeBlendMode.STATIC, StackSLString("uv 2.0 * fbm"), StackSLString("uv 9.0 * fbm")).toString(),
        )
        val block = blendAt(
            CodeBlendMode.STATIC, SourceBackedBlock<Any?>("box1", "0.5f * 2f"), SourceBackedBlock<Any?>("box1", "1.5f * 2f"),
        ) as SourceBackedBlock<*>
        assertEquals("1.0f * 2f", block.source)
        val function = blendAt(
            CodeBlendMode.STATIC,
            SourceBackedFunction<Any?, Any?>("box1", "{ i: Int -> i * 0.5 }"),
            SourceBackedFunction<Any?, Any?>("box1", "{ i: Int -> i * 1.5 }"),
        ) as SourceBackedFunction<*, *>
        assertEquals("{ i: Int -> i * 1.0 }", function.source, "a function bakes like a block")
        assertEquals("box1", function.boxId)
    }

    @Test
    fun runtimeEmitsOneTInvariantProgramInEveryLanguage() {
        val stack = blendAt(CodeBlendMode.RUNTIME, StackSLString("uv 2.0 * fbm"), StackSLString("uv 9.0 * fbm")).toString()
        assertEquals("uv 2.0 9.0 ?pc.keyframeBlend .x mix * fbm", stack)

        val scope = KeyframeScope()
        scope.codeBlend = RUNTIME
        val a = scope.Key(mutableMapOf("fn" to SourceBackedFunction<Any?, Any?>("box1", "{ i: Int -> i * 0.5 }")))
        val b = scope.Key(mutableMapOf("fn" to SourceBackedFunction<Any?, Any?>("box1", "{ i: Int -> i * 1.5 }")))
        val first = scope.interpolate(a, b, 0.25)["fn"] as SourceBackedFunction<*, *>
        val second = scope.interpolate(a, b, 0.75)["fn"] as SourceBackedFunction<*, *>
        assertSame(first, second, "one function, compiled once")
        assertTrue(first.source.startsWith("{ argument: Any? -> afield.animation.keyframes.kfCall("), first.source)
        assertTrue("kfMix(0.5, 1.5, " in first.source, first.source)
        val plan = scope.codeBlendPlans(a, b).getValue("fn")
        assertEquals(CodeBlendMode.RUNTIME, plan.effectiveMode)
        assertEquals(0.75, keyframeBlendAmount(plan.runtimeId), "the function reads the live t")
    }

    @Test
    fun mixForksTheWholeProgramInEveryLanguage() {
        val stack = blendAt(CodeBlendMode.MIX, StackSLString("uv 2.0 * fbm"), StackSLString("uv 9.0 * noise")).toString()
        assertTrue(stack.endsWith("?pc.keyframeBlend .x mix"), stack)
        assertTrue("fbm" in stack && "noise" in stack, "both programs run")

        val block = blendAt(
            CodeBlendMode.MIX, SourceBackedBlock<Any?>("box1", "0.5f * 2f"), SourceBackedBlock<Any?>("box1", "listOf(1f)"),
        ) as SourceBackedBlock<*>
        assertTrue(block.source.startsWith("afield.animation.keyframes.kfFork("), block.source)

        val function = blendAt(
            CodeBlendMode.MIX,
            SourceBackedFunction<Any?, Any?>("box1", "{ i: Int -> i * 0.5 }"),
            SourceBackedFunction<Any?, Any?>("box1", "{ i: Int -> i * i * 1.0 }"),
        ) as SourceBackedFunction<*, *>
        assertTrue("kfCall(afield.animation.keyframes.kfFork(" in function.source, function.source)
    }

    @Test
    fun aPairOfKotlinKeyframesFromTwoBoxesIsARefusalThatSaysWhy() {
        val scope = KeyframeScope()
        scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.MIX)
        val a = scope.Key(mutableMapOf("fn" to SourceBackedFunction<Any?, Any?>("boxA", "{ i: Int -> i * 0.5 }")))
        val b = scope.Key(mutableMapOf("fn" to SourceBackedFunction<Any?, Any?>("boxB", "{ i: Int -> i * 1.5 }")))
        val plan = scope.codeBlendPlans(a, b).getValue("fn")
        assertEquals(CodeBlendMode.STEP, plan.effectiveMode)
        assertTrue("different boxes" in plan.downgradeReason, plan.downgradeReason)
        assertTrue("refused" in plan.toString())
        assertSame(a["fn"], scope.interpolate(a, b, 0.5)["fn"])
    }

    @Test
    fun twoFunctionsMixToAFunctionOfTheirResults() {
        val left: (Int) -> Double = { it * 1.0 }
        val right: (Int) -> Double = { it * 3.0 }
        @Suppress("UNCHECKED_CAST")
        val mixed = kfMixValues(left, right, 0.25) as (Any?) -> Any?
        assertEquals(4.0 * 1.5, mixed(4))
        val forked = kfFork(0.5, { left }, { right })
        assertEquals(2.0 * 2.0, kfCall(forked, 2), "a fork of two lambdas mixes their results instead of stepping")
    }

    // ---- GLSL shader keys ----------------------------------------------------------------------

    /** A fragment shader with the blend push constant: [body] fills `outColor` from `fragUV`. */
    private fun glslLook(body: String, extra: String = ""): String =
        """
        #version 450
        layout(location = 0) in vec2 fragUV;
        layout(location = 0) out vec4 outColor;
        layout(push_constant) uniform Controls {
            vec4 keyframeBlend;
        } pc;
        $extra
        void main() {
        $body
        }
        """.trimIndent()

    private val stripes = glslLook("    float s = step(0.5, fract(fragUV.x * 4.0));\n    outColor = vec4(s * 1.0, s * 0.2, 0.1, 1.0);")
    private val wider = glslLook("    float s = step(0.5, fract(fragUV.x * 2.0));\n    outColor = vec4(s * 0.2, s * 0.6, 0.9, 1.0);")
    private val disc = glslLook("    float d = length(fragUV - vec2(0.5));\n    outColor = vec4(vec3(1.0 - smoothstep(0.2, 0.25, d)), 1.0);")

    private fun glslRender(source: String, t: Double): CpuRaster {
        val v = keyframeBlendVector(t)
        return StackSLCpu.renderFragment(source, 16, 16, uniforms = mapOf("pc.keyframeBlend" to GlslValue.vec4(v.x, v.y, v.z, v.w)), parallel = false)
    }

    private fun assertCompiles(source: String) {
        try {
            ShaderSPIRVUtils.compileShader("keyframe_blend.frag", source, ShaderKind.FRAGMENT_SHADER)
        } catch (t: Throwable) {
            throw AssertionError("did not compile: ${t.message}\n$source", t)
        }
    }

    private fun assertRastersClose(expected: CpuRaster, actual: CpuRaster, what: String) {
        expected.rgba.indices.forEach { i ->
            assertTrue(abs(expected.rgba[i] - actual.rgba[i]) < 1e-4f, "$what differs at channel $i: ${expected.rgba[i]} vs ${actual.rgba[i]}")
        }
    }

    @Test
    fun aGlslStepKeepsTheLeftShaderUntilOne() {
        val scope = KeyframeScope()
        val a = scope.Key(mutableMapOf("fragment" to GlslString(stripes)))
        val b = scope.Key(mutableMapOf("fragment" to GlslString(wider)))
        assertEquals(GlslString(stripes), scope.interpolate(a, b, 0.5)["fragment"])
        assertEquals(GlslString(wider), scope.interpolate(a, b, 1.0)["fragment"])
        assertEquals(CodeBlendLanguage.GLSL, scope.codeBlendPlans(a, b).getValue("fragment").language)
    }

    @Test
    fun aGlslStaticBlendWritesTheNumbersIn() {
        val plan = planGlslCodeBlend(stripes, wider, CodeBlendOptions(mode = CodeBlendMode.STATIC))
        assertEquals(CodeBlendMode.STATIC, plan.effectiveMode, plan.describe())
        assertTrue(plan.divergences.isEmpty(), plan.describe())
        val half = plan.bake(0.5)
        assertTrue("fragUV.x * 3.0" in half, half)
        assertTrue("vec4(s * 0.6, s * 0.4, 0.5, 1.0)" in half, half)
        assertTrue("#version 450" in half && "location = 0" in half, "integers that agree are left as written")
        assertCompiles(half)
        assertEquals(stripes.replace(" ", ""), plan.bake(0.0).replace(" ", ""))
    }

    @Test
    fun aGlslRuntimeBlendIsOneShaderThatIsBothEndpoints() {
        val plan = planGlslCodeBlend(stripes, wider, CodeBlendOptions(mode = CodeBlendMode.RUNTIME))
        assertEquals(CodeBlendMode.RUNTIME, plan.effectiveMode, plan.describe())
        val program = plan.runtimeSource
        assertTrue("mix(4.0, 2.0, pc.keyframeBlend.x)" in program, program)
        assertCompiles(program)
        assertRastersClose(glslRender(stripes, 0.0), glslRender(program, 0.0), "runtime program at t = 0")
        assertRastersClose(glslRender(wider, 1.0), glslRender(program, 1.0), "runtime program at t = 1")
    }

    @Test
    fun aMovingGlslIntegerTurnsRuntimeIntoStatic() {
        val loop = { n: Int -> glslLook("    float a = 0.0;\n    for (int i = 0; i < $n; i++) a += 0.1;\n    outColor = vec4(a);") }
        val plan = planGlslCodeBlend(loop(2), loop(8), CodeBlendOptions(mode = CodeBlendMode.RUNTIME))
        assertEquals(CodeBlendMode.STATIC, plan.effectiveMode, plan.describe())
        assertEquals(CodeBlendSiteKind.INTEGER, plan.movingSites.single().kind)
        assertTrue("i < 5;" in plan.bake(0.5), plan.bake(0.5))
    }

    @Test
    fun aStructuralGlslDifferenceStepsAndPointsAtMix() {
        val plan = planGlslCodeBlend(stripes, disc, CodeBlendOptions(mode = CodeBlendMode.STATIC))
        assertEquals(CodeBlendMode.STEP, plan.effectiveMode)
        assertTrue("MIX" in plan.downgradeReason, plan.downgradeReason)
    }

    @Test
    fun aGlslMixRunsBothShadersAndMixesTheirOutputs() {
        val plan = planGlslCodeBlend(stripes, disc, CodeBlendOptions(mode = CodeBlendMode.MIX))
        assertEquals(CodeBlendMode.MIX, plan.effectiveMode, plan.describe())
        val program = plan.runtimeSource
        assertTrue("outColor = mix(kfLeft_outColor, outColor, pc.keyframeBlend.x);" in program, program)
        assertCompiles(program)
        val l = glslRender(stripes, 0.0)
        val r = glslRender(disc, 0.0)
        assertRastersClose(l, glslRender(program, 0.0), "MIX at t = 0")
        assertRastersClose(r, glslRender(program, 1.0), "MIX at t = 1")
        val half = glslRender(program, 0.5)
        half.rgba.indices.forEach { i ->
            assertTrue(abs((l.rgba[i] + r.rgba[i]) / 2f - half.rgba[i]) < 1e-4f, "MIX at t = 0.5 is the average at channel $i")
        }
        assertCompiles(plan.bake(0.25))
    }

    @Test
    fun aGlslMixIsRefusedWhenTheInterfacesDiffer() {
        val other = glslLook("    outColor = vec4(1.0);", extra = "layout(location = 1) in vec3 normal;")
        val plan = planGlslCodeBlend(stripes, other, CodeBlendOptions(mode = CodeBlendMode.MIX))
        assertEquals(CodeBlendMode.STEP, plan.effectiveMode)
        assertNotNull(plan.refusal)
        assertTrue("outside main()" in plan.refusal!!, plan.refusal)

        val noBlend = { body: String -> "#version 450\nlayout(location = 0) out vec4 outColor;\nvoid main() { $body }" }
        val unread = planGlslCodeBlend(noBlend("outColor = vec4(1.0);"), noBlend("outColor = vec4(0.0);"), CodeBlendOptions(mode = CodeBlendMode.MIX))
        assertTrue("keyframeBlend" in unread.refusal.orEmpty(), unread.refusal)

        val ints = { body: String -> "#version 450\nlayout(location = 0) out ivec4 id;\nlayout(push_constant) uniform C { vec4 keyframeBlend; } pc;\nvoid main() { $body }" }
        val intOut = planGlslCodeBlend(ints("id = ivec4(1);"), ints("id = ivec4(2);"), CodeBlendOptions(mode = CodeBlendMode.MIX))
        assertTrue("ivec4 id" in intOut.refusal.orEmpty(), intOut.refusal)
    }

    @Test
    fun aGlslKeyPersistsAsCodeAndBlendsThroughTheScope() {
        assertEquals(KValue.Glsl("void main(){}"), KValue.fromAny(GlslString("void main(){}")))
        assertEquals(GlslString("x"), KValue.Glsl("x").toAny())
        val scope = KeyframeScope()
        scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.MIX)
        val a = scope.Key(mutableMapOf("fragment" to GlslString(stripes)))
        val b = scope.Key(mutableMapOf("fragment" to GlslString(disc)))
        val at25 = scope.interpolate(a, b, 0.25)["fragment"]
        val at75 = scope.interpolate(a, b, 0.75)["fragment"]
        assertEquals(at25, at75, "a MIX shader does not depend on t, so the slot never recompiles")
        assertFalse(at25 == a["fragment"])
    }

    // ---- RectSL scenes as code keys ------------------------------------------------------------

    private fun rectScene(x: String, w: String, colour: String, count: String = "4") = """
        #rectsl
        ->wall 16 9 meters
        "bar" rect
          $x 0 ->xy
          $w 1 ->wh
          $colour solid ->fill
        ;
        $count '(
          "bar" ->select clone
            i 1.5 * 0 ->xy
        ) repeat
    """.trimIndent()

    private val leftScene = rectScene("-4", "1", "0xff0000")
    private val rightScene = rectScene("4", "3.0", "0x0000ff")

    private fun bar(source: String) =
        afield.lang.rectsl.RectAnimationOracle.compile(source).program!!.sample(0.0).rects.first { it.id == "bar" }

    @Test
    fun aRectSLStaticBlendWritesTheScenesNumbersIn() {
        val plan = planRectSLCodeBlend(leftScene, rightScene, CodeBlendOptions(mode = CodeBlendMode.STATIC))
        assertEquals(CodeBlendLanguage.RECTSL, plan.language)
        assertEquals(CodeBlendMode.STATIC, plan.effectiveMode, plan.describe())
        assertEquals(3, plan.movingSites.size, plan.describe())
        val half = plan.bake(0.5)
        assertTrue("0.0 0 ->xy" in half, half)
        assertTrue("2.0 1 ->wh" in half, half)
        val b = bar(half)
        assertEquals(0.0, b.center.x, 1e-9)
        assertEquals(2.0, b.size.x, 1e-9)
        assertEquals(-4.0, bar(plan.bake(0.0)).center.x, 1e-9)
        assertEquals(4.0, bar(plan.bake(1.0)).center.x, 1e-9)
    }

    @Test
    fun aRectSLColourBlendsPerChannelAndStaysHex() {
        val plan = planRectSLCodeBlend(leftScene, rightScene, CodeBlendOptions(mode = CodeBlendMode.STATIC))
        val colour = plan.movingSites.single { it.kind == CodeBlendSiteKind.COLOUR }
        assertEquals("0x800080", colour.staticText(0.5))
        assertTrue("0x800080 solid" in plan.bake(0.5))
        afield.lang.rectsl.RectAnimationOracle.compile(plan.bake(0.25)).program!!
    }

    @Test
    fun aRectSLCountIsWrittenBackAsAnInteger() {
        val plan = planRectSLCodeBlend(rectScene("0", "1", "0xffffff", "4"), rectScene("0", "1", "0xffffff", "9"),
            CodeBlendOptions(mode = CodeBlendMode.STATIC))
        val count = plan.movingSites.single()
        assertEquals("7", count.staticText(0.5), plan.describe())
        val copies = afield.lang.rectsl.RectAnimationOracle.compile(plan.bake(0.5)).program!!.sample(0.0).rects.size
        assertEquals(8, copies, "the bar and seven clones")
    }

    @Test
    fun aRectSLRuntimeBlendIsDeliveredAsStaticWithAReason() {
        val plan = planRectSLCodeBlend(leftScene, rightScene, CodeBlendOptions(mode = CodeBlendMode.RUNTIME))
        assertEquals(CodeBlendMode.STATIC, plan.effectiveMode)
        assertTrue("on the CPU" in plan.downgradeReason, plan.downgradeReason)
        assertTrue(plan.movingSites.none { it.runtimeCapable })
    }

    @Test
    fun aRectSLMixIsRefused() {
        val plan = planRectSLCodeBlend(leftScene, rightScene, CodeBlendOptions(mode = CodeBlendMode.MIX))
        assertEquals(CodeBlendMode.STEP, plan.effectiveMode)
        assertNotNull(plan.refusal)
        assertTrue("not a value" in plan.refusal!!, plan.refusal)
    }

    @Test
    fun aStructuralRectSLDifferenceSteps() {
        val extra = rightScene + "\n\"moon\" rect 2 2 ->xy 1 ->square ;"
        val plan = planRectSLCodeBlend(leftScene, extra, CodeBlendOptions(mode = CodeBlendMode.STATIC))
        assertEquals(CodeBlendMode.STEP, plan.effectiveMode)
        assertTrue("RectSL has no fork" in plan.downgradeReason, plan.downgradeReason)
        val escaped = { n: String -> "\"a\" rect {{ $n }} 0 ->xy 1 ->square ;" }
        val opaque = planRectSLCodeBlend(escaped("1.0"), escaped("2.0"), CodeBlendOptions(mode = CodeBlendMode.STATIC))
        assertEquals(CodeBlendMode.STEP, opaque.effectiveMode, "numbers inside a {{ }} escape are text, not sites")
    }

    @Test
    fun aRectSLKeyPersistsAsCodeAndBlendsThroughTheScope() {
        assertEquals(KValue.RectSL("\"a\" rect ;"), KValue.fromAny(RectSLString("\"a\" rect ;")))
        assertEquals(RectSLString("x"), KValue.RectSL("x").toAny())
        val scope = KeyframeScope()
        val a = scope.Key(mutableMapOf("scene" to RectSLString(leftScene)))
        val b = scope.Key(mutableMapOf("scene" to RectSLString(rightScene)))
        assertEquals(RectSLString(leftScene), scope.interpolate(a, b, 0.5)["scene"], "no codeBlend: the scene steps")
        scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.STATIC)
        val half = scope.interpolate(a, b, 0.5)["scene"] as RectSLString
        assertEquals(0.0, bar(half.value).center.x, 1e-9)
        assertEquals(CodeBlendLanguage.RECTSL, scope.codeBlendPlans(a, b).getValue("scene").language)
    }
}
