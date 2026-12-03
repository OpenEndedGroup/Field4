@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.three

import afield.app.server.ExtensionWeb
import afield.geometry.path.div
import afield.geometry.path.minus
import afield.geometry.path.plus
import afield.geometry.path.then
import afield.geometry.path.times
import afield.graphics.visionos.VisionGeometryPreview
import afield.lang.remotejs.JsFun
import afield.ui.visualization.inspect

import afield.geometry.path.FLine
import afield.graphics.render.explodeGroup
import afield.graphics.render.hoverColor
import afield.graphics.render.onClick
import afield.geometry.path.length
import afield.ui.visualization.lines

import afield.document.graph.Box
import afield.geometry.mesh.MeshView
import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.boxMesh
import afield.math.linalg.Vec3
import afield.math.linalg.Vec4
import afield.geometry.mesh.boundsArray
import afield.geometry.mesh.surfaceTopology
import afield.geometry.mesh.signedVolume
import kotlin.math.abs

/**
 * One 3D output for everything Field can draw: [Box.three] puts meshes and FLines in one orbitable
 * Three.js scene.
 *
 * [Box.three] extends [Box.threeLines] to meshes, and lays several views out side by side when you ask
 * for a contact sheet:
 *
 * ```kotlin
 * three(channel = "car", height = 460) {
 *     mesh(car, wireframe = false, pickable = true)
 *     lines(measurements)                       // annotations in the same space as the solid
 *     inspect(units = "mm")                     // …and a ruler that reaches both
 *     camera(yaw = 34.0, pitch = 26.0, distance = 2.4)
 *     title("ToyCar.glb — 108,936 triangles")
 * }
 * ```
 *
 * With `pickable = true` a click on a mesh resolves to a vertex, an edge or a triangle
 * ([ThreeSurfaceHit]), so the measure tool can span a solid and its annotations.
 *
 * #### Compared with the CPU rasterizer
 *
 * The CPU rasterizer in [VisionGeometryPreview] still draws a mesh to a static PNG, and remains the
 * tool for value-visualizer thumbnails and pixel-exact tests such as `MeshDefectRenderTest`, since it
 * is deterministic. It cannot orbit, or put a solid and its FLine annotations in one scene.
 *
 * #### Shading differs
 *
 * The shading models differ. The rasterizer is two-light Lambert over vertex colours; this is
 * three.js's `MeshStandardMaterial` under the viewer's ambient/key/rim rig. The same mesh will not
 * come out pixel-identical. The input is held identical (see [toThreeDrawable]), as is back-face
 * culling, so a face wound the wrong way is missing from both.
 */

/** The receiver of a `three { … }` block: collects meshes, lines, panels and camera settings for one view. */
class ThreeSceneBuilder internal constructor(private val samplesPerCubic: Int) {

    internal val drawables = ArrayList<ThreeDrawable>()
    internal val flines = ArrayList<FLine>()
    internal val panels = ArrayList<ThreePanel>()
    internal val toolModules = ArrayList<String>()
    internal var columns: Int = 1
    internal var camera: ThreeCameraSpec? = null
    internal var background: String? = null
    internal var autoFrame: Boolean = true
    /** The box [fitTo] declared for the single view: the camera frames exactly this. */
    internal var fitBox: ThreeBounds? = null
    internal var inspector: ThreeInspector? = null
    internal var cameraLink: ThreeCameraLinkSpec? = null
    internal var cameraFollow: ThreeCameraFollowSpec? = null
    internal var turntable: ThreeTurntableSpec? = null
    internal var shot: ThreeShotSpec? = null
    internal var studio: ThreeStudioSpec? = null
    internal val labels = ArrayList<ThreeLabel>()
    internal val handles = LinkedHashMap<String, ThreeHandleBinding>()
    internal val overlays = ArrayList<ThreeOverlay>()
    internal var dimmed: Boolean = false
    internal var note: String? = null
    internal var hud: Boolean = true
    internal var controls: ThreeControls = ThreeControls()
    internal val partStyles = LinkedHashMap<String, ThreePartStyle>()
    internal val sceneMetadata = LinkedHashMap<String, Any?>()
    internal val motions = ArrayList<ThreePartMotion>()
    internal var timeline: ThreeTimeline? = null
    private var helpersExplicit: Boolean? = null
    /** The box whose code builds this scene, for [threeCallSite]; null for library-built scenes. */
    internal var sourceBox: Box? = null
    private val lineProvenance = java.util.IdentityHashMap<FLine, ThreeSourceLine>()

    /**
     * Whether the reference grid and axis tripod are drawn.
     *
     * Left alone, they follow the content: **on for an FLine-only scene** (where the viewer has always
     * drawn them) and **off as soon as there is a mesh**, because both helpers are a fixed world size
     * and a mesh is whatever size its file says. See [ThreeGeometryPayload.helpers].
     */
    fun helpers(on: Boolean) {
        helpersExplicit = on
    }

    internal fun helpersEnabled(): Boolean = helpersExplicit ?: drawables.isEmpty()

    /**
     * Add a solid.
     *
     * @param wireframe depth-tested wireframe over the shading. On by default for the same reason it
     * is on in [MeshView]: it turns "a smooth blob" into "a mesh you can count the triangles in". An edge
     * between two coplanar triangles is left out, so a flat face shows its outline, not its triangulation.
     * @param cullBackFaces on by default, so an inside-out face is a *missing* face — the diagnostic
     * the rasterizer has always given and the switch of renderer must not silently drop.
     * @param panel which viewport draws it; `-1` for all of them. Left out, the panel declared most recently.
     * @param id a stable name for the solid, echoed back on every hit as [ThreeSurfaceHit.id]. Free,
     * and the thing a shared `onClick` closure switches on.
     * @param onClick called with a [ThreeSurfaceHit] naming the triangle, edge or vertex that was
     * clicked — the mesh counterpart of [afield.graphics.render.onClick] on an FLine.
     * @param hoverColor highlight while the pointer is over the solid, as an FLine's does.
     * @param pickable whether a raycast may hit this mesh at all. Implied by [onClick] and by
     * [hoverColor]; set it on its own to make a mesh **measurable without being clickable**, which is
     * what [inspect]'s pick-to-measure needs and is the whole point of the flag. Off by default because
     * a raycast against a 100k-triangle mesh is a brute-force triangle sweep and a figure that is only
     * a picture should not pay for one.
     * @param group which assembly group [inspect]'s explode moves this with, or `-1` to leave it put.
     * A drawable's group is one number for the whole drawable — unlike an FLine batch, which carries a
     * per-vertex `group` attribute — so the viewer moves it by its object transform rather than by
     * rewriting a buffer. Same offsets, a great deal less work per slider frame.
     * @param depthWrite whether the surface writes depth. Off by default for a translucent mesh
     * (`opacity < 1`). three.js sorts translucent geometry per object, never per triangle, so a
     * translucent shell that wrote depth would hide whatever happened to draw after it — the conduits
     * inside a see-through wall cut off, the far side of a merged shell blending in wrong. On for an
     * opaque mesh, which needs it to occlude itself.
     * @param explode where each vertex goes at a [shot]'s full explode, as an offset: 3 floats a vertex, in the
     * mesh's own units. Give every vertex of one part the same offset and the part moves as a piece — away
     * from the model's centre, say. `null` (the default) leaves the mesh put.
     * @param solidOpacity the opacity a [shot] draws this mesh at when its x-ray amount is `0`; at `1` it is
     * [opacity]. A see-through wall that starts solid is `opacity = .4, solidOpacity = 1.0`. `null` keeps
     * [opacity] throughout.
     * @param edges draw the mesh's outline over it: open boundaries and creases sharper than 1°, not the
     * diagonals that triangulate a flat face ([outlineEdges]). They are what keeps a solid, flat-shaded model
     * legible, and they move with [explode]. Unlike [wireframe], which draws every triangle edge.
     * @param edgeColor the outline's colour (its alpha is not used); `null` is a near-black.
     * @param material base colour, roughness, metalness and emission ([ThreeSurfaceMaterial]); `null` is the
     * viewer's usual plain white.
     * @param layer the part's place in the scene's layer tree, outermost first; the Parts list folds by it.
     * @param metadata free data for the part (strings, numbers, booleans, lists and maps), handed to viewer
     * tools with it — `ctx.parts()` in a tool, `FieldViewer.parts()` from a page.
     * @param hidden start hidden. Applied the first time the view sees this [id]; after that the reader's
     * choice is kept by id across every later redraw.
     * @param style colour, opacity and emphasis by part id, as [style] sets them. Needs an [id].
     * @param transform where the mesh is placed: 16 floats, a column-major 4×4 matrix (as three.js's
     * `Matrix4.fromArray` reads it), or `null` for where its positions are. A part that moves while its shape
     * stays the same is cheapest given as the **same** mesh each redraw with a new transform: nothing is prepared,
     * hashed afresh or fetched for it, and the viewer only moves its object. [translation] makes one.
     */
    fun mesh(
        mesh: TriMesh,
        label: String? = null,
        wireframe: Boolean = true,
        cullBackFaces: Boolean = true,
        flatShading: Boolean = false,
        opacity: Double = 1.0,
        panel: Int? = null,
        id: String = "",
        onClick: ((ThreeSurfaceHit) -> Unit)? = null,
        hoverColor: Vec4? = null,
        pickable: Boolean = false,
        group: Int = -1,
        unlit: Boolean = false,
        depthWrite: Boolean = opacity >= 1.0,
        explode: FloatArray? = null,
        solidOpacity: Double? = null,
        edges: Boolean = false,
        edgeColor: Vec4? = null,
        material: ThreeSurfaceMaterial? = null,
        layer: List<String> = emptyList(),
        metadata: Map<String, Any?> = emptyMap(),
        hidden: Boolean = false,
        style: ThreePartStyle? = null,
        transform: FloatArray? = null,
    ) {
        require(transform == null || (transform.size == 16 && transform.all { it.isFinite() })) {
            "transform must be 16 finite floats (a column-major 4x4 matrix)"
        }
        require(solidOpacity == null || (solidOpacity.isFinite() && solidOpacity in 0.0..1.0)) {
            "solidOpacity must be between 0 and 1, got $solidOpacity"
        }
        // Left out, the mesh goes into the panel declared most recently (the first, before any).
        @Suppress("NAME_SHADOWING") val panel = panel ?: (panels.size - 1).coerceAtLeast(0)
        val provenance = threeCallSite(sourceBox)
        drawables += mesh.toThreeDrawable(
            style = ThreeDrawStyle.surface(
                wireframe = wireframe,
                cullBackFaces = cullBackFaces,
                flatShading = flatShading,
                opacity = opacity.toFloat(),
                unlit = unlit,
            ).copy(depthWrite = depthWrite, solidOpacity = solidOpacity?.toFloat(), material = material),
            explode = explode,
            label = label,
            panel = panel,
            group = group,
            id = id,
            callbackId = onClick?.let { registerThreeSurfaceClickCallback(it) } ?: "",
            hoverColor = hoverColor?.let { floatArrayOf(it.x, it.y, it.z, it.w) },
            pickable = pickable,
        ).withIdentity(layer, metadata, hidden).placed(transform).copy(provenance = provenance)
        if (edges) drawables += mesh.toThreeEdgeDrawable(
            color = edgeColor?.let { floatArrayOf(it.x, it.y, it.z) } ?: floatArrayOf(.08f, .1f, .12f),
            panel = panel, group = group, id = id, explode = explode,
        ).withIdentity(layer, metadata, hidden).placed(transform).copy(provenance = provenance)
        if (style != null) style(id, style)
    }

    private fun ThreeDrawable.placed(transform: FloatArray?): ThreeDrawable =
        if (transform == null) this else copy(transform = transform.copyOf())

    /** A [mesh] `transform` that moves by ([x], [y], [z]) in the scene's units. */
    fun translation(x: Double, y: Double, z: Double = 0.0): FloatArray =
        floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, x.toFloat(), y.toFloat(), z.toFloat(), 1f)

    private fun ThreeDrawable.withIdentity(layer: List<String>, metadata: Map<String, Any?>, hidden: Boolean): ThreeDrawable {
        require(layer.all { it.isNotBlank() }) { "a layer path's names must not be blank, got $layer" }
        if (layer.isEmpty() && metadata.isEmpty() && !hidden) return this
        require(id.isNotBlank() || (metadata.isEmpty() && !hidden)) { "metadata and hidden need the part's id" }
        return copy(layer = layer.toList(), metadata = threeMetadataObject(metadata, "metadata of '$id'"), hidden = hidden)
    }

    /**
     * Style the part [id] in every panel: its colour, opacity and emphasis ([ThreePartStyle]). The viewer
     * draws it with a material of its own, so a box that only restyles parts sends no geometry. A panel's
     * own `styles` win in that panel.
     */
    fun style(id: String, style: ThreePartStyle) {
        require(id.isNotBlank()) { "a part style needs the part's id" }
        partStyles[id] = style
    }

    /**
     * Declare that the parts [parts] move together by [motion] ([afield.geometry.kinematics.RigidMotion]), for
     * the viewer to play on its timeline. Their geometry is drawn at the motion value [at] (a door modelled ajar
     * at 30° says `at = 30.0`); **At rest** shows them there. [track] carries a value per step of the motion — a
     * clearance gap — and the bands that tint the part by it. See [ThreeMotionTrack].
     */
    fun motion(
        vararg parts: String,
        motion: afield.geometry.kinematics.RigidMotion,
        at: Double = 0.0,
        track: ThreeMotionTrack? = null,
        label: String? = null,
    ) {
        require(parts.isNotEmpty() && parts.none { it.isBlank() }) { "a motion names the ids of the parts it moves" }
        require(at.isFinite()) { "a motion's drawn value must be finite" }
        val moving = motions.flatMap { it.parts }.toSet()
        parts.firstOrNull { it in moving }?.let { throw IllegalArgumentException("part '$it' already has a motion") }
        motions += ThreePartMotion(parts.toList(), motion.toThreeJson(), at, track, label)
        if (timeline == null) timeline = ThreeTimeline()
    }

    /**
     * How the motions play: one loop of [periodSeconds], in [shape] ([ThreeTimelineShape.SWING] opens, holds,
     * closes and holds). [autoplay] starts it when the view opens; [playLabel] is the play button's word.
     */
    fun timeline(
        periodSeconds: Double = 7.0,
        shape: ThreeTimelineShape = ThreeTimelineShape.SWING,
        autoplay: Boolean = false,
        playLabel: String = "Play",
    ) {
        timeline = ThreeTimeline(periodSeconds, shape, autoplay, playLabel)
    }

    /**
     * Scene-level free metadata for viewer tools (`ctx.metadata()`), as JSON: the inputs the picture was
     * made from, say, so a script can wait for the view of the pose it asked for.
     */
    fun metadata(key: String, value: Any?) {
        require(key.isNotBlank()) { "a metadata key must not be blank" }
        sceneMetadata[key] = value
    }

    /**
     * Install optional viewer tools from same-origin ES-module paths. Each module exports a
     * default factory returning a tool descriptor. Modules run with the viewer's privileges;
     * supply only trusted application code. A saved review never imports a module on its own.
     *
     * A path under `/extension-web/` names a file in a registered web folder (`src/personal/web`,
     * an extension root's `web/`, `AFIELD_WEB_DIRS`; see [afield.app.server.ExtensionWeb]) and gets
     * `?v=<hash of its contents>` appended here, so an edited tool loads on the next redraw.
     */
    fun tools(vararg modules: String) {
        require(modules.all { it.startsWith("/") && !it.startsWith("//") && '\\' !in it }) {
            "Viewer tools need absolute same-origin paths"
        }
        toolModules += modules.map(ExtensionWeb::versioned).distinct().filterNot { it in toolModules }
    }

    /** Add FLines. They keep every behaviour they have in [Box.threeLines] — picking, hover, fills. */
    fun lines(lines: Collection<FLine>) {
        threeCallSite(sourceBox)?.let { at -> lines.forEach { lineProvenance[it] = at } }
        flines += lines
    }

    /** Vararg convenience for [lines]. */
    fun lines(vararg lines: FLine) {
        threeCallSite(sourceBox)?.let { at -> lines.forEach { lineProvenance[it] = at } }
        flines += lines
    }

    /**
     * Add FLines as one named part: an entry in the Parts list that hides, selects and takes a [style]
     * as a [mesh] does, and folds under [layer].
     *
     * The strokes keep their colours, and fills and node points are drawn as in the unnamed [lines].
     * Clicking and hovering are not carried: an FLine with an `onClick` or a `hoverColor` is refused
     * here, so put it in an unnamed [lines] call instead. Several calls may share one [id]; they are
     * then one part.
     *
     * @param id the part's name in the Parts list, in [style] and in viewer tools' `parts()`.
     * @param label what the Parts list shows instead of [id].
     * @param layer the part's place in the scene's layer tree, outermost first.
     * @param panel which viewport draws it; `-1` for all of them. Left out, the panel declared most recently.
     * @param metadata free data for the part, handed to viewer tools with it.
     * @param hidden start hidden. Applied the first time the view sees this [id].
     * @param style colour, opacity and emphasis for the part, as [style] sets them. A colour replaces
     * the strokes' own.
     *
     * Each line comes apart under [inspect]'s explode with its own
     * [explodeGroup][afield.graphics.render.explodeGroup], so one part can hold marks on many pieces
     * of an assembly and each mark travels with its piece.
     */
    fun lines(
        lines: Collection<FLine>,
        id: String,
        label: String? = null,
        layer: List<String> = emptyList(),
        panel: Int? = null,
        metadata: Map<String, Any?> = emptyMap(),
        hidden: Boolean = false,
        style: ThreePartStyle? = null,
    ) {
        require(id.isNotBlank()) { "a named group of lines needs a non-blank id" }
        lines.firstOrNull { it.onClick != null || it.hoverColor != null }?.let {
            throw IllegalArgumentException(
                "lines(id = \"$id\") cannot carry onClick or hoverColor on an FLine; add that line with lines(...) without an id",
            )
        }
        if (lines.isEmpty()) return
        @Suppress("NAME_SHADOWING") val panel = panel ?: (panels.size - 1).coerceAtLeast(0)
        val provenance = threeCallSite(sourceBox)
        // A drawable moves as one piece, so the part is one set of drawables per explode group, all
        // under the same id. The names become indices in `payload`, once `inspect` has named the groups.
        for ((groupName, members) in lines.groupBy { it.explodeGroup }) {
            val sampled = buildThreeGeometryPayload("", members, samplesPerCubic, autoFrame = false, editable = false)
            fun add(geometry: ThreeGeometryData?, drawStyle: ThreeDrawStyle) {
                if (geometry == null) return
                if (groupName != null) drawableExplodeGroups[drawables.size] = groupName
                drawables += ThreeDrawable(geometry, drawStyle, label = label, panel = panel, id = id)
                    .withIdentity(layer, metadata, hidden).copy(provenance = provenance)
            }
            add(sampled.fills, ThreeDrawStyle.flineFills)
            add(sampled.lines, ThreeDrawStyle.lines)
            add(sampled.points, ThreeDrawStyle.points)
            namedLineSegments += sampled.meta?.lineSegments ?: 0
            namedLinePoints += sampled.meta?.points ?: 0
        }
        if (style != null) style(id, style)
    }

    /** The [explodeGroup][afield.graphics.render.explodeGroup] of each named-lines drawable that has one, by its index in [drawables]. */
    private val drawableExplodeGroups = HashMap<Int, String>()

    /** What the named [lines] groups add to the HUD's line and point counts; their triangles are counted with every drawable's. */
    private var namedLineSegments = 0
    private var namedLinePoints = 0

    /** Where the camera starts. Setting it turns auto-framing off — you picked an angle, keep it. */
    fun camera(
        yaw: Double = 28.0,
        pitch: Double = 18.0,
        distance: Double = 2.7,
        fieldOfView: Double = 40.0,
        padding: Double = 1.06,
        upAxis: ThreeUpAxis = ThreeUpAxis.Y,
        follow: Boolean = false,
    ) {
        camera = ThreeCameraSpec(yaw, pitch, distance, fieldOfView, padding, upAxis, follow)
        autoFrame = false
    }

    /**
     * Fit the camera to the box from [min] to [max] instead of to what is drawn.
     *
     * The viewer frames its first view on the meshes in the scene. A figure whose content grows or
     * moves with a slider (a lamp that gets bigger, a dome of lights that fills in) would otherwise be
     * framed on whatever its first frame happened to hold. The camera frames exactly this box, even
     * where geometry reaches beyond it (a small camera on a large floor can be the subject); an
     * invisible box of that size is also added, which draws no pixels, writes no depth and cannot be
     * picked. With [panel], the box joins that panel's geometry instead.
     */
    fun fitTo(min: Vec3, max: Vec3, panel: Int? = null) {
        require(min.x <= max.x && min.y <= max.y && min.z <= max.z) { "fitTo needs min <= max on every axis, got $min and $max" }
        if (panel == null) fitBox = ThreeBounds(floatArrayOf(min.x, min.y, min.z), floatArrayOf(max.x, max.y, max.z))
        val box = boxMesh(max.x - min.x, max.y - min.y, max.z - min.z)
            .translated((min.x + max.x) / 2, (min.y + max.y) / 2, (min.z + max.z) / 2)
        mesh(box, wireframe = false, opacity = 0.0, panel = panel, id = "fitTo")
    }

    /** The camera as a [MeshView] already describes it — the migration path for existing figures. */
    fun camera(view: MeshView, padding: Double = 1.06) {
        camera = view.toThreeCameraSpec(padding)
        autoFrame = false
    }

    /** Ease along a world point. Half the remaining distance is covered in [halfLifeSeconds].
     * Changing [epoch] translates immediately across a reset; orbit, pan and zoom remain yours.
     * [horizontalOnly] ignores travel along the camera's up axis, keeping jumps from bobbing the view.
     */
    fun followCamera(point: afield.math.linalg.Vec3, halfLifeSeconds: Double = .4,
        epoch: String = "default", horizontalOnly: Boolean = true) {
        cameraFollow = ThreeCameraFollowSpec(listOf(point.x.toDouble(), point.y.toDouble(), point.z.toDouble()),
            halfLifeSeconds, epoch, horizontalOnly)
    }

    /**
     * Light the scene like a studio: ACES tone mapping, a shadow-casting key light with a hemisphere
     * fill and a cool rim, ambient occlusion, and a dark ground plane (with a faint grid) that catches
     * the shadows.
     *
     * For a model looked at as an object — the look of [afield.geometry.mesh.GeometryBuilder]'s scenes —
     * rather than a technical figure, so it is off unless asked for. The reference grid and axis tripod
     * ([helpers]) are left off under it; the studio grid lies on the ground instead.
     *
     * ```kotlin
     * three { mesh(vase, wireframe = false); studio(groundY = -1.25); background("#060807") }
     * ```
     *
     * @param groundY the height of the ground; `null` puts it a little below the scene's lowest point.
     * The toolbar's **Realism** button ([controls] `(realism = true)`) turns the same look on and off in
     * the view; a view that calls `studio` starts with it on.
     *
     * @param ambientOcclusion darken creases and contact points (ground-truth ambient occlusion, three.js's
     * `GTAOPass`). Drawn in a single view; a contact sheet ([columns]) and X-ray draw without it.
     *
     * @param pathTrace start with the toolbar's **Path trace** pressed (and shown, so it can be turned off):
     * the scene path traced with light that bounces between surfaces, denoised where the browser has
     * WebGPU. The reader's own press wins across runs, as for Realism. Single views only, and a published
     * page draws the raster studio instead.
     *
     * @param autoExposure let the path tracer set its own exposure from the traced image, so the
     * brightest faces sit just below white; `false` traces at [exposure] as given. It does not affect the
     * raster studio.
     */
    fun studio(
        ground: Boolean = true,
        grid: Boolean = true,
        groundY: Double? = null,
        groundColor: String = "#08090a",
        shadows: Boolean = true,
        exposure: Double = 1.0,
        ambientOcclusion: Boolean = true,
        pathTrace: Boolean = false,
        autoExposure: Boolean = true,
    ) {
        require(exposure.isFinite() && exposure > 0) { "exposure must be positive, got $exposure" }
        studio = ThreeStudioSpec(ground, grid, groundY, groundColor, shadows, exposure, ambientOcclusion, pathTrace, autoExposure)
        if (helpersExplicit == null) helpersExplicit = false
    }

    /**
     * Pin a piece of text to [at]: it follows the point as the view turns, and is page text over the
     * canvas rather than a texture, so it stays sharp. It is kept inside the view, sliding along an
     * edge rather than leaving by it, and is hidden behind the camera.
     *
     * ```kotlin
     * three {
     *     mesh(ball, wireframe = false)
     *     label(vec(0, 1.2, 0), "north pole", style = "chip")
     *     label(vec(1.2, 0, 0), style = "diamond", color = "#50fa7b", title = "closest")
     * }
     * ```
     *
     * Labels are drawn in a single view; a contact sheet ([panel], [columns]) does not show them.
     *
     * @param style `"chip"` (a boxed name), `"tag"` (small dim text) or `"diamond"` (a coloured marker).
     * @param color the text colour, or a diamond's fill, as a CSS colour.
     * @param group the explode group to travel with, the same number as [mesh]'s `group`: the label
     *   stays on its part as the explode slider pulls the parts apart. `-1`, the default, stays put.
     */
    fun label(
        at: Vec3,
        text: String = "",
        style: String = "tag",
        color: String? = null,
        background: String? = null,
        border: String? = null,
        title: String? = null,
        group: Int = -1,
    ) {
        require(style in LABEL_STYLES) { "label style must be one of $LABEL_STYLES, got \"$style\"" }
        labels += ThreeLabel(listOf(at.x.toDouble(), at.y.toDouble(), at.z.toDouble()), text, style, color, background, border, title, group)
    }

    /**
     * A marker the person can drag, in this view and in the visionOS viewer of it. [onDrag] hears the
     * press (`START`), each move (`MOVE`, newest winning, so a slow callback never falls behind) and the
     * release (`END`), with the position the handle has been put at.
     *
     * The viewer moves the marker itself while it is held; the box usually answers by drawing the scene
     * again with the handle, and whatever depends on it, where it was put:
     *
     * ```kotlin
     * var tip = vec(0, 40, 0)
     * fun draw() { three {
     *     mesh(boxMesh(120, 20, 60), id = "base")
     *     lines(listOf(FLine().moveTo(0, 10, 0).lineTo(tip.x, tip.y, tip.z)))
     *     handle("tip", at = tip, label = "tip") { drag -> tip = drag.position; draw() }
     * } }
     * draw()
     * ```
     *
     * @param id names the handle within the view; it must be unique.
     * @param axis when set, the handle moves only along this direction through [at].
     * @param normal when set (and [axis] is not), the handle moves only in the plane through [at] with this
     *   normal. With neither, it moves freely: on the plane facing the camera in the browser, anywhere in 3D
     *   in the visionOS viewer.
     * @param color the marker's colour as a CSS colour.
     */
    fun handle(
        id: String,
        at: Vec3,
        label: String? = null,
        color: String? = null,
        axis: Vec3? = null,
        normal: Vec3? = null,
        onDrag: (ThreeHandleDrag) -> Unit,
    ) {
        require(id.isNotBlank()) { "a handle needs an id" }
        require(id !in handles) { "two handles in this scene are called '$id'" }
        fun list(v: Vec3) = listOf(v.x.toDouble(), v.y.toDouble(), v.z.toDouble())
        require(list(at).all { it.isFinite() }) { "handle '$id' is at a non-finite position" }
        handles[id] = ThreeHandleBinding(
            ThreeHandle(id, list(at), label, color, axis?.let(::list), normal?.let(::list)), onDrag)
    }

    /**
     * Fix an HTML block to a corner of the view — a legend, a table, a key. It does not move with the
     * camera and does not take the pointer, so the view still orbits underneath it. The HTML is
     * inserted as written, as `display(...)` output is.
     *
     * @param corner `"top-right"`, `"top-left"`, `"bottom-right"` or `"bottom-left"`.
     */
    fun overlay(html: String, corner: String = "top-right") {
        require(corner in OVERLAY_CORNERS) { "overlay corner must be one of $OVERLAY_CORNERS, got \"$corner\"" }
        overlays += ThreeOverlay(html, corner)
    }

    /**
     * A legend in a corner of the view, written as markdown — the usual way to put a key, a few
     * readings or a warning over a scene. It is drawn on a dark panel in the viewer's own font, so
     * there is no styling to write: headings, lists, tables, `code` and the [FieldMarkdown] roles
     * (`{accent:…}`, `{muted:…}`, `{ok:…}`, `{warn:…}`, `{bad:…}`) all read correctly over geometry.
     * The text is dedented for you. Reach for [overlay] only when you need HTML markdown cannot say.
     *
     * ```kotlin
     * three {
     *     mesh(solid)
     *     markdown("""
     *         **SUB-VOLUMES**
     *
     *         - ${'$'}{parts.size} regions · exact positions at explode 0
     *         - colour = origin: {accent:A} · B · C · D
     *
     *         ${'$'}{warnings.joinToString("\n") { "{bad:${'$'}it}  " }}
     *     """, corner = "bottom-left")
     * }
     * ```
     *
     * @param corner `"top-right"`, `"top-left"`, `"bottom-right"` or `"bottom-left"`.
     */
    fun markdown(text: String, corner: String = "top-right") {
        require(corner in OVERLAY_CORNERS) { "overlay corner must be one of $OVERLAY_CORNERS, got \"$corner\"" }
        overlays += ThreeOverlay(afield.ui.output.FieldMarkdown.render(text), corner, panel = true)
    }

    /**
     * Grey the scene and its labels out: the picture is older than what it shows, and a newer one is
     * on its way. Corner [overlay]s and the [note] stay as they are.
     */
    fun dimmed(on: Boolean = true) {
        dimmed = on
    }

    /** A short line of text in the bottom-left corner of the view: what state the picture is in. */
    fun note(text: String) {
        note = text
    }

    /**
     * Show or hide the viewer's own controls and the triangle count. Off for a view that is a picture
     * to look at, whose corners are its own ([overlay], [note]): the controls stay hidden even when
     * **E** is pressed. Orbiting, zooming and the [turntable] work either way.
     *
     * Which controls a view shows is [controls]; this is the switch over all of them.
     */
    fun hud(on: Boolean) {
        hud = on
    }

    /**
     * Put some of the viewer's own controls on the toolbar. None are there unless asked for; pressing
     * **E** in the view shows them all for the moment. See [ThreeControls] for what each one does.
     * Not [tools], which installs tools of your own.
     *
     * ```kotlin
     * three {
     *     mesh(part)
     *     controls(xray = true, export = true)
     * }
     * ```
     */
    fun controls(
        xray: Boolean = false,
        export: Boolean = false,
        linkCamera: Boolean = false,
        review: Boolean = false,
        parts: Boolean = false,
        light: Boolean = false,
        realism: Boolean = false,
        pathTrace: Boolean = false,
    ) {
        controls = ThreeControls(xray, export, linkCamera, review, parts, light, realism, pathTrace)
    }

    /** Put the controls in [controls] on the toolbar; `controls(ThreeControls.ALL)` for every one. */
    fun controls(controls: ThreeControls) {
        this.controls = controls
    }

    /** Scene background as a CSS colour. */
    fun background(css: String) {
        background = css
    }

    /**
     * Open the view with **Link camera** already on, so it orbits, pans and zooms with the other
     * linked views of [group] in this document — one box per view, or several channels of one box.
     *
     * The view adopts the camera of a view that was linked first. The button still unlinks it, and
     * re-running the box does not undo that: the viewer acts on the request only when it changes.
     * Only the camera is shared, exactly as with the button. A contact sheet keeps its own cameras,
     * so a scene with more than one [panel] cannot link.
     *
     * @param group views link only within their group. `"default"` is the group the button joins,
     * so a view linked here moves with one somebody linked by hand.
     */
    fun linkCamera(group: String = "default") {
        require(group.isNotBlank() && group.length <= 64) {
            "linkCamera needs a group name of 1 to 64 characters, got \"$group\""
        }
        cameraLink = ThreeCameraLinkSpec(group)
    }

    /**
     * Turn the view slowly about its up axis, for a page that is looked at rather than used.
     *
     * On a contact sheet ([columns] and [panel]) every panel turns together, each about the centre
     * of its own bounds, exactly as an orbit drag turns them. Each panel is framed once for the
     * whole turn and afterwards only rotated, so a large sheet does not refit every panel's camera
     * on every frame.
     *
     * The turn **pauses** for any press, wheel or key in the view, for the whole of a drag, and while
     * a person moves a view linked to this one ([linkCamera]). It **resumes** [resumeAfterSeconds]
     * after the last of those, from wherever the camera was left. It turns only while the page is
     * visible and the view is on screen, and the viewer draws frames only while it turns. A [camera]
     * (or a panel's camera) is fitted to the geometry at every angle of the turn, so nothing swings
     * out of the frame; the view sits a little further back than the same camera standing still.
     *
     * Linked views turn as one. A single view drives — of the linked views that asked for a turn,
     * the one whose view id sorts first — and the link carries its camera to the rest, so its rate is
     * the one you see. If the driver pauses, goes off screen or closes, another view that asked takes
     * over after a second of silence. A linked view that did not ask still follows.
     *
     * Not [threeTurntable], which lays fixed angles out side by side.
     *
     * @param degreesPerSecond positive turns the model counter-clockwise seen from above.
     * @param resumeAfterSeconds the pause after the last interaction; `0` resumes on release.
     */
    fun turntable(degreesPerSecond: Double = 6.0, resumeAfterSeconds: Double = 2.0) {
        require(degreesPerSecond.isFinite() && degreesPerSecond != 0.0 && abs(degreesPerSecond) <= 720.0) {
            "turntable needs a non-zero rate of at most 720 degrees per second, got $degreesPerSecond"
        }
        require(resumeAfterSeconds.isFinite() && resumeAfterSeconds >= 0.0) {
            "turntable needs a finite, non-negative resumeAfterSeconds, got $resumeAfterSeconds"
        }
        turntable = ThreeTurntableSpec(degreesPerSecond, resumeAfterSeconds)
    }

    /**
     * Play a looping presentation move: the camera dollies in and out while the model explodes and its
     * surfaces go see-through, on one clock for every panel of the view.
     *
     * Each [ThreeShotKey] says where in the loop it is and what the view looks like there: the camera's
     * distance as a multiple of where it would otherwise stand, how far the model is exploded (a multiple of
     * each mesh's `explode` offsets), and how far it is x-rayed (each mesh with a `solidOpacity` goes from
     * that at `0` to its `opacity` at `1`). Between keys every value eases. The default is
     * [ThreeShotSpec.MONEY_SHOT]: close and solid, pulling back as the walls go see-through, exploding at
     * the widest, then gathering back in. With [turntable] the model also turns throughout.
     *
     * The clock is the wall clock, so separate views of one document keep in step without being linked.
     * Like the turntable it **holds** for any press, wheel, key or drag in the view and resumes
     * [resumeAfterSeconds] later from where it stopped, and it draws frames only while the view is on screen.
     *
     * @param periodSeconds one loop, from 2 seconds to an hour.
     * @param keys the loop: at least two keys, the first at `0`, the last at `1`, in increasing order.
     */
    fun shot(periodSeconds: Double = 24.0, keys: List<ThreeShotKey> = ThreeShotSpec.MONEY_SHOT, resumeAfterSeconds: Double = 2.0) {
        require(periodSeconds.isFinite() && periodSeconds in 2.0..3600.0) { "shot needs a period of 2 to 3600 seconds, got $periodSeconds" }
        require(resumeAfterSeconds.isFinite() && resumeAfterSeconds >= 0.0) { "shot needs a finite, non-negative resumeAfterSeconds, got $resumeAfterSeconds" }
        require(keys.size >= 2 && keys.first().at == 0.0 && keys.last().at == 1.0) { "a shot's keys run from at = 0 to at = 1, got ${keys.map { it.at }}" }
        require(keys.zipWithNext().all { (a, b) -> b.at > a.at }) { "a shot's keys must be in increasing order of at, got ${keys.map { it.at }}" }
        for (k in keys) {
            require(k.distance.isFinite() && k.distance > 0.0 && k.distance <= 20.0) { "a shot key's distance is a multiple between 0 and 20, got ${k.distance}" }
            require(k.explode.isFinite() && k.explode in 0.0..10.0) { "a shot key's explode is between 0 and 10, got ${k.explode}" }
            require(k.xray.isFinite() && k.xray in 0.0..1.0) { "a shot key's xray is between 0 and 1, got ${k.xray}" }
        }
        shot = ThreeShotSpec(periodSeconds, keys.toList(), resumeAfterSeconds)
    }

    /**
     * A titled viewport. Call it once per panel, in order; [columns] lays them out. A [mesh] that
     * names no `panel` goes into the panel declared most recently.
     */
    fun panel(
        title: String? = null,
        caption: String? = null,
        facts: String? = null,
        camera: ThreeCameraSpec? = null,
        bounds: ThreeBounds? = null,
        fitBounds: Boolean = false,
        styles: Map<String, ThreePartStyle> = emptyMap(),
    ) {
        require(styles.keys.none { it.isBlank() }) { "a panel's part styles are keyed by part id" }
        panels += ThreePanel(
            camera = camera, title = title, caption = caption, facts = facts, bounds = bounds, fitBounds = fitBounds,
            partStyles = styles.toMap(),
        )
    }

    /** Panels per row. */
    fun columns(n: Int) {
        require(n >= 1) { "columns must be at least 1, got $n" }
        columns = n
    }

    /** A single title over a one-panel scene. */
    fun title(text: String) {
        if (panels.isEmpty()) panels += ThreePanel(title = text)
        else panels[0] = panels[0].copy(title = text)
    }

    /** A single caption under a one-panel scene. */
    fun caption(text: String) {
        if (panels.isEmpty()) panels += ThreePanel(caption = text)
        else panels[0] = panels[0].copy(caption = text)
    }

    /**
     * Turn the measure / section / explode toolbar on for this scene.
     *
     * The inspector landed on 2026-08-11 as [Box.threeInspect], which takes a `Collection<FLine>` and
     * builds the payload itself. There was no way to ask for it here, so the one scene type that has
     * both a solid and its annotations — the reason [Box.three] exists — was the one scene type that
     * could not be measured. This is that hole, closed.
     *
     * Pair it with `mesh(…, pickable = true)`: the toolbar is what draws the dimension, and the flag is
     * what lets the ray find the solid. Neither is much use without the other.
     *
     * @param partPaths Parts-menu folder paths keyed by mesh ID, group name, or review feature ID.
     * For example, `mapOf("wheel" to listOf("Vehicle", "Running gear"))`. These are display labels;
     * geometry IDs and saved annotation references stay unchanged.
     * @param units appended to every dimension: `"mm"`.
     * @param measurements dimensions the figure carries from the moment it is drawn, as distinct from
     * the ones a reader picks.
     */
    fun inspect(
        units: String = "",
        decimals: Int = 2,
        explode: ThreeExplode = ThreeExplode(),
        section: ThreeSection = ThreeSection(),
        measurements: List<ThreeMeasurement> = emptyList(),
        pickToMeasure: Boolean = true,
        groups: List<String> = emptyList(),
        artifactDigest: String? = null,
        renderOrigin: DoubleArray = doubleArrayOf(0.0, 0.0, 0.0),
        renderUpAxis: ThreeUpAxis = ThreeUpAxis.Y,
        assembly: List<ThreeAssemblyMotion> = emptyList(),
        review: ThreeReviewState? = null,
        partPaths: Map<String, List<String>> = emptyMap(),
    ) {
        inspector = ThreeInspector(
            enabled = true,
            groups = groups,
            explode = explode,
            section = section,
            measurements = measurements,
            units = units,
            decimals = decimals,
            pickToMeasure = pickToMeasure,
            artifactDigest = artifactDigest, renderOrigin = renderOrigin, renderUpAxis = renderUpAxis, assembly = assembly, review = review, partPaths = partPaths,
        )
    }

    /** Build the payload. Internal: [Box.three] is the only caller. */
    internal fun payload(uid: String, frameWidth: Int? = null, frameHeight: Int? = null): ThreeGeometryPayload {
        // The FLine half is delegated wholesale to the existing builder rather than reimplemented, so
        // `three { lines(…) }` and `threeLines(…)` cannot disagree about what an FLine looks like —
        // including its interactive objects, its topology strings and its click callbacks.
        // Lines name their explode group (FLine.explodeGroup); meshes number theirs. Both index the
        // inspector's `groups`, and a name it does not list is added at the end as a group of its own.
        val groupNames = inspector?.groups?.toMutableList()
        fun groupIndex(name: String?): Int {
            if (name == null || groupNames == null) return -1
            val at = groupNames.indexOf(name)
            if (at >= 0) return at
            groupNames += name
            return groupNames.size - 1
        }
        val lineGroups = if (groupNames != null && flines.any { it.explodeGroup != null }) flines.map { groupIndex(it.explodeGroup) } else null
        val base = if (flines.isNotEmpty()) {
            buildThreeGeometryPayload(uid, flines, samplesPerCubic, autoFrame, editable = false, groupIndices = lineGroups)
        } else null
        val placedDrawables = if (groupNames == null || drawableExplodeGroups.isEmpty()) drawables.toList()
        else drawables.mapIndexed { index, d -> drawableExplodeGroups[index]?.let { d.copy(group = groupIndex(it)) } ?: d }

        val tracker = BoundsTracker()
        base?.bounds?.let { tracker.include(it) }
        drawables.forEach { tracker.include(it) }

        // The HUD's counts are the whole scene's, so the drawables' triangles are added to whatever
        // the FLine half contributed rather than replacing it.
        val drawableTriangles = drawables.sumOf { (it.geometry.index?.array?.size ?: 0) / 3 }
        require(cameraFollow == null || panels.size <= 1) { "Camera follow requires a single view" }
        val ids = drawables.mapTo(HashSet()) { it.id }
        (partStyles.keys + panels.flatMap { it.partStyles.keys }).firstOrNull { it !in ids }?.let {
            throw IllegalArgumentException("a part style names '$it', which no mesh in this scene has as its id")
        }
        motions.flatMap { it.parts }.firstOrNull { it !in ids }?.let {
            throw IllegalArgumentException("a motion moves '$it', which no mesh in this scene has as its id")
        }
        require(cameraLink == null || panels.size <= 1) {
            "linkCamera() needs a single-view scene; a contact sheet of ${panels.size} panels keeps its own cameras"
        }

        return ThreeGeometryPayload(
            uid = uid,
            lines = base?.lines,
            fills = base?.fills,
            points = base?.points,
            interactive = base?.interactive?.map { o ->
                flines.getOrNull(o.lineIndex)?.let(lineProvenance::get)?.let { o.copy(provenance = it) } ?: o
            } ?: emptyList(),
            bounds = fitBox ?: tracker.toBounds(),
            fitBounds = fitBox != null,
            meta = ThreeMeta(
                lineSegments = (base?.meta?.lineSegments ?: 0) + namedLineSegments,
                triangles = (base?.meta?.triangles ?: 0) + drawableTriangles,
                points = (base?.meta?.points ?: 0) + namedLinePoints,
            ),
            autoFrame = autoFrame,
            drawables = placedDrawables,
            toolModules = toolModules.toList(),
            panels = panels.toList(),
            columns = columns,
            background = background,
            camera = camera,
            helpers = helpersEnabled(),
            frameWidth = frameWidth,
            frameHeight = frameHeight,
            inspector = if (groupNames != null && groupNames.size != inspector?.groups?.size) inspector?.copy(groups = groupNames.toList()) else inspector,
            cameraLink = cameraLink,
            cameraFollow = cameraFollow,
            turntable = turntable,
            shot = shot,
            studio = studio,
            labels = labels.toList(),
            handles = handles.values.map { it.handle },
            overlays = overlays.toList(),
            dimmed = dimmed,
            note = note,
            hud = hud,
            controls = controls,
            partStyles = partStyles.toMap(),
            metadata = threeMetadataObject(sceneMetadata, "scene metadata"),
            motions = motions.toList(),
            timeline = if (motions.isEmpty()) null else timeline,
        )
    }

    private companion object {
        val LABEL_STYLES = setOf("chip", "tag", "diamond")
        val OVERLAY_CORNERS = setOf("top-right", "top-left", "bottom-right", "bottom-left")
    }
}

/** Grow a [BoundsTracker] by an existing bounds block. */
internal fun BoundsTracker.include(b: ThreeBounds) {
    include(b.min[0], b.min[1], b.min[2])
    include(b.max[0], b.max[1], b.max[2])
}

/** Grow a [BoundsTracker] by every position in a drawable, honouring its transform if it has one. */
internal fun BoundsTracker.include(d: ThreeDrawable) {
    val p = d.geometry.attributes["position"]?.array ?: return
    val m = d.transform
    var i = 0
    while (i + 2 < p.size) {
        val x = p[i]; val y = p[i + 1]; val z = p[i + 2]
        if (m == null) {
            include(x, y, z)
        } else {
            // Column-major, as three.js Matrix4.fromArray reads it.
            include(
                m[0] * x + m[4] * y + m[8] * z + m[12],
                m[1] * x + m[5] * y + m[9] * z + m[13],
                m[2] * x + m[6] * y + m[10] * z + m[14],
            )
        }
        i += 3
    }
}

/**
 * [MeshView]'s four camera numbers, which [ThreeCameraSpec] mirrors one for one, plus the
 * viewer's own [ThreeCameraSpec.padding], which [MeshView] has no use for.
 */
fun MeshView.toThreeCameraSpec(padding: Double = 1.06): ThreeCameraSpec =
    ThreeCameraSpec(yawDegrees, pitchDegrees, distance, fieldOfViewDegrees, padding)

/**
 * One cell of a [threeGrid]: a mesh, its heading, and whatever you want written under it.
 *
 * The `vararg Pair<String, TriMesh>` overload covers the common case; this one exists because a
 * gallery usually has something specific to say about each panel — `polytope_examples.md` writes the
 * vertex/edge/face counts and the face-type histogram — and [TriMesh.threeFacts]'s generic sentence
 * is not it.
 */
data class ThreeMeshPanel(
    val label: String,
    val mesh: TriMesh,
    /** Written under the panel in monospace. Plain text: it is set as `textContent`, not as HTML. */
    val facts: String? = null,
    val caption: String? = null,
)

/** This mesh's bounds in the payload's terms. */
fun TriMesh.toThreeBounds(): ThreeBounds {
    val b = boundsArray()
    return ThreeBounds(
        min = floatArrayOf(b[0].toFloat(), b[1].toFloat(), b[2].toFloat()),
        max = floatArrayOf(b[3].toFloat(), b[4].toFloat(), b[5].toFloat()),
    )
}

/**
 * The fact line under a rendered mesh — the same sentence [afield.geometry.mesh.toFigureHtml] computes.
 *
 * Shared rather than reimplemented so the two renderers cannot report a different genus for the same
 * mesh, which would be a uniquely annoying bug to chase.
 */
fun TriMesh.threeFacts(): String {
    val b = boundsArray()
    val topo = surfaceTopology()
    return buildString {
        append(
            "%d verts · %d tris · extent %.3f × %.3f × %.3f".format(
                vertexCount, triangleCount, b[3] - b[0], b[4] - b[1], b[5] - b[2],
            )
        )
        append(" · χ=${topo.eulerCharacteristic}")
        topo.genus?.let { append(" genus $it") }
        if (topo.isWatertight) append(" · watertight, volume %.4f".format(signedVolume()))
        else append(" · open (${topo.boundaryLoops.size} boundary loop(s))")
    }
}

/**
 * Display a Three.js viewer built from [block], and stream geometry updates to it.
 *
 * Returns the live [ThreeGeometryViewState], so the scene stays drivable after it is on screen — the
 * same contract [Box.threeLines] has.
 *
 * @param channel output channel name (disclosure panel).
 * @param name viewer name, used to build a stable id within this [Box].
 * @param height iframe height in pixels.
 * @param samplesPerCubic sampling density for any FLine cubics in the scene.
 */
fun Box.three(
    channel: String = "main",
    name: String = "three",
    height: Int = 430,
    samplesPerCubic: Int = 48,
    width: Int? = null,
    block: ThreeSceneBuilder.() -> Unit,
): ThreeGeometryViewState {
    val builder = ThreeSceneBuilder(samplesPerCubic).also { it.sourceBox = this }.apply(block)
    val uid = threeViewerUid(this, name)
    // The size must be in **pixels on the iframe itself**, and that is not decoration.
    //
    // `field.css:491` says `.disclosure-content iframe { width: 100% !important; height: 100% !important }`,
    // which reads as though the inline size is ignored. It is not: `outputareas2.js`'s
    // `iframeIntrinsicSize` *measures* the output panel from `iframe.style.width` / `.style.height`
    // and sizes the disclosure to the result — and only then does the CSS stretch the iframe to fill
    // the panel it just caused. The inline size sets the panel; the panel sets the iframe.
    //
    // `parsePixels` is `parseFloat`, so `parsePixels("100%")` is **100**, not 0. The `width: 100%`
    // that `threeLines` has always written therefore reports an intrinsic width of one hundred
    // pixels -- positive, and meaningless -- which loses the panel's final `Math.max` to
    // `headerWidth`'s `CLOSED_W` floor, so the panel keeps its current size. The outcome is the one
    // this comment always described; the mechanism is not "measures as no intrinsic width", and the
    // difference matters because 100 > 0 also means the bounding-rect fallback never runs. That is
    // right for an FLine viewer, which wants to fill its column, and wrong for a migrated mesh figure:
    // it silently collapsed 1520- and 2040-pixel-wide galleries to a uniform 1136 and lost a third of
    // every picture. A [width] in pixels is how a figure keeps the size its author drew it at.
    val sizing = if (width != null && width > 0) "width:${width}px" else "width:100%"
    display(
        channel,
        "<iframe src='${threeViewerIframeSource(uid)}' " +
            "style='border:none;padding:0;margin:0;$sizing;height:${height}px'>"
    )
    val view = threeViewFor(uid)
    view.bindSource(this, "${this.id}_$name")
    describeThreeView(channel, uid)
    registerThreeHandles(uid, builder.handles.toMap())
    view.update(builder.payload(uid, frameWidth = width, frameHeight = height))
    return view
}

/**
 * One mesh, drawn on its own.
 *
 * @param height Frame height in pixels. Defaults to the [MeshView]'s own — that number is the
 * author's statement about how tall the figure should be, and honouring it is what keeps a migrated
 * docs figure the size it was. The frame will usually be *wider* than the [MeshView] asked for,
 * since a box output is as wide as its column, but the camera frames vertically so the mesh occupies
 * the same fraction of the height either way.
 */
fun Box.three(
    subject: TriMesh,
    channel: String = "main",
    name: String = "three",
    view: MeshView = MeshView(),
    height: Int = view.height,
    title: String? = null,
    caption: String? = null,
    facts: Boolean = true,
    padding: Double = 1.06,
): ThreeGeometryViewState = three(
    channel = channel,
    name = name,
    height = height,
    width = view.width,
) {
    mesh(subject, wireframe = view.wireframe, cullBackFaces = view.cullBackFaces)
    camera(view, padding)
    panel(title = title, caption = caption, facts = if (facts) subject.threeFacts() else null)
}

/** FLines, drawn on their own — [Box.threeLines] by another name, for a caller already using [three]. */
fun Box.three(
    lines: Collection<FLine>,
    channel: String = "main",
    name: String = "three",
    height: Int = 430,
    samplesPerCubic: Int = 48,
    controls: ThreeControls = ThreeControls(),
): ThreeGeometryViewState = three(channel, name, height, samplesPerCubic) { lines(lines); this.controls(controls) }

/**
 * One mesh from several angles, in one WebGL context.
 *
 * Every panel frames the *same* bounds, so the shape does not appear to breathe as it turns, and the
 * geometry is uploaded once (`panel = -1`) rather than per view.
 */
fun Box.threeTurntable(
    mesh: TriMesh,
    channel: String = "main",
    name: String = "turntable",
    height: Int = 260,
    views: List<MeshView> = MeshView.turntable(4),
    columns: Int = views.size,
    title: String? = null,
    wireframe: Boolean = true,
): ThreeGeometryViewState {
    require(views.isNotEmpty()) { "threeTurntable needs at least one view" }
    val shared = mesh.toThreeBounds()
    return three(
        channel = channel,
        name = name,
        height = height,
        width = (height * 4 / 3) * views.size,
    ) {
        mesh(mesh, wireframe = wireframe, panel = -1)
        columns(columns)
        views.forEach { v ->
            panel(
                title = "yaw ${v.yawDegrees.toInt()}° pitch ${v.pitchDegrees.toInt()}°",
                camera = v.toThreeCameraSpec(),
                bounds = shared,
            )
        }
        title?.let { caption(it) }
    }
}

/**
 * Several meshes side by side, each in its own panel and each framing its own bounds — unless
 * [sharedScale], when every panel frames a box the size of the largest, so a smaller mesh *looks*
 * smaller. Use that whenever the panels are there to compare sizes.
 *
 * The replacement for `showMeshGrid` and for the galleries in `polytope_examples.md`. One WebGL
 * context however many panels there are — see [ThreePanel].
 */
fun Box.threeGrid(
    vararg panels: Pair<String, TriMesh>,
    channel: String = "main",
    name: String = "grid",
    height: Int = 430,
    columns: Int = 2,
    view: MeshView = MeshView(),
    facts: Boolean = false,
    cellWidth: Int = view.width,
    sharedScale: Boolean = false,
    padding: Double = 1.06,
): ThreeGeometryViewState = threeGrid(
    panels = panels.map { (label, m) ->
        ThreeMeshPanel(label, m, facts = if (facts) m.threeFacts() else null)
    },
    channel = channel,
    name = name,
    height = height,
    columns = columns,
    view = view,
    cellWidth = cellWidth,
    sharedScale = sharedScale,
    padding = padding,
)

/**
 * Each of [bounds] re-centred on itself but grown to the largest extent of any of them on every
 * axis, so panels that zoom-to-fit their bounds all end up at one scale.
 */
internal fun sharedScaleBounds(bounds: List<ThreeBounds>): List<ThreeBounds> {
    val half = FloatArray(3) { axis -> bounds.maxOf { (it.max[axis] - it.min[axis]) / 2f } }
    return bounds.map { b ->
        val centre = FloatArray(3) { (b.min[it] + b.max[it]) / 2f }
        ThreeBounds(FloatArray(3) { centre[it] - half[it] }, FloatArray(3) { centre[it] + half[it] })
    }
}

/** [threeGrid] with a caller-supplied fact line per cell, and [sharedScale] as in the other overload. */
fun Box.threeGrid(
    panels: List<ThreeMeshPanel>,
    channel: String = "main",
    name: String = "grid",
    height: Int = 430,
    columns: Int = 2,
    view: MeshView = MeshView(),
    cellWidth: Int = view.width,
    sharedScale: Boolean = false,
    padding: Double = 1.06,
): ThreeGeometryViewState {
    require(panels.isNotEmpty()) { "threeGrid needs at least one panel" }
    val bounds = panels.map { it.mesh.toThreeBounds() }
    val framed = if (!sharedScale) bounds else sharedScaleBounds(bounds)
    return three(
        channel = channel,
        name = name,
        height = height,
        // As wide as the cells it actually has, so a two-up sheet is not given a five-up frame.
        width = cellWidth * minOf(columns, panels.size),
    ) {
        columns(columns)
        panels.forEachIndexed { index, cell ->
            mesh(
                cell.mesh,
                label = cell.label,
                wireframe = view.wireframe,
                cullBackFaces = view.cullBackFaces,
                panel = index,
            )
            panel(
                title = cell.label,
                camera = view.toThreeCameraSpec(padding),
                bounds = framed[index],
                fitBounds = sharedScale,
                facts = cell.facts,
                caption = cell.caption,
            )
        }
    }
}
