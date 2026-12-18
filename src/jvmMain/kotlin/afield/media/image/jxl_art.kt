@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * JPEG XL art: an interpreter for the `jxl_from_tree` tree language.
 *
 * JPEG XL's lossless (modular) mode predicts every pixel from its already-decoded neighbours. The
 * choice of predictor is made by a meta-adaptive (MA) decision tree: inner nodes test a property of
 * the pixel (its channel, `x`, `y`, the neighbour values `N`, `W`, differences such as `N-NE`, the
 * weighted predictor's recent error...), and each leaf names a predictor plus a constant offset.
 * When every residual in the file is zero, the tree alone draws the picture, and a few dozen bytes
 * of entropy-coded tree become a 1024x1024 image. That is what the pieces at
 * [jpegxl.info/art](https://jpegxl.info/art/) are.
 *
 * [parseJxlArt] reads the text format of libjxl's `tools/jxl_from_tree.cc` (BSD-3-Clause,
 * Copyright the JPEG XL Project Authors), and [JxlArtProgram.render] decodes it the way libjxl's
 * modular decoder does, following `lib/jxl/modular/encoding/context_predict.h` for property
 * numbering, edge handling and the weighted predictor, and `lib/jxl/modular/transform/rct.cc` for
 * the reversible colour transforms. Supported: every property and predictor, `Width`, `Height`,
 * `Bitdepth`, `RCT`, `Alpha`, `Orientation`, `GroupShift`, `FramePos`, several frames with
 * `NotLast` and `BlendMode`, `Squeeze` (`transform/squeeze.cc`), `DeltaPalette`
 * (`transform/palette.h`), `Upsample` 2, 4 and 8 (`render_pipeline/stage_upsampling.cc`, with the
 * write stage's 8-bit dither) and `Spline` (`splines.cc`, see [JxlSpline]). Not supported, and
 * reported in [JxlArtProgram.unsupported]: `XYB`, `CbYCr`, `Noise`, `Gaborish`, `EPF` and the other
 * VarDCT-only switches, plus a few combinations (`Upsample` with layers, `Squeeze` past one group).
 *
 * ```
 * val img = jxlArt("""
 *     Width 256
 *     Height 256
 *     if y > 0
 *       - Gradient 1
 *       - Set 0
 * """)
 * ```
 */
fun jxlArt(source: String): Img = parseJxlArt(source).render()

/** The fourteen predictors a leaf can name, with their `jxl_from_tree` spelling. */
enum class JxlPredictor(val token: String) {
    /** Zero: the leaf's offset is the value. */
    Set("Set"),
    /** The pixel to the left. */
    W("W"),
    /** The pixel above. */
    N("N"),
    /** `(W + N) / 2`. */
    AvgWN("AvgW+N"),
    /** Paeth-like: whichever of `W`, `N` is closer to `W + N - NW`. */
    Select("Select"),
    /** `W + N - NW`, clamped to the range of `W` and `N`. */
    Gradient("Gradient"),
    /** The self-correcting weighted predictor (four sub-predictors mixed by their recent error). */
    Weighted("Weighted"),
    /** Above right. */
    NE("NE"),
    /** Above left. */
    NW("NW"),
    /** Two to the left. */
    WW("WW"),
    /** `(W + NW) / 2`. */
    AvgWNW("AvgW+NW"),
    /** `(N + NW) / 2`. */
    AvgNNW("AvgN+NW"),
    /** `(N + NE) / 2`. */
    AvgNNE("AvgN+NE"),
    /** `(6N - 2NN + 7W + WW + NEE + 3NE + 8) / 16`. */
    AvgAll("AvgAll");

    companion object {
        /** Look a predictor up by its `jxl_from_tree` spelling, or null. */
        fun byToken(t: String): JxlPredictor? = entries.firstOrNull { it.token == t }
    }
}

/**
 * The `jxl_from_tree` property names and their numbers. 0 to 15 are the static and neighbourhood
 * properties; from 16, four per earlier channel (`Prev*` is the channel just before this one,
 * `PPrev*` the one before that, `Prev3*` and on further back).
 */
val jxlArtProperties: Map<String, Int> = buildMap {
    val base: List<String> =
        [
            "c", "g", "y", "x", "|N|", "|W|", "N", "W", "W-WW-NW+NWW", "W+N-NW", "W-NW", "NW-N",
            "N-NE", "N-NN", "W-WW", "WGH",
        ]
    base.forEachIndexed { i, n -> put(n, i) }
    put("PrevAbs", 16); put("Prev", 17); put("PrevAbsErr", 18); put("PrevErr", 19)
    put("PPrevAbs", 20); put("PPrev", 21); put("PPrevAbsErr", 22); put("PPrevErr", 23)
    for (i in 0 until 16) {
        val p = "Prev${i + 1}"
        put(p + "Abs", i * 4 + 16); put(p, i * 4 + 17)
        put(p + "AbsErr", i * 4 + 18); put(p + "Err", i * 4 + 19)
    }
}

/** A node of an MA tree: a test, or a leaf. */
sealed class JxlNode {
    /**
     * `if <property> > <value>`: [greater] is evaluated when the test holds, [otherwise] when not.
     * @property property the property number (see [jxlArtProperties])
     * @property name the property as written
     */
    class Split(val property: Int, val name: String, val value: Int, val greater: JxlNode, val otherwise: JxlNode) : JxlNode()

    /**
     * `- <predictor> <offset>`: the pixel is the predictor's value plus [offset].
     * @property index this leaf's position in reading order, which [JxlArtProgram.renderLeaves] colours by
     */
    class Leaf(val predictor: JxlPredictor, val offset: Int, val index: Int) : JxlNode()
}

/** How a frame combines with what is already on the canvas. */
enum class JxlBlend { Replace, Add, Blend, AlphaWeightedAdd, Mul }

/**
 * One frame of a tree program: the tree, its size and where it sits on the canvas.
 * @property rct reversible colour transform index, `permutation * 7 + type`
 * @property upsample `Upsample`: 1, 2, 4 or 8; the frame is decoded at `width x height` and
 *   enlarged by this factor with libjxl's default 5x5 upsampling kernels
 * @property squeeze `Squeeze`: the tree predicts the channels of libjxl's default squeeze script
 *   (a pyramid of averages and residuals), which are then unsqueezed
 * @property deltaPalette `DeltaPalette`: the tree predicts one palette-index channel instead of
 *   three colour channels; negative indices are deltas added to an `AvgAll` prediction
 * @property bitDepth bits per sample, which scales the delta palette above 8 bits
 * @property splines the frame's `Spline` blocks, drawn over the decoded (and upsampled) pixels
 * @property splineQuantizationAdjustment `SplineQuantizationAdjustment`: finer (positive) or coarser
 *   quantisation of the spline coefficients
 * @property hiddenChannels `HiddenChannel`: this many extra channels, which `jxl_from_tree` moves in
 *   front of the colour channels, so the tree predicts them first and the colours can read them
 *   through the `Prev*` properties
 */
class JxlArtFrame(
    val tree: JxlNode,
    val width: Int,
    val height: Int,
    val x0: Int,
    val y0: Int,
    val rct: Int,
    val groupShift: Int,
    val blend: JxlBlend,
    val leafCount: Int,
    val upsample: Int = 1,
    val squeeze: Boolean = false,
    val deltaPalette: Boolean = false,
    val bitDepth: Int = 8,
    val splines: List<JxlSpline> = emptyList(),
    val splineQuantizationAdjustment: Int = 1,
    val hiddenChannels: Int = 0,
)

/**
 * A parsed tree program: one or more frames plus image-wide settings.
 * @property bitDepth bits per sample; decoded values are clamped to `0 until 2^bitDepth`
 * @property orientation EXIF orientation 1..8, applied to the output as `djxl` does
 * @property unsupported header keywords that were read but have no effect here (`Spline`, `Squeeze`, ...)
 */
class JxlArtProgram(
    val frames: List<JxlArtFrame>,
    val bitDepth: Int,
    val alpha: Boolean,
    val orientation: Int,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val unsupported: List<String>,
    val gaborish: Boolean = false,
    val epf: Int = 0,
    val colorTransform: JxlColorTransform = JxlColorTransform.None,
    val xybFactors: FloatArray = floatArrayOf(65536f, 4096f, 4096f),
    val hiddenChannels: Int = 0,
    val noise: FloatArray? = null,
) {
    /**
     * Samples per pixel in [decodeSamples] and [displaySamples]: RGB, then alpha, then the
     * `HiddenChannel` extra channels, in the order `djxl` writes them to a PAM file.
     */
    val channelCount: Int get() = 3 + (if (alpha) 1 else 0) + hiddenChannels

    /** The first frame's tree, the one most programs consist of. */
    val tree: JxlNode get() = frames.first().tree

    /** Decode to an image: RGB, or RGBA with `Alpha`, samples scaled to `0..1`. */
    fun render(): Img = toImg()

    /**
     * Decode to raw samples: `channels` planes of `canvasWidth * canvasHeight` ints, after the colour
     * transform and blending, before clamping and orientation.
     */
    fun decodeSamples(): Array<IntArray> {
        val nc = channelCount
        val canvas = Array(nc) { IntArray(canvasWidth * canvasHeight) }
        val maxv = (1 shl bitDepth) - 1
        for (f in frames) {
            val planes = decodeFrame(f, nc)
            for (y in 0 until f.height) {
                val cy = y + f.y0
                if (cy !in 0 until canvasHeight) continue
                for (x in 0 until f.width) {
                    val cx = x + f.x0
                    if (cx !in 0 until canvasWidth) continue
                    val i = cy * canvasWidth + cx
                    val j = y * f.width + x
                    when (f.blend) {
                        JxlBlend.Replace -> for (c in 0 until nc) canvas[c][i] = planes[c][j]
                        JxlBlend.Add -> for (c in 0 until nc) canvas[c][i] += planes[c][j]
                        JxlBlend.Mul -> for (c in 0 until nc) canvas[c][i] = (canvas[c][i].toLong() * planes[c][j] / maxv).toInt()
                        JxlBlend.Blend, JxlBlend.AlphaWeightedAdd -> {
                            // libjxl blends in float, non-premultiplied: `kBlend` is "over".
                            val a = if (alpha) planes[3][j] / maxv.toDouble() else 1.0
                            val ua = if (alpha) canvas[3][i] / maxv.toDouble() else 1.0
                            val na = if (f.blend == JxlBlend.Blend) a + ua * (1 - a) else ua
                            for (c in 0 until 3) {
                                val under = canvas[c][i].toDouble()
                                val over = planes[c][j].toDouble()
                                val v = if (f.blend == JxlBlend.Blend) {
                                    if (na == 0.0) 0.0 else (over * a + under * ua * (1 - a)) / na
                                } else under + over * a
                                canvas[c][i] = Math.round(v).toInt()
                            }
                            if (alpha) canvas[3][i] = Math.round(na * maxv).toInt()
                        }
                    }
                }
            }
        }
        return canvas
    }

    /**
     * Which leaf decided each pixel of channel [channel] of the first frame, as an image: leaf `i` in
     * reading order gets colour `i` of a fixed eight-colour palette (repeating after eight). This is
     * the tree's partition of the picture.
     */
    fun renderLeaves(channel: Int = 0): Img {
        val f = frames.first()
        val nc = channelCount
        val leaves = IntArray(f.width * f.height)
        decodeFrame(f, nc, leafOut = leaves, leafChannel = channel)
        val data = FloatArray(f.width * f.height * 3)
        for (i in leaves.indices) {
            val rgb = JXL_LEAF_PALETTE[leaves[i] % JXL_LEAF_PALETTE.size]
            for (k in 0 until 3) data[i * 3 + k] = ((rgb shr (16 - 8 * k)) and 0xff) / 255f
        }
        return Img(f.width, f.height, 3, data)
    }

    /**
     * The decoded picture as display-order interleaved integer samples, clamped to
     * `0 until 2^bitDepth` and with [orientation] applied: what `djxl` writes to a PAM file.
     * Returns the samples with the displayed width and height.
     */
    fun displaySamples(): Triple<IntArray, Int, Int> {
        if (frames.size == 1 && (upsample > 1 || frames[0].splines.isNotEmpty() || gaborish || epf > 0 || colorTransform != JxlColorTransform.None || noise != null)) return displayFloat()
        val samples = decodeSamples()
        val nc = samples.size
        val maxv = (1 shl bitDepth) - 1
        val swap = orientation in 5..8
        val ow = if (swap) canvasHeight else canvasWidth
        val oh = if (swap) canvasWidth else canvasHeight
        val out = IntArray(ow * oh * nc)
        val w = canvasWidth - 1
        val h = canvasHeight - 1
        for (y in 0 until canvasHeight) for (x in 0 until canvasWidth) {
            // EXIF orientation: where the stored pixel (x, y) lands in the displayed image.
            val ox: Int
            val oy: Int
            when (orientation) {
                2 -> { ox = w - x; oy = y }
                3 -> { ox = w - x; oy = h - y }
                4 -> { ox = x; oy = h - y }
                5 -> { ox = y; oy = x }
                6 -> { ox = h - y; oy = x }
                7 -> { ox = h - y; oy = w - x }
                8 -> { ox = y; oy = w - x }
                else -> { ox = x; oy = y }
            }
            val s = y * canvasWidth + x
            val d = (oy * ow + ox) * nc
            for (c in 0 until nc) out[d + c] = samples[c][s].coerceIn(0, maxv)
        }
        return Triple(out, ow, oh)
    }

    /** The first frame's `Upsample` factor: the displayed picture is this many times [canvasWidth] by [canvasHeight]. */
    val upsample: Int get() = frames.first().upsample

    /**
     * The floating-point path, for a single frame with `Upsample` or splines, as libjxl renders it:
     * samples become floats (`v / maxval`), each channel is enlarged with the 5x5 kernels of
     * `stage_upsampling.cc` (clamped to the window's min and max), splines are added, the frame is
     * placed on the canvas, and the write stage scales back, adds the ordered dither for 8-bit output
     * and rounds to nearest.
     */
    private fun displayFloat(): Triple<IntArray, Int, Int> {
        val f = frames.first()
        val nc = channelCount
        val ints = decodeFrame(f, nc)
        val k = f.upsample
        val maxv = (1L shl bitDepth) - 1
        val factor = (1.0 / maxv).toFloat()
        val fw = f.width * k
        val fh = f.height * k
        val src = JxlColorStages.toFloat(ints, nc, colorTransform, factor, xybFactors)
        if (nc >= 3) {
            if (gaborish) JxlLoopFilters.gaborish(src, f.width, f.height)
            if (epf > 0) JxlLoopFilters.epf(src, f.width, f.height, epf)
        }
        val framePlanes = Array(nc) { c -> if (k > 1) jxlUpsample(src[c], f.width, f.height, k) else src[c] }
        if (f.splines.isNotEmpty()) jxlDrawSplines(framePlanes, fw, fh, f.splines, f.splineQuantizationAdjustment)
        if (noise != null && nc >= 3) JxlNoise.add(framePlanes, fw, fh, (128 shl f.groupShift) * k, noise)
        if (nc >= 3) when (colorTransform) {
            JxlColorTransform.YCbCr -> JxlColorStages.yCbCrToRgb(framePlanes)
            JxlColorTransform.XYB -> JxlColorStages.xybToSrgb(framePlanes)
            JxlColorTransform.None -> {}
        }
        val w = canvasWidth * k
        val h = canvasHeight * k
        val planes = Array(nc) { FloatArray(w * h) }
        for (y in 0 until fh) {
            val cy = y + f.y0 * k
            if (cy !in 0 until h) continue
            for (x in 0 until fw) {
                val cx = x + f.x0 * k
                if (cx !in 0 until w) continue
                for (c in 0 until nc) planes[c][cy * w + cx] = framePlanes[c][y * fw + x]
            }
        }
        val swap = orientation in 5..8
        val flipX = orientation == 2 || orientation == 3 || orientation == 7 || orientation == 8
        val flipY = orientation == 3 || orientation == 4 || orientation == 6 || orientation == 7
        val ow = if (swap) h else w
        val oh = if (swap) w else h
        val out = IntArray(ow * oh * nc)
        val mul = maxv.toFloat()
        val dither = bitDepth <= 8
        for (y in 0 until h) for (x in 0 until w) {
            // The write stage flips first, then transposes; the dither follows the flipped position.
            val fx = if (flipX) w - 1 - x else x
            val fy = if (flipY) h - 1 - y else y
            val ox = if (swap) fy else fx
            val oy = if (swap) fx else fy
            val d = (oy * ow + ox) * nc
            for (c in 0 until nc) {
                var v = planes[c][y * w + x] * mul
                if (dither) v += JXL_DITHER[((fy + c * 13) % 32) * 48 + (fx + c * 23) % 32]
                v = min(max(v, 0f), mul)
                out[d + c] = Math.rint(v.toDouble()).toInt()
            }
        }
        return Triple(out, ow, oh)
    }

    private fun toImg(): Img {
        val (s, ow, oh) = displaySamples()
        val nc = if (alpha) 4 else 3
        val all = channelCount
        val maxv = ((1L shl bitDepth) - 1).toFloat()
        // Hidden channels are decoded (the tree sees them) but are not part of the picture.
        return Img(ow, oh, nc, FloatArray(ow * oh * nc) { s[(it / nc) * all + it % nc] / maxv })
    }
}

/**
 * Parse `jxl_from_tree` text. Grammar, exactly as `tools/jxl_from_tree.cc` reads it: whitespace
 * separated tokens; a node is `if <property> > <int>` followed by two nodes, or
 * `- <predictor> [+|-] <int>`; header keywords (`Width 512`, `RCT 1`, `/* comment */`...) may
 * precede any node. `NotLast` ends a frame after its tree and starts another.
 */
fun parseJxlArt(source: String): JxlArtProgram {
    val tokens = source.split(Regex("\\s+")).filter { it.isNotEmpty() }
    var pos = 0
    fun tok(): String = if (pos < tokens.size) tokens[pos++] else ""
    fun int(t: String, what: String): Int = t.toIntOrNull() ?: throw IllegalArgumentException("Invalid $what: '$t'")

    var width = 1024
    var height = 1024
    var x0 = 0
    var y0 = 0
    var rct = 0
    var groupShift = 3
    var bitDepth = 8
    var alpha = false
    var orientation = 1
    // Frames after the first are layered with alpha blending unless `BlendMode` says otherwise.
    var blend = JxlBlend.Blend
    var notLast = false
    var upsample = 1
    var squeeze = false
    var deltaPalette = false
    var splines = mutableListOf<JxlSpline>()
    // jxl_from_tree's SplineData starts at 1.
    var splineAdjustment = 1
    var gaborish = false
    var epf = 0
    var colorTransform = JxlColorTransform.None
    var hidden = 0
    var noise: FloatArray? = null
    val xybFactors = floatArrayOf(65536f, 4096f, 4096f)
    val unsupported = linkedSetOf<String>()
    var leafIndex = 0

    fun node(): JxlNode {
        while (true) {
            val t = tok()
            when (t) {
                "" -> throw IllegalArgumentException("Unexpected end of tree")
                "if" -> {
                    val name = tok()
                    val p = jxlArtProperties[name] ?: throw IllegalArgumentException("Unexpected property: $name")
                    val gt = tok()
                    require(gt == ">") { "Expected >, found $gt" }
                    val v = int(tok(), "splitval")
                    val a = node()
                    val b = node()
                    return JxlNode.Split(p, name, v, a, b)
                }
                "-" -> {
                    val pname = tok()
                    val pred = JxlPredictor.byToken(pname) ?: throw IllegalArgumentException("Unexpected predictor: $pname")
                    var t2 = tok()
                    var sign = 1
                    if (t2 == "-") { sign = -1; t2 = tok() } else if (t2 == "+") t2 = tok()
                    return JxlNode.Leaf(pred, sign * int(t2, "offset"), leafIndex++)
                }
                "Width" -> width = int(tok(), "width")
                "Height" -> height = int(tok(), "height")
                "/*" -> { var c = tok(); while (c != "*/" && c != "") c = tok() }
                "GroupShift" -> groupShift = int(tok(), "GroupShift")
                "RCT" -> rct = int(tok(), "RCT")
                "Orientation" -> orientation = int(tok(), "Orientation")
                "Alpha" -> alpha = true
                "Bitdepth" -> bitDepth = int(tok(), "Bitdepth")
                "FramePos" -> { x0 = int(tok(), "FramePos x0"); y0 = int(tok(), "FramePos y0") }
                "NotLast" -> notLast = true
                "BlendMode" -> blend = when (val m = tok()) {
                    "kAdd" -> JxlBlend.Add
                    "kReplace" -> JxlBlend.Replace
                    "kBlend" -> JxlBlend.Blend
                    "kAlphaWeightedAdd" -> JxlBlend.AlphaWeightedAdd
                    "kMul" -> JxlBlend.Mul
                    else -> throw IllegalArgumentException("Invalid BlendMode: $m")
                }
                // Read and ignored: the image is the same without them, or they are outside this interpreter.
                "Squeeze" -> squeeze = true
                "DeltaPalette" -> deltaPalette = true
                "Upsample" -> upsample = when (val u = tok()) {
                    "1", "2", "4", "8" -> u.toInt()
                    else -> throw IllegalArgumentException("Invalid Upsample: $u")
                }
                "Gaborish" -> gaborish = true
                "EPF" -> epf = int(tok(), "EPF").also { require(it in 0..3) { "Invalid EPF: $it" } }
                "XYB" -> colorTransform = JxlColorTransform.XYB
                "CbYCr" -> colorTransform = JxlColorTransform.YCbCr
                // Colour-encoding and buffer switches: read, with no effect on the decoded samples here.
                "PQ", "HLG", "Rec2100", "P3", "16BitBuffers", "Animation" -> {}
                "Upsample_EC" -> if (tok() != "1") unsupported += t
                "HiddenChannel" -> hidden = int(tok(), "HiddenChannel").also { require(it in 0..16) { "Invalid HiddenChannel (max 16): $it" } }
                "FloatExpBits" -> { tok(); unsupported += t }
                "Duration" -> tok()
                "SplineQuantizationAdjustment" -> splineAdjustment = int(tok(), "SplineQuantizationAdjustment")
                "AnimationFPS" -> { tok(); tok() }
                "XYBFactors" -> repeat(3) { xybFactors[it] = tok().let { v -> v.toFloatOrNull() ?: throw IllegalArgumentException("Invalid XYBFactors: $v") } }
                "Noise" -> noise = FloatArray(8) { tok().let { v -> v.toFloatOrNull() ?: throw IllegalArgumentException("Invalid noise entry: $v") } }
                "Spline" -> {
                    fun float(): Float = tok().let { it.toFloatOrNull() ?: throw IllegalArgumentException("Invalid spline data: $it") }
                    val color = Array(3) { FloatArray(32) { float() } }
                    val sigma = FloatArray(32) { float() }
                    val points = mutableListOf<Pair<Float, Float>>()
                    while (true) {
                        val px = tok()
                        if (px == "EndSpline") break
                        if (px == "") throw IllegalArgumentException("Unexpected end of spline")
                        val x = px.toFloatOrNull() ?: throw IllegalArgumentException("Invalid spline control point: $px")
                        points += x to float()
                    }
                    require(points.isNotEmpty()) { "Spline with no control point" }
                    splines += JxlSpline(color, sigma, points)
                }
                else -> throw IllegalArgumentException("Unexpected node type: $t")
            }
        }
    }

    val frames = mutableListOf<JxlArtFrame>()
    var canvasW = 0
    var canvasH = 0
    while (true) {
        leafIndex = 0
        notLast = false
        val tree = node()
        if (frames.isEmpty()) { canvasW = width + x0; canvasH = height + y0 }
        frames += JxlArtFrame(
            tree, width, height, x0, y0, rct, groupShift, if (frames.isEmpty()) JxlBlend.Replace else blend, leafIndex,
            upsample, squeeze, deltaPalette, bitDepth, splines.toList(), splineAdjustment, hidden,
        )
        splines.clear()
        if (!notLast) break
    }
    // Combinations this interpreter does not reproduce; the picture still decodes, but not as djxl's.
    if (frames.any { it.upsample > 1 } && (frames.size > 1 || alpha || frames.first().x0 != 0 || frames.first().y0 != 0)) {
        unsupported += "Upsample with NotLast, Alpha or FramePos"
    }
    if (frames.size > 1 && frames.any { it.splines.isNotEmpty() }) unsupported += "Spline with NotLast"
    if (hidden > 0 && frames.any { it.squeeze || it.deltaPalette || it.upsample > 1 }) unsupported += "HiddenChannel with Squeeze, DeltaPalette or Upsample"
    if (noise != null && (frames.size > 1 || frames[0].upsample > 1)) unsupported += "Noise with NotLast or Upsample"
    if (frames.size > 1 && (gaborish || epf > 0)) unsupported += "Gaborish or EPF with NotLast"
    if (frames.size > 1 && colorTransform != JxlColorTransform.None) unsupported += "${colorTransform.name.replace("YCbCr", "CbYCr")} with NotLast"
    return JxlArtProgram(
        frames, bitDepth, alpha, orientation, canvasW, canvasH, unsupported.toList(), gaborish, epf, colorTransform, xybFactors, hidden, noise,
    )
}


// ---------------------------------------------------------------------------------------------
// Decoding
// ---------------------------------------------------------------------------------------------

/** A modular channel: `w` by `h` samples, with the shifts that say how far it is subsampled. */
private class JxlChannel(val w: Int, val h: Int, val hshift: Int, val vshift: Int) {
    var data = IntArray(w * h)
}

/** One step of a squeeze script, `SqueezeParams` in libjxl. */
private class JxlSqueeze(val horizontal: Boolean, val inPlace: Boolean, val beginC: Int, val numC: Int)

/**
 * Decode one frame to `nc` planes of `width * height` samples. The encoder's transforms are replayed
 * on the channel list first (delta palette, then RCT, then squeeze, the order `enc_modular.cc`
 * applies them), so the tree sees exactly the channels libjxl's decoder sees; after decoding they are
 * undone in reverse.
 */
private fun decodeFrame(f: JxlArtFrame, nc: Int, leafOut: IntArray? = null, leafChannel: Int = 0): Array<IntArray> {
    val chans = MutableList(nc) { JxlChannel(f.width, f.height, 0, 0) }
    var nbMeta = 0
    // DeltaPalette: `jxl_from_tree` asks for a lossy palette with no colours, so the first three
    // channels become one index channel plus an empty palette meta-channel (0 wide, 3 high). This
    // holds with Squeeze too, as in libjxl's main branch ("lossy palette is still required for JXL
    // art") and in the gallery's files; the 0.12 release's encoder dropped the palette there.
    val palette = f.deltaPalette && nc >= 3
    if (palette) {
        chans.removeAt(2); chans.removeAt(1)
        chans.add(0, JxlChannel(0, 3, -1, -1))
        nbMeta = 1
    }
    val rctBegin = nbMeta
    val rct = if (chans.size - nbMeta >= 3) f.rct else 0
    val squeezes = if (f.squeeze) defaultSqueezeParameters(chans, nbMeta, f.groupShift) else emptyList()
    nbMeta = metaSqueeze(chans, nbMeta, squeezes)

    val groupDim = 128 shl f.groupShift
    var c = 0
    // The global section holds the meta-channels and every channel that fits in one group.
    while (c < chans.size) {
        val ch = chans[c]
        if (c >= nbMeta && (ch.w > groupDim || ch.h > groupDim)) break
        val leaves = if (leafOut != null && c == leafChannel && ch.w == f.width && ch.h == f.height) leafOut else null
        decodeChannel(f.tree, chans, c, 0, leaves)
        c++
    }
    if (c < chans.size) {
        val beginC = c
        val dcDim = groupDim * 8
        val dcgx = (f.width + dcDim - 1) / dcDim
        val numDc = dcgx * ((f.height + dcDim - 1) / dcDim)
        val gx = (f.width + groupDim - 1) / groupDim
        val gy = (f.height + groupDim - 1) / groupDim
        // DecodeGroup in dec_modular.cc: a group takes the channels whose smaller shift lies in its
        // bracket, each cut to the group's rectangle shifted down (not clipped to the frame first).
        fun group(x0: Int, y0: Int, dim: Int, minShift: Int, maxShift: Int, stream: Int) {
            val group = mutableListOf<JxlChannel>()
            val placed = mutableListOf<IntArray>()
            for (k in beginC until chans.size) {
                val fc = chans[k]
                val shift = min(fc.hshift, fc.vshift)
                if (shift < minShift || shift > maxShift) continue
                val rx = x0 shr fc.hshift
                val ry = y0 shr fc.vshift
                val rw = min(dim shr fc.hshift, fc.w - rx)
                val rh = min(dim shr fc.vshift, fc.h - ry)
                if (rw <= 0 || rh <= 0) continue
                group += JxlChannel(rw, rh, fc.hshift, fc.vshift)
                placed += intArrayOf(k, rx, ry)
            }
            for (k in group.indices) {
                val (fi, rx, ry) = placed[k].let { Triple(it[0], it[1], it[2]) }
                val leaves = if (leafOut != null && fi == leafChannel && chans[fi].w == f.width) IntArray(group[k].w * group[k].h) else null
                decodeChannel(f.tree, group, k, stream, leaves)
                val g = group[k]
                val fc = chans[fi]
                for (y in 0 until g.h) {
                    System.arraycopy(g.data, y * g.w, fc.data, (ry + y) * fc.w + rx, g.w)
                    if (leaves != null) System.arraycopy(leaves, y * g.w, leafOut!!, (ry + y) * f.width + rx, g.w)
                }
            }
        }
        // ModularStreamId: the global section is 0, then VarDCT DC, ModularDC, AC metadata (one per
        // DC group each), 17 quant tables, and ModularAC per group. Channels shifted by 8 or more in
        // both directions (Squeeze's small averages) belong to the DC groups, the rest to the AC groups.
        for (i in 0 until numDc) group((i % dcgx) * dcDim, (i / dcgx) * dcDim, dcDim, 3, 1000, 1 + numDc + i)
        for (j in 0 until gy) for (i in 0 until gx) {
            group(i * groupDim, j * groupDim, groupDim, 0, 2, 1 + 3 * numDc + 17 + j * gx + i)
        }
    }

    nbMeta = invSqueeze(chans, nbMeta, squeezes)
    // HiddenChannel: jxl_from_tree's permutation RCTs (types 28 and 14, enc_modular.cc) moved each
    // hidden channel in front of the colour (and alpha) channels; put them back at the end.
    if (f.hiddenChannels > 0 && !palette) {
        repeat(f.hiddenChannels) { chans.add(chans.removeAt(nbMeta)) }
    }
    if (rct != 0) {
        val three = arrayOf(chans[rctBegin].data, chans[rctBegin + 1].data, chans[rctBegin + 2].data)
        inverseRct(three, rct)
        for (k in 0 until 3) chans[rctBegin + k].data = three[k]
    }
    if (palette) invDeltaPalette(chans, f.bitDepth)
    return Array(nc) { chans[it].data }
}

/**
 * Decode channel [index] of [chans] in place: every pixel is the prediction of the leaf the tree
 * picks, plus a zero residual. `c` is [index], `g` is [stream], and the `Prev*` properties read the
 * earlier channels of the same size and shift, nearest first (`PrecomputeReferences` in
 * `context_predict.h`).
 */
private fun decodeChannel(tree: JxlNode, chans: List<JxlChannel>, index: Int, stream: Int, leafOut: IntArray?) {
    val ch = chans[index]
    val w = ch.w
    val h = ch.h
    if (w == 0 || h == 0) return
    val refs = (index - 1 downTo 0).map { chans[it] }
        .filter { it.w == w && it.h == h && it.hshift == ch.hshift && it.vshift == ch.vshift }
        .map { it.data }
    val p = ch.data
    val wp = WeightedState(w)
    val props = LongArray(16 + 4 * refs.size)
    for (y in 0 until h) {
        props[0] = index.toLong()
        props[1] = stream.toLong()
        props[2] = y.toLong()
        props[9] = 0
        for (x in 0 until w) {
            val i = y * w + x
            val left: Long = if (x > 0) p[i - 1].toLong() else if (y > 0) p[i - w].toLong() else 0
            val top: Long = if (y > 0) p[i - w].toLong() else left
            val topleft: Long = if (x > 0 && y > 0) p[i - 1 - w].toLong() else left
            val topright: Long = if (x + 1 < w && y > 0) p[i + 1 - w].toLong() else top
            val leftleft: Long = if (x > 1) p[i - 2].toLong() else left
            val toptop: Long = if (y > 1) p[i - 2 * w].toLong() else top
            val toprightright: Long = if (x + 2 < w && y > 0) p[i + 2 - w].toLong() else topright

            props[3] = x.toLong()
            props[4] = abs(top)
            props[5] = abs(left)
            props[6] = top
            props[7] = left
            props[8] = left - props[9]
            props[9] = left + top - topleft
            props[10] = left - topleft
            props[11] = topleft - top
            props[12] = top - topright
            props[13] = top - toptop
            props[14] = left - leftleft
            val wpPred = wp.predict(x, y, top, left, topright, topleft, toptop, props)
            var o = 16
            for (r in refs) {
                val v = r[i].toLong()
                val vleft = if (x > 0) r[i - 1].toLong() else 0L
                val vtop = if (y > 0) r[i - w].toLong() else vleft
                val vtopleft = if (x > 0 && y > 0) r[i - 1 - w].toLong() else vleft
                val pr = clampedGradient(vleft, vtop, vtopleft)
                props[o++] = abs(v); props[o++] = v; props[o++] = abs(v - pr); props[o++] = v - pr
            }

            var n = tree
            while (n is JxlNode.Split) {
                // A Prev property past the last earlier channel of this size reads as zero.
                val pv = if (n.property < props.size) props[n.property] else 0L
                n = if (pv > n.value) n.greater else n.otherwise
            }
            val leaf = n as JxlNode.Leaf
            val guess = leaf.offset + when (leaf.predictor) {
                JxlPredictor.Set -> 0L
                JxlPredictor.W -> left
                JxlPredictor.N -> top
                JxlPredictor.Select -> select(left, top, topleft)
                JxlPredictor.Weighted -> wpPred
                JxlPredictor.Gradient -> clampedGradient(left, top, topleft)
                JxlPredictor.NW -> topleft
                JxlPredictor.NE -> topright
                JxlPredictor.WW -> leftleft
                JxlPredictor.AvgWN -> (left + top) / 2
                JxlPredictor.AvgWNW -> (left + topleft) / 2
                JxlPredictor.AvgNNW -> (topleft + top) / 2
                JxlPredictor.AvgNNE -> (top + topright) / 2
                JxlPredictor.AvgAll -> (6 * top - 2 * toptop + 7 * left + leftleft + toprightright + 3 * topright + 8) / 16
            }
            val v = guess.toInt()
            p[i] = v
            wp.update(v.toLong(), x, y)
            if (leafOut != null) leafOut[i] = leaf.index
        }
    }
}

/** `DefaultSqueezeParameters` (`transform/squeeze.cc`) plus the truncation `enc_modular.cc` applies. */
private fun defaultSqueezeParameters(chans: List<JxlChannel>, nbMeta: Int, groupShift: Int): List<JxlSqueeze> {
    val nbChannels = chans.size - nbMeta
    var w = chans[nbMeta].w
    var h = chans[nbMeta].h
    val params = mutableListOf<JxlSqueeze>()
    val wide = w > h
    if (nbChannels > 2 && chans[nbMeta + 1].w == w && chans[nbMeta + 1].h == h) {
        // Channels 1 and 2 are taken to be chroma and squeezed first, for 4:2:0 previews.
        params += JxlSqueeze(true, false, nbMeta + 1, 2)
        params += JxlSqueeze(false, false, nbMeta + 1, 2)
    }
    val maxFirstPreview = 8
    if (!wide && h > maxFirstPreview) {
        params += JxlSqueeze(false, true, nbMeta, nbChannels)
        h = (h + 1) / 2
    }
    while (w > maxFirstPreview || h > maxFirstPreview) {
        if (w > maxFirstPreview) {
            params += JxlSqueeze(true, true, nbMeta, nbChannels)
            w = (w + 1) / 2
        }
        if (h > maxFirstPreview) {
            params += JxlSqueeze(false, true, nbMeta, nbChannels)
            h = (h + 1) / 2
        }
    }
    // Truncate a script that would squeeze a tile to nothing.
    val shiftCap = 7 + groupShift
    var hs = 0
    var vs = 0
    for (i in params.indices) {
        if (params[i].horizontal) hs++ else vs++
        val dcBoost = if (min(hs, vs) >= 3) 3 else 0
        if (max(hs, vs) > shiftCap + dcBoost) return params.subList(0, max(0, i - 1)).toList()
    }
    return params
}

/** `MetaSqueeze`: replace each squeezed channel by its averages and insert a residual channel. */
private fun metaSqueeze(chans: MutableList<JxlChannel>, nbMeta0: Int, params: List<JxlSqueeze>): Int {
    var nbMeta = nbMeta0
    for (sq in params) {
        val endC = sq.beginC + sq.numC - 1
        if (sq.beginC < nbMeta) nbMeta += sq.numC
        val offset = if (sq.inPlace) endC + 1 else chans.size
        for (c in sq.beginC..endC) {
            val ch = chans[c]
            val avg: JxlChannel
            val rw: Int
            val rh: Int
            if (sq.horizontal) {
                avg = JxlChannel((ch.w + 1) / 2, ch.h, if (ch.hshift >= 0) ch.hshift + 1 else ch.hshift, ch.vshift)
                rw = ch.w - avg.w; rh = ch.h
            } else {
                avg = JxlChannel(ch.w, (ch.h + 1) / 2, ch.hshift, if (ch.vshift >= 0) ch.vshift + 1 else ch.vshift)
                rw = ch.w; rh = ch.h - avg.h
            }
            chans[c] = avg
            chans.add(offset + (c - sq.beginC), JxlChannel(rw, rh, avg.hshift, avg.vshift))
        }
    }
    return nbMeta
}

/** `InvSqueeze`: undo the script last step first. */
private fun invSqueeze(chans: MutableList<JxlChannel>, nbMeta0: Int, params: List<JxlSqueeze>): Int {
    var nbMeta = nbMeta0
    for (i in params.indices.reversed()) {
        val sq = params[i]
        val endC = sq.beginC + sq.numC - 1
        val offset = if (sq.inPlace) endC + 1 else chans.size + sq.beginC - endC - 1
        if (sq.beginC < nbMeta) nbMeta -= sq.numC
        for (c in sq.beginC..endC) {
            val rc = offset + c - sq.beginC
            chans[c] = if (sq.horizontal) invHSqueeze(chans[c], chans[rc]) else invVSqueeze(chans[c], chans[rc])
        }
        repeat(sq.numC) { chans.removeAt(offset) }
    }
    return nbMeta
}

/** libjxl's `SmoothTendency`: the expected difference between the two halves of a squeezed pair. */
private fun smoothTendency(b: Long, a: Long, n: Long): Long {
    var diff = 0L
    if (b >= a && a >= n) {
        diff = (4 * b - 3 * n - a + 6) / 12
        if (diff - (diff and 1) > 2 * (b - a)) diff = 2 * (b - a) + 1
        if (diff + (diff and 1) > 2 * (a - n)) diff = 2 * (a - n)
    } else if (b <= a && a <= n) {
        diff = (4 * b - 3 * n - a - 6) / 12
        if (diff + (diff and 1) < 2 * (b - a)) diff = 2 * (b - a) - 1
        if (diff - (diff and 1) < 2 * (a - n)) diff = 2 * (a - n)
    }
    return diff
}

private fun invHSqueeze(avg: JxlChannel, res: JxlChannel): JxlChannel {
    val out = JxlChannel(avg.w + res.w, avg.h, avg.hshift - 1, avg.vshift)
    if (res.w == 0) {
        out.data = avg.data
        return out
    }
    for (y in 0 until avg.h) {
        val ra = y * avg.w
        val rr = y * res.w
        val ro = y * out.w
        for (x in 0 until res.w) {
            val a = avg.data[ra + x].toLong()
            val next = if (x + 1 < avg.w) avg.data[ra + x + 1].toLong() else a
            val left = if (x > 0) out.data[ro + 2 * x - 1].toLong() else a
            val diff = res.data[rr + x] + smoothTendency(left, a, next)
            val first = a + diff / 2
            out.data[ro + 2 * x] = first.toInt()
            out.data[ro + 2 * x + 1] = (first - diff).toInt()
        }
        if (out.w and 1 != 0) out.data[ro + out.w - 1] = avg.data[ra + avg.w - 1]
    }
    return out
}

private fun invVSqueeze(avg: JxlChannel, res: JxlChannel): JxlChannel {
    val out = JxlChannel(avg.w, avg.h + res.h, avg.hshift, avg.vshift - 1)
    if (res.h == 0) {
        out.data = avg.data
        return out
    }
    val w = avg.w
    for (y in 0 until res.h) {
        for (x in 0 until w) {
            val a = avg.data[y * w + x].toLong()
            val next = avg.data[(if (y + 1 < avg.h) y + 1 else y) * w + x].toLong()
            val top = if (y > 0) out.data[(2 * y - 1) * w + x].toLong() else a
            val diff = res.data[y * w + x] + smoothTendency(top, a, next)
            val first = a + diff / 2
            out.data[2 * y * w + x] = first.toInt()
            out.data[(2 * y + 1) * w + x] = (first - diff).toInt()
        }
    }
    if (out.h and 1 != 0) System.arraycopy(avg.data, (avg.h - 1) * w, out.data, (out.h - 1) * w, w)
    return out
}

/**
 * Undo the DeltaPalette transform (`InvPalette` with no colours, no deltas and the `AvgAll`
 * predictor, which is what `jxl_from_tree` writes): a negative index adds an entry of libjxl's
 * 72-entry delta table to the `AvgAll` prediction of each colour channel; an index from 0 is a colour
 * of the implicit palette (a 4x4x4 cube from 0, then a 5x5x5 cube from 64).
 */
private fun invDeltaPalette(chans: MutableList<JxlChannel>, bitDepth0: Int) {
    val idx = chans[1]
    val w = idx.w
    val h = idx.h
    val bitDepth = min(bitDepth0, 24)
    val outs = Array(3) { JxlChannel(w, h, idx.hshift, idx.vshift) }
    for (c in 0 until 3) {
        val p = outs[c].data
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val index = idx.data[i]
            val entry = implicitPaletteValue(index, c, bitDepth)
            p[i] = if (index < 0) {
                val left: Long = if (x > 0) p[i - 1].toLong() else if (y > 0) p[i - w].toLong() else 0
                val top: Long = if (y > 0) p[i - w].toLong() else left
                val topright: Long = if (x + 1 < w && y > 0) p[i + 1 - w].toLong() else top
                val leftleft: Long = if (x > 1) p[i - 2].toLong() else left
                val toptop: Long = if (y > 1) p[i - 2 * w].toLong() else top
                val toprightright: Long = if (x + 2 < w && y > 0) p[i + 2 - w].toLong() else topright
                ((6 * top - 2 * toptop + 7 * left + leftleft + toprightright + 3 * topright + 8) / 16 + entry).toInt()
            } else entry
        }
    }
    chans.removeAt(1)
    chans.removeAt(0)
    for (c in 2 downTo 0) chans.add(0, outs[c])
}

/** `GetPaletteValue` with an empty explicit palette (`lib/jxl/modular/transform/palette.h`). */
private fun implicitPaletteValue(index0: Int, c: Int, bitDepth: Int): Int {
    var index = index0
    if (index < 0) {
        index = -(index + 1)
        index %= 1 + 2 * (JXL_DELTA_PALETTE.size / 3 - 1)
        var result = JXL_DELTA_PALETTE[((index + 1) shr 1) * 3 + c] * (if (index and 1 == 0) -1 else 1)
        if (bitDepth > 8) result *= 1 shl (bitDepth - 8)
        return result
    }
    val maxv = (1L shl bitDepth) - 1
    if (index < 64) {
        val v = (index shr (c * 2)) % 4
        return ((v * maxv) shr 2).toInt() + (1 shl max(0, bitDepth - 3))
    }
    index -= 64
    val v = when (c) { 0 -> index; 1 -> index / 5; else -> index / 25 } % 5
    return ((v * maxv) shr 2).toInt()
}

private fun clampedGradient(n: Long, w: Long, l: Long): Long {
    val m = min(n, w)
    val mx = max(n, w)
    val grad = (n + w - l).toInt().toLong()
    return if (l > mx) m else if (l < m) mx else grad
}

private fun select(a: Long, b: Long, c: Long): Long {
    val p = a + b - c
    return if (abs(p - a) < abs(p - b)) a else b
}

/** The weighted ("self-correcting") predictor with libjxl's default header (mode 0). */
private class WeightedState(val xsize: Int) {
    private val p1C = 16L; private val p2C = 10L
    private val p3Ca = 7L; private val p3Cb = 7L; private val p3Cc = 7L; private val p3Cd = 0L; private val p3Ce = 0L
    private val wts: LongArray = [0xd, 0xc, 0xc, 0xc]
    private val prediction = LongArray(4)
    private var pred = 0L
    private val predErrors = Array(4) { LongArray((xsize + 2) * 2) }
    private val error = IntArray((xsize + 2) * 2)

    private fun errorWeight(x: Long, maxweight: Long): Long {
        var shift = floorLog2(x + 1) - 5
        if (shift < 0) shift = 0
        return 4 + ((maxweight * DIV[(x shr shift).toInt()]) shr shift)
    }

    private fun weightedAverage(w: LongArray): Long {
        var sum0 = 0L
        for (i in 0 until 4) sum0 += w[i]
        val logW = floorLog2(sum0)
        var ws = 0L
        for (i in 0 until 4) { w[i] = w[i] shr (logW - 4); ws += w[i] }
        var sum = (ws shr 1) - 1
        for (i in 0 until 4) sum += prediction[i] * w[i]
        return (sum * DIV[(ws - 1).toInt()]) shr 24
    }

    fun predict(x: Int, y: Int, n0: Long, w0: Long, ne0: Long, nw0: Long, nn0: Long, props: LongArray): Long {
        val cur = if (y and 1 != 0) 0 else xsize + 2
        val prev = if (y and 1 != 0) xsize + 2 else 0
        val posN = prev + x
        val posNE = if (x < xsize - 1) posN + 1 else posN
        val posNW = if (x > 0) posN - 1 else posN
        val weights = LongArray(4) { i ->
            errorWeight((predErrors[i][posN] + predErrors[i][posNE] + predErrors[i][posNW]) and 0xffffffffL, wts[i])
        }
        val n = n0 shl 3; val w = w0 shl 3; val ne = ne0 shl 3; val nw = nw0 shl 3; val nn = nn0 shl 3
        val teW = if (x == 0) 0L else error[cur + x - 1].toLong()
        val teN = error[posN].toLong()
        val teNW = error[posNW].toLong()
        val sumWN = teN + teW
        val teNE = error[posNE].toLong()
        var mp = teW
        if (abs(teN) > abs(mp)) mp = teN
        if (abs(teNW) > abs(mp)) mp = teNW
        if (abs(teNE) > abs(mp)) mp = teNE
        props[15] = mp
        prediction[0] = w + ne - n
        prediction[1] = n - (((sumWN + teNE) * p1C) shr 5)
        prediction[2] = w - (((sumWN + teNW) * p2C) shr 5)
        prediction[3] = n - ((teNW * p3Ca + teN * p3Cb + teNE * p3Cc + (nn - n) * p3Cd + (nw - w) * p3Ce) shr 5)
        pred = weightedAverage(weights)
        if (((teN xor teW) or (teN xor teNW)) > 0) return (pred + 3) shr 3
        val mx = max(w, max(ne, n))
        val mn = min(w, min(ne, n))
        pred = max(mn, min(mx, pred))
        return (pred + 3) shr 3
    }

    fun update(v0: Long, x: Int, y: Int) {
        val cur = if (y and 1 != 0) 0 else xsize + 2
        val prev = if (y and 1 != 0) xsize + 2 else 0
        val v = v0 shl 3
        error[cur + x] = (pred - v).toInt()
        for (i in 0 until 4) {
            val err = (abs(prediction[i] - v) + 3) shr 3
            predErrors[i][cur + x] = err and 0xffffffffL
            predErrors[i][prev + x + 1] = (predErrors[i][prev + x + 1] + err) and 0xffffffffL
        }
    }

    companion object {
        private fun floorLog2(v: Long): Int = 63 - java.lang.Long.numberOfLeadingZeros(v)
        private val DIV = LongArray(64) { if (it == 0) 16777216L else (16777216L / (it + 1)) }
    }
}

/** Inverse reversible colour transform on the first three planes, as `lib/jxl/modular/transform/rct.cc`. */
private fun inverseRct(planes: Array<IntArray>, rct: Int) {
    if (rct == 0) return
    val permutation = rct / 7
    val custom = rct % 7
    val in0 = planes[0]; val in1 = planes[1]; val in2 = planes[2]
    val o0 = permutation % 3
    val o1 = (permutation + 1 + permutation / 3) % 3
    val o2 = (permutation + 2 - permutation / 3) % 3
    if (custom == 0) {
        planes[o0] = in0; planes[o1] = in1; planes[o2] = in2
        return
    }
    val out0 = IntArray(in0.size); val out1 = IntArray(in0.size); val out2 = IntArray(in0.size)
    val second = custom shr 1
    val third = custom and 1
    for (i in in0.indices) {
        if (custom == 6) {
            val yv = in0[i]; val co = in1[i]; val cg = in2[i]
            val tmp = yv - (cg shr 1)
            val g = cg + tmp
            val b = tmp - (co shr 1)
            out0[i] = b + co; out1[i] = g; out2[i] = b
        } else {
            val first = in0[i]
            var s = in1[i]
            var t = in2[i]
            if (third == 1) t += first
            if (second == 1) s += first else if (second == 2) s += (first + t) shr 1
            out0[i] = first; out1[i] = s; out2[i] = t
        }
    }
    planes[o0] = out0; planes[o1] = out1; planes[o2] = out2
}

/** Okabe-Ito's colour-blind-safe categorical palette, with a light grey in place of black. */
private val JXL_LEAF_PALETTE: IntArray = [0xE69F00, 0x56B4E9, 0x009E73, 0xF0E442, 0x0072B2, 0xD55E00, 0xCC79A7, 0xDDDDDD]

/**
 * Enlarge a `w x h` float channel by [k] (2, 4 or 8) the way libjxl's `UpsamplingStage` does: each
 * output pixel is a 5x5 kernel applied to the input around its source pixel (edges mirrored), with the
 * same multiply-add order, clamped to the minimum and maximum of that 5x5 window.
 */
internal fun jxlUpsample(src: FloatArray, w: Int, h: Int, k: Int): FloatArray {
    val weights = when (k) { 2 -> JXL_UPSAMPLE2_WEIGHTS; 4 -> JXL_UPSAMPLE4_WEIGHTS; else -> JXL_UPSAMPLE8_WEIGHTS }
    val half = k / 2
    // The kernels of the top-left quadrant come from the weight table; the rest by mirror symmetry.
    val kernel = FloatArray(k * k * 25)
    for (ky in 0 until half) for (kx in 0 until half) {
        val o0 = (ky * k + kx) * 25
        val o1 = (ky * k + (k - 1 - kx)) * 25
        val o2 = ((k - 1 - ky) * k + kx) * 25
        val o3 = ((k - 1 - ky) * k + (k - 1 - kx)) * 25
        for (py in 0 until 5) for (px in 0 until 5) {
            val j = 5 * ky + py
            val i = 5 * kx + px
            val my = min(i, j)
            val mx = max(i, j)
            val wt = weights[5 * half * my - my * (my - 1) / 2 + mx - my]
            kernel[o0 + py * 5 + px] = wt
            kernel[o1 + py * 5 + (4 - px)] = wt
            kernel[o2 + (4 - py) * 5 + px] = wt
            kernel[o3 + (4 - py) * 5 + (4 - px)] = wt
        }
    }
    fun mirror(v0: Int, size: Int): Int {
        var v = v0
        while (v < 0 || v >= size) v = if (v < 0) -v - 1 else 2 * size - 1 - v
        return v
    }
    val ow = w * k
    val out = FloatArray(ow * h * k)
    val win = FloatArray(25)
    for (y in 0 until h) for (x in 0 until w) {
        var lo = Float.POSITIVE_INFINITY
        var hi = Float.NEGATIVE_INFINITY
        for (iy in 0 until 5) {
            val row = mirror(y + iy - 2, h) * w
            for (ix in 0 until 5) {
                val v = src[row + mirror(x + ix - 2, w)]
                win[iy * 5 + ix] = v
                if (v < lo) lo = v
                if (v > hi) hi = v
            }
        }
        for (oy in 0 until k) for (ox in 0 until k) {
            val kb = (k * oy + ox) * 25
            var acc0 = win[0] * kernel[kb]
            var acc1 = win[1] * kernel[kb + 1]
            var acc2 = win[2] * kernel[kb + 2]
            var i = 3
            while (i < 24) {
                acc0 = Math.fma(win[i], kernel[kb + i], acc0)
                acc1 = Math.fma(win[i + 1], kernel[kb + i + 1], acc1)
                acc2 = Math.fma(win[i + 2], kernel[kb + i + 2], acc2)
                i += 3
            }
            acc0 = Math.fma(win[24], kernel[kb + 24], acc0)
            val r = (acc1 + acc2) + acc0
            out[(y * k + oy) * ow + x * k + ox] = min(max(r, lo), hi)
        }
    }
    return out
}
