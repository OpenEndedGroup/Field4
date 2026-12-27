package afield.graphics.scene.fabricated

import afield.document.workspace.loaderFile
import afield.runtime.completion.CompletesPath
import afield.math.linalg.Vector3f
import afield.math.linalg.Vector4f
import afield.math.linalg.Matrix4f
import org.lwjgl.stb.STBImage.*
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.tinyexr.TinyEXR
import java.nio.ByteBuffer
import kotlin.math.*

/**
 * What the path tracer traces: triangles, materials, textures and an environment map, all as plain
 * Kotlin with no device attached.
 *
 * Nothing in this file needs a GPU, which is why it is separate from
 * `PathTracingRenderer.kt`. A scene is assembled by calling `triangle`, `quad`, `mesh` or `sphere`,
 * each of which appends to flat lists and returns the scene so calls chain; `material` and
 * `texture` intern a value and hand back the integer index the triangles refer to it by. `pack`
 * then flattens the result into the float and int arrays the shader expects, and building a BVH
 * over them is the renderer's job, not this file's. The consequence for a test is that scene
 * construction, indexing and packing are all checkable headlessly, which is what
 * `PathTraceTestMain` does.
 *
 * `PathTraceMaterial` is linear-light throughout, with no sRGB anywhere in the struct, and carries
 * the transmission parameters as well as the metallic-roughness ones, so glass is a material rather
 * than a separate path. It carries one geometric precondition, and breaking it shows up as a dark
 * result: solid (non-thin-walled) glass assumes closed, outward-wound, non-overlapping meshes,
 * because the attenuation distance is measured between surface crossings.
 *
 * `PathTraceEnvironment` is both the sky and, usually, the main light. It builds the importance
 * distribution the sampler draws from, which is why an environment is a snapshot like the geometry
 * is: changing it changes a precomputed table. `PathTraceTexture` decodes through stb_image and
 * TinyEXR and keeps its pixels linear, sRGB-decoding base colour while leaving
 * metallic-roughness alone. That asymmetry is what glTF requires, and `PathTraceGltfGpuSmoke`
 * checks it against known byte values.
 */

/** Linear-light surface materials. Solid glass requires closed, outward-wound, non-overlapping meshes. */
data class PathTraceMaterial(
    val red: Float = 0.8f, val green: Float = 0.8f, val blue: Float = 0.8f,
    val metallic: Float = 0f, val roughness: Float = 0.5f,
    val emissionRed: Float = 0f, val emissionGreen: Float = 0f, val emissionBlue: Float = 0f,
    val transmission: Boolean = false, val ior: Float = 1.5f, val thinWalled: Boolean = false,
    val attenuationRed: Float = 1f, val attenuationGreen: Float = 1f, val attenuationBlue: Float = 1f,
    val attenuationDistance: Float = 1f,
    val baseColorTexture: Int = -1, val metallicRoughnessTexture: Int = -1,
    val emissionTexture: Int = -1, val normalTexture: Int = -1,
    val opacity: Float = 1f, val alphaCutoff: Float = 0.5f,
    val alphaMode: AlphaMode = AlphaMode.OPAQUE, val doubleSided: Boolean = true,
    val normalScale: Float = 1f,
    /** Interior scattering coefficient per world unit, per channel; nonzero makes solid glass a subsurface medium. */
    val scatterRed: Float = 0f, val scatterGreen: Float = 0f, val scatterBlue: Float = 0f,
    /** Henyey–Greenstein g of the interior walk, in (-1, 1). */
    val scatterAnisotropy: Float = 0f
) {
    enum class AlphaMode { OPAQUE, MASK, BLEND }
    init {
        require(opacity.isFinite() && opacity in 0f..1f && alphaCutoff.isFinite() && alphaCutoff in 0f..1f)
        require(normalScale.isFinite() && normalScale >= 0f)
        require(listOf(baseColorTexture, metallicRoughnessTexture, emissionTexture, normalTexture).all { it >= -1 })
        require(listOf(red, green, blue, metallic, roughness).all { it.isFinite() && it in 0f..1f })
        require(listOf(emissionRed, emissionGreen, emissionBlue).all { it.isFinite() && it >= 0f })
        require(ior.isFinite() && ior >= 1f && (ior * ior).isFinite())
        require(attenuationDistance.isFinite() && attenuationDistance > 0f)
        require(listOf(attenuationRed, attenuationGreen, attenuationBlue).all { it.isFinite() && (if (thinWalled) it >= 0f else it > 0f) && it <= 1f })
        require(thinWalled || listOf(attenuationRed, attenuationGreen, attenuationBlue).all {
            (-ln(it) / attenuationDistance).isFinite()
        }) { "Absorption coefficient must be finite" }
        require(!transmission || metallic == 0f) { "Transmission is dielectric; metallic must be zero" }
        require(!thinWalled || (transmission && roughness == 0f)) { "Thin sheets currently require smooth glass" }
        require(listOf(scatterRed, scatterGreen, scatterBlue).all { it.isFinite() && it >= 0f })
        require(scatterAnisotropy.isFinite() && scatterAnisotropy > -1f && scatterAnisotropy < 1f)
        require(!scatters || (transmission && !thinWalled)) { "Subsurface scattering needs a solid, non-thin dielectric" }
    }
    /** True when the interior scatters as well as absorbs: a random-walk subsurface material. */
    val scatters: Boolean get() = scatterRed > 0f || scatterGreen > 0f || scatterBlue > 0f
    companion object {
        internal const val STRIDE = 128
        /** Colour remaining after attenuationDistance world units inside the solid; roughness zero is ideal glass. */
        fun glass(ior: Float = 1.5f, roughness: Float = 0f,
                  attenuationColor: Vector3f = Vector3f(1f), attenuationDistance: Float = 1f) =
            PathTraceMaterial(roughness = roughness, transmission = true, ior = ior,
                attenuationRed = attenuationColor.x, attenuationGreen = attenuationColor.y,
                attenuationBlue = attenuationColor.z, attenuationDistance = attenuationDistance)
        /** Zero-thickness pane: tint is transmission per crossing, with no displacement or medium boundary. */
        fun thinGlass(ior: Float = 1.5f, tint: Vector3f = Vector3f(1f)) =
            PathTraceMaterial(roughness=0f, transmission=true, ior=ior, thinWalled=true,
                attenuationRed=tint.x, attenuationGreen=tint.y, attenuationBlue=tint.z)

        /**
         * A random-walk subsurface material: a dielectric solid whose interior both absorbs and
         * scatters. [color] is the multiple-scattering albedo, the colour the surface should look,
         * and [radius] the per-channel scattering distance in world units; [remap] turns the two
         * into coefficients (see [subsurfaceCoefficients]). Like solid glass it requires a closed,
         * outward-wound mesh.
         */
        fun subsurface(color: Vector3f, radius: Vector3f, remap: AlbedoRemap = AlbedoRemap.VAN_DE_HULST,
                       ior: Float = 1.4f, roughness: Float = 0.3f, anisotropy: Float = 0f) =
            subsurface(subsurfaceCoefficients(color, radius, remap), ior, roughness, anisotropy)

        /** A subsurface material from explicit absorption and scattering coefficients per world unit. */
        fun subsurface(coefficients: SubsurfaceCoefficients, ior: Float = 1.4f, roughness: Float = 0.3f,
                       anisotropy: Float = 0f): PathTraceMaterial {
            val a = coefficients.absorption
            val s = coefficients.scattering
            // Absorption travels as a colour after a distance; pick the distance that keeps it in (1/e, 1].
            val distance = 1f / maxOf(a.x, a.y, a.z, 1e-3f)
            return PathTraceMaterial(roughness = roughness, transmission = true, ior = ior,
                attenuationRed = exp(-a.x * distance), attenuationGreen = exp(-a.y * distance),
                attenuationBlue = exp(-a.z * distance), attenuationDistance = distance,
                scatterRed = s.x, scatterGreen = s.y, scatterBlue = s.z, scatterAnisotropy = anisotropy)
        }

        fun diffuse(r: Float, g: Float, b: Float) = PathTraceMaterial(r, g, b, roughness = 1f)
        fun plastic(r: Float, g: Float, b: Float, roughness: Float = 0.25f) = PathTraceMaterial(r, g, b, roughness = roughness)
        fun metal(r: Float, g: Float, b: Float, roughness: Float = 0.2f) = PathTraceMaterial(r, g, b, 1f, roughness)
        fun emissive(r: Float, g: Float, b: Float) = PathTraceMaterial(0f, 0f, 0f, emissionRed = r, emissionGreen = g, emissionBlue = b)
    }
}

/** Build a static world-space triangle scene, then pass it to [PathTracingRenderer]. */
class PathTraceScene {
    internal data class Triangle(val p: List<Vector3f>, val n: List<Vector3f>, val material: Int,
        val uv: List<FloatArray>? = null, val color: List<Vector4f>? = null)
    internal val textureData = mutableListOf<PathTraceTexture>()
    /** Images that can be replaced after packing; each also has a placeholder in [textureData]. */
    internal val liveImages = mutableListOf<PathTraceScreen>()
    /** Add a linear RGBA image; returned index can be used in a material's texture fields. */
    fun texture(image: PathTraceTexture): Int = textureData.size.also { textureData += image }
    companion object {
        /** Static glTF 2.0 scene. Textures and hierarchy are copied; importing requires no renderer. */
        fun fromGltf(@CompletesPath("*.{gltf,glb}") path: String, transform: Matrix4f = Matrix4f()): PathTraceScene =
            PathTraceScene().also { it.importGltf(path, transform) }
    }
    internal val materials = mutableListOf<PathTraceMaterial>()
    internal val triangles = mutableListOf<Triangle>()
    fun material(value: PathTraceMaterial): Int = materials.size.also { materials += value }

    /** Triangles [triangle] skipped for zero area or a non-finite coordinate, over this scene's life. */
    var degenerateCount: Int = 0
        private set

    /**
     * Append one triangle. A zero-area triangle, or one with a non-finite coordinate, is skipped and
     * counted in [degenerateCount] rather than aborting the scene — Manifold's Booleans leave a few
     * such slivers. A missing or zero-length vertex normal falls back to the face normal.
     */
    fun triangle(a: Vector3f, b: Vector3f, c: Vector3f, material: Int,
                 na: Vector3f? = null, nb: Vector3f? = null, nc: Vector3f? = null): PathTraceScene {
        require(material in materials.indices) { "Unknown material $material" }
        val p = listOf(a, b, c).map(::Vector3f)
        val face = Vector3f(b).sub(a).cross(Vector3f(c).sub(a))
        if (!p.all { it.x.isFinite() && it.y.isFinite() && it.z.isFinite() } ||
            !(face.lengthSquared() > 1e-16f) || !face.lengthSquared().isFinite()) {
            degenerateCount++
            return this
        }
        face.normalize()
        val normals = listOf(na, nb, nc).map { n ->
            if (n != null && n.lengthSquared().isFinite() && n.lengthSquared() > 1e-16f) Vector3f(n).normalize() else Vector3f(face)
        }
        triangles += Triangle(p, normals, material)
        return this
    }

    fun quad(a: Vector3f, b: Vector3f, c: Vector3f, d: Vector3f, material: Int): PathTraceScene =
        triangle(a, b, c, material).triangle(a, c, d, material)

    /** Indexed positions, with optional per-vertex normals; transforms should be applied before upload. */
    fun mesh(positions: List<Vector3f>, indices: IntArray, material: Int, normals: List<Vector3f>? = null): PathTraceScene {
        require(indices.size % 3 == 0 && indices.all { it in positions.indices })
        require(normals == null || normals.size == positions.size)
        for (i in indices.indices step 3) {
            val a = indices[i]; val b = indices[i + 1]; val c = indices[i + 2]
            triangle(positions[a], positions[b], positions[c], material, normals?.get(a), normals?.get(b), normals?.get(c))
        }
        return this
    }

    fun sphere(center: Vector3f, radius: Float, material: Int, segments: Int = 32, rings: Int = 16): PathTraceScene {
        require(radius.isFinite() && radius > 0 && segments in 3..512 && rings in 2..256)
        fun normal(y: Int, x: Int): Vector3f {
            val theta = PI * y / rings; val phi = 2 * PI * x / segments
            return Vector3f((sin(theta) * cos(phi)).toFloat(), cos(theta).toFloat(), (sin(theta) * sin(phi)).toFloat())
        }
        fun add(a: Vector3f, b: Vector3f, c: Vector3f) {
            triangle(Vector3f(a).mul(radius).add(center), Vector3f(b).mul(radius).add(center),
                Vector3f(c).mul(radius).add(center), material, a, b, c)
        }
        for (y in 0 until rings) for (x in 0 until segments) {
            val a = normal(y, x); val b = normal(y + 1, x); val c = normal(y + 1, x + 1); val d = normal(y, x + 1)
            if (y != 0) add(a, d, b)
            if (y != rings - 1) add(d, c, b)
        }
        return this
    }

    internal data class Node(val lo: Vector3f, val hi: Vector3f, var first: Int = 0, var count: Int = 0, var escape: Int = 0)
    /**
     * Some of one material's triangles, whose emission coordinates together cover the picture without
     * overlapping. That is what lets a point of the picture be turned back into a point of the scene,
     * so the picture itself can be sampled. [uv] holds six floats a triangle, folded into 0..1.
     */
    internal class Panel(val texture: Int, val triangles: List<Int>, val uv: FloatArray, var probability: Float = 0f)

    internal class Packed(val triangles: List<Triangle>, val nodes: List<Node>, val materials: MutableList<PathTraceMaterial>,
                          textures: List<PathTraceTexture>, val liveImages: List<PathTraceScreen> = emptyList()) {
        val textures = textures.toMutableList()
        /** The version of each live image the arrays below were made from. */
        val liveVersions = IntArray(liveImages.size)
        init { liveImages.forEachIndexed { i, _ -> takePicture(i) } }

        private val textureOffsets = textures.runningFold(0) { offset, t -> offset + 2 + t.width * t.height }
        /**
         * Two floats per entry: cumulative probability, then either a triangle index or minus one
         * minus a panel index. Entries past [emitterCount] are padding.
         */
        var emitterDistribution = FloatArray(0)
            private set
        /**
         * Two floats per triangle: its selection probability and area, zero for anything the sampler
         * cannot see. A triangle of a panel holds minus one minus the panel's index, then its own
         * record's place in the panel buffer.
         */
        var emitterLookup = FloatArray(0)
            private set
        var emitterCount = 0
            private set

        // Only geometry the direct sampler and a BSDF hit agree about. Stochastic coverage would
        // let the two strategies disagree about whether the emitter is there at all, and a
        // transmissive emitter is shaded on the glass path; both keep weight zero, which leaves
        // the BSDF-hit arm at MIS weight one and the estimate unchanged.
        private fun visible(m: PathTraceMaterial) = m.alphaMode == PathTraceMaterial.AlphaMode.OPAQUE && !m.transmission
        private fun area(t: Triangle) = 0.5 * Vector3f(t.p[1]).sub(t.p[0]).cross(Vector3f(t.p[2]).sub(t.p[0])).length()
        private val candidates = triangles.indices.filter { i ->
            val m = materials[triangles[i].material]
            visible(m) && (m.emissionRed > 0f || m.emissionGreen > 0f || m.emissionBlue > 0f)
        }

        val panels: List<Panel> = findPanels()
        // The panel buffer, in vec4s: one header per panel, three records per panel triangle, then one
        // block per picture. trace.comp reads the same layout.
        private val triangleStarts = panels.runningFold(panels.size) { at, p -> at + 3 * p.triangles.size }

        init {
            require(triangles.size < 1 shl 24) { "Emitter table stores triangle indices as exact floats" }
            weighEmitters(usePanels = true)
        }

        /** Take the newest picture of live image [i], answering false if it is the one already here. */
        fun takePicture(i: Int): Boolean {
            val picture = liveImages[i].picture
            if (picture.version == liveVersions[i]) return false
            textures[liveImages[i].index] = picture.texture
            liveVersions[i] = picture.version
            return true
        }

        /**
         * Rebuild the selection table for the pictures as they are now. With [usePanels] false every
         * triangle is its own entry and is sampled uniformly over its area.
         */
        fun weighEmitters(usePanels: Boolean) {
            // Emitted power: area times emitted luminance, doubled when both faces radiate.
            fun power(t: Triangle): Double {
                val m = materials[t.material]
                // The shader multiplies the factor by the emission texture, so weight by its mean too.
                val texture = textures.getOrNull(m.emissionTexture)?.mean
                val luminance = if (texture == null) 0.2126 * m.emissionRed + 0.7152 * m.emissionGreen + 0.0722 * m.emissionBlue
                    else 0.2126 * m.emissionRed * texture[0] + 0.7152 * m.emissionGreen * texture[1] + 0.0722 * m.emissionBlue * texture[2]
                return luminance * area(t) * (if (m.doubleSided) 2.0 else 1.0)
            }
            val used = if (usePanels) panels else emptyList()
            val grouped = used.flatMapTo(HashSet()) { it.triangles }
            val entries = candidates.filter { it !in grouped }.map { it to power(triangles[it]) } +
                used.mapIndexed { i, p -> -1 - i to p.triangles.sumOf { power(triangles[it]) } }
            val lit = entries.filter { it.second > 0.0 }
            val table = FloatArray(maxOf(1, candidates.size) * 2)
            val lookup = FloatArray(triangles.size * 2)
            used.forEachIndexed { i, panel ->
                panel.probability = 0f
                panel.triangles.forEachIndexed { j, id ->
                    lookup[2*id] = (-1 - i).toFloat()
                    lookup[2*id+1] = (triangleStarts[i] + 3 * j).toFloat()
                }
            }
            emitterCount = lit.size
            val total = lit.sumOf { it.second }
            var sum = 0.0
            var previous = 0f
            lit.forEachIndexed { i, (id, power) ->
                sum += power / total
                val cumulative = if (i == lit.lastIndex) 1f else sum.toFloat().coerceIn(previous, 1f)
                table[2*i] = cumulative
                table[2*i+1] = id.toFloat()
                // Match the actual uploaded CDF intervals; the pdf must come from the table, not the weight.
                if (id < 0) used[-1 - id].probability = cumulative - previous
                else {
                    lookup[2*id] = cumulative - previous
                    lookup[2*id+1] = area(triangles[id]).toFloat()
                }
                previous = cumulative
            }
            emitterDistribution = table
            emitterLookup = lookup
        }

        // ------------------------------------------------------------------ panels

        /**
         * Group textured emissive triangles into [Panel]s. A triangle whose coordinates leave one copy
         * of the picture, collapse to a line, or overlap every group it could join is left out, and
         * so is a group covering less than half the picture; those keep the per-triangle sampler.
         */
        private fun findPanels(): List<Panel> {
            val live = liveImages.map { it.index }.toSet()
            return candidates.groupBy { triangles[it].material }.flatMap { (material, ids) ->
                val texture = materials[material].emissionTexture
                if (texture !in textures.indices || ids.size > 256 || (texture !in live && textures[texture].leaves.count == 1))
                    return@flatMap emptyList()
                val groups = mutableListOf<MutableList<Pair<Int, FloatArray>>>()
                ids.forEach { id ->
                    val uv = foldedUV(triangles[id], textures[texture]) ?: return@forEach
                    val home = groups.firstOrNull { g -> g.size < 64 && g.none { overlap(it.second, uv) } }
                    if (home != null) home += id to uv else groups += mutableListOf(id to uv)
                }
                groups.filter { g -> g.sumOf { abs(doubleArea(it.second)) / 2 } >= 0.499 }.map { g ->
                    Panel(texture, g.map { it.first }, FloatArray(g.size * 6) { g[it / 6].second[it % 6] })
                }
            }
        }

        /** This triangle's emission coordinates moved into 0..1, or null if they do not map one-to-one. */
        private fun foldedUV(t: Triangle, image: PathTraceTexture): FloatArray? {
            val uv = t.uv ?: return null
            val out = FloatArray(6)
            for (axis in 0..1) {
                val wrap = if (axis == 0) image.wrapU else image.wrapV
                val values = FloatArray(3) { uv[it][4 + axis] }
                if (values.any { !it.isFinite() }) return null
                val cell = floor(values.average()).toInt()
                if (wrap == 1 && cell != 0) return null
                for (i in 0..2) {
                    val local = values[i] - cell
                    if (local < -1e-4f || local > 1.0001f) return null
                    out[2*i+axis] = (if (wrap == 2 && Math.floorMod(cell, 2) == 1) 1f - local else local).coerceIn(0f, 1f)
                }
            }
            return out.takeIf { abs(doubleArea(it)) > 1e-7 }
        }
        private fun doubleArea(uv: FloatArray): Double =
            (uv[2] - uv[0]).toDouble() * (uv[5] - uv[1]) - (uv[3] - uv[1]).toDouble() * (uv[4] - uv[0])

        /** Whether two triangles share area; touching along an edge does not count. */
        private fun overlap(a: FloatArray, b: FloatArray): Boolean {
            for (t in listOf(a, b)) for (i in 0..2) {
                val j = (i + 1) % 3
                val nx = (t[2*j+1] - t[2*i+1]).toDouble(); val ny = (t[2*i] - t[2*j]).toDouble()
                val length = hypot(nx, ny)
                fun range(p: FloatArray) = (0..2).map { (p[2*it] * nx + p[2*it+1] * ny) / length }.let { it.min() to it.max() }
                val (a0, a1) = range(a); val (b0, b1) = range(b)
                if (a1 <= b0 + 1e-5 || b1 <= a0 + 1e-5) return false
            }
            return true
        }

        private val pictures = panels.map { it.texture }.distinct()
        private fun leafCapacity(texture: Int) = this.textures[texture].let { maxOf(it.leafBudget, it.leaves.count) }
        private fun leafMapVec4s(texture: Int) = this.textures[texture].leaves.let { (it.columns * it.rows + 3) / 4 }
        private val pictureStarts = pictures.runningFold(triangleStarts.last()) { at, t ->
            at + 2 + 2 * leafCapacity(t) + leafMapVec4s(t)
        }
        val panelByteSize: Long get() = maxOf(1, pictureStarts.last()) * 16L
        val panelHeaderByteSize: Long get() = panels.size * 16L

        fun writePanelHeaders(out: ByteBuffer) = panels.forEachIndexed { i, p ->
            out.putFloat(p.probability).putFloat(pictureStarts[pictures.indexOf(p.texture)].toFloat())
                .putFloat(triangleStarts[i].toFloat()).putFloat(p.triangles.size.toFloat())
        }
        fun writePanels(out: ByteBuffer) {
            if (panels.isEmpty()) { repeat(4) { out.putFloat(0f) }; return }
            writePanelHeaders(out)
            panels.forEach { p -> p.triangles.forEachIndexed { j, id ->
                val uv = p.uv.copyOfRange(6*j, 6*j+6)
                val ax = uv[2] - uv[0]; val ay = uv[3] - uv[1]; val bx = uv[4] - uv[0]; val by = uv[5] - uv[1]
                val det = doubleArea(uv)
                // Area on the picture per area in the world: what turns a picture density into a surface one.
                out.putFloat(id.toFloat()).putFloat((abs(det) / 2 / area(triangles[id])).toFloat()).putFloat(uv[0]).putFloat(uv[1])
                out.putFloat((by / det).toFloat()).putFloat((-bx / det).toFloat()).putFloat((-ay / det).toFloat()).putFloat((ax / det).toFloat())
                out.putFloat(ax).putFloat(ay).putFloat(bx).putFloat(by)
            } }
            pictures.forEach { t ->
                val (offset, _) = leafRange(t)
                out.position(offset.toInt())
                writeLeaves(t, out)
            }
            out.position(out.capacity())
        }
        /** Byte offset and length of a picture's block in the panel buffer; a length of zero if no panel shows it. */
        fun leafRange(texture: Int): Pair<Long, Long> {
            val i = pictures.indexOf(texture)
            return if (i < 0) 0L to 0L else pictureStarts[i] * 16L to (pictureStarts[i+1] - pictureStarts[i]) * 16L
        }
        /** Write from the buffer's position, padding unused leaves so the block is always the same length. */
        fun writeLeaves(texture: Int, out: ByteBuffer) {
            val l = this.textures[texture].leaves
            val capacity = leafCapacity(texture)
            out.putFloat(l.count.toFloat()).putFloat(l.columns.toFloat()).putFloat(l.blockSize.toFloat()).putFloat((2 + 2 * capacity).toFloat())
            out.putFloat(l.width.toFloat()).putFloat(l.height.toFloat()).putFloat(0f).putFloat(0f)
            for (i in 0 until l.count) {
                out.putFloat(l.left(i).toFloat() / l.width).putFloat(l.top(i).toFloat() / l.height)
                    .putFloat(l.right(i).toFloat() / l.width).putFloat(l.bottom(i).toFloat() / l.height)
                out.putFloat(l.threshold[i]).putFloat(l.alias[i].toFloat()).putFloat(l.density(i))
                    .putFloat(l.cumulative[i])
            }
            repeat(8 * (capacity - l.count)) { out.putFloat(0f) }
            for (leaf in l.blockLeaf) out.putFloat(leaf.toFloat())
            repeat(4 * leafMapVec4s(texture) - l.blockLeaf.size) { out.putFloat(0f) }
        }

        // ----------------------------------------------------------------- writers

        val emitterByteSize: Long get() = emitterDistribution.size * 4L
        val emitterLookupByteSize: Long get() = emitterLookup.size * 4L
        fun writeEmitters(out: ByteBuffer) { emitterDistribution.forEach { out.putFloat(it) } }
        fun writeEmitterLookup(out: ByteBuffer) { emitterLookup.forEach { out.putFloat(it) } }
        /** Byte offset and length of one image in the texture buffer, header included. */
        fun textureRange(texture: Int): Pair<Long, Long> =
            textureOffsets[texture] * 16L to (textureOffsets[texture+1] - textureOffsets[texture]) * 16L
        fun writeTexture(t: PathTraceTexture, out: ByteBuffer) {
            out.putFloat(t.width.toFloat()).putFloat(t.height.toFloat()).putFloat(t.wrapU.toFloat()).putFloat(t.wrapV.toFloat())
            out.putFloat(if (t.nearest) 1f else 0f); repeat(3) { out.putFloat(0f) }
            val floats = out.asFloatBuffer().put(t.pixels)
            out.position(out.position() + 4 * floats.position())
        }
        val textureByteSize: Long get() = maxOf(1, textureOffsets.last()).toLong() * 16
        fun writeTextures(out: ByteBuffer) {
            if (textures.isEmpty()) { repeat(4) { out.putFloat(0f) }; return }
            textures.forEach { writeTexture(it, out) }
        }
        fun writeTriangles(out: ByteBuffer) { triangles.forEach { t ->
            t.p.forEachIndexed { i, v -> out.putFloat(v.x).putFloat(v.y).putFloat(v.z).putFloat(if (i == 0) t.material.toFloat() else 0f) }
            t.n.forEach { v -> out.putFloat(v.x).putFloat(v.y).putFloat(v.z).putFloat(0f) }
            for (corner in 0..2) for (i in 0..7) out.putFloat(t.uv?.get(corner)?.get(i) ?: 0f)
            for (corner in 0..2) {
                val c = t.color?.get(corner)
                out.putFloat(c?.x ?: 1f).putFloat(c?.y ?: 1f).putFloat(c?.z ?: 1f).putFloat(c?.w ?: 1f)
            }
        } }
        fun writeNodes(out: ByteBuffer) { nodes.forEach { n ->
            out.putFloat(n.lo.x).putFloat(n.lo.y).putFloat(n.lo.z).putFloat(0f)
            out.putFloat(n.hi.x).putFloat(n.hi.y).putFloat(n.hi.z).putFloat(0f)
            out.putInt(n.first).putInt(n.count).putInt(n.escape).putInt(0)
        } }
        fun writeMaterials(out: ByteBuffer) { materials.forEach { m ->
            out.putFloat(m.red).putFloat(m.green).putFloat(m.blue).putFloat(m.metallic)
            out.putFloat(m.emissionRed).putFloat(m.emissionGreen).putFloat(m.emissionBlue).putFloat(m.roughness)
            out.putFloat(if (m.transmission) 1f else 0f).putFloat(m.ior).putFloat(if (m.thinWalled) 1f else 0f)
                .putFloat(if (liveImages.any { it.index == m.emissionTexture }) 1f else 0f)
            // Solid absorption coefficients; thin-sheet transmission colour is stored directly.
            fun coefficient(c: Float) = if (m.thinWalled) c else -ln(c) / m.attenuationDistance
            out.putFloat(coefficient(m.attenuationRed)).putFloat(coefficient(m.attenuationGreen))
                .putFloat(coefficient(m.attenuationBlue)).putFloat(0f)
            for (index in listOf(m.baseColorTexture,m.metallicRoughnessTexture,m.emissionTexture,m.normalTexture)) {
                require(index == -1 || index in textures.indices) { "Unknown texture $index" }
                out.putInt(if (index < 0) -1 else textureOffsets[index])
            }
            out.putFloat(m.opacity).putFloat(m.alphaCutoff).putFloat(m.alphaMode.ordinal.toFloat()).putFloat(if (m.doubleSided) 1f else 0f)
            out.putFloat(m.normalScale); repeat(3) { out.putFloat(0f) }
            out.putFloat(m.scatterRed).putFloat(m.scatterGreen).putFloat(m.scatterBlue).putFloat(m.scatterAnisotropy)
        } }
    }
    internal fun pack(): Packed {
        require(triangles.isNotEmpty()) { "A path tracing scene needs at least one triangle" }
        val ordered = mutableListOf<Triangle>(); val nodes = mutableListOf<Node>()
        fun build(items: List<Triangle>) {
            val lo = Vector3f(Float.POSITIVE_INFINITY); val hi = Vector3f(Float.NEGATIVE_INFINITY)
            items.forEach { t -> t.p.forEach { p -> lo.min(p); hi.max(p) } }
            val node = Node(lo, hi); nodes += node
            if (items.size <= 4) { node.first = ordered.size; node.count = items.size; ordered += items }
            else {
                val extent = Vector3f(hi).sub(lo)
                val axis = if (extent.x >= extent.y && extent.x >= extent.z) 0 else if (extent.y >= extent.z) 1 else 2
                val sorted = items.sortedBy { t -> t.p.sumOf { p -> (if (axis == 0) p.x else if (axis == 1) p.y else p.z).toDouble() } }
                build(sorted.subList(0, sorted.size / 2)); build(sorted.subList(sorted.size / 2, sorted.size))
            }
            node.escape = nodes.size
        }
        build(triangles.toList())
        return Packed(ordered, nodes, materials.toMutableList(), textureData.toList(), liveImages.toList())
    }
}

/** Linear RGBA equirectangular image, top row = north pole; longitude atan2(z,x). */
class PathTraceEnvironment(val width: Int, val height: Int, rgba: FloatArray) {
    internal val pixels = rgba.copyOf()
    internal val distribution: FloatArray
    init {
        require(width > 0 && height > 0 && width.toLong() * height * 4 == pixels.size.toLong())
        require(pixels.all { it.isFinite() && it >= 0f })
        val weights = DoubleArray(width * height)
        val kernel = doubleArrayOf(0.125, 0.75, 0.125)
        // Integrate the bilinear footprint over a texel-sized UV cell: [1,6,1]/8 in each axis.
        // This changes only the sampling density, never the environment image itself.
        fun luminance(x: Int, y: Int): Double {
            val i = (y.coerceIn(0, height - 1) * width + Math.floorMod(x, width)) * 4
            return 0.2126 * pixels[i] + 0.7152 * pixels[i+1] + 0.0722 * pixels[i+2]
        }
        for (y in 0 until height) for (x in 0 until width) {
            var filtered = 0.0
            for (dy in -1..1) for (dx in -1..1)
                filtered += kernel[dy+1] * kernel[dx+1] * luminance(x+dx, y+dy)
            val solidAngle = 2 * PI / width * (cos(PI * y / height) - cos(PI * (y + 1) / height))
            weights[y * width + x] = filtered * solidAngle
        }
        val total = weights.sum()
        distribution = FloatArray(weights.size * 2)
        var sum = 0.0
        var previous = 0f
        weights.indices.forEach { i ->
            val y = i / width
            val uniform = (cos(PI*y/height) - cos(PI*(y+1)/height)) / (2 * width)
            sum += if (total > 0) weights[i] / total else uniform
            val cumulative = if (i == weights.lastIndex) 1f else sum.toFloat().coerceIn(previous, 1f)
            distribution[2*i] = cumulative
            // Match the actual uploaded CDF intervals, including any rounded-away tiny weights.
            // A separately sampled 5% uniform-sphere mixture supplies support everywhere.
            distribution[2*i+1] = cumulative - previous
            previous = cumulative
        }
    }
    companion object {
        /** OpenEXR, Radiance .hdr and STB-supported LDR files; STB converts LDR input to linear floats. */
        fun fromFile(@CompletesPath("*.{hdr,exr}") path: String): PathTraceEnvironment = fromResolvedFile(loaderFile(path).path)

        private fun fromResolvedFile(path: String): PathTraceEnvironment = MemoryStack.stackPush().use { stack ->
            if (path.endsWith(".exr", ignoreCase = true)) return@use fromExr(path)
            val w = stack.mallocInt(1); val h = stack.mallocInt(1); val channels = stack.mallocInt(1)
            stbi_set_flip_vertically_on_load_thread(0)
            val data = stbi_loadf(path, w, h, channels, 4) ?: error("Cannot load environment $path: ${stbi_failure_reason()}")
            try { PathTraceEnvironment(w[0], h[0], FloatArray(w[0] * h[0] * 4).also { data.get(it) }) }
            finally { stbi_image_free(data) }
        }
        private fun fromExr(path: String): PathTraceEnvironment = MemoryStack.stackPush().use { stack ->
            val out = stack.callocPointer(1); val w = stack.mallocInt(1); val h = stack.mallocInt(1); val err = stack.callocPointer(1)
            val result = TinyEXR.nLoadEXRWithLayer(MemoryUtil.memAddress(out), MemoryUtil.memAddress(w), MemoryUtil.memAddress(h),
                MemoryUtil.memAddress(stack.UTF8(path)), MemoryUtil.NULL, MemoryUtil.memAddress(err))
            if (result != TinyEXR.TINYEXR_SUCCESS) {
                val message = if (err[0] != 0L) MemoryUtil.memUTF8(err[0]) else "unknown EXR error"
                if (err[0] != 0L) TinyEXR.nFreeEXRErrorMessage(err[0])
                error("Cannot load environment $path: $message")
            }
            try {
                val count = Math.multiplyExact(Math.multiplyExact(w[0], h[0]), 4)
                PathTraceEnvironment(w[0], h[0], FloatArray(count).also { MemoryUtil.memFloatBuffer(out[0], count).get(it) })
            } finally { MemoryUtil.nmemFree(out[0]) }
        }
        fun constant(r: Float = 1f, g: Float = r, b: Float = r) = PathTraceEnvironment(1, 1, floatArrayOf(r, g, b, 1f))

        /**
         * The procedural atmosphere (`afield.graphics.sky.Atmosphere`) with the sun at [sunElevation] /
         * [sunAzimuth] degrees, baked at [width] x [height] with the sun disc folded into its texel by
         * `Atmosphere.addSunDisc`, so the environment's importance sampling finds the sun. [scale]
         * multiplies the radiance. Like any environment this is a snapshot: to move the sun, build a
         * new one and a new tracer.
         */
        fun fromAtmosphere(
            sunElevation: Double, sunAzimuth: Double = 0.0, width: Int = 512, height: Int = 256,
            scale: Double = 0.2, altitude: Double = 0.2,
            params: afield.graphics.sky.Atmosphere.Params = afield.graphics.sky.Atmosphere.Params(),
        ): PathTraceEnvironment {
            val sky = afield.graphics.sky.Atmosphere
            val sun = sky.direction(Math.toRadians(sunElevation), Math.toRadians(sunAzimuth))
            val rgba = sky.bakeEquirect(width, height, sun, params, altitude, scale = scale)
            sky.addSunDisc(rgba, width, height, sun, params, altitude, scale = scale)
            return PathTraceEnvironment(width, height, rgba)
        }
    }
}

/** CPU-owned linear RGBA texture. Wrap modes: 0 repeat, 1 clamp, 2 mirrored repeat. */
class PathTraceTexture(val width: Int, val height: Int, rgba: FloatArray,
                       val wrapU: Int = 0, val wrapV: Int = 0, val nearest: Boolean = false,
                       /** Pieces this image is cut into at most when it lights the scene. */
                       val leafBudget: Int = EmissionLeaves.DEFAULT_BUDGET) {
    internal val pixels = rgba.copyOf()
    /** Mean red, green and blue, for weighting a textured emitter by what it actually emits. */
    internal val mean: DoubleArray by lazy {
        val sum = DoubleArray(3)
        for (i in 0 until width * height) for (c in 0..2) sum[c] += pixels[4 * i + c]
        DoubleArray(3) { sum[it] / (width * height) }
    }
    /** Where to aim light samples on this image. Cut on first use. */
    internal val leaves: EmissionLeaves by lazy {
        EmissionLeaves.build(width, height, pixels, wrapU, wrapV, nearest, leafBudget)
    }
    init {
        require(width > 0 && height > 0 && width.toLong()*height*4 == pixels.size.toLong())
        require(wrapU in 0..2 && wrapV in 0..2)
        require(pixels.all { it.isFinite() && it >= 0f })
    }
}

/**
 * A flat window in the scene for [PathTracingRenderer.aim]: a parallelogram with one [corner] and the
 * two edges [across] and [up] leaving it. [share] of every opaque surface's bounces are aimed at a random
 * point of it.
 *
 * Put it over the thing the light has to come through: a pane of shaped glass, a lens, a doorway.
 */
data class PathTraceAim(
    val corner: Vector3f,
    val across: Vector3f,
    val up: Vector3f,
    val share: Float = 0.5f,
) {
    init {
        require(share > 0f && share < 1f) { "share must be between 0 and 1, both excluded, so every direction stays possible: $share" }
        require(Vector3f(across).cross(up).length() > 0f) { "the window's edges must not be parallel" }
    }
}
