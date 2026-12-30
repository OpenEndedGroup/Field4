@file:afield.runtime.completion.CompletionCategory("ALife")
@file:Suppress("MemberVisibilityCanBePrivate")

package afield.simulation.agents

import afield.graphics.vulkan.targets.ownGpuResources
import afield.graphics.vulkan.targets.putOwned
import afield.graphics.vulkan.util.AutoDisposer
import afield.app.protocol.Rect
import afield.document.context.fromContext
import afield.document.graph.Box
import afield.graphics.render.Mesh
import afield.graphics.render.Module
import afield.graphics.render.ModulePointer
import afield.graphics.render.fullscreenTriangle
import afield.graphics.render.parameters
import afield.graphics.render.pointer
import afield.graphics.shader.Introspected
import afield.graphics.shader.attachShader
import afield.graphics.shader.fromViews
import afield.graphics.texture.HasImageView
import afield.graphics.texture.HasImageViewArray
import afield.graphics.texture.ImageView
import afield.graphics.texture.TextureSampler
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.Target
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.device.GpuPassProbe
import afield.graphics.vulkan.targets.PingPongRenderToTexture
import afield.graphics.vulkan.targets.RenderTarget
import afield.math.linalg.vec
import afield.media.image.Img
import org.lwjgl.vulkan.VK10.VK_ATTACHMENT_STORE_OP_STORE
import org.lwjgl.vulkan.VK10.VK_FORMAT_R32G32B32A32_SFLOAT
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Smoke in a closed box on the GPU, by the stable-fluids method: the velocity is advected, pushed by
 * buoyancy, and then made divergence-free by a real pressure solve, every frame.
 *
 * #### The method
 *
 * The grid is a MAC (staggered) grid. Each texel of [ShaderSmokeSystem.velocity] holds two numbers
 * that live in different places: red is the horizontal velocity on the cell's *left* face and green
 * the vertical velocity on its *bottom* face. Density and temperature, in
 * [ShaderSmokeSystem.scalars], live at cell centres. A frame is five kinds of pass, each a
 * full-screen fragment pass into its own ping-pong target:
 *
 * 1. **Velocity step** ([ShaderSmokeSystem.advected]). Semi-Lagrangian advection of each face
 *    velocity (trace back along the flow, sample bilinearly), then buoyancy from temperature against
 *    the weight of the smoke, an upward push from the emitter, and vorticity confinement, which
 *    puts back the small swirls that the bilinear sampling smooths away.
 * 2. **Divergence** ([ShaderSmokeSystem.divergence]): `(u[i+1]-u[i]) + (v[j+1]-v[j])` per cell, with
 *    the walls closed, so a face on the boundary carries no flow.
 * 3. **Pressure** ([ShaderSmokeSystem.pressure]): [ShaderSmokeSettings.pressureIterations] Jacobi
 *    sweeps of `Lap p = div`, pressure mirrored at the walls (the Neumann condition that pairs with
 *    closed walls). Each sweep is its own pass, so the barrier between sweeps is a render-pass
 *    boundary. By default a frame starts from the previous frame's pressure, which converges much
 *    faster than starting from zero because the pressure changes slowly. With
 *    [ShaderSmokeSettings.pressureSolver] set to [SmokePressureSolver.MULTIGRID] the same equation is
 *    solved by geometric multigrid V-cycles instead: weighted-Jacobi smoothing, the residual summed
 *    onto a grid half the size, recursively down to a few cells, then the coarse correction
 *    interpolated bilinearly back up and smoothed again. Every level uses the same mirrored walls,
 *    and the finest level's sweeps are the Jacobi pass itself.
 * 4. **Project** ([ShaderSmokeSystem.velocity]): subtract the pressure gradient, by backward
 *    differences. Forward divergence and backward gradient are exact adjoints, so `div(grad p)` is
 *    exactly the five-point Laplacian the Jacobi sweeps invert, and a converged pressure leaves the
 *    velocity divergence-free to rounding. This is the discretisation of
 *    [afield.examples.four.GpuPressureProjectionProbe], which tests the same three stencils over
 *    storage buffers.
 * 5. **Scalars**: density and temperature advected by the projected velocity, cooled and faded, and
 *    fed by the emitter.
 *
 * [ShaderSmokeSystem.measureDivergence] reads back, from one frame, the velocity before the
 * projection, the GPU's divergence of it and the velocity after it, and recomputes both
 * divergences on the CPU, so the number that says the projection worked is not computed by the
 * code it grades.
 *
 * #### Showing it
 *
 * [ShaderSmokeSystem.blitToScreen] draws [SmokeView.SMOKE] by default: the density as a participating
 * medium lit from the upper left, with each pixel's light attenuated by the smoke between it and the
 * light, and hot smoke glowing. The other views show the fields the solver works on.
 *
 * As with [ShaderLatticeBoltzmannSystem], constructing it inside a box seeds that box's `fragment` tab
 * with the velocity step, so buoyancy and confinement arrive as source you can edit.
 */

/** How [ShaderSmokeSystem] solves for the pressure. */
enum class SmokePressureSolver {
    /** [ShaderSmokeSettings.pressureIterations] Jacobi sweeps on the full grid. */
    JACOBI,
    /** [ShaderSmokeSettings.multigridCycles] multigrid V-cycles over a pyramid of half-size grids. */
    MULTIGRID
}

/** What [ShaderSmokeSystem.blitToScreen] draws. */
enum class SmokeView {
    /** Lit, self-shadowed smoke, with hot smoke glowing. */
    SMOKE,
    /** The density alone, white on black. */
    DENSITY,
    /** Temperature on a heat ramp. */
    TEMPERATURE,
    /** Velocity as colour: hue is direction, brightness speed. */
    VELOCITY,
    /** Pressure, signed: orange above the mean, blue below. */
    PRESSURE,
    /** The divergence of the velocity before the projection: the error the pressure solve removes. */
    DIVERGENCE,
    /** Vorticity: orange turns one way, blue the other. */
    CURL
}

/**
 * Everything [ShaderSmokeSystem] reads. All but the sizes are bound as lambdas, so changing one
 * while it runs takes effect on the next frame. Distances are in cells and times in frames.
 */
data class ShaderSmokeSettings(
    /** Prefix for module, mesh and pre-target names. Two systems in one renderer need two names. */
    var name: String = "smoke",
    /** Grid width in cells, which is also the texture width in pixels. */
    var width: Int = 256,
    /** Grid height in cells. */
    var height: Int = 384,
    /** Jacobi sweeps of the pressure solve per frame. 0 turns the projection off. */
    var pressureIterations: Int = 40,
    /** Start each frame's pressure solve from the previous frame's pressure, rather than from zero. */
    var warmStart: Boolean = true,
    /** Jacobi sweeps or multigrid V-cycles; switchable live, since the coarse grids are always built. */
    var pressureSolver: SmokePressureSolver = SmokePressureSolver.JACOBI,
    /** V-cycles per frame when [pressureSolver] is [SmokePressureSolver.MULTIGRID]. 0 turns the projection off. */
    var multigridCycles: Int = 2,
    /** Weighted-Jacobi sweeps before, and again after, each coarse correction, on every level. */
    var multigridSmoothing: Int = 2,
    /** Jacobi sweeps on the coarsest grid, which is a few cells across. */
    var multigridCoarseSweeps: Int = 24,
    /** Weight of a smoothing sweep: 1 is plain Jacobi; 0.8 damps the high frequencies best. */
    var multigridOmega: Float = 0.8f,
    /** Time step, in frames; velocities are in cells per frame, so 1 is one frame of motion. */
    var timeStep: Float = 1f,
    /** Upward acceleration per unit temperature. */
    var buoyancy: Float = 0.012f,
    /** Downward acceleration per unit density: smoke is heavier than the air it displaces. */
    var weight: Float = 0.002f,
    /** Vorticity confinement strength; 0 for none. */
    var vorticity: Float = 0.25f,
    /** Fraction of the velocity lost per frame. */
    var velocityDamping: Float = 0.001f,
    /** Fraction of the density that fades per frame. */
    var densityDecay: Float = 0.002f,
    /** Fraction of the temperature lost per frame. */
    var cooling: Float = 0.02f,
    /** Emitter centre, as fractions of the grid's width and height. */
    var emitterX: Float = 0.5f,
    /** Emitter centre height, as a fraction of the grid's height. */
    var emitterY: Float = 0.08f,
    /** Emitter radius, in cells. */
    var emitterRadius: Float = 14f,
    /** How far the emitter sways from side to side, as a fraction of the width. */
    var emitterSway: Float = 0.12f,
    /** Sway rate, in radians per frame. */
    var emitterSwaySpeed: Float = 0.006f,
    /** Density added per frame at the emitter's centre. */
    var emitterDensity: Float = 0.06f,
    /** Temperature added per frame at the emitter's centre. */
    var emitterTemperature: Float = 0.08f,
    /** Upward velocity the emitter pulls its faces toward, in cells per frame. */
    var emitterVelocity: Float = 1.2f,
    /** Light direction, toward the light; it is normalised in the shader. */
    var lightX: Float = -0.55f,
    /** Light direction, vertical component. */
    var lightY: Float = 0.85f,
    /** How strongly the smoke absorbs light, per unit density per cell. */
    var absorption: Float = 0.9f,
    /** How opaque the smoke looks, per unit density. */
    var opacity: Float = 2.2f,
    /** Brightness of the glow of hot smoke. */
    var glow: Float = 1.4f,
    /** Gain from the field to brightness in the debug views. */
    var viewGain: Float = 1f,
    /** What [ShaderSmokeSystem.blitToScreen] shows when it is not given a view. */
    var view: SmokeView = SmokeView.SMOKE
)

/**
 * The divergence of one frame's velocity before and after its projection, computed on the CPU from
 * read-back textures. Divergence is in cells per frame per cell: a value of 0.01 means a cell gains
 * or loses a hundredth of its volume per frame.
 */
data class SmokeDivergenceReport(
    /** Jacobi sweeps the frame ran. */
    val iterations: Int,
    /** Whether that frame's solve started from the previous frame's pressure. */
    val warmStart: Boolean,
    /** Largest `|div|` of the advected, unprojected velocity. */
    val maxBefore: Float,
    /** Root-mean-square divergence before the projection. */
    val rmsBefore: Float,
    /** Largest `|div|` after the projection. */
    val maxAfter: Float,
    /** Root-mean-square divergence after the projection. */
    val rmsAfter: Float,
    /** Largest difference between the GPU's divergence pass and the CPU's, over every cell. */
    val divergencePassError: Float,
    /** Cells measured. */
    val cells: Int,
    /** The solver the frame used; [iterations] counts V-cycles when this is [SmokePressureSolver.MULTIGRID]. */
    val solver: SmokePressureSolver = SmokePressureSolver.JACOBI
) {
    /** How many times smaller the RMS divergence is after the projection. */
    val reduction: Float get() = if (rmsAfter > 0f) rmsBefore / rmsAfter else Float.POSITIVE_INFINITY

    override fun toString(): String =
        "%3d %s%s: rms |div| %.3e -> %.3e (%.0fx), max %.3e -> %.3e; GPU-vs-CPU divergence pass %.1e over %d cells".format(
            iterations, if (solver == SmokePressureSolver.MULTIGRID) "V-cycles" else "sweeps", if (warmStart) " (warm)" else " (cold)", rmsBefore, rmsAfter, reduction, maxBefore, maxAfter,
            divergencePassError, cells
        )
}

/**
 * One frame of [ShaderSmokeSystem]'s fluid as CPU images, from [ShaderSmokeSystem.readFlow]: one
 * pixel per cell, origin top-left. Pass [flow] to
 * [afield.geometry.topology.vectorfield.VectorFieldTopology.compute] for its critical points and
 * separatrices, and draw them over [density].
 */
data class SmokeFlow(
    /** Frames the system had run when this one was read. */
    val frame: Long,
    /** Whether [flow] is the projected velocity, or the advected one before the pressure solve. */
    val projected: Boolean,
    /** The velocity at cell centres, in cells per frame: `u` in red, `v` (positive down) in green, blue zero. */
    val flow: Img,
    /** The smoke's density, one channel. */
    val density: Img,
    /** Milliseconds from the request to the bytes arriving: the wait for that frame's GPU work and the copy. */
    val gpuMillis: Double,
    /** Milliseconds spent turning the bytes into [flow] and [density] on the CPU. */
    val convertMillis: Double
)

/**
 * Smoke rising in a closed box: semi-Lagrangian advection, buoyancy, vorticity confinement and a
 * Jacobi pressure projection, as full-screen passes into ping-pong targets. Build one, call
 * [installInto]; change [settings] while it runs. The file overview describes the passes.
 */
class ShaderSmokeSystem(
    /** The renderer to build the targets and modules on; by default the one this box is running in. */
    val renderer: Renderer = fromContext(),
    configure: ShaderSmokeSettings.() -> Unit = {}
) : Target, HasImageView, HasImageViewArray {

    /** The settings this system was built with, after `configure` ran, and the handle for changing it live. */
    val settings = ShaderSmokeSettings().apply(configure)

    // Before the first allocation, so a re-run under the same name can give all of it back.
    private val gpuCollection = AutoDisposer.beginCollecting()

    /** The velocity after advection and forces, before the projection: red `u` on the left face, green `v` on the bottom face. */
    val advected = pingPong(transferSource = true)

    /** The divergence of [advected], per cell, in red. */
    val divergence = pingPong(transferSource = true)

    /** The pressure, in red; one ping-pong flip per Jacobi sweep. */
    val pressure = pingPong()

    /** The projected, divergence-free velocity, laid out as [advected] is. */
    val velocity = pingPong(transferSource = true)

    /** Density in red, temperature in green, at cell centres. This is what [imageView] returns. */
    val scalars = pingPong(transferSource = true)

    /** The velocity step; the box adopts this one. */
    val velocityStepModule: ModulePointer

    /** The divergence pass. */
    val divergenceModule: ModulePointer

    /** One Jacobi sweep. */
    val jacobiModule: ModulePointer

    /** The projection. */
    val projectModule: ModulePointer

    /** The density and temperature update. */
    val scalarModule: ModulePointer

    /** Frames run since the system was built; the emitter's sway is a function of it. */
    var frame = 0L
        private set

    private val linear = TextureSampler(renderer, 1, false)
    private val nearest = TextureSampler(renderer, 1, false, org.lwjgl.vulkan.VK10.VK_FILTER_NEAREST)

    @Volatile
    private var clearRequested = true
    private var firstSweep = true
    private var fineOmega = 1f
    private var fineCorrect = false

    /**
     * One coarse grid of the multigrid pyramid: its right-hand side (the residual of the grid above,
     * restricted onto it) and its correction, each with the module that writes it.
     */
    inner class MultigridLevel(
        /** Width of this grid in cells. */
        val width: Int,
        /** Height of this grid in cells. */
        val height: Int
    ) {
        /** The restricted residual of the finer grid, in red: this grid's right-hand side. */
        val rhs = pingPong(width, height)

        /** This grid's correction, in red; one flip per smoothing sweep. */
        val correction = pingPong(width, height)

        internal var first = true
        internal var correct = false
        internal var omega = 1f
        internal lateinit var restrictModule: ModulePointer
        internal lateinit var smoothModule: ModulePointer
    }

    /** The coarse grids, finest first; each is half the size of the one before, down to about four cells across. */
    val multigridLevels: List<MultigridLevel> = buildList {
        var w = settings.width
        var h = settings.height
        while (minOf(w, h) > 4) {
            w = (w + 1) / 2
            h = (h + 1) / 2
            add(MultigridLevel(w, h))
        }
    }

    private val pressureProbe = GpuPassProbe(renderer, "${settings.name}-pressure")

    /**
     * GPU time of the pressure solve alone, from timestamps around its passes, sampled once every 60
     * frames; `null` until the first sample is back or on a device without timestamps.
     */
    val pressureMilliseconds: Double?
        get() = pressureProbe.snapshot?.milliseconds

    private val pendingReports = java.util.concurrent.ConcurrentLinkedQueue<CompletableFuture<SmokeDivergenceReport>>()
    private val pendingFlows = java.util.concurrent.ConcurrentLinkedQueue<Pair<Boolean, CompletableFuture<SmokeFlow>>>()

    init {
        try {
        require(settings.width > 2 && settings.height > 2) { "the grid must be at least 3 x 3" }

        velocityStepModule = pass(advected, "velocity-step", VELOCITY_STEP_FRAGMENT) { tex ->
            when (tex.name) {
                "velocityTex" -> fromViews(listOf(velocity.latestImageView), tex.name, linear)
                "scalarTex" -> fromViews(listOf(scalars.latestImageView), tex.name, nearest)
                else -> null
            }
        }
        velocityStepModule.quad {
            push.bind("timeStep") { settings.timeStep }
            push.bind("buoyancy") { settings.buoyancy }
            push.bind("weight") { settings.weight }
            push.bind("vorticity") { settings.vorticity }
            push.bind("velocityDamping") { settings.velocityDamping }
            bindEmitter()
            push.bind("emitterVelocity") { settings.emitterVelocity }
            push.bind("clearRequested") { if (clearRequested) 1f else 0f }
        }
        advected += "step" to velocityStepModule

        divergenceModule = pass(divergence, "divergence", DIVERGENCE_FRAGMENT) { tex ->
            if (tex.name == "velocityTex") fromViews(listOf(advected.latestImageView), tex.name, nearest) else null
        }
        divergenceModule.quad { push.bind("unused") { 0f } }
        divergence += "divergence" to divergenceModule

        jacobiModule = pass(pressure, "jacobi", JACOBI_FRAGMENT) { tex ->
            when (tex.name) {
                "pressureTex" -> fromViews(listOf(pressure.otherImageView), tex.name, nearest)
                "divergenceTex" -> fromViews(listOf(divergence.latestImageView), tex.name, nearest)
                "correctionTex" -> fromViews(listOf(multigridLevels.firstOrNull()?.correction?.latestImageView ?: pressure.otherImageView), tex.name, nearest)
                else -> null
            }
        }
        jacobiModule.quad {
            push.bind("fromZero") { if (firstSweep && (!settings.warmStart || clearRequested)) 1f else 0f }
            push.bind("omega") { fineOmega }
            push.bind("correct") { if (fineCorrect) 1f else 0f }
        }
        pressure += "jacobi" to jacobiModule

        multigridLevels.forEachIndexed { l, level ->
            val finer = multigridLevels.getOrNull(l - 1)
            val coarser = multigridLevels.getOrNull(l + 1)
            level.restrictModule = pass(level.rhs, "restrict-$l", RESTRICT_FRAGMENT) { tex ->
                when (tex.name) {
                    "pressureTex" -> fromViews(listOf(finer?.correction?.latestImageView ?: pressure.latestImageView), tex.name, nearest)
                    "divergenceTex" -> fromViews(listOf(finer?.rhs?.latestImageView ?: divergence.latestImageView), tex.name, nearest)
                    else -> null
                }
            }
            level.restrictModule.quad { push.bind("unused") { 0f } }
            level.rhs += "restrict" to level.restrictModule

            level.smoothModule = pass(level.correction, "smooth-$l", JACOBI_FRAGMENT) { tex ->
                when (tex.name) {
                    "pressureTex" -> fromViews(listOf(level.correction.otherImageView), tex.name, nearest)
                    "divergenceTex" -> fromViews(listOf(level.rhs.latestImageView), tex.name, nearest)
                    "correctionTex" -> fromViews(listOf(coarser?.correction?.latestImageView ?: level.correction.otherImageView), tex.name, nearest)
                    else -> null
                }
            }
            level.smoothModule.quad {
                push.bind("fromZero") { if (level.first) 1f else 0f }
                push.bind("omega") { level.omega }
                push.bind("correct") { if (level.correct) 1f else 0f }
            }
            level.correction += "smooth" to level.smoothModule
        }

        projectModule = pass(velocity, "project", PROJECT_FRAGMENT) { tex ->
            when (tex.name) {
                "velocityTex" -> fromViews(listOf(advected.latestImageView), tex.name, nearest)
                "pressureTex" -> fromViews(listOf(pressure.latestImageView), tex.name, nearest)
                else -> null
            }
        }
        projectModule.quad {
            push.bind("pressureScale") { if (solveSteps() > 0) 1f else 0f }
        }
        velocity += "project" to projectModule

        scalarModule = pass(scalars, "scalars", SCALAR_FRAGMENT) { tex ->
            when (tex.name) {
                "scalarTex" -> fromViews(listOf(scalars.otherImageView), tex.name, linear)
                "velocityTex" -> fromViews(listOf(velocity.latestImageView), tex.name, linear)
                else -> null
            }
        }
        scalarModule.quad {
            push.bind("timeStep") { settings.timeStep }
            push.bind("densityDecay") { settings.densityDecay }
            push.bind("cooling") { settings.cooling }
            bindEmitter()
            push.bind("emitterDensity") { settings.emitterDensity }
            push.bind("emitterTemperature") { settings.emitterTemperature }
            push.bind("clearRequested") { if (clearRequested) 1f else 0f }
        }
        scalars += "update" to scalarModule

        Box.context.get()?.attachShader(velocityStepModule)
        ownGpuResources(renderer, "smoke:${settings.name}", gpuCollection)
        } catch (t: Throwable) { gpuCollection.finish(); throw t }
    }

    /** The density and temperature, so the smoke can be sampled by another module the way a loaded image would be. */
    override val imageView: ImageView
        get() = scalars.imageView

    /** The same texture, in the list form the array-sampling path asks for. */
    override val imageViewArray: List<HasImageView>
        get() = scalars.imageViewArray

    /** Runs one frame: velocity step, divergence, the pressure sweeps, projection, scalars. Called as a pre-target; see [installInto]. */
    override fun render(command: CommandBuffer, index: Int) {
        val report = pendingReports.poll()
        val iterations = solveSteps()
        val solver = settings.pressureSolver
        val warm = settings.warmStart && !clearRequested
        // queued before this frame's passes, so all three copies come from this one frame
        val reads = report?.let { listOf(advected.readPixelsAsync(), divergence.readPixelsAsync(), velocity.readPixelsAsync()) }
        val flowRequest = pendingFlows.poll()
        val flowRequested = System.nanoTime()
        val flowReads = flowRequest?.let { (projected, _) ->
            listOf((if (projected) velocity else advected).readPixelsAsync(), scalars.readPixelsAsync())
        }

        advected.render(command, index)
        divergence.render(command, index)
        firstSweep = true
        val timed = pressureProbe.begin(command)
        if (solver == SmokePressureSolver.MULTIGRID && multigridLevels.isNotEmpty()) repeat(iterations) { vCycle(command, index, 0) }
        else repeat(iterations) { fineSweep(command, index, 1f, false) }
        if (timed) pressureProbe.end(command)
        velocity.render(command, index)
        scalars.render(command, index)
        clearRequested = false
        frame++

        if (flowRequest != null && flowReads != null) {
            val (projected, future) = flowRequest
            val frameNumber = frame
            CompletableFuture.allOf(*flowReads.toTypedArray()).whenComplete { _, t ->
                if (t != null) future.completeExceptionally(t)
                else future.complete(smokeFlow(frameNumber, projected, flowReads[0].join(), flowReads[1].join(), flowRequested))
            }
        }

        if (report != null && reads != null) {
            CompletableFuture.allOf(*reads.toTypedArray()).whenComplete { _, t ->
                if (t != null) report.completeExceptionally(t)
                else report.complete(divergenceReport(iterations, warm, reads[0].join(), reads[1].join(), reads[2].join()).copy(solver = solver))
            }
        }
    }

    private fun solveSteps(): Int =
        (if (settings.pressureSolver == SmokePressureSolver.MULTIGRID) settings.multigridCycles else settings.pressureIterations).coerceAtLeast(0)

    private fun fineSweep(command: CommandBuffer, index: Int, omega: Float, correct: Boolean) {
        fineOmega = omega
        fineCorrect = correct
        pressure.render(command, index)
        firstSweep = false
        fineOmega = 1f
        fineCorrect = false
    }

    private fun coarseSweep(command: CommandBuffer, index: Int, level: MultigridLevel, omega: Float, correct: Boolean) {
        level.omega = omega
        level.correct = correct
        level.correction.render(command, index)
        level.first = false
        level.correct = false
    }

    // one V-cycle from grid l: 0 is the full grid, whose unknown is the pressure itself; below it each
    // grid's unknown is a correction, started from zero every cycle
    private fun vCycle(command: CommandBuffer, index: Int, l: Int) {
        val level = multigridLevels.getOrNull(l - 1)
        val sweep = { omega: Float, correct: Boolean ->
            if (level == null) fineSweep(command, index, omega, correct) else coarseSweep(command, index, level, omega, correct)
        }
        level?.first = true
        if (l == multigridLevels.size) {
            repeat(settings.multigridCoarseSweeps.coerceAtLeast(1)) { sweep(1f, false) }
            return
        }
        val smoothing = settings.multigridSmoothing.coerceAtLeast(1)
        repeat(smoothing) { sweep(settings.multigridOmega, false) }
        multigridLevels[l].rhs.render(command, index)
        vCycle(command, index, l + 1)
        repeat(smoothing) { sweep(settings.multigridOmega, it == 0) }
    }

    /** Empty the box: no smoke, no motion, no pressure, on the next frame. */
    fun reset() {
        clearRequested = true
    }

    /**
     * Read back the next frame's velocity before and after its projection and measure both
     * divergences on the CPU. Completes once that frame's GPU work has finished; in a box, `await()` it
     * inside `frames { }`.
     */
    fun measureDivergence(): CompletableFuture<SmokeDivergenceReport> =
        CompletableFuture<SmokeDivergenceReport>().also { pendingReports.add(it) }

    /**
     * Read back the next frame's velocity and density as CPU images, the form
     * [afield.geometry.topology.vectorfield.VectorFieldTopology.compute] and the other [Img]
     * analyses take. The face velocities are averaged to cell centres and the grid is flipped to
     * an image's top-left origin, so `flow` is one pixel per cell, `u` in red and `v` in green,
     * with `v` positive *down*, as for optical flow. With `projected = false` it is the velocity
     * before the pressure projection, which still has sources and sinks. Completes once that
     * frame's GPU work has finished; in a box, `await()` it inside `frames { }`.
     */
    fun readFlow(projected: Boolean = true): CompletableFuture<SmokeFlow> =
        CompletableFuture<SmokeFlow>().also { pendingFlows.add(projected to it) }

    /**
     * Wire the simulation into a render target as a pre-target and, by default, show it with
     * [blitToScreen]. Returns the preview module, or `null` with `withPreview = false`.
     */
    fun installInto(
        renderTarget: RenderTarget = renderer.renderList,
        withPreview: Boolean = true,
        previewName: String = "${settings.name}-preview",
        previewViewport: Rect? = null
    ): ModulePointer? {
        renderTarget.preTargets.putOwned("${settings.name}-simulation", this, renderer)
        return if (withPreview) blitToScreen(target = renderTarget, name = previewName, viewport = previewViewport) else null
    }

    /**
     * Draw the smoke to a target, as [view] or, by default, as [ShaderSmokeSettings.view] read every
     * frame, so changing that setting switches the view live. Call again with another name and
     * viewport for a second view beside the first.
     */
    fun blitToScreen(
        target: RenderTarget = renderer.renderList,
        name: String = "${settings.name}-preview",
        viewport: Rect? = null,
        view: SmokeView? = null
    ): ModulePointer {
        val module = Module(
            parameters(renderer) {
                this.name = name
                depthTest = false
                blend = false
                this.viewport = viewport
                vertex = PREVIEW_VERTEX
                fragment = PREVIEW_FRAGMENT
                textureResolver = { tex ->
                    when (tex.name) {
                        "scalarTex" -> fromViews(listOf(scalars.latestImageView), tex.name, linear)
                        "velocityTex" -> fromViews(listOf(velocity.latestImageView), tex.name, nearest)
                        "pressureTex" -> fromViews(listOf(pressure.latestImageView), tex.name, nearest)
                        "divergenceTex" -> fromViews(listOf(divergence.latestImageView), tex.name, nearest)
                        else -> null
                    }
                }
            }
        ).pointer()
        module.quad(name) {
            push.bind("lightX") { settings.lightX }
            push.bind("lightY") { settings.lightY }
            push.bind("absorption") { settings.absorption }
            push.bind("opacity") { settings.opacity }
            push.bind("glow") { settings.glow }
            push.bind("viewGain") { settings.viewGain }
            push.bind("view") { (view ?: settings.view).ordinal.toFloat() }
        }
        target += name to module
        return module
    }

    private fun divergenceReport(iterations: Int, warm: Boolean, before: ByteArray, gpuDiv: ByteArray, after: ByteArray): SmokeDivergenceReport {
        val w = settings.width
        val h = settings.height
        val b = floats(before)
        val g = floats(gpuDiv)
        val a = floats(after)
        var maxB = 0f; var sumB = 0.0; var maxA = 0f; var sumA = 0.0; var passError = 0f
        for (j in 0 until h) for (i in 0 until w) {
            val db = divergenceAt(b, i, j, w, h)
            val da = divergenceAt(a, i, j, w, h)
            maxB = maxOf(maxB, abs(db)); sumB += db.toDouble() * db
            maxA = maxOf(maxA, abs(da)); sumA += da.toDouble() * da
            passError = maxOf(passError, abs(g[(j * w + i) * 4] - db))
        }
        val n = w * h
        return SmokeDivergenceReport(iterations, warm, maxB, sqrt(sumB / n).toFloat(), maxA, sqrt(sumA / n).toFloat(), passError, n)
    }

    private fun smokeFlow(frameNumber: Long, projected: Boolean, velocityBytes: ByteArray, scalarBytes: ByteArray, requested: Long): SmokeFlow {
        val gpuMillis = (System.nanoTime() - requested) / 1e6
        val start = System.nanoTime()
        val w = settings.width
        val h = settings.height
        val f = floats(velocityBytes)
        val s = floats(scalarBytes)
        val flow = FloatArray(w * h * 3)
        val density = FloatArray(w * h)
        for (j in 0 until h) for (i in 0 until w) {
            val id = j * w + i
            val uR = if (i + 1 >= w) 0f else f[(id + 1) * 4]
            val vT = if (j + 1 >= h) 0f else f[(id + w) * 4 + 1]
            val uL = if (i == 0) 0f else f[id * 4]
            val vB = if (j == 0) 0f else f[id * 4 + 1]
            // the grid's row 0 is the floor; an image's row 0 is the top
            val out = (h - 1 - j) * w + i
            flow[out * 3] = 0.5f * (uL + uR)
            flow[out * 3 + 1] = -0.5f * (vB + vT)
            density[out] = s[id * 4]
        }
        return SmokeFlow(
            frameNumber, projected, Img(w, h, 3, flow), Img(w, h, 1, density),
            gpuMillis, (System.nanoTime() - start) / 1e6
        )
    }

    private fun floats(bytes: ByteArray): FloatArray {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(buffer.remaining()).also { buffer.get(it) }
    }

    // the divergence stencil of DIVERGENCE_FRAGMENT, in Kotlin: forward differences, closed walls
    private fun divergenceAt(f: FloatArray, i: Int, j: Int, w: Int, h: Int): Float {
        val id = j * w + i
        val uL = if (i == 0) 0f else f[id * 4]
        val uR = if (i + 1 >= w) 0f else f[(id + 1) * 4]
        val vB = if (j == 0) 0f else f[id * 4 + 1]
        val vT = if (j + 1 >= h) 0f else f[(id + w) * 4 + 1]
        return (uR - uL) + (vT - vB)
    }

    private fun pingPong(transferSource: Boolean = false) = pingPong(settings.width, settings.height, transferSource)

    private fun pingPong(w: Int, h: Int, transferSource: Boolean = false) = PingPongRenderToTexture(renderer) {
        width = w
        height = h
        format = VK_FORMAT_R32G32B32A32_SFLOAT
        colorAttachments = 1
        colorFormats = listOf(VK_FORMAT_R32G32B32A32_SFLOAT)
        clearColor = vec(0, 0, 0, 0)
        colorStoreOp = VK_ATTACHMENT_STORE_OP_STORE
        colorSampled = true
        colorTransferSrc = transferSource
        useDepth = false
    }

    private fun pass(
        target: PingPongRenderToTexture,
        suffix: String,
        fragmentSource: String,
        resolver: (Introspected.Texture) -> Pair<HasImageViewArray, TextureSampler>?
    ): ModulePointer = Module(
        parameters(renderer) {
            +target
            name = "${settings.name}-$suffix"
            depthTest = false
            blend = false
            vertex = FULLSCREEN_TRIANGLE_VERTEX
            fragment = fragmentSource
            textureResolver = resolver
        }
    ).pointer()

    private fun ModulePointer.quad(name: String = current.parameters.name, bind: Mesh.() -> Unit) {
        current.meshes["$name-quad"] = fullscreenTriangle(this).apply(bind)
    }

    private fun Mesh.bindEmitter() {
        push.bind("emitterX") {
            settings.width * (settings.emitterX + settings.emitterSway * kotlin.math.sin(frame * settings.emitterSwaySpeed.toDouble()).toFloat())
        }
        push.bind("emitterY") { settings.height * settings.emitterY }
        push.bind("emitterRadius") { settings.emitterRadius }
    }

    companion object {
        private val FULLSCREEN_TRIANGLE_VERTEX = """
            #version 450

            vec2 fullscreenVertex(uint index) {
                if (index == 0u) return vec2(-1.0, -1.0);
                if (index == 1u) return vec2(3.0, -1.0);
                return vec2(-1.0, 3.0);
            }

            void main() {
                gl_Position = vec4(fullscreenVertex(uint(gl_VertexIndex)), 0.0, 1.0);
            }
        """.trimIndent()

        // u is stored at texel (i, j) but lives at (i, j + 0.5); v lives at (i + 0.5, j). Texel
        // centres are at (i + 0.5, j + 0.5), so a point p is sampled at p + (0.5, 0) for u and at
        // p + (0, 0.5) for v. Faces on the walls are stored as zero, so bilinear samples near a wall
        // see it.
        private val MAC_GLSL = """
            float sampleU(vec2 p, ivec2 dims) { return texture(velocityTex, (p + vec2(0.5, 0.0)) / vec2(dims)).r; }
            float sampleV(vec2 p, ivec2 dims) { return texture(velocityTex, (p + vec2(0.0, 0.5)) / vec2(dims)).g; }
            vec2 velocityAt(vec2 p, ivec2 dims) { return vec2(sampleU(p, dims), sampleV(p, dims)); }
        """.trimIndent()

        private fun String.withMac() = replace("// MAC helpers", MAC_GLSL)

        /**
         * The velocity step as GLSL, the source the box's `fragment` tab is seeded with: advect both
         * face velocities, then add buoyancy, the emitter's push and vorticity confinement.
         */
        val VELOCITY_STEP_FRAGMENT = """
            #version 450

            layout(set = 0, binding = 0) uniform sampler2D velocityTex;
            layout(set = 0, binding = 1) uniform sampler2D scalarTex;

            layout(push_constant) uniform Push {
                float timeStep;
                float buoyancy;
                float weight;
                float vorticity;
                float velocityDamping;
                float emitterX;
                float emitterY;
                float emitterRadius;
                float emitterVelocity;
                float clearRequested;
            } push;

            layout(location = 0) out vec4 outColor;

            // MAC helpers

            ivec2 dims;

            vec2 faceVelocity(ivec2 c) { return texelFetch(velocityTex, clamp(c, ivec2(0), dims - 1), 0).rg; }

            // velocity at the centre of cell c: the average of its two faces on each axis
            vec2 centreVelocity(ivec2 c) {
                vec2 here = faceVelocity(c);
                float uR = c.x + 1 >= dims.x ? 0.0 : faceVelocity(c + ivec2(1, 0)).r;
                float vT = c.y + 1 >= dims.y ? 0.0 : faceVelocity(c + ivec2(0, 1)).g;
                return 0.5 * vec2(here.r + uR, here.g + vT);
            }

            float curlAt(ivec2 c) {
                c = clamp(c, ivec2(1), dims - 2);
                return 0.5 * ((centreVelocity(c + ivec2(1, 0)).y - centreVelocity(c - ivec2(1, 0)).y)
                            - (centreVelocity(c + ivec2(0, 1)).x - centreVelocity(c - ivec2(0, 1)).x));
            }

            // the confinement force at a cell centre: push across the gradient of |curl|, which spins
            // a vortex back up
            vec2 confinement(ivec2 c) {
                float w = curlAt(c);
                vec2 g = 0.5 * vec2(abs(curlAt(c + ivec2(1, 0))) - abs(curlAt(c - ivec2(1, 0))),
                                    abs(curlAt(c + ivec2(0, 1))) - abs(curlAt(c - ivec2(0, 1))));
                float len = length(g);
                if (len < 1e-6) return vec2(0.0);
                vec2 n = g / len;
                return push.vorticity * vec2(n.y * w, -n.x * w);
            }

            float emitterWeight(vec2 p) {
                float d = distance(p, vec2(push.emitterX, push.emitterY));
                return clamp(1.0 - d / max(push.emitterRadius, 1.0), 0.0, 1.0);
            }

            void main() {
                dims = textureSize(velocityTex, 0);
                ivec2 c = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dims - 1);
                if (push.clearRequested > 0.5) { outColor = vec4(0.0); return; }

                float dt = push.timeStep;
                float keep = 1.0 - push.velocityDamping;

                // u on the left face, at (i, j + 0.5)
                float u = 0.0;
                if (c.x > 0) {
                    vec2 p = vec2(c) + vec2(0.0, 0.5);
                    u = sampleU(p - dt * velocityAt(p, dims), dims) * keep;
                    if (push.vorticity > 0.0) u += dt * 0.5 * (confinement(c - ivec2(1, 0)).x + confinement(c).x);
                }

                // v on the bottom face, at (i + 0.5, j)
                float v = 0.0;
                if (c.y > 0) {
                    vec2 p = vec2(c) + vec2(0.5, 0.0);
                    v = sampleV(p - dt * velocityAt(p, dims), dims) * keep;
                    vec2 below = texelFetch(scalarTex, c - ivec2(0, 1), 0).rg;
                    vec2 above = texelFetch(scalarTex, c, 0).rg;
                    vec2 s = 0.5 * (below + above);
                    // hot air rises, smoke weighs it down
                    v += dt * (push.buoyancy * s.g - push.weight * s.r);
                    if (push.vorticity > 0.0) v += dt * 0.5 * (confinement(c - ivec2(0, 1)).y + confinement(c).y);
                    // the emitter is also a jet: pull its faces toward a rising velocity
                    v = mix(v, push.emitterVelocity, emitterWeight(p) * 0.5);
                }

                outColor = vec4(u, v, 0.0, 0.0);
            }
        """.trimIndent().withMac()

        private val DIVERGENCE_FRAGMENT = """
            #version 450

            layout(set = 0, binding = 0) uniform sampler2D velocityTex;

            layout(push_constant) uniform Push { float unused; } push;

            layout(location = 0) out vec4 outColor;

            // forward differences over the faces; a face on a wall carries nothing
            void main() {
                ivec2 dims = textureSize(velocityTex, 0);
                ivec2 c = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dims - 1);
                vec2 here = texelFetch(velocityTex, c, 0).rg;
                float uL = c.x == 0 ? 0.0 : here.r;
                float uR = c.x + 1 >= dims.x ? 0.0 : texelFetch(velocityTex, c + ivec2(1, 0), 0).r;
                float vB = c.y == 0 ? 0.0 : here.g;
                float vT = c.y + 1 >= dims.y ? 0.0 : texelFetch(velocityTex, c + ivec2(0, 1), 0).g;
                outColor = vec4((uR - uL) + (vT - vB), 0.0, 0.0, 0.0);
            }
        """.trimIndent()

        private val JACOBI_FRAGMENT = """
            #version 450

            layout(set = 0, binding = 0) uniform sampler2D pressureTex;
            layout(set = 0, binding = 1) uniform sampler2D divergenceTex;
            layout(set = 0, binding = 2) uniform sampler2D correctionTex;

            layout(push_constant) uniform Push { float fromZero; float omega; float correct; } push;

            layout(location = 0) out vec4 outColor;

            // the coarse grid's correction, half this grid's size, interpolated bilinearly to cell c
            float coarse(ivec2 c) {
                ivec2 cd = textureSize(correctionTex, 0);
                vec2 q = (vec2(c) + 0.5) * 0.5 - 0.5;
                ivec2 a = ivec2(floor(q));
                vec2 f = q - vec2(a);
                ivec2 a0 = clamp(a, ivec2(0), cd - 1);
                ivec2 a1 = clamp(a + 1, ivec2(0), cd - 1);
                float b0 = mix(texelFetch(correctionTex, a0, 0).r, texelFetch(correctionTex, ivec2(a1.x, a0.y), 0).r, f.x);
                float b1 = mix(texelFetch(correctionTex, ivec2(a0.x, a1.y), 0).r, texelFetch(correctionTex, a1, 0).r, f.x);
                return mix(b0, b1, f.y);
            }

            float p(ivec2 c) {
                float v = push.fromZero > 0.5 ? 0.0 : texelFetch(pressureTex, c, 0).r;
                return push.correct > 0.5 ? v + coarse(c) : v;
            }

            // one sweep of Lap p = div, weighted by omega (1 is plain Jacobi); a neighbour outside the box
            // is mirrored onto this cell (dp/dn = 0). With correct set, the multigrid coarse correction is
            // added to every value the sweep reads.
            void main() {
                ivec2 dims = textureSize(pressureTex, 0);
                ivec2 c = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dims - 1);
                float pL = p(c.x == 0 ? c : c - ivec2(1, 0));
                float pR = p(c.x + 1 >= dims.x ? c : c + ivec2(1, 0));
                float pB = p(c.y == 0 ? c : c - ivec2(0, 1));
                float pT = p(c.y + 1 >= dims.y ? c : c + ivec2(0, 1));
                float div = texelFetch(divergenceTex, c, 0).r;
                float jacobi = (pL + pR + pB + pT - div) * 0.25;
                outColor = vec4(push.omega == 1.0 ? jacobi : mix(p(c), jacobi, push.omega), 0.0, 0.0, 0.0);
            }
        """.trimIndent()

        // the residual div - Lap p of the finer grid, summed over the fine cells under each coarse cell:
        // with that sum as its right-hand side the coarse grid solves the same unscaled five-point stencil
        private val RESTRICT_FRAGMENT = """
            #version 450

            layout(set = 0, binding = 0) uniform sampler2D pressureTex;
            layout(set = 0, binding = 1) uniform sampler2D divergenceTex;

            layout(push_constant) uniform Push { float unused; } push;

            layout(location = 0) out vec4 outColor;

            float p(ivec2 c) { return texelFetch(pressureTex, c, 0).r; }

            float residual(ivec2 c, ivec2 dims) {
                float pC = p(c);
                float pL = c.x == 0 ? pC : p(c - ivec2(1, 0));
                float pR = c.x + 1 >= dims.x ? pC : p(c + ivec2(1, 0));
                float pB = c.y == 0 ? pC : p(c - ivec2(0, 1));
                float pT = c.y + 1 >= dims.y ? pC : p(c + ivec2(0, 1));
                return texelFetch(divergenceTex, c, 0).r - (pL + pR + pB + pT - 4.0 * pC);
            }

            void main() {
                ivec2 dims = textureSize(pressureTex, 0);
                ivec2 base = ivec2(gl_FragCoord.xy) * 2;
                float sum = 0.0;
                for (int dy = 0; dy < 2; dy++) for (int dx = 0; dx < 2; dx++) {
                    ivec2 f = base + ivec2(dx, dy);
                    if (f.x < dims.x && f.y < dims.y) sum += residual(f, dims);
                }
                outColor = vec4(sum, 0.0, 0.0, 0.0);
            }
        """.trimIndent()

        private val PROJECT_FRAGMENT = """
            #version 450

            layout(set = 0, binding = 0) uniform sampler2D velocityTex;
            layout(set = 0, binding = 1) uniform sampler2D pressureTex;

            layout(push_constant) uniform Push { float pressureScale; } push;

            layout(location = 0) out vec4 outColor;

            // subtract the pressure gradient by backward differences, the adjoint of the divergence
            void main() {
                ivec2 dims = textureSize(velocityTex, 0);
                ivec2 c = clamp(ivec2(gl_FragCoord.xy), ivec2(0), dims - 1);
                vec2 vel = texelFetch(velocityTex, c, 0).rg;
                float pC = texelFetch(pressureTex, c, 0).r;
                float pL = c.x == 0 ? pC : texelFetch(pressureTex, c - ivec2(1, 0), 0).r;
                float pB = c.y == 0 ? pC : texelFetch(pressureTex, c - ivec2(0, 1), 0).r;
                float u = c.x == 0 ? 0.0 : vel.r - push.pressureScale * (pC - pL);
                float v = c.y == 0 ? 0.0 : vel.g - push.pressureScale * (pC - pB);
                outColor = vec4(u, v, 0.0, 0.0);
            }
        """.trimIndent()

        private val SCALAR_FRAGMENT = """
            #version 450

            layout(set = 0, binding = 0) uniform sampler2D scalarTex;
            layout(set = 0, binding = 1) uniform sampler2D velocityTex;

            layout(push_constant) uniform Push {
                float timeStep;
                float densityDecay;
                float cooling;
                float emitterX;
                float emitterY;
                float emitterRadius;
                float emitterDensity;
                float emitterTemperature;
                float clearRequested;
            } push;

            layout(location = 0) out vec4 outColor;

            // MAC helpers

            void main() {
                ivec2 dims = textureSize(scalarTex, 0);
                if (push.clearRequested > 0.5) { outColor = vec4(0.0); return; }
                // a cell centre, traced back along the projected flow
                vec2 p = gl_FragCoord.xy;
                vec2 back = p - push.timeStep * velocityAt(p, dims);
                vec2 s = texture(scalarTex, back / vec2(dims)).rg;
                s *= vec2(1.0 - push.densityDecay, 1.0 - push.cooling);

                float d = distance(p, vec2(push.emitterX, push.emitterY));
                float w = smoothstep(push.emitterRadius, 0.0, d);
                s += w * vec2(push.emitterDensity, push.emitterTemperature);
                outColor = vec4(min(s, vec2(4.0)), 0.0, 1.0);
            }
        """.trimIndent().withMac()

        private val PREVIEW_VERTEX = """
            #version 450

            layout(location = 0) out vec2 uv;

            void main() {
                vec2 p = gl_VertexIndex == 0 ? vec2(-1.0, -1.0) : (gl_VertexIndex == 1 ? vec2(3.0, -1.0) : vec2(-1.0, 3.0));
                uv = p * 0.5 + 0.5;
                gl_Position = vec4(p, 0.0, 1.0);
            }
        """.trimIndent()

        private val PREVIEW_FRAGMENT = """
            #version 450

            layout(set = 0, binding = 0) uniform sampler2D scalarTex;
            layout(set = 0, binding = 1) uniform sampler2D velocityTex;
            layout(set = 0, binding = 2) uniform sampler2D pressureTex;
            layout(set = 0, binding = 3) uniform sampler2D divergenceTex;

            layout(push_constant) uniform Push {
                float lightX;
                float lightY;
                float absorption;
                float opacity;
                float glow;
                float viewGain;
                float view;
            } push;

            layout(location = 0) in vec2 uv;
            layout(location = 0) out vec4 outColor;

            vec3 hsv2rgb(vec3 c) {
                vec3 rgb = clamp(abs(mod(c.x * 6.0 + vec3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
                return c.z * mix(vec3(1.0), rgb, c.y);
            }

            vec3 heat(float t) {
                t = clamp(t, 0.0, 1.0);
                return vec3(smoothstep(0.0, 0.45, t), smoothstep(0.25, 0.8, t), smoothstep(0.6, 1.0, t));
            }

            vec3 signedColor(float x) {
                float m = clamp(abs(x), 0.0, 1.0);
                return mix(vec3(0.02), x >= 0.0 ? vec3(1.00, 0.44, 0.10) : vec3(0.18, 0.52, 0.95), m);
            }

            vec2 centreVelocity(ivec2 c, ivec2 dims) {
                vec2 here = texelFetch(velocityTex, c, 0).rg;
                float uR = c.x + 1 >= dims.x ? 0.0 : texelFetch(velocityTex, c + ivec2(1, 0), 0).r;
                float vT = c.y + 1 >= dims.y ? 0.0 : texelFetch(velocityTex, c + ivec2(0, 1), 0).g;
                return 0.5 * vec2(here.r + uR, here.g + vT);
            }

            void main() {
                ivec2 dims = textureSize(scalarTex, 0);
                ivec2 c = clamp(ivec2(uv * vec2(dims)), ivec2(0), dims - 1);
                int view = int(round(push.view));
                float g = push.viewGain;
                vec3 color;

                if (view == 1) {
                    color = vec3(1.0 - exp(-texture(scalarTex, uv).r * g));
                } else if (view == 2) {
                    color = heat(texture(scalarTex, uv).g * g);
                } else if (view == 3) {
                    vec2 vel = centreVelocity(c, dims);
                    color = hsv2rgb(vec3(fract(atan(vel.y, vel.x) / 6.28318530718 + 0.5), 0.8, clamp(length(vel) * 0.8 * g, 0.0, 1.0)));
                } else if (view == 4) {
                    color = signedColor(texelFetch(pressureTex, c, 0).r * 0.05 * g);
                } else if (view == 5) {
                    color = signedColor(texelFetch(divergenceTex, c, 0).r * 20.0 * g);
                } else if (view == 6) {
                    ivec2 k = clamp(c, ivec2(1), dims - 2);
                    float w = 0.5 * ((centreVelocity(k + ivec2(1, 0), dims).y - centreVelocity(k - ivec2(1, 0), dims).y)
                                   - (centreVelocity(k + ivec2(0, 1), dims).x - centreVelocity(k - ivec2(0, 1), dims).x));
                    color = signedColor(w * 4.0 * g);
                } else {
                    // smoke: march toward the light through the density, so smoke shades the smoke behind it
                    vec2 l = normalize(vec2(push.lightX, push.lightY));
                    vec2 aspect = vec2(dims);
                    vec2 stepUv = l * 2.5 / aspect;
                    float optical = 0.0;
                    vec2 q = uv;
                    for (int i = 0; i < 40; ++i) {
                        q += stepUv;
                        if (q.x < 0.0 || q.y < 0.0 || q.x > 1.0 || q.y > 1.0) break;
                        optical += texture(scalarTex, q).r * 2.5;
                    }
                    float transmittance = exp(-optical * push.absorption * 0.25);
                    vec2 s = texture(scalarTex, uv).rg;
                    float alpha = 1.0 - exp(-s.r * push.opacity);
                    vec3 lightColor = vec3(1.0, 0.95, 0.86);
                    vec3 albedo = vec3(0.86, 0.88, 0.92);
                    vec3 lit = albedo * (vec3(0.10, 0.12, 0.17) + lightColor * transmittance);
                    // a dark room, a little lighter toward the top
                    vec3 background = mix(vec3(0.015, 0.017, 0.022), vec3(0.05, 0.055, 0.07), uv.y);
                    color = mix(background, lit, alpha) + heat(s.g * 1.2) * push.glow * s.g * alpha;
                }
                outColor = vec4(color, 1.0);
            }
        """.trimIndent()
    }
}
