@file:afield.runtime.completion.CompletionCategory("ALife")
@file:Suppress("MemberVisibilityCanBePrivate")

package afield.simulation.agents

import afield.document.context.fromContext
import afield.document.graph.Box
import afield.runtime.lifecycle.Frames
import afield.ui.output.controlGroup
import afield.graphics.render.ComputeModule
import afield.graphics.render.ComputeModulePointer
import afield.graphics.render.Module
import afield.graphics.render.ModulePointer
import afield.graphics.render.computeTask
import afield.graphics.render.fullscreenTriangle
import afield.graphics.render.parameters
import afield.graphics.render.pointer
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.targets.ownGpuResources
import afield.graphics.vulkan.Target
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.buffers.defaultBuffer
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.targets.RenderTarget
import afield.graphics.vulkan.util.WindowPointer
import afield.math.linalg.Rectanglef
import afield.media.image.BufferCanvas
import afield.media.image.Img
import afield.media.image.bufferCanvas
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10
import org.lwjgl.vulkan.VK13.VK_ACCESS_2_MEMORY_READ_BIT
import org.lwjgl.vulkan.VK13.VK_ACCESS_2_MEMORY_WRITE_BIT
import org.lwjgl.vulkan.VK13.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT
import org.lwjgl.vulkan.VK13.VK_STRUCTURE_TYPE_DEPENDENCY_INFO
import org.lwjgl.vulkan.VK13.VK_STRUCTURE_TYPE_MEMORY_BARRIER_2
import org.lwjgl.vulkan.VK13.vkCmdPipelineBarrier2
import org.lwjgl.vulkan.VkDependencyInfo
import org.lwjgl.vulkan.VkMemoryBarrier2
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * A reaction–diffusion engine on the GPU, and a catalogue of rules for it.
 *
 * A rule is a declaration, [RdRule]: up to four named fields, one rate expression per field written
 * in GLSL over those names, their Laplacians (`lap_u` for a field `u`) and named parameters, plus
 * the parameters' ranges, named presets, a starting state, what a stamp paints, and how to colour
 * the result. [ReactionDiffusionGpu] turns that declaration into a compute shader and runs it as an
 * explicit-Euler ping-pong between two buffers, an even number of substeps per frame, so the state
 * every frame ends in the same buffer the draw reads.
 *
 * #### The catalogue
 *
 * [RD_GRAY_SCOTT], [RD_BRUSSELATOR], [RD_BARKLEY], [RD_SCHNAKENBERG], [RD_GIERER_MEINHARDT],
 * [RD_FITZHUGH_NAGUMO] and [RD_GINZBURG_LANDAU], collected in [RD_RULES]. The formulas are the
 * textbook ones, with the scene choices after the WebGPU sandbox rdui (rdui.app) and the
 * GollyGang/Ready project it ports; Ready is GPL-3.0 and Field is AGPL-3.0-or-later.
 *
 * #### Tested against the CPU stepper
 *
 * [RD_GRAY_SCOTT] uses the same nine-point Laplacian ([RdStencil.FIELD]), coefficients, clamp and
 * timestep as `GrayScottState.step`, and the smoke test `alife.reaction-diffusion-gpu.smoke`
 * steps one seed both ways and compares every cell. The GPU counts its own steps in a small
 * buffer ([stepsTaken]), so the CPU can take exactly as many.
 *
 * The prose, with pictures: `alife_examples.md`, section 4.
 */

/** Which discrete Laplacian a rule's `lap_` names are. */
enum class RdStencil {
    /** `N + S + E + W - 4c`: the plain five-point ∇² on a unit grid. */
    FIVE_POINT,

    /**
     * Field's `REACTION_DIFFUSION_LAPLACIAN`, `0.2` on the edges, `0.05` on the corners and `-1` in
     * the centre: 0.3 times the nine-point ∇². The CPU Gray–Scott uses it, so the GPU one does too.
     */
    FIELD,
}

/** One named parameter of an [RdRule]: its default and the range a slider or a search covers. */
data class RdParam(
    /** The name the rate expressions use, a GLSL identifier. */
    val name: String,
    /** The value before any preset or slider. */
    val default: Double,
    /** The low end of the slider and of [rdSearch]'s sampling. */
    val min: Double,
    /** The high end of the slider and of [rdSearch]'s sampling. */
    val max: Double,
    /** What the parameter does, shown as the slider's hover text. */
    val help: String = "",
)

/**
 * How a stamp changes the state under the brush.
 */
enum class RdStampKind {
    /** Blends each field towards [RdRule.stamp] inside a soft disc. */
    DISC,

    /**
     * Writes a unit vortex into fields 0 and 1, read as one complex number: `tanh(r / radius)`
     * in magnitude and the polar angle as phase. For a complex rule, where a disc means nothing.
     */
    VORTEX,
}

/**
 * A reaction–diffusion rule, declared rather than written as a shader.
 *
 * Each entry of [rates] is the GLSL right-hand side of `d(field)/dt` for the field of the same
 * index. It can use every field by name, each field's Laplacian as `lap_<name>`, and every
 * [params] name. For example Gray–Scott's two rates are
 * `"Du * lap_u - u * v * v + F * (1.0 - u)"` and `"Dv * lap_v + u * v * v - (F + k) * v"`.
 *
 * [color] is the body of a GLSL function that returns a `vec3` from the field names, with two
 * helpers in scope: `ramp(t)`, a dark-to-bright colour ramp over `0..1`, and `hue(t)`.
 */
data class RdRule(
    /** The rule's name, used for buffer and module names and as a label. */
    val name: String,
    /** One to four field names, GLSL identifiers. */
    val fields: List<String>,
    /** One rate expression per field: the GLSL right-hand side of `d(field)/dt`. */
    val rates: List<String>,
    /** The parameters the rates use, at most [ReactionDiffusionGpu.MAX_PARAMS]. */
    val params: List<RdParam>,
    /** The explicit-Euler timestep. Too large and the run blows up; each rule's is sized to its stiffest term. */
    val dt: Double,
    /** Which Laplacian `lap_` means. */
    val stencil: RdStencil = RdStencil.FIVE_POINT,
    /** A clamp per field after each step, or null for none. */
    val clamp: List<ClosedFloatingPointRange<Double>?> = fields.map { null },
    /** Named parameter sets. A preset may name only some parameters; the rest keep their values. */
    val presets: Map<String, Map<String, Double>> = emptyMap(),
    /** The uniform state everything starts from, one value per field. */
    val background: List<Double>,
    /** What a [RdStampKind.DISC] stamp paints, one value per field. */
    val stamp: List<Double> = background,
    /** How a stamp changes the state. */
    val stampKind: RdStampKind = RdStampKind.DISC,
    /** The starting state, cell by cell: `(x, y, width, height, random)` to one value per field. Null starts from [background] with a few stamps. */
    val seed: ((Int, Int, Int, Int, Random) -> DoubleArray)? = null,
    /** The body of `vec3 color(...)`, over the field names. */
    val color: String,
    /** Which field [ReactionDiffusionGpu.field] reads by default, for `morphology()` and the like. */
    val primaryField: Int = fields.lastIndex,
    /** Where the rule comes from. */
    val credit: String = "",
) {
    init {
        require(fields.size in 1..4) { "$name: a rule has one to four fields, got ${fields.size}" }
        require(rates.size == fields.size) { "$name: one rate per field, got ${rates.size} for ${fields.size}" }
        require(params.size <= ReactionDiffusionGpu.MAX_PARAMS) {
            "$name: at most ${ReactionDiffusionGpu.MAX_PARAMS} parameters, got ${params.size}"
        }
        require(background.size == fields.size && stamp.size == fields.size) {
            "$name: background and stamp need one value per field"
        }
        require(clamp.size == fields.size) { "$name: one clamp (or null) per field" }
        require(primaryField in fields.indices) { "$name: primaryField $primaryField is not a field index" }
        for ((preset, values) in presets) for (key in values.keys) {
            require(params.any { it.name == key }) { "$name: preset '$preset' names unknown parameter '$key'" }
        }
        if (stampKind == RdStampKind.VORTEX) require(fields.size >= 2) { "$name: a vortex stamp needs two fields" }
    }

    /** The default value of every parameter, in [params] order. */
    fun defaults(): DoubleArray = DoubleArray(params.size) { params[it].default }

    /**
     * The starting state on a [width] x [height] grid, four floats per cell: [seed] cell by cell, or
     * [background] with a few stamps. What [ReactionDiffusionGpu.startingState] and a CPU run share.
     */
    fun startingState(width: Int, height: Int, randomSeed: Long = 1L): FloatArray {
        val out = FloatArray(width * height * 4)
        val rng = Random(randomSeed)
        val seed = this.seed
        for (y in 0 until height) for (x in 0 until width) {
            val v = seed?.invoke(x, y, width, height, rng)
            for (i in fields.indices) out[(y * width + x) * 4 + i] = (v?.get(i) ?: background[i]).toFloat()
        }
        if (seed == null) {
            // a few stamps, as discs of the stamp value, so a rule with a stable blank state starts somewhere
            repeat(6) {
                val cx = rng.nextInt(width); val cy = rng.nextInt(height)
                for (dy in -6..6) for (dx in -6..6) {
                    if (dx * dx + dy * dy > 36) continue
                    val idx = (Math.floorMod(cy + dy, height) * width + Math.floorMod(cx + dx, width)) * 4
                    for (i in fields.indices) out[idx + i] = (stamp[i] + 0.05 * (rng.nextDouble() - 0.5)).toFloat()
                }
            }
        }
        return out
    }

    /** The GLSL compute shader that takes one step of this rule. */
    fun computeShader(): String = buildString {
        val swz = "xyzw"
        append(
            """
            #version 450
            #extension GL_EXT_buffer_reference : require
            #extension GL_EXT_scalar_block_layout : require
            layout(local_size_x = 16, local_size_y = 16) in;

            layout(std430, buffer_reference, scalar) buffer State { vec4 a[]; };
            layout(std430, buffer_reference, scalar) buffer Counter { uint n[]; };

            layout(push_constant) uniform Push {
                State src;
                State dst;
                Counter counter;
                int w;
                int h;
                int stampMode;
                int first;
                float dt;
                float stampX;
                float stampY;
                float stampR;
                float s0; float s1; float s2; float s3; // what a disc stamp writes
                ${(0 until ReactionDiffusionGpu.MAX_PARAMS).joinToString(" ") { "float p$it;" }}
            } pc;

            vec4 at(ivec2 q) {
                q = (q + ivec2(pc.w, pc.h)) % ivec2(pc.w, pc.h); // a torus
                return pc.src.a[q.y * pc.w + q.x];
            }

            """.trimIndent()
        )
        append("\n")
        when (stencil) {
            RdStencil.FIVE_POINT -> append(
                """
                vec4 laplacian(ivec2 q, vec4 c) {
                    return at(q + ivec2(1, 0)) + at(q - ivec2(1, 0)) + at(q + ivec2(0, 1)) + at(q - ivec2(0, 1)) - 4.0 * c;
                }
                """.trimIndent()
            )
            RdStencil.FIELD -> append(
                """
                vec4 laplacian(ivec2 q, vec4 c) {
                    vec4 edges = at(q + ivec2(1, 0)) + at(q - ivec2(1, 0)) + at(q + ivec2(0, 1)) + at(q - ivec2(0, 1));
                    vec4 corners = at(q + ivec2(1, 1)) + at(q + ivec2(-1, 1)) + at(q + ivec2(1, -1)) + at(q + ivec2(-1, -1));
                    return 0.2 * edges + 0.05 * corners - c;
                }
                """.trimIndent()
            )
        }
        append("\n\nvoid main() {\n")
        append("    ivec2 q = ivec2(gl_GlobalInvocationID.xy);\n")
        append("    if (q.x == 0 && q.y == 0) pc.counter.n[0] += 1u;\n")
        append("    if (q.x >= pc.w || q.y >= pc.h) return;\n")
        append("    vec4 c = at(q);\n")
        append("    vec4 L = laplacian(q, c);\n")
        params.forEachIndexed { i, p -> append("    float ${p.name} = pc.p$i;\n") }
        fields.forEachIndexed { i, f ->
            append("    float $f = c.${swz[i]};\n")
            append("    float lap_$f = L.${swz[i]};\n")
        }
        append("    vec4 r = vec4(0.0);\n")
        rates.forEachIndexed { i, rate -> append("    r.${swz[i]} = $rate;\n") }
        append("    vec4 n = c + pc.dt * r;\n")
        clamp.forEachIndexed { i, range ->
            if (range != null) append("    n.${swz[i]} = clamp(n.${swz[i]}, ${glsl(range.start)}, ${glsl(range.endInclusive)});\n")
        }
        append(
            """
                if (pc.first == 1 && pc.stampMode != 0) {
                    vec2 d = vec2(q) + 0.5 - vec2(pc.stampX, pc.stampY);
                    d = d - vec2(pc.w, pc.h) * round(d / vec2(pc.w, pc.h)); // nearest image on the torus
                    float r2 = dot(d, d);
                    float R = max(pc.stampR, 0.5);
                    if (pc.stampMode == 1 && r2 < R * R) {
                        float s = 1.0 - smoothstep(0.6 * R, R, sqrt(r2));
                        n = mix(n, vec4(pc.s0, pc.s1, pc.s2, pc.s3), s);
                    } else if (pc.stampMode == 2 && r2 < 9.0 * R * R) {
                        float rr = sqrt(r2);
                        float m = tanh(rr / R);
                        float th = atan(d.y, d.x);
                        float s = 1.0 - smoothstep(2.0 * R, 3.0 * R, rr);
                        n.xy = mix(n.xy, m * vec2(cos(th), sin(th)), s);
                    }
                }
                // a value that has blown up is held at zero rather than spreading NaN
                if (any(isnan(n)) || any(isinf(n))) n = vec4(0.0);
                pc.dst.a[q.y * pc.w + q.x] = n;
            }
            """.trimIndent().prependIndent("")
        )
        append("\n")
    }

    /** The fragment shader that draws the state with [color], letterboxed into the window. */
    fun fragmentShader(): String = buildString {
        val swz = "xyzw"
        append(
            """
            #version 450
            #extension GL_EXT_buffer_reference : require
            #extension GL_EXT_scalar_block_layout : require

            layout(std430, buffer_reference, scalar) buffer State { vec4 a[]; };

            layout(push_constant) uniform Push {
                State state;
                int w;
                int h;
                float viewW;
                float viewH;
                float tileX; float tileY; float tileW; float tileH; // fractions of the window
            } pc;

            layout(location = 0) out vec4 outColor;

            // Approximately inferno: black through purple and orange to pale yellow.
            vec3 ramp(float t) {
                t = clamp(t, 0.0, 1.0);
                vec3 c0 = vec3(0.0002, 0.0016, -0.0194);
                vec3 c1 = vec3(0.1065, 0.5639, 3.9327);
                vec3 c2 = vec3(11.6025, -3.9728, -15.9424);
                vec3 c3 = vec3(-41.7040, 17.4364, 44.3541);
                vec3 c4 = vec3(77.1629, -33.4023, -81.8073);
                vec3 c5 = vec3(-71.3194, 32.6261, 73.2095);
                vec3 c6 = vec3(25.1311, -12.2427, -23.0703);
                return clamp(c0 + t * (c1 + t * (c2 + t * (c3 + t * (c4 + t * (c5 + t * c6))))), 0.0, 1.0);
            }

            vec3 hue(float t) {
                return clamp(abs(mod(t * 6.0 + vec3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
            }

            vec4 cell(ivec2 q) {
                q = (q + ivec2(pc.w, pc.h)) % ivec2(pc.w, pc.h);
                return pc.state.a[q.y * pc.w + q.x];
            }

            """.trimIndent()
        )
        append("\nvec3 color(vec4 c) {\n")
        fields.forEachIndexed { i, f -> append("    float $f = c.${swz[i]};\n") }
        append(color.trimIndent().prependIndent("    "))
        append("\n}\n\n")
        append(
            """
            float srgbToLinear(float c) {
                return c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4);
            }

            void main() {
                vec2 view = vec2(pc.viewW, pc.viewH);
                vec2 lo = vec2(pc.tileX, pc.tileY) * view;
                vec2 size = vec2(pc.tileW, pc.tileH) * view;
                vec2 fc = gl_FragCoord.xy - lo;
                if (fc.x < 0.0 || fc.y < 0.0 || fc.x >= size.x || fc.y >= size.y) discard; // another tile's
                float scale = min(size.x / float(pc.w), size.y / float(pc.h));
                vec2 origin = 0.5 * (size - scale * vec2(pc.w, pc.h));
                vec2 g = (fc - origin) / scale;
                if (g.x < 0.0 || g.y < 0.0 || g.x >= float(pc.w) || g.y >= float(pc.h)) {
                    outColor = vec4(0.0, 0.0, 0.0, 1.0);
                    return;
                }
                // bilinear between cell centres, wrapping like the simulation
                vec2 f = g - 0.5;
                ivec2 i0 = ivec2(floor(f));
                vec2 t = f - vec2(i0);
                vec4 c = mix(mix(cell(i0), cell(i0 + ivec2(1, 0)), t.x),
                             mix(cell(i0 + ivec2(0, 1)), cell(i0 + ivec2(1, 1)), t.x), t.y);
                vec3 rgb = color(c);
                // the swapchain encodes sRGB itself, so decode what the ramp means as display values
                outColor = vec4(srgbToLinear(rgb.r), srgbToLinear(rgb.g), srgbToLinear(rgb.b), 1.0);
            }
            """.trimIndent()
        )
        append("\n")
    }

    private fun glsl(v: Double): String {
        val s = v.toString()
        return if ('.' in s || 'E' in s || 'e' in s) s else "$s.0"
    }
}

/**
 * What [ReactionDiffusionGpu.requestSnapshot] read: every field of every cell, and the step count it
 * belongs to.
 */
class RdSnapshot(
    /** The rule that produced it. */
    val rule: RdRule,
    /** Grid width in cells. */
    val width: Int,
    /** Grid height in cells. */
    val height: Int,
    /** Four floats per cell, row-major, unused fields zero. */
    val data: FloatArray,
    /** How many steps the GPU had taken when this was read. */
    val steps: Long,
) {
    /** Field [index] as a one-channel [Img], the input `morphology()` and the colormaps take. */
    fun field(index: Int = rule.primaryField): Img {
        require(index in rule.fields.indices) { "${rule.name} has no field $index" }
        return Img(width, height, 1, FloatArray(width * height) { data[it * 4 + index] })
    }

    /** The field called [name]. */
    fun field(name: String): Img = field(rule.fields.indexOf(name).also {
        require(it >= 0) { "${rule.name} has no field '$name'; it has ${rule.fields}" }
    })

    /** The magnitude of fields 0 and 1 read as one complex number, for a complex rule. */
    fun magnitude(): Img = Img(width, height, 1, FloatArray(width * height) {
        val a = data[it * 4]; val b = data[it * 4 + 1]
        sqrt(a * a + b * b)
    })

    /** `morphology()` of field [index] (the rule's primary one by default). */
    fun morphology(index: Int = rule.primaryField, level: Float? = null, minArea: Int = 4): MorphologyReport =
        field(index).morphology(level, minArea)

    override fun toString(): String = "RdSnapshot(${rule.name}, ${width}x$height, step $steps)"
}

/**
 * Runs an [RdRule] on the GPU: two state buffers, a compute shader generated from the rule, and an
 * even number of substeps per frame.
 *
 * Construct it in a box beneath a renderer, then [installInto] the renderer:
 *
 * ```
 * val rd = ReactionDiffusionGpu(RD_GRAY_SCOTT, width = 256, height = 256)
 * rd.preset("worms")
 * rd.installInto()
 * ```
 *
 * #### Live parameters
 *
 * [params] is read as each frame is recorded, so `rd.set("F", 0.03)` (or a slider made by
 * `Box.rdControls`) takes effect on the next frame with nothing rebuilt.
 *
 * #### Substeps
 *
 * [substeps] steps run every frame, as dispatches separated by barriers. With [autoSubsteps] on,
 * the count is raised while frames come in under [frameBudgetMs] apart and lowered when they
 * do not, which runs the rule as fast as the GPU allows at a steady frame rate.
 *
 * #### Stamps
 *
 * [stamp] queues a brush mark in cell coordinates; the next frame applies it on the GPU, in its
 * first substep, so nothing on the CPU has to wait for the GPU. [followPointer] stamps wherever the
 * left button is held over the renderer window.
 *
 * #### Reading it back
 *
 * [requestSnapshot] pauses stepping for a few frames, waits for the GPU to be done with both
 * buffers, reads the state and resumes; the step count it reports is the GPU's own. Inside
 * `frames { }` a box waits for it with `snapshot(rd)`. [reset] uses the same
 * pause to write a fresh starting state.
 */
class ReactionDiffusionGpu(
    /** The rule to run. */
    val rule: RdRule,
    /** Grid width in cells. */
    val width: Int = 256,
    /** Grid height in cells. */
    val height: Int = 256,
    /** The renderer to build on; by default the one this box runs beneath. */
    val renderer: Renderer = fromContext(),
    /** Seed for the starting state's randomness. */
    var randomSeed: Long = 1L,
    /** A prefix for buffer and module names, so two engines can share a renderer. */
    val name: String = "rd-" + rule.name.lowercase().replace(Regex("[^a-z0-9]+"), "-"),
) : Target, AutoCloseable {

    init {
        require(width >= 4 && height >= 4) { "a reaction-diffusion grid is at least 4x4, got ${width}x$height" }
    }

    /** The live parameter values, in [RdRule.params] order. */
    val params: DoubleArray = rule.defaults()

    /** The timestep, the rule's own unless changed. */
    @Volatile
    var dt: Double = rule.dt

    /** Steps per frame; rounded up to an even number so every frame ends in the buffer the draw reads. */
    @Volatile
    var substeps: Int = 8

    /** Raise and lower [substeps] to keep frames [frameBudgetMs] apart: as fast as the GPU allows. */
    @Volatile
    var autoSubsteps: Boolean = false

    /** The frame interval [autoSubsteps] aims under, in milliseconds. */
    @Volatile
    var frameBudgetMs: Double = 20.0

    /** The most substeps [autoSubsteps] will ask for in one frame. */
    @Volatile
    var maxSubsteps: Int = 2048

    /** False stops stepping; the draw keeps showing the state. */
    @Volatile
    var running: Boolean = true

    /** The stamp radius in cells, used by [followPointer] and by [stamp] when no radius is given. */
    @Volatile
    var brushRadius: Double = 6.0

    private val cellBytes = width.toLong() * height * 16L

    /** The buffer every frame starts from and ends in; the draw reads it. */
    val stateA: FrameBufferGroup = defaultBuffer(name = "${name}StateA") { size = cellBytes }.toBuffer(renderer)

    /** The buffer odd substeps write. */
    val stateB: FrameBufferGroup = defaultBuffer(name = "${name}StateB") { size = cellBytes }.toBuffer(renderer)

    /** One `uint`: every dispatch adds one, so it counts the steps the GPU has actually taken. */
    val counter: FrameBufferGroup = defaultBuffer(name = "${name}Counter") { size = 16L }.toBuffer(renderer)

    /** The generated step shader. */
    val computeSource: String = rule.computeShader()

    /** The generated draw shader. */
    val fragmentSource: String = rule.fragmentShader()

    private val stepModule: ComputeModulePointer = ComputeModule(
        parameters(renderer) { this.name = "${this@ReactionDiffusionGpu.name}-step"; compute = computeSource }
    ).pointer()

    private class Stamp(val x: Float, val y: Float, val radius: Float)

    private val stamps = ConcurrentLinkedQueue<Stamp>()

    private sealed interface HostOp
    private class Upload(val data: FloatArray) : HostOp
    private class Read(val result: CompletableFuture<RdSnapshot>) : HostOp
    private class Edit(val op: BufferCanvas.() -> Unit) : HostOp

    private val hostOps = ConcurrentLinkedQueue<HostOp>()
    private var idleFrames = 0
    private var lastFrameNanos = 0L

    /** The frame interval [autoSubsteps] last measured, in milliseconds. */
    @Volatile
    var lastFrameMs: Double = 0.0
        private set

    /** How many frames have recorded steps. */
    @Volatile
    var framesStepped: Long = 0L
        private set

    init {
        val start = startingState()
        stateA.mapAndWrite { put(0, start, 0, start.size) }
        stateB.mapAndWrite { put(0, start, 0, start.size) }
        counter.mapAndWrite_ints { put(0, 0) }
        stepModule.current.meshes["$name-steps"] = computeTask { inside, cmd, push -> record(inside, cmd, push) }
        ownGpuResources(renderer, "rd:$name", this)
    }

    /** The index of parameter [param], failing with the list of names if there is none. */
    fun indexOf(param: String): Int = rule.params.indexOfFirst { it.name == param }.also {
        require(it >= 0) { "${rule.name} has no parameter '$param'; it has ${rule.params.map { p -> p.name }}" }
    }

    /** Sets parameter [param]; the next frame uses it. */
    fun set(param: String, value: Double) {
        params[indexOf(param)] = value
    }

    /** The current value of parameter [param]. */
    operator fun get(param: String): Double = params[indexOf(param)]

    /** Applies the named preset's values; parameters it does not name keep theirs. */
    fun preset(presetName: String) {
        val values = rule.presets[presetName]
            ?: throw IllegalArgumentException("${rule.name} has no preset '$presetName'; it has ${rule.presets.keys}")
        for ((k, v) in values) set(k, v)
    }

    /**
     * Queues a stamp at cell `(x, y)`; the next frame applies it on the GPU. Cell coordinates run
     * from the top-left corner, `0..width` across and `0..height` down.
     */
    fun stamp(x: Double, y: Double, radius: Double = brushRadius) {
        stamps += Stamp(x.toFloat(), y.toFloat(), radius.toFloat())
    }

    /**
     * Stamps wherever the left button is held over [renderer]'s window, with [brushRadius], until
     * the box runs again. Returns the [WindowPointer], whose position is readable for other uses.
     */
    fun followPointer(): WindowPointer = WindowPointer(renderer.window, "$name-pointer") { p ->
        if (p.down && p.inside) {
            val cell = windowToCell(p.x.toDouble(), p.y.toDouble(), p.width.toDouble(), p.height.toDouble())
            if (cell != null) stamp(cell.first, cell.second)
        }
    }

    /**
     * The part of the window the draw fills, as fractions `x, y, w, h` from the top-left corner.
     * The whole window unless [installInto] was given a tile; read every frame.
     */
    @Volatile
    var tile: DoubleArray = doubleArrayOf(0.0, 0.0, 1.0, 1.0)

    /**
     * Converts a position in a view of size `viewW x viewH` into cell coordinates, through the same
     * [tile] and letterboxing the draw uses; null outside the grid.
     */
    fun windowToCell(x: Double, y: Double, viewW: Double, viewH: Double): Pair<Double, Double>? {
        val t = tile
        val tw = t[2] * viewW
        val th = t[3] * viewH
        val scale = min(tw / width, th / height)
        val ox = t[0] * viewW + 0.5 * (tw - scale * width)
        val oy = t[1] * viewH + 0.5 * (th - scale * height)
        val cx = (x - ox) / scale
        val cy = (y - oy) / scale
        return if (cx < 0 || cy < 0 || cx >= width || cy >= height) null else cx to cy
    }

    /** Writes a fresh starting state (with a new [seed] if given), pausing for the GPU to finish first. */
    fun reset(seed: Long = randomSeed) {
        randomSeed = seed
        hostOps += Upload(startingState())
    }

    /**
     * Edits the live state with a [BufferCanvas] over the engine's own buffer: four floats per cell,
     * field `i` in channel `i`, wrapping like the grid. The edit is queued; the next frame pauses
     * stepping until the GPU is done with both buffers, runs [op] on a canvas over the mapped
     * memory the shader reads, copies the result into the other half, and steps on from it. Brush
     * values are per field, as in `edit { paint(x, y, radius = 5.0, value = floatArrayOf(0.5f, 0.25f)) }`.
     */
    fun edit(op: BufferCanvas.() -> Unit) {
        hostOps += Edit(op)
    }

    /** Writes [data], four floats per cell, as the state, pausing for the GPU to finish first. */
    fun upload(data: FloatArray) {
        require(data.size == width * height * 4) { "upload needs ${width * height * 4} floats, got ${data.size}" }
        hostOps += Upload(data.copyOf())
    }

    /**
     * Asks for the whole state. The renderer pauses stepping for a few frames, until the GPU is done
     * with both buffers, reads them and completes the future; nothing here blocks. In a box, wait
     * for it inside `frames { }` with [Frames.snapshot], which lets the frames it needs go by.
     */
    fun requestSnapshot(): CompletableFuture<RdSnapshot> {
        val f = CompletableFuture<RdSnapshot>()
        hostOps += Read(f)
        return f
    }

    /**
     * Reads the state as it is in memory, without pausing anything. Exact only when the caller
     * knows the GPU is idle, as a test that drives the renderer itself and waits on its fences does.
     */
    fun readUnsynchronized(): RdSnapshot {
        val out = FloatArray(width * height * 4)
        stateA.mapAndRead { get(0, out, 0, out.size) }
        return RdSnapshot(rule, width, height, out, readCounter())
    }

    /** How many steps the GPU has taken, as of the last finished frame. */
    fun stepsTaken(): Long = readCounter()

    private fun readCounter(): Long {
        var n = 0
        counter.mapAndRead_ints { n = get(0) }
        return n.toLong() and 0xffffffffL
    }

    /** The starting state, four floats per cell: [RdRule.startingState] at this size and [randomSeed]. */
    fun startingState(): FloatArray = rule.startingState(width, height, randomSeed)

    /**
     * Registers the stepping, and by default a draw that fills the window (or the [tile] given as
     * window fractions `x, y, w, h`), letterboxed. Returns the draw module, or null with
     * `withDraw = false`.
     */
    fun installInto(
        renderTarget: RenderTarget = renderer.renderList,
        withDraw: Boolean = true,
        tile: DoubleArray? = null,
    ): ModulePointer? {
        if (tile != null) {
            require(tile.size == 4) { "a tile is x, y, w, h" }
            this.tile = tile
        }
        check(!closed) { "$name was closed (its box ran again); make a new engine" }
        renderer.computeList.others["$name-simulation"] = this
        if (!withDraw) return null
        val draw = Module(
            parameters(renderer) {
                this.name = "${this@ReactionDiffusionGpu.name}-draw"
                primitiveType = triangles
                depthTest = false
                vertex = FULLSCREEN_VERTEX
                fragment = fragmentSource
            }
        ).pointer()
        draw.current.meshes["$name-quad"] = fullscreenTriangle(draw).apply {
            push.bind("state") { stateA }
            push.bind("w") { width }
            push.bind("h") { height }
            push.bind("viewW") { renderer.window.width.toFloat() }
            push.bind("viewH") { renderer.window.height.toFloat() }
            push.bind("tileX") { this@ReactionDiffusionGpu.tile[0].toFloat() }
            push.bind("tileY") { this@ReactionDiffusionGpu.tile[1].toFloat() }
            push.bind("tileW") { this@ReactionDiffusionGpu.tile[2].toFloat() }
            push.bind("tileH") { this@ReactionDiffusionGpu.tile[3].toFloat() }
        }
        renderTarget += "$name-draw" to draw
        draws += renderTarget to draw
        return draw
    }

    private val draws = ArrayList<Pair<RenderTarget, ModulePointer>>()

    /**
     * Takes the stepping (and the draw, if it was installed into [renderTarget]) back out. Only this
     * engine's own registrations: a newer engine installed under the same name stays.
     */
    fun removeFrom(renderTarget: RenderTarget = renderer.renderList) {
        renderer.computeList.others.remove("$name-simulation", this)
        draws.filter { it.first === renderTarget }.forEach { (t, d) -> t.modules.remove("$name-draw", d) }
    }

    @Volatile
    private var closed = false

    /** True once [close] has released this engine's GPU resources. */
    val isClosed: Boolean get() = closed

    /**
     * Takes this engine out of the renderer and releases its buffers and pipelines, through the
     * renderer's retirement queue, so a frame still in flight finds them valid.
     *
     * Every engine is owned under the key `rd:<name>` on its renderer ([ownGpuResources]): building
     * another engine with the same [name] closes this one, as do deleting the box that built it and
     * disposing the renderer. A plain re-run or stop does not, so one kept in `once.x { }` survives
     * re-runs. Removal checks identity, so a newer engine registered under the same [name] by the
     * run that replaced this one is left alone.
     */
    override fun close() {
        if (closed) return
        closed = true
        hostOps.clear()
        removeFrom()
        for ((t, d) in draws) {
            t.modules.remove("$name-draw", d)
            d.current.cleanup()
        }
        draws.clear()
        stepModule.current.cleanup()
        for (g in [stateA, stateB, counter]) g.buffers.forEach { it.cleanup() }
    }

    override fun render(command: CommandBuffer, index: Int) {
        if (closed) return
        stepModule.render(command, Rectanglef(0f, 0f, 0f, 0f))
    }

    private fun record(inside: ComputeModule, cmd: CommandBuffer, push: java.nio.ByteBuffer) {
        val now = System.nanoTime()
        if (lastFrameNanos != 0L) lastFrameMs = (now - lastFrameNanos) / 1e6
        lastFrameNanos = now

        // Host work waits until the frames that might still be using the buffers are done.
        if (hostOps.isNotEmpty()) {
            idleFrames++
            if (idleFrames <= renderer.numImages + 2) return
            idleFrames = 0
            while (true) {
                when (val op = hostOps.poll() ?: break) {
                    is Upload -> {
                        stateA.mapAndWrite { put(0, op.data, 0, op.data.size) }
                        stateB.mapAndWrite { put(0, op.data, 0, op.data.size) }
                    }
                    is Read -> op.result.complete(readUnsynchronized())
                    is Edit -> {
                        val copy = FloatArray(width * height * 4)
                        stateA.mapAndWrite {
                            bufferCanvas(this, width = width, channels = 4, height = height, wrapX = true, wrapY = true).(op.op)()
                            get(0, copy, 0, copy.size)
                        }
                        stateB.mapAndWrite { put(0, copy, 0, copy.size) }
                    }
                }
            }
        }
        if (!running) return

        if (autoSubsteps && lastFrameMs > 0.0) {
            substeps = if (lastFrameMs < frameBudgetMs) substeps + maxOf(2, substeps / 8)
            else if (lastFrameMs > frameBudgetMs * 1.15) substeps - substeps / 6
            else substeps
        }
        val pairs = ((substeps.coerceIn(2, maxOf(2, maxSubsteps)) + 1) / 2)
        val n = pairs * 2

        val stamp = stamps.poll()
        val a = stateA.getGPUAddress(cmd)
        val b = stateB.getGPUAddress(cmd)
        val c = counter.getGPUAddress(cmd)
        val gx = (width + 15) / 16
        val gy = (height + 15) / 16
        val buffer = push
        buffer.order(ByteOrder.LITTLE_ENDIAN)

        fullBarrier(cmd)
        for (s in 0 until n) {
            buffer.clear()
            val (src, dst) = if (s % 2 == 0) a to b else b to a
            buffer.putLong(src).putLong(dst).putLong(c)
            buffer.putInt(width).putInt(height)
            val mode = if (s == 0 && stamp != null) (if (rule.stampKind == RdStampKind.VORTEX) 2 else 1) else 0
            buffer.putInt(mode).putInt(if (s == 0) 1 else 0)
            buffer.putFloat(dt.toFloat())
            buffer.putFloat(stamp?.x ?: 0f).putFloat(stamp?.y ?: 0f).putFloat(stamp?.radius ?: 0f)
            for (i in 0 until 4) buffer.putFloat(if (i < rule.stamp.size) rule.stamp[i].toFloat() else 0f)
            for (i in 0 until MAX_PARAMS) buffer.putFloat(if (i < params.size) params[i].toFloat() else 0f)
            buffer.flip()
            VK10.vkCmdPushConstants(cmd.vkCommandBuffer, inside.pipelineLayout, VK10.VK_SHADER_STAGE_COMPUTE_BIT, 0, buffer)
            VK10.vkCmdDispatch(cmd.vkCommandBuffer, gx, gy, 1)
            fullBarrier(cmd)
        }
        framesStepped++
    }

    companion object {
        /** The most parameters a rule can have: they travel as push constants. */
        const val MAX_PARAMS = 10

        /** Bytes of push constants the step shader declares. */
        const val PUSH_BYTES = 24 + 16 + 16 + 16 + MAX_PARAMS * 4

        /** One triangle that covers the window, positions from the vertex index. */
        val FULLSCREEN_VERTEX: String = """
            #version 450
            void main() {
                vec2 p = gl_VertexIndex == 0 ? vec2(-1.0, -1.0) : (gl_VertexIndex == 1 ? vec2(3.0, -1.0) : vec2(-1.0, 3.0));
                gl_Position = vec4(p, 0.0, 1.0);
            }
        """.trimIndent()

        /**
         * Everything before against everything after. Between substeps that is compute against
         * compute; at the start of a frame it also orders this frame's writes after the previous
         * frame's draw read the same buffer.
         */
        internal fun fullBarrier(cmd: CommandBuffer) {
            MemoryStack.stackPush().use { stack ->
                val m = VkMemoryBarrier2.calloc(1, stack)
                m[0].sType(VK_STRUCTURE_TYPE_MEMORY_BARRIER_2)
                    .srcStageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT)
                    .srcAccessMask(VK_ACCESS_2_MEMORY_WRITE_BIT)
                    .dstStageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT)
                    .dstAccessMask(VK_ACCESS_2_MEMORY_READ_BIT or VK_ACCESS_2_MEMORY_WRITE_BIT)
                val dep = VkDependencyInfo.calloc(stack).sType(VK_STRUCTURE_TYPE_DEPENDENCY_INFO).pMemoryBarriers(m)
                vkCmdPipelineBarrier2(cmd.vkCommandBuffer, dep)
            }
        }
    }
}

/**
 * Packs a CPU [GrayScottState] as the four-floats-per-cell layout [ReactionDiffusionGpu.upload]
 * takes, `u` then `v`, for running the same seed on both.
 */
fun GrayScottState.toRdState(): FloatArray {
    val out = FloatArray(width * height * 4)
    for (i in 0 until width * height) {
        out[i * 4] = u.data[i]
        out[i * 4 + 1] = v.data[i]
    }
    return out
}

/** Applies a CPU [GrayScottParams] to an engine running [RD_GRAY_SCOTT]. */
fun ReactionDiffusionGpu.apply(p: GrayScottParams) {
    set("F", p.feed); set("k", p.kill); set("Du", p.du); set("Dv", p.dv); dt = p.dt
}

/** Gray–Scott, `U + 2V -> 3V`, `V -> P`: the same equations, Laplacian, clamp and step as `GrayScottState.step`. */
val RD_GRAY_SCOTT: RdRule = RdRule(
    name = "Gray-Scott",
    fields = ["u", "v"],
    rates = ["Du * lap_u - u * v * v + F * (1.0 - u)", "Dv * lap_v + u * v * v - (F + k) * v"],
    params = [
        RdParam("F", 0.037, 0.01, 0.08, "feed: the rate fresh u arrives"),
        RdParam("k", 0.060, 0.045, 0.07, "kill: the extra rate v is removed"),
        RdParam("Du", 0.16, 0.05, 0.25, "diffusion of u"),
        RdParam("Dv", 0.08, 0.02, 0.2, "diffusion of v"),
    ],
    dt = 1.0,
    stencil = RdStencil.FIELD,
    clamp = [0.0..1.0, 0.0..1.0],
    presets = mapOf(
        "spots" to mapOf("F" to 0.030, "k" to 0.062),
        "worms" to mapOf("F" to 0.037, "k" to 0.060),
        "maze" to mapOf("F" to 0.029, "k" to 0.057),
        "mitosis" to mapOf("F" to 0.0367, "k" to 0.0649),
        "holes" to mapOf("F" to 0.039, "k" to 0.058),
    ),
    background = [1.0, 0.0],
    stamp = [0.5, 0.25],
    color = "return ramp(v / 0.45);",
    primaryField = 1,
    credit = "Gray and Scott 1984; Pearson 1993",
)

/**
 * The Brusselator, `du = a - (b + 1) u + u²v`, `dv = b u - u²v`, plus diffusion. With `Dv/Du` large
 * enough a Turing instability sets in for `b > (1 + a sqrt(Du/Dv))²`, below the Hopf line `b = 1 + a²`.
 */
val RD_BRUSSELATOR: RdRule = RdRule(
    name = "Brusselator",
    fields = ["u", "v"],
    rates = ["Du * lap_u + a - (b + 1.0) * u + u * u * v", "Dv * lap_v + b * u - u * u * v"],
    params = [
        RdParam("a", 3.0, 1.0, 5.0, "the supply of u; the steady state is u = a, v = b/a"),
        RdParam("b", 9.0, 3.0, 14.0, "past (1 + a sqrt(Du/Dv))² it patterns; past 1 + a² it oscillates"),
        RdParam("Du", 5.0, 1.0, 10.0, "diffusion of the activator u"),
        RdParam("Dv", 40.0, 10.0, 48.0, "diffusion of the inhibitor v"),
    ],
    dt = 0.005,
    clamp = [0.0..50.0, 0.0..50.0],
    presets = mapOf(
        "spots" to mapOf("a" to 3.0, "b" to 9.0, "Du" to 5.0, "Dv" to 40.0),
        "stripes" to mapOf("a" to 3.0, "b" to 4.6, "Du" to 5.0, "Dv" to 40.0),
    ),
    background = [3.0, 3.0],
    stamp = [4.0, 2.0],
    seed = { _, _, _, _, rng -> doubleArrayOf(3.0 + 0.3 * (rng.nextDouble() - 0.5), 3.0 + 0.3 * (rng.nextDouble() - 0.5)) },
    color = "return ramp((u - 0.5) / 7.0);",
    primaryField = 0,
    credit = "Prigogine and Lefever 1968",
)

/**
 * Barkley's excitable medium, a fast `u` and a slow recovery `v`: `du = u(1 - u)(u - (v + b)/a)/ε`,
 * `dv = u - v`. A broken wave front curls into a spiral that keeps turning.
 */
val RD_BARKLEY: RdRule = RdRule(
    name = "Barkley",
    fields = ["u", "v"],
    rates = ["D * lap_u + u * (1.0 - u) * (u - (v + b) / a) / eps", "u - v"],
    params = [
        RdParam("a", 0.75, 0.3, 1.0, "excitability: larger a, faster and wider waves"),
        RdParam("b", 0.02, 0.0, 0.1, "the threshold offset"),
        RdParam("eps", 0.02, 0.01, 0.08, "time-scale ratio of fast to slow"),
        RdParam("D", 4.0, 0.5, 6.0, "diffusion of u, in cells² per unit time"),
    ],
    dt = 0.008,
    clamp = [-0.1..1.1, -0.1..1.1],
    presets = mapOf(
        "spiral" to mapOf("a" to 0.75, "b" to 0.02, "eps" to 0.02),
    ),
    background = [0.0, 0.0],
    stamp = [1.0, 0.0],
    // the classic start: an excited half-plane beside a refractory one, which breaks into two spirals
    seed = { x, y, w, h, _ ->
        val u = if (y < h / 2) 1.0 else 0.0
        val v = if (x < w / 2) 0.5 else 0.0
        doubleArrayOf(u, v)
    },
    color = "return mix(vec3(0.02, 0.03, 0.08), vec3(0.1, 0.55, 0.95), clamp(v * 1.6, 0.0, 1.0)) + vec3(1.0, 0.85, 0.5) * clamp(u, 0.0, 1.0);",
    primaryField = 0,
    credit = "Barkley 1991",
)

/**
 * Schnakenberg's activator–substrate model, `du = γ(a - u + u²v)`, `dv = γ(b - u²v)`, plus
 * diffusion with `Dv` well above `Du`: hexagonal spots.
 *
 * `g = 0.6` and `dt = 0.006` put the fastest Turing mode at a growth of 0.0013 per step (wavelength
 * about 18 cells), so a 32-steps-a-frame [rdGallery] tile has patterned by frame 200. At the earlier
 * `g = 0.3`, `dt = 0.005` it was 0.0005 per step and the tile looked uniform past frame 300.
 */
val RD_SCHNAKENBERG: RdRule = RdRule(
    name = "Schnakenberg",
    fields = ["u", "v"],
    rates = ["Du * lap_u + g * (a - u + u * u * v)", "Dv * lap_v + g * (b - u * u * v)"],
    params = [
        RdParam("a", 0.1, 0.0, 0.4, "production of the activator u"),
        RdParam("b", 0.9, 0.5, 1.6, "production of the substrate v"),
        RdParam("g", 0.6, 0.05, 1.0, "reaction speed; the wavelength goes as 1/sqrt(g)"),
        RdParam("Du", 1.0, 0.2, 2.0, "diffusion of u"),
        RdParam("Dv", 30.0, 8.0, 40.0, "diffusion of v"),
    ],
    dt = 0.006,
    clamp = [0.0..20.0, 0.0..20.0],
    presets = mapOf(
        "spots" to mapOf("a" to 0.1, "b" to 0.9, "g" to 0.6),
        "fine" to mapOf("g" to 0.95),
    ),
    background = [1.0, 0.9],
    stamp = [2.0, 0.5],
    seed = { _, _, _, _, rng -> doubleArrayOf(1.0 + 0.1 * (rng.nextDouble() - 0.5), 0.9 + 0.1 * (rng.nextDouble() - 0.5)) },
    color = "return ramp((u - 0.2) / 2.6);",
    primaryField = 0,
    credit = "Schnakenberg 1979",
)

/**
 * Gierer–Meinhardt activator–inhibitor, `da = ρ(a²/h - a) + σ`, `dh = ρ(a² - h)`, with a fast
 * inhibitor: the same scheme `turingPattern` runs on the CPU.
 *
 * `rho = 0.15` puts the fastest Turing mode at a growth of 0.0013 per step (wavelength about 23
 * cells), so a 32-steps-a-frame [rdGallery] tile has patterned by frame 200. At the earlier
 * `rho = 0.05` it was 0.0004 per step and the tile looked uniform past frame 300.
 */
val RD_GIERER_MEINHARDT: RdRule = RdRule(
    name = "Gierer-Meinhardt",
    fields = ["a", "h"],
    rates = ["Da * lap_a + rho * (a * a / max(h, 1e-4) - a) + sigma", "Dh * lap_h + rho * (a * a - h)"],
    params = [
        RdParam("Da", 0.5, 0.1, 1.0, "diffusion of the activator"),
        RdParam("Dh", 10.0, 2.0, 12.0, "diffusion of the inhibitor"),
        RdParam("rho", 0.15, 0.01, 0.4, "reaction rate; the wavelength goes as sqrt(D/rho)"),
        RdParam("sigma", 0.001, 0.0, 0.02, "basal activator production"),
    ],
    dt = 0.02,
    clamp = [0.0..20.0, 1e-4..200.0],
    presets = mapOf(
        "spots" to mapOf("sigma" to 0.001, "rho" to 0.15),
    ),
    background = [1.0, 1.0],
    stamp = [3.0, 1.0],
    seed = { _, _, _, _, rng -> doubleArrayOf(1.0 + 0.05 * (rng.nextDouble() - 0.5), 1.0) },
    color = "return ramp(a / 4.0);",
    primaryField = 0,
    credit = "Gierer and Meinhardt 1972",
)

/**
 * FitzHugh–Nagumo in its pattern-forming form, `du = u - u³ - v`, `dv = ε(u - a1 v - a0)`, with a
 * fast-diffusing `v`: labyrinths.
 */
val RD_FITZHUGH_NAGUMO: RdRule = RdRule(
    name = "FitzHugh-Nagumo",
    fields = ["u", "v"],
    rates = ["Du * lap_u + u - u * u * u - v", "Dv * lap_v + eps * (u - a1 * v - a0)"],
    params = [
        RdParam("a0", -0.1, -0.3, 0.3, "offset; its sign picks spots of one phase or the other"),
        RdParam("a1", 2.0, 0.5, 4.0, "inhibitor self-decay"),
        RdParam("eps", 0.05, 0.005, 0.2, "slowness of the inhibitor"),
        RdParam("Du", 1.0, 0.2, 2.0, "diffusion of u"),
        RdParam("Dv", 12.0, 2.0, 20.0, "diffusion of v"),
    ],
    dt = 0.02,
    clamp = [-2.0..2.0, -2.0..2.0],
    presets = mapOf(
        "labyrinth" to mapOf("a0" to 0.0),
        "spots" to mapOf("a0" to -0.1),
    ),
    background = [0.0, 0.0],
    stamp = [1.0, 0.0],
    seed = { _, _, _, _, rng -> doubleArrayOf(0.2 * (rng.nextDouble() - 0.5), 0.2 * (rng.nextDouble() - 0.5)) },
    color = "return ramp(0.5 + 0.5 * u);",
    primaryField = 0,
    credit = "FitzHugh 1961; Nagumo 1962",
)

/**
 * The complex Ginzburg–Landau equation, `dA = A + (1 + iα)∇²A - (1 + iβ)|A|²A`, with `A = x + iy`
 * in fields 0 and 1. Its defects are vortices; a stamp writes one. Drawn as phase (hue) by
 * magnitude (brightness).
 */
val RD_GINZBURG_LANDAU: RdRule = RdRule(
    name = "Ginzburg-Landau",
    fields = ["x", "y"],
    rates = [
        "D * (lap_x - alpha * lap_y) + x - (x * x + y * y) * (x - beta * y)",
        "D * (lap_y + alpha * lap_x) + y - (x * x + y * y) * (y + beta * x)",
    ],
    params = [
        RdParam("alpha", 0.0, -2.0, 2.0, "linear dispersion"),
        RdParam("beta", 1.0, -2.0, 2.0, "nonlinear frequency shift; 1 + alpha beta < 0 is Benjamin-Feir unstable"),
        RdParam("D", 2.0, 0.5, 4.0, "diffusion, in cells² per unit time"),
    ],
    dt = 0.05,
    presets = mapOf(
        "spirals" to mapOf("alpha" to 0.0, "beta" to 1.0),
    ),
    background = [0.0, 0.0],
    stamp = [0.0, 0.0],
    stampKind = RdStampKind.VORTEX,
    seed = { _, _, _, _, rng -> doubleArrayOf(0.05 * (rng.nextDouble() - 0.5), 0.05 * (rng.nextDouble() - 0.5)) },
    color = "float m = sqrt(x * x + y * y);\nreturn hue(atan(y, x) / 6.2831853 + 0.5) * clamp(m, 0.0, 1.0);",
    primaryField = 0,
    credit = "Aranson and Kramer 2002",
)

/**
 * Waits, a frame at a time, for [ReactionDiffusionGpu.requestSnapshot] and returns it. Fails after
 * [timeoutMs] if the engine is not installed or the renderer is not running.
 */
suspend fun Frames.snapshot(rd: ReactionDiffusionGpu, timeoutMs: Long = 10_000): RdSnapshot {
    val f = rd.requestSnapshot()
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!f.isDone) {
        check(System.currentTimeMillis() < deadline) {
            "${rd.rule.name}: no frame reached this engine within $timeoutMs ms. Is it installed (installInto) " +
                "and is the renderer running? Frames stepped so far: ${rd.framesStepped}"
        }
        frame()
    }
    return f.get()
}

/** Every rule in the catalogue, by name. */
val RD_RULES: Map<String, RdRule> = [
    RD_GRAY_SCOTT, RD_BRUSSELATOR, RD_BARKLEY, RD_SCHNAKENBERG, RD_GIERER_MEINHARDT, RD_FITZHUGH_NAGUMO, RD_GINZBURG_LANDAU,
].associateBy { it.name }

/** A vortex of charge [charge] at `(cx, cy)` with core [radius], for seeding a complex rule from the CPU. */
fun rdVortex(x: Int, y: Int, cx: Double, cy: Double, radius: Double, charge: Int = 1): DoubleArray {
    val dx = x + 0.5 - cx
    val dy = y + 0.5 - cy
    val r = sqrt(dx * dx + dy * dy)
    val th = charge * atan2(dy, dx)
    val m = tanh(r / radius)
    return doubleArrayOf(m * cos(th), m * sin(th))
}

/**
 * Shows a slider for every parameter of [rd]'s rule and a button per preset, in [channel]. The
 * sliders start from the engine's current values and write straight into it.
 */
fun Box.rdControls(rd: ReactionDiffusionGpu, channel: String = "controls") {
    controlGroup(channel, restoreValues = false) {
        for ((i, p) in rd.rule.params.withIndex()) {
            val span = p.max - p.min
            slider(
                p.name, p.min, p.max, step = span / 1000.0, initialValue = rd.params[i],
                hoverText = p.help.ifBlank { null },
            ) { rd.params[i] = it }
        }
        slider("steps per frame", 2.0, 512.0, step = 2.0, initialValue = rd.substeps.toDouble()) {
            rd.autoSubsteps = false
            rd.substeps = it.toInt()
        }
        checkbox("as fast as possible", rd.autoSubsteps) { rd.autoSubsteps = it }
        for (preset in rd.rule.presets.keys) button(preset) { down -> if (down) rd.preset(preset) }
        button("reset") { down -> if (down) rd.reset() }
    }
}

/**
 * One engine per rule, tiled into the renderer's window in a grid of [columns], each with its own
 * stamp under the pointer. A live gallery of the catalogue.
 */
fun rdGallery(
    rules: List<RdRule> = RD_RULES.values.toList(),
    width: Int = 192,
    height: Int = 192,
    columns: Int = 4,
    substeps: Int = 32,
    renderer: Renderer = fromContext(),
): List<ReactionDiffusionGpu> {
    require(rules.isNotEmpty()) { "a gallery needs at least one rule" }
    val rows = (rules.size + columns - 1) / columns
    return rules.mapIndexed { i, rule ->
        ReactionDiffusionGpu(rule, width, height, renderer, name = "rd-gallery-$i").also { rd ->
            rd.substeps = substeps
            rd.installInto(tile = doubleArrayOf((i % columns).toDouble() / columns, (i / columns).toDouble() / rows, 1.0 / columns, 1.0 / rows))
            rd.followPointer()
        }
    }
}

/** One sample of [rdSearch]: the parameters it tried, what `morphology()` measured, and the field. */
class RdSearchResult(
    /** Every parameter's value for this sample. */
    val params: Map<String, Double>,
    /** The primary field's morphology after the run. */
    val report: MorphologyReport,
    /** Higher is more patterned; zero for a blank, saturated or exploded field. */
    val score: Double,
    /** The primary field at the end of the run. */
    val field: Img,
) {
    override fun toString(): String =
        params.entries.joinToString(", ") { "${it.key} = ${"%.4f".format(it.value)}" } + " -> score ${"%.2f".format(score)}: $report"
}

/**
 * How patterned a `morphology()` reading is: zero for a field that is blank, all one phase, or one
 * blob that covers nearly everything, rising with how evenly the field is split into features.
 * The score [rdSearch] ranks by.
 */
fun rdPatternScore(report: MorphologyReport, field: Img): Double {
    if (field.data.any { !it.isFinite() }) return 0.0
    if (field.max() - field.min() < 1e-3) return 0.0
    val c = report.coverage
    if (c < 0.02 || c > 0.98) return 0.0
    val balance = 4.0 * c * (1.0 - c)
    val features = min(1.0, report.blobCount / 8.0)
    return balance * (0.5 + 0.5 * features)
}

/**
 * Random parameter search on a running engine: for each of [samples], draws every parameter named
 * in [vary] uniformly from its range (the rest keep their values), restarts from the starting
 * state, lets the GPU take [steps] steps, reads the result back and scores it with
 * [rdPatternScore]. Returns every sample, best first, and leaves the engine on the best.
 *
 * It waits for the GPU frame by frame, so call it inside `frames { }`, which keeps the renderer
 * running while it waits: a second or so per sample at the default size.
 */
suspend fun Frames.rdSearch(
    rd: ReactionDiffusionGpu,
    samples: Int = 16,
    steps: Int = 4000,
    vary: List<String> = rd.rule.params.map { it.name },
    seed: Long = 1L,
    onSample: (Int, RdSearchResult) -> Unit = { _, _ -> },
): List<RdSearchResult> {
    require(samples >= 1) { "at least one sample" }
    val rng = Random(seed)
    val indices = vary.map { rd.indexOf(it) }
    val wasAuto = rd.autoSubsteps
    rd.autoSubsteps = true
    val results = ArrayList<RdSearchResult>()
    try {
        repeat(samples) { n ->
            for (i in indices) {
                val p = rd.rule.params[i]
                rd.params[i] = p.min + rng.nextDouble() * (p.max - p.min)
            }
            rd.reset()
            // the reset is applied after a few idle frames; a snapshot after it sees the new start
            val start = snapshot(rd).steps
            val deadline = System.currentTimeMillis() + 120_000
            while (rd.stepsTaken() - start < steps && System.currentTimeMillis() < deadline) frame()
            val s = snapshot(rd)
            val field = s.field()
            val report = field.morphology()
            val result = RdSearchResult(
                rd.rule.params.mapIndexed { i, p -> p.name to rd.params[i] }.toMap(),
                report, rdPatternScore(report, field), field,
            )
            results += result
            onSample(n, result)
        }
    } finally {
        rd.autoSubsteps = wasAuto
    }
    results.sortByDescending { it.score }
    results.firstOrNull()?.let { best ->
        for ((k, v) in best.params) rd.set(k, v)
        rd.reset()
    }
    return results
}

/**
 * Takes every reaction–diffusion engine back out of [renderer]: the stepping and the draws of
 * every name starting `rd-`. A box that builds engines calls it first, so running it again, or
 * running a different one, replaces what was there instead of drawing over it.
 */
fun rdClear(renderer: Renderer = fromContext()) {
    renderer.computeList.others.keys.filter { it.startsWith("rd-") }.forEach { renderer.computeList.others.remove(it) }
    renderer.renderList.modules.keys.filter { it.startsWith("rd-") }.forEach { renderer.renderList.modules.remove(it) }
}

/**
 * The CPU reference for any [RdRule]: the same explicit-Euler step the GPU engine takes, cell for
 * cell, in single precision, from the same declaration.
 *
 * The rule's rate expressions are GLSL, and this reads them: [compileRdExpression] parses the
 * subset the catalogue uses (numbers, `+ - * /`, unary minus, parentheses, field names, `lap_`
 * names, parameter names, and the functions `min max abs sqrt exp log pow tanh sin cos atan clamp
 * mix`) into a tree evaluated in `Float`. The Laplacian ([RdStencil]), the torus, the clamps, the
 * stamp and the zeroing of a blown-up cell follow the generated shader line by line, so a rule
 * added to the catalogue is checked against the CPU with no second implementation to write. A
 * rate using GLSL beyond that subset fails here by name, at construction.
 *
 * The state has the engine's layout, four floats per cell, so [ReactionDiffusionGpu.upload] and
 * [ReactionDiffusionGpu.readUnsynchronized] exchange it directly. For Gray–Scott this agrees with
 * `GrayScottState.step` to rounding (the smoke test checks both).
 */
class RdCpuStepper(
    /** The rule to run. */
    val rule: RdRule,
    /** Grid width in cells. */
    val width: Int,
    /** Grid height in cells. */
    val height: Int,
) {
    init {
        require(width >= 4 && height >= 4) { "a reaction-diffusion grid is at least 4x4, got ${width}x$height" }
    }

    /** The live parameter values, in [RdRule.params] order. */
    val params: DoubleArray = rule.defaults()

    /** The timestep, the rule's own unless changed. */
    var dt: Double = rule.dt

    /** The state, four floats per cell, row-major from the top-left. */
    var state: FloatArray = FloatArray(width * height * 4)
        private set

    private var next = FloatArray(width * height * 4)

    /** Steps taken since construction or the last [load]. */
    var steps: Long = 0L
        private set

    private val names: List<String> = rule.fields + rule.fields.map { "lap_$it" } + rule.params.map { it.name }
    private val rates: List<RdExpression> = rule.rates.mapIndexed { i, r ->
        try {
            compileRdExpression(r, names)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("${rule.name}, rate of ${rule.fields[i]}: ${e.message}", e)
        }
    }

    /** Sets parameter [param]. */
    operator fun set(param: String, value: Double) {
        val i = rule.params.indexOfFirst { it.name == param }
        require(i >= 0) { "${rule.name} has no parameter '$param'; it has ${rule.params.map { it.name }}" }
        params[i] = value
    }

    /** Replaces the state with [data], four floats per cell, and zeroes [steps]. */
    fun load(data: FloatArray): RdCpuStepper {
        require(data.size == width * height * 4) { "load needs ${width * height * 4} floats, got ${data.size}" }
        state = data.copyOf()
        steps = 0L
        return this
    }

    /** The field [index] as a one-channel [Img], as [RdSnapshot.field] reads the GPU's. */
    fun field(index: Int = rule.primaryField): Img = snapshot().field(index)

    /** The state as an [RdSnapshot], for `morphology()` and the like. */
    fun snapshot(): RdSnapshot = RdSnapshot(rule, width, height, state.copyOf(), steps)

    /**
     * Takes [n] steps. A stamp given here is applied after the first, as the engine applies a queued
     * stamp after the first substep of a frame.
     */
    fun step(n: Int = 1, stampX: Double? = null, stampY: Double? = null, stampRadius: Double = 6.0): RdCpuStepper {
        require(n >= 0) { "steps must be >= 0, got $n" }
        val vars = FloatArray(names.size)
        val nf = rule.fields.size
        val p = FloatArray(params.size) { params[it].toFloat() }
        val dtf = dt.toFloat()
        val c = FloatArray(4)
        val lap = FloatArray(4)
        val out = FloatArray(4)
        for (s in 0 until n) {
            val src = state
            val dst = next
            for (y in 0 until height) for (x in 0 until width) {
                val i = (y * width + x) * 4
                laplacian(src, x, y, c, lap)
                for (f in 0 until nf) {
                    vars[f] = c[f]
                    vars[nf + f] = lap[f]
                }
                for (k in p.indices) vars[2 * nf + k] = p[k]
                for (f in 0 until 4) out[f] = c[f]
                for (f in 0 until nf) out[f] = c[f] + dtf * rates[f].eval(vars)
                for (f in 0 until nf) {
                    val r = rule.clamp[f] ?: continue
                    out[f] = out[f].coerceIn(r.start.toFloat(), r.endInclusive.toFloat())
                }
                if (s == 0 && stampX != null && stampY != null) applyStamp(x, y, stampX.toFloat(), stampY.toFloat(), stampRadius.toFloat(), out)
                if (out.any { it.isNaN() || it.isInfinite() }) out.fill(0f)
                for (f in 0 until 4) dst[i + f] = out[f]
            }
            next = src
            state = dst
            steps++
        }
        return this
    }

    private fun at(src: FloatArray, x: Int, y: Int, f: Int): Float =
        src[(Math.floorMod(y, height) * width + Math.floorMod(x, width)) * 4 + f]

    private fun laplacian(src: FloatArray, x: Int, y: Int, c: FloatArray, lap: FloatArray) {
        for (f in 0 until 4) {
            val cc = at(src, x, y, f)
            c[f] = cc
            val edges = at(src, x + 1, y, f) + at(src, x - 1, y, f) + at(src, x, y + 1, f) + at(src, x, y - 1, f)
            lap[f] = when (rule.stencil) {
                RdStencil.FIVE_POINT -> edges - 4f * cc
                RdStencil.FIELD -> {
                    val corners = at(src, x + 1, y + 1, f) + at(src, x - 1, y + 1, f) + at(src, x + 1, y - 1, f) + at(src, x - 1, y - 1, f)
                    0.2f * edges + 0.05f * corners - cc
                }
            }
        }
    }

    private fun applyStamp(x: Int, y: Int, sx: Float, sy: Float, radius: Float, n: FloatArray) {
        var dx = x + 0.5f - sx
        var dy = y + 0.5f - sy
        dx -= width * Math.round(dx / width).toFloat()
        dy -= height * Math.round(dy / height).toFloat()
        val r2 = dx * dx + dy * dy
        val R = maxOf(radius, 0.5f)
        val rr = sqrt(r2)
        if (rule.stampKind == RdStampKind.DISC && r2 < R * R) {
            val s = 1f - smooth(0.6f * R, R, rr)
            for (f in 0 until 4) n[f] = n[f] + (rule.stamp.getOrElse(f) { 0.0 }.toFloat() - n[f]) * s
        } else if (rule.stampKind == RdStampKind.VORTEX && r2 < 9f * R * R) {
            val m = tanh(rr / R)
            val th = atan2(dy, dx)
            val s = 1f - smooth(2f * R, 3f * R, rr)
            n[0] = n[0] + (m * cos(th) - n[0]) * s
            n[1] = n[1] + (m * sin(th) - n[1]) * s
        }
    }

    private fun smooth(e0: Float, e1: Float, v: Float): Float {
        val t = ((v - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/** A compiled rate expression: evaluated against variable values in the order its names were given. */
fun interface RdExpression {
    /** The value, with [vars] in the order of the names [compileRdExpression] was given. */
    fun eval(vars: FloatArray): Float
}

/**
 * Parses [source], a GLSL scalar expression in the subset [RdCpuStepper] documents, into an
 * [RdExpression] over [names]. Fails with the position and what it found on anything outside it.
 */
fun compileRdExpression(source: String, names: List<String>): RdExpression = RdExpressionParser(source, names).parse()

private class RdExpressionParser(val src: String, val names: List<String>) {
    var pos = 0

    fun parse(): RdExpression {
        val e = sum()
        skip()
        require(pos == src.length) { "unexpected '${src.substring(pos)}' at $pos in \"$src\"" }
        return e
    }

    fun skip() { while (pos < src.length && src[pos].isWhitespace()) pos++ }

    fun eat(c: Char): Boolean {
        skip()
        if (pos < src.length && src[pos] == c) { pos++; return true }
        return false
    }

    fun sum(): RdExpression {
        var e = product()
        while (true) {
            val l = e
            e = when {
                eat('+') -> product().let { r -> RdExpression { v -> l.eval(v) + r.eval(v) } }
                eat('-') -> product().let { r -> RdExpression { v -> l.eval(v) - r.eval(v) } }
                else -> return e
            }
        }
    }

    fun product(): RdExpression {
        var e = unary()
        while (true) {
            val l = e
            e = when {
                eat('*') -> unary().let { r -> RdExpression { v -> l.eval(v) * r.eval(v) } }
                eat('/') -> unary().let { r -> RdExpression { v -> l.eval(v) / r.eval(v) } }
                else -> return e
            }
        }
    }

    fun unary(): RdExpression {
        if (eat('-')) { val e = unary(); return RdExpression { v -> -e.eval(v) } }
        if (eat('+')) return unary()
        return primary()
    }

    fun primary(): RdExpression {
        skip()
        require(pos < src.length) { "expression ends early in \"$src\"" }
        if (eat('(')) {
            val e = sum()
            require(eat(')')) { "missing ')' at $pos in \"$src\"" }
            return e
        }
        val ch = src[pos]
        if (ch.isDigit() || ch == '.') {
            val m = Regex("""\d*\.?\d*([eE][-+]?\d+)?""").find(src, pos)!!
            pos += m.value.length
            val k = m.value.toFloat()
            return RdExpression { k }
        }
        require(ch.isLetter() || ch == '_') { "unexpected '$ch' at $pos in \"$src\"" }
        val start = pos
        while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
        val id = src.substring(start, pos)
        if (eat('(')) {
            val args = ArrayList<RdExpression>()
            if (!eat(')')) {
                do args += sum() while (eat(','))
                require(eat(')')) { "missing ')' after the arguments of $id at $pos in \"$src\"" }
            }
            return function(id, args)
        }
        val slot = names.indexOf(id)
        require(slot >= 0) { "unknown name '$id' in \"$src\"; known: $names" }
        return RdExpression { v -> v[slot] }
    }

    fun function(id: String, a: List<RdExpression>): RdExpression {
        fun arity(n: Int) = require(a.size == n) { "$id takes $n arguments, got ${a.size} in \"$src\"" }
        return when (id) {
            "min" -> { arity(2); RdExpression { v -> min(a[0].eval(v), a[1].eval(v)) } }
            "max" -> { arity(2); RdExpression { v -> maxOf(a[0].eval(v), a[1].eval(v)) } }
            "abs" -> { arity(1); RdExpression { v -> kotlin.math.abs(a[0].eval(v)) } }
            "sqrt" -> { arity(1); RdExpression { v -> sqrt(a[0].eval(v)) } }
            "exp" -> { arity(1); RdExpression { v -> kotlin.math.exp(a[0].eval(v)) } }
            "log" -> { arity(1); RdExpression { v -> kotlin.math.ln(a[0].eval(v)) } }
            "pow" -> { arity(2); RdExpression { v -> Math.pow(a[0].eval(v).toDouble(), a[1].eval(v).toDouble()).toFloat() } }
            "tanh" -> { arity(1); RdExpression { v -> tanh(a[0].eval(v)) } }
            "sin" -> { arity(1); RdExpression { v -> sin(a[0].eval(v)) } }
            "cos" -> { arity(1); RdExpression { v -> cos(a[0].eval(v)) } }
            "atan" -> if (a.size == 2) RdExpression { v -> atan2(a[0].eval(v), a[1].eval(v)) }
                else { arity(1); RdExpression { v -> kotlin.math.atan(a[0].eval(v)) } }
            "clamp" -> { arity(3); RdExpression { v -> a[0].eval(v).coerceIn(a[1].eval(v), a[2].eval(v)) } }
            "mix" -> { arity(3); RdExpression { v -> val x = a[0].eval(v); x + (a[1].eval(v) - x) * a[2].eval(v) } }
            else -> throw IllegalArgumentException("function '$id' is outside the subset RdCpuStepper reads, in \"$src\"")
        }
    }
}
