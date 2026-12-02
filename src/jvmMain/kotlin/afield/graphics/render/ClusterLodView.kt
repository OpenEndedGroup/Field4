@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.render

import afield.document.context.fromContext
import afield.geometry.mesh.ClusterDag
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.buffers.Structure
import afield.graphics.vulkan.buffers.bindPushConstant
import afield.graphics.vulkan.buffers.defaultBuffer
import afield.graphics.vulkan.util.Camera
import afield.math.linalg.Vec3
import afield.math.linalg.vec
import kotlin.math.tan

/**
 * The GPU side of a [ClusterDag]: the DAG uploaded once into three buffers, a [camera] and a
 * screen-space error threshold, ready to be drawn by shaders in a box beneath the renderer.
 *
 * The cut is made by the shaders, not here. [attach] hands a `Mesh` (vertex-shader path) or a
 * `MeshMesh` (task/mesh-shader path) everything they read through push constants:
 *
 * ```glsl
 * layout(std430, buffer_reference) readonly buffer lodVerts { vec4 v[]; };     // x, y, z, 1
 * layout(std430, buffer_reference) readonly buffer lodClusters { vec4 c[]; };  // 4 per cluster
 * layout(std430, buffer_reference) readonly buffer lodTris { vec4 t[]; };      // i0, i1, i2, cluster
 * layout(push_constant) uniform pcs {
 *     mat4 p; mat4 m;   // camera
 *     vec4 eye;         // camera position, w = pixels per unit at distance 1
 *     vec4 lod;         // x = threshold in pixels, y = seconds, z = cluster count, w = 1 when frustum culling is on
 *     vec4 place;       // xyz = where this copy of the mesh is drawn, w = its turn about y
 *     lodVerts lodVerts; lodClusters lodClusters; lodTris lodTris;
 *     lodInstances lodInstances;  // optional: 2 vec4 per instance, see [instances]
 *     lodStats lodStats;          // optional: uint counters the shaders add to, see [readStats]
 * } pc;
 * ```
 *
 * The cluster records are laid out as in [afield.geometry.mesh.ClusterGpu]. Any member the shaders
 * do not declare is skipped, so a box can trim the block or set a member itself after [attach].
 *
 * ```kotlin
 * val view = ClusterLodView(ClusterLod.build(pos, idx))
 * val m = Mesh(renderer, module)   // attach before `module += "name" to m`, so the mesh is never drawn unbound
 * view.attach(m)                   // three vertices per triangle of every level
 * module += "clusters" to m
 * ```
 *
 * @property dag the DAG being drawn
 * @property renderer the renderer the buffers belong to
 */
class ClusterLodView(val dag: ClusterDag, val renderer: Renderer = fromContext()) {

    /** The packed DAG. */
    val gpu = dag.gpu

    /** `x, y, z, 1` per vertex. */
    val vertices: FrameBufferGroup = upload("lodVerts", gpu.vertices)

    /** Four `vec4`s per cluster. */
    val clusters: FrameBufferGroup = upload("lodClusters", gpu.clusters)

    /** One `vec4` per triangle of every level: three vertex indices and the cluster. */
    val triangles: FrameBufferGroup = upload("lodTris", gpu.triangles)

    /** The camera every attached mesh is drawn through. */
    val camera = Camera(renderer)

    /** Screen-space error threshold in pixels: a cluster is drawn when its projected error is at most this and its group's is above it. */
    var pixels = 1.0

    /** Turn about y, in radians, applied to every attached copy (the shaders' `place.w`). */
    var turn = 0.0

    /** Whether the shaders should skip clusters and instances outside the view (the shaders' `lod.w`). */
    var frustumCulling = true

    /** Vertical field of view used to turn object-space error into pixels, in degrees. */
    var fovDegrees = 60.0

    private val start = System.nanoTime()

    /** Pixels per unit at distance 1, for the window's current height. */
    fun projScale(): Float = (renderer.window.height / (2 * tan(Math.toRadians(fovDegrees / 2)))).toFloat()

    /**
     * How many triangles the shaders draw for a copy at [place] with threshold `pixels * scale`:
     * the same cut, made on the CPU with [afield.geometry.mesh.ClusterGpu.selected].
     */
    fun drawnTriangles(place: Vec3 = vec(0, 0, 0), scale: Double = 1.0): Int {
        // the eye in the mesh's own frame: undo the copy's move, then its turn
        val dx = camera.at.x - place.x
        val dz = camera.at.z - place.z
        val c = kotlin.math.cos(turn).toFloat()
        val s = kotlin.math.sin(turn).toFloat()
        val ex = c * dx - s * dz
        val ez = s * dx + c * dz
        val ey = camera.at.y - place.y
        val px = (pixels * scale).toFloat()
        val proj = projScale()
        var n = 0
        for (k in 0 until gpu.clusterCount) if (gpu.selected(k, px, ex, ey, ez, proj)) n += gpu.clusters[16 * k + 11].toInt()
        return n
    }

    /**
     * Binds the camera, threshold and buffers to [m]'s push constants and sizes it to draw three
     * vertices per triangle of every level; the vertex shader collapses the triangles that are not
     * in the cut. [place] moves this copy; [scale] multiplies [pixels] for it.
     */
    fun attach(m: Mesh, place: Vec3 = vec(0, 0, 0), scale: Double = 1.0): Mesh {
        // bind before sizing, so a frame drawn in between finds the buffers already in place
        m.initializePushConstantsFromModule(m.inside)
        bindAll(m.push, place, scale)
        m.resize(3 * gpu.triangleCount)
        return m
    }

    /**
     * Binds the same push constants to a mesh-shader dispatch, launching one task workgroup per 32
     * clusters. The task shader makes the cut and emits mesh workgroups for the clusters it keeps.
     */
    fun attach(mm: MeshMesh, place: Vec3 = vec(0, 0, 0), scale: Double = 1.0, clustersPerTaskGroup: Int = 32): MeshMesh {
        mm.initializePushConstantsFromModule(mm.inside)
        mm.x = (gpu.clusterCount + clustersPerTaskGroup - 1) / clustersPerTaskGroup
        // with instances, the second dispatch dimension is the instance
        mm.y = maxOf(1, instanceCount)
        mm.z = 1
        bindAll(mm.push, place, scale)
        return mm
    }

    private fun bindAll(push: Structure, place: Vec3, scale: Double) {
        fun bind(name: String, value: () -> Any?) {
            if (push.offsets.containsKey(name)) push.bindPushConstant(name, value) { error(name) }
        }
        // the camera matrices are re-read every dispatch: a MeshMesh keeps the value a matrix had
        // when it was set, so handing it the camera's uniform objects would freeze the view
        bind("p") { camera.p.evaluateUniform() }
        bind("m") { camera.modelView() }
        bind("eye") { vec(camera.at.x, camera.at.y, camera.at.z, projScale()) }
        bind("lod") { vec(pixels * scale, (System.nanoTime() - start) / 1e9, gpu.clusterCount, if (frustumCulling) 1 else 0) }
        bind("place") { vec(place.x, place.y, place.z, turn) }
        bind("lodVerts") { vertices }
        bind("lodClusters") { clusters }
        bind("lodTris") { triangles }
        bind("lodInstances") { instanceBuffer ?: error("lodInstances: call instances(...) before attach") }
        bind("lodStats") { stats }
    }

    /**
     * One placement of the mesh: where, how large, turned how far about y.
     *
     * @property at position of the mesh's origin
     * @property scale uniform scale
     * @property turn turn about y, in radians
     */
    class Instance(val at: Vec3, val scale: Double = 1.0, val turn: Double = 0.0)

    /** How many instances [instances] uploaded; 0 without instancing. */
    var instanceCount = 0
        private set

    private var instanceBuffer: FrameBufferGroup? = null

    /**
     * Uploads [list] as the `lodInstances` buffer, two `vec4`s per instance: `at.xyz` and the
     * mesh's bounding radius times the scale; then `turn, scale, 0, 0`. A `MeshMesh` attached
     * afterwards launches its task workgroups once per instance (the dispatch's y).
     */
    fun instances(list: List<Instance>) {
        val data = FloatArray(list.size * 8)
        list.forEachIndexed { i, inst ->
            data[8 * i] = inst.at.x; data[8 * i + 1] = inst.at.y; data[8 * i + 2] = inst.at.z
            data[8 * i + 3] = (dag.radius * inst.scale).toFloat()
            data[8 * i + 4] = inst.turn.toFloat(); data[8 * i + 5] = inst.scale.toFloat()
        }
        instanceBuffer = upload("lodInstances", data)
        instanceCount = list.size
    }

    /**
     * Counters the shaders may add to with `atomicAdd(pc.lodStats.n[k], ...)`. By convention
     * `n[0]` counts frames, `n[1]` clusters drawn, `n[2]` triangles drawn and `n[3]` instances
     * that passed the frustum test.
     */
    val stats: FrameBufferGroup = defaultBuffer(name = "lodStats") {
        perFrame = false
        size = 16 * 4L
    }.toBuffer(renderer).also { b -> b.write { put(FloatArray(16)) } }

    /**
     * Reads the counters as unsigned values and zeroes them. A frame in flight can land on either
     * side of a read, so read every frame (a billion triangles a frame fits a 32-bit counter, a few
     * frames do not), add the reads up, and divide by the sum of `n[0]` for per-frame figures.
     */
    fun readStats(): LongArray {
        val out = LongArray(16)
        stats.read_ints { for (k in 0 until 16) out[k] = get(k).toLong() and 0xffffffffL }
        stats.write { put(FloatArray(16)) }
        return out
    }

    private fun upload(name: String, data: FloatArray): FrameBufferGroup {
        val buffer = defaultBuffer(name = name) {
            writeOnce()
            size = data.size * 4L
        }.toBuffer(renderer)
        buffer.write { put(data) }
        return buffer
    }
}
