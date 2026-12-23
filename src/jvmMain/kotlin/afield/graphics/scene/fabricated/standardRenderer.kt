package afield.graphics.scene.fabricated

import afield.app.protocol.Rect
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.DynamicallyWriteable
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.buffers.Structure
import afield.graphics.vulkan.buffers.defaultBuffer
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import afield.graphics.vulkan.targets.PingPongRenderToTexture
import afield.graphics.vulkan.targets.RTTParameters
import afield.graphics.vulkan.targets.RenderTarget
import afield.graphics.vulkan.targets.RenderToTexture
import afield.graphics.texture.HasImageView
import afield.graphics.texture.LoadedTexture
import afield.graphics.texture.TextureSampler
import afield.graphics.vulkan.util.Camera
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Projection
import afield.graphics.vulkan.util.Window
import afield.math.linalg.Vec3
import afield.graphics.shader.fromViews
import afield.math.linalg.vec
import afield.math.linalg.Matrix4f
import afield.math.linalg.Vector3f
import afield.math.linalg.Vector4f
import org.lwjgl.vulkan.VK10.*
import java.util.*
import kotlin.math.abs

/**
 * The deferred renderer the rest of Fabricate is arranged around: the pass bundle, its shaders, and
 * the configuration that sizes them.
 *
 * This is the file to read first, because the objects it returns are what almost everything else
 * here consumes. `StandardRenderer.build(...)` builds seven passes (g-buffer, shadow map, ambient
 * occlusion, lighting composite, transparent composite, motion blur, anti-aliasing) and hands back
 * a `Bundle` holding each as a `RenderToTexture`, along with the scene defaults, the scene graph
 * and the post stack. Nothing is hidden behind that: `FabricateFrameGraph` wraps the same targets
 * to give them names and an order, `FabricatePostStack` appends to them, and a box that wants to
 * reach past all of it and manipulate a `RenderToTexture` directly still can. Throughout, the
 * existing Field 4 primitives are composed rather than replaced.
 *
 * Deferred is the choice that explains the pass list. Geometry is rasterized once into a g-buffer
 * of positions, normals and material parameters, and lighting is then evaluated per screen pixel,
 * so cost scales with lights rather than with lights times triangles, which is what lets
 * `FabricateScene`'s light list be arbitrary. It is also why transparency needs a separate pass at
 * the end: a g-buffer holds one surface per pixel, and a blended surface is a second one.
 *
 * Scenes are not built here. `FabricateScene` owns the graph and `FabricateScenePlanner` produces
 * the draw queues; this file renders what it is given. For the renderer working, with captures of
 * each pass, see `public/docs/fabricate_renderer.md`.
 */

/**
 * One-stop shop for a small deferred renderer: g-buffer, shadow map, AO, and a lighting
 * composite. Everything here is built on top of the existing Field 4 primitives so users
 * can just feed meshes in and wire a RenderTarget around the passes.
 */
object StandardRenderer {

		data class Config(
			val renderWidth: Int = 0,
			val renderHeight: Int = 0,
			val shadowWidth: Int = 1024,
			val shadowHeight: Int = 1024,
		val hdrFormat: Int = VK_FORMAT_R16G16B16A16_SFLOAT,
		val normalFormat: Int = VK_FORMAT_R16G16B16A16_SFLOAT,
		val positionFormat: Int = VK_FORMAT_R16G16B16A16_SFLOAT,
			val motionFormat: Int = VK_FORMAT_R16G16B16A16_SFLOAT,
			val colorFormat: Int = VK_FORMAT_B8G8R8A8_SRGB,
			val environmentTexture: LoadedTexture? = null,
			val environmentStrength: Float = 0f,
			val environmentRotation: Float = 0f,
			val backgroundColor: Vector3f = Vector3f(0f, 0f, 0f),
			/**
			 * Build the shadow pass as a virtual shadow map ([FabricateVirtualShadowMap]) instead of a
			 * fixed [shadowWidth] × [shadowHeight] map. The shadow target then becomes the page pool,
			 * [virtualShadowPoolPages] × [virtualShadowPageSize] texels on a side.
			 */
			val virtualShadows: Boolean = false,
			/**
			 * Pages on a side of each virtual shadow map clipmap level's window around the camera, and
			 * of the whole coarsest level.
			 */
			val virtualShadowPages: Int = 32,
			/** Physical pages on a side of the virtual shadow map's pool. */
			val virtualShadowPoolPages: Int = 32,
			/** Texels on a side of one virtual shadow map page. */
			val virtualShadowPageSize: Int = 128,
			/** Clipmap levels of the virtual shadow map, each twice the resolution of the next coarser one. */
			val virtualShadowLevels: Int = 5,
			/**
			 * Build the shadow pass as a Crosslight Hull ([FabricateCrosslightShadows]): the camera's
			 * view is wrapped in a five-plane hull, and depth is rendered onto each face the sunlight
			 * leaves through, strip-packed into one [crosslightAtlasWidth] × [crosslightAtlasHeight]
			 * atlas. [SceneDefaults.crosslight] switches it live against the plain shadow map.
			 */
			val crosslightShadows: Boolean = false,
			/** Atlas width in texels of the Crosslight Hull. */
			val crosslightAtlasWidth: Int = 2048,
			/** Atlas height in texels of the Crosslight Hull. */
			val crosslightAtlasHeight: Int = 1024
		)

		data class SceneDefaults(
			val camera: Camera,
			val projection: Projection,
            /** Raster-only NDC offset. Camera matrices and motion remain unjittered. */
            val rasterJitterNdc: afield.math.linalg.Vector2f = afield.math.linalg.Vector2f(),
			val lightDirection: Vector3f = Vector3f(DEFAULT_LIGHT_DIRECTION).normalize(),
			val lightTarget: Vector3f = Vector3f(0f, 0f, 0f),
		val lightColor: Vector3f = Vector3f(DEFAULT_LIGHT_COLOR),
		var lightDistance: Float = DEFAULT_LIGHT_DISTANCE,
		var lightIntensity: Float = DEFAULT_LIGHT_INTENSITY,
		var shadowBias: Float = DEFAULT_SHADOW_BIAS,
			var shadowExtent: Float = DEFAULT_SHADOW_EXTENT,
			var shadowNear: Float = DEFAULT_SHADOW_NEAR,
			var shadowFar: Float = DEFAULT_SHADOW_FAR,
			var shadowStrength: Float = DEFAULT_SHADOW_STRENGTH,
			var shadowSoftness: Float = DEFAULT_SHADOW_SOFTNESS,
			/** In a bundle built with [Config.crosslightShadows]: the hull (true) or the plain shadow map (false). */
			var crosslight: Boolean = true,
			/** Crosslight Hull warp knee: how far behind the eye the hull's apex sits. 0 is the frustum; large is box-like. */
			var crosslightKnee: Float = 12f,
			/** How far the Crosslight Hull reaches from the eye along the view; receivers beyond it are lit. */
			var crosslightDistance: Float = 30f,
			/** How far upstream of the hull, towards the sun, casters still land in the Crosslight atlas. */
			var crosslightReach: Float = 20f,
			/** Constant Crosslight depth bias in world units, added to about one texel's worth per face. */
			var crosslightBias: Float = 0.02f,
			/** Crosslight side faces rendered through the knee warp (true, sharper near the camera) or orthographically. */
			var crosslightWarp: Boolean = true,
			val ambientColor: Vector3f = Vector3f(DEFAULT_AMBIENT_COLOR),
			var aoStrength: Float = DEFAULT_AO_STRENGTH,
			var aoRadius: Float = DEFAULT_AO_RADIUS,
			var aoBias: Float = DEFAULT_AO_BIAS,
			var aoIntensity: Float = DEFAULT_AO_INTENSITY,
				var environmentTexture: LoadedTexture? = null,
				var environmentStrength: Float = 0f,
				var environmentRotation: Float = 0f,
				val backgroundColor: Vector3f = Vector3f(0f, 0f, 0f),
				var showEnvironmentBackground: Boolean = false,
				var environmentBackgroundIntensity: Float = 1f,
				var motionBlurStrength: Float = DEFAULT_MOTION_BLUR_STRENGTH,
			var motionBlurClamp: Float = DEFAULT_MOTION_BLUR_CLAMP,
			var motionBlurDepthReject: Float = DEFAULT_MOTION_BLUR_DEPTH_REJECT,
			var aaBlend: Float = DEFAULT_AA_BLEND,
			var fxaaEdgeThreshold: Float = DEFAULT_FXAA_EDGE_THRESHOLD,
			var fxaaEdgeThresholdMin: Float = DEFAULT_FXAA_EDGE_THRESHOLD_MIN,
			var fxaaSpanMax: Float = DEFAULT_FXAA_SPAN_MAX
		) {
		companion object {
			fun create(renderer: Renderer): SceneDefaults {
				val camera = Camera(renderer)
				camera.at.set(0f, 0f, -4f)
				camera.target.set(0f, 0f, 0f)
				camera.up.set(0f, 1f, 0f)
				return SceneDefaults(camera = camera, projection = Projection(renderer))
			}
		}

		fun lightViewProjection(): Matrix4f {
			val direction = Vector3f(lightDirection)
			if (direction.lengthSquared() < 1e-6f) {
				direction.set(DEFAULT_LIGHT_DIRECTION)
			}
			direction.normalize()
			val up = if (abs(direction.y) > 0.95f) Vector3f(0f, 0f, 1f) else Vector3f(0f, 1f, 0f)
			val eye = Vector3f(lightTarget).sub(Vector3f(direction).mul(lightDistance))
			val view = Matrix4f().lookAtField(eye, Vector3f(lightTarget), up)
			val projection = Matrix4f().ortho(
				-shadowExtent,
				shadowExtent,
				-shadowExtent,
				shadowExtent,
				shadowNear,
				shadowFar,
				true
			)
			return projection.mul(view)
		}
	}

	private data class ResolvedConfig(
		val renderWidth: Int,
		val renderHeight: Int,
		val shadowWidth: Int,
		val shadowHeight: Int
	)

	private fun resolveConfig(renderer: Renderer, config: Config): ResolvedConfig {
		val extent = renderer.swapChain.swapChainExtent
		val renderWidth = if (config.renderWidth > 0) config.renderWidth else extent.width()
		val renderHeight = if (config.renderHeight > 0) config.renderHeight else extent.height()
		val shadowWidth = if (config.shadowWidth > 0) config.shadowWidth else 1024
		val shadowHeight = if (config.shadowHeight > 0) config.shadowHeight else 1024
		return ResolvedConfig(renderWidth, renderHeight, shadowWidth, shadowHeight)
	}

		data class Bundle(
			val gBuffer: RenderToTexture,
			val shadowMap: RenderToTexture,
			val ao: RenderToTexture,
			val lighting: RenderToTexture,
			val transparentComposite: RenderToTexture,
			val motionBlur: RenderToTexture,
			val antiAlias: RenderToTexture,
			val gBufferModule: ModulePointer,
			val shadowModule: ModulePointer,
			val aoModule: ModulePointer,
			val lightingModule: ModulePointer,
			val transparentCopyModule: ModulePointer,
			val transparentModule: ModulePointer,
			val motionBlurModule: ModulePointer,
			val antiAliasModule: ModulePointer,
			val scene: SceneDefaults,
			val sceneGraph: FabricateScene = FabricateScene(),
			val postStack: FabricatePostStack = FabricatePostStack(transparentComposite)
		) {
		/**
		 * The targets [attachTo] attached this bundle to, with the graph each one got. A post-stack
		 * edit after attaching ([setToneMapping], [addBloom], [addShaderEffect]) re-attaches to each,
		 * so the edit takes effect without the caller attaching again.
		 */
		internal val attachedGraphs = LinkedHashMap<RenderTarget, FabricateFrameGraph>()

		init {
			postStack.changeListeners += {
				synchronized(attachedGraphs) {
					attachedGraphs.entries.forEach { entry ->
						entry.value.detachFrom(entry.key)
						entry.setValue(frameGraph().also { it.attachTo(entry.key) })
					}
				}
			}
		}

		/**
		 * GPU-side buffer of extra (non-key) lights consumed by the deferred lighting pass. Populated by
		 * [syncLights]; capacity is [maxLights]. The primary shadow-casting directional light does not
		 * live here — it stays in the built-in `LightData` uniform so it can drive the shadow map.
		 */
		var lightsBuffer: FrameBufferGroup? = null

		/**
		 * The virtual shadow map, when the bundle was built with [Config.virtualShadows]: its page
		 * table, counters and debug view. Null for the fixed-resolution shadow map.
		 */
		var virtualShadows: FabricateVirtualShadowMap? = null
			internal set

		internal var virtualShadowClearMesh: Mesh? = null

		/**
		 * The Crosslight Hull shadow, when the bundle was built with [Config.crosslightShadows]: its
		 * hull, lit faces and debug view. Null otherwise.
		 */
		var crosslightShadows: FabricateCrosslightShadows? = null
			internal set

		/**
		 * Rebuild the Crosslight Hull for this frame slot. Once attached, the renderer's geometry phase
		 * calls this for every frame it records.
		 */
		fun updateCrosslightShadows(imageIndex: Int = shadowMap.renderer.currentImage) {
			crosslightShadows?.update(scene, shadowModule, imageIndex)
		}

		/**
		 * Advance the virtual shadow map one frame, for frame slot [imageIndex]. Once attached, the
		 * renderer's geometry phase calls this for every frame it records, so only call it yourself
		 * when not attached.
		 */
		fun updateVirtualShadows(imageIndex: Int = shadowMap.renderer.currentImage) {
			virtualShadows?.update(scene.lightViewProjection(), Vector3f(scene.camera.at), shadowModule, virtualShadowClearMesh, imageIndex)
		}
		val maxLights: Int = DEFAULT_MAX_LIGHTS

		/**
		 * Identity token for "this is still the same scene, continuously rendered".
		 *
		 * A chain's [afield.graphics.vulkan.targets.FrameHistory] compares this with `===` every frame, so
		 * swapping it is how anything that makes last frame's pixels a picture of something *else*
		 * announces itself. A frame id and a size catch a dropped frame and a resize; they cannot
		 * catch a camera cut, a material edit or a light that moved, and a history buffer that
		 * survives one of those holds a completely plausible image of the wrong thing.
		 *
		 * Swap it with [invalidateFrameHistory].
		 */
		var frameHistoryEpoch: Any = Any()
			private set

		/**
		 * Declare that last frame is no longer comparable to this one — a camera cut, a scene edit.
		 *
		 * Costs one frame of accumulation in every chain built on this bundle. Missing a call costs a
		 * ghost that persists, so call it whenever in doubt.
		 */
		fun invalidateFrameHistory(): Bundle {
			frameHistoryEpoch = Any()
			return this
		}

		/**
		 * This frame's combined `projection · view`, written into [dest] and returned.
		 *
		 * The order is the one the g-buffer's shaders already use (`uCamera.prevProj *
		 * uCamera.prevView * prevWorldPos`), so a chain's reprojection and the g-buffer's motion
		 * vectors agree about what clip space is. Takes a destination because it is called once per
		 * history-reading pass per frame, from inside the render loop.
		 */
		fun currentViewProjection(dest: Matrix4f = Matrix4f()): Matrix4f =
			dest.set(scene.projection.evaluateUniform()).mul(scene.camera.modelView())

		/** Add a light to the scene. Call [syncLights] afterwards (or once per frame) to upload it. */
		fun addLight(light: FabricateLight): FabricateLight = sceneGraph.addLight(light)

		/**
		 * Toggle drawing the environment map as the scene background (Three.js `scene.background = env`).
		 * Requires an environment texture in the build [Config]; otherwise background pixels stay
		 * [SceneDefaults.backgroundColor].
		 */
		fun showEnvironmentBackground(show: Boolean = true, intensity: Float = scene.environmentBackgroundIntensity): Bundle {
			scene.showEnvironmentBackground = show
			scene.environmentBackgroundIntensity = intensity
			return this
		}

		/**
		 * Upload [sceneGraph] lights into the deferred lighting pass. The first shadow-casting
		 * directional light (or, failing that, the first directional light) becomes the key light and
		 * updates the scene's directional/shadow state; every other light is packed into [lightsBuffer].
		 * Mirrors the explicit-sync idiom of [sortTransparentMeshes]/`applyScenePlan`.
		 */
		fun syncLights(): Bundle {
			val lights = sceneGraph.lights
			val quad = lightingModule.current.meshes["lightingQuad"] ?: return this

			val key = lights.firstOrNull { it.type == FabricateLightType.DIRECTIONAL && it.castShadow }
				?: lights.firstOrNull { it.type == FabricateLightType.DIRECTIONAL }
			if (key != null) {
				scene.lightDirection.set(key.direction).also { if (it.lengthSquared() > 1e-8f) it.normalize() }
				scene.lightColor.set(key.color)
				scene.lightIntensity = key.intensity
			}

			val extras = lights.filter { it !== key }
			val buffer = lightsBuffer
			if (buffer != null && extras.isNotEmpty()) {
				buffer.write {
					extras.take(maxLights).forEach { light ->
						val dir = Vector3f(light.direction).also { if (it.lengthSquared() > 1e-8f) it.normalize() }
						val typeId = when (light.type) {
							FabricateLightType.DIRECTIONAL -> 0f
							FabricateLightType.POINT -> 1f
							FabricateLightType.SPOT -> 2f
						}
						val cosInner = kotlin.math.cos(Math.toRadians(light.innerConeDegrees.toDouble())).toFloat()
						val cosOuter = kotlin.math.cos(Math.toRadians(light.outerConeDegrees.toDouble())).toFloat()
						put(light.position.x, light.position.y, light.position.z, light.range)
						put(dir.x, dir.y, dir.z, typeId)
						put(light.color.x, light.color.y, light.color.z, light.intensity)
						put(cosInner, cosOuter, 0f, 0f)
					}
				}
			}
			if (quad.push.offsets.containsKey("lightCount")) {
				quad.push["lightCount"] = extras.size.coerceAtMost(maxLights)
			}
			return this
		}

		/**
		 * Convenience: build one mesh per pass using the supplied factory and register them with the
		 * appropriate modules. Use this when you want the same vertex data drawn into both g-buffer
		 * and shadow passes.
		 */
		data class MeshPair(val gBuffer: Mesh, val shadow: Mesh) {
			fun setModel(model: Matrix4f): MeshPair {
				gBuffer.setModelMatrix(model)
				shadow.setModelMatrix(model)
				return this
			}

			fun bindModel(model: () -> Matrix4f): MeshPair {
				gBuffer.bindModelMatrix(model)
				shadow.bindModelMatrix(model)
				return this
			}

			fun setNode(node: FabricateNode): MeshPair {
				node.updateFromRoot()
				return setModel(Matrix4f(node.worldMatrix))
			}

			fun bindNode(node: FabricateNode, updateRoot: Boolean = true): MeshPair =
				bindModel {
					if (updateRoot) node.updateFromRoot()
					Matrix4f(node.worldMatrix)
				}
		}

		fun registerMesh(name: String, build: (ModulePointer) -> Mesh): MeshPair {
			val g = build(gBufferModule)
			g.seedDefaultSurfaceState()
			gBufferModule.current.meshes[name] = g
			val s = build(shadowModule)
			s.seedDefaultSurfaceState()
			shadowModule.current.meshes[name] = s
			return MeshPair(g, s)
		}

			/**
			 * Return an ordered, inspectable frame graph for these off-screen passes. Use this
			 * when you want to insert or replace post-processing passes before attaching the
			 * graph to a RenderTarget.
			 */
			fun frameGraph(): FabricateFrameGraph = FabricateFrameGraph(this)

			/**
			 * Add the off-screen passes to one of the renderer's RenderTargets so they run before the swapchain
			 * render. This preserves the historical convenience API while delegating ordering to
			 * [FabricateFrameGraph].
			 */
			fun attachTo(renderer: Renderer, windowIndex: Int = 0): RenderTarget =
				remembering(frameGraph()) { it.attachTo(renderer, windowIndex) }

			fun attachTo(renderer: Renderer, window: Window): RenderTarget =
				remembering(frameGraph()) { it.attachTo(renderer, window) }

			/** Take this bundle's passes off every target [attachTo] put them on; its auto-sync hook then ends itself. */
			fun detachEverywhere() {
				synchronized(attachedGraphs) {
					attachedGraphs.forEach { (target, graph) -> graph.detachFrom(target) }
					attachedGraphs.clear()
				}
				shadowMap.renderer.geometryProducers.remove(virtualShadowProducerKey)
			}

			private fun remembering(graph: FabricateFrameGraph, attach: (FabricateFrameGraph) -> RenderTarget): RenderTarget {
				val target = attach(graph)
				synchronized(attachedGraphs) { attachedGraphs[target] = graph }
				virtualShadows?.let { vsm ->
					// Bind the virtual shadow map's references on every caster before the first frame records.
					vsm.bindCasters(shadowModule, virtualShadowClearMesh)
					installVirtualShadowProducer()
				}
				crosslightShadows?.let { hull ->
					hull.bindCasters(shadowModule)
					installVirtualShadowProducer()
				}
				installAutoSync()
				return target
			}

			private val virtualShadowProducerKey get() = "std-renderer-vsm-${System.identityHashCode(this)}"

			/**
			 * Run [updateVirtualShadows] in the renderer's geometry phase: once per recorded frame, after
			 * that frame slot's fence and before it records, so the marks it reads are complete and the
			 * page table and render list it writes are the ones that frame draws with. The producer
			 * holds the bundle weakly; [detachEverywhere] removes it.
			 */
			private fun installVirtualShadowProducer() {
				val ref = java.lang.ref.WeakReference(this)
				shadowMap.renderer.geometryProducers[virtualShadowProducerKey] = { scope ->
					val bundle = ref.get()
					if (bundle != null && synchronized(bundle.attachedGraphs) { bundle.attachedGraphs.isNotEmpty() }) {
						bundle.updateVirtualShadows(scope.token.imageIndex)
						bundle.updateCrosslightShadows(scope.token.imageIndex)
					}
				}
			}

			@Volatile private var autoSyncInstalled = false

			/**
			 * Once attached, keep lights and transparent order current without the caller's help: each
			 * frame, re-upload the lights when anything about them changed, and re-sort the transparent
			 * meshes for the camera. The explicit [syncLights] and [sortTransparentMeshes] still work.
			 * The hook holds the bundle weakly and ends itself once the bundle is gone or detached.
			 */
			private fun installAutoSync() {
				if (autoSyncInstalled) return
				autoSyncInstalled = true
				val ref = java.lang.ref.WeakReference(this)
				val key = "std-renderer-auto-sync-${System.identityHashCode(this)}"
				afield.runtime.lifecycle.Runloop.runLoop.preRun[key] = sequence {
					// The step is a separate call so no strong reference to the bundle survives a yield.
					var lastLights: String? = ""
					while (true) {
						lastLights = standardRendererAutoSyncStep(ref, lastLights) ?: break
						yield(null)
					}
				}
			}

			/** Present the anti-aliased lighting RTT to the swapchain with optional grading and viewport. */
			fun present(
				renderer: Renderer = fromContext(),
				target: RenderTarget = renderer.renderList,
				name: String = "std-present",
				viewport: Rect? = null,
				configure: RenderToTexture.ColorGrade.() -> Unit = {}
			): ModulePointer =
				postStack.output().blitToScreen(renderer = renderer, target = target, name = name, viewport = viewport, configure = {
					offset = vec(0.01f, 0.01f, 0.01f, 0.01f)
					configure()
				})

			fun present(
				windowIndex: Int,
				renderer: Renderer = fromContext(),
				name: String = "std-present",
				viewport: Rect? = null,
				configure: RenderToTexture.ColorGrade.() -> Unit = {}
			): ModulePointer =
				present(
					renderer = renderer,
					target = renderer.renderTargetFor(windowIndex),
					name = name,
					viewport = viewport,
					configure = configure
				)

			fun present(
				window: Window,
				renderer: Renderer = fromContext(),
				name: String = "std-present",
				viewport: Rect? = null,
				configure: RenderToTexture.ColorGrade.() -> Unit = {}
			): ModulePointer =
				present(
					windowIndex = renderer.windowIndex(window),
					renderer = renderer,
					name = name,
					viewport = viewport,
					configure = configure
				)

		fun presentInternalBuffers(
			renderer: Renderer = fromContext(),
			target: RenderTarget = renderer.renderList,
			namePrefix: String = "std-debug",
			viewport: Rect? = null,
			columns: Int = 3,
			gap: Double = 8.0
		): Map<String, ModulePointer> {
			require(columns > 0) { "columns must be positive" }
			val extent = renderer.windowContext(target.windowIndex).swapChain.swapChainExtent
			val bounds = viewport ?: Rect(0.0, 0.0, extent.width().toDouble(), extent.height().toDouble())
				val cells = debugGrid(bounds, count = 8, columns = columns, gap = gap)


				val modules = linkedMapOf<String, ModulePointer>()
				modules["lighting"] = lighting.blitToScreen(renderer = renderer, target = target, name = "$namePrefix-lighting", viewport = cells[0])
				modules["motionBlur"] = motionBlur.blitToScreen(renderer = renderer, target = target, name = "$namePrefix-motion-blur", viewport = cells[1])
				modules["albedoRoughness"] = gBuffer.blitToScreen(renderer = renderer, target = target, attachment = 0, name = "$namePrefix-albedo", viewport = cells[2])
				modules["normalMetallic"] = gBuffer.blitToScreen(renderer = renderer, target = target, attachment = 1, name = "$namePrefix-normal", viewport = cells[3])
				modules["positionDepth"] = gBuffer.blitToScreen(renderer = renderer, target = target, attachment = 2, name = "$namePrefix-position", viewport = cells[4])
				modules["motionVectors"] = gBuffer.blitMotionToScreen(renderer = renderer, target = target, attachment = 3, name = "$namePrefix-motion", viewport = cells[5])
				modules["ambientOcclusion"] = ao.blitToScreen(renderer = renderer, target = target, name = "$namePrefix-ao", viewport = cells[6])
				modules["shadowDepth"] = shadowMap.blitDepthToScreen(renderer = renderer, target = target, name = "$namePrefix-shadow", viewport = cells[7])
				return modules
			}

		fun presentInternalBuffers(
			windowIndex: Int,
			renderer: Renderer = fromContext(),
			namePrefix: String = "std-debug",
			viewport: Rect? = null,
			columns: Int = 3,
			gap: Double = 8.0
		): Map<String, ModulePointer> {
			val extent = renderer.windowContext(windowIndex).swapChain.swapChainExtent
			val resolvedViewport = viewport ?: Rect(0.0, 0.0, extent.width().toDouble(), extent.height().toDouble())
			return presentInternalBuffers(
				renderer = renderer,
				target = renderer.renderTargetFor(windowIndex),
				namePrefix = namePrefix,
				viewport = resolvedViewport,
				columns = columns,
				gap = gap
			)
		}

		fun presentInternalBuffers(
			window: Window,
			renderer: Renderer = fromContext(),
			namePrefix: String = "std-debug",
			viewport: Rect? = null,
			columns: Int = 3,
			gap: Double = 8.0
		): Map<String, ModulePointer> =
			presentInternalBuffers(
				windowIndex = renderer.windowIndex(window),
				renderer = renderer,
				namePrefix = namePrefix,
				viewport = viewport,
				columns = columns,
				gap = gap
			)

		data class PullingMeshPair(val gBuffer: PullingMesh, val shadow: PullingMesh) {
			fun setVertexCount(vertexCount: Int): PullingMeshPair {
				gBuffer.setVertexCount(vertexCount)
				shadow.setVertexCount(vertexCount)
				return this
			}

			fun syncVertexCountFromPositionCursor(strideScalars: Int = 4): PullingMeshPair {
				gBuffer.syncVertexCountFromPositionCursor(strideScalars)
				shadow.setVertexCount(gBuffer.mesh.numVert)
				return this
			}

			fun setModel(model: Matrix4f): PullingMeshPair {
				gBuffer.setModel(model)
				shadow.setModel(model)
				return this
			}

			fun bindModel(model: () -> Matrix4f): PullingMeshPair {
				gBuffer.bindModel(model)
				shadow.bindModel(model)
				return this
			}

			fun setNode(node: FabricateNode): PullingMeshPair {
				node.updateFromRoot()
				return setModel(Matrix4f(node.worldMatrix))
			}

			fun bindNode(node: FabricateNode, updateRoot: Boolean = true): PullingMeshPair =
				bindModel {
					if (updateRoot) node.updateFromRoot()
					Matrix4f(node.worldMatrix)
				}
		}

		/**
		 * Register a pair of vertex-pulling meshes into g-buffer and shadow modules, sharing the same
		 * position/normal buffers so you can stream geometry once per frame.
		 */
		fun registerPullingMesh(
			name: String = "pulling",
			maxVertices: Int = 64,
			renderer: Renderer = fromContext()
		): PullingMeshPair {
			val g = gBufferModule.makePullingMesh(name, maxVertices, renderer)
			val s = shadowModule.makePullingMesh(name, maxVertices, renderer, positionBuffer = g.position, normalBuffer = g.normal)
			return PullingMeshPair(g, s)
		}

		fun registerTexturedPullingMesh(
			name: String = "textured-pulling",
			maxVertices: Int = 64,
			material: FabricateMaterial,
			renderer: Renderer = fromContext()
		): PullingMeshPair {
			val baseColorTexture = material.baseColorTexture
				?: LoadedTexture.stubTexture(renderer, floatArrayOf(1f, 1f, 1f, 1f))
			val normalTexture = material.normalTexture
				?: LoadedTexture.stubTexture(renderer, floatArrayOf(0.5f, 0.5f, 1f, 1f))
			val metallicRoughnessTexture = material.metallicRoughnessTexture
				?: LoadedTexture.stubTexture(renderer, floatArrayOf(1f, 1f, 0f, 1f))
				val occlusionTexture = material.occlusionTexture
					?: LoadedTexture.stubTexture(renderer, floatArrayOf(1f, 1f, 1f, 1f))
				val emissiveTexture = material.emissiveTexture
					?: LoadedTexture.stubTexture(renderer, floatArrayOf(0f, 0f, 0f, 1f))
				val clearcoatTexture = material.clearcoatTexture
					?: LoadedTexture.stubTexture(renderer, floatArrayOf(1f, 1f, 1f, 1f))
			val sampler = baseColorTexture.defaultSampler ?: baseColorTexture.setDefaultSampler(
				addressModeU = VK_SAMPLER_ADDRESS_MODE_REPEAT,
				addressModeV = VK_SAMPLER_ADDRESS_MODE_REPEAT
			)
				listOf(normalTexture, metallicRoughnessTexture, occlusionTexture, emissiveTexture, clearcoatTexture).forEach { texture ->
				if (texture.defaultSampler == null) {
					texture.setDefaultSampler(
						addressModeU = VK_SAMPLER_ADDRESS_MODE_REPEAT,
						addressModeV = VK_SAMPLER_ADDRESS_MODE_REPEAT
					)
				}
			}
			val texturedModule = Module(parameters(renderer) {
				this.name = "prefab-gbuffer-textured-$name"
				+gBuffer
				blend = false
				vertex = gBufferTexturedVertex
				fragment = gBufferTexturedFragment
				textureResolver = { tex ->
					when (tex.name) {
						"baseColorTex" -> fromViews(listOf(baseColorTexture), tex.name, sampler)
						"normalTex" -> fromViews(listOf(normalTexture), tex.name, normalTexture.defaultSampler ?: sampler)
							"metallicRoughnessTex" -> fromViews(listOf(metallicRoughnessTexture), tex.name, metallicRoughnessTexture.defaultSampler ?: sampler)
							"occlusionTex" -> fromViews(listOf(occlusionTexture), tex.name, occlusionTexture.defaultSampler ?: sampler)
							"emissiveTex" -> fromViews(listOf(emissiveTexture), tex.name, emissiveTexture.defaultSampler ?: sampler)
							"clearcoatTex" -> fromViews(listOf(clearcoatTexture), tex.name, clearcoatTexture.defaultSampler ?: sampler)
							else -> null
						}
					}
			}).pointer()
			texturedModule.seedDefaultCameraUniforms(scene)
			gBuffer += "gbuffer-textured-$name" to texturedModule
			val g = texturedModule.makeTexturedPullingMesh(name, maxVertices, renderer)
			val s = shadowModule.makePullingMesh(name, maxVertices, renderer, positionBuffer = g.position, normalBuffer = g.normal)
			return PullingMeshPair(g, s)
		}

		/**
		 * Register transparent vertex-pulling geometry into the blended transparency pass. These meshes
		 * do not write the g-buffer; the transparency shader samples opaque depth and blends over the
		 * lit scene after the deferred lighting pass.
		 */
		fun registerTransparentPullingMesh(
			name: String = "transparent-pulling",
			maxVertices: Int = 64,
			renderer: Renderer = fromContext()
		): PullingMesh =
			transparentModule.makePullingMesh(name, maxVertices, renderer)

		fun sortTransparentMeshes(cameraPosition: Vector3f = Vector3f(scene.camera.at)): List<String> {
			val sortedNames = sceneGraph.drawLists(cameraPosition)
				.transparent
				.mapNotNull { draw -> draw.renderable.userData as? String }
			if (sortedNames.isEmpty()) return emptyList()

			val meshes = transparentModule.current.meshes
			val reordered = linkedMapOf<String, Mesh>()
			sortedNames.forEach { name ->
				meshes[name]?.let { reordered[name] = it }
			}
			meshes.forEach { (name, mesh) ->
				if (name !in reordered) reordered[name] = mesh
			}
			meshes.clear()
			meshes.putAll(reordered)
			return reordered.keys.toList()
		}

		/**
		 * Append a fullscreen shader pass to the post stack.
		 *
		 * The shader receives its primary input as `sourceTex`. By default that is the previous stack
		 * output at the previous output's resolution and format, which is what every caller before
		 * [FabricatePassChain] wanted — so the four-argument form of this function behaves exactly as
		 * it always did.
		 *
		 * The remaining arguments are what a *heterogeneous* chain needs, and what this function had
		 * no way to say until it grew them:
		 *
		 * - [size] gives the pass its own resolution, absolutely or as a fraction of its source. This
		 *   is the one that matters: without it a pass could not be smaller than its input, so a
		 *   reduce, a downsample pyramid or a cheap wide blur on a small image was unreachable through
		 *   the post stack and had to be hand-wired against a `RenderToTexture` the caller owned.
		 * - [format] gives the pass its own format — a half-float intermediate under an 8-bit chain,
		 *   or the reverse.
		 * - [source] overrides which texture is the primary input, so a chain can fork and rejoin
		 *   rather than only run in a line.
		 * - [extraInputs] binds additional *named* samplers to other targets, with a correctly-sized
		 *   [TextureSampler] each. Before this, a second input meant hand-writing `textureResolver`
		 *   surgery at the call site — capture the previous resolver, build a sampler, string-match
		 *   the name — once per pass. [addBloom] is the worked example, and now uses this instead.
		 * - [rtt] is an escape hatch onto the pass target's own `RTTParameters`, applied after the
		 *   defaults, for the cases the arguments above do not cover.
		 *
		 * Two more exist for *simulation* passes, where this frame's value of a field is a function of
		 * last frame's:
		 *
		 * - [pingPong] makes the pass target a `PingPongRenderToTexture` — two images with the roles
		 *   swapped every frame — so the pass can be sampled while it is being written.
		 * - [extraViews] binds named samplers to `HasImageView`s rather than to whole targets, which is
		 *   what a ping-pong half is. It exists separately from [extraInputs] because the binding has
		 *   to stay *dynamic*: `Module.TexturePointer.pushDescriptorSet` re-reads `imageView` every
		 *   frame, so handing it `otherImageView` tracks the swap, while handing it
		 *   `imageViewArray[0]` — the element, snapshotted here — would freeze on whichever image
		 *   happened to be current when the pass was built. That distinction is invisible on a still
		 *   first frame and shows up as a simulation that does not advance.
		 *
		 * @param mipLevels mip levels on the pass target; above one, mips are generated automatically.
		 * @param sourceView overrides the view `sourceTex` binds to, [source] still supplying the pass's
		 *   default size and the sampler's mip count.
		 * @param existingTarget renders into a target the caller already allocated with
		 *   [postEffectTargetParameters], instead of allocating one here. `addPassChain` needs it
		 *   because a persistent pass can be *read* by an earlier pass, so its target has to exist
		 *   before the pass itself is built. Checked against the resolved size rather than trusted.
		 */
		fun addShaderEffect(
			name: String,
			fragment: String,
			renderer: Renderer = fromContext(),
			size: FabricatePassSize = FabricatePassSize.MatchSource,
			format: Int? = null,
			source: RenderToTexture? = null,
			extraInputs: Map<String, RenderToTexture> = emptyMap(),
			mipLevels: Int = 1,
			pingPong: Boolean = false,
			sourceView: HasImageView? = null,
			extraViews: Map<String, HasImageView> = emptyMap(),
			existingTarget: RenderToTexture? = null,
			rtt: RTTParameters.() -> Unit = {},
			configure: Parameters.(source: RenderToTexture) -> Unit = {}
		): FabricatePostEffect {
			require(name.isNotBlank()) { "effect name must not be blank" }
			require(mipLevels >= 1) { "post effect '$name' asked for $mipLevels mip levels" }
			val primary = source ?: postStack.output()
			val sourceFormat = primary.colorFormats.firstOrNull() ?: primary.parameters.format
			val sourceShape = FabricatePassShape(primary.width, primary.height, sourceFormat)
			val chainShape = FabricatePassShape(
				postStack.input.width,
				postStack.input.height,
				postStack.input.colorFormats.firstOrNull() ?: postStack.input.parameters.format
			)
			val (passWidth, passHeight) = size.resolve(sourceShape, chainShape)
			require(passWidth > 0 && passHeight > 0) {
				"post effect '$name' resolved to ${passWidth}x$passHeight from $size"
			}
			val passFormat = format ?: sourceFormat
			val rttParameters = postEffectTargetParameters(
				name = name,
				shape = FabricatePassShape(passWidth, passHeight, passFormat, mipLevels),
				rtt = rtt
			)
			// Re-running the box that declared a chain must *remake* it, not refuse. An effect of this
			// name already in the stack is replaced — and its target is reused when the shape is
			// identical, which is both the common live-coding case (you edited a shader or a push,
			// not a resolution) and the only case where reuse is safe.
			//
			// Reuse is not only an optimization. There is no disposal path on `RenderToTexture`, so
			// allocating a fresh target on every re-run leaks one per run; and for a `persistent`
			// pass the target *is* the simulation state, so reallocating silently resets the fluid.
			// The resulting rule is the one worth having: change a shader and the fluid keeps
			// running, change its resolution and you get a new, empty one.
			val existing = postStack[name]
			val reusable = existing?.target?.takeIf { old ->
				old.width == passWidth &&
						old.height == passHeight &&
						(old.colorFormats.firstOrNull() ?: old.parameters.format) == passFormat &&
						old.parameters.mipLevels == mipLevels &&
						(old is PingPongRenderToTexture) == pingPong
			}
			val target = existingTarget ?: reusable ?: if (pingPong) {
				PingPongRenderToTexture(renderer, FabricatePassChain.PERSISTENT_IMAGE_COUNT, rttParameters)
			} else {
				RenderToTexture(renderer, rttParameters)
			}
			require(target.width == passWidth && target.height == passHeight) {
				"post effect '$name' was handed a ${target.width}x${target.height} target but planned " +
						"at ${passWidth}x$passHeight"
			}
			val sampler = TextureSampler(renderer, primary.parameters.mipLevels, false)
			// One sampler per extra input, sized to *that* texture's mip chain. A sampler built for
			// the wrong mip count is not a compile error and not a validation error either; it is a
			// silently unfiltered or over-filtered read.
			val extraSamplers = extraInputs.mapValues { (_, texture) ->
				TextureSampler(renderer, texture.parameters.mipLevels, false)
			}
			// A ping-pong half is one image, never a mip chain, so one sampler covers all of them.
			val viewSampler = if (extraViews.isEmpty() && sourceView == null) null else TextureSampler(renderer, 1, false)
			val moduleParameters = parameters(renderer) {
				this.name = "prefab-post-$name"
				+target
				blend = false
				vertex = fullscreenVertex
				this.fragment = fragment
				depth = 0
				color = target.parameters.colorAttachments
				val userResolver = textureResolver
				textureResolver = { tex ->
					val extra = extraInputs[tex.name]
					val view = extraViews[tex.name]
					when {
						tex.name == "sourceTex" && sourceView != null ->
							fromViews(listOf(sourceView), tex.name, viewSampler)
						tex.name == "sourceTex" ->
							fromViews(listOf(primary.imageViewArray[0]), tex.name, sampler)
						view != null -> fromViews(listOf(view), tex.name, viewSampler)
						extra != null ->
							fromViews(listOf(extra.imageViewArray[0]), tex.name, extraSamplers.getValue(tex.name))
						else -> userResolver(tex)
					}
				}
				configure(primary)
			}
			// `reload` is the live-coding path: it swaps a running module's parameters in place and
			// keeps the same `ModulePointer`, so the target's module map entry and the frame graph's
			// reference to it both stay valid. Building a fresh `Module` here instead would leave the
			// old pipeline registered on a reused target and render the pass twice.
			val module = if (existing != null && reusable != null) {
				requireNotNull(existing.module) { "Cannot replace a native post effect with a shader in place" }.also { it.reload(moduleParameters) }
			} else {
				Module(moduleParameters).pointer().also { target += name to it }
			}
			module.ensureFullscreenTriangle("${name}Quad")
			val effect = FabricatePostEffect(name, target, module, FabricatePostEffect.Kind.SHADER)
			if (existing != null) postStack.replace(name, effect) else postStack.append(effect)
			return effect
		}

		/**
		 * Register a shape written into shared pulling buffers, then size the mesh from the number of
		 * vertices actually emitted. The backing buffers can grow dynamically, so callers do not need
		 * to predict the final triangle count up front.
		 */
		fun registerStandardShape(
			name: String = "shape",
			initialMaxVertices: Int = 64,
			renderer: Renderer = fromContext(),
			writeShape: (positions: DynamicallyWriteable, normals: DynamicallyWriteable) -> StandardShapes.ShapeWriteResult
		): PullingMeshPair {
			val pulling = registerPullingMesh(name, initialMaxVertices, renderer)
			val write = writeShape(pulling.gBuffer.position, pulling.gBuffer.normal)
			pulling.setVertexCount(write.writtenVertices)
			return pulling
		}

		fun registerCube(
			name: String = "cube",
			size: Float = 1f,
			center: Vec3? = null,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerStandardShape(name = name, initialMaxVertices = 36, renderer = renderer) { positions, normals ->
				StandardShapes.cube(
					positions = positions,
					normals = normals,
					size = size,
					center = center,
					config = StandardShapes.WriteConfig(append = false)
				)
			}

		fun registerSphere(
			name: String = "sphere",
			radius: Float = 1f,
			slices: Int = 32,
			stacks: Int = 32,
			center: Vec3? = null,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerStandardShape(name = name, initialMaxVertices = slices * stacks * 6, renderer = renderer) { positions, normals ->
				StandardShapes.sphere(
					positions = positions,
					normals = normals,
					radius = radius,
					slices = slices,
					stacks = stacks,
					center = center,
					config = StandardShapes.WriteConfig(append = false)
				)
			}

		fun registerHemisphere(
			name: String = "hemisphere",
			radius: Float = 1f,
			slices: Int = 32,
			stacks: Int = 32,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerStandardShape(name = name, initialMaxVertices = slices * stacks * 6, renderer = renderer) { positions, normals ->
				StandardShapes.hemisphere(
					positions = positions,
					normals = normals,
					radius = radius,
					slices = slices,
					stacks = stacks,
					config = StandardShapes.WriteConfig(append = false)
				)
			}

		fun registerCylinder(
			name: String = "cylinder",
			radius: Float = 1f,
			height: Float = 1f,
			slices: Int = 32,
			stacks: Int = 1,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerStandardShape(name = name, initialMaxVertices = slices * stacks * 6, renderer = renderer) { positions, normals ->
				StandardShapes.cylinder(
					positions = positions,
					normals = normals,
					radius = radius,
					height = height,
					slices = slices,
					stacks = stacks,
					config = StandardShapes.WriteConfig(append = false)
				)
			}

		fun registerCone(
			name: String = "cone",
			radius: Float = 1f,
			height: Float = 1f,
			slices: Int = 32,
			stacks: Int = 1,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerStandardShape(name = name, initialMaxVertices = slices * stacks * 6, renderer = renderer) { positions, normals ->
				StandardShapes.cone(
					positions = positions,
					normals = normals,
					radius = radius,
					height = height,
					slices = slices,
					stacks = stacks,
					config = StandardShapes.WriteConfig(append = false)
				)
			}

		fun registerDisk(
			name: String = "disk",
			radius: Float = 1f,
			slices: Int = 32,
			stacks: Int = 1,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerStandardShape(name = name, initialMaxVertices = slices * stacks * 6, renderer = renderer) { positions, normals ->
				StandardShapes.disk(
					positions = positions,
					normals = normals,
					radius = radius,
					slices = slices,
					stacks = stacks,
					config = StandardShapes.WriteConfig(append = false)
				)
			}

		fun registerTorus(
			name: String = "torus",
			slices: Int = 32,
			stacks: Int = 32,
			tubeRadius: Float = 0.25f,
			majorRadius: Float = 1f,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerStandardShape(name = name, initialMaxVertices = slices * stacks * 6, renderer = renderer) { positions, normals ->
				StandardShapes.torus(
					positions = positions,
					normals = normals,
					slices = slices,
					stacks = stacks,
					tubeRadius = tubeRadius,
					majorRadius = majorRadius,
					config = StandardShapes.WriteConfig(append = false)
				)
			}

		fun registerTrefoilKnot(
			name: String = "trefoil-knot",
			slices: Int = 64,
			stacks: Int = 16,
			radius: Float = 1f,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerStandardShape(name = name, initialMaxVertices = slices * stacks * 6, renderer = renderer) { positions, normals ->
				StandardShapes.trefoilKnot(
					positions = positions,
					normals = normals,
					slices = slices,
					stacks = stacks,
					radius = radius,
					config = StandardShapes.WriteConfig(append = false)
				)
			}

		fun registerKleinBottle(
			name: String = "klein-bottle",
			slices: Int = 32,
			stacks: Int = 32,
			scale: Float = 0.1f,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerStandardShape(name = name, initialMaxVertices = slices * stacks * 6, renderer = renderer) { positions, normals ->
				StandardShapes.kleinBottle(
					positions = positions,
					normals = normals,
					slices = slices,
					stacks = stacks,
					scale = scale,
					config = StandardShapes.WriteConfig(append = false)
				)
			}

		fun registerRock(
			name: String = "rock",
			seed: Int = 1,
			subdivisions: Int = 4,
			radius: Float = 1f,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerStandardShape(name = name, initialMaxVertices = 256, renderer = renderer) { positions, normals ->
				StandardShapes.rock(
					positions = positions,
					normals = normals,
					seed = seed,
					subdivisions = subdivisions,
					radius = radius,
					config = StandardShapes.WriteConfig(append = false)
				)
			}

		/** Simple test hook: builds a torus into shared pulling buffers and registers it. */
		fun registerTestTorus(
			name: String = "test-torus",
			slices: Int = 32,
			stacks: Int = 32,
			tubeRadius: Float = 0.25f,
			majorRadius: Float = 1f,
			renderer: Renderer = fromContext()
		): PullingMeshPair =
			registerTorus(
				name = name,
				slices = slices,
				stacks = stacks,
				tubeRadius = tubeRadius,
				majorRadius = majorRadius,
				renderer = renderer
			)
	}

	fun build(renderer: Renderer = fromContext(), config: Config = Config()): Bundle {
		val scene = SceneDefaults.create(renderer)
		scene.environmentTexture = config.environmentTexture
		scene.environmentStrength = config.environmentStrength
		scene.environmentRotation = config.environmentRotation
		scene.backgroundColor.set(config.backgroundColor)
		val resolved = resolveConfig(renderer, config)

			val gBuffer = RenderToTexture {
				width = resolved.renderWidth
				height = resolved.renderHeight
				colorAttachments = 4
				colorFormats = listOf(config.hdrFormat, config.normalFormat, config.positionFormat, config.motionFormat)
				useDepth = true
				depthSampled = true
				colorSampled = true
				clearColor = vec(0f, 0f, 0f, 1f)
			}

		val virtualShadows = if (config.virtualShadows) FabricateVirtualShadowMap(
			renderer,
			clipPages = config.virtualShadowPages,
			poolPagesPerSide = config.virtualShadowPoolPages,
			pageSize = config.virtualShadowPageSize,
			levels = config.virtualShadowLevels
		) else null
		require(!(config.virtualShadows && config.crosslightShadows)) { "virtualShadows and crosslightShadows are alternatives; pick one" }
		val crosslight = if (config.crosslightShadows) FabricateCrosslightShadows(renderer, config.crosslightAtlasWidth, config.crosslightAtlasHeight) else null

		val shadow = RenderToTexture {
			width = virtualShadows?.poolSize ?: crosslight?.atlasWidth ?: resolved.shadowWidth
			height = virtualShadows?.poolSize ?: crosslight?.atlasHeight ?: resolved.shadowHeight
			colorAttachments = 1 // simple depth-only pass with a throwaway color attachment
			colorFormats = listOf(if (virtualShadows != null) VK_FORMAT_R8_UNORM else config.positionFormat)
			useDepth = true
			depthSampled = true
			colorSampled = false
			clearColor = vec(1f, 1f, 1f, 1f)
			if (virtualShadows != null) {
				// The pool keeps its pages from frame to frame; only the pages being rendered are cleared.
				clearFirst = false
				depthLoadOp = VK_ATTACHMENT_LOAD_OP_LOAD
			}
		}

		val ao = RenderToTexture {
			width = resolved.renderWidth
			height = resolved.renderHeight
			colorAttachments = 1
			format = VK_FORMAT_R8_UNORM
			colorSampled = true
			useDepth = false
			clearColor = vec(1f, 1f, 1f, 1f)
		}

				val lighting = RenderToTexture {
					width = resolved.renderWidth
					height = resolved.renderHeight
					colorAttachments = 1
					format = config.hdrFormat
				colorSampled = true
					useDepth = false
					clearColor = vec(0f, 0f, 0f, 1f)
				}

				val transparentComposite = RenderToTexture {
					width = resolved.renderWidth
					height = resolved.renderHeight
					colorAttachments = 1
					format = config.hdrFormat
					colorSampled = true
					colorTransferSrc = true
					useDepth = false
					clearColor = vec(0f, 0f, 0f, 1f)
				}

				val motionBlur = RenderToTexture {
					width = resolved.renderWidth
					height = resolved.renderHeight
					colorAttachments = 1
					format = config.hdrFormat
					colorSampled = true
					useDepth = false
					clearColor = vec(0f, 0f, 0f, 1f)
				}

				val antiAlias = RenderToTexture {
					width = resolved.renderWidth
					height = resolved.renderHeight
					colorAttachments = 1
				format = config.hdrFormat
				colorSampled = true
				colorTransferSrc = true
				useDepth = false
				clearColor = vec(0f, 0f, 0f, 1f)
			}

		val gBufferModule = Module(parameters {
			name = "prefab-gbuffer"
			+gBuffer
			blend = false
			vertex = gBufferVertex
			fragment = gBufferFragment
		}).pointer()
		gBuffer += "gbuffer" to gBufferModule

		val shadowModule = Module(parameters {
			name = "prefab-shadow"
			+shadow
			blend = false
			vertex = if (virtualShadows != null) withVirtualShadows(shadowVertex) else if (crosslight != null) withCrosslight(shadowVertex) else shadowVertex
			fragment = if (crosslight != null) withCrosslight(shadowFragment) else shadowFragment
			colorFormats = shadow.parameters.colorFormats
			depthFormat = shadow.parameters.depthFormat
		}).pointer()
		val vsmClearMesh = virtualShadows?.let {
			val clearModule = Module(parameters {
				name = "prefab-vsm-clear"
				+shadow
				blend = false
				vertex = vsmClearVertex
				fragment = shadowFragment
				depthCompareOp = VK_COMPARE_OP_ALWAYS
				colorFormats = shadow.parameters.colorFormats
				depthFormat = shadow.parameters.depthFormat
			}).pointer()
			shadow += "vsm-clear" to clearModule
			val mesh = Mesh(renderer, clearModule)
			mesh.resize(6, 0, clearModule)
			mesh.instanceCount = 0
			clearModule.current.meshes["vsmClearQuads"] = mesh
			mesh
		}
		shadow += "shadow" to shadowModule

				val gBufferSampler = TextureSampler(renderer, gBuffer.parameters.mipLevels, true)
				val shadowSampler = TextureSampler(renderer, shadow.parameters.mipLevels, false)
				val aoSampler = TextureSampler(renderer, ao.parameters.mipLevels, false)
				val lightingSampler = TextureSampler(renderer, lighting.parameters.mipLevels, false)
				val transparentSampler = TextureSampler(renderer, transparentComposite.parameters.mipLevels, false)
				val motionBlurSampler = TextureSampler(renderer, motionBlur.parameters.mipLevels, false)

		val aoModule = Module(parameters {
			name = "prefab-ao"
			+ao
			blend = false
			vertex = fullscreenVertex
			fragment = aoFragment
			depth = 0
			color = ao.parameters.colorAttachments
			textureResolver = { tex ->
				when (tex.name) {
					"gPositionDepth" -> fromViews(listOf(gBuffer.imageViewArray[2]), tex.name, gBufferSampler)
					"gNormalMetallic" -> fromViews(listOf(gBuffer.imageViewArray[1]), tex.name, gBufferSampler)
					else -> null
				}
			}
		}).pointer()
		ao += "ao" to aoModule
		val aoQuad = aoModule.ensureFullscreenTriangle("aoQuad")
		aoQuad.seedDefaultAoState(scene)

		val lightingModule = Module(parameters {
			name = "prefab-lighting"
			+lighting
			blend = false
			vertex = fullscreenVertex
			fragment = if (virtualShadows != null) withVirtualShadows(lightingFragment) else if (crosslight != null) withCrosslight(lightingFragment) else lightingFragment
			depth = 0
			color = lighting.parameters.colorAttachments
			textureResolver = { tex ->
				when (tex.name) {
					"gAlbedoRoughness" -> fromViews(listOf(gBuffer.imageViewArray[0]), tex.name, gBufferSampler)
					"gNormalMetallic" -> fromViews(listOf(gBuffer.imageViewArray[1]), tex.name, gBufferSampler)
					"gPositionDepth" -> fromViews(listOf(gBuffer.imageViewArray[2]), tex.name, gBufferSampler)
					"shadowMap" -> (shadow.depthSampledImageView ?: shadow.depthImageView)?.let {
						fromViews(listOf(it), tex.name, shadowSampler)
					}
						"aoTex" -> fromViews(listOf(ao.imageViewArray[0]), tex.name, aoSampler)
						"gMotionMaterial" -> fromViews(listOf(gBuffer.imageViewArray[3]), tex.name, gBufferSampler)
						"environmentTex" -> {
						val environment = scene.environmentTexture ?: LoadedTexture.stubTexture(renderer, floatArrayOf(0f, 0f, 0f, 1f)).also {
							it.transferNow()
						}
						val sampler = environment.defaultSampler ?: environment.setDefaultSampler(
							addressModeU = VK_SAMPLER_ADDRESS_MODE_REPEAT,
							addressModeV = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE
						)
						fromViews(listOf(environment), tex.name, sampler)
					}
					else -> null
				}
			}
		}).pointer()
				lighting += "lighting" to lightingModule
				val lightingQuad = lightingModule.ensureFullscreenTriangle("lightingQuad")
				lightingQuad.seedDefaultLightingState(scene)

				val lightsBuffer = defaultBuffer(name = "fabricateLights") {
					perFrame = true
					size = (DEFAULT_MAX_LIGHTS * 4).vec4s
				}.toBuffer(renderer)
				if (lightingQuad.push.offsets.containsKey("lightBuffer")) {
					lightingQuad.push.bind("lightBuffer") { lightsBuffer }
				}
				if (lightingQuad.push.offsets.containsKey("lightCount")) {
					lightingQuad.push["lightCount"] = 0
				}

				val transparentCopyModule = Module(parameters {
					name = "prefab-transparent-copy"
					+transparentComposite
					blend = false
					vertex = fullscreenVertex
					fragment = copyFragment
					depth = 0
					color = transparentComposite.parameters.colorAttachments
					textureResolver = { tex ->
						when (tex.name) {
							"sourceTex" -> fromViews(listOf(lighting.imageViewArray[0]), tex.name, lightingSampler)
							else -> null
						}
					}
				}).pointer()
				transparentComposite += "copy-lighting" to transparentCopyModule
				transparentCopyModule.ensureFullscreenTriangle("transparentCopyQuad")

				val transparentModule = Module(parameters {
					name = "prefab-transparent"
					+transparentComposite
					blend = true
					srcColor = VK_BLEND_FACTOR_SRC_ALPHA
					dstColor = VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA
					srcAlpha = VK_BLEND_FACTOR_ONE
					dstAlpha = VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA
					vertex = transparentVertex
					fragment = transparentFragment
					depth = 0
					color = transparentComposite.parameters.colorAttachments
					textureResolver = { tex ->
						when (tex.name) {
							"gPositionDepth" -> fromViews(listOf(gBuffer.imageViewArray[2]), tex.name, gBufferSampler)
							"aoTex" -> fromViews(listOf(ao.imageViewArray[0]), tex.name, aoSampler)
							else -> null
						}
					}
				}).pointer()
				transparentComposite += "transparent" to transparentModule

				val motionBlurModule = Module(parameters {
					name = "prefab-motion-blur"
					+motionBlur
					blend = false
					vertex = fullscreenVertex
					fragment = motionBlurFragment
					depth = 0
					color = motionBlur.parameters.colorAttachments
					textureResolver = { tex ->
						when (tex.name) {
							"sourceTex" -> fromViews(listOf(transparentComposite.imageViewArray[0]), tex.name, transparentSampler)
							"motionTex" -> fromViews(listOf(gBuffer.imageViewArray[3]), tex.name, gBufferSampler)
							"gPositionDepth" -> fromViews(listOf(gBuffer.imageViewArray[2]), tex.name, gBufferSampler)
							else -> null
						}
					}
				}).pointer()
				motionBlur += "motion-blur" to motionBlurModule
				val motionBlurQuad = motionBlurModule.ensureFullscreenTriangle("motionBlurQuad")
				motionBlurQuad.seedDefaultMotionBlurState(scene)

				val antiAliasModule = Module(parameters {
					name = "prefab-anti-alias"
					+antiAlias
					blend = false
					vertex = fullscreenVertex
				fragment = fxaaFragment
				depth = 0
					color = antiAlias.parameters.colorAttachments
					textureResolver = { tex ->
						when (tex.name) {
							"sourceTex" -> fromViews(listOf(motionBlur.imageViewArray[0]), tex.name, motionBlurSampler)
							else -> null
						}
					}
				}).pointer()
				antiAlias += "anti-alias" to antiAliasModule
			val antiAliasQuad = antiAliasModule.ensureFullscreenTriangle("antiAliasQuad")
			antiAliasQuad.seedDefaultAntiAliasState(scene)

			gBufferModule.seedDefaultCameraUniforms(scene)
			aoModule.seedDefaultCameraUniforms(scene)
			transparentModule.seedDefaultCameraUniforms(scene)
			shadowModule.seedDefaultLightUniforms(scene)
			lightingModule.seedDefaultLightUniforms(scene)
			transparentModule.seedDefaultLightUniforms(scene)

				val postStack = FabricatePostStack(
					input = transparentComposite,
					initial = listOf(
						FabricatePostEffect(FabricateFrameGraph.PASS_MOTION_BLUR.removePrefix("std-"), motionBlur, motionBlurModule, FabricatePostEffect.Kind.MOTION_BLUR),
						FabricatePostEffect(FabricateFrameGraph.PASS_ANTI_ALIAS.removePrefix("std-"), antiAlias, antiAliasModule, FabricatePostEffect.Kind.FXAA)
					)
				)
				val bundle = Bundle(gBuffer, shadow, ao, lighting, transparentComposite, motionBlur, antiAlias, gBufferModule, shadowModule, aoModule, lightingModule, transparentCopyModule, transparentModule, motionBlurModule, antiAliasModule, scene, postStack = postStack)
				bundle.lightsBuffer = lightsBuffer
				if (crosslight != null) {
					bundle.crosslightShadows = crosslight
					if (lightingQuad.push.offsets.containsKey("hullData")) {
						lightingQuad.push.bind("hullData") { crosslight.hullData }
					}
				}
				if (virtualShadows != null) {
					bundle.virtualShadows = virtualShadows
					bundle.virtualShadowClearMesh = vsmClearMesh
					if (lightingQuad.push.offsets.containsKey("vsmPageTable")) {
						lightingQuad.push.bind("vsmPageTable") { virtualShadows.pageTable }
						lightingQuad.push.bind("vsmMarks") { virtualShadows.marks }
						lightingQuad.push["vsmMode"] = 1
					}
				}
				bundle.applyRenderProfile(bundle.sceneGraph.renderProfile)
				return bundle
			}

	/**
	 * [source] with the virtual-shadow-map paths (`#ifdef FIELD_VSM`) switched on. The built-in
	 * shadow and lighting shaders carry both paths; a bundle without a virtual shadow map compiles
	 * them without, so its push constants carry no page-table references to leave unassigned.
	 */
	internal fun withVirtualShadows(source: String): String =
		source.replaceFirst("#version 450", "#version 450\n#define FIELD_VSM 1")

	/** [source] with the Crosslight Hull paths (`#ifdef FIELD_HULL`) switched on. */
	internal fun withCrosslight(source: String): String =
		source.replaceFirst("#version 450", "#version 450\n#define FIELD_HULL 1")

	/** Quick fullscreen triangle helper to avoid having to allocate vertex buffers for post passes. */
	fun ModulePointer.ensureFullscreenTriangle(name: String = "fullscreen"): Mesh {
		val existing = current.meshes[name]
		if (existing != null) return existing

		val mesh = Mesh(current.parameters.renderer, this)
		mesh.resize(3, 0, this)
		current.meshes[name] = mesh
		return mesh
	}

	/**
	 * Build a mesh wired for vertex-pulling: creates per-frame position/normal buffers and writes
	 * their GPU addresses into the mesh push constants. Buffers are host-visible + addressable so
	 * you can stream data each frame using `DynamicallyWriteable` semantics.
	 */
		data class PullingMesh(
		val mesh: Mesh,
		val position: FrameBufferGroup,
		val normal: FrameBufferGroup,
		val uv: FrameBufferGroup? = null,
		val tangent: FrameBufferGroup? = null
	) {
		fun setVertexCount(vertexCount: Int): PullingMesh {
			require(vertexCount >= 0) { "vertexCount must be non-negative" }
			mesh.resize(vertexCount, 0, mesh.inside)
			return this
		}

		fun syncVertexCountFromPositionCursor(strideScalars: Int = 4): PullingMesh {
			require(strideScalars > 0) { "strideScalars must be positive" }
			return setVertexCount(position.cursor / strideScalars)
		}

		fun setModel(model: Matrix4f): PullingMesh {
			mesh.setModelMatrix(model)
			return this
		}

		fun bindModel(model: () -> Matrix4f): PullingMesh {
			mesh.bindModelMatrix(model)
			return this
		}
	}

	fun ModulePointer.makePullingMesh(
		name: String = "pulling-mesh",
		maxVertices: Int = 10,
		renderer: Renderer = current.parameters.renderer,
		positionBuffer: FrameBufferGroup? = null,
		normalBuffer: FrameBufferGroup? = null
	): PullingMesh {
		val mesh = Mesh(renderer, this)
		mesh.resize(0, 0, this) // no vertex inputs; we pull from SSBOs

		val position = positionBuffer ?: defaultBuffer(name="positionBuffer") {
			perFrame = true
			size = maxVertices.vec4s
		}.buffer

		val normal = normalBuffer ?: defaultBuffer(name="normalBuffer") {
			perFrame = true
			size = maxVertices.vec4s
		}.buffer

		mesh.push.bind("positionBuffer") { position }
		mesh.push.bind("normalBuffer") { normal }
		mesh.seedDefaultSurfaceState()

			current.meshes[name] = mesh
			return PullingMesh(mesh, position, normal)
	}

	fun ModulePointer.makeTexturedPullingMesh(
		name: String = "textured-pulling-mesh",
		maxVertices: Int = 10,
		renderer: Renderer = current.parameters.renderer,
		positionBuffer: FrameBufferGroup? = null,
		normalBuffer: FrameBufferGroup? = null
	): PullingMesh {
		val mesh = Mesh(renderer, this)
		mesh.resize(0, 0, this)

		val position = positionBuffer ?: defaultBuffer(name = "positionBuffer") {
			perFrame = true
			size = maxVertices.vec4s
		}.buffer

		val normal = normalBuffer ?: defaultBuffer(name = "normalBuffer") {
			perFrame = true
			size = maxVertices.vec4s
		}.buffer

		val uv = defaultBuffer(name = "uvBuffer") {
			perFrame = true
			size = maxVertices.vec4s
		}.buffer

		val tangent = defaultBuffer(name = "tangentBuffer") {
			perFrame = true
			size = maxVertices.vec4s
		}.buffer

		mesh.push.bind("positionBuffer") { position }
		mesh.push.bind("normalBuffer") { normal }
		mesh.push.bind("uvBuffer") { uv }
		mesh.push.bind("tangentBuffer") { tangent }
		mesh.seedDefaultSurfaceState()

		current.meshes[name] = mesh
		return PullingMesh(mesh, position, normal, uv, tangent)
	}

	private fun Structure.seedDefault(name: String, value: () -> Any) {
		if (offsets.containsKey(name) && name !in values && name !in bindings) {
			set(name, value())
		}
	}

	private fun debugGrid(bounds: Rect, count: Int, columns: Int, gap: Double): List<Rect> {
		val rows = ((count + columns - 1) / columns).coerceAtLeast(1)
		val totalGapX = gap * (columns - 1)
		val totalGapY = gap * (rows - 1)
		val cellWidth = ((bounds.w - totalGapX) / columns).coerceAtLeast(1.0)
		val cellHeight = ((bounds.h - totalGapY) / rows).coerceAtLeast(1.0)

		return List(count) { index ->
			val col = index % columns
			val row = index / columns
			Rect(
				x = bounds.x + col * (cellWidth + gap),
				y = bounds.y + (rows - row - 1) * (cellHeight + gap),
				w = cellWidth,
				h = cellHeight
			)
		}
	}

	private fun RenderToTexture.blitDepthToScreen(
		renderer: Renderer = this.renderer,
		target: RenderTarget = renderer.renderList,
		name: String,
		viewport: Rect? = null
	): ModulePointer {
		val depthView = requireNotNull(depthSampledImageView ?: depthImageView) {
			"RenderToTexture $name has no depth image to blit"
		}
		val sampler = TextureSampler(renderer, 1, false)

		val module = Module(parameters(renderer) {
			this.name = name
			color = 1
			depth = 1
			depthFormat = Options.defaultDepthFormat
			depthTest = false
			blend = false
			imageFormat = renderer.windowContext(target.windowIndex).swapChain.surfaceFormat.imageFormat
			this.viewport = viewport
			vertex = fullscreenVertex
			fragment = depthBlitFragment
			textureResolver = { tex ->
				if (tex.name == "sourceTex") fromViews(listOf(depthView), tex.name, sampler) else null
			}
		}).pointer()

		val mesh = Mesh(renderer, module)
		mesh.resize(3, 0, module)
		module.current.meshes[name] = mesh
		target += name to module
		return module
	}

	private fun RenderToTexture.blitMotionToScreen(
		renderer: Renderer = this.renderer,
		target: RenderTarget = renderer.renderList,
		attachment: Int,
		name: String,
		viewport: Rect? = null,
		scale: Float = 12f
	): ModulePointer {
		require(attachment in imageViewArray.indices) {
			"RenderToTexture $name attachment $attachment is out of range (attachments=${imageViewArray.size})"
		}
		val sourceView = imageViewArray[attachment]
		val sampler = TextureSampler(renderer, parameters.mipLevels, false)

		val module = Module(parameters(renderer) {
			this.name = name
			color = 1
			depth = 1
			depthFormat = Options.defaultDepthFormat
			depthTest = false
			blend = false
			imageFormat = renderer.windowContext(target.windowIndex).swapChain.surfaceFormat.imageFormat
			this.viewport = viewport
			vertex = fullscreenVertex
			fragment = motionBlitFragment
			textureResolver = { tex ->
				if (tex.name == "sourceTex") fromViews(listOf(sourceView), tex.name, sampler) else null
			}
		}).pointer()

		val mesh = Mesh(renderer, module)
		mesh.resize(3, 0, module)
		if (mesh.push.offsets.containsKey("scale")) {
			mesh.push["scale"] = scale
		}
		module.current.meshes[name] = mesh
		target += name to module
		return module
	}

	private fun Structure.seedDefaultBinding(name: String, value: () -> Any) {
		if (offsets.containsKey(name) && name !in values && name !in bindings) {
			bind(name, value)
		}
	}

	private class FrameStableHistory<T>(
		private val renderer: Renderer,
		initialSource: () -> T,
		private val copier: (T) -> T
	) {
		private var currentSource: () -> T = initialSource
		private var initialized = false
		private var lastFrameSeen = Long.MIN_VALUE
		private var previousValue: T? = null
		private var currentValue: T? = null

		@Synchronized
		fun source(source: () -> T) {
			currentSource = source
		}

		@Synchronized
		private fun advanceToCurrentFrame() {
			val frame = renderer.frameCounter
			if (!initialized) {
				val initial = copier(currentSource())
				previousValue = copier(initial)
				currentValue = copier(initial)
				lastFrameSeen = frame
				initialized = true
			} else if (frame != lastFrameSeen) {
				previousValue = copier(currentValue ?: copier(currentSource()))
				currentValue = copier(currentSource())
				lastFrameSeen = frame
			}
		}

		@Synchronized
		fun current(): T {
			advanceToCurrentFrame()
			return copier(currentValue ?: copier(currentSource()))
		}

		@Synchronized
		fun previous(): T {
			advanceToCurrentFrame()
			return copier(previousValue ?: copier(currentSource()))
		}
	}

	private class ModelMotionState(renderer: Renderer) {
		private val history = FrameStableHistory(renderer, { Matrix4f().identity() }) { Matrix4f(it) }

		fun set(source: () -> Matrix4f) {
			history.source { Matrix4f(source()) }
		}

		fun current(): Matrix4f = history.current()
		fun previous(): Matrix4f = history.previous()
	}

	private val modelMotionStates = WeakHashMap<Mesh, ModelMotionState>()

	private fun Mesh.installModelBindings(source: () -> Matrix4f): Mesh {
		if (push.offsets.isEmpty()) {
			initializePushConstantsFromModule(inside)
		}
		val state = modelMotionStates.getOrPut(this) { ModelMotionState(renderer) }
		state.set(source)
		if (push.offsets.containsKey("model")) {
			push.bind("model") { state.current() }
		}
		if (push.offsets.containsKey("prevModel")) {
			push.bind("prevModel") { state.previous() }
		}
		return this
	}

	private fun Mesh.seedDefaultSurfaceState(): Mesh {
		installModelBindings { Matrix4f().identity() }
		push.seedDefault("baseColor") { Vector4f(DEFAULT_BASE_COLOR) }
		push.seedDefault("metallic") { DEFAULT_METALLIC }
		push.seedDefault("roughness") { DEFAULT_ROUGHNESS }
		push.seedDefault("ao") { DEFAULT_MESH_AO }
		push.seedDefault("checkerScale") { DEFAULT_CHECKER_SCALE }
		push.seedDefault("checkerColor") { defaultCheckerColor() }
			push.seedDefault("checkerMix") { DEFAULT_CHECKER_MIX }
			push.seedDefault("emissiveFactor") { Vector4f(0f, 0f, 0f, 1f) }
			push.seedDefault("clearcoatFactor") { 0f }
			push.seedDefault("clearcoatRoughness") { 0f }
			push.seedDefault("uvTransform") { Vector4f(0f, 0f, 1f, 1f) }
			push.seedDefault("hasNormalMap") { 0f }
				push.seedDefault("hasMetallicRoughnessMap") { 0f }
				push.seedDefault("hasOcclusionMap") { 0f }
				push.seedDefault("hasEmissiveMap") { 0f }
				push.seedDefault("hasClearcoatMap") { 0f }
				push.seedDefault("mapFlags") { 0f }
				return this
			}

	private fun Mesh.setModelMatrix(model: Matrix4f): Mesh {
		return installModelBindings { Matrix4f(model) }
	}

	private fun Mesh.bindModelMatrix(model: () -> Matrix4f): Mesh {
		return installModelBindings { Matrix4f(model()) }
	}

	private fun Mesh.seedDefaultAoState(scene: SceneDefaults): Mesh {
		push.seedDefaultBinding("radius") { scene.aoRadius }
		push.seedDefaultBinding("bias") { scene.aoBias }
		push.seedDefaultBinding("intensity") { scene.aoIntensity }
		return this
	}

		private fun Mesh.seedDefaultLightingState(scene: SceneDefaults): Mesh {
			push.seedDefaultBinding("cameraPos") { Vector3f(scene.camera.at) }
			push.seedDefaultBinding("shadowStrength") { scene.shadowStrength }
			push.seedDefaultBinding("ambientColor") { Vector3f(scene.ambientColor) }
			push.seedDefaultBinding("aoStrength") { scene.aoStrength }
				push.seedDefaultBinding("shadowSoftness") { scene.shadowSoftness }
				push.seedDefaultBinding("environmentStrength") { scene.environmentStrength }
				push.seedDefaultBinding("environmentRotation") { scene.environmentRotation }
				push.seedDefaultBinding("backgroundColor") { Vector3f(scene.backgroundColor) }
				push.seedDefaultBinding("showEnvBackground") { if (scene.showEnvironmentBackground) 1f else 0f }
				push.seedDefaultBinding("envBackgroundIntensity") { scene.environmentBackgroundIntensity }
				return this
			}

			private fun Mesh.seedDefaultAntiAliasState(scene: SceneDefaults): Mesh {
				push.seedDefaultBinding("aaBlend") { scene.aaBlend }
				push.seedDefaultBinding("edgeThreshold") { scene.fxaaEdgeThreshold }
				push.seedDefaultBinding("edgeThresholdMin") { scene.fxaaEdgeThresholdMin }
				push.seedDefaultBinding("spanMax") { scene.fxaaSpanMax }
				return this
			}

			private fun Mesh.seedDefaultMotionBlurState(scene: SceneDefaults): Mesh {
				push.seedDefaultBinding("strength") { scene.motionBlurStrength }
				push.seedDefaultBinding("clampRadius") { scene.motionBlurClamp }
				push.seedDefaultBinding("depthReject") { scene.motionBlurDepthReject }
				return this
			}

	private fun ModulePointer.seedDefaultCameraUniforms(scene: SceneDefaults) {
		current.liveUniformStructures["Camera"]?.let { camera ->
			val renderer = current.parameters.renderer
			val viewHistory = FrameStableHistory(renderer, { Matrix4f(scene.camera.modelView()) }) { Matrix4f(it) }
			val projHistory = FrameStableHistory(renderer, { Matrix4f(scene.projection.evaluateUniform()) }) { Matrix4f(it) }
			val cameraPosHistory = FrameStableHistory(renderer, { Vector3f(scene.camera.at) }) { Vector3f(it) }
			camera.seedDefaultBinding("view") { viewHistory.current() }
			camera.seedDefaultBinding("proj") { projHistory.current() }
			camera.seedDefaultBinding("prevView") { viewHistory.previous() }
			camera.seedDefaultBinding("prevProj") { projHistory.previous() }
			camera.seedDefaultBinding("cameraPos") { cameraPosHistory.current() }
            camera.seedDefaultBinding("rasterJitterNdc") { scene.rasterJitterNdc }
		}
	}

	private fun ModulePointer.seedDefaultLightUniforms(scene: SceneDefaults) {
		current.liveUniformStructures["LightData"]?.let { light ->
			light.seedDefaultBinding("lightViewProj") { scene.lightViewProjection() }
			light.seedDefaultBinding("lightDir") { Vector3f(scene.lightDirection).normalize() }
			light.seedDefaultBinding("shadowBias") { scene.shadowBias }
			light.seedDefaultBinding("lightColor") { Vector3f(scene.lightColor) }
			light.seedDefaultBinding("lightIntensity") { scene.lightIntensity }
			light.seedDefaultBinding("invViewProj") {
				Matrix4f(scene.projection.evaluateUniform())
					.mul(scene.camera.modelView())
					.invert()
			}
		}
	}

	private val DEFAULT_BASE_COLOR = Vector4f(1f, 0.56f, 0.24f, 1f)
	private val DEFAULT_LIGHT_DIRECTION = Vector3f(-0.35f, -1f, -0.25f)
	private val DEFAULT_LIGHT_COLOR = Vector3f(1f, 0.97f, 0.92f)
	private val DEFAULT_AMBIENT_COLOR = Vector3f(0.08f, 0.09f, 0.11f)
	private const val DEFAULT_METALLIC = 0.08f
	private const val DEFAULT_ROUGHNESS = 0.42f
	private const val DEFAULT_MESH_AO = 1f
	private const val DEFAULT_CHECKER_SCALE = 1f
	private const val DEFAULT_CHECKER_MIX = 0f
	private const val DEFAULT_LIGHT_DISTANCE = 8f
	private const val DEFAULT_LIGHT_INTENSITY = 4f
	private const val DEFAULT_SHADOW_BIAS = 0.0015f
	private const val DEFAULT_SHADOW_EXTENT = 4f
	private const val DEFAULT_SHADOW_NEAR = 0.1f
	private const val DEFAULT_SHADOW_FAR = 24f
	private const val DEFAULT_SHADOW_STRENGTH = 1f
	private const val DEFAULT_SHADOW_SOFTNESS = 1f
	private const val DEFAULT_AO_STRENGTH = 0.6f
	private const val DEFAULT_AO_RADIUS = 0.35f
	private const val DEFAULT_AO_BIAS = 0.02f
	private const val DEFAULT_AO_INTENSITY = 1f
	private const val DEFAULT_MOTION_BLUR_STRENGTH = 1f
	private const val DEFAULT_MOTION_BLUR_CLAMP = 0.03f
	private const val DEFAULT_MOTION_BLUR_DEPTH_REJECT = 0.0025f
	private const val DEFAULT_AA_BLEND = 1f
	private const val DEFAULT_FXAA_EDGE_THRESHOLD = 0.125f
	private const val DEFAULT_FXAA_EDGE_THRESHOLD_MIN = 0.0312f
	private const val DEFAULT_FXAA_SPAN_MAX = 8f
	private const val DEFAULT_MAX_LIGHTS = 64

	private fun defaultCheckerColor(): Vector4f = Vector4f(0f, 0f, 0f, 1f)


	// --- Shader text ---

	// Vertex pulling version (positions + normals) using GL_EXT_buffer_reference.
		private const val gBufferVertex = """
			#version 450
			#extension GL_EXT_buffer_reference : require
			#extension GL_EXT_scalar_block_layout : require

		layout(std430, buffer_reference) readonly buffer VertexPositions {
			vec4 positions[];
		};

		layout(std430, buffer_reference) readonly buffer VertexNormals {
			vec4 normals[];
		};

			layout(set = 0, binding = 0) uniform Camera {
				mat4 view;
				mat4 proj;
				mat4 prevView;
				mat4 prevProj;
				vec3 cameraPos;
                vec2 rasterJitterNdc;
			} uCamera;

			layout(push_constant) uniform ModelData {
				VertexPositions positionBuffer;
				VertexNormals normalBuffer;
				mat4 model;
				mat4 prevModel;
				vec4 baseColor;
				float metallic;
				float roughness;
				float ao;
				float checkerScale;
				vec4 checkerColor;
				float checkerMix;
				vec4 emissiveFactor;
				vec4 uvTransform;
				float hasNormalMap;
				float hasMetallicRoughnessMap;
				float hasOcclusionMap;
				float hasEmissiveMap;
			} push;

			layout(location = 0) out vec3 vWorldPos;
			layout(location = 1) out vec3 vNormal;
			layout(location = 2) out vec2 vUv;
			layout(location = 3) out vec4 vCurrentClip;
			layout(location = 4) out vec4 vPreviousClip;

			void main() {
				vec3 pos = push.positionBuffer.positions[gl_VertexIndex].xyz;
				vec3 nrm = push.normalBuffer.normals[gl_VertexIndex].xyz;

				vec4 worldPos = push.model * vec4(pos, 1.0);
				vec4 prevWorldPos = push.prevModel * vec4(pos, 1.0);
				vWorldPos = worldPos.xyz;
				vNormal = normalize(mat3(push.model) * nrm);
				vUv = vec2(0.0);
				vCurrentClip = uCamera.proj * uCamera.view * worldPos;
				vPreviousClip = uCamera.prevProj * uCamera.prevView * prevWorldPos;
				gl_Position = vCurrentClip;
                gl_Position.xy += uCamera.rasterJitterNdc * gl_Position.w;
			}
		"""

		private const val gBufferFragment = """
			#version 450
			layout(location = 0) in vec3 vWorldPos;
			layout(location = 1) in vec3 vNormal;
			layout(location = 2) in vec2 vUv;
			layout(location = 3) in vec4 vCurrentClip;
			layout(location = 4) in vec4 vPreviousClip;

			layout(location = 0) out vec4 outAlbedoRoughness;
			layout(location = 1) out vec4 outNormalMetallic;
			layout(location = 2) out vec4 outPositionDepth;
			layout(location = 3) out vec4 outMotionVectors;

			layout(push_constant) uniform ModelData {
				layout(offset = 16) mat4 model;
				layout(offset = 80) mat4 prevModel;
				layout(offset = 144) vec4 baseColor;
				layout(offset = 160) float metallic;
				layout(offset = 164) float roughness;
				layout(offset = 168) float ao;
				layout(offset = 172) float checkerScale;
				layout(offset = 176) vec4 checkerColor;
				layout(offset = 192) float checkerMix;
			} push;

			void main() {
				vec3 n = normalize(vNormal);
				float currentW = max(abs(vCurrentClip.w), 1e-5);
				float previousW = max(abs(vPreviousClip.w), 1e-5);
				vec2 currentUv = (vCurrentClip.xy / currentW) * vec2(0.5, -0.5) + vec2(0.5);
				vec2 previousUv = (vPreviousClip.xy / previousW) * vec2(0.5, -0.5) + vec2(0.5);
				vec2 motion = currentUv - previousUv;
				vec3 albedo = push.baseColor.rgb;
				if (push.checkerMix > 0.0) {
					float checkerMask = mod(floor(vWorldPos.x * push.checkerScale) + floor(vWorldPos.z * push.checkerScale), 2.0);
					vec3 proceduralChecker = mix(push.baseColor.rgb, push.checkerColor.rgb, checkerMask);
					albedo = mix(push.baseColor.rgb, proceduralChecker, clamp(push.checkerMix, 0.0, 1.0));
				}
				outAlbedoRoughness = vec4(albedo, clamp(push.roughness, 0.04, 1.0));
				outNormalMetallic = vec4(n, clamp(push.metallic, 0.0, 1.0));
				outPositionDepth = vec4(vWorldPos, gl_FragCoord.z);
				outMotionVectors = vec4(motion, 0.0, 1.0);
			}
		"""

		private const val gBufferTexturedVertex = """
			#version 450
			#extension GL_EXT_buffer_reference : require
			#extension GL_EXT_scalar_block_layout : require

			layout(std430, buffer_reference) readonly buffer VertexPositions {
				vec4 positions[];
			};

			layout(std430, buffer_reference) readonly buffer VertexNormals {
				vec4 normals[];
			};

			layout(std430, buffer_reference) readonly buffer VertexUvs {
				vec4 uvs[];
			};

			layout(std430, buffer_reference) readonly buffer VertexTangents {
				vec4 tangents[];
			};

			layout(set = 0, binding = 0) uniform Camera {
				mat4 view;
				mat4 proj;
				mat4 prevView;
				mat4 prevProj;
				vec3 cameraPos;
                vec2 rasterJitterNdc;
			} uCamera;

			layout(push_constant) uniform ModelData {
				layout(offset = 0) VertexPositions positionBuffer;
				layout(offset = 8) VertexNormals normalBuffer;
				layout(offset = 16) VertexUvs uvBuffer;
				layout(offset = 24) VertexTangents tangentBuffer;
				layout(offset = 32) mat4 model;
				layout(offset = 96) mat4 prevModel;
				layout(offset = 160) vec4 baseColor;
				layout(offset = 176) float metallic;
				layout(offset = 180) float roughness;
				layout(offset = 184) float ao;
				layout(offset = 188) float checkerScale;
				layout(offset = 192) vec4 checkerColor;
				layout(offset = 208) float checkerMix;
				layout(offset = 240) vec4 uvTransform;
			} push;

			layout(location = 0) out vec3 vWorldPos;
			layout(location = 1) out vec3 vNormal;
			layout(location = 2) out vec2 vUv;
			layout(location = 3) out vec4 vCurrentClip;
			layout(location = 4) out vec4 vPreviousClip;
			layout(location = 5) out vec4 vTangent;

			void main() {
				vec3 pos = push.positionBuffer.positions[gl_VertexIndex].xyz;
				vec3 nrm = push.normalBuffer.normals[gl_VertexIndex].xyz;
				vec4 uv = push.uvBuffer.uvs[gl_VertexIndex];
				vec4 tangent = push.tangentBuffer.tangents[gl_VertexIndex];

				vec4 worldPos = push.model * vec4(pos, 1.0);
				vec4 prevWorldPos = push.prevModel * vec4(pos, 1.0);
				vWorldPos = worldPos.xyz;
				vNormal = normalize(mat3(push.model) * nrm);
				// glTF UV space; each map applies the material's transform itself (uvOf in the fragment shader).
				vUv = vec2(uv.x, 1.0 - uv.y);
				vCurrentClip = uCamera.proj * uCamera.view * worldPos;
				vPreviousClip = uCamera.prevProj * uCamera.prevView * prevWorldPos;
				vTangent = vec4(normalize(mat3(push.model) * tangent.xyz), tangent.w);
				gl_Position = vCurrentClip;
                gl_Position.xy += uCamera.rasterJitterNdc * gl_Position.w;
			}
		"""

		private const val gBufferTexturedFragment = """
			#version 450
			layout(location = 0) in vec3 vWorldPos;
			layout(location = 1) in vec3 vNormal;
			layout(location = 2) in vec2 vUv;
			layout(location = 3) in vec4 vCurrentClip;
			layout(location = 4) in vec4 vPreviousClip;
			layout(location = 5) in vec4 vTangent;

			layout(set = 0, binding = 1) uniform sampler2D baseColorTex;
			layout(set = 0, binding = 2) uniform sampler2D normalTex;
			layout(set = 0, binding = 3) uniform sampler2D metallicRoughnessTex;
			layout(set = 0, binding = 4) uniform sampler2D occlusionTex;
				layout(set = 0, binding = 5) uniform sampler2D emissiveTex;
				layout(set = 0, binding = 6) uniform sampler2D clearcoatTex;

			layout(location = 0) out vec4 outAlbedoRoughness;
			layout(location = 1) out vec4 outNormalMetallic;
			layout(location = 2) out vec4 outPositionDepth;
			layout(location = 3) out vec4 outMotionVectors;

			layout(push_constant) uniform ModelData {
				layout(offset = 32) mat4 model;
				layout(offset = 96) mat4 prevModel;
				layout(offset = 160) vec4 baseColor;
				layout(offset = 176) float metallic;
				layout(offset = 180) float roughness;
				layout(offset = 184) float ao;
				layout(offset = 188) float checkerScale;
				layout(offset = 192) vec4 checkerColor;
					layout(offset = 208) float checkerMix;
					layout(offset = 224) vec4 emissiveFactor;
					// Packed into the 212..223 gap so the block ends at 224. It used to run to 288,
					// over the 256 bytes KosmicKrisp allows (MoltenVK allows 4096), and failed
					// vkCreatePipelineLayout there. mapFlags bits, set by applyFabricateMaterial:
					// 1 normal, 2 metallic-roughness, 4 occlusion, 8 emissive, 16 clearcoat; then which maps
					// sample through uvTransform: 32 base colour, 64 normal, 128 metallic-roughness,
					// 256 occlusion, 512 emissive, 1024 clearcoat.
					layout(offset = 212) float clearcoatFactor;
					layout(offset = 216) float clearcoatRoughness;
					layout(offset = 220) float mapFlags;
					layout(offset = 240) vec4 uvTransform;
				} push;

				bool hasMap(uint bit) { return (uint(push.mapFlags + 0.5) & bit) != 0u; }
				// A map's UV: transformed (KHR_texture_transform's offset and scale) when its bit says so.
				vec2 uvOf(uint bit) { return hasMap(bit) ? vUv * push.uvTransform.zw + push.uvTransform.xy : vUv; }

					vec3 mappedNormal(vec3 baseNormal) {
						vec3 n = normalize(baseNormal);
						if (!hasMap(1u)) return n;
						vec2 normalUv = uvOf(64u);
						vec3 mapNormal = texture(normalTex, normalUv).xyz * 2.0 - 1.0;
						mapNormal.xy *= 1.45;
						if (abs(vTangent.w) > 0.5 && dot(vTangent.xyz, vTangent.xyz) > 1e-8) {
							vec3 t = normalize(vTangent.xyz - n * dot(vTangent.xyz, n));
							vec3 b = normalize(cross(n, t) * -vTangent.w);
							return normalize(mat3(t, b, n) * mapNormal);
						}
						vec3 q0 = dFdx(vWorldPos);
						vec3 q1 = dFdy(vWorldPos);
						vec2 st0 = dFdx(normalUv);
						vec2 st1 = dFdy(normalUv);
						vec3 q1perp = cross(q1, n);
						vec3 q0perp = cross(n, q0);
						vec3 t = q1perp * st0.x + q0perp * st1.x;
						vec3 b = q1perp * st0.y + q0perp * st1.y;
						float det = max(dot(t, t), dot(b, b));
						if (det < 1e-12) return n;
						return normalize(mat3(t * inversesqrt(det), b * inversesqrt(det), n) * mapNormal);
					}

				void main() {
				vec3 n = mappedNormal(normalize(vNormal));
				float currentW = max(abs(vCurrentClip.w), 1e-5);
				float previousW = max(abs(vPreviousClip.w), 1e-5);
				vec2 currentUv = (vCurrentClip.xy / currentW) * vec2(0.5, -0.5) + vec2(0.5);
				vec2 previousUv = (vPreviousClip.xy / previousW) * vec2(0.5, -0.5) + vec2(0.5);
				vec2 motion = currentUv - previousUv;
				vec4 texel = texture(baseColorTex, uvOf(32u));
				vec3 albedo = texel.rgb * push.baseColor.rgb;
					float roughness = push.roughness;
					float metallic = push.metallic;
						if (hasMap(2u)) {
							vec4 mr = texture(metallicRoughnessTex, uvOf(128u));
							roughness *= mr.g;
							metallic *= mr.b;
						}
						if (hasMap(4u)) {
							float occlusion = texture(occlusionTex, uvOf(256u)).r;
							albedo *= mix(1.0, occlusion, clamp(push.ao, 0.0, 1.0));
						}
						if (hasMap(8u)) {
							albedo += texture(emissiveTex, uvOf(512u)).rgb * push.emissiveFactor.rgb;
						}
						float clearcoat = clamp(push.clearcoatFactor, 0.0, 1.0);
						if (hasMap(16u)) {
							clearcoat *= texture(clearcoatTex, uvOf(1024u)).r;
						}
						float clearcoatRoughness = clamp(push.clearcoatRoughness, 0.0, 1.0);
					if (push.checkerMix > 0.0) {
						float checkerMask = mod(floor(vWorldPos.x * push.checkerScale) + floor(vWorldPos.z * push.checkerScale), 2.0);
						vec3 proceduralChecker = mix(albedo, push.checkerColor.rgb, checkerMask);
						albedo = mix(albedo, proceduralChecker, clamp(push.checkerMix, 0.0, 1.0));
					}
				outAlbedoRoughness = vec4(albedo, clamp(roughness, 0.04, 1.0));
					outNormalMetallic = vec4(n, clamp(metallic, 0.0, 1.0));
					outPositionDepth = vec4(vWorldPos, gl_FragCoord.z);
					outMotionVectors = vec4(motion, clearcoat, clearcoatRoughness);
				}
		"""

	internal const val shadowVertex = """
		#version 450
		#extension GL_EXT_buffer_reference : require
		#extension GL_EXT_scalar_block_layout : require

		layout(std430, buffer_reference) readonly buffer VertexPositions {
			vec4 positions[];
		};

		#ifdef FIELD_VSM
		layout(std430, buffer_reference) readonly buffer VsmRenderList {
			int data[];
		};
		#endif

		#ifdef FIELD_HULL
		layout(std430, buffer_reference) readonly buffer HullData {
			float data[];
		};
		#endif

		layout(push_constant) uniform ModelData {
			VertexPositions positionBuffer;
			mat4 model;
			vec4 baseColor;
			float metallic;
			float roughness;
			float ao;
			#ifdef FIELD_VSM
			VsmRenderList vsmPages;
			int vsmMode;
			#endif
			#ifdef FIELD_HULL
			HullData hullData;
			int hullMode;
			#endif
		} push;

		layout(set = 0, binding = 5) uniform LightData {
			mat4 lightViewProj;
			vec3 lightDir;
			float shadowBias;
			vec3 lightColor;
			float lightIntensity;
		} uLight;

		layout(location = 0) out vec2 vPageLocal;
		#ifdef FIELD_HULL
		layout(location = 1) flat out vec4 vHullTile;
		layout(location = 2) out float vHullDepth;
		#endif

		void main() {
			vec3 pos = push.positionBuffer.positions[gl_VertexIndex].xyz;
			#ifdef FIELD_HULL
			vHullTile = vec4(0.0);
			vHullDepth = 0.0;
			#endif
			vec4 p = uLight.lightViewProj * push.model * vec4(pos, 1.0);
			vPageLocal = vec2(0.5);
			#ifdef FIELD_VSM
			if (push.vsmMode != 0) {
				// Virtual shadow map: instance i draws into the pool tile of the i-th page to render.
				// Shadow-map uv is (0.5 + 0.5 x, 0.5 - 0.5 y), the mapping the lighting pass samples with.
				// The list's header is (clip pages, pool pages per side, levels); a page is global to its
				// level, which has clip pages << (levels - 1 - level) pages on a side of the light's box.
				ivec2 entry = ivec2(push.vsmPages.data[3 + 2 * gl_InstanceIndex], push.vsmPages.data[4 + 2 * gl_InstanceIndex]);
				int level = entry.x >> 24;
				ivec2 page = ivec2(entry.x & 0xFFF, (entry.x >> 12) & 0xFFF);
				float pages = float(push.vsmPages.data[0] << (push.vsmPages.data[2] - 1 - level));
				int pool = push.vsmPages.data[1];
				vec2 ndc = p.xy / p.w;
				vec2 uv = vec2(0.5 + 0.5 * ndc.x, 0.5 - 0.5 * ndc.y);
				vec2 local = uv * pages - vec2(page);
				vPageLocal = local;
				vec2 puv = (vec2(entry.y % pool, entry.y / pool) + local) / float(pool);
				p.xy = vec2(puv.x * 2.0 - 1.0, 1.0 - puv.y * 2.0) * p.w;
			}
			#endif
			#ifdef FIELD_HULL
			if (push.hullMode != 0) {
				// Crosslight Hull: instance i renders into lit face i's tile of the atlas, projected
				// along the light onto that face's plane (CrosslightHull.write's layout).
				int base = 36 + 28 * gl_InstanceIndex;
				mat4 m;
				for (int c = 0; c < 4; ++c) {
					m[c] = vec4(push.hullData.data[base + 4 * c], push.hullData.data[base + 4 * c + 1],
						push.hullData.data[base + 4 * c + 2], push.hullData.data[base + 4 * c + 3]);
				}
				vec4 tile = vec4(push.hullData.data[base + 16], push.hullData.data[base + 17],
					push.hullData.data[base + 18], push.hullData.data[base + 19]);
				// x, y over w are atlas NDC; z is the depth itself, written per fragment, since a
				// warped face's w is not 1. The tile, in texels, clips the draw to the face's tile.
				vec4 q = m * (push.model * vec4(pos, 1.0));
				vHullDepth = q.z;
				vec2 atlas = vec2(push.hullData.data[base + 24], push.hullData.data[base + 25]);
				vHullTile = vec4(tile.xy * atlas, tile.zw * atlas);
				p = vec4(q.x, q.y, 0.5 * q.w, q.w);
			}
			#endif
			gl_Position = p;
		}
	"""

	private const val shadowFragment = """
		#version 450
		layout(location = 0) in vec2 vPageLocal;
		#ifdef FIELD_HULL
		layout(location = 1) flat in vec4 vHullTile;
		layout(location = 2) in float vHullDepth;
		#endif
		layout(location = 0) out float outDepth;
		void main() {
			// Virtual shadow map: keep each page's draw inside its own pool tile.
			if (any(lessThan(vPageLocal, vec2(0.0))) || any(greaterThan(vPageLocal, vec2(1.0)))) discard;
			#ifdef FIELD_HULL
			// Crosslight Hull: keep each face's draw inside its tile, and write its own depth.
			if (vHullTile.z > 0.0) {
				if (gl_FragCoord.x < vHullTile.x || gl_FragCoord.x > vHullTile.z || gl_FragCoord.y < vHullTile.y || gl_FragCoord.y > vHullTile.w) discard;
				gl_FragDepth = clamp(vHullDepth, 0.0, 1.0);
			} else {
				gl_FragDepth = gl_FragCoord.z;
			}
			outDepth = gl_FragDepth;
			#else
			outDepth = gl_FragCoord.z;
			#endif
		}
	"""

	/**
	 * Clears the pool tiles of a virtual shadow map's pages about to be rendered: six vertices per
	 * instance, a quad over tile `i` of the render list at depth 1 (drawn with depth test ALWAYS).
	 */
	internal const val vsmClearVertex = """
		#version 450
		#extension GL_EXT_buffer_reference : require
		#extension GL_EXT_scalar_block_layout : require

		layout(std430, buffer_reference) readonly buffer VsmRenderList {
			int data[];
		};

		layout(push_constant) uniform ClearData {
			VsmRenderList vsmPages;
			int vsmMode;
		} push;

		layout(location = 0) out vec2 vPageLocal;

		void main() {
			const vec2 corners[6] = vec2[](vec2(0, 0), vec2(1, 0), vec2(1, 1), vec2(0, 0), vec2(1, 1), vec2(0, 1));
			vec2 c = corners[gl_VertexIndex % 6];
			int physical = push.vsmPages.data[4 + 2 * gl_InstanceIndex];
			int pool = push.vsmPages.data[1];
			vec2 puv = (vec2(physical % pool, physical / pool) + c) / float(pool);
			vPageLocal = vec2(0.5);
			gl_Position = vec4(puv.x * 2.0 - 1.0, 1.0 - puv.y * 2.0, 1.0, 1.0);
		}
	"""

	/**
	 * Fullscreen triangle for the passes that *sample* a render target: the g-buffer resolves, the
	 * deferred lighting pass, the copies, motion blur, FXAA and every [Bundle.addShaderEffect] post
	 * pass.
	 *
	 * `vUv` is deliberately **texel-aligned** — `vUv = (0, 0)` is the first row in memory, which is
	 * the top of the picture — and not the GL-style `pos * 0.5 + 0.5`. That is not a matter of
	 * taste. Every target here is rendered through the negative-height viewport (see
	 * `RenderToTexture.setViewportAndScissorArray`), so clip `y = +1` lands at image row 0, and
	 * sampler `v = 0` is also row 0. A pass that wrote `vUv = pos * 0.5 + 0.5` would read `v = 1`
	 * at the row it is writing to `v = 0`, mirroring the image vertically **once per pass** — so
	 * the orientation of the final image depended on the *parity* of the number of post passes.
	 * That is how `fabricate-post-stack-vignette.png`, whose only distinguishing feature is one
	 * extra `addShaderEffect` pass, came to be committed upside down relative to the other eleven
	 * figures on the same docs page.
	 *
	 * Note this is the opposite of what a *procedural* fullscreen shader wants: `StackSLGalleryHarness`
	 * emits GL-style `fragUV = pos` and is right to, because a StackSL program's `uv.y = 0` means
	 * the bottom of the picture and nothing is being sampled. The convention belongs to the use, not
	 * to the fullscreen triangle.
	 */
	private const val fullscreenVertex = """
		#version 450
		layout(location = 0) out vec2 vUv;
		const vec2 positions[3] = vec2[](
			vec2(-1.0, -1.0),
			vec2(3.0, -1.0),
			vec2(-1.0, 3.0)
		);
		void main() {
			vec2 pos = positions[gl_VertexIndex];
			// Texel-aligned: v = 0 at clip y = +1, which the Y-flipped viewport puts at row 0.
			vUv = vec2(pos.x, -pos.y) * 0.5 + 0.5;
			gl_Position = vec4(pos, 0.0, 1.0);
		}
	"""

	private const val copyFragment = """
		#version 450
		layout(location = 0) in vec2 vUv;
		layout(set = 0, binding = 0) uniform sampler2D sourceTex;
		layout(location = 0) out vec4 outColor;

		void main() {
			outColor = texture(sourceTex, vUv);
		}
	"""

	private const val transparentVertex = """
		#version 450
		#extension GL_EXT_buffer_reference : require
		#extension GL_EXT_scalar_block_layout : require

		layout(std430, buffer_reference) readonly buffer VertexPositions {
			vec4 positions[];
		};

		layout(std430, buffer_reference) readonly buffer VertexNormals {
			vec4 normals[];
		};

		layout(set = 0, binding = 0) uniform Camera {
			mat4 view;
			mat4 proj;
			mat4 prevView;
			mat4 prevProj;
			vec3 cameraPos;
		} uCamera;

		layout(push_constant) uniform ModelData {
			VertexPositions positionBuffer;
			VertexNormals normalBuffer;
			mat4 model;
			mat4 prevModel;
			vec4 baseColor;
			float metallic;
			float roughness;
			float ao;
			float checkerScale;
			vec4 checkerColor;
			float checkerMix;
		} push;

		layout(location = 0) out vec3 vWorldPos;
		layout(location = 1) out vec3 vNormal;
		layout(location = 2) out vec2 vScreenUv;

		void main() {
			vec3 pos = push.positionBuffer.positions[gl_VertexIndex].xyz;
			vec3 nrm = push.normalBuffer.normals[gl_VertexIndex].xyz;
			vec4 worldPos = push.model * vec4(pos, 1.0);
			vec4 clip = uCamera.proj * uCamera.view * worldPos;
			vWorldPos = worldPos.xyz;
			vNormal = normalize(mat3(push.model) * nrm);
			float w = max(abs(clip.w), 1e-5);
			vScreenUv = (clip.xy / w) * vec2(0.5, -0.5) + vec2(0.5);
			gl_Position = clip;
		}
	"""

	private const val transparentFragment = """
		#version 450
		layout(location = 0) in vec3 vWorldPos;
		layout(location = 1) in vec3 vNormal;
		layout(location = 2) in vec2 vScreenUv;

		layout(set = 0, binding = 1) uniform sampler2D gPositionDepth;
		layout(set = 0, binding = 2) uniform sampler2D aoTex;

		layout(set = 0, binding = 5) uniform LightData {
			mat4 lightViewProj;
			vec3 lightDir;
			float shadowBias;
			vec3 lightColor;
			float lightIntensity;
		} uLight;

		layout(push_constant) uniform ModelData {
			layout(offset = 16) mat4 model;
			layout(offset = 80) mat4 prevModel;
			layout(offset = 144) vec4 baseColor;
			layout(offset = 160) float metallic;
			layout(offset = 164) float roughness;
			layout(offset = 168) float ao;
			layout(offset = 172) float checkerScale;
			layout(offset = 176) vec4 checkerColor;
			layout(offset = 192) float checkerMix;
		} push;

		layout(location = 0) out vec4 outColor;

		void main() {
			vec2 uv = clamp(vScreenUv, vec2(0.0), vec2(1.0));
			float opaqueDepth = texture(gPositionDepth, uv).a;
			if (opaqueDepth > 1e-5 && gl_FragCoord.z > opaqueDepth + 0.00025) {
				discard;
			}

			vec3 n = normalize(vNormal);
			vec3 l = normalize(-uLight.lightDir);
			float nDotL = max(dot(n, l), 0.0);
			vec3 albedo = push.baseColor.rgb;
			if (push.checkerMix > 0.0) {
				float checkerMask = mod(floor(vWorldPos.x * push.checkerScale) + floor(vWorldPos.z * push.checkerScale), 2.0);
				vec3 proceduralChecker = mix(push.baseColor.rgb, push.checkerColor.rgb, checkerMask);
				albedo = mix(push.baseColor.rgb, proceduralChecker, clamp(push.checkerMix, 0.0, 1.0));
			}
			float ao = mix(1.0, texture(aoTex, uv).r, clamp(push.ao, 0.0, 1.0));
			vec3 ambient = vec3(0.08, 0.09, 0.11) * albedo * ao;
			vec3 lit = ambient + albedo * uLight.lightColor * uLight.lightIntensity * nDotL * 0.25;
			outColor = vec4(lit, clamp(push.baseColor.a, 0.0, 1.0));
		}
	"""

	private const val depthBlitFragment = """
		#version 450
		layout(location = 0) in vec2 vUv;
		layout(set = 0, binding = 0) uniform sampler2D sourceTex;
		layout(location = 0) out vec4 outColor;

		void main() {
			float depth = texture(sourceTex, vUv).r;
			outColor = vec4(vec3(depth), 1.0);
		}
	"""

	private const val motionBlitFragment = """
		#version 450
		layout(location = 0) in vec2 vUv;
		layout(set = 0, binding = 0) uniform sampler2D sourceTex;
		layout(push_constant) uniform MotionDebugPush {
			float scale;
		} push;
		layout(location = 0) out vec4 outColor;

		void main() {
			vec2 motion = texture(sourceTex, vUv).rg;
			float magnitude = clamp(length(motion) * push.scale, 0.0, 1.0);
			vec3 color = vec3(
				0.5 + motion.x * push.scale,
				0.5 + motion.y * push.scale,
				magnitude
			);
			outColor = vec4(clamp(color, 0.0, 1.0), 1.0);
		}
	"""

	private const val motionBlurFragment = """
		#version 450
		layout(location = 0) in vec2 vUv;
		layout(set = 0, binding = 0) uniform sampler2D sourceTex;
		layout(set = 0, binding = 1) uniform sampler2D motionTex;
		layout(set = 0, binding = 2) uniform sampler2D gPositionDepth;

		layout(push_constant) uniform MotionBlurPush {
			float strength;
			float clampRadius;
			float depthReject;
		} push;

		layout(location = 0) out vec4 outColor;

		void main() {
			const int dilationRadius = 4;
			vec2 inverseResolution = 1.0 / vec2(textureSize(sourceTex, 0));
			vec4 center = texture(sourceTex, vUv);
			float centerDepth = texture(gPositionDepth, vUv).a;

			vec2 blurMotion = texture(motionTex, vUv).rg * push.strength;
			float blurDepth = centerDepth;
			float bestMotionLength = length(blurMotion);

			for (int y = -dilationRadius; y <= dilationRadius; ++y) {
				for (int x = -dilationRadius; x <= dilationRadius; ++x) {
					if (x == 0 && y == 0) continue;
					vec2 sampleUv = clamp(vUv + vec2(x, y) * inverseResolution, vec2(0.0), vec2(1.0));
					float sampleDepth = texture(gPositionDepth, sampleUv).a;
					vec2 sampleMotion = texture(motionTex, sampleUv).rg * push.strength;
					float sampleMotionLength = length(sampleMotion);

					bool preferForeground = sampleDepth < blurDepth - push.depthReject;
					bool sameLayerFaster = abs(sampleDepth - blurDepth) <= push.depthReject * 4.0 && sampleMotionLength > bestMotionLength;
					bool seedAnyMotion = bestMotionLength <= 1e-5 && sampleMotionLength > bestMotionLength;

					if (sampleMotionLength > 1e-5 && (preferForeground || sameLayerFaster || seedAnyMotion)) {
						blurMotion = sampleMotion;
						blurDepth = sampleDepth;
						bestMotionLength = sampleMotionLength;
					}
				}
			}

			float motionLength = bestMotionLength;
			if (motionLength <= 1e-5 || push.strength <= 1e-5) {
				outColor = center;
				return;
			}

			float maxRadius = max(push.clampRadius, 1e-5);
			if (motionLength > maxRadius) {
				blurMotion *= maxRadius / motionLength;
				motionLength = maxRadius;
			}

			float centerWeight = max(
				0.15,
				1.0 - smoothstep(push.depthReject, push.depthReject * 4.0 + 1e-6, abs(centerDepth - blurDepth))
			);
			vec3 accum = center.rgb * centerWeight;
			float weightSum = centerWeight;

			for (int i = 1; i <= 4; ++i) {
				float t = float(i) / 4.0;
				float baseWeight = 1.0 - 0.12 * float(i - 1);
				vec2 offset = blurMotion * t;

				vec2 uvA = clamp(vUv - offset, vec2(0.0), vec2(1.0));
				vec2 uvB = clamp(vUv + offset, vec2(0.0), vec2(1.0));

				float depthA = texture(gPositionDepth, uvA).a;
				float depthB = texture(gPositionDepth, uvB).a;
				float depthWeightA = 1.0 - smoothstep(push.depthReject, push.depthReject * 4.0 + 1e-6, abs(depthA - blurDepth));
				float depthWeightB = 1.0 - smoothstep(push.depthReject, push.depthReject * 4.0 + 1e-6, abs(depthB - blurDepth));

				float weightA = baseWeight * depthWeightA;
				float weightB = baseWeight * depthWeightB;

				accum += texture(sourceTex, uvA).rgb * weightA;
				accum += texture(sourceTex, uvB).rgb * weightB;
				weightSum += weightA + weightB;
			}

			outColor = vec4(accum / max(weightSum, 1e-5), center.a);
		}
	"""

			private const val aoFragment = """
				#version 450
			layout(location = 0) in vec2 vUv;
			layout(set = 0, binding = 0) uniform sampler2D gPositionDepth;
			layout(set = 0, binding = 1) uniform sampler2D gNormalMetallic;
		layout(set = 0, binding = 2) uniform Camera {
			mat4 view;
			mat4 proj;
			vec3 cameraPos;
		} uCamera;

		layout(push_constant) uniform AOSettings {
			float radius;
			float bias;
			float intensity;
		} push;

		layout(location = 0) out float outAO;

		const vec3 kernel[16] = vec3[](
			vec3(0.5381, 0.1856, 0.4319),
			vec3(0.1379, 0.2486, 0.4430),
			vec3(0.3371, 0.5679, 0.1057),
			vec3(-0.6999, -0.0451, 0.1019),
			vec3(0.0689, -0.1598, 0.8547),
			vec3(0.0560, 0.0069, 0.1843),
			vec3(-0.0146, 0.1402, 0.0762),
			vec3(0.0100, -0.1924, 0.0344),
			vec3(-0.3577, -0.5301, 0.4358),
			vec3(-0.3169, 0.1063, 0.0158),
			vec3(0.0103, -0.5869, 0.0046),
			vec3(-0.0897, -0.4940, 0.3287),
			vec3(0.7119, -0.0154, 0.0918),
			vec3(-0.0533, 0.0596, 0.5411),
			vec3(0.0352, -0.0631, 0.5460),
			vec3(-0.4776, 0.2847, 0.0271)
		);

		float hash12(vec2 p) {
			vec3 p3 = fract(vec3(p.xyx) * 0.1031);
			p3 += dot(p3, p3.yzx + 33.33);
			return fract((p3.x + p3.y) * p3.z);
		}

		// Clip/NDC -> g-buffer texel coordinates. The Y-flipped viewport puts ndc.y = +1 at row 0,
		// so v runs opposite to ndc.y. Same convention as vUv, which is why the two can be mixed
		// freely below.
		vec2 screenUvFromNdc(vec2 ndc) {
			return vec2(ndc.x * 0.5 + 0.5, 0.5 - ndc.y * 0.5);
		}

		void main() {
			vec2 screenUv = vUv;
			vec4 packedPos = texture(gPositionDepth, screenUv);
			if (packedPos.w <= 1e-5) {
				outAO = 1.0;
				return;
			}

			vec3 worldPos = packedPos.xyz;
			vec3 worldNormal = normalize(texture(gNormalMetallic, screenUv).xyz);
			vec3 fragPos = (uCamera.view * vec4(worldPos, 1.0)).xyz;
			vec3 normal = normalize(mat3(uCamera.view) * worldNormal);

			vec2 noiseSeed = gl_FragCoord.xy;
			vec3 randomVec = normalize(vec3(hash12(noiseSeed), hash12(noiseSeed.yx + 19.19), 0.0));
			vec3 tangent = normalize(randomVec - normal * dot(randomVec, normal));
			vec3 bitangent = cross(normal, tangent);
			mat3 tbn = mat3(tangent, bitangent, normal);

			float occlusion = 0.0;

			for (int i = 0; i < 16; ++i) {
				vec3 sampleDir = normalize(kernel[i]);
				float scale = float(i + 1) / 16.0;
				scale = mix(0.1, 1.0, scale * scale);
				vec3 samplePos = fragPos + (tbn * sampleDir) * (push.radius * scale);

				vec4 clipPos = uCamera.proj * vec4(samplePos, 1.0);
				if (clipPos.w <= 1e-5) continue;

				vec3 ndc = clipPos.xyz / clipPos.w;
				vec2 sampleUv = screenUvFromNdc(ndc.xy);
				if (sampleUv.x < 0.0 || sampleUv.x > 1.0 || sampleUv.y < 0.0 || sampleUv.y > 1.0) continue;

				vec4 samplePacked = texture(gPositionDepth, sampleUv);
				if (samplePacked.w <= 1e-5) continue;

				float sampleDepth = (uCamera.view * vec4(samplePacked.xyz, 1.0)).z;
				float rangeCheck = smoothstep(0.0, 1.0, push.radius / (abs(fragPos.z - sampleDepth) + 1e-4));
				occlusion += (sampleDepth >= samplePos.z + push.bias ? 1.0 : 0.0) * rangeCheck;
			}

			occlusion = clamp(1.0 - (occlusion / 16.0) * push.intensity, 0.0, 1.0);
				outAO = occlusion;
			}
		"""

		private const val fxaaFragment = """
			#version 450
			layout(location = 0) in vec2 vUv;
			layout(set = 0, binding = 0) uniform sampler2D sourceTex;

			layout(push_constant) uniform FxaaPush {
				float aaBlend;
				float edgeThreshold;
				float edgeThresholdMin;
				float spanMax;
			} push;

			layout(location = 0) out vec4 outColor;

			float luma(vec3 rgb) {
				return dot(rgb, vec3(0.299, 0.587, 0.114));
			}

			void main() {
				vec2 inverseResolution = 1.0 / vec2(textureSize(sourceTex, 0));
				vec4 center = texture(sourceTex, vUv);
				if (push.aaBlend <= 1e-5) {
					outColor = center;
					return;
				}

				vec3 rgbNW = texture(sourceTex, vUv + vec2(-1.0, -1.0) * inverseResolution).rgb;
				vec3 rgbNE = texture(sourceTex, vUv + vec2( 1.0, -1.0) * inverseResolution).rgb;
				vec3 rgbSW = texture(sourceTex, vUv + vec2(-1.0,  1.0) * inverseResolution).rgb;
				vec3 rgbSE = texture(sourceTex, vUv + vec2( 1.0,  1.0) * inverseResolution).rgb;
				vec3 rgbM = center.rgb;

				float lumaNW = luma(rgbNW);
				float lumaNE = luma(rgbNE);
				float lumaSW = luma(rgbSW);
				float lumaSE = luma(rgbSE);
				float lumaM = luma(rgbM);

				float lumaMin = min(lumaM, min(min(lumaNW, lumaNE), min(lumaSW, lumaSE)));
				float lumaMax = max(lumaM, max(max(lumaNW, lumaNE), max(lumaSW, lumaSE)));
				float lumaRange = lumaMax - lumaMin;
				float threshold = max(push.edgeThresholdMin, lumaMax * push.edgeThreshold);
				if (lumaRange < threshold) {
					outColor = center;
					return;
				}

				vec2 dir;
				dir.x = -((lumaNW + lumaNE) - (lumaSW + lumaSE));
				dir.y =  ((lumaNW + lumaSW) - (lumaNE + lumaSE));

				float dirReduce = max(
					(lumaNW + lumaNE + lumaSW + lumaSE) * 0.03125,
					push.edgeThresholdMin
				);
				float rcpDirMin = 1.0 / (min(abs(dir.x), abs(dir.y)) + dirReduce);
				dir = clamp(dir * rcpDirMin, vec2(-push.spanMax), vec2(push.spanMax)) * inverseResolution;

				vec3 rgbA = 0.5 * (
					texture(sourceTex, vUv + dir * (1.0 / 3.0 - 0.5)).rgb +
					texture(sourceTex, vUv + dir * (2.0 / 3.0 - 0.5)).rgb
				);
				vec3 rgbB = rgbA * 0.5 + 0.25 * (
					texture(sourceTex, vUv + dir * -0.5).rgb +
					texture(sourceTex, vUv + dir *  0.5).rgb
				);

				float lumaB = luma(rgbB);
				vec3 fxaaColor = ((lumaB < lumaMin) || (lumaB > lumaMax)) ? rgbA : rgbB;
				outColor = vec4(mix(rgbM, fxaaColor, clamp(push.aaBlend, 0.0, 1.0)), center.a);
			}
		"""

		internal const val lightingFragment = """
			#version 450
			#extension GL_EXT_buffer_reference : require
			#extension GL_EXT_scalar_block_layout : require

			struct GpuLight {
				vec4 positionRange;   // xyz = position, w = range (0 = no falloff)
				vec4 directionType;   // xyz = direction, w = type (0=dir, 1=point, 2=spot)
				vec4 colorIntensity;  // rgb = color, a = intensity
				vec4 spotParams;      // x = cosInner, y = cosOuter
			};

			layout(std430, buffer_reference) readonly buffer LightBuffer {
				GpuLight lights[];
			};

			#ifdef FIELD_HULL
			// Crosslight Hull: header, five planes, then per lit face matrix, tile, (plane, texel size).
			layout(std430, buffer_reference) readonly buffer HullData {
				float data[];
			};
			#endif

			#ifdef FIELD_VSM
			// Virtual shadow map: a header (clip pages, pool pages per side, levels, debug view, then
			// each level's window origin x, y in that level's pages), then one physical page (or -1)
			// per slot of each level's clip pages × clip pages window, level by level.
			layout(std430, buffer_reference) readonly buffer VsmPageTable {
				int data[];
			};

			// Virtual shadow map: set to 1 for every virtual page a pixel samples; read back on the CPU.
			layout(std430, buffer_reference) writeonly buffer VsmMarks {
				int marks[];
			};
			#endif

			layout(location = 0) in vec2 vUv;
			layout(set = 0, binding = 0) uniform sampler2D gAlbedoRoughness;
		layout(set = 0, binding = 1) uniform sampler2D gNormalMetallic;
		layout(set = 0, binding = 2) uniform sampler2D gPositionDepth;
			layout(set = 0, binding = 3) uniform sampler2D shadowMap;
			layout(set = 0, binding = 4) uniform sampler2D aoTex;
			layout(set = 0, binding = 6) uniform sampler2D environmentTex;
			layout(set = 0, binding = 7) uniform sampler2D gMotionMaterial;

		layout(set = 0, binding = 5) uniform LightData {
			mat4 lightViewProj;
			vec3 lightDir;
			float shadowBias;
			vec3 lightColor;
			float lightIntensity;
			mat4 invViewProj;
		} uLight;

			layout(push_constant) uniform LightPush {
				vec3 cameraPos;
				float shadowStrength;
				vec3 ambientColor;
				float aoStrength;
				float shadowSoftness;
				float environmentStrength;
				float environmentRotation;
				vec3 backgroundColor;
				LightBuffer lightBuffer;
				int lightCount;
				float showEnvBackground;
				float envBackgroundIntensity;
				#ifdef FIELD_VSM
				VsmPageTable vsmPageTable;
				VsmMarks vsmMarks;
				int vsmMode;
				#endif
				#ifdef FIELD_HULL
				HullData hullData;
				#endif
			} push;

		layout(location = 0) out vec4 outColor;

		float distributionGGX(vec3 n, vec3 h, float roughness) {
			float a = roughness * roughness;
			float a2 = a * a;
			float nDotH = max(dot(n, h), 0.0);
			float nDotH2 = nDotH * nDotH;
			float denom = (nDotH2 * (a2 - 1.0) + 1.0);
			return a2 / max(3.14159 * denom * denom, 1e-4);
		}

		float geometrySchlickGGX(float nDotV, float roughness) {
			float r = (roughness + 1.0);
			float k = (r * r) / 8.0;
			float denom = nDotV * (1.0 - k) + k;
			return nDotV / denom;
		}

		float geometrySmith(vec3 n, vec3 v, vec3 l, float roughness) {
			float ggx1 = geometrySchlickGGX(max(dot(n, v), 0.0), roughness);
			float ggx2 = geometrySchlickGGX(max(dot(n, l), 0.0), roughness);
			return ggx1 * ggx2;
		}

		vec3 fresnelSchlick(float cosTheta, vec3 F0) {
			return F0 + (1.0 - F0) * pow(1.0 - cosTheta, 5.0);
		}

		vec3 fresnelSchlickRoughness(float cosTheta, vec3 F0, float roughness) {
			vec3 grazing = max(vec3(1.0 - roughness), F0);
			return F0 + (grazing - F0) * pow(1.0 - cosTheta, 5.0);
		}

		// Cook-Torrance direct contribution for one light of given incoming radiance.
		vec3 shadePBR(vec3 n, vec3 v, vec3 l, vec3 radiance, vec3 albedo, float roughness, float metallic, vec3 F0) {
			vec3 h = normalize(v + l);
			float nDotL = max(dot(n, l), 0.0);
			if (nDotL <= 0.0) return vec3(0.0);
			float NDF = distributionGGX(n, h, roughness);
			float G = geometrySmith(n, v, l, roughness);
			vec3 F = fresnelSchlick(max(dot(h, v), 0.0), F0);
			vec3 numerator = NDF * G * F;
			float denom = 4.0 * max(dot(n, v), 0.0) * nDotL + 1e-4;
			vec3 specular = numerator / denom;
			vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
			return (kD * albedo / 3.14159 + specular) * radiance * nDotL;
		}

		// Attenuated radiance from a packed GpuLight at a world position.
		vec3 lightRadiance(GpuLight gl, vec3 worldPos, out vec3 l) {
			int type = int(gl.directionType.w + 0.5);
			vec3 radiance = gl.colorIntensity.rgb * gl.colorIntensity.a;
			if (type == 0) {
				l = normalize(-gl.directionType.xyz);
				return radiance;
			}
			vec3 toLight = gl.positionRange.xyz - worldPos;
			float dist = max(length(toLight), 1e-4);
			l = toLight / dist;
			float atten = 1.0 / max(dist * dist, 1e-4);
			float range = gl.positionRange.w;
			if (range > 0.0) {
				float t = clamp(1.0 - pow(dist / range, 4.0), 0.0, 1.0);
				atten *= t * t;
			}
			if (type == 2) {
				float cosAngle = dot(normalize(gl.directionType.xyz), -l);
				float spot = clamp((cosAngle - gl.spotParams.y) / max(gl.spotParams.x - gl.spotParams.y, 1e-4), 0.0, 1.0);
				atten *= spot * spot;
			}
			return radiance * atten;
		}

		vec2 directionToEquirect(vec3 dir) {
			dir = normalize(dir);
			float u = atan(dir.z, dir.x) / (2.0 * 3.14159265) + 0.5 + push.environmentRotation;
			float v = asin(clamp(dir.y, -1.0, 1.0)) / 3.14159265 + 0.5;
			return vec2(fract(u), clamp(1.0 - v, 0.0, 1.0));
		}

		vec3 sampleEnvironment(vec3 dir, float lod) {
			return textureLod(environmentTex, directionToEquirect(dir), lod).rgb;
		}

			float pcfShadow(vec3 worldPos) {
				vec4 lightSpace = uLight.lightViewProj * vec4(worldPos, 1.0);
				vec3 projCoords = lightSpace.xyz / lightSpace.w;
				projCoords = vec3(projCoords.x * 0.5 + 0.5, 0.5 - projCoords.y * 0.5, projCoords.z);
			if (projCoords.x < 0.0 || projCoords.x > 1.0 || projCoords.y < 0.0 || projCoords.y > 1.0) return 0.0;
			if (projCoords.z <= 0.0 || projCoords.z > 1.0) return 0.0;

			vec2 texelSize = 1.0 / vec2(textureSize(shadowMap, 0));
			vec2 filterTexel = texelSize * max(push.shadowSoftness, 0.0);
			float shadow = 0.0;
			for (int x = -1; x <= 1; ++x) {
				for (int y = -1; y <= 1; ++y) {
					float pcfDepth = texture(shadowMap, projCoords.xy + vec2(x, y) * filterTexel).r;
					shadow += projCoords.z > pcfDepth + uLight.shadowBias ? 1.0 : 0.0;
				}
			}
			shadow /= 9.0;
			return clamp(shadow, 0.0, 1.0);
		}

		#ifdef FIELD_HULL
		vec3 hullDebugColor = vec3(0.0);

		// Crosslight Hull: follow the light from worldPos to the first lit face it leaves through,
		// and filter that face's tile. Outside the hull is lit. hullFaces() == 0 means the plain map.
		int hullFaces() { return int(push.hullData.data[0]); }

		float pcfHullShadow(vec3 worldPos, vec3 normal) {
			int faces = hullFaces();
			for (int i = 0; i < 5; ++i) {
				vec4 pl = vec4(push.hullData.data[16 + 4 * i], push.hullData.data[17 + 4 * i], push.hullData.data[18 + 4 * i], push.hullData.data[19 + 4 * i]);
				if (dot(pl.xyz, worldPos) - pl.w > 1e-4 * (1.0 + abs(pl.w))) {
					hullDebugColor = vec3(0.25);
					return 0.0;
				}
			}
			vec3 D = vec3(push.hullData.data[4], push.hullData.data[5], push.hullData.data[6]);
			int best = 0;
			float bestT = 1e30;
			for (int f = 0; f < faces; ++f) {
				int plane = int(push.hullData.data[36 + 28 * f + 20]);
				vec4 pl = vec4(push.hullData.data[16 + 4 * plane], push.hullData.data[17 + 4 * plane], push.hullData.data[18 + 4 * plane], push.hullData.data[19 + 4 * plane]);
				float t = (pl.w - dot(pl.xyz, worldPos)) / dot(pl.xyz, D);
				if (t < bestT) { bestT = t; best = f; }
			}
			int base = 36 + 28 * best;
			vec3 apex = vec3(push.hullData.data[8], push.hullData.data[9], push.hullData.data[10]);
			vec3 axis = vec3(push.hullData.data[12], push.hullData.data[13], push.hullData.data[14]);
			float ta = max(dot(worldPos - apex, axis), 0.0);
			float texelWorld = max(push.hullData.data[base + 23], max(push.hullData.data[base + 21] * ta * ta, push.hullData.data[base + 22] * ta));
			// Normal offset by about a texel, then a small constant bias, both in world units.
			vec3 offsetPos = worldPos + normal * texelWorld * 1.5 * (1.0 - abs(dot(normal, D)));
			mat4 m;
			for (int c = 0; c < 4; ++c) {
				m[c] = vec4(push.hullData.data[base + 4 * c], push.hullData.data[base + 4 * c + 1],
					push.hullData.data[base + 4 * c + 2], push.hullData.data[base + 4 * c + 3]);
			}
			vec4 tile = vec4(push.hullData.data[base + 16], push.hullData.data[base + 17],
				push.hullData.data[base + 18], push.hullData.data[base + 19]);
			vec4 q = m * vec4(offsetPos, 1.0);
			vec3 projCoords = vec3(0.5 + 0.5 * q.x / q.w, 0.5 - 0.5 * q.y / q.w, q.z);
			float bias = (push.hullData.data[2] + texelWorld) * push.hullData.data[3];
			vec2 texelSize = 1.0 / vec2(textureSize(shadowMap, 0));
			vec2 filterTexel = texelSize * max(push.shadowSoftness, 0.0);
			vec2 lo = tile.xy + 0.5 * texelSize;
			vec2 hi = tile.zw - 0.5 * texelSize;
			float shadow = 0.0;
			for (int x = -1; x <= 1; ++x) {
				for (int y = -1; y <= 1; ++y) {
					float pcfDepth = texture(shadowMap, clamp(projCoords.xy + vec2(x, y) * filterTexel, lo, hi)).r;
					shadow += projCoords.z > pcfDepth + bias ? 1.0 : 0.0;
				}
			}
			const vec3 faceColors[5] = vec3[](vec3(0.95, 0.35, 0.25), vec3(0.3, 0.75, 0.95), vec3(0.95, 0.8, 0.25), vec3(0.45, 0.9, 0.4), vec3(0.8, 0.45, 0.95));
			hullDebugColor = faceColors[int(push.hullData.data[base + 20])];
			return clamp(shadow / 9.0, 0.0, 1.0);
		}

		// Debug view 2: the atlas itself, inset at the bottom right of the frame, each lit face's tile
		// edged in that face's colour. Depth is shown near-the-sun bright; cleared texels are black.
		bool hullInset(vec2 uv, out vec3 c) {
			c = vec3(0.0);
			if (hullFaces() <= 0 || push.hullData.data[1] < 1.5) return false;
			vec2 frame = vec2(textureSize(gPositionDepth, 0));
			vec2 atlas = vec2(textureSize(shadowMap, 0));
			float w = 0.5;
			float h = w * (frame.x / frame.y) / (atlas.x / atlas.y);
			vec2 o = vec2(0.98 - w, 0.98 - h);
			vec2 a = (uv - o) / vec2(w, h);
			if (any(lessThan(a, vec2(-0.006))) || any(greaterThan(a, vec2(1.006)))) return false;
			if (any(lessThan(a, vec2(0.0))) || any(greaterThan(a, vec2(1.0)))) { c = vec3(0.9); return true; }
			float d = texture(shadowMap, a).r;
			c = d >= 0.9999 ? vec3(0.0) : vec3(pow(clamp(1.0 - d, 0.0, 1.0), 1.6));
			const vec3 faceColors[5] = vec3[](vec3(0.95, 0.35, 0.25), vec3(0.3, 0.75, 0.95), vec3(0.95, 0.8, 0.25), vec3(0.45, 0.9, 0.4), vec3(0.8, 0.45, 0.95));
			float edge = 3.0 / (w * frame.x);
			for (int f = 0; f < hullFaces(); ++f) {
				int base = 36 + 28 * f;
				float u0 = push.hullData.data[base + 16];
				float u1 = push.hullData.data[base + 18];
				if (a.x >= u0 && a.x <= u1) {
					vec3 fc = faceColors[int(push.hullData.data[base + 20])];
					if (a.x - u0 < edge || u1 - a.x < edge || a.y < edge * (atlas.x / atlas.y) || 1.0 - a.y < edge * (atlas.x / atlas.y)) c = fc;
					else c *= mix(vec3(1.0), fc, 0.35);
				}
			}
			return true;
		}
		#endif

		#ifdef FIELD_VSM
		// Pages on a side of the light's whole box at [level]: clip pages at the coarsest level,
		// doubling with each finer one.
		int vsmPagesOnSide(int level) {
			return push.vsmPageTable.data[0] << (push.vsmPageTable.data[2] - 1 - level);
		}

		// Texels on a side of one page.
		float vsmPageTexels() {
			return float(textureSize(shadowMap, 0).x) / float(push.vsmPageTable.data[1]);
		}

		// The page-table slot of the page under uv at [level], or -1 when that page is outside the
		// level's window around the camera. local is the position inside the page, 0 to 1.
		int vsmSlot(vec2 uv, int level, out vec2 local) {
			int clip = push.vsmPageTable.data[0];
			vec2 g = clamp(uv, vec2(0.0), vec2(0.999999)) * float(vsmPagesOnSide(level));
			ivec2 page = ivec2(g);
			local = g - vec2(page);
			ivec2 w = page - ivec2(push.vsmPageTable.data[4 + 2 * level], push.vsmPageTable.data[5 + 2 * level]);
			if (any(lessThan(w, ivec2(0))) || any(greaterThanEqual(w, ivec2(clip)))) return -1;
			return (level * clip + w.y) * clip + w.x;
		}

		// Depth of one virtual shadow map tap, from the finest resident level at or above [level].
		// Writes the level it actually used to usedLevel and its physical page to usedPage.
		float vsmTap(vec2 uv, int level, out int usedLevel, out int usedPage) {
			int pool = push.vsmPageTable.data[1];
			int levels = push.vsmPageTable.data[2];
			int header = 4 + 2 * levels;
			float pageTexels = vsmPageTexels();
			for (int l = level; l < levels; ++l) {
				vec2 local;
				int slot = vsmSlot(uv, l, local);
				if (slot < 0) continue;
				int physical = push.vsmPageTable.data[header + slot];
				if (physical < 0) continue;
				local = clamp(local, vec2(0.5 / pageTexels), vec2(1.0 - 0.5 / pageTexels));
				vec2 puv = (vec2(physical % pool, physical / pool) + local) / float(pool);
				usedLevel = l;
				usedPage = physical;
				return textureLod(shadowMap, puv, 0.0).r;
			}
			usedLevel = levels;
			usedPage = -1;
			return 1.0;
		}

		// Ask for the page under uv at the finest level at or above [level] whose window holds it.
		// The coarsest level's window is its whole box, so every pixel marks something.
		void vsmMark(vec2 uv, int level) {
			int levels = push.vsmPageTable.data[2];
			for (int l = level; l < levels; ++l) {
				vec2 local;
				int slot = vsmSlot(uv, l, local);
				if (slot < 0) continue;
				push.vsmMarks.marks[slot] = 1;
				return;
			}
		}

		// The level whose texels best match this pixel's footprint: one finest-level texel per pixel
		// is level 0, two is level 1, and so on. uvFootprint is the shadow-map uv one pixel spans.
		int vsmLevel(float uvFootprint) {
			int levels = push.vsmPageTable.data[2];
			float virtualTexels = float(vsmPagesOnSide(0)) * vsmPageTexels();
			float texelsPerPixel = uvFootprint * virtualTexels;
			return clamp(int(floor(log2(max(texelsPerPixel, 1.0)))), 0, levels - 1);
		}

		// The depth bias for a tap at [level]: shadowBias at 8192 texels across the light's box or
		// finer, growing with the texel size above that.
		float vsmBias(int level) {
			float texels = float(vsmPagesOnSide(level)) * vsmPageTexels();
			return uLight.shadowBias * max(8192.0 / texels, 1.0);
		}

		vec3 vsmDebugColor = vec3(0.0);

		float pcfVirtualShadow(vec3 worldPos, float uvFootprint) {
			vec4 lightSpace = uLight.lightViewProj * vec4(worldPos, 1.0);
			vec3 projCoords = lightSpace.xyz / lightSpace.w;
			projCoords = vec3(projCoords.x * 0.5 + 0.5, 0.5 - projCoords.y * 0.5, projCoords.z);
			if (projCoords.x < 0.0 || projCoords.x > 1.0 || projCoords.y < 0.0 || projCoords.y > 1.0) return 0.0;
			if (projCoords.z <= 0.0 || projCoords.z > 1.0) return 0.0;

			int level = vsmLevel(uvFootprint);
			float levelTexels = float(vsmPagesOnSide(level)) * vsmPageTexels();
			vec2 filterTexel = vec2(max(push.shadowSoftness, 0.0) / levelTexels);
			// Mark the pages the filter footprint touches, at the level this pixel wants.
			vsmMark(projCoords.xy - filterTexel, level);
			vsmMark(projCoords.xy + filterTexel, level);
			vsmMark(projCoords.xy + vec2(filterTexel.x, -filterTexel.y), level);
			vsmMark(projCoords.xy + vec2(-filterTexel.x, filterTexel.y), level);

			float shadow = 0.0;
			int usedLevel = 0;
			int usedPage = -1;
			for (int x = -1; x <= 1; ++x) {
				for (int y = -1; y <= 1; ++y) {
					int tapLevel;
					int tapPage;
					float pcfDepth = vsmTap(projCoords.xy + vec2(x, y) * filterTexel, level, tapLevel, tapPage);
					if (x == 0 && y == 0) { usedLevel = tapLevel; usedPage = tapPage; }
					shadow += tapPage >= 0 && projCoords.z > pcfDepth + vsmBias(tapLevel) ? 1.0 : 0.0;
				}
			}
			float h = fract(sin(float(usedPage) * 12.9898) * 43758.5453);
			// Finest to coarsest: green, blue, orange, magenta, cyan, yellow, grey; red where no page was resident.
			vec3 levelColors[7] = vec3[](vec3(0.15, 0.75, 0.3), vec3(0.2, 0.45, 0.95), vec3(0.95, 0.65, 0.15), vec3(0.85, 0.2, 0.6),
				vec3(0.1, 0.8, 0.85), vec3(0.9, 0.85, 0.2), vec3(0.6, 0.6, 0.6));
			vsmDebugColor = usedPage < 0 ? vec3(0.9, 0.1, 0.1) : levelColors[min(usedLevel, 6)] * mix(0.55, 1.0, h);
			return clamp(shadow / 9.0, 0.0, 1.0);
		}
		#endif

		void main() {
			#ifdef FIELD_HULL
			vec3 insetColor;
			if (hullInset(vUv, insetColor)) { outColor = vec4(insetColor, 1.0); return; }
			#endif
			vec4 albedoRough = texture(gAlbedoRoughness, vUv);
					vec4 normalMetallic = texture(gNormalMetallic, vUv);
					vec4 positionDepth = texture(gPositionDepth, vUv);
					#ifdef FIELD_VSM
					// Shadow-map uv one pixel spans, for the virtual shadow map's level choice. Taken here,
					// before any pixel leaves, so the derivative is defined everywhere.
					vec4 lightClip = uLight.lightViewProj * vec4(positionDepth.xyz, 1.0);
					vec2 lightUv = 0.5 * lightClip.xy / lightClip.w;
					float vsmFootprint = min(length(dFdx(lightUv)), length(dFdy(lightUv)));
					#endif
					vec4 motionMaterial = texture(gMotionMaterial, vUv);
					if (length(normalMetallic.xyz) < 0.01) {
					if (push.showEnvBackground > 0.5) {
						// Reconstruct a world-space view ray for this background pixel. The ndc.y flip
						// matches the g-buffer's stored screen orientation (see the AO reprojection).
						vec2 ndc = vec2(vUv.x * 2.0 - 1.0, 1.0 - 2.0 * vUv.y);
						vec4 farPoint = uLight.invViewProj * vec4(ndc, 1.0, 1.0);
						vec3 rayDir = normalize(farPoint.xyz / farPoint.w - push.cameraPos);
						outColor = vec4(sampleEnvironment(rayDir, 0.0) * max(push.envBackgroundIntensity, 0.0), 1.0);
					} else {
						outColor = vec4(push.backgroundColor, 1.0);
					}
					return;
				}
				vec3 albedo = albedoRough.rgb;
				float roughness = clamp(albedoRough.a, 0.04, 1.0);
				vec3 n = normalize(normalMetallic.xyz);
				float metallic = clamp(normalMetallic.w, 0.0, 1.0);
				float clearcoat = clamp(motionMaterial.b, 0.0, 1.0);
				float clearcoatRoughness = clamp(motionMaterial.a, 0.03, 1.0);
				vec3 worldPos = positionDepth.xyz;

			vec3 v = normalize(push.cameraPos - worldPos);
			vec3 l = normalize(-uLight.lightDir);
			vec3 h = normalize(v + l);

			vec3 F0 = mix(vec3(0.04), albedo, metallic);
			float NDF = distributionGGX(n, h, roughness);
			float G = geometrySmith(n, v, l, roughness);
			vec3 F = fresnelSchlick(max(dot(h, v), 0.0), F0);

				vec3 numerator = NDF * G * F;
				float denom = 4.0 * max(dot(n, v), 0.0) * max(dot(n, l), 0.0) + 1e-4;
				vec3 specular = numerator / denom;
				vec3 Fcc = fresnelSchlick(max(dot(h, v), 0.0), vec3(0.04));
				vec3 clearcoatSpecular = (distributionGGX(n, h, clearcoatRoughness) * geometrySmith(n, v, l, clearcoatRoughness) * Fcc)
					/ denom;

			vec3 kS = F;
			vec3 kD = (vec3(1.0) - kS) * (1.0 - metallic);
			float nDotL = max(dot(n, l), 0.0);

			#ifdef FIELD_VSM
			float shadow = (push.vsmMode != 0 ? pcfVirtualShadow(worldPos, vsmFootprint) : pcfShadow(worldPos)) * push.shadowStrength;
			#elif defined(FIELD_HULL)
			float shadow = (hullFaces() > 0 ? pcfHullShadow(worldPos, n) : pcfShadow(worldPos)) * push.shadowStrength;
			#else
			float shadow = pcfShadow(worldPos) * push.shadowStrength;
			#endif
			float ao = mix(1.0, texture(aoTex, vUv).r, push.aoStrength);

					float clearcoatEnvRoughness = max(clearcoatRoughness, 0.22);
						float coatAtten = 1.0 - clearcoat * 0.18;
						vec3 directSurface = kD * albedo / 3.14159 + specular * coatAtten + clearcoatSpecular * clearcoat * 0.18;
				vec3 Lo = directSurface * uLight.lightColor * uLight.lightIntensity * nDotL * (1.0 - shadow);
				vec3 reflected = reflect(-v, n);
				float envAmount = max(push.environmentStrength, 0.0);
				float envMaxLod = float(max(textureQueryLevels(environmentTex) - 1, 0));
				vec3 envDiffuse = sampleEnvironment(n, envMaxLod);
				// The radiance mip chain is prefiltered with a LINEAR roughness->mip mapping
				// (roughness = level / (mipLevels - 1)), so sample the LOD linearly in roughness.
				// Using roughness*roughness here under-blurred mid-roughness surfaces, making satin
				// metals (e.g. the ToyCar paint at ~0.3 roughness) read as glossy candy instead of
				// softly reflecting the environment.
				vec3 envSpecular = sampleEnvironment(reflected, roughness * envMaxLod);
				vec3 envClearcoat = sampleEnvironment(reflected, clearcoatEnvRoughness * envMaxLod);
				vec3 F_ibl = fresnelSchlickRoughness(max(dot(n, v), 0.0), F0, roughness);
				vec3 Fcc_ibl = fresnelSchlickRoughness(max(dot(n, v), 0.0), vec3(0.04), clearcoatEnvRoughness);
				vec3 kD_ibl = (vec3(1.0) - F_ibl) * (1.0 - metallic);
				vec3 ambient = push.ambientColor * albedo * ao + envDiffuse * kD_ibl * albedo * ao * envAmount * 0.72;
				vec3 iblSpecular = envSpecular * F_ibl * envAmount * mix(1.0, 0.48, roughness);
				vec3 iblClearcoat = envClearcoat * Fcc_ibl * envAmount * clearcoat * mix(0.22, 0.12, clearcoatEnvRoughness);
				vec3 color = ambient + Lo + iblSpecular * coatAtten + iblClearcoat;

				// Additional scene lights (points, spots, extra directionals) from the lights buffer.
				// The key/shadowed directional light is already handled above via uLight.
				for (int i = 0; i < push.lightCount; ++i) {
					GpuLight gl = push.lightBuffer.lights[i];
					vec3 li;
					vec3 radiance = lightRadiance(gl, worldPos, li);
					color += shadePBR(n, v, li, radiance, albedo, roughness, metallic, F0);
				}
			#ifdef FIELD_VSM
			if (push.vsmMode != 0 && push.vsmPageTable.data[3] != 0) {
				// Debug view: tint by the level (green finest, then blue, orange, magenta) and
				// physical page (brightness) the centre tap's depth came from.
				color = vsmDebugColor * (0.35 + 0.65 * (1.0 - 0.6 * shadow));
			}
			#endif
			#ifdef FIELD_HULL
			if (hullFaces() > 0 && push.hullData.data[1] > 0.5 && push.hullData.data[1] < 1.5) {
				// Debug view: tint by the lit face this pixel's shadow came from (grey: outside the hull).
				color = hullDebugColor * (0.35 + 0.65 * (1.0 - 0.6 * shadow)) + color * 0.25;
			}
			#endif
			outColor = vec4(color, 1.0);
		}
	"""
}

/**
 * The `RTTParameters` every [StandardRenderer.Bundle.addShaderEffect] pass target is built with.
 *
 * Extracted so [addPassChain] can pre-allocate a persistent pass's `PingPongRenderToTexture` — which
 * it has to, because an earlier pass may read that target's previous frame — without growing a second
 * copy of the defaults. A pass target that is sampled but not `colorSampled`, or read back but not
 * `colorTransferSrc`, fails in Vulkan validation a long way from here.
 *
 * @param rtt the caller's own escape hatch, applied last so it can override any of the above.
 */
fun postEffectTargetParameters(
	name: String,
	shape: FabricatePassShape,
	rtt: RTTParameters.() -> Unit = {}
): RTTParameters.() -> Unit = {
	width = shape.width
	height = shape.height
	colorAttachments = 1
	format = shape.format
	mipLevels = shape.mipLevels
	generateColorMipmaps = shape.mipLevels > 1
	colorSampled = true
	colorTransferSrc = true
	useDepth = false
	clearColor = vec(0f, 0f, 0f, 1f)
	debugName = "prefab-post-$name"
	rtt()
}

/** One frame of [StandardRenderer.Bundle]'s auto-sync; the lights' state after it, or null when the hook should end. Top level so the hook captures no bundle. */
internal fun standardRendererAutoSyncStep(ref: java.lang.ref.WeakReference<StandardRenderer.Bundle>, lastLights: String?): String? {
	val bundle = ref.get() ?: return null
	if (synchronized(bundle.attachedGraphs) { bundle.attachedGraphs.isEmpty() }) return null
	val lights = bundle.sceneGraph.lights.toString()
	if (lights != lastLights) runCatching { bundle.syncLights() }
	runCatching { bundle.sortTransparentMeshes() }
	return lights
}
