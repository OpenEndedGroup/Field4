@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.lang.solidsl

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Lowering **(c)**: the same [SolidExpr] as GLSL, so the shape that produces the fabricable mesh can
 * also be ray-marched on a GPU at sixty frames a second.
 *
 * ```kotlin
 * val part = cuboid(2, 1.2, 0.4) - cylinder(2, 0.3).at(0.5, 0, 0)
 * println(part.toGlsl().glsl)          // float sdSolid(vec3 p) { … }
 * println(part.toRaymarchFragment())   // a complete fragment shader that draws it
 * ```
 *
 * This is the lowering that only a *symbolic* notation can have. A `(Vec3) -> Float` runs on the JVM
 * and nowhere else; an expression tree can be walked into whatever language you like. RectSL does
 * the same in 2D, in `RectSLGlsl.emitSdf`.
 *
 * # What is emitted, and the unusual shape of it
 *
 * Straight-line, single-assignment, **entirely scalar** GLSL: no `vec2`, no `vec3` locals, no
 * swizzles, no loops, no branches except the conditional operator.
 *
 * ```glsl
 * float sdSolid(vec3 p) {
 *     float x0 = p.x;
 *     float y0 = p.y;
 *     float z0 = p.z;
 *     float q1 = abs(x0) - 1.0;
 *     …
 *     return d7;
 * }
 * ```
 *
 * That looks like a strange thing to hand a shader compiler. Any driver will re-vectorise this in
 * its first pass, so nothing is lost at run time. What is *gained* is that the emitted text falls
 * inside a grammar small enough to write a reader for — which is what
 * `SolidSLGlslTest` does. It parses the shader back and evaluates it at tens of thousands of points
 * against [SolidExpr.toField3], so the claim "the GLSL computes the same field" is **measured**
 * rather than asserted from the fact that both came from the same tree walk. A dropped negation, a
 * swapped `min` and `max`, an argument in the wrong position: all of those compile perfectly and all
 * of them are caught. Compilation alone — which is where the 2D precedent stops — proves only that
 * the text is *valid*.
 *
 * # How far a ray may step
 *
 * Sphere tracing steps along the ray by the field's value, which is safe as long as the value is never
 * more than the distance to the surface. A field with slope at most 1 has that property, whether or not it is
 * an exact distance, and every primitive and boolean has slope at most 1. Three things here are steeper, or
 * jump: a twisted or tapered [SolidExpr.Extrude], a [SolidExpr.Gyroid], and a [SolidExpr.Repeat] of
 * something lopsided. Stepping by their value walks a ray straight through a thin wall.
 *
 * So [GlslSolid.slope] is part of the result rather than a magic number in the shader. It is
 * [SolidExpr.slope], read off the tree, and [GlslSolid.stepScale] is its reciprocal. One number has to
 * suit the steepest part of the whole solid. [toGlslStep] emits a second function that uses each part's
 * own slope, and [toRaymarchFragment] marches by it where it differs.
 */

/** The emitted shader, plus what a marcher needs to know about the field it describes. */
data class GlslSolid(

    /** The function source: `float <functionName>(vec3 p) { … }`. */
    val glsl: String,

    val functionName: String,

    /**
     * How many `float` assignments it took: a cheap proxy for shader cost, and what the simplifier
     * compares before and after.
     */
    val statementCount: Int,

    /** [SolidExpr.slope]: how steep the field can be, whether that is proved, and which nodes are to blame. */
    val slope: SolidSlope,

    /** [SolidExpr.fieldNotes]: where the field is not an exact distance. That does not slow a march down; [slope] does. */
    val notes: List<String>,
) {
    /**
     * The safe sphere-tracing step, as a fraction of the field's value: [SolidSlope.stepScale].
     *
     * `1.0` when no node in the expression is steeper than a distance. Lower when one is, with
     * [slope]'s reasons naming it.
     */
    val stepScale: Double get() = slope.stepScale

    override fun toString(): String =
        "GlslSolid($functionName, $statementCount statements, stepScale ${"%.3g".format(stepScale)}" +
            (if (slope.isProved) "" else " (a guess)") +
            (if (notes.isEmpty()) ", exact distance field)" else ", ${notes.size} note(s))")
}

/**
 * This shape as a GLSL distance function.
 *
 * @param functionName the emitted function's name.
 */
fun SolidExpr.toGlsl(functionName: String = "sdSolid"): GlslSolid {
    val w = GlslWriter()
    w.line("float $functionName(vec3 p) {")
    val p0 = GlslPoint(w.assign("x", "p.x"), w.assign("y", "p.y"), w.assign("z", "p.z"))
    val d = emitSolid(this, p0, w)
    w.line("    return $d;")
    w.line("}")
    return GlslSolid(glsl = w.text(), functionName = functionName, statementCount = w.count, slope = slope(), notes = fieldNotes())
}

/**
 * [toStepField] as GLSL.
 *
 * @property glsl `float <functionName>(vec3 p) { … }`, which stands alone.
 * @property isUniform true when this is only the field times [GlslSolid.stepScale], so a marcher that already has the
 *   field's value has no need of it.
 * @property isProved whether every step is proved, as [isStepProved] says.
 */
data class GlslStep(val glsl: String, val functionName: String, val isUniform: Boolean, val isProved: Boolean)

/**
 * This shape's clear distance as a GLSL function: how far a ray may move from a point outside it without
 * crossing the surface. See [toStepField].
 *
 * It reaches zero with the field, but it can also be small away from the surface, next to a cell wall
 * in a repeat. So decide a hit with the field, and move by this.
 *
 * @param functionName the emitted function's name.
 */
fun SolidExpr.toGlslStep(functionName: String = "sdSolidStep"): GlslStep {
    val (plan, proved) = stepPlan()
    val w = GlslWriter()
    w.line("float $functionName(vec3 p) {")
    val r = emitStep(plan, GlslPoint(w.assign("x", "p.x"), w.assign("y", "p.y"), w.assign("z", "p.z")), w)
    w.line("    return $r;")
    w.line("}")
    return GlslStep(w.text(), functionName, plan.isUniform, proved)
}

/** [Profile.toGlsl2]'s body: `float name(vec2 p)`, one statement per emitted assignment. */
internal fun profileGlsl(p: Profile, functionName: String): String {
    val w = GlslWriter()
    w.line("float $functionName(vec2 p) {")
    val d = emitProfile(p, w.assign("x", "p.x"), w.assign("y", "p.y"), w)
    w.line("    return $d;")
    w.line("}")
    return w.text()
}

/**
 * The vertex shader that goes with [toRaymarchFragment]: one triangle covering the target, its
 * positions taken from `gl_VertexIndex`, so it needs no vertex buffers and suits `fullscreenTriangle`.
 */
const val SOLID_RAYMARCH_VERTEX: String = """#version 450
void main() {
    vec2 pos = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(pos * 2.0 - 1.0, 0.0, 1.0);
}
"""

/**
 * A complete fragment shader that draws this shape: sphere tracing, a central-difference normal and
 * two lights, on a flat dark background.
 *
 * It reads three values from a push-constant block, `params`: `uResolution` (the target's size in
 * pixels, which `gl_FragCoord` is measured in), `uTime` (turns the camera about the shape's
 * vertical axis) and `uCameraDistance` (in multiples of the shape's bounding radius, at least 1.5).
 * In a box beneath a renderer, pair it with [SOLID_RAYMARCH_VERTEX], draw it with
 * `fullscreenTriangle`, and `push.bind` each of the three on that mesh.
 *
 * To paint it by face, pass GLSL that defines `vec3 surface(vec3 p, vec4 face)`: the colour before lighting of the surface
 * point `p`, with `face` as [GlslFaces] describes it. A face's id is its [SolidFaces.idOf], so write it into the text:
 *
 * ```kotlin
 * val faces = plate.faces()
 * val hole = faces.idOf(faces["wall"])
 * plate.toRaymarchFragment(surface = "vec3 surface(vec3 p, vec4 face) { return face.x == $hole.0 ? vec3(1.0, 0.4, 0.1) : vec3(0.7); }")
 * ```
 *
 * @param maxSteps sphere-tracing iterations before the ray gives up.
 * @param surface GLSL that colours the surface; blank for a plain blue-grey.
 */
fun SolidExpr.toRaymarchFragment(maxSteps: Int = 128, functionName: String = "sdSolid", surface: String = ""): String {
    val f = toGlsl(functionName)
    val painted = if (surface.isBlank()) "" else "\n        ${toGlslFaces(functionName + "Face").glsl.trimEnd()}\n\n        ${surface.trim()}\n"
    val step = toGlslStep(functionName + "Step")
    val radius = bounds()?.let {
        val s = it.size
        0.5 * kotlin.math.sqrt((s.x * s.x + s.y * s.y + s.z * s.z).toDouble())
    } ?: 2.0
    val centre = bounds()?.center ?: afield.math.linalg.Vec3(0f, 0f, 0f)
    return """
        #version 450

        layout(location = 0) out vec4 fragColor;

        layout(push_constant) uniform Params {
            vec2 uResolution;
            float uTime;
            float uCameraDistance;
        } params;

        ${f.glsl.trimEnd()}

        ${f.slope.reasons.joinToString("\n        ") { "// $it" }.ifEmpty { "// The field is nowhere steeper than a distance, so a step is its whole value" }}
        ${if (step.isUniform) "const float STEP_SCALE = ${glslFloat(f.stepScale)};" else "// This is how far a ray may move from p without crossing the surface\n        ${step.glsl.trimEnd()}\n"}
        const vec3 CENTRE = vec3(${glslFloat(centre.x.toDouble())}, ${glslFloat(centre.y.toDouble())}, ${glslFloat(centre.z.toDouble())});
        const float RADIUS = ${glslFloat(radius)};
$painted
        vec3 sdNormal(vec3 p) {
            float h = RADIUS * 1e-4;
            vec2 k = vec2(1.0, -1.0);
            return normalize(
                k.xyy * $functionName(p + k.xyy * h) +
                k.yyx * $functionName(p + k.yyx * h) +
                k.yxy * $functionName(p + k.yxy * h) +
                k.xxx * $functionName(p + k.xxx * h));
        }

        void main() {
            // gl_FragCoord counts rows from the top, so flip y to make +y up on screen
            vec2 uv = (gl_FragCoord.xy * 2.0 - params.uResolution) / params.uResolution.y;
            uv.y = -uv.y;

            float a = params.uTime * 0.35;
            float dist = RADIUS * max(params.uCameraDistance, 1.5);
            vec3 eye = CENTRE + vec3(sin(a) * dist, cos(a) * dist, dist * 0.55);
            vec3 forward = normalize(CENTRE - eye);
            vec3 right = normalize(cross(forward, vec3(0.0, 0.0, 1.0)));
            vec3 up = cross(right, forward);
            vec3 ray = normalize(forward * 1.7 + right * uv.x + up * uv.y);

            float t = 0.0;
            float hit = -1.0;
            for (int i = 0; i < $maxSteps; ++i) {
                vec3 q = eye + ray * t;
                float clear = ${if (step.isUniform) "$functionName(q)" else "${step.functionName}(q)"};
                if (clear < RADIUS * 1e-4${if (step.isUniform) "" else " && $functionName(q) < RADIUS * 1e-4"}) { hit = t; break; }
                t += max(clear${if (step.isUniform) " * STEP_SCALE" else ""}, RADIUS * 1e-5);
                if (t > dist * 3.0) break;
            }

            vec3 colour = vec3(0.055, 0.063, 0.078);
            if (hit >= 0.0) {
                vec3 q = eye + ray * hit;
                vec3 n = sdNormal(q);
                float key = max(dot(n, normalize(vec3(0.4, -0.7, 0.9))), 0.0);
                float fill = max(dot(n, normalize(vec3(-0.6, 0.3, 0.2))), 0.0);
                ${if (painted.isEmpty()) "colour = vec3(0.62, 0.68, 0.78)" else "vec4 face;\n                ${functionName}Face(q, face);\n                colour = surface(q, face)"} * (0.18 + 0.85 * key) + vec3(0.16, 0.20, 0.30) * fill;
            }
            fragColor = vec4(colour, 1.0);
        }
    """.trimIndent()
}

// ==============================================================================================
// The emitter
// ==============================================================================================

/** The current point in the walk, as three scalar variable names. */
internal data class GlslPoint(val x: String, val y: String, val z: String)

/**
 * Accumulates the straight-line body.
 *
 * Every value gets a name — no nested expression is ever reused by being written twice — which is
 * what keeps the emitted code linear in the size of the tree and the grammar small enough to parse.
 *
 * With a [record], every number the emitter asks for through [lit] goes into it and is written as
 * `k[n]`, its place there: the text is then the shape alone, and two solids that differ only in their
 * numbers have the same text. Equal numbers are never merged, since which numbers happen to be equal
 * would then change the text. Comments are left out, because some quote a number.
 * `afield.graphics.closures` traces Kotlin closures into the same writer.
 */
internal class GlslWriter(val record: MutableList<Double>? = null) {
    private val sb = StringBuilder()
    private var next = 0
    var count = 0
        private set

    fun line(s: String) {
        sb.append(s).append('\n')
    }

    /** [v] as a literal, or its place in the [record]. */
    fun lit(v: Double): String {
        val r = record ?: return glslFloat(v)
        r += when {
            v.isNaN() -> 0.0
            v == Double.POSITIVE_INFINITY -> 1.0E18
            v == Double.NEGATIVE_INFINITY -> -1.0E18
            else -> v
        }
        return "k[${r.size - 1}]"
    }

    /** `<type> <prefix><n> = <expr>;`, returning the name. */
    fun assign(prefix: String, expr: String, type: String = "float"): String {
        val name = "$prefix${next++}"
        sb.append("    ").append(type).append(' ').append(name).append(" = ").append(expr).append(";\n")
        count++
        return name
    }

    fun comment(s: String) {
        if (record != null) return
        sb.append("    // ").append(s).append('\n')
    }

    fun text(): String = sb.toString()
}

/** A `Double` as a GLSL float literal. Kotlin's own rendering always carries a `.` or an `E`. */
internal fun glslFloat(v: Double): String = when {
    v.isNaN() -> "0.0"
    v == Double.POSITIVE_INFINITY -> "1.0E18"
    v == Double.NEGATIVE_INFINITY -> "-1.0E18"
    else -> v.toString()
}

private const val GLSL_FAR = "1.0E18"

internal fun emitSolid(e: SolidExpr, p: GlslPoint, w: GlslWriter): String = when (e) {

    is SolidExpr.Sphere -> {
        val r2 = w.assign("t", "${p.x} * ${p.x} + ${p.y} * ${p.y} + ${p.z} * ${p.z}")
        w.assign("d", "sqrt($r2) - ${w.lit(e.radius)}")
    }

    is SolidExpr.Cuboid -> emitBox3(p, e.x / 2, e.y / 2, e.z / 2, w)

    is SolidExpr.Cylinder -> emitCappedConeZ(p, abs(e.height) / 2, e.radiusLow, e.radiusHigh, w)

    is SolidExpr.Extrude -> {
        w.comment("extrude ${e.profile::class.simpleName} to z = ${e.height}")
        val h = e.height
        val twist = Math.toRadians(e.twistDegrees)
        val straight = twist == 0.0 && e.scaleTop == 1.0
        // `s` is computed once and used twice — for the inverse transform of the point and again to
        // put the profile's distance back into the unscaled frame. Two `assign`s of the same
        // expression would be correct and would also be the kind of thing that drifts.
        val s = if (straight) null else {
            val u = w.assign("t", "clamp(${p.z} / ${w.lit(h)}, 0.0, 1.0)")
            val along = "1.0 + ${w.lit(e.scaleTop - 1.0)} * $u"
            w.assign("t", if (e.scaleTop in 0.0..SMALLEST_TAPER) "max($along, ${w.lit(SMALLEST_TAPER)})" else along) to u
        }
        val (qx, qy) = if (s == null) {
            p.x to p.y
        } else if (twist == 0.0) {
            w.assign("t", "${p.x} / ${s.first}") to w.assign("t", "${p.y} / ${s.first}")
        } else {
            val a = w.assign("t", "${w.lit(-twist)} * ${s.second}")
            val ca = w.assign("t", "cos($a)")
            val sa = w.assign("t", "sin($a)")
            w.assign("t", "($ca * ${p.x} - $sa * ${p.y}) / ${s.first}") to
                w.assign("t", "($sa * ${p.x} + $ca * ${p.y}) / ${s.first}")
        }
        val raw = emitProfile(e.profile, qx, qy, w)
        val d2 = if (s == null) raw else w.assign("t", "$raw * ${s.first}")
        val dz = w.assign("t", "max(-${p.z}, ${p.z} - ${w.lit(h)})")
        val ox = w.assign("t", "max($d2, 0.0)")
        val oz = w.assign("t", "max($dz, 0.0)")
        w.assign("d", "min(max($d2, $dz), 0.0) + sqrt($ox * $ox + $oz * $oz)")
    }

    is SolidExpr.Revolve -> {
        w.comment("revolve ${e.profile::class.simpleName} about Z by ${e.degrees} degrees")
        val r2 = w.assign("t", "${p.x} * ${p.x} + ${p.y} * ${p.y}")
        val r = w.assign("t", "sqrt($r2)")
        val body = emitProfile(e.profile, r, p.z, w)
        if (e.degrees >= 360.0) body else {
            val a = Math.toRadians(e.degrees)
            val d0 = w.assign("t", "-${p.y}")
            val d1 = w.assign("t", "-(${w.lit(sin(a))} * ${p.x} - ${w.lit(cos(a))} * ${p.y})")
            val wedge = if (e.degrees > 180.0) w.assign("t", "min($d0, $d1)") else w.assign("t", "max($d0, $d1)")
            w.assign("d", "max($body, $wedge)")
        }
    }

    is SolidExpr.Gyroid -> {
        val s = w.lit(e.scale)
        val sx = w.assign("t", "sin(${p.x} * $s)"); val cx = w.assign("t", "cos(${p.x} * $s)")
        val sy = w.assign("t", "sin(${p.y} * $s)"); val cy = w.assign("t", "cos(${p.y} * $s)")
        val sz = w.assign("t", "sin(${p.z} * $s)"); val cz = w.assign("t", "cos(${p.z} * $s)")
        w.assign("d", "abs($sx * $cy + $sy * $cz + $sz * $cx) - ${w.lit(e.thickness)}")
    }

    SolidExpr.Empty -> w.assign("d", GLSL_FAR)

    is SolidExpr.Translate -> emitSolid(e.child, emitMoved(e, p, w), w)
    is SolidExpr.Rotate -> emitSolid(e.child, emitMoved(e, p, w), w)
    is SolidExpr.Mirror -> emitSolid(e.child, emitMoved(e, p, w), w)
    is SolidExpr.Fold -> emitSolid(e.child, emitMoved(e, p, w), w)
    is SolidExpr.Repeat -> emitSolid(e.child, emitMoved(e, p, w), w)
    is SolidExpr.Scale -> w.assign("d", "${emitSolid(e.child, emitMoved(e, p, w), w)} * ${w.lit(smallestFactor(e))}")

    is SolidExpr.Round -> w.assign("d", "${emitSolid(e.child, p, w)} - ${w.lit(e.radius)}")

    is SolidExpr.Shell -> w.assign("d", "abs(${emitSolid(e.child, p, w)}) - ${w.lit(e.thickness)}")

    is SolidExpr.Union -> foldSolid(e.children, p, w, "min", GLSL_FAR)

    is SolidExpr.Intersect -> foldSolid(e.children, p, w, "max", GLSL_FAR)

    is SolidExpr.Difference -> {
        if (e.children.isEmpty()) w.assign("d", GLSL_FAR) else {
            var acc = emitSolid(e.children[0], p, w)
            for (i in 1 until e.children.size) {
                val b = emitSolid(e.children[i], p, w)
                acc = w.assign("d", "max($acc, -$b)")
            }
            acc
        }
    }

    is SolidExpr.SmoothUnion -> {
        val da = emitSolid(e.a, p, w)
        val db = emitSolid(e.b, p, w)
        emitSmoothMin(da, db, max(e.k, 1e-9), w)
    }

    is SolidExpr.SmoothDifference -> {
        val da = emitSolid(e.a, p, w)
        val db = emitSolid(e.b, p, w)
        val nb = w.assign("t", "-$db")
        emitSmoothMax(da, nb, max(e.k, 1e-9), w)
    }
}

private fun smallestFactor(e: SolidExpr.Scale) = min(abs(e.x), min(abs(e.y), abs(e.z)))

/** The point a transform [e] asks its child about, for the point [p]: [moveField]'s rule. */
internal fun emitMoved(e: SolidExpr, p: GlslPoint, w: GlslWriter): GlslPoint = when (e) {

    is SolidExpr.Translate -> GlslPoint(
        w.assign("x", "${p.x} - ${w.lit(e.x)}"),
        w.assign("y", "${p.y} - ${w.lit(e.y)}"),
        w.assign("z", "${p.z} - ${w.lit(e.z)}"),
    )

    is SolidExpr.Rotate -> {
        // The transpose of the X-then-Y-then-Z Euler matrix, folded to nine literals — the same nine
        // `eulerMatrix` gives both other lowerings, so the three cannot drift apart on a convention.
        val m = transpose3(eulerMatrix(e.x, e.y, e.z))
        GlslPoint(
            w.assign("x", "${w.lit(m[0])} * ${p.x} + ${w.lit(m[1])} * ${p.y} + ${w.lit(m[2])} * ${p.z}"),
            w.assign("y", "${w.lit(m[3])} * ${p.x} + ${w.lit(m[4])} * ${p.y} + ${w.lit(m[5])} * ${p.z}"),
            w.assign("z", "${w.lit(m[6])} * ${p.x} + ${w.lit(m[7])} * ${p.y} + ${w.lit(m[8])} * ${p.z}"),
        )
    }

    is SolidExpr.Scale -> GlslPoint(
        w.assign("x", "${p.x} / ${w.lit(e.x)}"),
        w.assign("y", "${p.y} / ${w.lit(e.y)}"),
        w.assign("z", "${p.z} / ${w.lit(e.z)}"),
    )

    is SolidExpr.Mirror -> {
        val (nx, ny, nz) = normalize3(e.x, e.y, e.z)
        val dot = w.assign(
            "t",
            "2.0 * (${p.x} * ${w.lit(nx)} + ${p.y} * ${w.lit(ny)} + ${p.z} * ${w.lit(nz)})",
        )
        GlslPoint(
            w.assign("x", "${p.x} - $dot * ${w.lit(nx)}"),
            w.assign("y", "${p.y} - $dot * ${w.lit(ny)}"),
            w.assign("z", "${p.z} - $dot * ${w.lit(nz)}"),
        )
    }

    is SolidExpr.Fold -> {
        val (nx, ny, nz) = normalize3(e.x, e.y, e.z)
        val k = w.assign(
            "t",
            "2.0 * max(${p.x} * ${w.lit(nx)} + ${p.y} * ${w.lit(ny)} + ${p.z} * ${w.lit(nz)} - ${w.lit(e.offset)}, 0.0)",
        )
        GlslPoint(
            w.assign("x", "${p.x} - $k * ${w.lit(nx)}"),
            w.assign("y", "${p.y} - $k * ${w.lit(ny)}"),
            w.assign("z", "${p.z} - $k * ${w.lit(nz)}"),
        )
    }

    is SolidExpr.Repeat -> GlslPoint(
        emitRepeatCell(p.x, e.x, e.countX, "x", w),
        emitRepeatCell(p.y, e.y, e.countY, "y", w),
        emitRepeatCell(p.z, e.z, e.countZ, "z", w),
    )

    else -> error("${e::class.simpleName} is not a transform")
}

/** [stepField] in GLSL, in the same grammar as [emitSolid]. */
private fun emitStep(plan: StepPlan, p: GlslPoint, w: GlslWriter): String = when (plan) {

    is StepPlan.Value -> w.assign("r", "${emitSolid(plan.e, p, w)} * ${w.lit(if (plan.outside) -plan.scale else plan.scale)}")

    is StepPlan.Bounded -> {
        val f = emitSolid(plan.e, p, w)
        val out = w.assign("t", "max(sqrt(${p.x} * ${p.x} + ${p.y} * ${p.y}) - ${w.lit(plan.reach)}, 0.0)")
        val end = w.assign("t", "max(max(-${p.z}, ${p.z} - ${w.lit(plan.e.height)}), 0.0)")
        val clear = w.assign("t", "sqrt($out * $out + $end * $end)")
        val near = w.assign("r", "max($f * ${w.lit(plan.scale)}, $clear)")
        if (plan.nearOnly) w.assign("r", "($clear > ${w.lit(plan.reach)}) ? $clear : $near") else near
    }

    is StepPlan.Moved -> {
        val r = emitStep(plan.child, emitMoved(plan.e, p, w), w)
        if (plan.e is SolidExpr.Scale) w.assign("r", "$r * ${w.lit(smallestFactor(plan.e))}") else r
    }

    is StepPlan.NextDoor -> {
        val q = emitMoved(plan.e, p, w)
        val inCell = emitStep(plan.child, q, w)
        val spacing = listOf(abs(plan.e.x), abs(plan.e.y), abs(plan.e.z))
        listOf(q.x, q.y, q.z).foldIndexed(inCell) { i, r, c ->
            val s = spacing[i]
            if (s == 0.0) r else {
                val above = w.assign("t", "($c > ${w.lit(s / 2)}) ? $GLSL_FAR : ${w.lit(s + plan.low[i])} - $c")
                val below = w.assign("t", "($c < ${w.lit(-s / 2)}) ? $GLSL_FAR : $c - ${w.lit(plan.high[i] - s)}")
                w.assign("r", "min($r, min($above, $below))")
            }
        }
    }

    is StepPlan.Least -> plan.of.map { emitStep(it, p, w) }.reduce { a, b -> w.assign("r", "min($a, $b)") }

    is StepPlan.Greatest -> plan.of.map { emitStep(it, p, w) }.reduce { a, b -> w.assign("r", "max($a, $b)") }
}

private fun foldSolid(
    children: List<SolidExpr>,
    p: GlslPoint,
    w: GlslWriter,
    op: String,
    empty: String,
): String {
    if (children.isEmpty()) return w.assign("d", empty)
    var acc = emitSolid(children[0], p, w)
    for (i in 1 until children.size) {
        val b = emitSolid(children[i], p, w)
        acc = w.assign("d", "$op($acc, $b)")
    }
    return acc
}

/** [repeatCell] in GLSL: the coordinate [c] in its nearest cell of spacing [s], at most [n] cells out (`n < 0` unbounded). */
internal fun emitRepeatCell(c: String, s: Double, n: Int, prefix: String, w: GlslWriter): String {
    if (s == 0.0) return c
    val raw = "floor($c / ${w.lit(s)} + 0.5)"
    val k = if (n < 0) w.assign("t", raw) else w.assign("t", "clamp($raw, ${w.lit(-n.toDouble())}, ${w.lit(n.toDouble())})")
    return w.assign(prefix, "$c - ${w.lit(s)} * $k")
}

private fun emitBox3(p: GlslPoint, hx: Double, hy: Double, hz: Double, w: GlslWriter): String {
    val qx = w.assign("t", "abs(${p.x}) - ${w.lit(hx)}")
    val qy = w.assign("t", "abs(${p.y}) - ${w.lit(hy)}")
    val qz = w.assign("t", "abs(${p.z}) - ${w.lit(hz)}")
    val ox = w.assign("t", "max($qx, 0.0)")
    val oy = w.assign("t", "max($qy, 0.0)")
    val oz = w.assign("t", "max($qz, 0.0)")
    return w.assign("d", "sqrt($ox * $ox + $oy * $oy + $oz * $oz) + min(max($qx, max($qy, $qz)), 0.0)")
}

private fun emitCappedConeZ(p: GlslPoint, h: Double, r1: Double, r2: Double, w: GlslWriter): String {
    w.comment("capped cone along Z, half-height $h, radii $r1 -> $r2")
    val qx = w.assign("t", "sqrt(${p.x} * ${p.x} + ${p.y} * ${p.y})")
    val qy = p.z
    val k2x = r2 - r1
    val k2y = 2.0 * h
    val k2dot = k2x * k2x + k2y * k2y
    val cax = w.assign("t", "$qx - min($qx, ($qy < 0.0) ? ${w.lit(r1)} : ${w.lit(r2)})")
    val cay = w.assign("t", "abs($qy) - ${w.lit(h)}")
    val t = if (k2dot < 1e-30) w.assign("t", "0.0") else w.assign(
        "t",
        "clamp(((${w.lit(r2)} - $qx) * ${w.lit(k2x)} + (${w.lit(h)} - $qy) * ${w.lit(k2y)})" +
            " / ${w.lit(k2dot)}, 0.0, 1.0)",
    )
    val cbx = w.assign("t", "$qx - ${w.lit(r2)} + ${w.lit(k2x)} * $t")
    val cby = w.assign("t", "$qy - ${w.lit(h)} + ${w.lit(k2y)} * $t")
    val s = w.assign("t", "(($cbx < 0.0) ? 1.0 : 0.0) * (($cay < 0.0) ? 1.0 : 0.0)")
    return w.assign(
        "d",
        "(1.0 - 2.0 * $s) * sqrt(min($cax * $cax + $cay * $cay, $cbx * $cbx + $cby * $cby))",
    )
}

internal fun emitSmoothMin(a: String, b: String, k: Double, w: GlslWriter): String {
    val h = w.assign("t", "clamp(0.5 + 0.5 * ($b - $a) / ${w.lit(k)}, 0.0, 1.0)")
    val blend = w.assign("t", "$b + ($a - $b) * $h - ${w.lit(k)} * $h * (1.0 - $h)")
    return pastTheBlend(a, b, h, blend, w)
}

internal fun emitSmoothMax(a: String, b: String, k: Double, w: GlslWriter): String {
    val h = w.assign("t", "clamp(0.5 - 0.5 * ($b - $a) / ${w.lit(k)}, 0.0, 1.0)")
    val blend = w.assign("t", "$b + ($a - $b) * $h + ${w.lit(k)} * $h * (1.0 - $h)")
    return pastTheBlend(a, b, h, blend, w)
}

/** [smoothMin]'s rule: where [h] saturates the answer is an operand itself, since `b + (a - b)` loses `a` when `b` is far. */
private fun pastTheBlend(a: String, b: String, h: String, blend: String, w: GlslWriter): String {
    val low = w.assign("t", "($h <= 0.0) ? $b : $blend")
    return w.assign("d", "($h >= 1.0) ? $a : $low")
}

// ---- 2D ----

internal fun emitProfile(p: Profile, x: String, y: String, w: GlslWriter): String = when (p) {

    is Profile.Circle -> w.assign("d", "sqrt($x * $x + $y * $y) - ${w.lit(p.radius)}")

    is Profile.Rect -> {
        val qx = w.assign("t", "abs($x) - ${w.lit(p.x / 2)}")
        val qy = w.assign("t", "abs($y) - ${w.lit(p.y / 2)}")
        val ox = w.assign("t", "max($qx, 0.0)")
        val oy = w.assign("t", "max($qy, 0.0)")
        w.assign("d", "sqrt($ox * $ox + $oy * $oy) + min(max($qx, $qy), 0.0)")
    }

    is Profile.Polygon -> emitPolygon(p.points, x, y, w)

    is Profile.Offset -> w.assign("d", "${emitProfile(p.child, x, y, w)} - ${w.lit(p.delta)}")

    is Profile.Translate -> emitProfile(
        p.child,
        w.assign("u", "$x - ${w.lit(p.x)}"),
        w.assign("v", "$y - ${w.lit(p.y)}"),
        w,
    )

    is Profile.Rotate -> {
        val a = Math.toRadians(-p.degrees)
        emitProfile(
            p.child,
            w.assign("u", "${w.lit(cos(a))} * $x - ${w.lit(sin(a))} * $y"),
            w.assign("v", "${w.lit(sin(a))} * $x + ${w.lit(cos(a))} * $y"),
            w,
        )
    }

    is Profile.Fold -> {
        val a = Math.toRadians(p.degrees)
        val nx = w.lit(-sin(a)); val ny = w.lit(cos(a))
        val k = w.assign("t", "2.0 * max($x * $nx + $y * $ny, 0.0)")
        emitProfile(
            p.child,
            w.assign("u", "$x - $k * $nx"),
            w.assign("v", "$y - $k * $ny"),
            w,
        )
    }

    is Profile.Repeat -> emitProfile(
        p.child,
        emitRepeatCell(x, p.x, p.countX, "u", w),
        emitRepeatCell(y, p.y, p.countY, "v", w),
        w,
    )

    is Profile.Scale -> {
        val inner = emitProfile(
            p.child,
            w.assign("u", "$x / ${w.lit(p.x)}"),
            w.assign("v", "$y / ${w.lit(p.y)}"),
            w,
        )
        w.assign("d", "$inner * ${w.lit(min(abs(p.x), abs(p.y)))}")
    }

    is Profile.Union -> foldProfile(p.children, x, y, w, "min", GLSL_FAR)

    is Profile.Intersect -> foldProfile(p.children, x, y, w, "max", GLSL_FAR)

    is Profile.Difference -> {
        if (p.children.isEmpty()) w.assign("d", GLSL_FAR) else {
            var acc = emitProfile(p.children[0], x, y, w)
            for (i in 1 until p.children.size) {
                val b = emitProfile(p.children[i], x, y, w)
                acc = w.assign("d", "max($acc, -$b)")
            }
            acc
        }
    }

    Profile.Empty -> w.assign("d", GLSL_FAR)
}

private fun foldProfile(
    children: List<Profile>,
    x: String,
    y: String,
    w: GlslWriter,
    op: String,
    empty: String,
): String {
    if (children.isEmpty()) return w.assign("d", empty)
    var acc = emitProfile(children[0], x, y, w)
    for (i in 1 until children.size) {
        val b = emitProfile(children[i], x, y, w)
        acc = w.assign("d", "$op($acc, $b)")
    }
    return acc
}

/**
 * Inigo Quilez's `sdPolygon`, unrolled — one block per edge, with the edge vector and its squared
 * length folded to literals because the vertices are compile-time constants.
 *
 * The winding test is arithmetic rather than boolean. `s *= -1` guarded by `all(cond) || all(!cond)`
 * needs `||` and `!`, and both are avoidable: the two products `a·b·c` and `(1−a)(1−b)(1−c)` are
 * mutually exclusive, so their sum is 0 or 1 and `1 − 2·(sum)` is the sign flip. Fewer operators in
 * the emitted grammar means a smaller reader on the other side, and the reader is what makes the
 * fidelity of this backend measurable at all.
 */
private fun emitPolygon(points: List<P2>, x: String, y: String, w: GlslWriter): String {
    if (points.size < 3) return w.assign("d", GLSL_FAR)
    w.comment("polygon, ${points.size} vertices")
    val n = points.size
    var d2 = w.assign(
        "t",
        "($x - ${w.lit(points[0].x)}) * ($x - ${w.lit(points[0].x)})" +
            " + ($y - ${w.lit(points[0].y)}) * ($y - ${w.lit(points[0].y)})",
    )
    var sign = w.assign("t", "1.0")
    var j = n - 1
    for (i in 0 until n) {
        val ex = points[j].x - points[i].x
        val ey = points[j].y - points[i].y
        val e2 = ex * ex + ey * ey
        val wx = w.assign("t", "$x - ${w.lit(points[i].x)}")
        val wy = w.assign("t", "$y - ${w.lit(points[i].y)}")
        val t = if (e2 < 1e-30) w.assign("t", "0.0") else
            w.assign("t", "clamp(($wx * ${w.lit(ex)} + $wy * ${w.lit(ey)}) / ${w.lit(e2)}, 0.0, 1.0)")
        val bx = w.assign("t", "$wx - ${w.lit(ex)} * $t")
        val by = w.assign("t", "$wy - ${w.lit(ey)} * $t")
        d2 = w.assign("t", "min($d2, $bx * $bx + $by * $by)")
        val c1 = w.assign("t", "($y >= ${w.lit(points[i].y)}) ? 1.0 : 0.0")
        val c2 = w.assign("t", "($y < ${w.lit(points[j].y)}) ? 1.0 : 0.0")
        val c3 = w.assign("t", "(${w.lit(ex)} * $wy > ${w.lit(ey)} * $wx) ? 1.0 : 0.0")
        val flip = w.assign("t", "$c1 * $c2 * $c3 + (1.0 - $c1) * (1.0 - $c2) * (1.0 - $c3)")
        sign = w.assign("t", "$sign * (1.0 - 2.0 * $flip)")
        j = i
    }
    return w.assign("d", "$sign * sqrt($d2)")
}
