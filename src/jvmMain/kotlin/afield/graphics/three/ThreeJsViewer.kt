package afield.graphics.three

import afield.ui.output.describeOutputArea
import afield.geometry.path.FLine
import afield.geometry.path.div
import afield.geometry.path.getFLineEditSession
import afield.geometry.path.registerFLineEditSession
import afield.geometry.path.removeFLineEditSession
import afield.ui.visualization.customGeometryReviewInbox
import afield.ui.visualization.flineTopologyJson
import afield.ui.visualization.lines

import afield.ai.agent.*
import afield.ai.conversation.*
import afield.ai.tools.*
import afield.animation.gesture.*
import afield.animation.interpolation.*
import afield.animation.keyframes.*
import afield.app.diagnostics.*
import afield.app.notifications.*
import afield.app.protocol.*
import afield.app.server.*
import afield.app.settings.*
import afield.audio.synth.*
import afield.data.table.*
import afield.document.context.*
import afield.document.graph.*
import afield.document.history.*
import afield.document.persistence.*
import afield.document.properties.*
import afield.document.workspace.*
import afield.graphics.color.*
import afield.graphics.paint.*
import afield.graphics.vulkan.*
import afield.math.functions.*
import afield.media.capture.*
import afield.media.stream.*
import afield.media.video.*
import afield.runtime.completion.*
import afield.runtime.execution.*
import afield.runtime.kotlin.*
import afield.runtime.lifecycle.*
import afield.tools.automation.*
import afield.tools.docs.*
import afield.ui.controls.*
import afield.ui.layout.*
import afield.ui.notation.*
import afield.ui.output.*
import afield.ui.output.templates.*
import afield.ui.slides.*
import afield.ui.visualization.*
import afield.ai.learning.*
import afield.ai.retrieval.*
import afield.animation.motion.*
import afield.app.commands.*
import afield.audio.analysis.*
import afield.data.collections.*
import afield.data.formats.*
import afield.data.graph.*
import afield.data.sorting.*
import afield.geometry.mesh.*
import afield.geometry.path.*
import afield.geometry.spatial.*
import afield.graphics.interaction.*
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
import afield.math.linalg.*
import afield.math.optimization.*
import afield.math.statistics.*
import afield.math.units.*
import afield.media.image.*
import afield.runtime.languages.*
import afield.simulation.agents.*
import afield.simulation.automata.*
import afield.simulation.particles.*
import afield.study.build.*
import afield.study.evidence.*
import afield.study.search.*
import afield.study.source.*
import afield.study.ui.*
import io.ktor.websocket.*
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.max
import kotlin.math.min

/**
 * The Three.js viewer's server side: the geometry payload it is sent, the live state of each view,
 * and [Box.threeLines], which puts a viewer in a box's output area.
 *
 * A view is an iframe on `/threejs` that orbits, picks and edits the geometry it is given. The
 * payload types ([ThreeGeometryPayload], [ThreeGeometryData], [ThreeAttribute], [ThreeIndex],
 * [ThreeBounds]) mirror three.js `BufferGeometry`, plus the editable and interactive records a click
 * or a drag reports back. Each view has one [ThreeGeometryViewState]: call its `update` to push new
 * geometry to every connected viewer. [installThreeJsHandler] answers the viewers' websocket
 * messages, and edits, surface clicks and review notes return to the box through it.
 */

private const val THREE_CHANNEL = "__threejs__"
/** How many superseded generations a view keeps serving buffers for, so a viewer's in-flight fetch still lands. */
private const val RECENT_GENERATIONS = 2

@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class ThreeAttribute(
    val itemSize: Int,
    val array: FloatArray,
    val type: String = "Float32Array",
    val normalized: Boolean = false,
    /**
     * Wire only: which entry of the description's buffer table holds [array], sent empty. Set by
     * `splitForWire` (`ThreeWire.kt`) and never otherwise, so every other encoding — the review
     * revision included — is what it was.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    internal val buffer: Int? = null,
) {
    override fun toString(): String = prettySummary(
        "ThreeAttribute",
        "itemSize" to itemSize,
        "array" to array,
        "type" to type,
        "normalized" to normalized
    )
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class ThreeIndex(
    val type: String,
    val array: IntArray,
    /** Wire only, as [ThreeAttribute.buffer]: the buffer-table entry holding [array] as [type] elements. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    internal val buffer: Int? = null,
) {
    override fun toString(): String = prettySummary(
        "ThreeIndex",
        "type" to type,
        "array" to array
    )
}

@Serializable
data class ThreeGeometryData(
    val attributes: Map<String, ThreeAttribute>,
    val index: ThreeIndex? = null
) {
    override fun toString(): String = prettySummary(
        "ThreeGeometryData",
        "attributes" to attributes.keys.sorted(),
        "index" to index
    )
}

@Serializable
data class ThreeBounds(
    val min: FloatArray,
    val max: FloatArray
) {
    override fun toString(): String = prettySummary(
        "ThreeBounds",
        "min" to min,
        "max" to max
    )
}

@Serializable
data class ThreeMeta(
    val lineSegments: Int = 0,
    val triangles: Int = 0,
    val points: Int = 0
) {
    override fun toString(): String = prettySummary(
        "ThreeMeta",
        "lineSegments" to lineSegments,
        "triangles" to triangles,
        "points" to points
    )
}

@Serializable
data class ThreeEditableNode(
    val nodeIndex: Int,
    val kind: String,
    val to: FloatArray? = null,
    val c1: FloatArray? = null,
    val c2: FloatArray? = null
)

@Serializable
data class ThreeEditableLine(
    val lineIndex: Int,
    val color: FloatArray,
    val thickness: Float,
    val stroked: Boolean,
    val filled: Boolean,
    val pointed: Boolean,
    val pointSize: Float,
    val callbackId: String = "",
    val hoverColor: FloatArray? = null,
    val nodes: List<ThreeEditableNode>,
    /** The line's [FLine.label], so an editable figure's hits name themselves too. */
    val label: String? = null,
    /** [flineTopologyJson] for this line — the same string the non-editable path sends. */
    val topology: String = ""
)

@Serializable
data class ThreeEditableScene(
    val sessionId: String,
    val lines: List<ThreeEditableLine>
)

/**
 * Geometry + interaction metadata for a single interactive FLine inside the Three.js viewer.
 *
 * Each interactive FLine (one with [FLine.onClick] or [FLine.hoverColor] set) is serialised
 * as a separate object rather than being batched with the rest of the scene geometry.  This
 * allows the viewer to run Three.js raycasting per-object and fire the registered server-side
 * callback when the user clicks on that specific FLine.
 */
@Serializable
data class ThreeInteractiveObject(
    /** Server-side callback ID. Empty when this object only has hover (no click). */
    val callbackId: String,
    /** Optional hover override colour as [r, g, b, a] each in [0, 1]. */
    val hoverColor: FloatArray? = null,
    val lines: ThreeGeometryData? = null,
    val fills: ThreeGeometryData? = null,
    val points: ThreeGeometryData? = null,
    val vertices: List<ThreeInteractiveVertex> = emptyList(),
    /** Index of this FLine among the lines the viewer was given, reported back as `lineIndex`. */
    val lineIndex: Int = -1,
    /**
     * Which assembly group this whole object belongs to, or `-1` when the payload has no inspector.
     *
     * An interactive object is one FLine, so its group is uniform and the viewer moves it by
     * `object.position` rather than by rewriting a per-vertex buffer — same offsets, same region
     * function, a great deal less work per slider frame.
     */
    val group: Int = -1,
    /** The line's [FLine.label], reported back with a hit so one closure can serve a whole figure. */
    val label: String? = null,
    /**
     * The line's segments and closed subpaths as [flineTopologyJson] writes them — the *same* string
     * the interactive SVG puts in `data-fline-elements`, so the two clickable outputs cannot describe
     * the same line differently. Only their picking differs, which it must: one has a click in a plane,
     * the other a raycast hit that already knows whether it landed on a line, a fill or a point.
     */
    val topology: String = "",
    /** The box line whose `lines(…)` call added this FLine ([threeCallSite]); left out of the revision. */
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val provenance: ThreeSourceLine? = null,
) {
    override fun toString(): String = prettySummary(
        "ThreeInteractiveObject",
        "callbackId" to callbackId,
        "hoverColor" to hoverColor?.contentToString(),
        "lines" to (lines != null),
        "fills" to (fills != null),
        "points" to (points != null),
        "vertices" to vertices.size,
        "lineIndex" to lineIndex,
        "label" to label
    )
}

@Serializable
data class ThreeInteractiveVertex(
    val index: Int,
    val position: FloatArray
)

/**
 * A click on a surface drawable, as the viewer posts it — the sibling of [FLineClick].
 *
 * A second wire type rather than more optional fields on [FLineClick], for one reason that settles it:
 * [FLineClick] lives in `rpc.kt` and is shared with the 2D SVG output, which cannot ever produce a
 * `faceIndex`. Widening it would put five permanently-null fields on every SVG click and would make the
 * `three-surface-click` case indistinguishable from a very old browser posting a sparse `fline-click`.
 *
 * Every field is defaulted, so a viewer that predates a field it does not know about still decodes.
 * `null` rather than `NaN` for the optional doubles, for the same reason [FLineClick] does it: JSON has
 * no NaN and a browser that sends one produces a payload the server cannot parse at all.
 */
@Serializable
data class ThreeSurfaceClick(
    val callbackId: String,
    /** [ThreeDrawable.id]. */
    val id: String = "",
    val label: String? = null,
    val drawableIndex: Int = -1,
    /** `vertex`, `edge`, `triangle`, or empty for the classifier's refusal. */
    val kind: String = "",
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0,
    val faceIndex: Int = -1,
    val vertexIndex: Int = -1,
    val edgeIndex: Int = -1,
    val u: Double? = null,
    val v: Double? = null,
    val w: Double? = null,
    /** The point on the named element. */
    val ex: Double? = null,
    val ey: Double? = null,
    val ez: Double? = null,
    val frontFacing: Boolean = true,
    /** The hit triangle's nine ordinates, `[ax, ay, az, bx, …]`, or empty. */
    val triangle: List<Double> = emptyList(),
)

/**
 * The one place a posted [ThreeSurfaceClick] becomes the [ThreeSurfaceHit] a callback sees.
 *
 * Modelled line for line on `FLineClick.toIntersection()` in `outputs.kt`, including the "absent
 * optional fields keep the record's own defaults" rule that lets an older viewer keep working.
 */
internal fun ThreeSurfaceClick.toHit(): ThreeSurfaceHit = ThreeSurfaceHit(
    id = id,
    label = label,
    drawableIndex = drawableIndex,
    kind = when (kind.lowercase()) {
        "vertex" -> ThreeSurfaceHitKind.VERTEX
        "edge" -> ThreeSurfaceHitKind.EDGE
        "triangle", "face" -> ThreeSurfaceHitKind.TRIANGLE
        else -> ThreeSurfaceHitKind.UNKNOWN
    },
    position = afield.math.linalg.vec(x, y, z),
    onElement = if (ex != null && ey != null) afield.math.linalg.vec(ex, ey, ez ?: 0.0) else null,
    faceIndex = faceIndex,
    vertexIndex = vertexIndex,
    edgeIndex = edgeIndex,
    u = u ?: Double.NaN,
    v = v ?: Double.NaN,
    w = w ?: Double.NaN,
    frontFacing = frontFacing,
    triangle = if (triangle.size >= 9) {
        (0 until 3).map { afield.math.linalg.vec(triangle[it * 3], triangle[it * 3 + 1], triangle[it * 3 + 2]) }
    } else emptyList(),
)

/**
 * Server-side click callbacks for surface drawables.
 *
 * A registry of its own rather than a second map in `outputs.kt`'s, because the value type differs —
 * `(ThreeSurfaceHit) -> Unit` against `(FLineIntersection) -> Unit` — and a shared map keyed by a
 * prefix convention would be a cast waiting to be got wrong. The `three-surface-` id prefix is what
 * makes the two namespaces visibly disjoint in a log.
 */
private val surfaceClickCallbacks = ConcurrentHashMap<String, (ThreeSurfaceHit) -> Unit>()

internal fun registerThreeSurfaceClickCallback(callback: (ThreeSurfaceHit) -> Unit): String {
    val id = "three-surface-${UUID.randomUUID()}"
    surfaceClickCallbacks[id] = callback
    return id
}

internal fun getThreeSurfaceClickCallback(callbackId: String): ((ThreeSurfaceHit) -> Unit)? =
    surfaceClickCallbacks[callbackId]

/**
 * Which of the viewer's own controls a view shows on its toolbar. Every control is off unless the
 * box asks for it, so a plain view is a picture you can orbit.
 *
 * Pressing **E** in the view shows all of them for the moment, so you can still pick a feature or
 * export a GLB from a view that did not ask for those controls. [ThreeSceneBuilder.hud] `(false)`
 * hides them even from **E**.
 *
 * A view also shows the controls it was set up for without asking here: **Link camera** when
 * [ThreeSceneBuilder.linkCamera] is called, **Parts** when [ThreeSceneBuilder.inspect] is, and
 * measure, section and explode with [ThreeSceneBuilder.inspect].
 *
 * @param xray the **X-ray** button and its surface-opacity slider.
 * @param export **Export GLB**.
 * @param linkCamera **Link camera**, for comparing views side by side.
 * @param review **Pick**, **Load note** and **Notes**: select geometry and leave notes for an agent.
 * See `geometry_review.md`.
 * @param parts the **Parts** list, for showing, hiding and soloing parts. It appears only when the
 * scene has at least two parts.
 * @param light the **Light** slider, which swings a grazing key light around the figure.
 * @param realism the **Realism** button: soft shadows, ambient occlusion and studio light, the look of
 * [ThreeSceneBuilder.studio]. A view that calls `studio(…)` starts with it pressed.
 * @param pathTrace the **Path trace** button: the Realism scene traced progressively on the GPU
 * (three-gpu-pathtracer), with light that bounces and soft shadows. Where the browser has WebGPU it
 * denoises (Open Image Denoise) at 4, 8, 16 and 32 samples per pixel, stopping at 32; elsewhere it traces on WebGL
 * up to 512. Single views only, and not in a published page.
 */
@Serializable
data class ThreeControls(
    val xray: Boolean = false,
    val export: Boolean = false,
    val linkCamera: Boolean = false,
    val review: Boolean = false,
    val parts: Boolean = false,
    val light: Boolean = false,
    val realism: Boolean = false,
    val pathTrace: Boolean = false,
) {
    companion object {
        /** Every control on. */
        val ALL = ThreeControls(xray = true, export = true, linkCamera = true, review = true, parts = true, light = true,
            realism = true, pathTrace = true)
    }
}

@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class ThreeGeometryPayload(
    val type: String = "three/geometry",
    val uid: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val revision: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val sourceBox: String? = null,
    /** Server-owned document identity for optional camera linking; not geometry identity. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val cameraLinkScope: String? = null,
    val lines: ThreeGeometryData? = null,
    val fills: ThreeGeometryData? = null,
    val points: ThreeGeometryData? = null,
    val bounds: ThreeBounds? = null,
    val meta: ThreeMeta? = null,
    val autoFrame: Boolean = true,
    /** Frame [bounds] exactly, not the geometry's own points: set by `three { fitTo(min, max) }`. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val fitBounds: Boolean = false,
    /** Per-FLine interactive objects (separate geometry with click/hover callbacks). */
    val interactive: List<ThreeInteractiveObject> = emptyList(),
    val scene: ThreeEditableScene? = null,
    val editableEnabled: Boolean = false,
    /**
     * Measure / section / explode, when the payload came from [Box.threeInspect].
     *
     * `null` for an ordinary [Box.threeLines] payload, and the viewer then behaves exactly as it did
     * before this existed — no HUD, no clipping planes, no kept copy of the base positions.
     */
    val inspector: ThreeInspector? = null,
    /**
     * The scene as [ThreeDrawable]s — geometry plus per-drawable material state.
     *
     * Empty for every payload that predates [Box.three], and the viewer then takes exactly the path
     * it always took: `lines` / `fills` / `points` above are unchanged, and a payload with no
     * drawables encodes byte for byte as it did before this field existed.
     * `ThreeScenePayloadCompatibilityTest` is what holds that claim, rather than the comment.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val drawables: List<ThreeDrawable> = emptyList(),
    /** Explicit same-origin ES modules installed as optional viewer tools; notes cannot load modules. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val toolModules: List<String> = emptyList(),
    /**
     * The viewports, when this is a contact sheet. Empty or one-element means a single full-bleed view.
     *
     * See [ThreePanel] for why a panel is a scissored viewport rather than a second iframe.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val panels: List<ThreePanel> = emptyList(),
    /** Panels per row, when there is more than one. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val columns: Int = 1,
    /** Scene background as a CSS colour, or `null` for the viewer's transparent default. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val background: String? = null,
    /**
     * Draw the reference grid and the axis tripod.
     *
     * On for FLines, which is what the viewer has always done. **Off for meshes**, because both
     * helpers are a fixed world size — a 10-unit grid and a 0.9-unit tripod — and a mesh is whatever
     * size its file says. The toy car in `geometry_from_disk.md` is 7cm across, so the grid would be
     * 140 times its width and the tripod would swallow it whole. The CPU rasterizer draws neither,
     * and a figure that changes renderer should not sprout furniture.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val helpers: Boolean = true,
    /**
     * The frame size this figure wants, in CSS pixels, for the viewer to report to its host.
     *
     * # Why the viewer has to say it out loud
     *
     * A box output panel sizes itself to its content, and for an iframe it learns the content size
     * from an `afield-iframe-size` event the iframe dispatches on itself (`outputareas2.js`,
     * `bindContentLoadEvents`). Every other embedded viewer gets this from `/iframe_autosize.js`;
     * `threejs_viewer.html` is the one that never included it, because its body is `height: 100%` with
     * `overflow: hidden` and measuring it would only ever report back whatever size it already had.
     *
     * The consequence went unnoticed while the viewer only drew FLines, which want to fill their
     * column anyway. It became very visible when the mesh figures arrived: a six-panel contact sheet
     * asking for 855 pixels of height was silently drawn in 430, and each cell came out about a
     * hundred pixels tall.
     *
     * So the size is sent, and the viewer publishes it. `null` means "say nothing", which is exactly
     * what every payload did before this existed.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val frameWidth: Int? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val frameHeight: Int? = null,
    /**
     * Where the camera starts, when the caller picked an angle rather than accepting [autoFrame].
     *
     * A docs figure chooses its viewpoint deliberately — half of `geometry_from_disk.md`'s value is
     * that the toy car is seen from the one angle that shows the draped cloth — so the switch from
     * the rasterizer had to bring [MeshView]'s four numbers with it.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val camera: ThreeCameraSpec? = null,
    /** Join the document's camera link on load, in this group. See [ThreeSceneBuilder.linkCamera]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val cameraLink: ThreeCameraLinkSpec? = null,
    /** Smoothed translation following a world point, independent of orbit and zoom. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val cameraFollow: ThreeCameraFollowSpec? = null,
    /** Turn slowly about the up axis until somebody interacts. See [ThreeSceneBuilder.turntable]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val turntable: ThreeTurntableSpec? = null,
    /** A looping dolly, explode and x-ray move. See [ThreeSceneBuilder.shot]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val shot: ThreeShotSpec? = null,
    /** Tone mapping, soft shadows and a ground. See [ThreeSceneBuilder.studio]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val studio: ThreeStudioSpec? = null,
    /**
     * The view's stored part styles, by [ThreeDrawable.id], for the viewer to apply.
     *
     * Set by [ThreeGeometryViewState.update] from the source box's `geometryAppearance`. The viewer
     * applies them itself, as `applyPartAppearance` does, so that a later style change can be a small
     * `three/appearance` message instead of this whole payload encoded again.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val partAppearance: Map<String, ThreePartAppearance> = emptyMap(),
    /**
     * Part styles the box set, by [ThreeDrawable.id]: colour, opacity and emphasis, applied by the viewer as
     * materials, so a style change re-sends no geometry. A [ThreePanel.partStyles] entry wins in its panel;
     * a stored [partAppearance] colour wins over both. See [ThreeSceneBuilder.style].
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val partStyles: Map<String, ThreePartStyle> = emptyMap(),
    /** Scene-level free metadata for viewer tools. See [ThreeSceneBuilder.metadata]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val metadata: kotlinx.serialization.json.JsonObject? = null,
    /** Parts that move, for the viewer to play. See [ThreeSceneBuilder.motion]. Presentation, not geometry. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val motions: List<ThreePartMotion> = emptyList(),
    /** The timeline the [motions] play on. See [ThreeSceneBuilder.timeline]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val timeline: ThreeTimeline? = null,
    /** Text pinned to points in the scene. See [ThreeSceneBuilder.label]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val labels: List<ThreeLabel> = emptyList(),
    /** Markers the person can drag. See [ThreeSceneBuilder.handle]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val handles: List<ThreeHandle> = emptyList(),
    /** HTML blocks in the corners of the view. See [ThreeSceneBuilder.overlay]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val overlays: List<ThreeOverlay> = emptyList(),
    /** Grey the scene out, for a picture that is older than its inputs. See [ThreeSceneBuilder.dimmed]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val dimmed: Boolean = false,
    /** A short line in the bottom-left corner. See [ThreeSceneBuilder.note]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val note: String? = null,
    /** Show the viewer's tool buttons and counts; `false` for a picture. See [ThreeSceneBuilder.hud]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val hud: Boolean = true,
    /** The toolbar controls this view asked for. See [ThreeControls]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val controls: ThreeControls = ThreeControls(),
    /** Wire only: where a description's arrays are. See `ThreeWire.kt`. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    internal val buffers: ThreeWireBuffers? = null,
) {
    override fun toString(): String = prettySummary(
        "ThreeGeometryPayload",
        "uid" to uid,
        "lines" to (lines != null),
        "fills" to (fills != null),
        "points" to (points != null),
        "bounds" to bounds,
        "meta" to meta,
        "autoFrame" to autoFrame,
        "interactive" to interactive.size,
        "scene" to (scene != null),
        "editableEnabled" to editableEnabled,
        "inspector" to (inspector != null),
        "drawables" to drawables.size,
        "panels" to panels.size,
        "camera" to camera,
        "cameraLink" to cameraLink,
        "turntable" to turntable,
        "shot" to shot
    )
}

private val threeJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}

/**
 * Server-side state for a live Three.js geometry viewer.
 *
 * Instances are returned by [Box.threeLines]. Call [update] to push new geometry
 * to all connected viewers.
 */
class ThreeGeometryViewState(val uid: String) {
    internal val reviewInbox = ThreeReviewInbox(uid)
    internal fun bindSource(box: Box, localViewId: String? = null) {
        val old = reviewInbox.owner
        require(old == null || (old.id == box.id && threeDocumentScope(old) == threeDocumentScope(box))) {
            "A Three.js view cannot be rebound to another document or source box"
        }
        reviewInbox.owner = box
        reviewInbox.localViewId = localViewId
    }
    /** The box that draws this view, whose callback lane its handle drags run in. */
    internal fun sourceBoxId(): String? = reviewInbox.owner?.id
    /** Most recent human selection and unresolved notes. Set [includeResolved] for completed notes and their history. */
    fun reviews(includeResolved: Boolean = false): kotlinx.serialization.json.JsonObject = reviewInbox.snapshot(includeResolved)

    private val sessions = CopyOnWriteArraySet<WebSocketSession>()

    /**
     * The geometry as published: the description sent over the websocket (UTF-8 JSON), the part styles
     * it was encoded with, and the buffers `/three-buffers` serves for [generation].
     */
    private class Published(
        val generation: String,
        val description: ByteArray,
        val appearance: Map<String, ThreePartAppearance>,
        val buffers: ThreeGeometryBuffers?,
    )
    private var published: Published? = null
    /**
     * The generations just before [published], still served by [buffers]. A viewer fetches a description's
     * buffers after it arrives; a box updating every frame publishes the next one before that fetch lands,
     * and serving only the newest generation made such a viewer 404 on every fetch and never draw.
     */
    private val recentBuffers = ArrayDeque<Pair<String, ThreeGeometryBuffers>>()
    private var editSessionId: String? = null
    internal var sourcePayload: ThreeGeometryPayload? = null
        private set

    /** [threeReviewRevision] of [sourcePayload], worked out once per [update] rather than per style change. */
    private var sourceRevision: String? = null
    private var updatesStarted = 0L
    private var updatesCommitted = 0L

    /** The most geometry this view sends at once. See [ThreePayloadTooLargeException]. */
    internal var payloadLimitBytes: Long = defaultThreePayloadLimitBytes
    private val encodes = java.util.concurrent.atomic.AtomicInteger()

    /** Geometry messages encoded so far. A style change leaves this alone; `ThreeGeometryWireTest` holds it to that. */
    internal val geometryEncodes: Int get() = encodes.get()

    /** Sees every message a viewer is sent, once each, whether or not one is attached. For tests. */
    internal var onBroadcast: ((ByteArray) -> Unit)? = null

    /**
     * Attach a websocket session to this viewer and replay the latest payload.
     *
     * This is used by the server's Three.js websocket handler. Every client — the browser iframe and the
     * native visionOS viewer alike — is sent descriptions and fetches their arrays from `/three-buffers`.
     */
    @Synchronized
    fun attach(session: WebSocketSession) {
        sessions.add(session)
        replayMessages().forEach { sendTo(session, it) }
        viewState?.let { sendTo(session, it) }
    }

    /**
     * What a viewer of this view last said it shows — explode amount and hidden part ids — as the
     * `three/view-state` message relayed to the others. Kept so a client attaching later (the headset,
     * opened after the parts were hidden) starts from it rather than from the assembled default.
     */
    @Volatile private var viewState: ByteArray? = null

    /** A viewer's state changed: keep it and send it to every other client of the view. */
    internal fun relayViewState(from: WebSocketSession, state: kotlinx.serialization.json.JsonElement) {
        val message = kotlinx.serialization.json.buildJsonObject {
            put("type", kotlinx.serialization.json.JsonPrimitive("three/view-state"))
            put("uid", kotlinx.serialization.json.JsonPrimitive(uid))
            put("state", state)
        }.toString().encodeToByteArray()
        viewState = message
        sessions.forEach { if (it != from) sendTo(it, message) }
    }

    /**
     * A command from one client of the view to the others, as `three/view-command`: the native viewer's
     * pick, `{select: drawableId}`, which the browser viewer applies as a click. Not stored; a command
     * is an event, not state.
     */
    internal fun relayViewCommand(from: WebSocketSession, command: kotlinx.serialization.json.JsonElement) {
        val message = kotlinx.serialization.json.buildJsonObject {
            put("type", kotlinx.serialization.json.JsonPrimitive("three/view-command"))
            put("uid", kotlinx.serialization.json.JsonPrimitive(uid))
            put("command", command)
        }.toString().encodeToByteArray()
        sessions.forEach { if (it != from) sendTo(it, message) }
    }

    /**
     * A handle being dragged in one viewer, for the others to show live: `three/handle` with the handle's
     * id, its constrained position and the phase. Not stored; the box's own re-run is the lasting answer.
     */
    internal fun relayHandle(from: WebSocketSession, id: String, position: List<Double>, phase: String) {
        val message = kotlinx.serialization.json.buildJsonObject {
            put("type", kotlinx.serialization.json.JsonPrimitive("three/handle"))
            put("uid", kotlinx.serialization.json.JsonPrimitive(uid))
            put("id", kotlinx.serialization.json.JsonPrimitive(id))
            put("position", kotlinx.serialization.json.JsonArray(position.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            put("phase", kotlinx.serialization.json.JsonPrimitive(phase))
        }.toString().encodeToByteArray()
        sessions.forEach { if (it != from) sendTo(it, message) }
    }

    /** Stop sending this view to [session]: a viewer that follows the selection has moved on. */
    fun detach(session: WebSocketSession) {
        sessions.remove(session)
    }

    /**
     * Push a new payload to all attached viewers.
     *
     * Throws [ThreePayloadTooLargeException] when the geometry would be over [payloadLimitBytes] —
     * checked from array lengths before anything is encoded — and the view keeps what it was showing.
     *
     * What this encodes is the description, which is small: the arrays stay where they are and are
     * written to a viewer's `/three-buffers` request on a Ktor IO thread. So the payload's arrays are the
     * view's from here on, and must not be changed. When two updates overlap, the one that started last is
     * the one that stays, as it was when the whole of this was synchronized.
     */
    fun update(update: ThreeGeometryPayload) {
        val costs = threeWireCosts(update)
        val estimate = costs.sumOf { it.bytes }
        if (estimate > payloadLimitBytes) throw threePayloadTooLarge(uid, estimate, payloadLimitBytes, costs, measured = false)
        val generation = UUID.randomUUID().toString()
        val began = System.nanoTime()
        // Parts that only moved go out as the geometry the viewer holds, with a transform (ThreeIncremental.kt),
        // and the arrays of last time's parts are not hashed again.
        val payload: ThreeGeometryPayload
        val hashes: ThreeArrayHashes
        synchronized(incremental) {
            payload = incremental.rigid.apply(update)
            hashes = ThreeArrayHashes(incremental.hashes)
            incremental.hashes = hashes
        }
        // Split first: it names a NaN's part and attribute, where the revision's encoder would not.
        val split = payload.splitForWire(generation, hashes)
        val revision = revisionFor(payload, hashes)
        hashes.settle()
        val ticket: Long
        val appearance: Map<String, ThreePartAppearance>
        synchronized(this) {
            ticket = ++updatesStarted
            appearance = storedAppearance()[appearanceKey()].orEmpty()
        }
        val ids = payload.drawables.mapTo(HashSet()) { it.id }
        appearance.forEach { (id, style) -> if (id in ids) style.validate() }
        fun ThreeGeometryPayload.stamped() = copy(revision = revision, sourceBox = reviewInbox.owner?.id,
            cameraLinkScope = cameraLinkScope(), partAppearance = appearance)
        val bufferBytes = split.buffers?.bytes ?: 0L
        val description = encodeThreeWire(threeJson, split.description.stamped(), estimate - bufferBytes)
        encodes.incrementAndGet()
        if (description.size + bufferBytes > payloadLimitBytes) {
            throw threePayloadTooLarge(uid, description.size + bufferBytes, payloadLimitBytes, costs, measured = true)
        }
        synchronized(this) {
            val nextSession = payload.scene?.sessionId?.takeIf { it.isNotEmpty() }
            if (ticket < updatesCommitted) {
                // A later update is already on screen; this one never will be.
                if (nextSession != editSessionId) nextSession?.let(::removeFLineEditSession)
                return
            }
            updatesCommitted = ticket
            reviewInbox.update(revision)
            sourcePayload = payload
            sourceRevision = revision
            if (editSessionId != nextSession) editSessionId?.let(::removeFLineEditSession)
            editSessionId = nextSession

            val next = Published(generation, description, appearance, split.buffers)
            published?.let { old -> old.buffers?.let { recentBuffers.addLast(old.generation to it) } }
            while (recentBuffers.size > RECENT_GENERATIONS) recentBuffers.removeFirst()
            published = next
            lastUpdate = ThreeUpdateStats(payload.drawables.size, incremental.rigid.lastRigidMoves,
                split.description.buffers?.entries?.size ?: 0, description.size.toLong(), split.buffers?.bytes ?: 0L,
                (System.nanoTime() - began) / 1e6)
            onBroadcast?.invoke(description)
            sessions.forEach { sendTo(it, description) }
            threeFollowViewPublished(this)
            // A style that landed while this was encoding is not in it.
            val current = storedAppearance()[appearanceKey()].orEmpty()
            if (current != appearance) broadcast(appearanceMessage(replace = true, parts = current))
        }
    }

    /** What a view keeps between updates to send only what changed: see [ThreeRigidParts]. */
    private class Incremental {
        val rigid = ThreeRigidParts()
        var hashes = ThreeArrayHashes()
    }
    private val incremental = Incremental()

    /** The last update: parts, rigid moves sent as transforms, buffers, bytes, and milliseconds to publish. */
    @Volatile var lastUpdate: ThreeUpdateStats? = null
        private set

    /**
     * Whether this view's revision is the pre-2026-11-13 one ([threeLegacyReviewRevision]): `null` until the
     * first update decides. It is, for as long as the view lives, when a note filed under the old revision
     * matches the geometry it is first shown with, so a note on unchanged geometry stays current. Otherwise
     * the old revision is never worked out again.
     */
    private var legacyRevision: Boolean? = null

    private fun revisionFor(payload: ThreeGeometryPayload, hashes: ThreeArrayHashes): String {
        val revision = threeReviewRevision(payload, hashes)
        if (!revision.startsWith("r2-")) return revision
        val legacy = legacyRevision ?: run {
            val old = reviewInbox.legacyNoteRevisions()
            (old.isNotEmpty() && threeLegacyReviewRevision(payload) in old).also { legacyRevision = it }
        }
        return if (legacy) threeLegacyReviewRevision(payload) else revision
    }

    /** The buffers for [generation], while it is the view's current or a recent geometry; `null` once long superseded. */
    @Synchronized
    internal fun buffers(generation: String): ThreeGeometryBuffers? =
        published?.takeIf { it.generation == generation }?.buffers
            ?: recentBuffers.lastOrNull { it.first == generation }?.second

    private fun appearanceKey(): String = reviewInbox.localViewId ?: uid
    private fun storedAppearance(): Map<String, Map<String, ThreePartAppearance>> =
        (reviewInbox.owner?.getPropertyRaw("geometryAppearance") as? String)?.let {
            threeJson.decodeFromString<Map<String, Map<String, ThreePartAppearance>>>(it)
        }.orEmpty()

    /**
     * Persist display styles on this view's source box and send them to connected viewers.
     *
     * Presentation only, so the geometry on screen and the description kept for the next viewer to attach
     * are both still right: what goes out is a `three/appearance` message of [styles] and nothing else.
     * It used to be the whole payload, encoded again on the caller's thread — which on 2026-10-07 was the
     * runloop, for a view of 224 high-resolution panels, for twenty minutes.
     */
    @Synchronized
    fun styleParts(expectedRevision: String, styles: Map<String, ThreePartAppearance>, replace: Boolean = false) {
        val owner = checkNotNull(reviewInbox.owner) { "View has no document owner" }
        check(!ReadOnlyDocuments.blocksWritesFrom(owner)) { "Document is read-only" }
        val payload = checkNotNull(sourcePayload) { "View has no geometry" }
        check(sourceRevision == expectedRevision) { "Geometry changed; inspect the current revision" }
        require(styles.size <= 10000) { "Too many part styles" }
        val ids = payload.drawables.map { it.id }.toSet()
        require(styles.keys.all { it.isNotBlank() && it in ids }) { "A styled part is absent from the current view" }
        styles.values.forEach { it.validate() }
        val all = storedAppearance().toMutableMap()
        all[appearanceKey()] = (if (replace) emptyMap() else all[appearanceKey()].orEmpty()) + styles
        owner.properties["geometryAppearance"] = threeJson.encodeToString(all)
        broadcast(appearanceMessage(replace, styles))
    }

    private fun appearanceMessage(
        replace: Boolean,
        parts: Map<String, ThreePartAppearance>,
        beforeGeometry: Boolean = false,
    ): ByteArray = threeJson.encodeToString(
        ThreeAppearanceMessage(uid = uid, revision = sourceRevision, replace = replace, parts = parts, beforeGeometry = beforeGeometry)
    ).encodeToByteArray()

    /**
     * What a viewer attaching now is sent: the description as last encoded and, ahead of it, the current
     * part styles when they have changed since that encoding — flagged `beforeGeometry`, so the viewer
     * applies them to the geometry that follows rather than to whatever it was showing.
     */
    @Synchronized
    internal fun replayMessages(): List<ByteArray> {
        val geometry = published ?: return emptyList()
        // Read on a websocket thread: a hand-edited property must not stop the geometry arriving.
        val current = runCatching { storedAppearance()[appearanceKey()].orEmpty() }.getOrDefault(geometry.appearance)
        return if (current == geometry.appearance) listOf(geometry.description)
        else listOf(appearanceMessage(replace = true, parts = current, beforeGeometry = true), geometry.description)
    }

    private fun broadcast(message: ByteArray) {
        onBroadcast?.invoke(message)
        sessions.forEach { sendTo(it, message) }
    }

    private fun sendTo(session: WebSocketSession, message: ByteArray) {
        inMain {
            runCatching { session.send(Frame.Text(true, message)) }
        }
    }

    private val pendingSnapshots = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<ByteArray>>()

    /** Whether a browser viewer is attached, so [snapshot] has someone to ask. */
    val hasViewer: Boolean get() = sessions.isNotEmpty()

    /**
     * A PNG of the view as a person sees it — the viewer's own canvas, drawn with its camera where the
     * person left it — or `null` when no viewer is attached or none answers within [timeoutMs].
     *
     * The first attached viewer to answer wins; the HUD is not in the picture. This is how an agent
     * looks at a `three` scene ([afield.graphics.three.geometryAgent]'s `geometry.look`).
     */
    suspend fun snapshot(timeoutMs: Long = 8000): ByteArray? {
        if (!hasViewer) return null
        val id = java.util.UUID.randomUUID().toString()
        val answer = kotlinx.coroutines.CompletableDeferred<ByteArray>()
        pendingSnapshots[id] = answer
        try {
            val request = kotlinx.serialization.json.buildJsonObject {
                put("type", kotlinx.serialization.json.JsonPrimitive("three/snapshot-request"))
                put("id", kotlinx.serialization.json.JsonPrimitive(id))
            }.toString().toByteArray(Charsets.UTF_8)
            sessions.forEach { sendTo(it, request) }
            return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { answer.await() }
        } finally {
            pendingSnapshots.remove(id)
        }
    }

    /** A viewer's answer to [snapshot]'s request [id]: a `data:image/png;base64,…` URL. */
    internal fun receiveSnapshot(id: String, dataUrl: String) {
        val answer = pendingSnapshots[id] ?: return
        val b64 = dataUrl.substringAfter("base64,", "")
        runCatching { java.util.Base64.getDecoder().decode(b64) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { answer.complete(it) }
    }

    internal fun cameraLinkScope(): String? = reviewInbox.owner?.let(::threeDocumentScope)

    override fun toString(): String = prettySummary(
        "ThreeGeometryViewState",
        "uid" to uid,
        "sessions" to sessions.size,
        "hasPayload" to (published != null)
    )
}

private val knownThreeViews = ConcurrentHashMap<String, ThreeGeometryViewState>()

// Document duplication preserves box IDs. They are local identities, not global viewer keys.
// Canonical document paths match the existing custom-canvas review surface contract.
internal fun threeDocumentScope(box: Box): String = if (box.isInsideInitialized()) {
    UUID.nameUUIDFromBytes(java.io.File(box.inside.filename).canonicalPath.toByteArray(Charsets.UTF_8)).toString()
} else synchronized(box) {
    box.properties.getOrPut("_threeDocumentScope") { UUID.randomUUID().toString() }.toString()
}

internal fun threeViewerUid(box: Box, name: String): String = "${threeDocumentScope(box)}_${box.id}_$name"

/**
 * Let the viewer [uid] shown in [channel] describe itself to the agent ([afield.ui.output.OutputAreaNote]):
 * its view id and revision, which the geometry tools ask for, its open notes and the person's selection.
 */
internal fun Box.describeThreeView(channel: String, uid: String) =
    describeOutputArea(channel, threeViewerIframeSource(uid)) { threeViewNote(uid) }

/** The line a viewer offers the agent, from the same inbox [ThreeGeometryViewState.reviews] reads. */
internal fun threeViewNote(uid: String): afield.ui.output.OutputAreaNote? {
    val view = knownThreeViews[uid] ?: return null
    val snapshot = view.reviews()
    val payload = view.sourcePayload
    val inspector = payload?.inspector?.takeIf { it.enabled }
    val parts = payload?.drawables?.size ?: 0
    fun str(o: kotlinx.serialization.json.JsonObject?, key: String) =
        (o?.get(key) as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
    val revision = str(snapshot, "revision")
    val open = (snapshot["openCount"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
    val record = snapshot["selection"] as? kotlinx.serialization.json.JsonObject
    val feature = record?.get("selection") as? kotlinx.serialization.json.JsonObject
    val selected = feature?.let { f ->
        val on = str(record, "partLabel") ?: str(f, "partId")
        val point = (f["point"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.toDoubleOrNull() }
        "; the person has selected a ${str(f, "kind") ?: "feature"}" + (on?.let { " on '$it'" } ?: "") +
            (point?.takeIf { it.size == 3 }?.let { p -> " at (${p.joinToString { "%.4g".format(java.util.Locale.ROOT, it).let { t -> if ('e' in t || '.' !in t) t else t.trimEnd('0').trimEnd('.') } }})" } ?: "")
    }.orEmpty()
    val model = inspector?.let { i ->
        listOfNotNull(i.units.takeIf { it.isNotBlank() }?.let { "in $it" }, if (i.renderUpAxis == ThreeUpAxis.Z) "Z up" else null)
            .takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = " (model ", postfix = ")")
    }.orEmpty()
    return afield.ui.output.OutputAreaNote(
        "a Three.js geometry view, viewId `$uid`" + (revision?.let { ", revision `$it`" } ?: ", not drawn yet") +
            (if (parts > 0) ", $parts part${if (parts == 1) "" else "s"}$model" else "") +
            (if (open > 0) ", $open open note${if (open == 1) "" else "s"}" else "") + selected +
            (if (inspector == null && parts > 0) "; it has no inspector, so it can be looked at but not measured, cut or exploded until its three { } block calls inspect()" else ""),
        tools = listOf(
            if (inspector != null) "InspectGeometryViewRequest (a picture and the parts from its own camera; sectionAt cuts on a plane in model axes and units, sectionLoops returns the cut as model-space loops, frameSection looks square at it)"
            else "InspectGeometryViewRequest (a picture and the parts from its own camera)",
            "ReadGeometryReviewsRequest", "StyleGeometryPartsRequest", "ReportGeometryFindingRequest",
        ),
    )
}

/** Only views owned by these live box instances; a guessed uid must not cross documents. */
internal fun threeViewsOwnedBy(boxes: Collection<Box>): List<ThreeGeometryViewState> =
    knownThreeViews.values.filter { view -> boxes.any { it === view.reviewInbox.owner } }.sortedBy { it.uid }

/** Read the live review inbox without opening a second browser or replacing the human selection. */
fun threeGeometryReviews(uid: String, includeResolved: Boolean = false): kotlinx.serialization.json.JsonObject? = knownThreeViews[uid]?.reviews(includeResolved) ?: customGeometryReviewInbox(uid)?.snapshot(includeResolved)

internal fun updateThreeGeometryReview(uid: String, request: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonObject? =
    (knownThreeViews[uid]?.reviewInbox ?: customGeometryReviewInbox(uid))?.updateNote(request)

/**
 * The viewer's **Ask AI**: [record] is the reference Copy reference would put on the clipboard. It is checked
 * against the view's current revision and published as the live selection (as a pick is), then sent to the
 * owning document's frontends as `geometry-reference-ask`, where the AI4 composer shows it as a chip. Null
 * for an unknown view; throws, as [ThreeReviewInbox.receive] does, for a stale or malformed record. Main thread.
 */
internal fun askAboutThreeGeometry(uid: String, record: kotlinx.serialization.json.JsonObject): afield.app.protocol.GeometryReferenceAsk? {
    val inbox = knownThreeViews[uid]?.reviewInbox ?: customGeometryReviewInbox(uid) ?: return null
    inbox.receive(record, note = false)
    val ask = threeGeometryReferenceAsk(uid, record, inbox.owner?.id)
    val message = afield.app.protocol.Message("geometry-reference-ask").payload(ask)
    inbox.owner?.let { afield.ui.slides.sendToHostDocument(it, message) } ?: afield.app.protocol._send(message)
    return ask
}

/** What one [ThreeGeometryViewState.update] sent. */
data class ThreeUpdateStats(
    val drawables: Int,
    /** Parts that moved rigidly and went out as a transform on the geometry the viewer holds. */
    val rigidMoves: Int,
    val buffers: Int,
    val descriptionBytes: Long,
    /** Every buffer of the generation; a viewer fetches only those it does not hold. */
    val bufferBytes: Long,
    val publishMs: Double,
)

/** What `/three-buffers` serves: a view's current buffers, for the generation its description named. */
internal fun threeGeometryBuffers(uid: String, generation: String): ThreeGeometryBuffers? = knownThreeViews[uid]?.buffers(generation)

internal fun threeGeometryReviewImage(uid: String, hash: String): ByteArray? = (knownThreeViews[uid]?.reviewInbox ?: customGeometryReviewInbox(uid))?.image(hash)

/**
 * The view for a uid, created on first use.
 *
 * `internal` so [Box.three] can register a view the same way [Box.threeLines] does. Going through one
 * function rather than two `computeIfAbsent` calls on a private map is what keeps [threeFollowers] and
 * the websocket attach path seeing every view, however it was made.
 */
internal fun threeViewFor(uid: String): ThreeGeometryViewState =
    knownThreeViews.computeIfAbsent(uid) { ThreeGeometryViewState(uid) }

/**
 * A client that shows whatever views belong to the box selected in Field — the native visionOS viewer,
 * which has no iframe URL to learn a uid from. It sends `follow` (optionally naming a `document`) and is
 * sent a `three/follow` message whenever the selection or the set of its views changes; it then attaches
 * to those uids with an ordinary hello and gets the same descriptions and buffers a browser does.
 */
private class ThreeFollower(val document: String?) {
    /** The last announcement, so an unchanged one is not resent on every geometry update. */
    @Volatile var announced: String? = null
}

private val threeFollowers = ConcurrentHashMap<WebSocketSession, ThreeFollower>()

/** The most recent selection made in any Field window, per document name; `""` holds the newest of all. */
private val threeFollowedSelection = ConcurrentHashMap<String, List<Box>>()

/**
 * Field's selection changed in [document]: tell every follower of it what to show. Called from
 * [recordControllerSelection], which every front end's `controller-selection` reaches.
 */
fun threeFollowSelection(document: String, selected: List<Box>) {
    threeFollowedSelection[document] = selected
    threeFollowedSelection[""] = selected
    threeFollowers.forEach { (session, follower) -> announceFollow(session, follower) }
}

/** A view's geometry was published: a follower of its owner may be seeing this view for the first time. */
private fun threeFollowViewPublished(view: ThreeGeometryViewState) {
    if (threeFollowers.isEmpty()) return
    val owner = view.reviewInbox.owner ?: return
    threeFollowers.forEach { (session, follower) ->
        if (threeFollowedSelection[follower.document.orEmpty()].orEmpty().any { it === owner }) announceFollow(session, follower)
    }
}

private fun announceFollow(session: WebSocketSession, follower: ThreeFollower) {
    val selected = threeFollowedSelection[follower.document.orEmpty()].orEmpty()
    val views = threeViewsOwnedBy(selected).filter { it.sourcePayload != null }
    val message = kotlinx.serialization.json.buildJsonObject {
        put("type", kotlinx.serialization.json.JsonPrimitive("three/follow"))
        put("selected", kotlinx.serialization.json.JsonArray(selected.map { box ->
            kotlinx.serialization.json.buildJsonObject {
                put("box", kotlinx.serialization.json.JsonPrimitive(box.id))
                put("name", kotlinx.serialization.json.JsonPrimitive(box.getPropertyRaw("name") as? String ?: box.id))
            }
        }))
        put("views", kotlinx.serialization.json.JsonArray(views.map { view ->
            kotlinx.serialization.json.buildJsonObject {
                put("uid", kotlinx.serialization.json.JsonPrimitive(view.uid))
                put("box", kotlinx.serialization.json.JsonPrimitive(view.reviewInbox.owner?.id.orEmpty()))
                // `<scope>_<box id>_<name>` (threeViewerUid): what the author called the view.
                val owner = view.reviewInbox.owner?.id
                put("name", kotlinx.serialization.json.JsonPrimitive(owner?.let { view.uid.substringAfter("${it}_", view.uid) } ?: view.uid))
            }
        }))
    }.toString()
    if (message == follower.announced) return
    follower.announced = message
    inMain { runCatching { session.send(Frame.Text(message)) } }
}

/** Forget a closed `/ws` session everywhere a Three.js view or follower holds it — from the `/ws` finally block. */
fun detachThreeSession(session: WebSocketSession) {
    threeFollowers.remove(session)
    knownThreeViews.values.forEach { it.detach(session) }
}

@RunsAt(installHandlers)
@OptIn(DelicateCoroutinesApi::class)
fun installThreeJsHandler() {
    rawHandlers.getOrPut(THREE_CHANNEL) { mutableSetOf() }.add { text ->
        val session = thisSession.get()
        val payload = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return@add Handled.no
        val channel = payload["channel"]?.jsonPrimitive?.contentOrNull ?: return@add Handled.no
        if (channel != THREE_CHANNEL) return@add Handled.no
        val uid = payload["debug_uid"]?.jsonPrimitive?.contentOrNull ?: return@add Handled.no

        when (payload["type"]?.jsonPrimitive?.contentOrNull) {
            "three-selection", "three-observation" -> {
                val view = knownThreeViews[uid] ?: return@add Handled.no
                val record = payload["record"] as? kotlinx.serialization.json.JsonObject ?: return@add Handled.no
                val note = payload["type"]?.jsonPrimitive?.contentOrNull == "three-observation"
                inMain {
                    val result = runCatching { view.reviewInbox.receive(record, note) }
                    if (note || result.isFailure) {
                        val answer = kotlinx.serialization.json.buildJsonObject {
                            put("type", kotlinx.serialization.json.JsonPrimitive("three-review-ack"))
                            put("ok", kotlinx.serialization.json.JsonPrimitive(result.isSuccess))
                            put("message", result.getOrNull()?.get("message") ?: kotlinx.serialization.json.JsonPrimitive(result.exceptionOrNull()?.message ?: "Selected in Field"))
                        }
                        runCatching { session.send(answer.toString()) }
                    }
                }
            }
            "three-snapshot" -> {
                val view = knownThreeViews[uid] ?: return@add Handled.no
                val id = payload["id"]?.jsonPrimitive?.contentOrNull ?: return@add Handled.no
                val dataUrl = payload["dataUrl"]?.jsonPrimitive?.contentOrNull ?: return@add Handled.no
                view.receiveSnapshot(id, dataUrl)
            }
            "fline-click" -> {
                // Same wire type and same mapping as the SVG output's handler in `Server.kt`, so the
                // two clickable outputs cannot disagree about what a click returns. `threeJson`
                // ignores the envelope's own keys (`type`, `channel`, `debug_uid`).
                val click = runCatching { threeJson.decodeFromJsonElement<FLineClick>(payload) }.getOrNull()
                    ?: return@add Handled.no
                val callback = getFLineClickCallback(click.callbackId)
                if (callback != null) {
                    val intersection = click.toIntersection()
                    GlobalScope.launch {
                        runCatching { callback(intersection) }
                    }
                }
            }
            "three-surface-click" -> {
                // The mesh half of the same idea, and deliberately the same five lines: decode, look
                // the callback up, hand it the record, never let a user closure's exception reach the
                // websocket read loop.
                val click = runCatching { threeJson.decodeFromJsonElement<ThreeSurfaceClick>(payload) }.getOrNull()
                    ?: return@add Handled.no
                val callback = getThreeSurfaceClickCallback(click.callbackId)
                if (callback != null) {
                    val hit = click.toHit()
                    GlobalScope.launch {
                        runCatching { callback(hit) }
                    }
                }
            }
            "fline-edit-translate" -> {
                val update = runCatching { threeJson.decodeFromJsonElement<FLineTranslatePoints>(payload) }.getOrNull()
                    ?: return@add Handled.no
                val editSession = getFLineEditSession(update.sessionId) ?: return@add Handled.no
                // Deltas and the following commit must retain websocket order.
                runCatching { editSession.translate(update) }
            }
            "fline-edit-commit" -> {
                val id = payload["sessionId"]?.jsonPrimitive?.contentOrNull ?: return@add Handled.no
                val editSession = getFLineEditSession(id) ?: return@add Handled.no
                runCatching { editSession.commit() }
            }
            "fline-edit-add-line" -> {
                val update = runCatching { threeJson.decodeFromJsonElement<FLineAddLine>(payload) }.getOrNull()
                    ?: return@add Handled.no
                val editSession = getFLineEditSession(update.sessionId) ?: return@add Handled.no
                GlobalScope.launch {
                    runCatching { editSession.addLine(update) }
                }
            }
            "fline-edit-begin-line" -> {
                val update = runCatching { threeJson.decodeFromJsonElement<FLineBeginLine>(payload) }.getOrNull()
                    ?: return@add Handled.no
                val editSession = getFLineEditSession(update.sessionId) ?: return@add Handled.no
                GlobalScope.launch {
                    runCatching { editSession.beginLine(update) }
                }
            }
            "fline-edit-append-line" -> {
                val update = runCatching { threeJson.decodeFromJsonElement<FLineAppendLine>(payload) }.getOrNull()
                    ?: return@add Handled.no
                val editSession = getFLineEditSession(update.sessionId) ?: return@add Handled.no
                GlobalScope.launch {
                    runCatching { editSession.appendLine(update) }
                }
            }
            "fline-edit-end-line" -> {
                val update = runCatching { threeJson.decodeFromJsonElement<FLineEndLine>(payload) }.getOrNull()
                    ?: return@add Handled.no
                val editSession = getFLineEditSession(update.sessionId) ?: return@add Handled.no
                GlobalScope.launch {
                    runCatching { editSession.endLine(update) }
                }
            }
            "fline-edit-clear" -> {
                val update = runCatching { threeJson.decodeFromJsonElement<FLineClearSession>(payload) }.getOrNull()
                    ?: return@add Handled.no
                val editSession = getFLineEditSession(update.sessionId) ?: return@add Handled.no
                GlobalScope.launch {
                    runCatching { editSession.clear() }
                }
            }
            "follow" -> {
                // A client that shows the selected box's views (the native visionOS viewer). `debug_uid`
                // is not a view here; the views arrive in `three/follow` and are attached by hello.
                val document = payload["document"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                val follower = ThreeFollower(document)
                threeFollowers[session] = follower
                announceFollow(session, follower)
            }
            "detach" -> knownThreeViews[uid]?.detach(session)
            "three-view-state" -> {
                val state = payload["state"] as? kotlinx.serialization.json.JsonObject ?: return@add Handled.no
                knownThreeViews[uid]?.relayViewState(session, state)
            }
            "three-handle" -> {
                // A drag of a `handle(...)`, from the browser viewer or the visionOS one.
                val id = payload["id"]?.jsonPrimitive?.contentOrNull ?: return@add Handled.no
                val position = (payload["position"] as? kotlinx.serialization.json.JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.doubleOrNull } ?: return@add Handled.no
                val phase = payload["phase"]?.jsonPrimitive?.contentOrNull ?: "move"
                val view = knownThreeViews[uid]
                val placed = deliverThreeHandle(uid, view?.sourceBoxId(), id, position, phase) ?: return@add Handled.no
                view?.relayHandle(session, id, placed, phase)
            }
            "three-view-command" -> {
                val command = payload["command"] as? kotlinx.serialization.json.JsonObject ?: return@add Handled.no
                knownThreeViews[uid]?.relayViewCommand(session, command)
            }
            else -> {
                // Default: treat as a hello/attach message.
                threeViewFor(uid).attach(session)
            }
        }
        Handled.yes
    }
}

/**
 * Display a Three.js viewer for the given lines and stream geometry updates to it.
 *
 * This creates an iframe in the output [channel] and sends a geometry payload to `/threejs`.
 *
 * @param channel Output channel name (disclosure panel).
 * @param name Viewer name used to build a stable id within this [Box].
 * @param height Iframe height in pixels.
 * @param samplesPerCubic Sampling density for cubic curves.
 * @param onEditCommitted Receives detached FLines after a drag finishes. Keep the callback short;
 * enqueue expensive validation or remeshing on your own worker. No callback on camera movement.
 * @param autoFrame If true, the viewer auto-frames the bounds on update.
 * @param width Explicit iframe width in pixels, or null to fill the output area.
 * @param controls The toolbar controls to show; none by default. See [ThreeControls].
 */
fun Box.threeLines(
    lines: Collection<FLine>,
    channel: String = "debug",
    name: String = "threejs",
    height: Int = 420,
    samplesPerCubic: Int = 48,
    autoFrame: Boolean = true,
    editable: Boolean = false,
    onEditCommitted: ((List<FLine>) -> Unit)? = null,
    width: Int? = null,
    controls: ThreeControls = ThreeControls(),
): ThreeGeometryViewState {
    require(width == null || width > 0) { "Viewer width must be positive" }
    val uid = threeViewerUid(this, name)
    val ln = threeViewerIframeSource(uid)
    display(
        channel, """
<iframe src='${ln}' style='border:none;padding:0;margin:0;width:${width?.let { "${it}px" } ?: "100%"};height:${height}px'>
"""
    )
    val view = threeViewFor(uid)
    view.bindSource(this, "${this.id}_$name")
    describeThreeView(channel, uid)
    val payload = buildThreeGeometryPayload(uid, lines, samplesPerCubic, autoFrame, editable, onEditCommitted = onEditCommitted)
        .copy(frameWidth = width, frameHeight = height, controls = controls)

    view.update(payload)
    return view
}

/**
 * The `src` of a viewer iframe, for a view uid.
 *
 * The uid contains a document scope, box id and name; `name` is a caller's prose that lands in a **single-quoted**
 * `src` attribute as well as in a query string. An apostrophe — `name = "the client's triangulation"`
 * — closed the attribute early, so the iframe loaded with no `uid` at all and the viewer sat on
 * "waiting for data…" forever, with no error in the browser console, the server log or the box output.
 * Found 2026-08-04 by taking a capture to the pixels and wondering why two of three panes were blank.
 *
 * [URLEncoder] is form encoding, so a space becomes `+`. That is exactly what the client decodes:
 * `URLSearchParams` (`threejs_viewer.html:212`, `:2044`) turns `+` back into a space and `%27` back
 * into an apostrophe, so the uid round-trips byte for byte and the `__threejs__` routing key still
 * matches. The server's `/threejs` route never reads the parameter at all (`Server.kt:4450`).
 *
 * `internal` so `ThreeJsViewerIframeSourceTest` can hold the encoding to that contract.
 */
internal fun threeViewerIframeSource(uid: String): String =
    "/threejs?uid=" + URLEncoder.encode(uid, "UTF-8")

/**
 * Vararg convenience overload of [threeLines].
 */
fun Box.threeLines(
    vararg lines: FLine,
    channel: String = "debug",
    name: String = "threejs",
    height: Int = 420,
    samplesPerCubic: Int = 48,
    autoFrame: Boolean = true,
    editable: Boolean = false,
    onEditCommitted: ((List<FLine>) -> Unit)? = null,
    width: Int? = null,
    controls: ThreeControls = ThreeControls(),
): ThreeGeometryViewState = threeLines(
    lines = lines.toList(),
    channel = channel,
    name = name,
    height = height,
    samplesPerCubic = samplesPerCubic,
    autoFrame = autoFrame,
    editable = editable,
    onEditCommitted = onEditCommitted,
    width = width,
    controls = controls,
)

/**
 * Map convenience overload of [threeLines], combining all values into one viewer.
 */
fun Box.threeLines(
    linesByChannel: Map<String, List<FLine>>,
    channel: String = "debug",
    name: String = "threejs",
    height: Int = 420,
    samplesPerCubic: Int = 48,
    autoFrame: Boolean = true,
    editable: Boolean = false,
    onEditCommitted: ((List<FLine>) -> Unit)? = null,
    width: Int? = null,
    controls: ThreeControls = ThreeControls(),
): ThreeGeometryViewState = threeLines(
    lines = linesByChannel.values.flatten(),
    channel = channel,
    name = name,
    height = height,
    samplesPerCubic = samplesPerCubic,
    autoFrame = autoFrame,
    editable = editable,
    onEditCommitted = onEditCommitted,
    width = width,
    controls = controls,
)

internal class BoundsTracker {
    private var hasBounds = false
    private var minX = 0f
    private var minY = 0f
    private var minZ = 0f
    private var maxX = 0f
    private var maxY = 0f
    private var maxZ = 0f

    fun include(x: Float, y: Float, z: Float) {
        if (!hasBounds) {
            hasBounds = true
            minX = x; maxX = x
            minY = y; maxY = y
            minZ = z; maxZ = z
        } else {
            minX = min(minX, x); maxX = max(maxX, x)
            minY = min(minY, y); maxY = max(maxY, y)
            minZ = min(minZ, z); maxZ = max(maxZ, z)
        }
    }

    fun include(v: Vec3) = include(v.x, v.y, v.z)

    fun toBounds(): ThreeBounds? {
        if (!hasBounds) return null
        return ThreeBounds(
            min = floatArrayOf(minX, minY, minZ),
            max = floatArrayOf(maxX, maxY, maxZ)
        )
    }
}

/**
 * The payload both viewer modes are built from.
 *
 * `internal` rather than private so `ThreeJsEditableFillParityTest` can assert the one number the two
 * modes must agree on: `meta.triangles`. Editable mode re-triangulates client-side (the user drags
 * points, and the fill has to follow between round-trips), so the two triangulations are written
 * twice — here, and as `tessellateCoplanarGroups` in `threejs_viewer.html`.
 *
 * This count is the cheap guard. The real one is `ThreeJsViewerTessellationParityTest`, which *executes*
 * the viewer's JavaScript on GraalJS and compares it to [PlanarTessellation] triangle for triangle; see
 * `ViewerJavaScript`.
 *
 * @param groupKeys one assembly-group name per source line, or `null` for an ordinary payload. When
 * present, every vertex of the batched geometry gets a `group` attribute holding the index of its
 * line's group in [distinctGroupNames], and every interactive object gets a scalar `group`. That
 * attribute is what the viewer's `inspector-explode` region displaces.
 *
 * The per-line vertex ranges are *recorded* — the buffer length before and after each line is
 * appended — rather than threaded through [appendFLineGeometry] and its five callees as another
 * out-parameter. The result is identical and five signatures stay the length they are.
 *
 * @param inspector the measure / section / explode block, or `null`. With `null` the payload is byte
 * for byte what it was before any of this existed, and the viewer takes its old path.
 * @param groupIndices one assembly-group index per source line, `-1` for a line that stays put, when
 * the caller has already numbered the groups — `three { … }` does, so that its lines and its meshes
 * share one list. Exclusive with [groupKeys]; the inspector's group names are then left as they are.
 */
internal fun buildThreeGeometryPayload(
    uid: String,
    lines: Collection<FLine>,
    samplesPerCubic: Int,
    autoFrame: Boolean,
    editable: Boolean,
    groupKeys: List<String>? = null,
    inspector: ThreeInspector? = null,
    onEditCommitted: ((List<FLine>) -> Unit)? = null,
    groupIndices: List<Int>? = null,
): ThreeGeometryPayload {
    val sourceLines = lines.toList()
    require(groupKeys == null || groupKeys.size == sourceLines.size) {
        "one assembly-group key per line, please: ${groupKeys!!.size} keys for ${sourceLines.size} lines"
    }
    require(groupIndices == null || (groupKeys == null && groupIndices.size == sourceLines.size)) {
        "group indices replace group keys, one per line: ${groupIndices!!.size} indices for ${sourceLines.size} lines"
    }
    val groupNames = groupKeys?.let { distinctGroupNames(it) }
    val groupOfLine = groupIndices ?: groupKeys?.map { groupNames!!.indexOf(it) }
    val lineGroups = if (groupOfLine != null) ArrayList<Float>() else null
    val meshGroups = if (groupOfLine != null) ArrayList<Float>() else null
    val pointGroups = if (groupOfLine != null) ArrayList<Float>() else null
    val editSession = if (editable) registerFLineEditSession(sourceLines, null, onEditCommitted) else null
    val samples = samplesPerCubic.coerceAtLeast(2)
    val callbackIds = sourceLines.map { line ->
        line.onClick?.let { cb ->
            val id = "fline-${UUID.randomUUID()}"
            registerFLineClickCallback(id, cb)
            id
        } ?: ""
    }
    val hoverColors = sourceLines.map { line ->
        line.hoverColor?.let { c -> floatArrayOf(c.x, c.y, c.z, c.w) }
    }

    val linePositions = ArrayList<Float>()
    val lineColors = ArrayList<Float>()
    val lineAlphas = ArrayList<Float>()
    val meshPositions = ArrayList<Float>()
    val meshColors = ArrayList<Float>()
    val meshAlphas = ArrayList<Float>()
    val meshIndices = ArrayList<Int>()
    val pointPositions = ArrayList<Float>()
    val pointColors = ArrayList<Float>()
    val pointAlphas = ArrayList<Float>()
    val pointSizes = ArrayList<Float>()
    val geometryBounds = BoundsTracker()
    val interactiveObjects = ArrayList<ThreeInteractiveObject>()

    if (!editable) {
        sourceLines.forEachIndexed { lineIndex, f ->
            val callbackId = callbackIds[lineIndex]
            val hoverColor = hoverColors[lineIndex]
            if (callbackId.isNotEmpty() || hoverColor != null) {
                val localLinePositions = ArrayList<Float>()
                val localLineColors = ArrayList<Float>()
                val localLineAlphas = ArrayList<Float>()
                val localMeshPositions = ArrayList<Float>()
                val localMeshColors = ArrayList<Float>()
                val localMeshAlphas = ArrayList<Float>()
                val localMeshIndices = ArrayList<Int>()
                val localPointPositions = ArrayList<Float>()
                val localPointColors = ArrayList<Float>()
                val localPointAlphas = ArrayList<Float>()
                val localPointSizes = ArrayList<Float>()

                appendFLineGeometry(
                    f = f,
                    samplesPerCubic = samples,
                    linePositions = localLinePositions,
                    lineColors = localLineColors,
                    lineAlphas = localLineAlphas,
                    meshPositions = localMeshPositions,
                    meshColors = localMeshColors,
                    meshAlphas = localMeshAlphas,
                    meshIndices = localMeshIndices,
                    pointPositions = localPointPositions,
                    pointColors = localPointColors,
                    pointAlphas = localPointAlphas,
                    pointSizes = localPointSizes,
                    bounds = geometryBounds
                )

                interactiveObjects += ThreeInteractiveObject(
                    group = groupOfLine?.get(lineIndex) ?: -1,
                    callbackId = callbackId,
                    hoverColor = hoverColor,
                    lines = lineGeometryOrNull(localLinePositions, localLineColors, localLineAlphas),
                    fills = fillGeometryOrNull(localMeshPositions, localMeshColors, localMeshAlphas, localMeshIndices),
                    points = pointGeometryOrNull(localPointPositions, localPointColors, localPointAlphas, localPointSizes),
                    vertices = interactiveVertices(f),
                    lineIndex = lineIndex,
                    label = f.label,
                    // Only a clickable line needs it; hover has nothing to say about which element.
                    topology = if (callbackId.isNotEmpty()) flineTopologyJson(f) else ""
                )
            } else {
                val lineVerticesBefore = linePositions.size / 3
                val meshVerticesBefore = meshPositions.size / 3
                val pointVerticesBefore = pointPositions.size / 3
                appendFLineGeometry(
                    f = f,
                    samplesPerCubic = samples,
                    linePositions = linePositions,
                    lineColors = lineColors,
                    lineAlphas = lineAlphas,
                    meshPositions = meshPositions,
                    meshColors = meshColors,
                    meshAlphas = meshAlphas,
                    meshIndices = meshIndices,
                    pointPositions = pointPositions,
                    pointColors = pointColors,
                    pointAlphas = pointAlphas,
                    pointSizes = pointSizes,
                    bounds = geometryBounds
                )
                if (groupOfLine != null) {
                    val group = groupOfLine[lineIndex].toFloat()
                    repeat(linePositions.size / 3 - lineVerticesBefore) { lineGroups!!.add(group) }
                    repeat(meshPositions.size / 3 - meshVerticesBefore) { meshGroups!!.add(group) }
                    repeat(pointPositions.size / 3 - pointVerticesBefore) { pointGroups!!.add(group) }
                }
            }
        }
    }

    val sceneBounds = BoundsTracker()
    var sceneLineSegments = 0
    var sceneTriangles = 0
    var scenePoints = 0

    val scene = if (editable) ThreeEditableScene(
        sessionId = editSession?.sessionId ?: "",
        lines = sourceLines.mapIndexed { lineIndex, line ->
            var boundaryPoints = 0

            ThreeEditableLine(
                lineIndex = lineIndex,
                color = floatArrayOf(line.color.x, line.color.y, line.color.z, line.color.w),
                thickness = (line.thickness ?: 1.0).toFloat(),
                stroked = line.stroked,
                filled = line.filled,
                pointed = line.pointed,
                pointSize = line.pointSize.toFloat(),
                callbackId = callbackIds[lineIndex],
                hoverColor = hoverColors[lineIndex],
                label = line.label,
                topology = if (callbackIds[lineIndex].isNotEmpty()) flineTopologyJson(line) else "",
                nodes = line.nodes.mapIndexed { nodeIndex, node ->
                    when (node) {
                        is FLine.MoveTo -> {
                            scenePoints += 1
                            boundaryPoints = 1
                            sceneBounds.include(node.to)
                            ThreeEditableNode(
                                nodeIndex = nodeIndex,
                                kind = "move",
                                to = floatArrayOf(node.to.x, node.to.y, node.to.z)
                            )
                        }

                        is FLine.LineTo -> {
                            scenePoints += 1
                            if (boundaryPoints > 0) sceneLineSegments += 1
                            boundaryPoints += 1
                            sceneBounds.include(node.to)
                            ThreeEditableNode(
                                nodeIndex = nodeIndex,
                                kind = "line",
                                to = floatArrayOf(node.to.x, node.to.y, node.to.z)
                            )
                        }

                        is FLine.CubicTo -> {
                            scenePoints += 1
                            if (boundaryPoints > 0) sceneLineSegments += samples
                            boundaryPoints += samples
                            sceneBounds.include(node.to)
                            sceneBounds.include(node.c1)
                            sceneBounds.include(node.c2)
                            ThreeEditableNode(
                                nodeIndex = nodeIndex,
                                kind = "cubic",
                                to = floatArrayOf(node.to.x, node.to.y, node.to.z),
                                c1 = floatArrayOf(node.c1.x, node.c1.y, node.c1.z),
                                c2 = floatArrayOf(node.c2.x, node.c2.y, node.c2.z)
                            )
                        }

                        is FLine.Close -> {
                            if (boundaryPoints > 1) sceneLineSegments += 1
                            boundaryPoints = 0
                            ThreeEditableNode(
                                nodeIndex = nodeIndex,
                                kind = "close"
                            )
                        }
                    }
                }
            )
        }
    ).also {
        if (editable) {
            // Editable mode re-triangulates client-side, with the same rule this side runs
            // (`threejs_viewer.html`, `tessellateCoplanarGroups`), so the reported triangle count is
            // the real one. It used to be a per-subpath fan estimate — `boundaryPoints - 2` — which
            // both over-counted a holed face and under-counted a multi-plane one, and disagreed with
            // the number the same line reports with `editable = false`.
            sourceLines.forEach { line ->
                if (line.filled) {
                    line.tessellate(samples) { _, indices -> sceneTriangles += indices.size / 3 }
                }
            }
        }
    } else null

    val lineGeom = lineGeometryOrNull(linePositions, lineColors, lineAlphas).withGroups(lineGroups)
    val fillGeom = fillGeometryOrNull(meshPositions, meshColors, meshAlphas, meshIndices).withGroups(meshGroups)
    val pointGeom = pointGeometryOrNull(pointPositions, pointColors, pointAlphas, pointSizes)
        .withGroups(pointGroups)

    return ThreeGeometryPayload(
        uid = uid,
        lines = lineGeom,
        fills = fillGeom,
        points = pointGeom,
        bounds = if (editable) sceneBounds.toBounds() else geometryBounds.toBounds(),
        meta = ThreeMeta(
            lineSegments = if (editable) sceneLineSegments else linePositions.size / 6 + interactiveObjects.sumOf { it.lines?.attributes?.get("position")?.array?.size?.div(6) ?: 0 },
            triangles = if (editable) sceneTriangles else meshIndices.size / 3 + interactiveObjects.sumOf { it.fills?.index?.array?.size?.div(3) ?: 0 },
            points = if (editable) scenePoints else pointPositions.size / 3 + interactiveObjects.sumOf { it.points?.attributes?.get("position")?.array?.size?.div(3) ?: 0 }
        ),
        autoFrame = autoFrame,
        interactive = interactiveObjects,
        scene = scene,
        editableEnabled = editable,
        inspector = inspector?.copy(groups = groupNames ?: inspector.groups)
    )
}

/**
 * Attach the per-vertex assembly-group index, when there is one.
 *
 * A separate pass rather than another parameter on the three `…GeometryOrNull` builders: the group of a
 * vertex is a property of *which line appended it*, which those builders do not know and should not
 * have to. The count is asserted here rather than trusted, because a group array one vertex short of
 * the position array is a silent off-by-one that three.js renders as a plausible-looking wrong
 * explosion — the vertices simply pick up their neighbour's group.
 */
private fun ThreeGeometryData?.withGroups(groups: List<Float>?): ThreeGeometryData? {
    if (this == null || groups == null || groups.isEmpty()) return this
    val vertexCount = (attributes["position"]?.array?.size ?: 0) / 3
    check(groups.size == vertexCount) {
        "the assembly-group attribute has ${groups.size} entries for $vertexCount vertices"
    }
    return copy(attributes = attributes + ("group" to ThreeAttribute(itemSize = 1, array = groups.toFloatArray())))
}

private fun lineGeometryOrNull(
    positions: List<Float>,
    colors: List<Float>,
    alphas: List<Float>
): ThreeGeometryData? = if (positions.isNotEmpty()) {
    buildGeometryData(
        positions = positions.toFloatArray(),
        colors = colors.toFloatArray(),
        alphas = alphas.toFloatArray(),
        sizes = null,
        indices = null
    )
} else null

private fun fillGeometryOrNull(
    positions: List<Float>,
    colors: List<Float>,
    alphas: List<Float>,
    indices: List<Int>
): ThreeGeometryData? = if (positions.isNotEmpty()) {
    buildGeometryData(
        positions = positions.toFloatArray(),
        colors = colors.toFloatArray(),
        alphas = alphas.toFloatArray(),
        sizes = null,
        indices = indices.toIntArray()
    )
} else null

private fun pointGeometryOrNull(
    positions: List<Float>,
    colors: List<Float>,
    alphas: List<Float>,
    sizes: List<Float>
): ThreeGeometryData? = if (positions.isNotEmpty()) {
    buildGeometryData(
        positions = positions.toFloatArray(),
        colors = colors.toFloatArray(),
        alphas = alphas.toFloatArray(),
        sizes = sizes.toFloatArray(),
        indices = null
    )
} else null

private fun appendFLineGeometry(
    f: FLine,
    samplesPerCubic: Int,
    linePositions: MutableList<Float>,
    lineColors: MutableList<Float>,
    lineAlphas: MutableList<Float>,
    meshPositions: MutableList<Float>,
    meshColors: MutableList<Float>,
    meshAlphas: MutableList<Float>,
    meshIndices: MutableList<Int>,
    pointPositions: MutableList<Float>,
    pointColors: MutableList<Float>,
    pointAlphas: MutableList<Float>,
    pointSizes: MutableList<Float>,
    bounds: BoundsTracker
) {
    val color = f.color
    if (f.stroked) {
        appendLineSegments(f, samplesPerCubic, color, linePositions, lineColors, lineAlphas, bounds)
    }
    if (f.filled) {
        appendFilledMesh(f, samplesPerCubic, color, meshPositions, meshColors, meshAlphas, meshIndices, bounds)
    }
    if (f.pointed) {
        appendPoints(f, color, pointPositions, pointColors, pointAlphas, pointSizes, bounds)
    }
}

private fun interactiveVertices(f: FLine): List<ThreeInteractiveVertex> =
    f.nodes.mapIndexedNotNull { index, node ->
        if (node is FLine.Close) null
        else ThreeInteractiveVertex(index, floatArrayOf(node.to.x, node.to.y, node.to.z))
    }

private fun buildGeometryData(
    positions: FloatArray,
    colors: FloatArray?,
    alphas: FloatArray?,
    sizes: FloatArray?,
    indices: IntArray?
): ThreeGeometryData {
    val attributes = mutableMapOf<String, ThreeAttribute>()
    attributes["position"] = ThreeAttribute(itemSize = 3, array = positions)
    if (colors != null) {
        attributes["color"] = ThreeAttribute(itemSize = 3, array = colors)
    }
    if (alphas != null) {
        attributes["alpha"] = ThreeAttribute(itemSize = 1, array = alphas)
    }
    if (sizes != null) {
        attributes["size"] = ThreeAttribute(itemSize = 1, array = sizes)
    }
    val index = indices?.takeIf { it.isNotEmpty() }?.let { idx ->
        val maxIndex = idx.maxOrNull() ?: 0
        val type = if (maxIndex > 65535) "Uint32Array" else "Uint16Array"
        ThreeIndex(type = type, array = idx)
    }
    return ThreeGeometryData(attributes = attributes, index = index)
}

private fun appendLineSegments(
    f: FLine,
    samplesPerCubic: Int,
    color: Vec4,
    positions: MutableList<Float>,
    colors: MutableList<Float>,
    alphas: MutableList<Float>,
    bounds: BoundsTracker
) {
    val polyline = ArrayList<Vec3>()
    val alpha = color.w.coerceIn(0f, 1f)

    fun flush() {
        if (polyline.size < 2) return
        for (i in 0 until polyline.size - 1) {
            val a = polyline[i]
            val b = polyline[i + 1]
            positions.add(a.x); positions.add(a.y); positions.add(a.z)
            positions.add(b.x); positions.add(b.y); positions.add(b.z)
            repeat(2) {
                colors.add(color.x); colors.add(color.y); colors.add(color.z)
                alphas.add(alpha)
            }
            bounds.include(a)
            bounds.include(b)
        }
    }

    f.uniform_linearize(samplesPerCubic) { at, instr ->
        val p = vec(at.x, at.y, at.z)
        if (instr < 0) {
            flush()
            polyline.clear()
            polyline.add(p)
        } else {
            polyline.add(p)
        }
    }
    flush()
}

private fun appendFilledMesh(
    f: FLine,
    samplesPerCubic: Int,
    color: Vec4,
    positions: MutableList<Float>,
    colors: MutableList<Float>,
    alphas: MutableList<Float>,
    indices: MutableList<Int>,
    bounds: BoundsTracker
) {
    val alpha = color.w.coerceIn(0f, 1f)
    f.tessellate(samplesPerCubic) { verts, index ->
        val base = positions.size / 3
        var i = 0
        while (i < verts.size) {
            val x = verts[i]
            val y = verts[i + 1]
            val z = verts[i + 2]
            positions.add(x); positions.add(y); positions.add(z)
            colors.add(color.x); colors.add(color.y); colors.add(color.z)
            alphas.add(alpha)
            bounds.include(x, y, z)
            i += 3
        }
        index.forEach { indices.add(base + it) }
    }
}

private fun appendPoints(
    f: FLine,
    color: Vec4,
    positions: MutableList<Float>,
    colors: MutableList<Float>,
    alphas: MutableList<Float>,
    sizes: MutableList<Float>,
    bounds: BoundsTracker
) {
    val alpha = color.w.coerceIn(0f, 1f)
    f.nodes.forEach { node ->
        if (node is FLine.Close) return@forEach
        val p = node.to
        positions.add(p.x); positions.add(p.y); positions.add(p.z)
        colors.add(color.x); colors.add(color.y); colors.add(color.z)
        alphas.add(alpha)
        val size = ((node.pointSize ?: f.pointSize) * 3.0).toFloat()
        sizes.add(size.coerceAtLeast(0.5f))
        bounds.include(p)
    }
}
