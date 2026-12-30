@file:afield.runtime.completion.CompletionCategory("Internal")
package afield.graphics.paint

/**
 * The bindings to the native `field-paint` library: [PaintLibrary] finds the library file, and
 * the internal FFM layer under [PaintCanvas] calls into it.
 */

import afield.runtime.NativeArea
import afield.runtime.NativeCapability
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_DOUBLE
import java.lang.foreign.ValueLayout.JAVA_FLOAT
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandle
import java.lang.ref.Cleaner
import java.nio.file.Path
import kotlin.io.path.exists

/**
 * Where `native/field-paint` is. It is two libraries: [fileName], paint engines 1 to 5, and
 * [newFileName], engines 7 to 10, which mix pigments and save their state differently
 * ([PaintCanvas.engines]).
 *
 * The first is at `-Dafield.paint.library`, else `AFIELD_PAINT_LIBRARY`, else
 * `build/field-paint/release` in the working directory. The second is at `-Dafield.paint10.library`,
 * else `AFIELD_PAINT10_LIBRARY`, else beside the first. An explicit path is the only one searched,
 * so pointing it at a missing file really leaves the library unavailable (the negative control for
 * `checkPaintTests`) rather than falling through to the build.
 */
object PaintLibrary : NativeCapability {
    override val name = "paint"
    override val title = "Oil-paint simulation"
    override val area = NativeArea.GRAPHICS
    override val docsPage = "paint_canvas.md"
    override val buildTask = "buildPaintNative"
    override val install: Map<String, List<String>> = mapOf(
        "macos" to listOf("xcode-select --install", "curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh    # Rust 1.85 or newer", "./gradlew buildPaintNative"),
        "linux" to listOf("sudo apt install build-essential", "curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh    # Rust 1.85 or newer", "./gradlew buildPaintNative"),
        "windows" to listOf("winget install -e --id Rustlang.Rustup    # and Visual Studio C++ Build Tools", ".\\gradlew buildPaintNative"),
    )

    private val os = System.getProperty("os.name").lowercase()

    private fun file(name: String) = when {
        os.contains("win") -> "$name.dll"
        os.contains("mac") || os.contains("darwin") -> "lib$name.dylib"
        else -> "lib$name.so"
    }

    /** The library of engines 1 to 5. */
    val fileName: String get() = file("field_paint_jvm")

    /** The library of engines 7 to 10. */
    val newFileName: String get() = file("field_paint10_jvm")

    val searchedPaths: List<Path>
        get() {
            val explicit = System.getProperty("afield.paint.library")?.takeIf { it.isNotBlank() }
                ?: System.getenv("AFIELD_PAINT_LIBRARY")?.takeIf { it.isNotBlank() }
            // listOf, not a bare Path: Path is Iterable<Path>, so callers adding one would append its name components.
            return listOf(explicit?.let(Path::of) ?: Path.of("build", "field-paint", "release", fileName).toAbsolutePath())
        }

    /** Where the library of engines 7 to 10 is looked for. */
    val newSearchedPaths: List<Path>
        get() {
            val explicit = System.getProperty("afield.paint10.library")?.takeIf { it.isNotBlank() }
                ?: System.getenv("AFIELD_PAINT10_LIBRARY")?.takeIf { it.isNotBlank() }
            return listOf(explicit?.let(Path::of) ?: searchedPaths.first().toAbsolutePath().resolveSibling(newFileName))
        }

    /** Not cached: building it during a live session is picked up by the next box run. */
    val resolvedPath: Path? get() = searchedPaths.firstOrNull { it.exists() }

    /** [resolvedPath] for engines 7 to 10. */
    val newResolvedPath: Path? get() = newSearchedPaths.firstOrNull { it.exists() }

    override val isAvailable: Boolean get() = resolvedPath != null
    override val location: String? get() = resolvedPath?.toString()

    const val HOW_TO_BUILD = "Build it with `./gradlew buildPaintNative` (needs cargo, and the network once)."

    override fun describe(): String = resolvedPath?.let {
        "paint wrapper at $it (engines 1 to 5" + (if (newResolvedPath != null) ", and 7 to 10 beside it)" else "; engines 7 to 10 are not built)")
    } ?: "paint wrapper not built. $HOW_TO_BUILD"
}

/**
 * The FFM plumbing under [PaintCanvas]: one downcall per `field_paint_*` entry point in
 * `native/field-paint/src`, whose comments are the contract. A negative status (or a null
 * handle) means the wrapper caught an error or a panic; [error] fetches its message.
 *
 * There is one of these per library, and a handle belongs to the library that made it: a canvas and
 * its tools keep theirs in a [PaintHome].
 */
internal class PaintNative private constructor(private val file: () -> String, private val searched: () -> List<Path>) {
    companion object {
        val cleaner: Cleaner = Cleaner.create()

        /** Engines 1 to 5, and everything that is no engine's: the tube catalogue, watercolour pigments, pencil grades. */
        val legacy = PaintNative({ PaintLibrary.fileName }, { PaintLibrary.searchedPaths })

        /** Engines 7 to 10 (the entry points of `media10.rs` are only here). */
        val newer = PaintNative({ PaintLibrary.newFileName }, { PaintLibrary.newSearchedPaths })

        /** The library that paints with [engine] (`null` or 0: the default). */
        fun of(engine: Int?): PaintNative = when (engine) {
            null, 0 -> legacy
            in PaintCanvas.engines -> if (engine >= 7) newer else legacy
            else -> error("paint: there is no paint engine $engine; the engines are ${PaintCanvas.engines.joinToString()}")
        }
    }

    /** Holds only the handle, never the owner, so the owner can be collected. */
    class Free(private val handle: MemorySegment, private val free: (MemorySegment) -> Unit) : Runnable {
        override fun run() = free(handle)
    }

    private val linker = Linker.nativeLinker()

    private val lookup: SymbolLookup by lazy {
        val path = searched().firstOrNull { it.exists() } ?: throw UnsatisfiedLinkError(
            "paint wrapper ${file()} is not built. ${PaintLibrary.HOW_TO_BUILD}\nLooked at: ${searched().joinToString(", ")}")
        SymbolLookup.libraryLookup(path, Arena.global())
    }

    private fun handle(name: String, d: FunctionDescriptor): MethodHandle = linker.downcallHandle(
        lookup.find(name).orElseThrow { UnsatisfiedLinkError("${file()} has no $name; rebuild it with ./gradlew buildPaintNative") }, d)

    private fun fn(name: String, ret: java.lang.foreign.MemoryLayout?, vararg args: java.lang.foreign.MemoryLayout) = lazy {
        handle(name, if (ret == null) FunctionDescriptor.ofVoid(*args) else FunctionDescriptor.of(ret, *args))
    }

    private val F = JAVA_FLOAT
    private val I = JAVA_INT
    private val A = ADDRESS
    private val L = JAVA_LONG

    private val lastErrorH by fn("field_paint_last_error", A)
    private val engineH by fn("field_paint_engine", I)
    private val canvasNewH by fn("field_paint_canvas_new", A, I, F, I, L, F, F, F, F)
    private val canvasFreeH by fn("field_paint_canvas_free", null, A)
    private val canvasSizeH by fn("field_paint_canvas_size", null, A, A, A)
    private val canvasCopyH by fn("field_paint_canvas_copy", A, A)
    private val brushNewH by fn("field_paint_brush_new", A, I, F, F, L)
    private val brushFreeH by fn("field_paint_brush_free", null, A)
    private val brushLoadH by fn("field_paint_brush_load", I, A, F, F, F, F, F, F, F, F)
    private val brushLoadKmH by fn("field_paint_brush_load_km", I, A, F, F, F, F, F, F, F, F)
    private val brushFullnessH by fn("field_paint_brush_fullness", F, A)
    private val dragH by fn("field_paint_drag", I, A, A, A, I, F, F, F, F, F, I, A, I)
    private val touchH by fn("field_paint_touch", I, A, A, F, F, F, F, F, F, F)
    private val glazeH by fn("field_paint_glaze", I, A, A, A, I, F, F, F, F, F, F)
    private val workH by fn("field_paint_work", I, A, A, A, I, F, I, F, F, F, F, F, F, F, F, F, F, F, F, F, I, F, I, F, L)
    private val outlineH by fn("field_paint_outline", I, A, A, A, I, I, I, F, F, F, L, A, A)
    private val freeFloatsH by fn("field_paint_free_floats", null, A, L)
    private val waitH by fn("field_paint_wait", I, A, F)
    private val dryH by fn("field_paint_dry", I, A)
    private val primeH by fn("field_paint_prime", I, A, F, F, F, F, F, F, F, L)
    private val crackH by fn("field_paint_crack", I, A, I, L)
    private val softnessH by fn("field_paint_pencil_softness", F, A)
    private val drawLineH by fn("field_paint_draw_line", F, A, I, F, F, A, I, A, I, F, I, I, L)
    private val sketchLineH by fn("field_paint_sketch_line", F, A, I, F, F, A, I, F, I, F, F, L)
    private val hatchH by fn("field_paint_hatch", F, A, I, F, F, A, A, I, F, F, F, F, L)
    private val eraseH by fn("field_paint_erase", I, A, A, A, I, F, F)
    private val fixH by fn("field_paint_fix_drawing", I, A)
    private val stippleH by fn("field_paint_stipple", I, A, A, A, I, F, F, F, F, F, F, F, F, F, F, F, F, I, L)
    private val tubesH by fn("field_paint_tubes", A)
    private val freeStringH by fn("field_paint_free_string", null, A)
    private val mixTubesH by fn("field_paint_mix_tubes", I, A, A, I, F, A)
    private val mixSpectralH by fn("field_paint_mix_spectral", I, A, A, I, A)
    private val renderH by fn("field_paint_render_argb", I, A, F, F, A, I)
    private val renderWetH by fn("field_paint_render_wet_argb", I, A, A, I)
    private val statsH by fn("field_paint_stats", I, A, A)
    private val saveH by fn("field_paint_save_png", I, A, A)
    private val saveStateH by fn("field_paint_save_state", I, A, A)
    private val loadStateH by fn("field_paint_load_state", A, A)

    // ---- upstream's later tools (tools.rs) ----
    private val D = JAVA_DOUBLE
    private val canvasNewV2H by fn("field_paint_canvas_new_v2", A, I, F, I, L, F, F, F, F, I)
    private val canvasEngineH by fn("field_paint_canvas_engine", I, A)
    private val strokeNoiseH by fn("field_paint_stroke_noise", I, A, I)
    private val strokeArcH by fn("field_paint_stroke_arc", I, A, A, I)
    private val warpH by fn("field_paint_warp", I, A, I, I, F, A, I)
    private val groundFinishH by fn("field_paint_ground_finish", I, A, F)
    private val brushNewV2H by fn("field_paint_brush_new_v2", A, I, F, L, I, A)
    private val brushConfigH by fn("field_paint_brush_config", I, A, A)
    private val brushLoadV2H by fn("field_paint_brush_load_v2", I, A, F, F, F, F, F, F, F, F, F, F, F, F, F, F, F, L)
    private val brushWipeH by fn("field_paint_brush_wipe", I, A, F)
    private val brushCarriedH by fn("field_paint_brush_carried_mm3", I, A, A, A)
    private val brushPaintH by fn("field_paint_brush_paint", I, A, A, A)
    private val spatterH by fn("field_paint_spatter", I, A, A, F, F, F, F, F, F, L)
    private val knifeNewH by fn("field_paint_knife_new", A, F)
    private val knifeFreeH by fn("field_paint_knife_free", null, A)
    private val knifeLoadH by fn("field_paint_knife_load", I, A, F, F, F, F, F, F, F, F, I, F, F, F)
    private val knifeWipeH by fn("field_paint_knife_wipe", I, A)
    private val knifeFullnessH by fn("field_paint_knife_fullness", F, A)
    private val knifePaintH by fn("field_paint_knife_paint", I, A, A, A)
    private val knifeDragH by fn("field_paint_knife_drag", I, A, A, A, I, F, F, F, I, F)
    private val ragNewH by fn("field_paint_rag_new", A, F, L)
    private val ragFreeH by fn("field_paint_rag_free", null, A)
    private val ragDipH by fn("field_paint_rag_dip", I, A, A, F)
    private val ragRefoldH by fn("field_paint_rag_refold", I, A, A)
    private val ragWipeH by fn("field_paint_rag_wipe", D, A, A, A, I, A, I, L)
    private val ragStateH by fn("field_paint_rag_state", I, A, A, A)
    private val renderLitH by fn("field_paint_render_lit_argb", I, A, F, F, F, I, A, I)
    private val statsV2H by fn("field_paint_stats_v2", I, A, A)
    private val freeBytesH by fn("field_paint_free_bytes", null, A, L)
    private val brushStateH by fn("field_paint_brush_state", I, A, A, A)
    private val brushFromStateH by fn("field_paint_brush_from_state", A, A, L)
    private val knifeStateH by fn("field_paint_knife_state", I, A, A, A)
    private val knifeFromStateH by fn("field_paint_knife_from_state", A, A, L)
    private val ragStateBytesH by fn("field_paint_rag_state_bytes", I, A, A, A)
    private val ragFromStateH by fn("field_paint_rag_from_state", A, A, L)

    // ---- water (water.rs) ----
    private val canvasNewPaperH by fn("field_paint_canvas_new_paper", A, I, F, A, L, F, I)
    private val mmPerUnitH by fn("field_paint_canvas_mm_per_unit", F, A)
    private val paperH by fn("field_paint_paper", I, A, A)
    private val tiltH by fn("field_paint_tilt", I, A, F, F, L)
    private val evaporationH by fn("field_paint_evaporation", I, A, F, L)
    private val waitSecondsH by fn("field_paint_wait_seconds", I, A, F)
    private val dispersionH by fn("field_paint_dispersion", I, A, F, L)
    private val marangoniH by fn("field_paint_marangoni", I, A, F, L)
    private val wbrushNewH by fn("field_paint_wbrush_new", A, A, F, F)
    private val wbrushFreeH by fn("field_paint_wbrush_free", null, A)
    private val wbrushLoadH by fn("field_paint_wbrush_load", I, A, A, A, A, I, F, F)
    private val wbrushBlotH by fn("field_paint_wbrush_blot", I, A, F)
    private val wbrushStateH by fn("field_paint_wbrush_state", I, A, A)
    private val wbrushStrokeH by fn("field_paint_wbrush_stroke", I, A, A, A, I, L, A)
    private val wbrushStateBytesH by fn("field_paint_wbrush_state_bytes", I, A, A, A)
    private val wbrushFromStateH by fn("field_paint_wbrush_from_state", A, A, L)
    private val waterDropH by fn("field_paint_water_drop", I, A, F, F, F, A, A, A, I, L)
    private val waterWashH by fn("field_paint_water_wash", I, A, A, A, I, F, F, A, A, A, I, L)
    private val waterStatsH by fn("field_paint_water_stats", I, A, A, I)
    private val waterSpeciesH by fn("field_paint_water_species", A, A)
    private val waterMapH by fn("field_paint_water_map", I, A, I, A, I)
    private val aqPigmentH by fn("field_paint_aq_pigment", I, A, A)
    private val aqPigmentNamesH by fn("field_paint_aq_pigment_names", A)
    private val aqPigmentMakeH by fn("field_paint_aq_pigment_make", I, F, F, F, F, F, F, F, F, F, A)
    private val kmLayersH by fn("field_paint_km_layers", I, A, A, I, A)

    // ---- the segmented brush (dynamic.rs) ----
    private val dbrushNewH by fn("field_paint_dbrush_new", A, A, I, F, A, I, I, L)
    private val dbrushFreeH by fn("field_paint_dbrush_free", null, A)
    private val dbrushSetH by fn("field_paint_dbrush_set", I, A, F, F, F, F, F, F)
    private val dbrushParamH by fn("field_paint_dbrush_param", I, A, A, F)
    private val dbrushVaryH by fn("field_paint_dbrush_vary", I, A, A, A, I)
    private val dbrushInfoH by fn("field_paint_dbrush_info", I, A, A)
    private val dbrushLoadH by fn("field_paint_dbrush_load", I, A, F, F, F, F, F, F, F, F, F, F, F, F, F, F, F, L)
    private val dbrushLoadWaterH by fn("field_paint_dbrush_load_water", I, A, A, A, A, A, I, F, F)
    private val dbrushStrokeH by fn("field_paint_dbrush_stroke", I, A, A, A, I, L, A)
    private val dbrushHairsH by fn("field_paint_dbrush_hairs", I, A, A, A, A)
    private val contactMapH by fn("field_paint_contact_map", I, A, A, I)
    private val dbrushStateH by fn("field_paint_dbrush_state", I, A, A, A)
    private val dbrushFromStateH by fn("field_paint_dbrush_from_state", A, A, L)
    private val foldPressH by fn("field_paint_fold_press", I, A, F, F, F, F, F, F, F, F, F, L, A)
    private val pressPeelH by fn("field_paint_press_peel", I, A, F, F, F, F, F, F, F, F, F, F, L, A)
    private val rubH by fn("field_paint_rub", I, A, A, I, F, F, L, A)
    private val blowH by fn("field_paint_blow", I, A, A, I, F, F, F, F, L, A)
    private val wetMm3H by fn("field_paint_wet_mm3", D, A)

    // ---- engines 7 to 10 only (media10.rs) ----
    private val canvasOptionsH by fn("field_paint_canvas_options", I, A, I)
    private val canvasFeaturesH by fn("field_paint_canvas_features", I, A)
    private val mixTubesV2H by fn("field_paint_mix_tubes_v2", I, A, A, I, I, I, F, A)
    private val dryColorH by fn("field_paint_dry_color", I, A, A, I, I, A)
    private val brushLoadTubesH by fn("field_paint_brush_load_tubes", I, A, A, A, I, I, I, F, F, F, F, F, F, F, F, F, L)
    private val dbrushLoadTubesH by fn("field_paint_dbrush_load_tubes", I, A, A, A, I, I, I, F, F, F, F, F, F, F, F, F, L)
    private val knifeLoadTubesH by fn("field_paint_knife_load_tubes", I, A, A, A, I, I, I, F, F, I, F, F, F)
    private val workTubesH by fn("field_paint_work_tubes", I, A, A, A, I, F, I, F, F, A, A, I, I, F, F, F, F, F, F, F, I, F, I, F, L)
    private val knifeNewV2H by fn("field_paint_knife_new_v2", A, F, I)
    private val brushTubesH by fn("field_paint_brush_tubes", A, A)
    private val knifeTubesH by fn("field_paint_knife_tubes", A, A)
    private val tubesAtH by fn("field_paint_tubes_at", A, A, F, F)
    private val stickNewH by fn("field_paint_stick_new", A, I, F, F, F, F, F, F)
    private val stickFreeH by fn("field_paint_stick_free", null, A)
    private val stickInfoH by fn("field_paint_stick_info", I, A, A)
    private val stickStateH by fn("field_paint_stick_state", I, A, A, A)
    private val stickFromStateH by fn("field_paint_stick_from_state", A, A, L)
    private val stickStrokeH by fn("field_paint_stick_stroke", I, A, A, A, I, A)
    private val smudgeH by fn("field_paint_smudge", I, A, A, I, F, F, F)
    private val smudgeAreaH by fn("field_paint_smudge_area", I, A, A, A, I, F, F, F, F, F, I, I)
    private val fixRegionH by fn("field_paint_fix_region", I, A, A, A, I, F)
    private val dustH by fn("field_paint_dust", D, A, A, A, I, F)
    private val blowDustH by fn("field_paint_blow_dust", D, A, F, F, F, F, F)
    private val tapH by fn("field_paint_tap", D, A, F)
    private val layMaskH by fn("field_paint_lay_mask", I, A, A, A, I, F, F, F, F, F)
    private val liftMaskH by fn("field_paint_lift_mask", I, A)
    private val sheetH by fn("field_paint_sheet", I, A)
    private val feelH by fn("field_paint_feel", A, A, F, F)

    private fun error(what: String): Nothing {
        val msg = (lastErrorH.invokeExact() as MemorySegment).reinterpret(Long.MAX_VALUE).getString(0)
        throw IllegalStateException("paint: $what failed: $msg")
    }

    private fun check(status: Int, what: String) { if (status < 0) error(what) }
    private fun check(drawn: Float, what: String): Double = if (drawn < 0f) error(what) else drawn.toDouble()
    private fun nonNull(p: MemorySegment, what: String): MemorySegment = if (p == MemorySegment.NULL) error(what) else p

    /** Rings packed as the wrapper's regions want them: all points, then each ring's size. */
    private fun Arena.rings(rings: List<FloatArray>?): Triple<MemorySegment, MemorySegment, Int> {
        if (rings.isNullOrEmpty()) return Triple(MemorySegment.NULL, MemorySegment.NULL, 0)
        val xy = FloatArray(rings.sumOf { it.size })
        var at = 0
        for (r in rings) { r.copyInto(xy, at); at += r.size }
        return Triple(allocateFrom(F, *xy), allocateFrom(I, *IntArray(rings.size) { rings[it].size / 2 }), rings.size)
    }

    fun engine(): Int = engineH.invokeExact() as Int

    fun canvasNew(w: Int, aspect: Float, style: Int, seed: Long, r: Float, g: Float, b: Float, sizeMm: Float): MemorySegment =
        nonNull(canvasNewH.invokeExact(w, aspect, style, seed, r, g, b, sizeMm) as MemorySegment, "creating a canvas")

    fun canvasFree(c: MemorySegment) { canvasFreeH.invokeExact(c) }

    fun canvasCopy(c: MemorySegment): MemorySegment = nonNull(canvasCopyH.invokeExact(c) as MemorySegment, "copying the canvas")

    fun canvasSize(c: MemorySegment): Pair<Int, Int> = Arena.ofConfined().use { a ->
        val w = a.allocate(I)
        val h = a.allocate(I)
        canvasSizeH.invokeExact(c, w, h)
        w.get(I, 0) to h.get(I, 0)
    }

    fun brushNew(kind: Int, width: Float, point: Float, seed: Long): MemorySegment =
        nonNull(brushNewH.invokeExact(kind, width, point, seed) as MemorySegment, "creating a brush")

    fun brushFree(b: MemorySegment) { brushFreeH.invokeExact(b) }

    fun brushLoad(b: MemorySegment, r: Float, g: Float, bl: Float, hiding: Float, stiff: Float, drying: Float, amount: Float, wipe: Float) =
        check(brushLoadH.invokeExact(b, r, g, bl, hiding, stiff, drying, amount, wipe) as Int, "loading the brush")

    fun brushLoadKm(b: MemorySegment, r: Float, g: Float, bl: Float, scatter: Float, stiff: Float, drying: Float, amount: Float, wipe: Float) =
        check(brushLoadKmH.invokeExact(b, r, g, bl, scatter, stiff, drying, amount, wipe) as Int, "loading the brush")

    fun brushFullness(b: MemorySegment): Float = brushFullnessH.invokeExact(b) as Float

    fun drag(c: MemorySegment, b: MemorySegment, xy: FloatArray, p0: Float, p1: Float, shake: Float,
             attack: Float, release: Float, along: Boolean, swell: List<Double>) = Arena.ofConfined().use { a ->
        val sw = if (swell.isEmpty()) MemorySegment.NULL else a.allocateFrom(F, *FloatArray(swell.size) { swell[it].toFloat() })
        check(dragH.invokeExact(c, b, a.allocateFrom(F, *xy), xy.size / 2, p0, p1, shake, attack, release,
            if (along) 1 else 0, sw, swell.size) as Int, "a stroke")
    }

    fun touch(c: MemorySegment, b: MemorySegment, x: Float, y: Float, p: Float, dx: Float, dy: Float, twist: Float, angle: Float) =
        check(touchH.invokeExact(c, b, x, y, p, dx, dy, twist, angle) as Int, "a touch")

    fun glaze(c: MemorySegment, rings: List<FloatArray>?, feather: Float, r: Float, g: Float, b: Float, hiding: Float, coats: Float) =
        Arena.ofConfined().use { a ->
            val (xy, sizes, n) = a.rings(rings)
            check(glazeH.invokeExact(c, xy, sizes, n, feather, r, g, b, hiding, coats) as Int, "a glaze")
        }

    fun work(c: MemorySegment, rings: List<FloatArray>, feather: Float, preset: Int, r: Float, g: Float, b: Float,
             hiding: Float, stiff: Float, angle: Float, angleJitter: Float, len0: Float, len1: Float, coverage: Float,
             p0: Float, p1: Float, cross: Float, order: Int, sweep: Float, clip: Int, width: Float, seed: Long) =
        Arena.ofConfined().use { a ->
            val (xy, sizes, n) = a.rings(rings)
            check(workH.invokeExact(c, xy, sizes, n, feather, preset, r, g, b, hiding, stiff, angle, angleJitter,
                len0, len1, coverage, p0, p1, cross, order, sweep, clip, width, seed) as Int, "working a region")
        }

    /** The outline's strokes, each as interleaved canvas-unit x, y. */
    fun outline(c: MemorySegment, b: MemorySegment?, xy: FloatArray, closed: Boolean, character: Int, amount: Float,
                pressure: Float, size: Float, seed: Long): List<FloatArray> = Arena.ofConfined().use { a ->
        val out = a.allocate(A)
        val len = a.allocate(L)
        check(outlineH.invokeExact(c, b ?: MemorySegment.NULL, a.allocateFrom(F, *xy), xy.size / 2, if (closed) 1 else 0,
            character, amount, pressure, size, seed, out, len) as Int, "an outline")
        val n = len.get(L, 0)
        val buf = out.get(A, 0).reinterpret(n * 4)
        try {
            val v = buf.toArray(F)
            val count = v[0].toInt()
            var at = 1 + count
            List(count) { i ->
                val k = 2 * v[1 + i].toInt()
                v.copyOfRange(at, at + k).also { at += k }
            }
        } finally {
            freeFloatsH.invokeExact(buf, n)
        }
    }

    fun waitMinutes(c: MemorySegment, minutes: Float) = check(waitH.invokeExact(c, minutes) as Int, "wait")

    fun dry(c: MemorySegment) = check(dryH.invokeExact(c) as Int, "dry")

    fun prime(c: MemorySegment, r: Float, g: Float, b: Float, hiding: Float, um: Float, stiff: Float, texture: Float, seed: Long) =
        check(primeH.invokeExact(c, r, g, b, hiding, um, stiff, texture, seed) as Int, "priming")

    fun crack(c: MemorySegment, kind: Int, seed: Long) = check(crackH.invokeExact(c, kind, seed) as Int, "craquelure")

    fun pencilSoftness(grade: String): Double = Arena.ofConfined().use { a ->
        val s = softnessH.invokeExact(a.allocateFrom(grade)) as Float
        require(!s.isNaN()) { "\"$grade\" is not a pencil grade; try 9H .. H, F, HB, B .. 9B" }
        s.toDouble()
    }

    private fun Arena.floats(v: List<Double>): MemorySegment = allocateFrom(F, *FloatArray(v.size) { v[it].toFloat() })

    fun drawLine(c: MemorySegment, p: Pencil, xy: FloatArray, profile: List<Double>, tremor: Float, smooth: Boolean, ruler: Boolean, seed: Long): Double =
        Arena.ofConfined().use { a ->
            check(drawLineH.invokeExact(c, p.medium.code, p.softness.toFloat(), p.worn.toFloat(), a.allocateFrom(F, *xy), xy.size / 2,
                a.floats(profile), profile.size, tremor, if (smooth) 1 else 0, if (ruler) 1 else 0, seed) as Float, "drawing a line")
        }

    fun sketchLine(c: MemorySegment, p: Pencil, xy: FloatArray, pressure: Float, passes: Int, wander: Float, tremor: Float, seed: Long): Double =
        Arena.ofConfined().use { a ->
            check(sketchLineH.invokeExact(c, p.medium.code, p.softness.toFloat(), p.worn.toFloat(), a.allocateFrom(F, *xy), xy.size / 2,
                pressure, passes, wander, tremor, seed) as Float, "sketching a line")
        }

    fun hatch(c: MemorySegment, p: Pencil, rings: List<FloatArray>, angle: Float, spacing: Float, length: Float, pressure: Float, seed: Long): Double =
        Arena.ofConfined().use { a ->
            val (xy, sizes, n) = a.rings(rings)
            check(hatchH.invokeExact(c, p.medium.code, p.softness.toFloat(), p.worn.toFloat(), xy, sizes, n,
                angle, spacing, length, pressure, seed) as Float, "hatching")
        }

    fun erase(c: MemorySegment, rings: List<FloatArray>, feather: Float, strength: Float) = Arena.ofConfined().use { a ->
        val (xy, sizes, n) = a.rings(rings)
        check(eraseH.invokeExact(c, xy, sizes, n, feather, strength) as Int, "erasing")
    }

    fun fixDrawing(c: MemorySegment) = check(fixH.invokeExact(c) as Int, "fixative")

    fun stipple(c: MemorySegment, rings: List<FloatArray>, feather: Float, size: Float, coverage: Float, r: Float, g: Float, b: Float,
                hiding: Float, stiff: Float, p0: Float, p1: Float, cluster: Float, drag: Float, dipEvery: Int, seed: Long) =
        Arena.ofConfined().use { a ->
            val (xy, sizes, n) = a.rings(rings)
            check(stippleH.invokeExact(c, xy, sizes, n, feather, size, coverage, r, g, b, hiding, stiff, p0, p1,
                cluster, drag, dipEvery, seed) as Int, "stippling")
        }

    fun tubes(): String {
        val p = nonNull(tubesH.invokeExact() as MemorySegment, "listing tubes")
        try {
            return p.reinterpret(Long.MAX_VALUE).getString(0)
        } finally {
            freeStringH.invokeExact(p)
        }
    }

    /** `[r, g, b (linear), scatter, stiff, drying]` of the pile. */
    fun mixTubes(tubes: Map<String, Double>, medium: Float): FloatArray = Arena.ofConfined().use { a ->
        require(tubes.isNotEmpty()) { "mix at least one tube" }
        require(tubes.keys.none { '\n' in it }) { "tube names cannot contain newlines" }
        val out = a.allocate(F, 6)
        check(mixTubesH.invokeExact(a.allocateFrom(tubes.keys.joinToString("\n")), a.floats(tubes.values.toList()),
            tubes.size, medium, out) as Int, "mixing tubes")
        out.toArray(F)
    }

    fun mixSpectral(rgb: FloatArray, weights: FloatArray): FloatArray = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 3)
        check(mixSpectralH.invokeExact(a.allocateFrom(F, *rgb), a.allocateFrom(F, *weights), weights.size, out) as Int, "spectral mix")
        out.toArray(F)
    }

    fun renderArgb(c: MemorySegment, pixels: Int, relief: Float, gloss: Float): IntArray = Arena.ofConfined().use { a ->
        val out = a.allocate(I, pixels.toLong())
        check(renderH.invokeExact(c, relief, gloss, out, pixels) as Int, "render")
        out.toArray(I)
    }

    /** `[moved mm³, lifted mm³]`: `paint::field::squish`, `Canvas::fold_press`. */
    fun foldPress(c: MemorySegment, px: Float, py: Float, dx: Float, dy: Float, pressure: Float, transfer: Float, spread: Float,
                  peel: Float, ridge: Float, seed: Long): DoubleArray = Arena.ofConfined().use { a ->
        val out = a.allocate(D, 2)
        check(foldPressH.invokeExact(c, px, py, dx, dy, pressure, transfer, spread, peel, ridge, seed, out) as Int, "folding the canvas")
        out.toArray(D)
    }

    /** `[moved mm³, lifted mm³]`: `Canvas::press_peel`. */
    fun pressPeel(c: MemorySegment, x: Float, y: Float, radius: Float, pressure: Float, spread: Float, dx: Float, dy: Float,
                  take: Float, peel: Float, ridge: Float, seed: Long): DoubleArray = Arena.ofConfined().use { a ->
        val out = a.allocate(D, 2)
        check(pressPeelH.invokeExact(c, x, y, radius, pressure, spread, dx, dy, take, peel, ridge, seed, out) as Int, "pressing a plate")
        out.toArray(D)
    }

    /** `[moved mm³, branching, stations]`: `Canvas::blow` (`paint::field::fingers`); NaN [contrast] means from the paint. */
    fun blow(c: MemorySegment, xy: FloatArray, radius: Float, pressure: Float, contrast: Float, tendril: Float, seed: Long): DoubleArray =
        Arena.ofConfined().use { a ->
            val out = a.allocate(D, 3)
            check(blowH.invokeExact(c, a.allocateFrom(F, *xy), xy.size / 2, radius, pressure, contrast, tendril, seed, out) as Int, "blowing")
            out.toArray(D)
        }

    /** `[moved mm³, lifted mm³]`: `Canvas::rub`. */
    fun rub(c: MemorySegment, xy: FloatArray, radius: Float, pressure: Float, seed: Long): DoubleArray = Arena.ofConfined().use { a ->
        val out = a.allocate(D, 2)
        check(rubH.invokeExact(c, a.allocateFrom(F, *xy), xy.size / 2, radius, pressure, seed, out) as Int, "rubbing")
        out.toArray(D)
    }

    fun wetMm3(c: MemorySegment): Double = (wetMm3H.invokeExact(c) as Double).also { if (it < 0) error("measuring the wet paint") }

    fun renderWetArgb(c: MemorySegment, pixels: Int): IntArray = Arena.ofConfined().use { a ->
        val out = a.allocate(I, pixels.toLong())
        check(renderWetH.invokeExact(c, out, pixels) as Int, "render")
        out.toArray(I)
    }

    fun stats(c: MemorySegment): PaintStats = Arena.ofConfined().use { a ->
        val out = a.allocate(JAVA_DOUBLE, 6)
        check(statsH.invokeExact(c, out) as Int, "stats")
        val v = out.toArray(JAVA_DOUBLE)
        PaintStats(v[0], v[1], v[2], v[3], v[4], v[5])
    }

    fun savePng(c: MemorySegment, path: String) = Arena.ofConfined().use { a ->
        check(saveH.invokeExact(c, a.allocateFrom(path)) as Int, "saving $path")
    }

    fun saveState(c: MemorySegment, path: String) = Arena.ofConfined().use { a ->
        check(saveStateH.invokeExact(c, a.allocateFrom(path)) as Int, "saving $path")
    }

    fun loadState(path: String): MemorySegment = Arena.ofConfined().use { a ->
        nonNull(loadStateH.invokeExact(a.allocateFrom(path)) as MemorySegment, "loading $path")
    }

    // ---- upstream's later tools ----

    fun canvasNewV2(w: Int, aspect: Float, style: Int, seed: Long, r: Float, g: Float, b: Float, sizeMm: Float, engine: Int): MemorySegment =
        nonNull(canvasNewV2H.invokeExact(w, aspect, style, seed, r, g, b, sizeMm, engine) as MemorySegment, "creating a canvas")

    fun strokeNoise(c: MemorySegment, noise: Int) = check(strokeNoiseH.invokeExact(c, noise) as Int, "keying a stroke's noise")
    fun warp(c: MemorySegment, columns: Int, rows: Int, cell: Float, at: FloatArray?, ground: Boolean) = Arena.ofConfined().use { a ->
        check(warpH.invokeExact(c, columns, rows, cell, at?.let { a.allocateFrom(F, *it) } ?: MemorySegment.NULL, if (ground) 1 else 0) as Int, "warping the canvas")
    }
    fun strokeArc(c: MemorySegment, arcMm: FloatArray) = Arena.ofConfined().use { a ->
        check(strokeArcH.invokeExact(c, a.allocateFrom(F, *arcMm), arcMm.size) as Int, "giving a stroke its length")
    }
    fun canvasEngine(c: MemorySegment): Int = (canvasEngineH.invokeExact(c) as Int).also { if (it < 0) error("reading the engine") }

    fun groundFinish(c: MemorySegment, absorbent: Float) = check(groundFinishH.invokeExact(c, absorbent) as Int, "finishing the ground")

    /** [cfg] is the 11 construction values of `field_paint_brush_new_v2`, NaN for the preset's. */
    fun brushNewV2(kind: Int, width: Float, seed: Long, engine: Int, cfg: FloatArray): MemorySegment = Arena.ofConfined().use { a ->
        require(cfg.size == 12)
        nonNull(brushNewV2H.invokeExact(kind, width, seed, engine, a.allocateFrom(F, *cfg)) as MemorySegment, "creating a brush")
    }

    /** kind, width, bristles, length, stiffness, hair, run, lay, pickup, push, splay, ragged, point, tooth. */
    fun brushConfig(b: MemorySegment): FloatArray = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 14)
        check(brushConfigH.invokeExact(b, out) as Int, "reading the brush")
        out.toArray(F)
    }

    fun brushLoadV2(b: MemorySegment, r: Float, g: Float, bl: Float, hiding: Float, scatter: Float, stiff: Float, drying: Float,
                    amount: Float, wipe: Float, thinner: Float, turps: Float, oil: Float, side: Float, share: Float, streak: Float, partSeed: Long) =
        check(brushLoadV2H.invokeExact(b, r, g, bl, hiding, scatter, stiff, drying, amount, wipe, thinner, turps, oil,
            side, share, streak, partSeed) as Int, "loading the brush")

    fun brushWipe(b: MemorySegment, fraction: Float) = check(brushWipeH.invokeExact(b, fraction) as Int, "wiping the brush")

    fun brushCarried(c: MemorySegment, b: MemorySegment): DoubleArray = Arena.ofConfined().use { a ->
        val out = a.allocate(D, 2)
        check(brushCarriedH.invokeExact(c, b, out) as Int, "measuring the brush")
        out.toArray(D)
    }

    /** `[r, g, b (linear), mm³]` of the paint in the brush, or null when it is clean. */
    fun brushPaint(c: MemorySegment, b: MemorySegment): FloatArray? = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 4)
        val st = brushPaintH.invokeExact(c, b, out) as Int
        check(st, "reading the brush's paint")
        if (st == 0) null else out.toArray(F)
    }

    fun spatter(c: MemorySegment, b: MemorySegment, x: Float, y: Float, tx: Float, ty: Float, spread: Float, force: Float, seed: Long): Int =
        (spatterH.invokeExact(c, b, x, y, tx, ty, spread, force, seed) as Int).also { check(it, "spatter") }

    fun knifeNew(width: Float): MemorySegment = nonNull(knifeNewH.invokeExact(width) as MemorySegment, "making a knife")
    fun knifeFree(k: MemorySegment) { knifeFreeH.invokeExact(k) }
    fun knifeLoad(k: MemorySegment, r: Float, g: Float, b: Float, hiding: Float, scatter: Float, stiff: Float, drying: Float,
                  amount: Float, wipe: Boolean, thinner: Float, turps: Float, oil: Float) =
        check(knifeLoadH.invokeExact(k, r, g, b, hiding, scatter, stiff, drying, amount, if (wipe) 1 else 0, thinner, turps, oil) as Int, "loading the knife")
    fun knifeWipe(k: MemorySegment) = check(knifeWipeH.invokeExact(k) as Int, "wiping the knife")
    fun knifeFullness(k: MemorySegment): Float = knifeFullnessH.invokeExact(k) as Float
    fun knifePaint(c: MemorySegment, k: MemorySegment): FloatArray? = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 4)
        val st = knifePaintH.invokeExact(c, k, out) as Int
        check(st, "reading the knife's paint")
        if (st == 0) null else out.toArray(F)
    }
    fun knifeDrag(c: MemorySegment, k: MemorySegment, xy: FloatArray, p0: Float, p1: Float, angle: Float, lay: Boolean, lift: Float) =
        Arena.ofConfined().use { a ->
            check(knifeDragH.invokeExact(c, k, a.allocateFrom(F, *xy), xy.size / 2, p0, p1, angle, if (lay) 1 else 0, lift) as Int, "a knife stroke")
        }

    fun ragNew(width: Float, seed: Long): MemorySegment = nonNull(ragNewH.invokeExact(width, seed) as MemorySegment, "making a rag")
    fun ragFree(g: MemorySegment) { ragFreeH.invokeExact(g) }
    fun ragDip(c: MemorySegment, g: MemorySegment, amount: Float) = check(ragDipH.invokeExact(c, g, amount) as Int, "dipping the rag")
    fun ragRefold(c: MemorySegment, g: MemorySegment) = check(ragRefoldH.invokeExact(c, g) as Int, "refolding the rag")
    fun ragWipe(c: MemorySegment, g: MemorySegment, xy: FloatArray, pressure: List<Double>, seed: Long): Double = Arena.ofConfined().use { a ->
        val pr = if (pressure.isEmpty()) MemorySegment.NULL else a.floats(pressure)
        val got = ragWipeH.invokeExact(c, g, a.allocateFrom(F, *xy), xy.size / 2, pr, pressure.size, seed) as Double
        if (got.isNaN()) error("a wipe") else got
    }
    /** load, soaked, damp. */
    fun ragState(c: MemorySegment, g: MemorySegment): FloatArray = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 3)
        check(ragStateH.invokeExact(c, g, out) as Int, "reading the rag")
        out.toArray(F)
    }

    fun renderLitArgb(c: MemorySegment, pixels: Int, azimuth: Float, elevation: Float, strength: Float, dried: Boolean): IntArray =
        Arena.ofConfined().use { a ->
            val out = a.allocate(I, pixels.toLong())
            check(renderLitH.invokeExact(c, azimuth, elevation, strength, if (dried) 1 else 0, out, pixels) as Int, "render")
            out.toArray(I)
        }

    fun statsV2(c: MemorySegment): PaintStats = Arena.ofConfined().use { a ->
        val out = a.allocate(D, 9)
        check(statsV2H.invokeExact(c, out) as Int, "stats")
        val v = out.toArray(D)
        PaintStats(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8].toInt())
    }

    private fun bytes(what: String, call: (MemorySegment, MemorySegment) -> Int): ByteArray = Arena.ofConfined().use { a ->
        val out = a.allocate(A)
        val len = a.allocate(L)
        check(call(out, len), what)
        val n = len.get(L, 0)
        val buf = out.get(A, 0).reinterpret(n)
        try { buf.toArray(java.lang.foreign.ValueLayout.JAVA_BYTE) } finally { freeBytesH.invokeExact(buf, n) }
    }

    private fun fromBytes(bytes: ByteArray, what: String, call: (MemorySegment, Long) -> MemorySegment): MemorySegment = Arena.ofConfined().use { a ->
        nonNull(call(a.allocateFrom(java.lang.foreign.ValueLayout.JAVA_BYTE, *bytes), bytes.size.toLong()), what)
    }

    fun brushState(b: MemorySegment): ByteArray = bytes("saving the brush") { o, l -> brushStateH.invokeExact(b, o, l) as Int }
    fun brushFromState(bytes: ByteArray): MemorySegment = fromBytes(bytes, "restoring a brush") { p, n -> brushFromStateH.invokeExact(p, n) as MemorySegment }
    fun knifeState(k: MemorySegment): ByteArray = bytes("saving the knife") { o, l -> knifeStateH.invokeExact(k, o, l) as Int }
    fun knifeFromState(bytes: ByteArray): MemorySegment = fromBytes(bytes, "restoring a knife") { p, n -> knifeFromStateH.invokeExact(p, n) as MemorySegment }
    fun ragStateBytes(g: MemorySegment): ByteArray = bytes("saving the rag") { o, l -> ragStateBytesH.invokeExact(g, o, l) as Int }
    fun ragFromState(bytes: ByteArray): MemorySegment = fromBytes(bytes, "restoring a rag") { p, n -> ragFromStateH.invokeExact(p, n) as MemorySegment }

    // ---- water ----

    fun canvasNewPaper(w: Int, aspect: Float, paper: String, seed: Long, sizeMm: Float, engine: Int): MemorySegment = Arena.ofConfined().use { a ->
        nonNull(canvasNewPaperH.invokeExact(w, aspect, a.allocateFrom(paper), seed, sizeMm, engine) as MemorySegment, "making a sheet of $paper")
    }

    fun mmPerUnit(c: MemorySegment): Float = mmPerUnitH.invokeExact(c) as Float

    /** The paper's 12 values, or null when the canvas has no water. */
    fun paper(c: MemorySegment): FloatArray? = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 12)
        val st = paperH.invokeExact(c, out) as Int
        check(st, "reading the paper")
        if (st == 0) null else out.toArray(F)
    }

    fun tilt(c: MemorySegment, degrees: Float, direction: Float, seed: Long) = check(tiltH.invokeExact(c, degrees, direction, seed) as Int, "tilting")
    fun evaporation(c: MemorySegment, umS: Float, seed: Long) = check(evaporationH.invokeExact(c, umS, seed) as Int, "setting evaporation")
    fun dispersion(c: MemorySegment, v: Float, seed: Long) = check(dispersionH.invokeExact(c, v, seed) as Int, "setting dispersion")
    fun marangoni(c: MemorySegment, v: Float, seed: Long) = check(marangoniH.invokeExact(c, v, seed) as Int, "setting the surface tension drop")
    fun waitSeconds(c: MemorySegment, s: Float) = check(waitSecondsH.invokeExact(c, s) as Int, "waiting")

    fun wbrushNew(c: MemorySegment, width: Float, capacity: Float): MemorySegment = nonNull(wbrushNewH.invokeExact(c, width, capacity) as MemorySegment, "making a watercolour brush")
    fun wbrushFree(b: MemorySegment) { wbrushFreeH.invokeExact(b) }

    private class Pig(val names: MemorySegment, val params: MemorySegment, val conc: MemorySegment, val n: Int)
    private fun Arena.pig(paint: WaterPaint): Pig {
        val ps = paint.pigments.entries.toList()
        if (ps.isEmpty()) return Pig(allocateFrom(""), MemorySegment.NULL, MemorySegment.NULL, 0)
        require(ps.none { '\n' in it.key.name }) { "pigment names cannot contain newlines" }
        val params = FloatArray(8 * ps.size)
        ps.forEachIndexed { i, e -> e.key.params().copyInto(params, 8 * i) }
        return Pig(allocateFrom(ps.joinToString("\n") { it.key.name }), allocateFrom(F, *params),
            allocateFrom(F, *FloatArray(ps.size) { ps[it].value.toFloat() }), ps.size)
    }

    fun wbrushLoad(b: MemorySegment, paint: WaterPaint, fill: Float, wipe: Float) = Arena.ofConfined().use { a ->
        val p = a.pig(paint)
        check(wbrushLoadH.invokeExact(b, p.names, p.params, p.conc, p.n, fill, wipe) as Int, "loading the brush")
    }
    fun wbrushBlot(b: MemorySegment, share: Float) = check(wbrushBlotH.invokeExact(b, share) as Int, "blotting the brush")
    fun wbrushState(b: MemorySegment): FloatArray = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 4)
        check(wbrushStateH.invokeExact(b, out) as Int, "reading the brush")
        out.toArray(F)
    }
    /** [xytp] is x, y, t, pressure per sample; returns laid mm³, taken mm³, laid µg, taken µg, seconds. */
    fun wbrushStroke(c: MemorySegment, b: MemorySegment, xytp: FloatArray, seed: Long): DoubleArray = Arena.ofConfined().use { a ->
        val out = a.allocate(D, 5)
        check(wbrushStrokeH.invokeExact(c, b, a.allocateFrom(F, *xytp), xytp.size / 4, seed, out) as Int, "a watercolour stroke")
        out.toArray(D)
    }
    fun wbrushStateBytes(b: MemorySegment): ByteArray = bytes("saving the brush") { o, l -> wbrushStateBytesH.invokeExact(b, o, l) as Int }
    fun wbrushFromState(bytes: ByteArray): MemorySegment = fromBytes(bytes, "restoring a watercolour brush") { p, n -> wbrushFromStateH.invokeExact(p, n) as MemorySegment }

    fun waterDrop(c: MemorySegment, x: Float, y: Float, volume: Float, paint: WaterPaint, seed: Long) = Arena.ofConfined().use { a ->
        val p = a.pig(paint)
        check(waterDropH.invokeExact(c, x, y, volume, p.names, p.params, p.conc, p.n, seed) as Int, "a drop")
    }
    fun waterWash(c: MemorySegment, rings: List<FloatArray>, feather: Float, um: Float, paint: WaterPaint, seed: Long) = Arena.ofConfined().use { a ->
        val (xy, sizes, n) = a.rings(rings)
        val p = a.pig(paint)
        check(waterWashH.invokeExact(c, xy, sizes, n, feather, um, p.names, p.params, p.conc, p.n, seed) as Int, "a wash")
    }
    fun waterStats(c: MemorySegment): WaterLedger? = Arena.ofConfined().use { a ->
        val out = a.allocate(D, 9 + 9 * 8)
        val n = waterStatsH.invokeExact(c, out, 9 + 9 * 8) as Int
        check(n, "reading the water")
        if (n == 0) return@use null
        val v = out.toArray(D)
        val names = (waterSpeciesH.invokeExact(c) as MemorySegment).let { p ->
            nonNull(p, "naming the pigments")
            try { p.reinterpret(Long.MAX_VALUE).getString(0) } finally { freeStringH.invokeExact(p) }
        }.split('\n')
        val pigments = (0 until v[8].toInt()).map { k ->
            val o = 9 + 9 * k
            PigmentLedger(names.getOrElse(k) { "?" }, v[o], v[o + 1], v[o + 2], v[o + 3], v[o + 4], v[o + 5], v[o + 6], v[o + 7], v[o + 8])
        }
        WaterLedger(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], pigments)
    }
    fun waterMap(c: MemorySegment, which: Int, pixels: Int): FloatArray? = Arena.ofConfined().use { a ->
        val out = a.allocate(F, pixels.toLong())
        val n = waterMapH.invokeExact(c, which, out, pixels) as Int
        check(n, "a water map")
        if (n == 0) null else out.toArray(F)
    }
    fun aqPigment(name: String): FloatArray? = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 8)
        val st = aqPigmentH.invokeExact(a.allocateFrom(name), out) as Int
        check(st, "a pigment")
        if (st == 0) null else out.toArray(F)
    }
    fun aqPigmentNames(): List<String> {
        val p = nonNull(aqPigmentNamesH.invokeExact() as MemorySegment, "listing pigments")
        try { return p.reinterpret(Long.MAX_VALUE).getString(0).split('\n') } finally { freeStringH.invokeExact(p) }
    }
    fun aqPigmentMake(r: Float, g: Float, b: Float, strength: Float, opacity: Float, density: Float, diameter: Float, stain: Float, lift: Float): FloatArray =
        Arena.ofConfined().use { a ->
            val out = a.allocate(F, 8)
            check(aqPigmentMakeH.invokeExact(r, g, b, strength, opacity, density, diameter, stain, lift, out) as Int, "making a pigment")
            out.toArray(F)
        }

    /** The engine's own Kubelka–Munk layers, four floats of [optics] and three of [grounds] each: what [ShaderPigments] is checked against. */
    fun kmLayers(optics: FloatArray, grounds: FloatArray): FloatArray = Arena.ofConfined().use { a ->
        val n = optics.size / 4
        require(grounds.size == 3 * n && optics.size == 4 * n)
        val out = a.allocate(F, 3L * n)
        check(kmLayersH.invokeExact(a.allocateFrom(F, *optics), a.allocateFrom(F, *grounds), n, out) as Int, "laying layers")
        out.toArray(F)
    }

    // ---- the segmented brush ----

    fun dbrushNew(c: MemorySegment, kind: Int, width: Float, cfg: FloatArray, hairs: Int, segs: Int, seed: Long): MemorySegment = Arena.ofConfined().use { a ->
        require(cfg.size == 12)
        nonNull(dbrushNewH.invokeExact(c, kind, width, a.allocateFrom(F, *cfg), hairs, segs, seed) as MemorySegment, "making a segmented brush")
    }
    fun dbrushFree(b: MemorySegment) { dbrushFreeH.invokeExact(b) }
    fun dbrushVary(b: MemorySegment, name: String, values: FloatArray) = Arena.ofConfined().use { a ->
        check(dbrushVaryH.invokeExact(b, a.allocateFrom(name), a.allocateFrom(F, *values), values.size) as Int, "varying the brush's $name")
    }

    fun dbrushParam(b: MemorySegment, name: String, value: Float) = Arena.ofConfined().use { a ->
        check(dbrushParamH.invokeExact(b, a.allocateFrom(name), value) as Int, "setting the brush's $name")
    }

    fun dbrushSet(b: MemorySegment, muS: Float, muK: Float, yieldRad: Float, plastic: Float, recover: Float, cohesion: Float) =
        check(dbrushSetH.invokeExact(b, muS, muK, yieldRad, plastic, recover, cohesion) as Int, "setting the brush")
    fun dbrushInfo(b: MemorySegment): FloatArray = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 14)
        check(dbrushInfoH.invokeExact(b, out) as Int, "reading the brush")
        out.toArray(F)
    }
    fun dbrushLoad(b: MemorySegment, r: Float, g: Float, bl: Float, hiding: Float, scatter: Float, stiff: Float, drying: Float,
                   amount: Float, wipe: Float, thinner: Float, turps: Float, oil: Float, side: Float, share: Float, streak: Float, partSeed: Long) =
        check(dbrushLoadH.invokeExact(b, r, g, bl, hiding, scatter, stiff, drying, amount, wipe, thinner, turps, oil, side, share, streak, partSeed) as Int, "loading the brush")
    fun dbrushLoadWater(c: MemorySegment, b: MemorySegment, paint: WaterPaint, fill: Float, wipe: Float) = Arena.ofConfined().use { a ->
        val p = a.pig(paint)
        check(dbrushLoadWaterH.invokeExact(c, b, p.names, p.params, p.conc, p.n, fill, wipe) as Int, "loading the brush with watercolour")
    }
    /** [samples] is x, y, t, pressure, tilt, azimuth, roll per sample (radians). */
    fun dbrushStroke(c: MemorySegment, b: MemorySegment, samples: FloatArray, seed: Long): DoubleArray = Arena.ofConfined().use { a ->
        val out = a.allocate(D, 8)
        check(dbrushStrokeH.invokeExact(c, b, a.allocateFrom(F, *samples), samples.size / 7, seed, out) as Int, "a segmented stroke")
        out.toArray(D)
    }
    fun dbrushHairs(c: MemorySegment, b: MemorySegment): FloatArray = Arena.ofConfined().use { a ->
        val out = a.allocate(A)
        val len = a.allocate(L)
        check(dbrushHairsH.invokeExact(c, b, out, len) as Int, "reading the hairs")
        val n = len.get(L, 0)
        val buf = out.get(A, 0).reinterpret(n * 4)
        try { buf.toArray(F) } finally { freeFloatsH.invokeExact(buf, n) }
    }
    fun contactMap(c: MemorySegment, pixels: Int): FloatArray? = Arena.ofConfined().use { a ->
        val out = a.allocate(F, pixels.toLong())
        val n = contactMapH.invokeExact(c, out, pixels) as Int
        check(n, "the contact map")
        if (n == 0) null else out.toArray(F)
    }
    fun dbrushState(b: MemorySegment): ByteArray = bytes("saving the brush") { o, l -> dbrushStateH.invokeExact(b, o, l) as Int }
    fun dbrushFromState(bytes: ByteArray): MemorySegment = fromBytes(bytes, "restoring a segmented brush") { p, n -> dbrushFromStateH.invokeExact(p, n) as MemorySegment }

    // ---- engines 7 to 10 only ----

    private fun text(p: MemorySegment, what: String): String {
        nonNull(p, what)
        try { return p.reinterpret(Long.MAX_VALUE).getString(0) } finally { freeStringH.invokeExact(p) }
    }

    /** `name\tshare` a line, as a map. */
    private fun shares(p: MemorySegment, what: String): Map<String, Double> =
        text(p, what).lines().filter { it.isNotBlank() }.associate { l -> l.substringBefore('\t') to l.substringAfter('\t').toDouble() }

    private class Pile(val names: MemorySegment, val parts: MemorySegment, val n: Int)
    private fun Arena.pile(tubes: Map<String, Double>): Pile {
        require(tubes.isNotEmpty()) { "mix at least one tube" }
        require(tubes.keys.none { '\n' in it }) { "tube names cannot contain newlines" }
        return Pile(allocateFrom(tubes.keys.joinToString("\n")), floats(tubes.values.toList()), tubes.size)
    }

    fun canvasOptions(c: MemorySegment, bits: Int) = check(canvasOptionsH.invokeExact(c, bits) as Int, "choosing the paint's features")
    fun canvasFeatures(c: MemorySegment): Int = (canvasFeaturesH.invokeExact(c) as Int).also { check(it, "reading the paint's features") }

    /** `[r, g, b (linear), scatter, stiff, drying]` of the pile, as [engine] mixes it. */
    fun mixTubesV2(tubes: Map<String, Double>, engine: Int, bits: Int, medium: Float): FloatArray = Arena.ofConfined().use { a ->
        val p = a.pile(tubes); val out = a.allocate(F, 6)
        check(mixTubesV2H.invokeExact(p.names, p.parts, p.n, engine, bits, medium, out) as Int, "mixing tubes")
        out.toArray(F)
    }

    fun dryColor(tubes: Map<String, Double>, engine: Int): FloatArray = Arena.ofConfined().use { a ->
        val p = a.pile(tubes); val out = a.allocate(F, 3)
        check(dryColorH.invokeExact(p.names, p.parts, p.n, engine, out) as Int, "mixing dry pigments")
        out.toArray(F)
    }

    fun brushLoadTubes(b: MemorySegment, tubes: Map<String, Double>, engine: Int, bits: Int, medium: Float, amount: Float, wipe: Float,
                       thinner: Float, turps: Float, oil: Float, side: Float, share: Float, streak: Float, partSeed: Long) = Arena.ofConfined().use { a ->
        val p = a.pile(tubes)
        check(brushLoadTubesH.invokeExact(b, p.names, p.parts, p.n, engine, bits, medium, amount, wipe, thinner, turps, oil, side, share, streak, partSeed) as Int, "loading the brush")
    }

    fun dbrushLoadTubes(b: MemorySegment, tubes: Map<String, Double>, engine: Int, bits: Int, medium: Float, amount: Float, wipe: Float,
                        thinner: Float, turps: Float, oil: Float, side: Float, share: Float, streak: Float, partSeed: Long) = Arena.ofConfined().use { a ->
        val p = a.pile(tubes)
        check(dbrushLoadTubesH.invokeExact(b, p.names, p.parts, p.n, engine, bits, medium, amount, wipe, thinner, turps, oil, side, share, streak, partSeed) as Int, "loading the brush")
    }

    fun knifeLoadTubes(k: MemorySegment, tubes: Map<String, Double>, engine: Int, bits: Int, medium: Float, amount: Float, wipe: Boolean) = Arena.ofConfined().use { a ->
        val p = a.pile(tubes)
        check(knifeLoadTubesH.invokeExact(k, p.names, p.parts, p.n, engine, bits, medium, amount, if (wipe) 1 else 0, 0f, 0f, 1f) as Int, "loading the knife")
    }

    fun workTubes(c: MemorySegment, rings: List<FloatArray>, feather: Float, preset: Int, tubes: Map<String, Double>, bits: Int, medium: Float,
                  angle: Float, angleJitter: Float, len0: Float, len1: Float, coverage: Float,
                  p0: Float, p1: Float, cross: Float, order: Int, sweep: Float, clip: Int, width: Float, seed: Long) = Arena.ofConfined().use { a ->
        val (xy, sizes, n) = a.rings(rings)
        val p = a.pile(tubes)
        check(workTubesH.invokeExact(c, xy, sizes, n, feather, preset, angle, angleJitter, p.names, p.parts, p.n, bits, medium,
            len0, len1, coverage, p0, p1, cross, order, sweep, clip, width, seed) as Int, "working a region")
    }

    fun knifeNewV2(width: Float, engine: Int): MemorySegment = nonNull(knifeNewV2H.invokeExact(width, engine) as MemorySegment, "making a knife")

    fun brushTubes(b: MemorySegment): Map<String, Double> = shares(brushTubesH.invokeExact(b) as MemorySegment, "reading the brush's paint")
    fun knifeTubes(k: MemorySegment): Map<String, Double> = shares(knifeTubesH.invokeExact(k) as MemorySegment, "reading the knife's paint")
    fun tubesAt(c: MemorySegment, x: Float, y: Float): Map<String, Double> = shares(tubesAtH.invokeExact(c, x, y) as MemorySegment, "reading the paint")

    fun stickNew(kind: Int, r: Float, g: Float, b: Float, soft: Float, size: Float, length: Float): MemorySegment =
        nonNull(stickNewH.invokeExact(kind, r, g, b, soft, size, length) as MemorySegment, "making a pastel")
    fun stickFree(s: MemorySegment) { stickFreeH.invokeExact(s) }
    /** r, g, b (linear), length mm, thickness mm, worn faces. */
    fun stickInfo(s: MemorySegment): FloatArray = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 6)
        check(stickInfoH.invokeExact(s, out) as Int, "reading the pastel")
        out.toArray(F)
    }
    fun stickState(s: MemorySegment): ByteArray = bytes("saving the pastel") { o, l -> stickStateH.invokeExact(s, o, l) as Int }
    fun stickFromState(bytes: ByteArray): MemorySegment = fromBytes(bytes, "restoring a pastel") { p, n -> stickFromStateH.invokeExact(p, n) as MemorySegment }

    /** [v] is x, y, force (N), altitude, azimuth, roll (radians), speed (mm/s) a point; returns laid mm³, seconds, lost on wet paint mm³. */
    fun stickStroke(c: MemorySegment, s: MemorySegment, v: FloatArray): FloatArray = Arena.ofConfined().use { a ->
        val out = a.allocate(F, 3)
        check(stickStrokeH.invokeExact(c, s, a.allocateFrom(F, *v), v.size / 7, out) as Int, "a pastel stroke")
        out.toArray(F)
    }

    fun smudge(c: MemorySegment, xy: FloatArray, force: Float, pad: Float, speed: Float) = Arena.ofConfined().use { a ->
        check(smudgeH.invokeExact(c, a.allocateFrom(F, *xy), xy.size / 2, force, pad, speed) as Int, "smudging")
    }

    fun smudgeArea(c: MemorySegment, rings: List<FloatArray>, feather: Float, force: Float, pad: Float, speed: Float, angle: Float, passes: Int, pattern: Int) =
        Arena.ofConfined().use { a ->
            val (xy, sizes, n) = a.rings(rings)
            check(smudgeAreaH.invokeExact(c, xy, sizes, n, feather, force, pad, speed, angle, passes, pattern) as Int, "smudging")
        }

    fun fixRegion(c: MemorySegment, rings: List<FloatArray>, feather: Float) = Arena.ofConfined().use { a ->
        val (xy, sizes, n) = a.rings(rings)
        check(fixRegionH.invokeExact(c, xy, sizes, n, feather) as Int, "fixative")
    }

    /** mm³ taken off the paper. */
    fun dust(c: MemorySegment, b: MemorySegment, xy: FloatArray, pressure: Float): Double = Arena.ofConfined().use { a ->
        (dustH.invokeExact(c, b, a.allocateFrom(F, *xy), xy.size / 2, pressure) as Double).also { if (it.isNaN()) error("dusting") }
    }

    fun blowDust(c: MemorySegment, x: Float, y: Float, distance: Float, speed: Float, nozzle: Float): Double =
        (blowDustH.invokeExact(c, x, y, distance, speed, nozzle) as Double).also { if (it.isNaN()) error("blowing") }

    fun tap(c: MemorySegment, g: Float): Double = (tapH.invokeExact(c, g) as Double).also { if (it.isNaN()) error("tapping the board") }

    fun layMask(c: MemorySegment, rings: List<FloatArray>, feather: Float, grammage: Float, r: Float, g: Float, b: Float) = Arena.ofConfined().use { a ->
        val (xy, sizes, n) = a.rings(rings)
        check(layMaskH.invokeExact(c, xy, sizes, n, feather, grammage, r, g, b) as Int, "laying a mask")
    }
    fun liftMask(c: MemorySegment): Boolean = (liftMaskH.invokeExact(c) as Int).also { check(it, "lifting the mask") } == 1

    /** Whether the canvas is drawing paper, and whether a sheet lies on it. */
    fun sheet(c: MemorySegment): Pair<Boolean, Boolean> = (sheetH.invokeExact(c) as Int).also { check(it, "reading the paper") }.let { (it and 1 != 0) to (it and 2 != 0) }

    fun feel(c: MemorySegment, x: Float, y: Float): String = text(feelH.invokeExact(c, x, y) as MemorySegment, "feeling the surface")
}

/**
 * Where a canvas or tool lives: the library its handle belongs to, and the engine (and, from engine
 * 7, the [PaintFeatures] as bits) its paint is mixed for.
 */
internal class PaintHome(val native: PaintNative, val engine: Int, val features: Int = 0) {
    /** Engines 7 to 10. */
    val newer: Boolean get() = native === PaintNative.newer

    /**
     * [handle], a [what] of this home, for use on [canvas]. A handle means nothing to the other
     * library, and paint mixed by engines 7 to 10 is that one engine's pigments: refused, both,
     * rather than painted wrong.
     */
    fun lend(canvas: PaintHome, handle: MemorySegment, what: String): MemorySegment {
        check(native === canvas.native && (!newer || engine == canvas.engine)) {
            "paint: this $what was made for paint engine ${if (newer) "$engine" else "1 to 5"} and the canvas paints with engine ${canvas.engine}; make one with the canvas it is for"
        }
        return handle
    }

    /**
     * A tool's [state] as [PaintBrush.state] and its like hand it out. Engines 1 to 5 write what they
     * always have. The newer library's bytes start as the older's do for some tools, so they go behind
     * a header saying whose they are.
     */
    fun wrap(state: ByteArray): ByteArray = if (!newer) state else
        java.nio.ByteBuffer.allocate(HEADER + state.size).putInt(TAG).putInt(engine).putInt(features).put(state).array()

    companion object {
        private const val TAG = 0x46503130 // "FP10"
        private const val HEADER = 12

        /** The home and native state of [wrap]'s bytes, or of engines 1 to 5's bare ones. */
        fun unwrap(bytes: ByteArray): Pair<PaintHome, ByteArray> {
            val b = java.nio.ByteBuffer.wrap(bytes)
            if (bytes.size < HEADER || b.getInt() != TAG) return PaintHome(PaintNative.legacy, 0) to bytes
            val engine = b.getInt()
            check(engine >= 7) { "paint: a tool saved for paint engine $engine, which its header cannot be" }
            return PaintHome(PaintNative.of(engine), engine, b.getInt()) to bytes.copyOfRange(HEADER, bytes.size)
        }

        /** The library a canvas file was written by: the newer one's start "FPENGN10" (`media10.rs`). */
        fun ofFile(path: String): PaintNative {
            val head = java.io.File(path).takeIf { it.isFile }?.inputStream()?.use { it.readNBytes(8) }
            return if (head != null && String(head, Charsets.US_ASCII) == "FPENGN10") PaintNative.newer else PaintNative.legacy
        }
    }
}
