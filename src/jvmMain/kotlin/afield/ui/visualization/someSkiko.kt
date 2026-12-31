package afield.ui.visualization

import afield.graphics.three.ThreeInteractiveObject
import afield.graphics.three.three

import afield.geometry.path.EditableFLineViewState
import afield.geometry.path.FLine
import afield.geometry.path.scale
import afield.geometry.path.start
import afield.document.graph.Box
import afield.examples.graphics.FLineGeometryExamples
import afield.ui.output.registerFLineClickCallback
import afield.ui.output.registerFLineHoverCallback
import afield.ai.learning.*
import afield.ai.retrieval.*
import afield.animation.interpolation.*
import afield.animation.keyframes.*
import afield.animation.motion.*
import afield.app.commands.*
import afield.app.diagnostics.*
import afield.audio.analysis.*
import afield.audio.synth.*
import afield.data.collections.*
import afield.data.formats.*
import afield.data.graph.*
import afield.data.sorting.*
import afield.document.context.*
import afield.document.graph.*
import afield.document.properties.*
import afield.document.workspace.*
import afield.geometry.mesh.*
import afield.geometry.path.*
import afield.geometry.spatial.*
import afield.graphics.color.*
import afield.graphics.interaction.*
import afield.graphics.nile.explicitFillRule
import afield.graphics.render.*
import afield.graphics.shader.*
import afield.graphics.text.*
import afield.graphics.vulkan.buffers.*
import afield.io.osc.*
import afield.io.process.*
import afield.lang.lambda.*
import afield.lang.python.*
import afield.lang.remotejs.*
import afield.lang.stacksl.*
import afield.math.autodiff.*
import afield.math.control.*
import afield.math.estimation.*
import afield.math.functions.*
import afield.math.linalg.*
import afield.math.optimization.*
import afield.math.statistics.*
import afield.math.units.*
import afield.media.image.*
import afield.media.video.*
import afield.runtime.execution.*
import afield.runtime.languages.*
import afield.runtime.lifecycle.*
import afield.simulation.agents.*
import afield.simulation.automata.*
import afield.simulation.particles.*
import afield.study.build.*
import afield.study.evidence.*
import afield.study.search.*
import afield.study.source.*
import afield.study.ui.*
import afield.ui.controls.*
import afield.ui.output.*
import afield.ui.visualization.*
import org.jetbrains.skia.*
import org.jetbrains.skia.svg.SVGCanvas
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import afield.ui.escapeHtml

/**
 * Drawing [FLine]s into a box's output as SVG: [Box.lines] and [Box.l] display them, [linesToHTML]
 * and [drawToSVG] return the markup, and [outputTo] draws one line onto a Skia `Canvas`.
 *
 * Lines carrying [FLine.onClick] or [FLine.hoverColor] are drawn as interactive SVG with click
 * callbacks; everything else goes through Skia's SVG canvas.
 */

/**
 * The exact HTML a non-editable [Box.lines] would display, without displaying it.
 *
 * Every `lines(...)` overload builds this and hands it to `display`, and the branch it takes is not
 * a choice the caller makes: a line carrying [FLine.onClick] or [FLine.hoverColor] gets the
 * interactive SVG (click callbacks registered, topology and picking metadata emitted), everything
 * else gets Skia's SVG canvas. Both come back wrapped in the `afield-lines-output` div the box
 * output panel measures itself from.
 *
 * It is a separate function because a value that renders *itself* — a [afield.ui.visualization.ToHTML], and
 * `afield.ui.visualization.Chart` in particular — has no `Box` to display into, and had no way to reach this path
 * without reimplementing it and losing the interactive branch. Every drawn figure in Field should
 * be the same markup whether a box drew it or a value drew itself.
 *
 * @param w Output SVG width in pixels; `-1.0` derives it from the geometry's bounds.
 * @param h Output SVG height in pixels; `-1.0` derives it from the geometry's bounds.
 * @param fitToSize If true, uniformly scales and offsets the lines to fit inside [w]x[h] with padding.
 */
fun linesToHTML(
    lines: List<FLine>,
    w: Double = -1.0,
    h: Double = -1.0,
    fitToSize: Boolean = false,
): String = linesToHTML(lines, w, h, fitToSize, frame = null)

/** [linesToHTML] framed on [frame] (source coordinates) rather than on these lines' own bounds. */
internal fun linesToHTML(
    lines: List<FLine>, w: Double, h: Double, fitToSize: Boolean, frame: afield.app.protocol.Rect?,
    callbackKey: String? = null, dragId: String? = null, handles: String? = null,
    transition: Double = 0.0, viewId: String? = null, size: Pair<Double, Double>? = null,
): String {
    val renderable = lines.renderableLines()
    val fit = computeFitTransform(renderable, w, h, fitToSize, frame)
    return if (needsInteractiveSvg(renderable)) {
        val pairs = renderable.map { it to it.applyFit(fit) }
        wrapLinesOutput(
            buildInteractiveSVG(pairs, w, h, fit, callbackKey),
            frame?.let { framedBounds(it, fit) } ?: pairs.map { it.second }.combinedRenderableBoundsOrNull(),
            dragId, handles, transition, viewId, size
        )
    } else {
        skiaLinesOutput(renderable.map { it.applyFit(fit) }, w, h, fit, frame, dragId, handles, transition, viewId, size)
    }
}

/**
 * [scaled] through Skia's SVG canvas, wrapped with the bounds the viewer fits.
 *
 * [drawToSVG] moves an axis with no given size so that this display's content starts at zero. Under a
 * held or fixed [frame] that would slide the drawing against the frame as its content changes, so there
 * the frame's own size stands in for the missing one and the lines stay in their own coordinates. A
 * frame held from a straight line can have no width or height; that axis still needs a size to stay put.
 */
private fun skiaLinesOutput(
    scaled: List<FLine>, w: Double, h: Double, fit: FitTransform?, frame: afield.app.protocol.Rect?,
    dragId: String? = null, handles: String? = null, transition: Double = 0.0, viewId: String? = null,
    size: Pair<Double, Double>? = null,
): String {
    val drawnW = if (frame != null && w <= 0.0) max(1.0, frame.w) else w
    val drawnH = if (frame != null && h <= 0.0) max(1.0, frame.h) else h
    return wrapLinesOutput(
        drawToSVG(scaled, drawnW, drawnH),
        frame?.let { framedBounds(it, fit) } ?: renderedSvgBoundsFor(scaled, drawnW, drawnH),
        dragId, handles, transition, viewId, size
    )
}

/**
 * Render one or more [FLine]s to SVG and display them in an output channel.
 * If any FLine has [FLine.onClick] or [FLine.hoverColor] set, an interactive
 * SVG is generated instead of using the Skia canvas renderer.
 *
 * @param channel Output channel name (disclosure panel).
 * @param w Output SVG width in pixels.
 * @param h Output SVG height in pixels.
 * @param fitToSize If true, uniformly scales and offsets the lines to fit inside [w]x[h] with padding.
 * @param editable If true, points can be dragged; the returned state's `currentLines()` reads them.
 * @param framing how successive displays are framed; see [LinesFraming]
 * @param onDrag receives pointer drags across the drawing, in the lines' own coordinates. The drawing
 *   stays an ordinary, redrawable `lines` output, so a figure can animate and be dragged at once
 *   (pluck a string while it rings); an editable widget is for moving the drawing's own points.
 * @param onEditCommitted With [editable], receives detached copies of the lines each time a drag
 *   finishes. Keep it short; it runs on the server's message thread.
 * @param transition seconds over which lines with an [FLine.key] morph from the previous display to this
 *   one, while new keys fade in and missing ones fade out; 0 replaces the drawing at once.
 * @param onView receives the part of the drawing the viewer shows after the user pans or zooms it, in
 *   the lines' own coordinates, so a drawing can add detail where it is being looked at.
 * @param sizePanel If true, the panel takes the picture's size, [w] by [h] pixels, instead of opening at its
 *   usual size with the picture fitted inside: for a figure that should fill a presentation slide.
 * @param under a picture to draw the lines over, stretched to fill [w] by [h]. With [onDrag] it is a photograph you can
 *   draw on. Shown larger than it is, its pixels stay square.
 */
@JvmOverloads
fun Box.lines(
    vararg m: FLine,
    channel: String = "lines",
    w: Double = -1.0,
    h: Double = -1.0,
    fitToSize: Boolean = false,
    editable: Boolean = false,
    drawing: Boolean = false,
    liveDrawing: Boolean = false,
    framing: LinesFraming = LinesFraming.Auto,
    handles: List<LinesHandle> = emptyList(),
    onDrag: ((LinesDragEvent) -> Unit)? = null,
    transition: Double = 0.0,
    onView: ((LinesViewEvent) -> Unit)? = null,
    sizePanel: Boolean = false,
    under: Img? = null,
    onEditCommitted: ((List<FLine>) -> Unit)? = null,
): EditableFLineViewState? {
    require(under == null || w > 0 && h > 0) { "a picture under lines needs a size: give w and h" }
    val lines = m.asList().renderableLines()
    val frame = linesFrame(channel, lines, framing)
    if (editable) {
        val fit = computeFitTransform(lines, w, h, fitToSize, frame)
        val pairs = lines.map { it to it.applyFit(fit) }
        val widget = buildEditableSVGWidget(pairs, fit, w, h, drawingEnabled = drawing, liveDrawingEnabled = liveDrawing, onEditCommitted = onEditCommitted)
        display(channel, widget.html.withPictureUnder(under, w, h))
        return widget.viewState
    }
    val fit = computeFitTransform(lines, w, h, fitToSize, frame)
    display(channel, linesToHTML(lines, w, h, fitToSize, frame, callbackKey = "$documentScope/$id/$channel",
        dragId = onDrag?.let { registerLinesDrag(this, channel, fit, it, handles) },
        handles = if (onDrag != null) linesHandlesAttribute(handles, fit) else null,
        transition = transition,
        viewId = onView?.let { registerLinesView(this, channel, fit, it) },
        size = if (sizePanel && w > 0 && h > 0) w to h else null).withPictureUnder(under, w, h))
    return null
}

/**
 * Render a list of [FLine]s to SVG and display them in an output channel.
 * If any FLine has [FLine.onClick] or [FLine.hoverColor] set, an interactive
 * SVG is generated instead of using the Skia canvas renderer.
 *
 * @param channel Output channel name (disclosure panel).
 * @param w Output SVG width in pixels.
 * @param h Output SVG height in pixels.
 * @param fitToSize If true, uniformly scales and offsets the lines to fit inside [w]x[h] with padding.
 * @param editable If true, points can be dragged; the returned state's `currentLines()` reads them.
 * @param framing how successive displays are framed; see [LinesFraming]
 * @param onDrag receives pointer drags across the drawing, in the lines' own coordinates. The drawing
 *   stays an ordinary, redrawable `lines` output, so a figure can animate and be dragged at once
 *   (pluck a string while it rings); an editable widget is for moving the drawing's own points.
 * @param onEditCommitted With [editable], receives detached copies of the lines each time a drag
 *   finishes. Keep it short; it runs on the server's message thread.
 * @param transition seconds over which lines with an [FLine.key] morph from the previous display to this
 *   one, while new keys fade in and missing ones fade out; 0 replaces the drawing at once.
 * @param onView receives the part of the drawing the viewer shows after the user pans or zooms it, in
 *   the lines' own coordinates, so a drawing can add detail where it is being looked at.
 * @param sizePanel If true, the panel takes the picture's size, [w] by [h] pixels, instead of opening at its
 *   usual size with the picture fitted inside: for a figure that should fill a presentation slide.
 * @param under a picture to draw the lines over, stretched to fill [w] by [h]. With [onDrag] it is a photograph you can
 *   draw on. Shown larger than it is, its pixels stay square.
 */
@JvmOverloads
fun Box.lines(
    m: List<FLine>,
    channel: String = "lines",
    w: Double = -1.0,
    h: Double = -1.0,
    fitToSize: Boolean = false,
    editable: Boolean = false,
    drawing: Boolean = false,
    liveDrawing: Boolean = false,
    framing: LinesFraming = LinesFraming.Auto,
    handles: List<LinesHandle> = emptyList(),
    onDrag: ((LinesDragEvent) -> Unit)? = null,
    transition: Double = 0.0,
    onView: ((LinesViewEvent) -> Unit)? = null,
    sizePanel: Boolean = false,
    under: Img? = null,
    onEditCommitted: ((List<FLine>) -> Unit)? = null,
): EditableFLineViewState? {
    require(under == null || w > 0 && h > 0) { "a picture under lines needs a size: give w and h" }
    val lines = m.renderableLines()
    val frame = linesFrame(channel, lines, framing)
    if (editable) {
        val fit = computeFitTransform(lines, w, h, fitToSize, frame)
        val pairs = lines.map { it to it.applyFit(fit) }
        val widget = buildEditableSVGWidget(pairs, fit, w, h, drawingEnabled = drawing, liveDrawingEnabled = liveDrawing, onEditCommitted = onEditCommitted)
        display(channel, widget.html.withPictureUnder(under, w, h))
        return widget.viewState
    }
    val fit = computeFitTransform(lines, w, h, fitToSize, frame)
    display(channel, linesToHTML(lines, w, h, fitToSize, frame, callbackKey = "$documentScope/$id/$channel",
        dragId = onDrag?.let { registerLinesDrag(this, channel, fit, it, handles) },
        handles = if (onDrag != null) linesHandlesAttribute(handles, fit) else null,
        transition = transition,
        viewId = onView?.let { registerLinesView(this, channel, fit, it) },
        size = if (sizePanel && w > 0 && h > 0) w to h else null).withPictureUnder(under, w, h))
    return null
}

/**
 * Render [FLine]s from a map, optionally splitting by channel.
 * If any FLine has [FLine.onClick] or [FLine.hoverColor] set, an interactive
 * SVG is generated instead of using the Skia canvas renderer.
 *
 * @param w Output SVG width in pixels.
 * @param h Output SVG height in pixels.
 * @param fitToSize If true, uniformly scales and offsets the lines to fit inside [w]x[h] with padding.
 * @param splitByChannel If true, each map entry is displayed in its own channel key.
 * @param channel When [splitByChannel] is false, all lines are combined and displayed here.
 */
@JvmOverloads
fun Box.lines(
    linesByChannel: Map<String, List<FLine>>,
    w: Double = -1.0,
    h: Double = -1.0,
    fitToSize: Boolean = false,
    splitByChannel: Boolean = false,
    channel: String = "lines",
    editable: Boolean = false,
    drawing: Boolean = false,
    liveDrawing: Boolean = false,
    framing: LinesFraming = LinesFraming.Auto,
    onEditCommitted: ((List<FLine>) -> Unit)? = null,
): Map<String, EditableFLineViewState> {
    val filteredLinesByChannel = linesByChannel.mapValues { (_, lines) -> lines.renderableLines() }
    val allLines = filteredLinesByChannel.values.flatten()
    // One framing for the whole map, so split channels keep the same scale as each other.
    val frame = linesFrame(if (splitByChannel) linesByChannel.keys.joinToString("\u0000") else channel, allLines, framing)
    val fit = computeFitTransform(allLines, w, h, fitToSize, frame)
    val states = linkedMapOf<String, EditableFLineViewState>()
    if (splitByChannel) {
        filteredLinesByChannel.forEach { (channelName, lines) ->
            val hasInteractive = needsInteractiveSvg(lines)
            if (editable) {
                val pairs = lines.map { it to it.applyFit(fit) }
                val widget = buildEditableSVGWidget(pairs, fit, w, h, drawingEnabled = drawing, liveDrawingEnabled = liveDrawing, onEditCommitted = onEditCommitted)
                display(channelName, widget.html)
                states[channelName] = widget.viewState
            } else if (hasInteractive) {
                val pairs = lines.map { it to it.applyFit(fit) }
                display(channelName, wrapLinesOutput(buildInteractiveSVG(pairs, w, h, fit, "$documentScope/$id/$channelName"),
                    frame?.let { framedBounds(it, fit) } ?: pairs.map { it.second }.combinedRenderableBoundsOrNull()))
            } else {
                display(channelName, skiaLinesOutput(lines.map { it.applyFit(fit) }, w, h, fit, frame))
            }
        }
    } else {
        val hasInteractive = needsInteractiveSvg(allLines)
        if (editable) {
            val pairs = allLines.map { it to it.applyFit(fit) }
            val widget = buildEditableSVGWidget(pairs, fit, w, h, drawingEnabled = drawing, liveDrawingEnabled = liveDrawing, onEditCommitted = onEditCommitted)
            display(channel, widget.html)
            states[channel] = widget.viewState
        } else if (hasInteractive) {
            val pairs = allLines.map { it to it.applyFit(fit) }
            display(channel, wrapLinesOutput(buildInteractiveSVG(pairs, w, h, fit, "$documentScope/$id/$channel"),
                frame?.let { framedBounds(it, fit) } ?: pairs.map { it.second }.combinedRenderableBoundsOrNull()))
        } else {
            display(channel, skiaLinesOutput(allLines.map { it.applyFit(fit) }, w, h, fit, frame))
        }
    }
    return states
}


/**
 * Convenience wrapper for example maps.
 *
 * Uses smaller defaults and [fitToSize] true so small demos are easy to view.
 */
fun Box.l(
    m: Map<String, List<FLine>>,
    w: Double = 200.0,
    h: Double = 200.0,
    fitToSize: Boolean = true
) = lines(m, w = w, h = h, fitToSize = fitToSize)

private fun Map<String, List<FLine>>.namespaced(prefix: String): Map<String, List<FLine>> =
    this.mapKeys { (k, _) -> "$prefix/$k" }

private fun FLine.safeFast2DBoundsOrNull() = runCatching { fast2DBounds() }.getOrNull()?.takeIf {
    it.x.isFinite() && it.y.isFinite() && it.w.isFinite() && it.h.isFinite() && it.w >= 0.0 && it.h >= 0.0
}

private fun Collection<FLine>.renderableLines(): List<FLine> =
    filter { it.safeFast2DBoundsOrNull() != null }

private fun Collection<FLine>.combinedRenderableBoundsOrNull() =
    mapNotNull { it.safeFast2DBoundsOrNull() }.reduceOrNull { a, b -> a.union(b) }

private fun emptySvg(w: Double, h: Double): String {
    val width = if (w > 0.0) w else 1.0
    val height = if (h > 0.0) h else 1.0
    return """<svg xmlns="http://www.w3.org/2000/svg" width="$width" height="$height" style="overflow:visible"/>"""
}

/** This markup with [picture] behind everything in its first `<svg>`, over the whole of [w] by [h]. */
private fun String.withPictureUnder(picture: Img?, w: Double, h: Double): String {
    if (picture == null) return this
    val open = Regex("<svg\\b[^>]*?(/?)>").find(this) ?: return this
    val pixels = if (w > picture.width * 1.01) " style=\"image-rendering:pixelated\"" else ""
    val image = """<image width="${jsonN(w)}" height="${jsonN(h)}" preserveAspectRatio="none"$pixels """ +
        """href="data:image/png;base64,${java.util.Base64.getEncoder().encodeToString(picture.toPngBytes())}"/>"""
    val tag = if (open.groupValues[1] == "/") open.value.dropLast(2) + ">" + image + "</svg>" else open.value + image
    return replaceRange(open.range, tag)
}

private fun wrapLinesOutput(
    svg: String, bounds: afield.app.protocol.Rect? = null, dragId: String? = null, handles: String? = null,
    transition: Double = 0.0, viewId: String? = null, size: Pair<Double, Double>? = null,
): String {
    // With a size the viewer keeps the picture at w by h pixels; without one it fits it to the panel.
    val sizeAttrs = size?.let { (w, h) -> """ data-afield-figure-width="${jsonN(w)}" data-afield-figure-height="${jsonN(h)}"""" } ?: ""
    val boundsAttrs = bounds?.let {
        """ data-afield-bounds-x="${jsonN(it.x)}" data-afield-bounds-y="${jsonN(it.y)}" data-afield-bounds-w="${jsonN(it.w)}" data-afield-bounds-h="${jsonN(it.h)}""""
    } ?: ""
    val dragAttr = dragId?.let { """ data-afield-drag="${escapeHtml(it)}"""" } ?: ""
    val handlesAttr = handles?.let { """ data-afield-handles="${escapeHtml(it)}"""" } ?: ""
    val transitionAttr = if (transition > 0.0 && transition.isFinite()) """ data-afield-transition="${jsonN(transition)}"""" else ""
    val viewAttr = viewId?.let { """ data-afield-view="${escapeHtml(it)}"""" } ?: ""
    return """<div class="afield-lines-output" data-afield-lines-output="true"$boundsAttrs$dragAttr$handlesAttr$transitionAttr$viewAttr$sizeAttrs>$svg</div>"""
}

/**
 * Show the rectangle from 0, 0 to [w], [h] of these [lines] in [channel], at [w] by [h] pixels: the panel
 * takes the picture's size, where `lines(...)` fits the picture to the panel's.
 */
internal fun Box.linesAtSize(lines: List<FLine>, channel: String, w: Double, h: Double) =
    display(channel, wrapLinesOutput(drawToSVG(lines.renderableLines(), w, h), afield.app.protocol.Rect(0.0, 0.0, w, h), size = w to h))

/**
 * A pointer dragged across a `lines(...)` drawing, in the lines' own coordinates: [phase] is
 * [Phase.START] on press, [Phase.MOVE] while the pointer moves pressed (at most once a frame), and
 * [Phase.END] on release.
 *
 * [handle] is the name of the [LinesHandle] the drag holds, the same on every event of one drag,
 * or null when the press took no handle. A handle drag's [x] and [y] are where the handle is being
 * put (the pointer less the offset it was grabbed at), so a handle never jumps on press; [value]
 * reads the one that matters for a handle bound to x or to y.
 */
data class LinesDragEvent(
    val x: Double, val y: Double, val phase: Phase,
    val handle: String? = null,
    /** [x] for a drag holding a handle bound to x, [y] for one bound to y, otherwise [x]. */
    val value: Double = x,
) {
    enum class Phase { START, MOVE, END }
}

private fun renderedSvgBoundsFor(lines: Collection<FLine>, w: Double, h: Double): afield.app.protocol.Rect? {
    val bounds = lines.combinedRenderableBoundsOrNull() ?: return null
    return afield.app.protocol.Rect(
        if (w <= 0.0) 0.0 else bounds.x,
        if (h <= 0.0) 0.0 else bounds.y,
        bounds.w,
        bounds.h
    )
}

/** The bounds a held or fixed [frame] (source coordinates) occupies in the drawn SVG: through [fit] when there is one. */
private fun framedBounds(frame: afield.app.protocol.Rect, fit: FitTransform?): afield.app.protocol.Rect {
    if (fit == null) return frame
    val s = fit.scale.toDouble()
    return afield.app.protocol.Rect((frame.x + fit.offsetX) * s, (frame.y + fit.offsetY) * s, frame.w * s, frame.h * s)
}

/**
 * How a `lines(...)` output is framed in its panel from one display to the next.
 *
 * The viewer fits each display to a rectangle: by default the bounds of the lines just drawn. For a
 * static drawing that is right, but an animation redrawn every frame is then refitted every frame,
 * so anything moving near the edge rescales and shifts the whole picture.
 *
 * - [Auto], the default: a display from an animation (code running on the Runloop, as `loop { }` and
 *   `frames { }` bodies do) keeps the framing of the box's last display on that channel in this run;
 *   any other display (the box's own run, a slider callback) fits its own lines, as before.
 * - [Fit] fits every display to its own lines.
 * - [Hold] fits the first display of a run and keeps that framing until the box runs again or stops.
 * - [fixed] frames every display on a rectangle you give, in the lines' own coordinates.
 */
sealed interface LinesFraming {
    data object Auto : LinesFraming
    data object Fit : LinesFraming
    data object Hold : LinesFraming
    data class Fixed(val x: Double, val y: Double, val w: Double, val h: Double) : LinesFraming {
        init { require(listOf(x, y, w, h).all { it.isFinite() } && w > 0 && h > 0) { "A fixed frame needs a finite, positive size" } }
    }

    companion object {
        /** Frame every display on `x, y, w, h`, in the lines' own coordinates. */
        fun fixed(x: Double, y: Double, w: Double, h: Double): LinesFraming = Fixed(x, y, w, h)
    }
}

/** True while a display comes from an animation; the Runloop thread runs `loop { }` and `frames { }`. Tests replace it. */
internal var linesDisplayIsAnimation: () -> Boolean = { afield.runtime.lifecycle.Runloop.isMainThread }

private data class HeldLinesFrame(val launchEpoch: Int, val bounds: afield.app.protocol.Rect)

private val heldLinesFrames = java.util.WeakHashMap<Box, MutableMap<String, HeldLinesFrame>>()

/**
 * The frame this display of [channel] is drawn on, or null to fit the lines' own bounds. A held
 * frame belongs to one launch of the box: stopping it (and so relaunching it, or a presentation's
 * Reset: figures) moves `launchEpoch` on, and the next display frames itself afresh.
 */
internal fun Box.linesFrame(channel: String, lines: Collection<FLine>, framing: LinesFraming): afield.app.protocol.Rect? {
    if (framing is LinesFraming.Fixed) return afield.app.protocol.Rect(framing.x, framing.y, framing.w, framing.h)
    val content = lines.combinedRenderableBoundsOrNull() ?: return null
    val epoch = launchEpoch.get()
    synchronized(heldLinesFrames) {
        val held = heldLinesFrames.getOrPut(this) { HashMap() }
        val current = held[channel]?.takeIf { it.launchEpoch == epoch }?.bounds
        val hold = when (framing) {
            LinesFraming.Hold -> true
            LinesFraming.Auto -> linesDisplayIsAnimation()
            else -> false
        }
        if (hold && current != null) return current
        held[channel] = HeldLinesFrame(epoch, content)
        // The first held display, and every display that fits itself, draw exactly as before.
        return if (hold) content else null
    }
}

/**
 * Showcase: render all [FLineGeometryExamples] with sensible defaults.
 *
 * Each example is displayed via [l] so you can quickly inspect the full set.
 */
fun Box.showFLineGeometryExamples(w: Double = 200.0, h: Double = 200.0, fitToSize: Boolean = true) {
    val examples = listOf(
        "spiralCurvature" to FLineGeometryExamples.spiralCurvatureExample(),
        "offsetShape" to FLineGeometryExamples.offsetShapeExample(),
        "booleanOps" to FLineGeometryExamples.booleanOperationsExample(),
        "smoothSimplify" to FLineGeometryExamples.smoothAndSimplifyExample(),
        "tangentNormal" to FLineGeometryExamples.tangentNormalExample(),
        "morphing" to FLineGeometryExamples.morphingExample(),
        "pattern" to FLineGeometryExamples.patternExample(),
        "transformations3D" to FLineGeometryExamples.transformations3DExample(),
        "convexHull" to FLineGeometryExamples.convexHullExample(),
        "adaptiveSampling" to FLineGeometryExamples.adaptiveSamplingExample(),
        "comprehensiveDemo" to FLineGeometryExamples.comprehensiveDemo(),
        "arcs" to FLineGeometryExamples.arcExample(),
        "noise" to FLineGeometryExamples.noiseComparisonExample(),
        "curveCombination" to FLineGeometryExamples.curveCombinationExample(),
        "parameterization" to FLineGeometryExamples.parameterizationExample(),
        "complexComposition" to FLineGeometryExamples.complexCompositionExample(),
        "smileSpline" to FLineGeometryExamples.smileSplineExample(),
        "smileGaussianProcess" to FLineGeometryExamples.smileGaussianProcessExample(),
        "akimaInterpolation" to FLineGeometryExamples.akimaInterpolationExample()
    )

    examples.forEach { (name, m) ->
        l(m.namespaced(name), w = w, h = h, fitToSize = fitToSize)
    }
}

/**
 * Render a list of [FLine]s into an SVG string.
 *
 * If [w] or [h] are -1, the SVG size is derived from the line bounds.
 */
fun drawToSVG(n: List<FLine>, w: Double = -1.0, h: Double = -1.0): String {
    val lines = n.renderableLines()
    if (lines.isEmpty()) return emptySvg(w, h)

    val ba = ByteArrayOutputStream()
    val o = OutputWStream(ba)

    val bounds = lines.combinedRenderableBoundsOrNull() ?: return emptySvg(w, h)
    val autoWidth = w <= 0.0
    val autoHeight = h <= 0.0
    var we = w
    var he = h
    if (autoWidth) we = max(1.0, bounds.w)
    if (autoHeight) he = max(1.0, bounds.h)

    val renderedLines = if (autoWidth || autoHeight) {
        val tx = if (autoWidth) -bounds.x else 0.0
        val ty = if (autoHeight) -bounds.y else 0.0
        lines.map { line ->
            line.transform { p -> vec(p.x + tx, p.y + ty, p.z) }
        }
    } else {
        lines
    }

    // The SVG is emitted with overflow:visible, so geometry outside w×h is meant to show. Skia culls
    // anything wholly outside its canvas, though, so a line drawn past the edge used to vanish
    // (an empty <svg/>). When content leaves the canvas, draw on a canvas that covers it, shifted so
    // nothing is negative, and keep the root's width/height at w×h with the shift undone by a <g>.
    val drawnBounds = if (autoWidth || autoHeight) renderedLines.combinedRenderableBoundsOrNull() else bounds
    val margin = 64.0 // stroke width, point markers and text reach past the geometric bounds
    val overflows = drawnBounds != null && (drawnBounds.x < 0.0 || drawnBounds.y < 0.0 ||
        drawnBounds.x + drawnBounds.w > we || drawnBounds.y + drawnBounds.h > he)
    val shiftX = if (overflows && drawnBounds.x < 0.0) -drawnBounds.x + margin else 0.0
    val shiftY = if (overflows && drawnBounds.y < 0.0) -drawnBounds.y + margin else 0.0
    val canvasW = if (overflows) max(we, drawnBounds.x + drawnBounds.w + margin) + shiftX else we
    val canvasH = if (overflows) max(he, drawnBounds.y + drawnBounds.h + margin) + shiftY else he
    val toDraw = if (shiftX != 0.0 || shiftY != 0.0)
        renderedLines.map { line -> line.transform { p -> vec(p.x + shiftX, p.y + shiftY, p.z) } }
    else renderedLines

    var s: Canvas? = null
    try {
        s = SVGCanvas.make(Rect.makeWH(canvasW.toFloat(), canvasH.toFloat()), o, true, true)

        toDraw.forEach {
            outputTo(it, s)
        }
    } finally {
        runCatching { s?.close() }
        runCatching { o.close() }
    }

    val hack = "xmlns=\"http://www.w3.org/2000/svg\""
    var svg = ba.toString().replace(hack, " style='overflow:visible' " + hack)
    if (overflows) svg = restoreCanvasSize(svg, we, he, shiftX, shiftY)
    return svg
}

/**
 * [lines] as an SVG page [widthMm] by [heightMm] millimetres, for printing or cutting at its true size: one unit of the
 * lines' coordinates is one millimetre, and 0, 0 is the top left corner of the page. Print it at 100%, not fitted to the paper.
 * For a pen plotter, [afield.geometry.leaper.plotterSvg] writes strokes only and fits the drawing into the page.
 */
fun drawToSVGPage(lines: List<FLine>, widthMm: Double, heightMm: Double): String {
    require(widthMm > 0.0 && heightMm > 0.0) { "A page needs a positive size, not $widthMm by $heightMm" }
    val svg = drawToSVG(lines, widthMm, heightMm)
    val open = Regex("<svg\\b[^>]*>").find(svg) ?: return svg
    val size = """width="${jsonN(widthMm)}mm" height="${jsonN(heightMm)}mm" viewBox="0 0 ${jsonN(widthMm)} ${jsonN(heightMm)}""""
    val bare = open.value.replace(Regex("\\s(width|height|viewBox)=\"[^\"]*\""), "")
    return svg.replaceRange(open.range, bare.replaceFirst("<svg", "<svg $size"))
}

/** Puts the root `<svg>` back to [w]×[h] and undoes the drawing shift, after an enlarged-canvas render. */
private fun restoreCanvasSize(svg: String, w: Double, h: Double, shiftX: Double, shiftY: Double): String {
    val open = Regex("<svg\\b[^>]*?(/?)>").find(svg) ?: return svg
    val selfClosing = open.groupValues[1] == "/"
    val tag = open.value
        .replace(Regex("\\bwidth=\"[^\"]*\""), "width=\"${jsonN(w)}\"")
        .replace(Regex("\\bheight=\"[^\"]*\""), "height=\"${jsonN(h)}\"")
    if (selfClosing) return svg.replaceRange(open.range, tag)
    val close = svg.lastIndexOf("</svg>")
    if (close < 0) return svg.replaceRange(open.range, tag)
    val body = svg.substring(open.range.last + 1, close)
    val wrapped = if (shiftX != 0.0 || shiftY != 0.0)
        "<g transform=\"translate(${jsonN(-shiftX)} ${jsonN(-shiftY)})\">$body</g>" else body
    return svg.substring(0, open.range.first) + tag + wrapped + svg.substring(close)
}

internal data class FitTransform(val scale: Float, val offsetX: Float, val offsetY: Float)

private fun computeFitTransform(
    lines: Collection<FLine>, w: Double, h: Double, enabled: Boolean, frame: afield.app.protocol.Rect? = null
): FitTransform? {
    if (!enabled) return null
    if (lines.isEmpty()) return null
    if (w <= 0.0 || h <= 0.0) return null

    val bounds = frame ?: lines.combinedRenderableBoundsOrNull() ?: return null
    if (bounds.w <= 0f || bounds.h <= 0f) return null

    val safety = 20f
    val availableW = (w - safety * 2).toFloat()
    val availableH = (h - safety * 2).toFloat()
    if (availableW <= 0f || availableH <= 0f) return null

    val scale = min(availableW / bounds.w, availableH / bounds.h)
    val offsetX = -bounds.x + safety / scale
    val offsetY = -bounds.y + safety / scale

    return FitTransform(scale.toFloat(), offsetX.toFloat(), offsetY.toFloat())
}

private fun FLine.applyFit(transform: FitTransform?): FLine {
    if (transform == null) return this
    val s = transform.scale
    val sx = transform.offsetX
    val sy = transform.offsetY
    val scaled = this.transform { p ->
        vec((p.x + sx) * s, (p.y + sy) * s, p.z)
    }
    val styleScale = s.toDouble().coerceIn(0.0, 1.0)
    this.thickness?.let { scaled.thickness = it * styleScale }
    scaled.pointSize = this.pointSize * styleScale
    scaled.nodes.forEach { node ->
        val pointSize = node.properties["pointSize"] as? Number ?: return@forEach
        node.properties["pointSize"] = pointSize.toDouble() * styleScale
    }
    return scaled
}

/**
 * Draw a single [FLine] to a Skia [Canvas], honoring stroke, fill, and point settings.
 *
 * @param antiAlias smooth the path's edges. Off by default, which is Skia's own default and what the
 * SVG outputs have always used — an SVG is rasterised by the viewer, so asking Skia to antialias one
 * only fattens the emitted geometry. Turn it on when the canvas is a **raster** surface and the
 * result is the final image, as `afield.rect`'s PNG figures are; without it a diagonal roof edge
 * comes out as a staircase.
 */
fun outputTo(f: FLine, s: Canvas, antiAlias: Boolean = false) {
    val p = Path()
    val paint = Paint()
    paint.isAntiAlias = antiAlias
    var circ: Path? = null
    try {
        var first = true
        f.nodes.forEach {
            when (it) {
                is FLine.MoveTo -> p.moveTo(it.to.x, it.to.y)
                is FLine.LineTo -> {
                    if (first) {
                        p.moveTo(it.to.x, it.to.y)
                    } else
                        p.lineTo(it.to.x, it.to.y)
                }

                is FLine.CubicTo -> {
                    if (first) {
                        p.moveTo(it.to.x, it.to.y)
                    } else

                        p.cubicTo(
                            it.c1.x,
                            it.c1.y,
                            it.c2.x,
                            it.c2.y,
                            it.to.x,
                            it.to.y
                        )
                }

                is FLine.Close -> p.closePath()
            }
            first = false
        }

        // the line's fill rule (afield.graphics.nile.fillRule); Skia's own default is WINDING, which
        // is the attribute's default too, so only an explicit rule changes anything.
        if (f.explicitFillRule == afield.geometry.path.FLineFillRule.EVEN_ODD) p.fillMode = org.jetbrains.skia.PathFillMode.EVEN_ODD

        paint.strokeWidth = f.thickness?.toFloat() ?: 1.0f
        val c = f.color
        paint.color4f = Color4f(c.x, c.y, c.z, c.w)
        val mode =
            if (f.stroked && f.filled)
                PaintMode.STROKE_AND_FILL
            else
                if (f.stroked)
                    PaintMode.STROKE
                else if (f.filled) PaintMode.FILL
                else null

        if (mode != null) {
            paint.mode = mode
            s.drawPath(p, paint)
        }

        fun radiusFor(f: FLine, it: FLine.Node) = (it.pointSize ?: f.pointSize) * 3.0

        if (f.pointed) {
            circ = Path()

            f.nodes.forEach {
                when (it) {
                    is FLine.MoveTo -> circ.addCircle(it.to.x, it.to.y, radiusFor(f, it).toFloat())
                    is FLine.LineTo -> circ.addCircle(it.to.x, it.to.y, radiusFor(f, it).toFloat())
                    is FLine.CubicTo -> circ.addCircle(it.to.x, it.to.y, radiusFor(f, it).toFloat())
                    is FLine.Close -> {}
                }
            }

            paint.color4f = Color4f(c.x, c.y, c.z, c.w)
            paint.mode = PaintMode.FILL
            s.drawPath(circ, paint)
        }
    } finally {
        runCatching { circ?.close() }
        runCatching { paint.close() }
        runCatching { p.close() }
    }

}

// ---------------------------------------------------------------------------
// Interactive SVG renderer (click callbacks + hover colors)
// ---------------------------------------------------------------------------

/**
 * Build an SVG string from [pairs] of (original, scaled) [FLine]s.
 *
 * For each original FLine that has [FLine.onClick] set, a unique callback ID is
 * registered via [registerFLineClickCallback] and the corresponding `<g>` element
 * gets an `onclick` attribute that calls `window.sendFLineClick(id, hit)`.
 *
 * For each original FLine that has [FLine.hoverColor] set, the `<g>` element gets
 * `onmouseover` / `onmouseout` attributes that call `window.__flineHoverIn` /
 * `window.__flineHoverOut` to swap the geometry colour on pointer entry/exit.
 *
 * A clickable `<g>` also carries what the browser needs to say **what** was hit rather than only
 * "this line was": its index in [pairs] (`data-fline-index`), its [FLine.label], its topology
 * (`data-fline-elements` — segments and closed subpaths, with node indices) and the picking
 * tolerances (`data-fline-pick`). All of it in the *original*, unfitted coordinate space, like the
 * older `data-fline-vertices`, because that is the space the user's own numbers are in; the browser
 * inverts [fit] before it picks. `__flineIntersectionFromSvg` in `sliders.js` is the consumer, and
 * `FLineHitRecordProbeTest` executes that very function against the SVG this builds.
 */
internal fun buildInteractiveSVG(pairs: List<Pair<FLine, FLine>>, w: Double, h: Double, fit: FitTransform? = null, callbackKey: String? = null): String {
    val renderablePairs = pairs.withIndex()
        .filter { (_, pair) -> pair.second.safeFast2DBoundsOrNull() != null }
        .map { (index, pair) -> Triple(index, pair.first, pair.second) }
    if (renderablePairs.isEmpty()) return emptySvg(w, h)

    val we: Double
    val he: Double
    if (w <= 0.0 || h <= 0.0) {
        val scaledLines = renderablePairs.map { it.third }
        val bounds = scaledLines.combinedRenderableBoundsOrNull() ?: return emptySvg(w, h)
        we = if (w > 0.0) w else max(1.0, max(bounds.w, bounds.x + bounds.w))
        he = if (h > 0.0) h else max(1.0, max(bounds.h, bounds.y + bounds.h))
    } else {
        we = w
        he = h
    }

    val sb = StringBuilder()
    sb.append("""<svg xmlns="http://www.w3.org/2000/svg" width="$we" height="$he" style="overflow:visible"><g vector-effect="non-scaling-stroke">""")
    sb.append(CALIBRATION_RECT)

    renderablePairs.forEach { (lineIndex, original, scaled) ->
        val onClick = original.onClick
        val hoverColor = original.hoverColor
        val onHover = original.onHover
        val key = original.key
        val caption = original.caption
        val tooltip = original.tooltip
        val hasGroup = onClick != null || hoverColor != null || onHover != null || key != null || caption != null || tooltip != null
        // Keyed by box, channel and the line's key (or its place in the list), so a drawing redisplayed every
        // frame replaces its callbacks; a fresh id per display left one per frame behind.
        val slot = key?.let { "k:$it" } ?: "$lineIndex"

        val callbackId: String? = if (onClick != null) {
            val id = callbackKey?.let { "fline-$it-$slot" } ?: "fline-${UUID.randomUUID()}"
            registerFLineClickCallback(id, onClick)
            id
        } else null
        val hoverId: String? = if (onHover != null) {
            val id = callbackKey?.let { "fline-hover-$it-$slot" } ?: "fline-hover-${UUID.randomUUID()}"
            registerFLineHoverCallback(id, onHover)
            id
        } else null

        if (hasGroup) {
            sb.append("<g")
            if (key != null) sb.append(""" data-fline-key="${escapeHtml(key)}"""")
            if (callbackId != null) {
                sb.append(""" data-fline-callback-id="$callbackId"""")
                val detail = original.pickDetail != false
                if (detail) sb.append(""" data-fline-vertices='${flineVertexData(original)}'""")
                sb.append(""" data-fline-index="$lineIndex"""")
                original.label?.let { sb.append(""" data-fline-label="${escapeHtml(it)}"""") }
                if (detail) {
                    sb.append(""" data-fline-elements='${flineTopologyJson(original)}'""")
                    sb.append(""" data-fline-pick='${flinePickData(original, fit)}'""")
                }
                if (fit != null) {
                    sb.append(""" data-fit-scale="${jsonN(fit.scale)}" data-fit-offset-x="${jsonN(fit.offsetX)}" data-fit-offset-y="${jsonN(fit.offsetY)}"""")
                }
                sb.append(""" onclick="window.sendFLineClick&&window.sendFLineClick('$callbackId',window.__flineIntersectionFromSvg&&window.__flineIntersectionFromSvg(event,this),event)" style="cursor:pointer"""")
            }
            if (hoverId != null) {
                sb.append(""" data-fline-hover-id="$hoverId"""")
                if (callbackId == null) {
                    sb.append(""" data-fline-index="$lineIndex"""")
                    original.label?.let { sb.append(""" data-fline-label="${escapeHtml(it)}"""") }
                }
            }
            if (hoverColor != null) sb.append(""" data-hover-color="${vec4ToSvgColor(hoverColor)}"""")
            if (hoverColor != null || hoverId != null) {
                sb.append(""" onmouseover="window.__flineHoverIn&&window.__flineHoverIn(this,event)"""")
                sb.append(""" onmouseout="window.__flineHoverOut&&window.__flineHoverOut(this,event)"""")
            }
            sb.append(">")
            if (tooltip != null) sb.append("<title>").append(escapeHtml(tooltip)).append("</title>")
        }

        renderFLineToSVG(scaled, sb)
        if (caption != null) renderCaptionToSVG(caption, original, fit, sb)

        if (hasGroup) sb.append("</g>")
    }

    sb.append("</g></svg>")
    return sb.toString()
}

/**
 * Append [caption] as an SVG `<text>`, placed through [fit] like its line. It is `pointer-events="none"`, so a
 * click on the words is a click on the shape under them.
 */
private fun renderCaptionToSVG(caption: LineCaption, line: FLine, fit: FitTransform?, sb: StringBuilder) {
    if (caption.text.isEmpty()) return
    val s = fit?.scale?.toDouble() ?: 1.0
    val x = if (fit == null) caption.x else (caption.x + fit.offsetX) * s
    val y = if (fit == null) caption.y else (caption.y + fit.offsetY) * s
    val color = vec4ToSvgColor(caption.color ?: line.color)
    val anchor = when (caption.anchor) { "middle", "end" -> caption.anchor; else -> "start" }
    val baseline = when (caption.baseline) { "middle", "alphabetic", "central" -> caption.baseline; else -> "hanging" }
    sb.append("""<text x="${svgN(x.toFloat())}" y="${svgN(y.toFloat())}" font-size="${svgN((caption.size * s).toFloat())}"""")
    sb.append(""" fill="$color" text-anchor="$anchor" dominant-baseline="$baseline" pointer-events="none"""")
    sb.append(""" font-family="var(--field-font, 'Iosevka Web', Iosevka, monospace)"""")
    if (caption.bold) sb.append(""" font-weight="600"""")
    if (caption.opacity < 1.0) sb.append(""" opacity="${jsonN(caption.opacity.coerceIn(0.0, 1.0))}"""")
    sb.append(">").append(escapeHtml(caption.text)).append("</text>")
}

/** Build compact endpoint metadata for SVG click picking: [x, y, z, originalNodeIndex]. */
private fun flineVertexData(f: FLine): String {
    val vertices = f.nodes.mapIndexedNotNull { nodeIndex, node ->
        val p = when (node) {
            is FLine.MoveTo -> node.to
            is FLine.LineTo -> node.to
            is FLine.CubicTo -> node.to
            is FLine.Close -> null
        } ?: return@mapIndexedNotNull null
        "[${jsonN(p.x)},${jsonN(p.y)},${jsonN(p.z)},$nodeIndex]"
    }
    return vertices.joinToString(prefix = "[", postfix = "]")
}

private fun jsonN(v: Number): String {
    val d = v.toDouble()
    if (!d.isFinite()) return "0"
    return String.format(Locale.US, "%.6f", d).trimEnd('0').trimEnd('.').ifEmpty { "0" }
}

private fun jsonPoint(p: Vec3): String = "[${jsonN(p.x)},${jsonN(p.y)},${jsonN(p.z)}]"

/**
 * The line's topology, for a browser that has to name the element a click landed on.
 *
 * **One producer for both clickable outputs.** The interactive SVG puts this in
 * `data-fline-elements` and the three.js viewer gets the same string in
 * [ThreeInteractiveObject.topology], so the two front ends cannot describe the same line differently —
 * only their *picking* differs, which it must, because one has a click in a plane and the other has a
 * raycast hit that already knows whether it landed on a line, a fill or a point.
 *
 * Two lists, both in the line's own coordinates:
 *
 *  - `segments`, one per drawn segment, in draw order. `k` is `l` (straight), `c` (cubic) or `z` (the
 *    segment a `close` draws back to the subpath's first anchor); `n` is the index in `nodes` of the
 *    node that *draws* the segment; `p` is the subpath (`moveTo`-delimited piece) it belongs to; `e`
 *    is its ordinal among the line's segments; `a`/`b` are its ends, `na`/`nb` those ends' own node
 *    indices (which for a `close` are the last and the *first* anchor, not `n`), and `c1`/`c2` a
 *    cubic's controls.
 *  - `faces`, one per **closed** subpath, as the polygon through that subpath's anchors — cubics
 *    contribute their endpoint, not their curve, which is what makes the four-corner test below mean
 *    "a quad panel" rather than "a shape with four straight sides". `n` is the `close` node's index.
 *
 * A leading `lineTo`/`cubicTo` with no `moveTo` before it starts a subpath and draws nothing, exactly
 * as [flinePathData] and [outputTo] treat it — otherwise the browser would name segments the renderer
 * never drew.
 */
internal fun flineTopologyJson(f: FLine): String {
    val segments = StringBuilder()
    val faces = StringBuilder()
    var segmentCount = 0
    var faceCount = 0
    var subPath = -1
    var current: Vec3? = null
    var currentNode = -1
    var subPathStart: Vec3? = null
    var subPathStartNode = -1
    val anchors = mutableListOf<Vec3>()
    var closeNode = -1

    fun segment(
        kind: String,
        nodeIndex: Int,
        a: Vec3,
        b: Vec3,
        nodeA: Int,
        nodeB: Int,
        c1: Vec3? = null,
        c2: Vec3? = null
    ) {
        if (segmentCount > 0) segments.append(',')
        segments.append("""{"k":"$kind","n":$nodeIndex,"p":$subPath,"e":$segmentCount""")
        segments.append(""","na":$nodeA,"nb":$nodeB""")
        segments.append(""","a":${jsonPoint(a)},"b":${jsonPoint(b)}""")
        if (c1 != null && c2 != null) segments.append(""","c1":${jsonPoint(c1)},"c2":${jsonPoint(c2)}""")
        segments.append('}')
        segmentCount++
    }

    fun face() {
        if (anchors.size < 3) return
        if (faceCount > 0) faces.append(',')
        faces.append("""{"n":$closeNode,"p":$subPath,"e":$faceCount,"pts":[""")
        faces.append(anchors.joinToString(",") { jsonPoint(it) })
        faces.append("]}")
        faceCount++
    }

    fun begin(at: Vec3, nodeIndex: Int) {
        subPath++
        current = at
        currentNode = nodeIndex
        subPathStart = at
        subPathStartNode = nodeIndex
        anchors.clear()
        anchors.add(at)
    }

    f.nodes.forEachIndexed { nodeIndex, node ->
        when (node) {
            is FLine.MoveTo -> begin(node.to, nodeIndex)
            is FLine.LineTo -> {
                val from = current
                if (from == null) begin(node.to, nodeIndex)
                else {
                    segment("l", nodeIndex, from, node.to, currentNode, nodeIndex)
                    current = node.to
                    currentNode = nodeIndex
                    anchors.add(node.to)
                }
            }
            is FLine.CubicTo -> {
                val from = current
                if (from == null) begin(node.to, nodeIndex)
                else {
                    segment("c", nodeIndex, from, node.to, currentNode, nodeIndex, node.c1, node.c2)
                    current = node.to
                    currentNode = nodeIndex
                    anchors.add(node.to)
                }
            }
            is FLine.Close -> {
                val from = current
                val start = subPathStart
                if (from != null && start != null) {
                    closeNode = nodeIndex
                    // A subpath whose last anchor already coincides with its first draws no closing
                    // segment, but it is still a face.
                    if (from.x != start.x || from.y != start.y || from.z != start.z) {
                        segment("z", nodeIndex, from, start, currentNode, subPathStartNode)
                    } else if (anchors.size > 1) {
                        anchors.removeAt(anchors.size - 1)
                    }
                    face()
                }
                current = null
                currentNode = -1
                subPathStart = null
                subPathStartNode = -1
                anchors.clear()
            }
        }
    }

    return """{"segments":[$segments],"faces":[$faces]}"""
}

/**
 * How close, **in the line's own units**, a click has to be to count as hitting a node or a segment.
 *
 * Chosen in screen pixels and divided by the fit scale, because that is where the user's finger is:
 * a figure scaled down to a thumbnail should not need sub-unit precision to click. A node wins over a
 * segment and a segment over a face, so these two numbers are the whole picking policy — [PICK_POINT_PX]
 * deliberately small (4px) so that clicking the rim of a filled shape still reads as its edge rather
 * than as whichever tessellation vertex happened to be nearest.
 */
private fun flinePickData(f: FLine, fit: FitTransform?): String {
    val scale = fit?.scale?.toDouble()?.takeIf { it > 0.0 } ?: 1.0
    val pointPx = if (f.pointed) max(f.pointSize * 3.0, PICK_POINT_PX) else PICK_POINT_PX
    val edgePx = max((f.thickness ?: 1.0) / 2.0, PICK_EDGE_PX)
    return """{"point":${jsonN(pointPx / scale)},"edge":${jsonN(edgePx / scale)}}"""
}

private const val PICK_POINT_PX = 4.0
private const val PICK_EDGE_PX = 4.0

/**
 * A painted-nothing square of known size, so the browser can measure how the page is scaling this SVG.
 *
 * Measured on a live canvas, 2026-08-10: an interactive figure's clicks were arriving in the wrong
 * place — a click in the middle of one panel reconstructed to a point three times too far up the
 * figure, and therefore named the wrong element. The cause is not in the picking: Field's output area
 * gives the emitted `<svg>` `width: 100%` and the canvas scales the box with CSS, and
 * `SVGSVGElement.getScreenCTM()` — which `__flineIntersectionFromSvg` used on its own — reports the
 * matrix *inside* the SVG only, so the canvas's own scale was missing from the inverse. Nobody had
 * noticed because until this commit nothing read the position: a click's meaning came entirely from
 * *which* callback fired, which is right whatever the coordinates say.
 *
 * `getBoundingClientRect()` of this rectangle, against its known 100×100 user units, measures the
 * whole chain at once — viewBox, CSS transform, CSS zoom, device pixel ratio — with two divisions and
 * no assumptions. It is `pointer-events="none"` so it can never take a click, and paints nothing.
 */
private const val CALIBRATION_RECT =
    """<rect data-fline-calibration="100" x="0" y="0" width="100" height="100" fill="none" stroke="none" pointer-events="none"/>"""

/** Convert a [Vec4] RGBA colour (components in [0,1]) to an SVG `rgba(...)` string. */
internal fun vec4ToSvgColor(c: Vec4): String {
    val r = (c.x * 255).toInt().coerceIn(0, 255)
    val g = (c.y * 255).toInt().coerceIn(0, 255)
    val b = (c.z * 255).toInt().coerceIn(0, 255)
    return "rgba($r,$g,$b,${c.w})"
}

/** Format a floating-point coordinate to a compact SVG number string. */
private fun svgN(v: Float): String {
    if (!v.isFinite()) return "0"
    return "%.3f".format(v).trimEnd('0').trimEnd('.')
}

/** Build the SVG path `d` attribute from the nodes of [f]. */
private fun flinePathData(f: FLine): String {
    val sb = StringBuilder()
    var first = true
    f.nodes.forEach { node ->
        when (node) {
            is FLine.MoveTo -> {
                sb.append("M${svgN(node.to.x)},${svgN(node.to.y)} ")
                first = false
            }
            is FLine.LineTo -> {
                if (first) sb.append("M${svgN(node.to.x)},${svgN(node.to.y)} ")
                else sb.append("L${svgN(node.to.x)},${svgN(node.to.y)} ")
                first = false
            }
            is FLine.CubicTo -> {
                if (first) sb.append("M${svgN(node.to.x)},${svgN(node.to.y)} ")
                else sb.append(
                    "C${svgN(node.c1.x)},${svgN(node.c1.y)} " +
                    "${svgN(node.c2.x)},${svgN(node.c2.y)} " +
                    "${svgN(node.to.x)},${svgN(node.to.y)} "
                )
                first = false
            }
            is FLine.Close -> sb.append("Z ")
        }
    }
    return sb.toString().trimEnd()
}

/**
 * Append SVG `<path>` and/or `<circle>` elements for [f] to [sb].
 * Uses presentation attributes so that CSS hover rules (applied by the JS helpers in
 * `sliders.js`) can override stroke/fill without fighting inline `style` specificity.
 */
private fun renderFLineToSVG(f: FLine, sb: StringBuilder) {
    val color = f.color
    val colorStr = vec4ToSvgColor(color)
    val strokeWidth = svgN((f.thickness ?: 1.0).toFloat())
    val pathData = flinePathData(f)
    // SVG's default fill-rule is nonzero, as is the attribute's; only an explicit rule is written.
    val rule = f.explicitFillRule?.let { """ fill-rule="${it.svg}"""" } ?: ""

    if (pathData.isNotEmpty()) {
        when {
            f.stroked && f.filled -> {
                sb.append("""<path d="$pathData" stroke="$colorStr" stroke-width="$strokeWidth" fill="$colorStr"$rule vector-effect="non-scaling-stroke"/>""")
            }
            f.stroked -> {
                sb.append("""<path d="$pathData" stroke="$colorStr" stroke-width="$strokeWidth" fill="none" vector-effect="non-scaling-stroke"/>""")
            }
            f.filled -> {
                sb.append("""<path d="$pathData" stroke="none" fill="$colorStr"$rule/>""")
            }
        }
    }

    if (f.pointed) {
        f.nodes.forEach { node ->
            val to = when (node) {
                is FLine.MoveTo -> node.to
                is FLine.LineTo -> node.to
                is FLine.CubicTo -> node.to
                is FLine.Close -> null
            } ?: return@forEach
            val r = svgN(((node.pointSize ?: f.pointSize) * 3.0).toFloat())
            sb.append("""<circle cx="${svgN(to.x)}" cy="${svgN(to.y)}" r="$r" fill="$colorStr" vector-effect="non-scaling-stroke"/>""")
        }
    }
}
