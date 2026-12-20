package afield.graphics.scene.fabricated

import afield.graphics.render.Mesh
import afield.graphics.render.ModulePointer
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.buffers.defaultBuffer
import afield.math.linalg.Matrix4f
import kotlin.math.abs

/**
 * The GPU half of the fabricated renderer's Crosslight Hull directional shadow, the third shadow
 * mode beside the fixed shadow map and [FabricateVirtualShadowMap]
 * ([StandardRenderer.Config.crosslightShadows]). The geometry is [CrosslightHull]; this class
 * rebuilds it every frame from the scene's camera and sun, writes it to [hullData] for that frame
 * slot, and tells every shadow caster to draw once per lit face (instanced), each copy into its
 * face's tile of the [atlasWidth] × [atlasHeight] depth atlas. The lighting pass picks the face each
 * pixel is looked up through and samples that tile.
 *
 * With [StandardRenderer.SceneDefaults.crosslight] off, the same atlas is drawn once with the plain
 * light matrix and sampled as the fixed shadow map, so a scene can switch modes live.
 */
class FabricateCrosslightShadows(
	private val renderer: Renderer,
	val atlasWidth: Int = 2048,
	val atlasHeight: Int = 1024
) {
	/** This frame's hull, for inspection. */
	val hull = CrosslightHull()

	/** Hull planes, face matrices and tiles, in [CrosslightHull.write]'s layout. One per frame slot. */
	val hullData: FrameBufferGroup = defaultBuffer(name = "fabricateCrosslightHull") {
		perFrame = true
		size = CrosslightHull.FLOATS.floats
	}.toBuffer(renderer)

	/** Non-zero tints every pixel by the face its shadow was looked up through. */
	var debugView = 0

	/** Whether the last update drew the hull (true) or the plain map (false). */
	var active = false
		private set

	private val eye = DoubleArray(3)
	private val fwd = DoubleArray(3)
	private val rt = DoubleArray(3)
	private val upv = DoubleArray(3)
	private val sun = DoubleArray(3)

	/** Rebuild the hull for [scene] and write it for frame slot [imageIndex]; set every caster's instance count. */
	fun update(scene: StandardRenderer.SceneDefaults, shadowModule: ModulePointer, imageIndex: Int = renderer.currentImage) {
		active = scene.crosslight
		val cam = scene.camera
		val f = cam.forward
		val r = cam.right
		val u = r.cross(f, afield.math.linalg.Vector3f()).normalize()
		eye[0] = cam.at.x.toDouble(); eye[1] = cam.at.y.toDouble(); eye[2] = cam.at.z.toDouble()
		fwd[0] = f.x.toDouble(); fwd[1] = f.y.toDouble(); fwd[2] = f.z.toDouble()
		rt[0] = r.x.toDouble(); rt[1] = r.y.toDouble(); rt[2] = r.z.toDouble()
		upv[0] = u.x.toDouble(); upv[1] = u.y.toDouble(); upv[2] = u.z.toDouble()
		sun[0] = scene.lightDirection.x.toDouble(); sun[1] = scene.lightDirection.y.toDouble(); sun[2] = scene.lightDirection.z.toDouble()
		val p = Matrix4f(scene.projection.evaluateUniform())
		val tanX = 1.0 / abs(p.m00().toDouble())
		val tanY = 1.0 / abs(p.m11().toDouble())
		hull.update(eye, fwd, rt, upv, tanX, tanY, scene.crosslightDistance.toDouble(), scene.crosslightKnee.toDouble(),
			sun, scene.crosslightReach.toDouble(), atlasWidth, atlasHeight)
		val slot = Math.floorMod(imageIndex, maxOf(renderer.numImages, 1))
		hullData.getAt(slot).mapAndRead {
			for (i in 0 until CrosslightHull.FLOATS) put(i, 0f)
			hull.write({ i, v -> put(i, v) }, debugView, scene.crosslightBias.toDouble())
			if (!active) put(0, 0f)
		}
		hullData.markAsWritten(slot)
		val instances = if (active) hull.faces.size else 1
		for (mesh in shadowModule.current.meshes.values) bindCaster(mesh, instances)
	}

	/** Bind [hullData] on every caster before the first frame records. */
	fun bindCasters(shadowModule: ModulePointer) {
		for (mesh in shadowModule.current.meshes.values) bindCaster(mesh, 1)
	}

	private fun bindCaster(mesh: Mesh, instances: Int) {
		val push = mesh.push
		if (!push.offsets.containsKey("hullData")) return
		if (push.bindingFor("hullData") == null) push.bind("hullData") { hullData }
		push["hullMode"] = if (active) 1 else 0
		mesh.instanceCount = instances
	}

	/** One line for a status display. */
	fun describe(): String = if (active) hull.describe() + " in a ${atlasWidth}×${atlasHeight} atlas" else "crosslight off: plain shadow map in the ${atlasWidth}×${atlasHeight} atlas"
}
