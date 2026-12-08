@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.animation.keyframes

import afield.data.collections.get
import afield.data.collections.invoke
import afield.data.collections.times
import afield.document.context.Why
import afield.document.context.why
import afield.document.graph.minusAssign
import afield.document.graph.named
import afield.document.graph.plusAssign
import afield.document.properties.compareTo
import afield.document.workspace.file
import afield.document.workspace.path
import afield.geometry.mesh.rounded
import afield.geometry.mesh.summary
import afield.graphics.interaction.pointer
import afield.graphics.render.arrow
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.rangeTo
import afield.graphics.text.layout
import afield.math.autodiff.clamp
import afield.math.autodiff.compareTo
import afield.math.autodiff.div
import afield.math.autodiff.minus
import afield.math.autodiff.plus
import afield.math.autodiff.round
import afield.math.autodiff.sign
import afield.math.autodiff.times
import afield.math.functions.behaviour
import afield.math.linalg.f
import afield.math.linalg.invoke
import afield.math.linalg.rarr
import afield.math.linalg.remAssign
import afield.math.linalg.set
import afield.math.linalg.times
import afield.math.linalg.vec
import afield.math.statistics.noise
import afield.math.statistics.random
import afield.math.units.div
import afield.math.units.minus
import afield.math.units.plus
import afield.math.units.times
import afield.media.image.Component
import afield.media.image.close
import afield.media.image.split
import afield.runtime.execution.go
import afield.runtime.lifecycle.cached
import afield.runtime.lifecycle.once
import afield.study.source.SourceBackedBlock
import afield.study.source.sourceBlock

import afield.audio.synth.*
import afield.data.collections.m
import afield.data.collections.s
import afield.document.properties.clear
import afield.geometry.mesh.contains
import afield.graphics.render.label
import afield.math.autodiff.maxOf
import afield.math.autodiff.minOf
import afield.math.functions.rewrite
import afield.math.linalg.arg
import afield.math.linalg.i
import afield.math.linalg.x
import afield.runtime.execution.end
import afield.runtime.execution.start
import afield.study.ui.numbers
import afield.ui.visualization.ToHTML
import afield.lang.stacksl.StackSLCompileOptions
import afield.lang.stacksl.StackSLNumericFormKind
import afield.lang.stacksl.compileStackSL
import afield.lang.stacksl.stackSLNumericForm
import afield.math.linalg.DualQuaternionf
import afield.math.linalg.Quaternionf
import afield.math.linalg.Vector2d
import afield.math.linalg.Vector2dc
import afield.math.linalg.Vector2f
import afield.math.linalg.Vector2fc
import afield.math.linalg.Vector3d
import afield.math.linalg.Vector3dc
import afield.math.linalg.Vector3f
import afield.math.linalg.Vector3fc
import afield.math.linalg.Vector4d
import afield.math.linalg.Vector4dc
import afield.math.linalg.Vector4f
import afield.math.linalg.Vector4fc
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Blending two *code* keyframes by finding the structure they share and interpolating the numbers
 * they do not.
 *
 * A [KeyframeScope] can snapshot code as well as values: a `stack.auto` StackSL program through
 * [KeyframeScope.stackAuto], and a Kotlin expression through the `sourceBlock { }` macro. Two such
 * snapshots have no midpoint in general — half a program is not a program — so
 * [KeyframeScope.interpolate] steps them, taking the right-hand source once `t >= 1`. That is all
 * that is available when the two programs disagree about what they do.
 *
 * When they *agree* about what they do and differ only in numbers, there is a real midpoint, and
 * this file finds it. Both sources are lexed, the two token streams are aligned, and every place
 * where the alignment pairs a number with a number becomes a [CodeBlendSite]. Anything the
 * alignment cannot pair is a [CodeBlendDivergence]. A program built from the left structure with
 * the right numbers, where the two structures differ, is neither keyframe at either end, so a
 * divergence has to be dealt with by something other than a number.
 *
 * ## Forks: blending around a difference
 *
 * For Kotlin, a divergence does not cost the whole slot. The planner widens each one to the smallest
 * span that is a complete expression in *both* sources — bounded by tokens the two share, brackets
 * balanced, and binding at least as tightly as the operators on either side — and makes that span a
 * [CodeBlendFork]. A fork is the one place a blend evaluates both keyframes: the span is replaced by
 * `kfFork(t, { left }, { right })`, which runs the left code and the right code, each as written,
 * and mixes the two results with [kfMixValues]. Everything outside the forks is still blended number
 * by number, so a fork's code reads the *blended* values of the variables around it.
 *
 * With `calm` ending `(carrier + ripple) * envelope * envelope + 0.1` and `restless` ending
 * `(carrier + ripple) * envelope + 0.3`, the fork is `(carrier + ripple) * envelope * envelope`
 * against `(carrier + ripple) * envelope`; `carrier`, `ripple` and `envelope` are computed once from
 * blended numbers, and `0.1` against `0.3` is an ordinary site after the fork.
 *
 * A value [kfMixValues] cannot mix — a `String`, a `Boolean`, `Unit` — steps at that fork alone, as
 * the whole slot used to. A span whose top level is a comparison or a logical operator is not
 * offered as a fork at all, so a changed condition widens to the `if` around it and the two branches
 * cross-fade instead of one replacing the other at `t = 1`. If nothing smaller works, the fork is
 * the whole body.
 *
 * ## Forks in StackSL
 *
 * A StackSL program has no brackets to say where an expression starts, so a StackSL fork is found
 * by stack effect instead, and checked by the compiler rather than by a grammar. A span is a
 * candidate when, on both sides, it takes the same number of values off the stack — none, one or
 * two — and leaves one. Its fork feeds both sides the same inputs with the stack words and mixes:
 *
 * ```
 * fbm                       ->  dup fbm swap noise ?pc.keyframeBlend .x mix
 * ```
 *
 * with `L R t mix` for a span that takes nothing and `over over L rot rot R t mix` for one that
 * takes two. Whether a span really behaves like that — whether it reads below what it takes, leaves
 * a second value, or writes a mark the code after it reads — is not worked out from a table of
 * arities. Each side is compiled with the other side's value dropped (`L R drop`, `L R swap drop`
 * and the like), and the span is accepted only if the root function that comes out is the original
 * program's, value for value. Spans inside a `: definition ;` are not forked; a divergence there
 * still steps the slot.
 *
 * ## The two ways to spend the blend
 *
 * [CodeBlendMode.STATIC] writes the interpolated numbers into the source and hands back a new
 * program, which the slot then compiles. It reaches every site — including StackSL's modifier chains
 * and random ranges, whose grammar demands literals — and it costs a shader compile (or, for Kotlin,
 * a K2 compile) per value of `t`. Scrubbing a timeline or stepping between two looks is what it is
 * for; sixty times a second is not.
 *
 * [CodeBlendMode.RUNTIME] emits *one* program in which each moving site reads the blend from
 * outside. The program is then invariant in `t`, so it compiles once and animates for free. StackSL
 * gets there by rewriting `0.5` as `0.2 0.9 ?pc.keyframeBlend .x mix` — a push of each endpoint and
 * the builtin `mix`, which leaves one value on the stack exactly as the literal it replaced did, so
 * the surrounding stack arithmetic is untouched. Kotlin gets there by rewriting `0.5f` as
 * `afield.animation.keyframes.kfMix(0.2f, 0.9f, ...)`. Sites a mix expression cannot reach — see
 * [StackSLNumericFormKind] — make the plan report [CodeBlendPlan.runtimeCapable] false, and a
 * RUNTIME request over one of those falls back to STATIC and says so.
 *
 * [CodeBlendMode.MIX] skips the alignment altogether. Its plan is a single fork whose two sides are
 * the two whole programs, so the blend runs both and mixes what they return — the cross-fade of two
 * outputs that STATIC and RUNTIME are the alternative to. Like RUNTIME it compiles once.
 *
 * ## The push-constant convention
 *
 * A StackSL program can only read what the host has already put in the shader, and a `stack.auto`
 * slot cannot declare a uniform of its own. So the blend parameter arrives by convention: declare a
 * `vec4` called `keyframeBlend` in the shader's push-constant block, and register the matching
 * keyframe lane so the scope can write it.
 *
 * ```
 * layout(push_constant) uniform Controls {
 *     vec4 keyframeBlend;
 * } pc;
 * ```
 * ```kotlin
 * scope.target("keyframeBlend", get = { null }, set = { v -> quad.keyframeBlend = { v as Vector4f } })
 * scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.RUNTIME)
 * ```
 *
 * [KeyframeScope.interpolate] then fills that lane with [keyframeBlendVector] on every blend, and
 * the four components are four shapes of the same parameter — see [CodeBlendLane]. A vec4 rather
 * than a float because a push-constant block is padded to vec4 boundaries anyway, and because a
 * program that wants the eased blend for one number and the raw one for another should not need a
 * second uniform to say so.
 *
 * The names are defaults ([keyframeBlendPushConstant], [keyframeBlendKey]); a shader whose block
 * instance is called something other than `pc` sets [CodeBlendOptions.stackSLRead] to match.
 */

/** Which of the two languages a [CodeBlendPlan] was built from. */
enum class CodeBlendLanguage {
    /** A `stack.auto` StackSL program, held in a keyframe as a [StackSLString]. */
    STACKSL,

    /** A Kotlin expression, held in a keyframe as a `SourceBackedBlock`. */
    KOTLIN,

    /**
     * A whole GLSL shader stage — a box's `fragment`, say — held in a keyframe as a [GlslString].
     * Numbers blend as in the other two; a structural difference has no fork (there is no type
     * information to say a span can be mixed) and steps, and [CodeBlendMode.MIX] runs both shaders'
     * `main` bodies and mixes their outputs — see [planGlslCodeBlend].
     */
    GLSL,

    /**
     * A RectSL scene — a box's `rectSL`, or a `#rectsl` program — held in a keyframe as a
     * [RectSLString]. Its numbers and hex colours are the scene's knobs ([afield.lang.rectsl.rectSLKnobs]),
     * which the scene compiler reads on the CPU, so [CodeBlendMode.STATIC] is the one mode that moves
     * them: [CodeBlendMode.RUNTIME] writes them in per `t` too, [CodeBlendMode.MIX] is refused, and a
     * structural difference steps — see [planRectSLCodeBlend].
     */
    RECTSL,
}

/** What [KeyframeScope.interpolate] should do when both sides of a slot are code. */
enum class CodeBlendMode {
    /**
     * Take the right-hand source once `t >= 1` and the left one before that — the behaviour a scope
     * has with no code blend configured, and what every other mode falls back to when its plan
     * cannot be built: two sources whose divergences no [CodeBlendFork] covers, a StackSL [MIX] the
     * compiler will not fork, or a refused pair (see [CodeBlendPlan.refusal]). The plan says which
     * in [CodeBlendPlan.downgradeReason].
     */
    STEP,

    /**
     * Write the interpolated numbers into the source, producing a different program for every `t`.
     * Reaches every numeric site; costs a compile per value of `t`.
     */
    STATIC,

    /**
     * Emit one program that reads the blend parameter at runtime. Compiles once; needs the
     * push-constant convention for StackSL, and cannot reach sites whose grammar demands a literal.
     *
     * For a Kotlin blend the emitted block is a *rehydrating* `SourceBackedBlock`: it compiles its
     * generated source for the box the two keyframes came from, on first call, wherever it is called
     * from — see [SourceBackedBlock].
     */
    RUNTIME,

    /**
     * Run both whole programs and mix what they return — a cross-fade of the two keyframes' outputs,
     * with no alignment of their code at all.
     *
     * The plan is one [CodeBlendFork] whose two sides are the two complete sources, so the blended
     * program is `kfFork(t, { left }, { right })` (Kotlin) or the StackSL fork spelling. Like
     * [RUNTIME] it compiles once and reads `t` at run time. What can be mixed is what [kfMixValues]
     * can mix — two lists of different lengths blend their length too — and a `String` or a
     * `Boolean` holds the left value until `t` reaches 1. A StackSL program with a `: definition ;` in it, or one whose whole program
     * cannot be forked, steps instead.
     */
    MIX,
}

/**
 * Which component of the blend `vec4` a runtime-blended program reads.
 *
 * All four carry the same `t`, differently shaped, so a program can pick per number: [RAW] to match
 * what the numeric lanes of the same keyframe are doing, [CLAMPED] for a value that must not
 * overshoot, [SMOOTH] for one that should ease, [COMPLEMENT] to write a mix the other way round
 * without a `1-`.
 */
enum class CodeBlendLane(
    /** The component index in the blend vec4, and the offset [keyframeBlendAmount] reads. */
    val component: Int,
    /** The StackSL swizzle word that selects this component. */
    val swizzle: String
) {
    /** `t` exactly as passed, unclamped — so a blend past either end extrapolates, as numbers do. */
    RAW(0, ".x"),

    /** `t` clamped to `0..1`. */
    CLAMPED(1, ".y"),

    /** `smoothstep(0, 1, t)`: clamped, and eased at both ends. */
    SMOOTH(2, ".z"),

    /** `1 - clamp(t)`, the complement of [CLAMPED]. */
    COMPLEMENT(3, ".w"),
}

/**
 * The conventional StackSL read expression for the blend push constant: a `vec4 keyframeBlend`
 * member of a push-constant block whose instance is called `pc`.
 *
 * It is the default of [CodeBlendOptions.stackSLRead] and it is text, not a binding — StackSL emits
 * an external read verbatim into the GLSL it generates, so this string has to name something the
 * surrounding shader really declares. A shader that does not gets a GLSL compile error naming
 * `pc.keyframeBlend`, reported on the box the way any other shader error is.
 */
const val keyframeBlendPushConstant: String = "pc.keyframeBlend"

/**
 * The default keyframe lane name the blend vec4 is written to: `keyframeBlend`.
 *
 * A scope only writes it when a target of this name is registered, so the convention costs nothing
 * until it is used and never invents a slot.
 */
const val keyframeBlendKey: String = "keyframeBlend"

/**
 * How a scope should blend code: which [CodeBlendMode], which [CodeBlendLane], and the two names the
 * push-constant convention needs.
 *
 * A data class because a [KeyframeScope]'s plan cache is keyed on it — changing any option
 * invalidates the cached plans rather than leaving a program built under the old ones running.
 */
data class CodeBlendOptions(
    /** What to do with two code values. Defaults to [CodeBlendMode.STEP], the pre-existing behaviour. */
    val mode: CodeBlendMode = CodeBlendMode.STEP,
    /** Which component of the blend vec4 a runtime-blended program reads. */
    val lane: CodeBlendLane = CodeBlendLane.RAW,
    /** The GLSL expression a runtime-blended StackSL program, or a blended GLSL shader, reads the blend from. */
    val stackSLRead: String = keyframeBlendPushConstant,
    /** The keyframe lane [KeyframeScope.interpolate] writes [keyframeBlendVector] to, when registered. */
    val blendKey: String = keyframeBlendKey,
)

/** How the numbers of one [CodeBlendSite] are interpolated. */
enum class CodeBlendInterpolation {
    /** Component by component, linearly. */
    LERP,

    /** As a quaternion, along the shorter arc. */
    SLERP,

    /** As a dual quaternion — a screw motion, rotation and translation together. */
    SCLERP,
}

/**
 * What kind of thing one blended site is, which decides both how its numbers move and whether a
 * runtime blend can reach it.
 */
enum class CodeBlendSiteKind(
    /** How this site's numbers are interpolated. */
    val interpolation: CodeBlendInterpolation,
    /** Whether the site can be rewritten as a mix expression the program evaluates every frame. */
    val runtimeCapable: Boolean
) {
    /** A single number: `0.5`, `-2`, `1.5f`. */
    NUMBER(CodeBlendInterpolation.LERP, true),

    /** A vector: StackSL's `[0.2,0.4]`, Kotlin's `Vector3f(...)` or `vec(...)`. */
    VECTOR(CodeBlendInterpolation.LERP, true),

    /** A `Quaternionf(x, y, z, w)`, blended along the shorter arc rather than component by component. */
    QUATERNION(CodeBlendInterpolation.SLERP, true),

    /** A `DualQuaternionf(Quaternionf(...), Quaternionf(...))`, blended as a screw motion. */
    DUAL_QUATERNION(CodeBlendInterpolation.SCLERP, true),

    /** StackSL's random-range literal `0.2_0.8`, whose grammar demands two literals. */
    RANGE(CodeBlendInterpolation.LERP, false),

    /** A StackSL modifier chain such as `0.5s2` or `|n4p0.25`, likewise literal-only. */
    MODIFIER(CodeBlendInterpolation.LERP, false),

    /**
     * A GLSL integer literal — a loop count, an array size, a `layout` location. GLSL's `mix` has no
     * integer form, so only [CodeBlendMode.STATIC] can move one, rounding to the nearest integer.
     */
    INTEGER(CodeBlendInterpolation.LERP, false),

    /**
     * A number in a RectSL scene. The scene compiler reads it on the CPU when it builds the rects, so
     * nothing reads a blend parameter at run time and only [CodeBlendMode.STATIC] can move it. A count
     * (`16 '( … ) repeat`, `10 5 '( … ) grid`) is written back rounded to an integer.
     */
    SCENE_NUMBER(CodeBlendInterpolation.LERP, false),

    /**
     * A RectSL hex colour, `0xff8800` (or eight digits with alpha): blended channel by channel in the
     * values as typed and written back as hex with the same number of digits. Literal-only, as
     * [SCENE_NUMBER] is.
     */
    COLOUR(CodeBlendInterpolation.LERP, false),
}

/**
 * One place two code keyframes hold numbers in the same position — the unit a code blend
 * interpolates.
 *
 * [start] and [end] are a span in the *left* source, because that is the text a blended program is
 * rebuilt from: everything outside the sites is copied through byte for byte, so a blended program
 * keeps the left one's comments, spacing and layout.
 */
class CodeBlendSite internal constructor(
    /** What the site is, and so how it blends. */
    val kind: CodeBlendSiteKind,
    /** Start of the site's span in the left source, inclusive. */
    val start: Int,
    /** End of the site's span in the left source, exclusive. */
    val end: Int,
    /** The site exactly as the left source writes it. */
    val leftText: String,
    /** The site exactly as the right source writes it. */
    val rightText: String,
    /** The numbers the left source holds, in source order. */
    val left: List<Double>,
    /** The numbers the right source holds, in the same order. */
    val right: List<Double>,
    /** The left text split at its numeric spans; one longer than [left], and interleaving with it. */
    internal val skeleton: List<String>,
    /** Per number, whether it must be written back without a decimal point (a Kotlin `Int` or `Long`). */
    internal val integral: List<Boolean>,
    /** Each of the left source's numbers exactly as it spells it, for the ones a blend leaves alone. */
    internal val numberTexts: List<String>,
) {
    /** True when the two sides really differ, and so when a blend has anything to do here. */
    val moving: Boolean =
        left.size != right.size || left.indices.any { abs(left[it] - right[it]) > 0.0 }

    /** Whether a runtime blend can reach this site; false for the literal-only StackSL forms. */
    val runtimeCapable: Boolean get() = kind.runtimeCapable

    /** The site's numbers blended at [t], by [kind]'s interpolation. */
    fun blend(t: Double): List<Double> = when {
        left.size != right.size -> left
        kind.interpolation == CodeBlendInterpolation.SLERP && left.size == 4 -> slerpNumbers(left, right, t)
        kind.interpolation == CodeBlendInterpolation.SCLERP && left.size == 8 -> sclerpNumbers(left, right, t)
        else -> left.indices.map { left[it] + (right[it] - left[it]) * t }
    }

    /**
     * The site rewritten with its numbers blended at [t] — the [CodeBlendMode.STATIC] substitution.
     *
     * A number the two sides agree on is written back as the left source spelled it rather than
     * re-formatted, so blending the amount of `0.5s2` gives `0.7s2` and not `0.7s2.0`. A site is
     * atomic — one changed component rewrites the whole token — and this is what keeps that from
     * showing.
     */
    fun staticText(t: Double): String {
        val values = blend(t)
        if (kind == CodeBlendSiteKind.COLOUR && values.size == left.size && left.size == right.size) {
            return "0x" + values.joinToString("") { "%02x".format(it.roundToLong().coerceIn(0, 255)) }
        }
        return buildString {
            skeleton.forEachIndexed { i, piece ->
                append(piece)
                if (i >= values.size) return@forEachIndexed
                val unchanged = i < right.size && left[i] == right[i]
                val original = numberTexts.getOrNull(i)
                if (unchanged && original != null) {
                    append(original)
                } else {
                    append(formatBlendNumber(values[i], integral.getOrElse(i) { false }))
                }
            }
        }
    }

    /** The left text, an arrow, the right text — one line of a breakdown. */
    override fun toString(): String = "$leftText -> $rightText"
}

/**
 * One place the alignment could not pair the two sources — the reason a slot is not blendable.
 *
 * A substitution arrives as a single divergence with both sides filled in; an insertion or a
 * deletion leaves the missing side blank. [line] is where to look in the left source, or 0 for a
 * token only the right source has.
 */
class CodeBlendDivergence internal constructor(
    /** Token index in the left stream where the two sources part company. */
    val index: Int,
    /** Line number in the left source, 1-based, or 0 for a token only the right source has. */
    val line: Int,
    /** What the left source has here, or "" when it has nothing. */
    val left: String,
    /** What the right source has here, or "" when it has nothing. */
    val right: String,
) {
    override fun toString(): String = when {
        left.isEmpty() -> "line $line: only the right source has `$right`"
        right.isEmpty() -> "line $line: only the left source has `$left`"
        else -> "line $line: `$left` vs `$right`"
    }
}

/**
 * One span of two Kotlin keyframes that differs in structure and is blended by running both sides
 * and mixing what they return.
 *
 * The span is a complete expression in each source — [leftText] in the left, [rightText] in the
 * right — with the same shared tokens on either side of it, so either text can stand in the other's
 * place. A blended program writes it as `kfFork(t, { left }, { right })`; see [kfFork] for what
 * happens at run time, and the file overview for how the span is chosen.
 *
 * Numbers inside a fork are not blended: each side runs with its own, which is what makes the fork
 * exactly the left code at `t = 0` and exactly the right code at `t = 1`.
 */
class CodeBlendFork internal constructor(
    /** Start of the span in the left source, inclusive. */
    val start: Int,
    /** End of the span in the left source, exclusive. */
    val end: Int,
    /** Start of the span in the right source, inclusive. */
    val rightStart: Int,
    /** End of the span in the right source, exclusive. */
    val rightEnd: Int,
    /** The span as the left source writes it. */
    val leftText: String,
    /** The span as the right source writes it. */
    val rightText: String,
    /** Line number of the span's start in the left source, 1-based. */
    val line: Int,
    /** The divergences this fork absorbs. */
    val divergences: List<CodeBlendDivergence>,
    /** Which language the fork is written in, which decides how [text] spells it. */
    internal val language: CodeBlendLanguage = CodeBlendLanguage.KOTLIN,
    /**
     * For StackSL, how many values the span takes off the stack — 0, 1 or 2 — and so which stack
     * words feed both sides the same inputs. Always 0 for Kotlin.
     */
    val inputs: Int = 0,
) {
    /**
     * The fork as it appears in a blended program, with [blend] as the text of its blend argument:
     * a number for [CodeBlendMode.STATIC]; a [keyframeBlendAmount] call (Kotlin) or the blend push
     * constant (StackSL) for [CodeBlendMode.RUNTIME].
     */
    internal fun text(blend: String): String = when (language) {
        CodeBlendLanguage.KOTLIN -> "afield.animation.keyframes.kfFork($blend, { $leftText }, { $rightText })"
        CodeBlendLanguage.STACKSL -> stackSLForkText(inputs, leftText, rightText, "$blend mix")
        CodeBlendLanguage.GLSL -> glslMixText(leftText, rightText, blend)
        // planRectSLCodeBlend never builds a fork: a MIX is refused and a structural difference steps.
        CodeBlendLanguage.RECTSL -> leftText
    }

    /** The line, then both sides on one line each. */
    override fun toString(): String =
        "line $line: `${leftText.oneLine()}` | `${rightText.oneLine()}`"
}

private fun String.oneLine(): String = trim().replace(Regex("\\s+"), " ")

/**
 * The alignment of two code keyframes: what they share, where they differ numerically, and where
 * they differ structurally.
 *
 * A plan is a *pure* reading of two strings — building one touches no shader, compiles nothing and
 * writes nothing. [bake] and [runtimeSource] turn it back into program text; [KeyframeScope] caches
 * plans so that the runtime path emits the same text (and, for Kotlin, the same `SourceBackedBlock`)
 * for every `t`, which is the reason that path is cheap.
 */
class CodeBlendPlan internal constructor(
    /** Which language was aligned. */
    val language: CodeBlendLanguage,
    /** The options the plan was built under; a scope's plan cache is keyed on these. */
    val options: CodeBlendOptions,
    /** The left source, verbatim — what [bake] and [runtimeSource] rebuild from. */
    val leftSource: String,
    /** The right source, verbatim. */
    val rightSource: String,
    /**
     * Every numeric site the alignment paired outside a fork, moving or not, in left-source order.
     * Numbers inside a fork belong to the fork's two sides and are not listed here.
     */
    val sites: List<CodeBlendSite>,
    /** Every token pair the alignment could not reconcile. Empty means the two structures agree. */
    val divergences: List<CodeBlendDivergence>,
    /**
     * The spans blended by running both sides, in left-source order. Between them they cover every
     * divergence, or the list is empty and a divergent plan steps.
     */
    val forks: List<CodeBlendFork> = emptyList(),
    /**
     * Why this pair cannot be blended in any mode, whatever its sources say — two Kotlin keyframes
     * from different boxes, which have no box to compile a blend in — or null for an ordinary plan.
     * A refused plan has no sites and steps; [downgradeReason] is this text.
     */
    val refusal: String? = null,
) : ToHTML {

    /** The sites that actually differ between the two sources. */
    val movingSites: List<CodeBlendSite> = sites.filter { it.moving }

    /**
     * True when a blend between the two sources exists: they share one structure, or every place
     * they do not is covered by a [CodeBlendFork].
     */
    val blendable: Boolean = refusal == null && (divergences.isEmpty() || forks.isNotEmpty())

    /** True when every moving site can be rewritten as a mix, so [CodeBlendMode.RUNTIME] is available. */
    val runtimeCapable: Boolean = blendable && movingSites.all { it.runtimeCapable }

    /**
     * The mode this plan can actually deliver, which is [CodeBlendOptions.mode] unless something
     * stopped it: a structural divergence drops any mode to [CodeBlendMode.STEP], and a
     * literal-only site drops [CodeBlendMode.RUNTIME] to [CodeBlendMode.STATIC]. A
     * [CodeBlendMode.MIX] plan drops to [CodeBlendMode.STEP] only when its whole-program fork could
     * not be built.
     */
    val effectiveMode: CodeBlendMode = when {
        options.mode == CodeBlendMode.STEP -> CodeBlendMode.STEP
        !blendable -> CodeBlendMode.STEP
        options.mode == CodeBlendMode.RUNTIME && !runtimeCapable -> CodeBlendMode.STATIC
        else -> options.mode
    }

    /** True when [effectiveMode] is not what was asked for, and so when the breakdown is worth reading. */
    val downgraded: Boolean get() = effectiveMode != options.mode

    /** Why [effectiveMode] is not [CodeBlendOptions.mode], or "" when it is. */
    val downgradeReason: String get() = when {
        !downgraded -> ""
        refusal != null -> refusal
        options.mode == CodeBlendMode.MIX && language == CodeBlendLanguage.STACKSL ->
            "a StackSL program with a definition in it, or one that does not compile as a fork, cannot be mixed whole; stepping instead"
        !blendable && language == CodeBlendLanguage.RECTSL ->
            "the two scenes differ structurally in ${divergences.size} place(s), and RectSL has no fork; stepping instead"
        language == CodeBlendLanguage.RECTSL ->
            "a RectSL scene is compiled to rects on the CPU, so nothing reads a blend parameter at run time; " +
                "the ${movingSites.size} moving site(s) are written in per t instead"
        !blendable && language == CodeBlendLanguage.GLSL ->
            "the two shaders differ structurally in ${divergences.size} place(s), and GLSL text has no fork; " +
                "stepping instead (MIX runs both shaders and mixes their outputs)"
        !blendable -> "the two sources differ structurally in ${divergences.size} place(s); stepping instead"
        else -> "${movingSites.count { !it.runtimeCapable }} moving site(s) can only be blended by " +
            "rewriting the source, so this recompiles per t"
    }

    /**
     * The left source with every moving site's numbers interpolated at [t] — a different program for
     * every `t`, and the only mode that can reach a literal-only site.
     *
     * Text outside the sites is copied through unchanged, so the result reads like the left program
     * with different numbers in it. At `t == 0` the numbers are the left ones again, though a number
     * written `.5` comes back as `0.5`: it is re-formatted from its value, not restored from its text.
     *
     * A fork is written as its left text at `t <= 0`, its right text at `t >= 1`, and as a [kfFork]
     * call with `t` as a literal in between — forks do not extrapolate.
     */
    fun bake(t: Double): String = rewrite({ site -> site.staticText(t) }) { fork ->
        when {
            t <= 0.0 -> fork.leftText
            t >= 1.0 -> fork.rightText
            else -> fork.text(formatBlendNumber(t, false))
        }
    }

    /**
     * The one program a [CodeBlendMode.RUNTIME] blend runs: every moving site replaced by a mix of
     * the two endpoints against the blend parameter.
     *
     * Invariant in `t`, which is the point — a slot handed this text twice sees no change and does
     * not recompile. For [CodeBlendLanguage.STACKSL] the parameter is the push-constant read named by
     * [CodeBlendOptions.stackSLRead]; for [CodeBlendLanguage.KOTLIN] it is [keyframeBlendAmount]
     * against this plan's own [runtimeId], which [drive] writes.
     */
    val runtimeSource: String by lazy {
        val amount = "afield.animation.keyframes.keyframeBlendAmount($runtimeId, ${options.lane.component})"
        val stackSLAmount = "?${options.stackSLRead} ${options.lane.swizzle}"
        rewrite({ site ->
            when (language) {
                CodeBlendLanguage.STACKSL ->
                    "${site.leftText} ${site.rightText} ?${options.stackSLRead} ${options.lane.swizzle} mix"
                CodeBlendLanguage.KOTLIN ->
                    "afield.animation.keyframes.kfMix(${site.leftText}, ${site.rightText}, $amount)"
                CodeBlendLanguage.GLSL ->
                    "mix(${site.leftText}, ${site.rightText}, ${options.stackSLRead}${options.lane.swizzle})"
                // Unreached: every RectSL site is literal-only, so a RUNTIME plan with a moving site is STATIC.
                CodeBlendLanguage.RECTSL -> site.leftText
            }
        }) { fork ->
            fork.text(
                when (language) {
                    CodeBlendLanguage.STACKSL -> stackSLAmount
                    CodeBlendLanguage.GLSL, CodeBlendLanguage.RECTSL -> "${options.stackSLRead}${options.lane.swizzle}"
                    CodeBlendLanguage.KOTLIN -> amount
                }
            )
        }
    }

    /**
     * The registry slot a Kotlin runtime blend reads its parameter from, allocated on first use.
     *
     * One per plan, so two blends running at once do not read each other's `t`. Slots are never
     * released: a plan lives as long as the [KeyframeScope] cache entry holding it, and that cache is
     * keyed on the two sources, so the count is the number of distinct code pairs a session blends
     * rather than a per-frame leak.
     */
    val runtimeId: Int by lazy { BlendRegistry.allocate() }

    /**
     * [runtimeSource] for a slot that holds a Kotlin *function* (a `SourceBackedFunction`) rather than
     * a block: a one-argument lambda that evaluates the whole blended source on every call and calls
     * what it produces.
     *
     * A function's source is evaluated once, to make the function, and then the function is called
     * many times — so a site or fork in its preamble (a `run { val samples = ... }` around the
     * lambda) would read `t` once and freeze. Re-evaluating per call makes every site read the live
     * `t`, the same promise [CodeBlendMode.RUNTIME] and [CodeBlendMode.MIX] make for a block, at the
     * cost of rebuilding the endpoint function on each call. Only meaningful for
     * [CodeBlendLanguage.KOTLIN]; [kfMixValues] mixes the two functions a whole-source fork yields.
     */
    val runtimeFunctionSource: String by lazy {
        "{ argument: Any? -> afield.animation.keyframes.kfCall($runtimeSource, argument) }"
    }

    /**
     * Publish [t] as this plan's runtime blend parameter, for a [CodeBlendLanguage.KOTLIN] blend to
     * read on its next invocation. A no-op for StackSL, whose parameter travels as a push constant.
     */
    fun drive(t: Double) {
        if (language == CodeBlendLanguage.KOTLIN) BlendRegistry.write(runtimeId, t)
    }

    /** The plan as text: the counts, the downgrade if any, then a line per moving site and divergence. */
    fun describe(): String = buildString {
        val forkCount = if (forks.isEmpty()) "" else ", ${forks.size} fork(s)"
        appendLine(
            "${language.name.lowercase()} blend: ${movingSites.size} moving site(s) of ${sites.size}, " +
                "${divergences.size} divergence(s)$forkCount — ${options.mode} -> $effectiveMode"
        )
        if (downgraded) appendLine("  downgraded: $downgradeReason")
        movingSites.forEach { site ->
            appendLine("  ${site.kind.name.lowercase()}${if (site.runtimeCapable) "" else " (literal-only)"}: $site")
        }
        forks.forEach { appendLine("  fork: $it") }
        if (forks.isEmpty()) divergences.forEach { appendLine("  divergence: $it") }
    }

    /**
     * The breakdown as HTML: the header counts, a row per moving site with its midpoint, and a row
     * per divergence.
     *
     * This is what the keyframe browser shows for a pair of keys, and what a box gets from
     * `display(plan)` — the point of both being to see *why* a blend did or did not happen before
     * wondering why the picture is not moving.
     */
    override fun toHTML(): String = codeBlendPlanHtml(this)

    /** One line: what was asked for, what will happen, and how many sites are in play. */
    override fun toString(): String =
        "CodeBlendPlan(${language.name.lowercase()}, ${options.mode}->$effectiveMode, " +
            "${movingSites.size}/${sites.size} moving, ${divergences.size} divergent" +
            (if (forks.isEmpty()) "" else ", ${forks.size} forked") +
            (if (refusal == null) ")" else ", refused)")

    /** The left source with each moving site and each fork replaced, in source order. */
    private fun rewrite(siteText: (CodeBlendSite) -> String, forkText: (CodeBlendFork) -> String): String {
        if (movingSites.isEmpty() && forks.isEmpty()) return leftSource
        val pieces = movingSites.map { Triple(it.start, it.end, siteText(it)) } +
            forks.map { Triple(it.start, it.end, forkText(it)) }
        val out = StringBuilder(leftSource.length)
        var cursor = 0
        pieces.sortedBy { it.first }.forEach { (start, end, text) ->
            out.append(leftSource, cursor, start)
            out.append(text)
            cursor = end
        }
        out.append(leftSource, cursor, leftSource.length)
        return out.toString()
    }
}

/**
 * The blend parameter as the `vec4` the push-constant convention expects: the same `t` in the four
 * shapes of [CodeBlendLane].
 *
 * `x` is `t` untouched — unclamped, because the numeric lanes of the same keyframe extrapolate too,
 * and a code blend that silently stopped at the ends would disagree with them.
 */
fun keyframeBlendVector(t: Double): Vector4f {
    val clamped = t.coerceIn(0.0, 1.0)
    val smooth = clamped * clamped * (3.0 - 2.0 * clamped)
    return Vector4f(t.toFloat(), clamped.toFloat(), smooth.toFloat(), (1.0 - clamped).toFloat())
}

/**
 * Read blend slot [id]'s parameter on component [component] — the function a
 * [CodeBlendMode.RUNTIME] Kotlin blend calls, once per number, every time the block runs.
 *
 * Emitted into generated source fully qualified, so it resolves inside a `sourceBlock` body without
 * the box having imported anything. An unknown [id] reads 0, which makes a blend whose plan has gone
 * behave as its left-hand keyframe rather than throw inside somebody's draw loop.
 */
fun keyframeBlendAmount(id: Int, component: Int = CodeBlendLane.RAW.component): Double =
    BlendRegistry.read(id, component)

/** Blend two `Double`s linearly — the generated call behind a blended Kotlin `Double` literal. */
fun kfMix(a: Double, b: Double, t: Double): Double = a + (b - a) * t

/** Blend two `Float`s linearly, staying a `Float` so a blended `1.5f` still fits a `Float` uniform. */
fun kfMix(a: Float, b: Float, t: Double): Float = (a + (b - a) * t).toFloat()

/** Blend two `Int`s and round, so a blended `Int` literal is still an `Int`. */
fun kfMix(a: Int, b: Int, t: Double): Int = (a + (b - a) * t).roundToLong().toInt()

/** Blend two `Long`s and round, for a literal written with an `L`. */
fun kfMix(a: Long, b: Long, t: Double): Long = (a + (b - a) * t).roundToLong()

/** Blend two vec2s component by component, into a fresh vector. */
fun kfMix(a: Vector2fc, b: Vector2fc, t: Double): Vector2f = Vector2f(a).lerp(b, t.toFloat())

/** Blend two vec3s component by component, into a fresh vector. */
fun kfMix(a: Vector3fc, b: Vector3fc, t: Double): Vector3f = Vector3f(a).lerp(b, t.toFloat())

/** Blend two vec4s component by component, into a fresh vector. */
fun kfMix(a: Vector4fc, b: Vector4fc, t: Double): Vector4f = Vector4f(a).lerp(b, t.toFloat())

/** Blend two quaternions along the shorter arc, into a fresh quaternion. */
fun kfMix(a: Quaternionf, b: Quaternionf, t: Double): Quaternionf = Quaternionf(a).slerp(b, t.toFloat())

/** Blend two rigid transforms as a screw motion, into a fresh dual quaternion. */
fun kfMix(a: DualQuaternionf, b: DualQuaternionf, t: Double): DualQuaternionf =
    DualQuaternionf(a).sclerp(b, t.toFloat())

/**
 * Run the left code, the right code, or both, and mix — the generated call behind a [CodeBlendFork].
 *
 * At `t <= 0` only [left] runs and at `t >= 1` only [right] does, so a fork is exactly one keyframe
 * at each end and does not extrapolate. In between, [left] runs first; if what it returns is
 * something [kfMixValues] can mix, [right] runs too and the two are mixed at [t]. If it is not — a
 * `String`, a `Boolean`, `Unit` — [right] never runs and the fork holds the left value until `t`
 * reaches 1, which is what stepping the whole slot used to do, confined to this one span.
 *
 * Inline so that the two blocks are not lambdas at all once compiled: they can `return` from the
 * code around them, and they cost no allocation per call.
 */
inline fun <T> kfFork(t: Double, left: () -> T, right: () -> T): T {
    if (t <= 0.0) return left()
    if (t >= 1.0) return right()
    val a = left()
    if (!kfMixable(a)) return a
    @Suppress("UNCHECKED_CAST")
    return kfMixValues(a, right(), t) as T
}

/**
 * Whether [kfMixValues] has anything to do with a value like [a]: a number, a vector, a quaternion
 * or a dual quaternion, a `FloatArray` or `DoubleArray`, or a list of any of those.
 */
fun kfMixable(a: Any?): Boolean = when (a) {
    is Number, is Vector2fc, is Vector3fc, is Vector4fc, is Vector2dc, is Vector3dc, is Vector4dc,
    is Quaternionf, is DualQuaternionf, is FloatArray, is DoubleArray, is List<*>, is Function1<*, *> -> true
    else -> false
}

/**
 * Call [f], which must be a one-argument function, with [argument] — the untyped call a blended
 * function's generated source makes, so that it compiles whatever parameter type the two keyframes'
 * functions declare.
 */
fun kfCall(f: Any?, argument: Any?): Any? {
    require(f is Function1<*, *>) { "a blended function's source produced ${f?.javaClass?.simpleName ?: "null"}, not a function" }
    @Suppress("UNCHECKED_CAST")
    return (f as (Any?) -> Any?)(argument)
}

/**
 * Mix two values a fork produced, keeping [a]'s type: `Double`s, `Float`s, `Int`s and `Long`s as
 * [kfMix] does, vectors component by component, quaternions along the shorter arc, dual quaternions
 * as a screw motion, and arrays and lists element by element — recursively, so a `List<Vector3f>`
 * mixes point by point.
 *
 * Two arrays or lists of different lengths blend their length too: the result has
 * `round(mix(a.size, b.size, t))` elements, the ones both have are mixed, and the rest come from the
 * longer one. A curve sampled 301 times mixed with one sampled 201 times is, half way, 251 samples
 * long, the first 201 of them the two curves mixed and the last 50 the longer curve's own.
 *
 * Two one-argument functions mix to a function that calls both with its argument and mixes the two
 * results at [t] — which is how a fork whose two sides are lambdas, or a [CodeBlendMode.MIX] of two
 * `SourceBackedFunction` keyframes, blends what the functions return rather than stepping.
 *
 * Anything else, or two values of different kinds, come back as [a]: there is no midpoint to give,
 * and holding the left value is the stepping answer.
 */
fun kfMixValues(a: Any?, b: Any?, t: Double): Any? = when {
    a is Double && b is Number -> kfMix(a, b.toDouble(), t)
    a is Float && b is Number -> kfMix(a, b.toFloat(), t)
    a is Int && b is Number -> (a + (b.toDouble() - a) * t).roundToLong().toInt()
    a is Long && b is Number -> (a + (b.toDouble() - a) * t).roundToLong()
    a is Quaternionf && b is Quaternionf -> kfMix(a, b, t)
    a is DualQuaternionf && b is DualQuaternionf -> kfMix(a, b, t)
    a is Vector4fc && b is Vector4fc -> kfMix(a, b, t)
    a is Vector3fc && b is Vector3fc -> kfMix(a, b, t)
    a is Vector2fc && b is Vector2fc -> kfMix(a, b, t)
    a is Vector4dc && b is Vector4dc -> Vector4d(
        kfMix(a.x(), b.x(), t), kfMix(a.y(), b.y(), t), kfMix(a.z(), b.z(), t), kfMix(a.w(), b.w(), t)
    )
    a is Vector3dc && b is Vector3dc -> Vector3d(kfMix(a.x(), b.x(), t), kfMix(a.y(), b.y(), t), kfMix(a.z(), b.z(), t))
    a is Vector2dc && b is Vector2dc -> Vector2d(kfMix(a.x(), b.x(), t), kfMix(a.y(), b.y(), t))
    a is DoubleArray && b is DoubleArray -> DoubleArray(kfMixedSize(a.size, b.size, t)) {
        if (it < a.size && it < b.size) kfMix(a[it], b[it], t) else if (it < a.size) a[it] else b[it]
    }
    a is FloatArray && b is FloatArray -> FloatArray(kfMixedSize(a.size, b.size, t)) {
        if (it < a.size && it < b.size) kfMix(a[it], b[it], t) else if (it < a.size) a[it] else b[it]
    }
    a is List<*> && b is List<*> -> List(kfMixedSize(a.size, b.size, t)) {
        if (it < a.size && it < b.size) kfMixValues(a[it], b[it], t) else if (it < a.size) a[it] else b[it]
    }
    a is Function1<*, *> && b is Function1<*, *> -> { argument: Any? -> kfMixValues(kfCall(a, argument), kfCall(b, argument), t) }
    else -> a
}

/**
 * The length [kfMixValues] gives two sequences of [a] and [b] elements at [t]: their lengths mixed and
 * rounded, kept between the two so that a `t` outside 0..1 cannot ask for elements neither has.
 */
private fun kfMixedSize(a: Int, b: Int, t: Double): Int =
    (a + (b - a) * t).roundToLong().toInt().coerceIn(minOf(a, b), maxOf(a, b))

/**
 * Align two StackSL programs and report what a blend between them would do.
 *
 * The whole token stream is aligned in one pass, `:` and `;` included, so a program that defines the
 * same words in a different order reads as divergent rather than as a reordering. That is the
 * conservative direction: matching definitions by name and blending each body would have to decide
 * what to do with a definition only one side has, and no answer to that is still both keyframes at
 * the ends.
 */
fun planStackSLCodeBlend(
    left: String,
    right: String,
    options: CodeBlendOptions = CodeBlendOptions()
): CodeBlendPlan =
    if (options.mode == CodeBlendMode.MIX) mixPlan(CodeBlendLanguage.STACKSL, left, right, options)
    else buildPlan(CodeBlendLanguage.STACKSL, left, right, options, stackSLBlendTokens(left), stackSLBlendTokens(right))

/**
 * Align two Kotlin expressions and report what a blend between them would do.
 *
 * The lexer is deliberately coarse — comments and whitespace dropped, string and character literals
 * kept whole, numbers and identifiers separated, everything else one character at a time. It knows
 * two things beyond that, and both earn their place: a `+` or `-` in prefix position belongs to the
 * number after it, so `vec(-1f, 2f)` and `vec(1f, 2f)` differ by a number rather than by a token;
 * and a call to one of the vector, quaternion or dual-quaternion constructors whose arguments are
 * all numeric literals is one site rather than several, so a `Quaternionf` blends along the shorter
 * arc instead of drifting through the inside of the sphere component by component.
 *
 * Hexadecimal, binary and unsigned literals stay opaque tokens: there is no `kfMix` for a `UInt`,
 * and an interpolated bitmask is not a thing anybody asked for.
 */
fun planKotlinCodeBlend(
    left: String,
    right: String,
    options: CodeBlendOptions = CodeBlendOptions()
): CodeBlendPlan =
    if (options.mode == CodeBlendMode.MIX) mixPlan(CodeBlendLanguage.KOTLIN, left, right, options)
    else buildPlan(CodeBlendLanguage.KOTLIN, left, right, options, kotlinBlendTokens(left), kotlinBlendTokens(right))

/**
 * Align two GLSL shader stages — two versions of a box's `fragment`, say — and report what a blend
 * between them would do.
 *
 * [CodeBlendMode.STATIC] and [CodeBlendMode.RUNTIME] work as they do for Kotlin, over the same
 * C-shaped lexer: a float literal is a site, written in per `t` or rewritten as
 * `mix(left, right, pc.keyframeBlend.x)` (the read is [CodeBlendOptions.stackSLRead] and the lane's
 * swizzle — the push-constant convention). An integer literal is a [CodeBlendSiteKind.INTEGER] site,
 * which only STATIC can move, because GLSL's `mix` has no integer form. Anything else that differs
 * steps the slot: GLSL text carries no types, so there is no telling that a span is a value `mix`
 * accepts, and a wrong guess is a shader that does not compile.
 *
 * [CodeBlendMode.MIX] needs no alignment. Both shaders' `main` bodies become functions of their own,
 * and a new `main` runs the left one, keeps every declared `out` (and `gl_Position` when a body writes
 * it), runs the right one, and mixes each output against the blend read. It is refused — the plan
 * steps and [CodeBlendPlan.refusal] says why — when the two shaders differ anywhere outside `main`
 * (they must share one interface: inputs, outputs, uniforms, helper functions), when an output is
 * not a `float` or `vecN`, when there is no output at all, or when the shared text never mentions the
 * blend parameter, so the generated `main` could not read it.
 */
fun planGlslCodeBlend(
    left: String,
    right: String,
    options: CodeBlendOptions = CodeBlendOptions()
): CodeBlendPlan =
    if (options.mode == CodeBlendMode.MIX) mixPlan(CodeBlendLanguage.GLSL, left, right, options)
    else buildPlan(CodeBlendLanguage.GLSL, left, right, options, glslBlendTokens(left), glslBlendTokens(right))

/** GLSL through the Kotlin lexer — the two agree on everything a blend looks at — with integers made literal-only. */
private fun glslBlendTokens(source: String): List<BlendToken> =
    foldKotlinSigns(rawKotlinTokens(source)).map { token ->
        if (token.kind != CodeBlendSiteKind.NUMBER || token.integral.singleOrNull() != true) token
        else BlendToken(
            token.text, token.start, token.end, token.line, token.shape, token.numbers, token.skeleton,
            token.integral, token.numberTexts, CodeBlendSiteKind.INTEGER,
        )
    }

/**
 * Align two RectSL scenes and report what a blend between them would do.
 *
 * The numeric sites are the scene's knobs, found by the RectSL tokenizer ([afield.lang.rectsl.rectSLKnobs]):
 * every number and hex colour, including the StackSL numbers of a `material` quote, but not numbers
 * inside a `{{ … }}` Kotlin escape, which are opaque text. Everything between knobs is split at
 * whitespace, `#` comments dropped, and compared word for word.
 *
 * Only [CodeBlendMode.STATIC] moves anything. The scene compiler reads every number on the CPU when it
 * builds the rects, so there is no run-time blend parameter for [CodeBlendMode.RUNTIME] to read; it
 * downgrades to STATIC and says so. [CodeBlendMode.MIX] is refused: a scene is a set of rects, not a
 * value two runs could be mixed into. A structural difference — a rect only one scene has, a different
 * word — steps the slot, as GLSL's does, because RectSL has no fork.
 *
 * A count (the number before `repeat`, `times`, `array`, `radial`, `grid`, `range`, `split`, `linspace`
 * or `data-at`, and `->fps`) written as an integer on both sides is written back rounded, since the
 * compiler truncates it. A hex colour blends per channel, in the values as typed.
 */
fun planRectSLCodeBlend(
    left: String,
    right: String,
    options: CodeBlendOptions = CodeBlendOptions()
): CodeBlendPlan =
    if (options.mode == CodeBlendMode.MIX) mixPlan(CodeBlendLanguage.RECTSL, left, right, options)
    else buildPlan(CodeBlendLanguage.RECTSL, left, right, options, rectSLBlendTokens(left), rectSLBlendTokens(right))

/** The RectSL words that read a count, which the compiler truncates with `toInt()`. */
private val rectSLCountWords = setOf("times", "repeat", "range", "array", "radial", "grid", "split", "linspace", "data-at", "->fps")

/** A RectSL scene as blend tokens: each knob a site, the text between knobs split at whitespace. */
private fun rectSLBlendTokens(source: String): List<BlendToken> {
    val tokens = mutableListOf<BlendToken>()
    fun opaque(from: Int, to: Int) {
        var i = from
        while (i < to) {
            val c = source[i]
            when {
                c.isWhitespace() -> i++
                c == '#' -> while (i < to && source[i] != '\n') i++
                else -> {
                    val start = i
                    while (i < to && !source[i].isWhitespace()) i++
                    val text = source.substring(start, i)
                    tokens += BlendToken(text, start, i, lineOf(source, start), text)
                }
            }
        }
    }
    var cursor = 0
    afield.lang.rectsl.rectSLKnobs(source).forEach { knob ->
        opaque(cursor, knob.start)
        val line = lineOf(source, knob.start)
        if (knob.text.startsWith("0x", ignoreCase = true)) {
            val digits = knob.text.drop(2)
            val channels = digits.chunked(2).map { it.toInt(16).toDouble() }
            tokens += BlendToken(
                knob.text, knob.start, knob.end, line, "<colour ${digits.length}>", channels,
                List(channels.size + 1) { "" }, List(channels.size) { true }, digits.chunked(2), CodeBlendSiteKind.COLOUR,
            )
        } else {
            val count = knob.role.split(' ', '(').any { it in rectSLCountWords } && knob.text.none { it == '.' || it == 'e' || it == 'E' }
            tokens += BlendToken(
                knob.text, knob.start, knob.end, line, "<number>", listOf(knob.value),
                listOf("", ""), listOf(count), listOf(knob.text), CodeBlendSiteKind.SCENE_NUMBER,
            )
        }
        cursor = knob.end
    }
    opaque(cursor, source.length)
    return tokens
}

// ---------------------------------------------------------------------------------------------
// Lexing
// ---------------------------------------------------------------------------------------------

/**
 * One token of either language, with the span it occupies and — when it carries numbers a blend may
 * move — the pieces those numbers sit between.
 *
 * [shape] is what the alignment compares: the token text for an opaque token, and a skeleton with
 * the numbers punched out for a numeric one, so that `0.2` and `0.9` are the same shape and pair up
 * while `fbm` and `noise` do not.
 */
private class BlendToken(
    val text: String,
    val start: Int,
    val end: Int,
    val line: Int,
    val shape: String,
    val numbers: List<Double> = emptyList(),
    val skeleton: List<String> = emptyList(),
    val integral: List<Boolean> = emptyList(),
    val numberTexts: List<String> = emptyList(),
    val kind: CodeBlendSiteKind? = null,
)

/** Line number of [index] in [source], 1-based. */
private fun lineOf(source: String, index: Int): Int {
    var line = 1
    for (i in 0 until index.coerceAtMost(source.length)) if (source[i] == '\n') line++
    return line
}

/**
 * StackSL's own tokenisation, with spans kept.
 *
 * Comment handling mirrors the compiler exactly — `#` and `//` to end of line, `(` to the next `)` —
 * because a blender that disagreed with the compiler about where a token starts would align against
 * a program nobody is running.
 */
private fun stackSLBlendTokens(source: String): List<BlendToken> {
    val tokens = mutableListOf<BlendToken>()
    var i = 0
    while (i < source.length) {
        val ch = source[i]
        when {
            ch.isWhitespace() -> i++
            ch == '#' -> while (i < source.length && source[i] != '\n') i++
            ch == '/' && i + 1 < source.length && source[i + 1] == '/' ->
                while (i < source.length && source[i] != '\n') i++
            ch == '(' -> {
                while (i < source.length && source[i] != ')') i++
                if (i < source.length) i++
            }
            else -> {
                val start = i
                while (i < source.length) {
                    val c = source[i]
                    if (c.isWhitespace() || c == '#' || c == '(') break
                    if (c == '/' && i + 1 < source.length && source[i + 1] == '/') break
                    i++
                }
                if (i > start) tokens += stackSLBlendToken(source, start, i)
            }
        }
    }
    return tokens
}

/** One StackSL token, numeric or opaque, as the alignment wants it. */
private fun stackSLBlendToken(source: String, start: Int, end: Int): BlendToken {
    val text = source.substring(start, end)
    val form = stackSLNumericForm(text)
    if (form == null || form.numbers.isEmpty()) {
        return BlendToken(text, start, end, lineOf(source, start), text)
    }
    val kind = when (form.kind) {
        StackSLNumericFormKind.NUMBER -> CodeBlendSiteKind.NUMBER
        StackSLNumericFormKind.VEC -> CodeBlendSiteKind.VECTOR
        StackSLNumericFormKind.RANGE -> CodeBlendSiteKind.RANGE
        StackSLNumericFormKind.MODIFIER -> CodeBlendSiteKind.MODIFIER
    }
    // A StackSL number is a float however it was written, so `2` may blend to `2.5`; nothing here is
    // ever written back as an integer.
    return BlendToken(
        text = text,
        start = start,
        end = end,
        line = lineOf(source, start),
        shape = form.skeleton.joinToString(" ") + "|" + kind.name,
        numbers = form.numbers,
        skeleton = form.skeleton,
        integral = form.numbers.map { false },
        numberTexts = form.texts,
        kind = kind,
    )
}

/** The Kotlin vector constructors whose all-numeric calls collapse into one typed site. */
private val kotlinVectorConstructors = mapOf(
    "Vector2f" to 2, "Vector3f" to 3, "Vector4f" to 4,
)

/** Lex Kotlin, fold prefix signs into numbers, then collapse the typed constructor calls. */
private fun kotlinBlendTokens(source: String): List<BlendToken> =
    collapseKotlinComposites(source, foldKotlinSigns(rawKotlinTokens(source)))

/**
 * Kotlin, lexed as coarsely as the alignment can afford: trivia dropped, literals whole, numbers and
 * identifiers separated, every other character its own token.
 *
 * Block comments nest, which is Kotlin's rule and not C's: an opener inside a block comment needs
 * its own closer, and getting that wrong would swallow the rest of an expression.
 */
private fun rawKotlinTokens(source: String): List<BlendToken> {
    val tokens = mutableListOf<BlendToken>()
    var i = 0

    fun push(start: Int, end: Int) {
        val text = source.substring(start, end)
        tokens += BlendToken(text, start, end, lineOf(source, start), text)
    }

    while (i < source.length) {
        val c = source[i]
        when {
            c.isWhitespace() -> i++

            c == '/' && i + 1 < source.length && source[i + 1] == '/' ->
                while (i < source.length && source[i] != '\n') i++

            c == '/' && i + 1 < source.length && source[i + 1] == '*' -> {
                var depth = 0
                while (i < source.length) {
                    if (i + 1 < source.length && source[i] == '/' && source[i + 1] == '*') {
                        depth++
                        i += 2
                    } else if (i + 1 < source.length && source[i] == '*' && source[i + 1] == '/') {
                        depth--
                        i += 2
                        if (depth == 0) break
                    } else {
                        i++
                    }
                }
            }

            source.startsWith("\"\"\"", i) -> {
                val start = i
                i += 3
                while (i < source.length && !source.startsWith("\"\"\"", i)) i++
                i = (i + 3).coerceAtMost(source.length)
                push(start, i)
            }

            c == '"' || c == '\'' -> {
                val start = i
                i++
                while (i < source.length && source[i] != c) {
                    if (source[i] == '\\') i++
                    i++
                }
                i = (i + 1).coerceAtMost(source.length)
                push(start, i)
            }

            c == '`' -> {
                val start = i
                i++
                while (i < source.length && source[i] != '`') i++
                i = (i + 1).coerceAtMost(source.length)
                push(start, i)
            }

            c.isDigit() -> {
                val start = i
                i = scanKotlinNumber(source, i)
                tokens += kotlinNumberToken(source, start, i)
            }

            c.isLetter() || c == '_' -> {
                val start = i
                while (i < source.length && (source[i].isLetterOrDigit() || source[i] == '_')) i++
                push(start, i)
            }

            else -> {
                push(i, i + 1)
                i++
            }
        }
    }
    return tokens
}

/** Where the number starting at [from] ends: digits, separators, one exponent, one type suffix. */
private fun scanKotlinNumber(source: String, from: Int): Int {
    var i = from
    if (source.startsWith("0x", i, ignoreCase = true) || source.startsWith("0b", i, ignoreCase = true)) {
        i += 2
        while (i < source.length && (source[i].isLetterOrDigit() || source[i] == '_')) i++
        return i
    }
    while (i < source.length && (source[i].isDigit() || source[i] == '_')) i++
    if (i + 1 < source.length && source[i] == '.' && source[i + 1].isDigit()) {
        i++
        while (i < source.length && (source[i].isDigit() || source[i] == '_')) i++
    }
    if (i < source.length && (source[i] == 'e' || source[i] == 'E')) {
        val mark = i
        i++
        if (i < source.length && (source[i] == '+' || source[i] == '-')) i++
        if (i < source.length && source[i].isDigit()) {
            while (i < source.length && source[i].isDigit()) i++
        } else {
            i = mark
        }
    }
    while (i < source.length && (
            source[i] == 'f' || source[i] == 'F' || source[i] == 'L' ||
                source[i] == 'u' || source[i] == 'U'
            )
    ) i++
    return i
}

/**
 * A Kotlin numeric literal as a blendable token, or as an opaque one when its value cannot be
 * written back: a hex or binary literal, an unsigned one, or anything `toDouble` cannot read.
 */
private fun kotlinNumberToken(source: String, start: Int, end: Int): BlendToken {
    val text = source.substring(start, end)
    val line = lineOf(source, start)
    val opaque = BlendToken(text, start, end, line, text)
    if (text.startsWith("0x", ignoreCase = true) || text.startsWith("0b", ignoreCase = true)) return opaque
    if (text.endsWith("u", ignoreCase = true) || text.endsWith("uL") || text.endsWith("UL")) return opaque

    val suffix = text.takeLastWhile { it == 'f' || it == 'F' || it == 'L' }
    val digits = text.dropLast(suffix.length)
    val value = digits.replace("_", "").toDoubleOrNull() ?: return opaque
    val integral = !digits.contains('.') && !digits.contains('e', ignoreCase = true) &&
        !suffix.equals("f", ignoreCase = true)
    return BlendToken(
        text = text,
        start = start,
        end = end,
        line = line,
        // The shape carries whether the literal is an integer one, so `1` and `1.0` do not pair:
        // rebuilding from the left source would write the blend back as `1`, and an `Int` literal
        // where a `Double` was written can change which overload the expression resolves to.
        shape = " $suffix|NUMBER|$integral",
        numbers = listOf(value),
        skeleton = listOf("", suffix),
        integral = listOf(integral),
        numberTexts = listOf(digits),
        kind = CodeBlendSiteKind.NUMBER,
    )
}

/**
 * Merge a `+` or `-` in prefix position into the number that follows it.
 *
 * Prefix position means the token before the sign is not something a value can end with — not an
 * identifier, a number, a literal, or a closing bracket. Without this, `vec(-1f, 0f)` against
 * `vec(1f, 0f)` aligns as an unmatched `-` and the whole slot reads as divergent.
 */
private fun foldKotlinSigns(tokens: List<BlendToken>): List<BlendToken> {
    val out = mutableListOf<BlendToken>()
    var i = 0
    while (i < tokens.size) {
        val token = tokens[i]
        val next = tokens.getOrNull(i + 1)
        val isSign = token.text == "-" || token.text == "+"
        val previous = out.lastOrNull()
        val prefix = previous == null || previous.text.last().let { last ->
            !(last.isLetterOrDigit() || last == '_' || last == ')' || last == ']' ||
                last == '"' || last == '\'' || last == '`')
        }
        if (isSign && prefix && next != null && next.kind == CodeBlendSiteKind.NUMBER &&
            next.numbers.isNotEmpty() && next.start == token.end
        ) {
            out += BlendToken(
                text = token.text + next.text,
                start = token.start,
                end = next.end,
                line = token.line,
                shape = next.shape,
                numbers = listOf(if (token.text == "-") -next.numbers[0] else next.numbers[0]),
                skeleton = listOf("", next.skeleton.last()),
                integral = next.integral,
                numberTexts = listOf(token.text + next.numberTexts.first()),
                kind = CodeBlendSiteKind.NUMBER,
            )
            i += 2
        } else {
            out += token
            i++
        }
    }
    return out
}

/**
 * Collapse `Vector3f(1f, 2f, 3f)`, `vec(...)`, `Quaternionf(...)` and
 * `DualQuaternionf(Quaternionf(...), Quaternionf(...))` into one token each.
 *
 * The collapse is what lets a quaternion slerp: four numbers blended independently leave the shorter
 * arc and shrink through the middle of the sphere, and no amount of aligning them separately can
 * notice. Quaternions are collapsed before dual quaternions so the outer form can be recognised from
 * the inner ones.
 */
private fun collapseKotlinComposites(source: String, tokens: List<BlendToken>): List<BlendToken> {
    val vectorsAndQuats = collapsePass(source, tokens) { name, args ->
        when {
            name == "Quaternionf" && args == 4 -> CodeBlendSiteKind.QUATERNION
            name == "vec" && args in 2..4 -> CodeBlendSiteKind.VECTOR
            kotlinVectorConstructors[name] == args -> CodeBlendSiteKind.VECTOR
            else -> null
        }
    }
    return collapsePass(source, vectorsAndQuats) { name, args ->
        if (name == "DualQuaternionf" && args == 2) CodeBlendSiteKind.DUAL_QUATERNION else null
    }
}

/**
 * One collapse pass: find `identifier ( site , site ... )` where every argument is already a
 * blendable token, and replace the run with a single token carrying every argument's numbers in
 * order.
 *
 * [classify] is handed the identifier and the argument count and decides whether the call is one of
 * the forms worth collapsing — and which kind it becomes, which is what fixes the interpolation.
 */
private fun collapsePass(
    source: String,
    tokens: List<BlendToken>,
    classify: (String, Int) -> CodeBlendSiteKind?
): List<BlendToken> {
    val out = mutableListOf<BlendToken>()
    var i = 0
    while (i < tokens.size) {
        val name = tokens[i]
        val collapsed = if (name.kind == null && tokens.getOrNull(i + 1)?.text == "(") {
            tryCollapse(source, tokens, i, classify)
        } else {
            null
        }
        if (collapsed != null) {
            out += collapsed.first
            i = collapsed.second
        } else {
            out += name
            i++
        }
    }
    return out
}

/** The collapsed token for the call at [at], and the index just past it, or null if it is not one. */
private fun tryCollapse(
    source: String,
    tokens: List<BlendToken>,
    at: Int,
    classify: (String, Int) -> CodeBlendSiteKind?
): Pair<BlendToken, Int>? {
    val name = tokens[at]
    val args = mutableListOf<BlendToken>()
    var i = at + 2
    while (true) {
        val arg = tokens.getOrNull(i) ?: return null
        if (arg.kind == null || arg.numbers.isEmpty()) return null
        args += arg
        i++
        when (tokens.getOrNull(i)?.text) {
            "," -> i++
            ")" -> {
                i++
                break
            }
            else -> return null
        }
    }
    val kind = classify(name.text, args.size) ?: return null
    val end = tokens[i - 1].end
    // The skeleton is the left text with the argument numbers punched out, so a rebuild keeps the
    // constructor's own name, spacing and `f` suffixes.
    val skeleton = mutableListOf<String>()
    val numberTexts = mutableListOf<String>()
    var cursor = name.start
    args.forEach { arg ->
        // Punch out the argument's *number* and leave its type suffix in the skeleton, or a blended
        // `Vector3f(0f, 0f, 0f)` would come back as `Vector3f(0.5, 1.0, 1.5)` and stop compiling.
        val numberEnd = arg.end - arg.skeleton.last().length
        skeleton += source.substring(cursor, arg.start)
        numberTexts += source.substring(arg.start, numberEnd)
        cursor = numberEnd
    }
    skeleton += source.substring(cursor, end)
    return BlendToken(
        text = source.substring(name.start, end),
        start = name.start,
        end = end,
        line = name.line,
        shape = skeleton.joinToString(" ") + "|" + kind.name,
        numbers = args.flatMap { it.numbers },
        skeleton = skeleton,
        integral = args.flatMap { it.integral },
        numberTexts = numberTexts,
        kind = kind,
    ) to i
}

// ---------------------------------------------------------------------------------------------
// Alignment
// ---------------------------------------------------------------------------------------------

/**
 * Align the two token streams on their shapes and turn the result into a plan.
 *
 * The alignment is a longest-common-subsequence walk, which is what a text diff does and for the
 * same reason: it finds the largest set of positions the two streams agree on without needing to
 * know anything about either grammar. Shapes rather than texts is the one change that makes it a
 * *numeric* diff — two numbers in corresponding positions have the same shape and pair up, so they
 * become a site instead of a deletion and an insertion.
 */
private fun buildPlan(
    language: CodeBlendLanguage,
    left: String,
    right: String,
    options: CodeBlendOptions,
    leftTokens: List<BlendToken>,
    rightTokens: List<BlendToken>
): CodeBlendPlan {
    val sites = mutableListOf<CodeBlendSite>()
    val divergences = mutableListOf<CodeBlendDivergence>()

    val dropped = mutableListOf<BlendToken>()   // left tokens with no partner
    val added = mutableListOf<BlendToken>()     // right tokens with no partner

    fun flush(index: Int) {
        val pairs = minOf(dropped.size, added.size)
        for (k in 0 until pairs) {
            divergences += CodeBlendDivergence(index, dropped[k].line, dropped[k].text, added[k].text)
        }
        for (k in pairs until dropped.size) {
            divergences += CodeBlendDivergence(index, dropped[k].line, dropped[k].text, "")
        }
        for (k in pairs until added.size) {
            divergences += CodeBlendDivergence(index, 0, "", added[k].text)
        }
        dropped.clear()
        added.clear()
    }

    val matches = lcsMatches(leftTokens.map { it.shape }, rightTokens.map { it.shape })
    // Each gap between matches, as the match index after it and the divergences it produced.
    val gaps = mutableListOf<Pair<Int, List<CodeBlendDivergence>>>()
    fun closeGap(k: Int, index: Int) {
        val before = divergences.size
        flush(index)
        if (divergences.size > before) gaps += k to divergences.subList(before, divergences.size).toList()
    }

    var i = 0
    var j = 0
    for ((k, match) in matches.withIndex()) {
        val (mi, mj) = match
        while (i < mi) dropped += leftTokens[i++]
        while (j < mj) added += rightTokens[j++]
        closeGap(k, mi)

        val a = leftTokens[i]
        val b = rightTokens[j]
        if (a.kind != null && a.numbers.isNotEmpty() && a.numbers.size == b.numbers.size) {
            sites += CodeBlendSite(
                kind = a.kind,
                start = a.start,
                end = a.end,
                leftText = a.text,
                rightText = b.text,
                left = a.numbers,
                right = b.numbers,
                skeleton = a.skeleton,
                integral = a.integral,
                numberTexts = a.numberTexts,
            )
        }
        i++
        j++
    }
    while (i < leftTokens.size) dropped += leftTokens[i++]
    while (j < rightTokens.size) added += rightTokens[j++]
    closeGap(matches.size, leftTokens.size)

    if (gaps.isNotEmpty()) {
        val forks = when (language) {
            CodeBlendLanguage.KOTLIN -> kotlinForks(
                ForkSide(left, leftTokens), ForkSide(right, rightTokens), matches, gaps
            )
            CodeBlendLanguage.STACKSL -> stackSLForks(left, right, leftTokens, rightTokens, matches, gaps)
            CodeBlendLanguage.GLSL, CodeBlendLanguage.RECTSL -> null
        }
        if (forks != null) {
            val outside = sites.filter { site -> forks.none { site.start >= it.start && site.end <= it.end } }
            return CodeBlendPlan(language, options, left, right, outside, divergences, forks)
        }
    }
    return CodeBlendPlan(language, options, left, right, sites, divergences)
}

// ---------------------------------------------------------------------------------------------
// Forks: the smallest shared expression around each divergence, for Kotlin
// ---------------------------------------------------------------------------------------------

/** Precedence of a top level with no binary operator in it: a name, a literal, a call, a chain. */
private const val ATOMIC = Int.MAX_VALUE

/** Precedence the search gives an assignment operator, which ends an expression rather than binding one. */
private const val ASSIGNMENT = -2

/** Precedence of `if`/`when`/`try` as expressions, which extend as far as they can and so need delimiters. */
private const val GREEDY = -1

/**
 * Kotlin's binary operators, longest first so a greedy match reads `<=` before `<`, with their
 * precedence from the grammar: higher binds tighter. Infix function calls sit at 6 and `as` at 10;
 * those are recognised as identifiers, not here.
 */
private val kotlinOperators: List<Pair<String, Int>> = listOf(
    "===" to 2, "!==" to 2, "..<" to 7,
    "&&" to 1, "||" to 0, "==" to 2, "!=" to 2, "<=" to 3, ">=" to 3, "?:" to 5, ".." to 7,
    "+=" to ASSIGNMENT, "-=" to ASSIGNMENT, "*=" to ASSIGNMENT, "/=" to ASSIGNMENT, "%=" to ASSIGNMENT,
    "*" to 9, "/" to 9, "%" to 9, "+" to 8, "-" to 8, "<" to 3, ">" to 3, "=" to ASSIGNMENT,
)

/**
 * Operator characters that join rather than separate: member access, references, `!!`, and the `:`
 * and `?` of a type annotation such as `val x: Double? = ...`.
 */
private val kotlinGlue = setOf("?.", "::", "!!", ".", ":", "?")

/** The top-level precedences that make a span a `Boolean`, which is no use to mix. */
private val booleanPrecedences = 0..4

private const val OPERATOR_CHARS = "+-*/%<>=!&|?:."

/** Keywords that can never be the last token of a value. */
private val nonValueKeywords = setOf(
    "if", "else", "when", "try", "val", "var", "fun", "return", "in", "is", "as", "class", "object",
    "for", "while", "do", "throw", "import", "package", "catch", "finally",
)

/** Keywords that make a span a statement, or several, rather than an expression. */
private val statementKeywords = setOf(
    "val", "var", "fun", "class", "object", "for", "while", "do", "return", "throw", "break", "continue",
)

/**
 * One Kotlin source as the fork search reads it: its tokens and, for each bracket, where its partner
 * is.
 */
private class ForkSide(val source: String, val tokens: List<BlendToken>) {
    val n: Int = tokens.size
    val partner: IntArray = IntArray(n) { -1 }

    init {
        val stack = ArrayDeque<Int>()
        tokens.forEachIndexed { k, token ->
            when (token.text) {
                "(", "[", "{" -> stack.addLast(k)
                ")", "]", "}" -> {
                    val open = stack.removeLastOrNull()
                    if (open != null && closes(tokens[open].text, token.text)) {
                        partner[open] = k
                        partner[k] = open
                    }
                }
            }
        }
    }

    fun text(k: Int): String = tokens[k].text

    /** True when token [k] is immediately followed by token `k + 1`, with nothing between them. */
    fun touches(k: Int): Boolean = k + 1 < n && tokens[k].end == tokens[k + 1].start

    fun isOperatorChar(k: Int): Boolean =
        tokens[k].kind == null && tokens[k].text.length == 1 && tokens[k].text[0] in OPERATOR_CHARS

    fun isIdentifier(k: Int): Boolean =
        tokens[k].kind == null && tokens[k].text[0].let { it.isLetter() || it == '_' || it == '`' }

    /** True when token [k] is the `)` closing the header of an `if`, `while`, `for` or `when`. */
    fun closesHeader(k: Int): Boolean {
        if (text(k) != ")") return false
        val open = partner[k]
        return open >= 1 && text(open - 1) in setOf("if", "while", "for", "when", "catch")
    }

    /** True when a value can end at token [k], so that an operator after it is binary. */
    fun endsValue(k: Int): Boolean {
        val token = tokens[k]
        if (token.kind != null) return true
        val c = token.text[0]
        return when {
            c.isLetterOrDigit() || c == '_' || c == '`' -> token.text !in nonValueKeywords
            c == '"' || c == '\'' -> true
            token.text == ")" -> !closesHeader(k)
            token.text == "]" || token.text == "}" -> true
            token.text == "!" -> k >= 1 && text(k - 1) == "!" && touches(k - 1)
            else -> false
        }
    }

    /**
     * True when the line break between tokens [a] and `a + 1` ends a statement: [a] can end a value
     * and the next line does not open with something that continues one.
     */
    fun breaksStatement(a: Int): Boolean {
        val b = a + 1
        if (a < 0 || b >= n || tokens[b].line <= tokens[a].line) return false
        if (!endsValue(a)) return false
        val next = text(b)
        return !(next[0] in ".?:&|*/%=)]},{" || next == "else" || next == "as" ||
            (next == "-" && touches(b) && b + 1 < n && text(b + 1) == ">"))
    }

    /** The operators spelled by the run of touching operator characters from [from] to [to] inclusive. */
    fun operatorsIn(from: Int, to: Int): List<String>? {
        val run = (from..to).joinToString("") { text(it) }
        val out = mutableListOf<String>()
        var i = 0
        while (i < run.length) {
            val op = (kotlinOperators.map { it.first } + kotlinGlue + "->" + "!")
                .filter { run.startsWith(it, i) }
                .maxByOrNull { it.length } ?: return null
            out += op
            i += op.length
        }
        return out
    }
}

private fun closes(open: String, close: String): Boolean =
    (open == "(" && close == ")") || (open == "[" && close == "]") || (open == "{" && close == "}")

private fun precedenceOf(op: String): Int? = kotlinOperators.firstOrNull { it.first == op }?.second

/** How a span's tokens read: as statements, or as one expression whose loosest top-level operator is [precedence]. */
private class ForkContent(val statements: Boolean, val precedence: Int)

/** What sits on one side of a span. */
private sealed class ForkEdge {
    /** The start or end of a block: a brace, a lambda arrow, a statement break, or either end of the body. */
    object Block : ForkEdge()

    /** Something an expression can sit against but a statement cannot: a bracket, a comma, `=`, `else`. */
    object Delimiter : ForkEdge()

    /** A binary operator of this precedence. */
    class Operator(val precedence: Int) : ForkEdge()

    /** A prefix operator, which binds tighter than any binary one. */
    object Prefix : ForkEdge()
}

/**
 * Read tokens [from] until [to] of [side] as a span: null if they cannot be one at all (empty,
 * unbalanced, starting or ending mid-operator), otherwise whether they are statements and how loosely
 * their top level binds.
 */
private fun forkContent(side: ForkSide, from: Int, to: Int): ForkContent? {
    if (from >= to) return null
    val first = side.text(from)
    if (side.tokens[from].kind == null && (first[0] in "*/%=<>&|?:.,)]};" || first == "else")) return null
    if (!side.endsValue(to - 1)) return null
    // A lone hex, binary or unsigned literal is an Int that nobody wants interpolated.
    if (to - from == 1 && side.tokens[from].kind == null && first[0].isDigit()) return null

    var depth = 0
    var statements = false
    var precedence = ATOMIC
    var ifs = 0
    var elses = 0
    var k = from
    while (k < to) {
        val text = side.text(k)
        if (depth == 0) {
            if (k > from && side.tokens[k].line > side.tokens[k - 1].line && side.breaksStatement(k - 1)) {
                statements = true
            }
            when {
                text == ";" -> statements = true
                text == "," -> return null
                text in statementKeywords && side.tokens[k].kind == null -> statements = true
                text == "if" -> ifs++
                text == "else" -> elses++
                text == "when" || text == "try" -> precedence = minOf(precedence, GREEDY)
                side.isOperatorChar(k) && (k == from || !(side.isOperatorChar(k - 1) && side.touches(k - 1))) -> {
                    var end = k
                    while (end + 1 < to && side.isOperatorChar(end + 1) && side.touches(end)) end++
                    val ops = side.operatorsIn(k, end) ?: return null
                    if ("->" in ops) return null
                    val binary = k > from && side.endsValue(k - 1)
                    if (binary) {
                        val op = ops.first()
                        if (op !in kotlinGlue) {
                            val p = precedenceOf(op) ?: return null
                            if (p == ASSIGNMENT) statements = true else precedence = minOf(precedence, p)
                        }
                    }
                    k = end
                }
                side.isIdentifier(k) && k > from && side.endsValue(k - 1) && text !in nonValueKeywords -> {
                    // `a until b`, `a to b`: an infix call between two values.
                    precedence = minOf(precedence, 6)
                }
                side.isIdentifier(k) && k > from && side.endsValue(k - 1) && (text == "in" || text == "is") ->
                    precedence = minOf(precedence, 4)
                side.isIdentifier(k) && k > from && side.endsValue(k - 1) && text == "as" ->
                    precedence = minOf(precedence, 10)
            }
        }
        when (text) {
            "(", "[", "{" -> if (side.tokens[k].kind == null) depth++
            ")", "]", "}" -> if (side.tokens[k].kind == null) {
                depth--
                if (depth < 0) return null
            }
        }
        k++
    }
    if (depth != 0) return null
    if (elses > ifs) return null
    if (ifs > elses) statements = true
    if (ifs > 0) precedence = minOf(precedence, GREEDY)
    return ForkContent(statements, precedence)
}

/** What sits before a span that starts just after token [p] of [side]; -1 is the start of the body. */
private fun forkStartEdge(side: ForkSide, p: Int): ForkEdge? {
    if (p < 0) return ForkEdge.Block
    if (side.breaksStatement(p)) return ForkEdge.Block
    val text = side.text(p)
    return when {
        side.tokens[p].kind != null -> null
        text == "{" -> ForkEdge.Block
        text == ">" && p >= 1 && side.text(p - 1) == "-" && side.touches(p - 1) -> ForkEdge.Block
        text == "(" || text == "[" || text == "," -> ForkEdge.Delimiter
        text == "return" || text == "else" -> ForkEdge.Delimiter
        text == ")" && side.closesHeader(p) ->
            if (side.text(side.partner[p] - 1) == "when") null else ForkEdge.Delimiter
        side.isOperatorChar(p) -> {
            if (side.touches(p) && side.isOperatorChar(p + 1)) return null
            var from = p
            while (from > 0 && side.isOperatorChar(from - 1) && side.touches(from - 1)) from--
            val ops = side.operatorsIn(from, p) ?: return null
            val binaryFirst = from > 0 && side.endsValue(from - 1)
            if (ops.size > 1 || !binaryFirst) {
                // The last operator in the run is a prefix one: `-`, `+` or `!`.
                return if (ops.last() in setOf("-", "+", "!")) ForkEdge.Prefix else null
            }
            val op = ops.single()
            if (op in kotlinGlue || op == "->") return null
            // `List<Double>`: a `<` straight after a type name opens type arguments, not a comparison.
            if (op == "<" && from > 0 && side.touches(from - 1) && side.isIdentifier(from - 1) &&
                side.text(from - 1)[0].isUpperCase()
            ) return null
            val precedence = precedenceOf(op) ?: return null
            if (precedence == ASSIGNMENT) ForkEdge.Delimiter else ForkEdge.Operator(precedence)
        }
        side.isIdentifier(p) && p > 0 && side.endsValue(p - 1) -> when (text) {
            "as" -> null
            "in", "is" -> ForkEdge.Operator(4)
            in nonValueKeywords -> null
            else -> ForkEdge.Operator(6)
        }
        else -> null
    }
}

/** What sits after a span that ends just before token [q] of [side]; `side.n` is the end of the body. */
private fun forkEndEdge(side: ForkSide, q: Int): ForkEdge? {
    if (q >= side.n) return ForkEdge.Block
    val text = side.text(q)
    return when {
        text == "}" && side.tokens[q].kind == null -> ForkEdge.Block
        side.breaksStatement(q - 1) -> ForkEdge.Delimiter
        side.tokens[q].kind != null -> null
        text == ")" || text == "]" || text == "," || text == ";" || text == "else" -> ForkEdge.Delimiter
        text == "-" && side.touches(q) && q + 1 < side.n && side.text(q + 1) == ">" -> ForkEdge.Delimiter
        side.isOperatorChar(q) -> {
            var to = q
            while (to + 1 < side.n && side.isOperatorChar(to + 1) && side.touches(to)) to++
            val op = side.operatorsIn(q, to)?.first() ?: return null
            if (op in kotlinGlue || op == "->" || op == "!") return null
            if (op == "<" && side.touches(q - 1) && side.isIdentifier(q - 1) && side.text(q - 1)[0].isUpperCase()) {
                return null
            }
            val precedence = precedenceOf(op) ?: return null
            if (precedence == ASSIGNMENT) null else ForkEdge.Operator(precedence)
        }
        side.isIdentifier(q) -> when (text) {
            "in", "is" -> ForkEdge.Operator(4)
            "as" -> ForkEdge.Operator(10)
            in nonValueKeywords -> null
            else -> ForkEdge.Operator(6)
        }
        else -> null
    }
}

/**
 * Whether the tokens strictly between [p] and [q] of [side] can be replaced by one `kfFork(...)`
 * call without changing how anything around them parses.
 */
private fun forkFits(side: ForkSide, p: Int, q: Int): Boolean {
    val content = forkContent(side, p + 1, q) ?: return false
    val before = forkStartEdge(side, p) ?: return false
    val after = forkEndEdge(side, q) ?: return false
    if (content.statements) {
        // Statements become the body of the fork's blocks; that is only safe when nothing after them
        // can see what they declare, which is to say at the end of a block.
        return (before == ForkEdge.Block) && after == ForkEdge.Block && (q >= side.n || side.text(q) == "}")
    }
    // A comparison or a logical operator gives a Boolean, which cannot be mixed; widen past it.
    if (content.precedence in booleanPrecedences) return false
    val leftOk = when (before) {
        ForkEdge.Block, ForkEdge.Delimiter -> true
        ForkEdge.Prefix -> content.precedence == ATOMIC
        is ForkEdge.Operator -> content.precedence > before.precedence
    }
    val rightOk = when (after) {
        ForkEdge.Block, ForkEdge.Delimiter -> true
        ForkEdge.Prefix -> false
        is ForkEdge.Operator -> content.precedence >= after.precedence
    }
    return leftOk && rightOk
}

/** The Kotlin forks that cover every gap, or null when some gap has no expression around it that fits. */
private fun kotlinForks(
    left: ForkSide,
    right: ForkSide,
    matches: List<Pair<Int, Int>>,
    gaps: List<Pair<Int, List<CodeBlendDivergence>>>,
): List<CodeBlendFork>? =
    growForks(CodeBlendLanguage.KOTLIN, left.source, right.source, left.tokens, right.tokens, matches, gaps) {
        lp, lq, rp, rq ->
        if (forkFits(left, lp, lq) && forkFits(right, rp, rq)) 0 else null
    }

/**
 * The forks that cover every gap, or null when some gap has no span around it that fits.
 *
 * Anchors are indices into [matches], with -1 for the start of both bodies and `matches.size` for
 * the end: a span runs strictly between two anchors, so its edges are tokens the two sources share.
 * Each gap starts as the span between the matches either side of it and grows outward, nearest
 * first, until [fits] accepts it — [fits] is handed the anchor token indices in the left and right
 * streams and answers the fork's [CodeBlendFork.inputs], or null. Spans that end up overlapping are
 * merged and grown again.
 */
private fun growForks(
    language: CodeBlendLanguage,
    leftSource: String,
    rightSource: String,
    leftTokens: List<BlendToken>,
    rightTokens: List<BlendToken>,
    matches: List<Pair<Int, Int>>,
    gaps: List<Pair<Int, List<CodeBlendDivergence>>>,
    fits: (lp: Int, lq: Int, rp: Int, rq: Int) -> Int?,
): List<CodeBlendFork>? {
    val m = matches.size
    fun leftAt(anchor: Int) = when {
        anchor < 0 -> -1
        anchor >= m -> leftTokens.size
        else -> matches[anchor].first
    }
    fun rightAt(anchor: Int) = when {
        anchor < 0 -> -1
        anchor >= m -> rightTokens.size
        else -> matches[anchor].second
    }
    val inputs = mutableMapOf<Pair<Int, Int>, Int>()
    fun accepts(s: Int, e: Int): Boolean {
        // Both sides need something to run; an empty side is never a fork on its own.
        if (leftAt(e) - leftAt(s) < 2 || rightAt(e) - rightAt(s) < 2) return false
        val k = fits(leftAt(s), leftAt(e), rightAt(s), rightAt(e)) ?: return false
        inputs[s to e] = k
        return true
    }

    fun grow(s0: Int, e0: Int): Pair<Int, Int>? {
        val reach = (s0 + 1) + (m - e0)
        for (d in 0..reach) {
            for (back in 0..d) {
                val s = s0 - back
                val e = e0 + (d - back)
                if (s < -1 || e > m) continue
                if (accepts(s, e)) return s to e
            }
        }
        return null
    }

    var spans = gaps.map { (k, _) -> grow(k - 1, k) ?: return null }.sortedBy { it.first }
    while (true) {
        val merged = mutableListOf<Pair<Int, Int>>()
        var changed = false
        for (span in spans) {
            val last = merged.lastOrNull()
            if (last != null && span.first < last.second) {
                merged[merged.size - 1] = grow(last.first, maxOf(last.second, span.second)) ?: return null
                changed = true
            } else {
                merged += span
            }
        }
        spans = merged.sortedBy { it.first }
        if (!changed) break
    }

    return spans.map { (s, e) ->
        val lp = leftAt(s)
        val lq = leftAt(e)
        val rp = rightAt(s)
        val rq = rightAt(e)
        val start = leftTokens[lp + 1].start
        val end = leftTokens[lq - 1].end
        val rightStart = rightTokens[rp + 1].start
        val rightEnd = rightTokens[rq - 1].end
        CodeBlendFork(
            start = start,
            end = end,
            rightStart = rightStart,
            rightEnd = rightEnd,
            leftText = leftSource.substring(start, end),
            rightText = rightSource.substring(rightStart, rightEnd),
            line = leftTokens[lp + 1].line,
            divergences = gaps.filter { (k, _) -> k - 1 >= s && k <= e }.flatMap { it.second },
            language = language,
            inputs = inputs.getValue(s to e),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// StackSL forks: found by stack effect, checked by the compiler
// ---------------------------------------------------------------------------------------------

/**
 * The [CodeBlendMode.MIX] plan: no sites, and one fork whose sides are the two whole sources.
 *
 * Two identical sources need no fork. A StackSL pair gets its fork only if the compiler accepts it
 * the way it accepts any other fork — each side, with the other's value dropped, compiles to its own
 * root function — and never across a `: definition ;`; otherwise the plan has a single divergence
 * standing for the whole program and steps.
 */
private fun mixPlan(language: CodeBlendLanguage, left: String, right: String, options: CodeBlendOptions): CodeBlendPlan {
    if (left == right) return CodeBlendPlan(language, options, left, right, emptyList(), emptyList())
    val whole = CodeBlendDivergence(0, 1, left.oneLine(), right.oneLine())
    val inputs = when (language) {
        CodeBlendLanguage.KOTLIN -> 0
        CodeBlendLanguage.STACKSL -> stackSLWholeForkInputs(left, right)
            ?: return CodeBlendPlan(language, options, left, right, emptyList(), listOf(whole))
        CodeBlendLanguage.GLSL -> {
            glslMixRefusal(left, right, options)?.let { return refusedCodeBlendPlan(language, left, right, options, it) }
            0
        }
        CodeBlendLanguage.RECTSL -> return refusedCodeBlendPlan(
            language, left, right, options,
            "a RectSL scene is a set of rects, not a value: two scenes cannot be run and mixed without " +
                "compositing their pictures, which RectSL does not do; stepping instead (STATIC blends " +
                "two scenes with one structure)",
        )
    }
    val fork = CodeBlendFork(
        start = 0,
        end = left.length,
        rightStart = 0,
        rightEnd = right.length,
        leftText = left,
        rightText = right,
        line = 1,
        divergences = listOf(whole),
        language = language,
        inputs = inputs,
    )
    return CodeBlendPlan(language, options, left, right, emptyList(), listOf(whole), listOf(fork))
}

// ---------------------------------------------------------------------------------------------
// GLSL MIX: both main bodies run, every output mixed
// ---------------------------------------------------------------------------------------------

/** A GLSL stage cut at its `main`: the text before `void main() {`, the body inside, the text after `}`. */
private class GlslMainSplit(val before: String, val body: String, val after: String) {
    /** Everything outside `main`, comments and layout dropped — what two shaders must agree on to be mixed. */
    val interfaceShape: String get() = glslBlankComments(before + "\n" + after).replace(Regex("\\s+"), " ").trim()
}

/** [source] with every comment replaced by spaces, newlines kept, so offsets into it are offsets into [source]. */
private fun glslBlankComments(source: String): String {
    val out = StringBuilder(source)
    var i = 0
    while (i < source.length) {
        when {
            source.startsWith("//", i) -> while (i < source.length && source[i] != '\n') out[i++] = ' '
            source.startsWith("/*", i) -> {
                val end = source.indexOf("*/", i + 2).let { if (it < 0) source.length else it + 2 }
                while (i < end) {
                    if (source[i] != '\n') out[i] = ' '
                    i++
                }
            }
            else -> i++
        }
    }
    return out.toString()
}

private val glslMainHead = Regex("""\bvoid\s+main\s*\(\s*(?:void\s*)?\)\s*\{""")

/** Cut [source] at its `void main() { … }`, or null when it has none outside a comment or its braces do not close. */
private fun glslSplitMain(source: String): GlslMainSplit? {
    val blank = glslBlankComments(source)
    val head = glslMainHead.find(blank) ?: return null
    var depth = 0
    for (i in head.range.last until blank.length) {
        when (blank[i]) {
            '{' -> depth++
            '}' -> if (--depth == 0) {
                return GlslMainSplit(source.substring(0, head.range.first), source.substring(head.range.last + 1, i), source.substring(i + 1))
            }
        }
    }
    return null
}

private val glslOutDeclaration = Regex("""(?<![\w.])out\s+(?:(?:highp|mediump|lowp|flat|smooth|noperspective)\s+)*(\w+)\s+(\w+)\s*;""")
private val glslMixableTypes = setOf("float", "vec2", "vec3", "vec4")

/** The `out` declarations of a shader's text outside `main`, as type to name, in order. */
private fun glslOutputs(split: GlslMainSplit): List<Pair<String, String>> =
    glslOutDeclaration.findAll(glslBlankComments(split.before + "\n" + split.after)).map { it.groupValues[1] to it.groupValues[2] }.toList()

/** What a MIX of [split] and its partner mixes: the declared outs, and `gl_Position` when either body writes it. */
private fun glslMixedOutputs(split: GlslMainSplit, other: GlslMainSplit): List<Pair<String, String>> {
    val declared = glslOutputs(split)
    val position = Regex("""\bgl_Position\b""")
    return if (position.containsMatchIn(glslBlankComments(split.body)) || position.containsMatchIn(glslBlankComments(other.body)))
        declared + ("vec4" to "gl_Position") else declared
}

/** Why a [CodeBlendMode.MIX] of two GLSL stages cannot be built, or null when it can. */
private fun glslMixRefusal(left: String, right: String, options: CodeBlendOptions): String? {
    val l = glslSplitMain(left) ?: return "the left shader has no `void main() { … }` to run; stepping instead"
    val r = glslSplitMain(right) ?: return "the right shader has no `void main() { … }` to run; stepping instead"
    if (l.interfaceShape != r.interfaceShape) {
        return "the two shaders differ outside main(), and MIX runs both bodies against one interface (the same " +
            "inputs, outputs, uniforms and helper functions); stepping instead"
    }
    val outputs = glslMixedOutputs(l, r)
    if (outputs.isEmpty()) return "the shaders declare no `out` for MIX to mix; stepping instead"
    outputs.filter { it.first !in glslMixableTypes }.takeIf { it.isNotEmpty() }?.let { bad ->
        return "MIX can only mix float and vecN outputs, and ${bad.joinToString { "`${it.first} ${it.second}`" }} is not; stepping instead"
    }
    val parameter = options.stackSLRead.substringAfterLast('.')
    if (!Regex("""\b${Regex.escape(parameter)}\b""").containsMatchIn(glslBlankComments(l.before + l.after))) {
        return "the shaders never declare `$parameter`, which a MIX reads its blend from — add `vec4 $parameter;` " +
            "to the push-constant block; stepping instead"
    }
    return null
}

/**
 * The one shader a GLSL [CodeBlendMode.MIX] runs: the shared interface, each `main` body as a function
 * of its own, and a `main` that runs both and mixes every output by [blend] — a literal for a baked
 * `t`, the push-constant read for a runtime one.
 */
internal fun glslMixText(left: String, right: String, blend: String): String {
    val l = glslSplitMain(left) ?: return left
    val r = glslSplitMain(right) ?: return left
    val outputs = glslMixedOutputs(l, r)
    return buildString {
        append(l.before)
        append("void kfMainLeft() {").append(l.body).append("}\n\n")
        append("void kfMainRight() {").append(r.body).append("}\n\n")
        append("// keyframe MIX: both bodies run, each output mixed by the blend\n")
        append("void main() {\n")
        append("    kfMainLeft();\n")
        outputs.forEach { (type, name) -> append("    $type kfLeft_$name = $name;\n") }
        append("    kfMainRight();\n")
        outputs.forEach { (_, name) -> append("    $name = mix(kfLeft_$name, $name, $blend);\n") }
        append("}")
        append(l.after)
    }
}

/**
 * A plan that steps in every mode, for a pair of code values that cannot be blended for a reason
 * outside their sources — see [CodeBlendPlan.refusal].
 */
internal fun refusedCodeBlendPlan(
    language: CodeBlendLanguage,
    left: String,
    right: String,
    options: CodeBlendOptions,
    reason: String,
): CodeBlendPlan = CodeBlendPlan(
    language, options, left, right, emptyList(),
    if (left == right) emptyList() else listOf(CodeBlendDivergence(0, 1, left.oneLine(), right.oneLine())),
    refusal = reason,
)

/**
 * How many stack values a fork of two whole StackSL programs takes, or null when no count from 0 to
 * 2 compiles back to both programs — and always null for a program that defines a word.
 */
private fun stackSLWholeForkInputs(left: String, right: String): Int? {
    if (listOf(left, right).any { source -> stackSLBlendTokens(source).any { it.text == ":" || it.text == ";" } }) {
        return null
    }
    val leftSignature = stackSLRootSignature(left) ?: return null
    val rightSignature = stackSLRootSignature(right) ?: return null
    return (0..2).firstOrNull { k ->
        stackSLRootSignature(stackSLForkText(k, left, right, "drop")) == leftSignature &&
            stackSLRootSignature(stackSLForkText(k, left, right, "swap drop")) == rightSignature
    }
}

/**
 * A StackSL fork spelled out: stack words that give [right] the same [inputs] [left] takes, both
 * sides, then [tail] — `t mix` in a blended program, `drop` or `swap drop` in the checks.
 */
internal fun stackSLForkText(inputs: Int, left: String, right: String, tail: String): String = when (inputs) {
    0 -> "$left $right $tail"
    1 -> "dup $left swap $right $tail"
    2 -> "over over $left rot rot $right $tail"
    else -> error("a StackSL fork takes at most two inputs, not $inputs")
}

/** Compile options for the fork checks: the defaults, without the header comment. */
private val stackSLCheckOptions = StackSLCompileOptions(includeHeader = false)

/** The compiler's local-value names, which a check renumbers so two programs can be compared. */
private val stackSLLocalName = Regex("""_stacksl_v\d+""")

/**
 * The root function [source] compiles to, with its local values renumbered in order of
 * appearance — or null if it does not compile. Two programs with the same signature compute the
 * same result from the same input, whatever else they did along the way.
 *
 * Only the root function: helpers and definitions are emitted separately, and the other side of a
 * fork may pull in a helper the original never needed, which is no difference at all.
 */
private fun stackSLRootSignature(source: String): String? {
    val result = runCatching { compileStackSL(source, stackSLCheckOptions) }.getOrNull() ?: return null
    if (!result.ok) return null
    val lines = result.glsl.lines()
    val head = lines.indexOfFirst { it.startsWith("vec4 stacksl(vec4 ") }
    if (head < 0) return null
    val tail = (head until lines.size).firstOrNull { lines[it] == "}" } ?: return null
    val body = lines.subList(head, tail + 1).joinToString("\n")
    val names = mutableMapOf<String, String>()
    return stackSLLocalName.replace(body) { names.getOrPut(it.value) { "v${names.size}" } }
}

/**
 * The StackSL forks that cover every gap, or null when some gap has no span around it that the
 * compiler accepts.
 *
 * A candidate never crosses a definition: anchors inside one, and spans containing `:` or `;`, are
 * refused before anything is compiled. The rest is the compiler's call — see the file overview.
 */
private fun stackSLForks(
    left: String,
    right: String,
    leftTokens: List<BlendToken>,
    rightTokens: List<BlendToken>,
    matches: List<Pair<Int, Int>>,
    gaps: List<Pair<Int, List<CodeBlendDivergence>>>,
): List<CodeBlendFork>? {
    val leftSignature = stackSLRootSignature(left) ?: return null
    val rightSignature = stackSLRootSignature(right) ?: return null

    fun inDefinition(tokens: List<BlendToken>): BooleanArray {
        val inside = BooleanArray(tokens.size)
        var open = false
        tokens.forEachIndexed { k, token ->
            if (token.text == ":") open = true
            inside[k] = open
            if (token.text == ";") open = false
        }
        return inside
    }
    val leftInside = inDefinition(leftTokens)
    val rightInside = inDefinition(rightTokens)
    fun clean(tokens: List<BlendToken>, inside: BooleanArray, p: Int, q: Int): Boolean =
        (p < 0 || !inside[p]) && (q >= tokens.size || !inside[q]) &&
            (p + 1 until q).none { tokens[it].text == ":" || tokens[it].text == ";" }

    fun spliced(source: String, tokens: List<BlendToken>, p: Int, q: Int, replacement: String): String {
        val start = tokens[p + 1].start
        val end = tokens[q - 1].end
        return source.substring(0, start) + replacement + source.substring(end)
    }

    // A long program has many candidate spans and each costs two compiles; past this many, step.
    var budget = 600
    return growForks(CodeBlendLanguage.STACKSL, left, right, leftTokens, rightTokens, matches, gaps) {
        lp, lq, rp, rq ->
        if (!clean(leftTokens, leftInside, lp, lq) || !clean(rightTokens, rightInside, rp, rq)) {
            return@growForks null
        }
        val leftText = left.substring(leftTokens[lp + 1].start, leftTokens[lq - 1].end)
        val rightText = right.substring(rightTokens[rp + 1].start, rightTokens[rq - 1].end)
        (0..2).firstOrNull { k ->
            if (budget-- <= 0) return@firstOrNull false
            val keepLeft = spliced(left, leftTokens, lp, lq, stackSLForkText(k, leftText, rightText, "drop"))
            if (stackSLRootSignature(keepLeft) != leftSignature) return@firstOrNull false
            val keepRight = spliced(right, rightTokens, rp, rq, stackSLForkText(k, leftText, rightText, "swap drop"))
            stackSLRootSignature(keepRight) == rightSignature
        }
    }
}

/**
 * The index pairs of one longest common subsequence of [a] and [b].
 *
 * Plain quadratic dynamic programming: a `stack.auto` program is tens of tokens and a `sourceBlock`
 * body is hundreds, so the table is small and the clarity is worth more than the space.
 */
private fun lcsMatches(a: List<String>, b: List<String>): List<Pair<Int, Int>> {
    val n = a.size
    val m = b.size
    if (n == 0 || m == 0) return emptyList()
    val table = Array(n + 1) { IntArray(m + 1) }
    for (i in n - 1 downTo 0) {
        for (j in m - 1 downTo 0) {
            table[i][j] = if (a[i] == b[j]) {
                table[i + 1][j + 1] + 1
            } else {
                maxOf(table[i + 1][j], table[i][j + 1])
            }
        }
    }
    val out = mutableListOf<Pair<Int, Int>>()
    var i = 0
    var j = 0
    while (i < n && j < m) {
        when {
            a[i] == b[j] -> {
                out += i to j
                i++
                j++
            }
            table[i + 1][j] >= table[i][j + 1] -> i++
            else -> j++
        }
    }
    return out
}

// ---------------------------------------------------------------------------------------------
// Numbers in and out of source text
// ---------------------------------------------------------------------------------------------

/**
 * Write [value] back into source text: rounded and without a point when the literal it replaces was
 * an integer one, and otherwise as a decimal.
 *
 * Six decimal places, trailing zeros trimmed. A blended number is an interpolation rather than a
 * measurement, so more digits than that only make the source harder to read; fewer would visibly
 * quantise a slow move.
 */
private fun formatBlendNumber(value: Double, integral: Boolean): String {
    if (!value.isFinite()) return if (integral) "0" else "0.0"
    if (integral) return value.roundToLong().toString()
    val text = String.format(java.util.Locale.US, "%.6f", value).trimEnd('0')
    return if (text.endsWith(".")) text + "0" else text
}

/** Four numbers as a quaternion, slerped, back as four numbers. */
private fun slerpNumbers(a: List<Double>, b: List<Double>, t: Double): List<Double> {
    val out = Quaternionf(a[0].toFloat(), a[1].toFloat(), a[2].toFloat(), a[3].toFloat())
        .slerp(Quaternionf(b[0].toFloat(), b[1].toFloat(), b[2].toFloat(), b[3].toFloat()), t.toFloat())
    return listOf(out.x.toDouble(), out.y.toDouble(), out.z.toDouble(), out.w.toDouble())
}

/** Eight numbers as a dual quaternion — real half then dual half — sclerped, back as eight numbers. */
private fun sclerpNumbers(a: List<Double>, b: List<Double>, t: Double): List<Double> {
    fun dq(v: List<Double>) = DualQuaternionf(
        Quaternionf(v[0].toFloat(), v[1].toFloat(), v[2].toFloat(), v[3].toFloat()),
        Quaternionf(v[4].toFloat(), v[5].toFloat(), v[6].toFloat(), v[7].toFloat())
    )
    val out = dq(a).sclerp(dq(b), t.toFloat())
    return listOf(
        out.real.x.toDouble(), out.real.y.toDouble(), out.real.z.toDouble(), out.real.w.toDouble(),
        out.dual.x.toDouble(), out.dual.y.toDouble(), out.dual.z.toDouble(), out.dual.w.toDouble()
    )
}

// ---------------------------------------------------------------------------------------------
// The runtime parameter registry, for Kotlin blends
// ---------------------------------------------------------------------------------------------

/**
 * Where a [CodeBlendMode.RUNTIME] Kotlin blend keeps its parameter between
 * [KeyframeScope.interpolate] writing it and the compiled block reading it.
 *
 * A generated `sourceBlock` body cannot close over a Kotlin value — it is text that gets compiled
 * inside a box — so the parameter has to travel through something addressable by an integer written
 * into that text. This is the Kotlin half of the push-constant convention, and it is a registry for
 * the same reason the shader half is a uniform: one program, many values of `t`.
 */
private object BlendRegistry {
    private val next = AtomicInteger(1)
    private val lanes = ConcurrentHashMap<Int, FloatArray>()

    /** A fresh slot, reading 0 on every component until something writes it. */
    fun allocate(): Int = next.getAndIncrement().also { lanes[it] = FloatArray(4) }

    /** Publish [t] on slot [id], in all four [CodeBlendLane] shapes. */
    fun write(id: Int, t: Double) {
        val v = keyframeBlendVector(t)
        lanes[id] = floatArrayOf(v.x, v.y, v.z, v.w)
    }

    /** Slot [id]'s [component], or 0 for an unknown slot or component. */
    fun read(id: Int, component: Int): Double =
        lanes[id]?.getOrNull(component)?.toDouble() ?: 0.0
}

// ---------------------------------------------------------------------------------------------
// The breakdown, as HTML
// ---------------------------------------------------------------------------------------------

/** The five characters that cannot go into HTML text as themselves. */
private fun blendEsc(s: String): String = buildString(s.length) {
    s.forEach {
        when (it) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            else -> append(it)
        }
    }
}

/** [CodeBlendPlan.toHTML], kept out of the class so the class reads as its own vocabulary. */
private fun codeBlendPlanHtml(plan: CodeBlendPlan): String = buildString {
    val mono = "font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:11px"
    append("<div style=\"$mono;color:#ddd\">")

    val verdict = when {
        !plan.blendable && plan.options.mode != CodeBlendMode.STEP -> "#e08a6a"
        plan.downgraded -> "#e0c46a"
        plan.effectiveMode == CodeBlendMode.STEP -> "#999"
        else -> "#8ac48a"
    }
    append("<div style=\"margin-bottom:6px\">")
    append("<span style=\"color:$verdict\">${blendEsc(plan.language.name.lowercase())} &middot; ")
    append("${plan.options.mode} &rarr; ${plan.effectiveMode}</span>")
    append(" <span style=\"color:#888\">${plan.movingSites.size} moving of ${plan.sites.size} paired site(s)")
    if (plan.forks.isNotEmpty()) {
        append(", ${plan.forks.size} fork(s)")
    } else if (plan.divergences.isNotEmpty()) {
        append(", ${plan.divergences.size} divergence(s)")
    }
    append("</span></div>")

    if (plan.downgraded) {
        append("<div style=\"color:#e0c46a;margin-bottom:6px\">${blendEsc(plan.downgradeReason)}</div>")
    }

    if (plan.movingSites.isNotEmpty()) {
        append("<table style=\"border-collapse:collapse;$mono\">")
        append("<tr style=\"color:#888\"><td style=\"padding:1px 8px 1px 0\">site</td>")
        append("<td style=\"padding:1px 8px 1px 0\">left</td><td style=\"padding:1px 8px 1px 0\">right</td>")
        append("<td style=\"padding:1px 8px 1px 0\">at t=0.5</td></tr>")
        plan.movingSites.forEach { site ->
            val label = site.kind.name.lowercase().replace('_', ' ') +
                if (site.runtimeCapable) "" else " (literal-only)"
            val labelColor = if (site.runtimeCapable) "#7fa8d0" else "#e0c46a"
            append("<tr>")
            append("<td style=\"padding:1px 8px 1px 0;color:$labelColor\">${blendEsc(label)}</td>")
            append("<td style=\"padding:1px 8px 1px 0\">${blendEsc(site.leftText)}</td>")
            append("<td style=\"padding:1px 8px 1px 0\">${blendEsc(site.rightText)}</td>")
            append("<td style=\"padding:1px 8px 1px 0;color:#8ac48a\">${blendEsc(site.staticText(0.5))}</td>")
            append("</tr>")
        }
        append("</table>")
    } else if (plan.blendable && plan.forks.isEmpty()) {
        append("<div style=\"color:#888\">the two sources hold the same numbers &mdash; nothing to blend</div>")
    }

    if (plan.forks.isNotEmpty()) {
        append("<div style=\"margin-top:6px;color:#888\">forks &mdash; both sides run, results mixed</div>")
        append("<table style=\"border-collapse:collapse;$mono\">")
        plan.forks.forEach { fork ->
            append("<tr>")
            append("<td style=\"padding:1px 8px 1px 0;color:#c49ad8\">line ${fork.line}</td>")
            append("<td style=\"padding:1px 8px 1px 0\">${blendEsc(fork.leftText.oneLine())}</td>")
            append("<td style=\"padding:1px 8px 1px 0\">${blendEsc(fork.rightText.oneLine())}</td>")
            append("</tr>")
        }
        append("</table>")
    } else if (plan.divergences.isNotEmpty()) {
        append("<div style=\"margin-top:6px;color:#e08a6a\">")
        plan.divergences.take(24).forEach { append("<div>${blendEsc(it.toString())}</div>") }
        if (plan.divergences.size > 24) {
            append("<div style=\"color:#888\">and ${plan.divergences.size - 24} more</div>")
        }
        append("</div>")
    }

    val program = when (plan.effectiveMode) {
        CodeBlendMode.RUNTIME, CodeBlendMode.MIX -> "runtime program" to plan.runtimeSource
        CodeBlendMode.STATIC -> "program at t=0.5" to plan.bake(0.5)
        CodeBlendMode.STEP -> null
    }
    if (program != null) {
        append("<details style=\"margin-top:6px\">")
        append("<summary style=\"color:#888;cursor:pointer\">${program.first}</summary>")
        append("<pre style=\"$mono;white-space:pre-wrap;color:#cfcfcf\">${blendEsc(program.second)}</pre>")
        append("</details>")
    }

    append("</div>")
}
