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
 * `Bitdepth`, `RCT`, `Alpha`, `Orientation`, `GroupShift`, `FramePos`, and several frames with
 * `NotLast` and `BlendMode`. Not supported, and reported in [JxlArtProgram.unsupported]: `Spline`,
 * `Squeeze`, `Upsample`, `XYB`, `DeltaPalette`, `Noise` and the other VarDCT-only switches.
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
) {
    /** The first frame's tree, the one most programs consist of. */
    val tree: JxlNode get() = frames.first().tree

    /** Decode to an image: RGB, or RGBA with `Alpha`, samples scaled to `0..1`. */
    fun render(): Img = toImg()

    /**
     * Decode to raw samples: `channels` planes of `canvasWidth * canvasHeight` ints, after the colour
     * transform and blending, before clamping and orientation.
     */
    fun decodeSamples(): Array<IntArray> {
        val nc = if (alpha) 4 else 3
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
        val nc = if (alpha) 4 else 3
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

    private fun toImg(): Img {
        val (s, ow, oh) = displaySamples()
        val nc = if (alpha) 4 else 3
        val maxv = ((1L shl bitDepth) - 1).toFloat()
        return Img(ow, oh, nc, FloatArray(s.size) { s[it] / maxv })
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
                "Squeeze", "XYB", "CbYCr", "Gaborish", "DeltaPalette", "PQ", "HLG", "Rec2100", "P3", "16BitBuffers", "Animation" -> {
                    if (t in JXL_UNSUPPORTED_FLAGS) unsupported += t
                }
                "Upsample", "Upsample_EC" -> if (tok() != "1") unsupported += t
                "HiddenChannel", "FloatExpBits", "EPF" -> { tok(); unsupported += t }
                "Duration", "SplineQuantizationAdjustment" -> tok()
                "AnimationFPS" -> { tok(); tok() }
                "XYBFactors" -> { repeat(3) { tok() }; unsupported += t }
                "Noise" -> { repeat(8) { tok() }; unsupported += t }
                "Spline" -> { var c = tok(); while (c != "EndSpline" && c != "") c = tok(); unsupported += t }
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
        frames += JxlArtFrame(tree, width, height, x0, y0, rct, groupShift, if (frames.isEmpty()) JxlBlend.Replace else blend, leafIndex)
        if (!notLast) break
    }
    return JxlArtProgram(frames, bitDepth, alpha, orientation, canvasW, canvasH, unsupported.toList())
}

private val JXL_UNSUPPORTED_FLAGS: Set<String> = ["Squeeze", "XYB", "CbYCr", "Gaborish", "DeltaPalette"]

// ---------------------------------------------------------------------------------------------
// Decoding
// ---------------------------------------------------------------------------------------------

private fun decodeFrame(f: JxlArtFrame, nc: Int, leafOut: IntArray? = null, leafChannel: Int = 0): Array<IntArray> {
    val planes = Array(nc) { IntArray(f.width * f.height) }
    val groupDim = 128 shl f.groupShift
    if (f.width <= groupDim && f.height <= groupDim) {
        // Everything fits in one group, so it is coded in the global section: stream id 0.
        decodeRegion(f, planes, 0, 0, f.width, f.height, 0, leafOut, leafChannel)
    } else {
        val dcDim = groupDim * 8
        val numDc = ((f.width + dcDim - 1) / dcDim) * ((f.height + dcDim - 1) / dcDim)
        val gx = (f.width + groupDim - 1) / groupDim
        val gy = (f.height + groupDim - 1) / groupDim
        for (j in 0 until gy) for (i in 0 until gx) {
            val g = j * gx + i
            // ModularStreamId::ModularAC: after the global, 3 * DC-group and 17 quant-table streams.
            val stream = 1 + 3 * numDc + 17 + g
            val x0 = i * groupDim
            val y0 = j * groupDim
            decodeRegion(f, planes, x0, y0, min(groupDim, f.width - x0), min(groupDim, f.height - y0), stream, leafOut, leafChannel)
        }
    }
    inverseRct(planes, f.rct)
    return planes
}

/** Decode one group: each channel in turn, every pixel predicted by the tree with zero residual. */
private fun decodeRegion(
    f: JxlArtFrame, planes: Array<IntArray>, rx: Int, ry: Int, w: Int, h: Int, stream: Int,
    leafOut: IntArray?, leafChannel: Int,
) {
    val nc = planes.size
    val buf = Array(nc) { IntArray(w * h) }
    val props = LongArray(16 + 4 * nc)
    for (c in 0 until nc) {
        val p = buf[c]
        val wp = WeightedState(w)
        for (y in 0 until h) {
            props[0] = c.toLong()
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
                // Prev properties: earlier channels of the same size, nearest first.
                var o = 16
                for (j in c - 1 downTo 0) {
                    val r = buf[j]
                    val v = r[i].toLong()
                    val vleft = if (x > 0) r[i - 1].toLong() else 0L
                    val vtop = if (y > 0) r[i - w].toLong() else vleft
                    val vtopleft = if (x > 0 && y > 0) r[i - 1 - w].toLong() else vleft
                    val pr = clampedGradient(vleft, vtop, vtopleft)
                    props[o++] = abs(v); props[o++] = v; props[o++] = abs(v - pr); props[o++] = v - pr
                }
                while (o < props.size) props[o++] = 0

                var n = f.tree
                while (n is JxlNode.Split) n = if (props[n.property] > n.value) n.greater else n.otherwise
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
                if (leafOut != null && c == leafChannel) leafOut[(ry + y) * f.width + rx + x] = leaf.index
            }
        }
    }
    for (c in 0 until nc) for (y in 0 until h) System.arraycopy(buf[c], y * w, planes[c], (ry + y) * f.width + rx, w)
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
