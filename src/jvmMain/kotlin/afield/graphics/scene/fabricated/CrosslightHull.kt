package afield.graphics.scene.fabricated

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The geometry of a Crosslight Hull directional shadow, without a GPU: the hull around the camera's
 * view, which of its faces the sunlight leaves through, the projection that renders depth onto each
 * of those faces, how the faces share one depth atlas, and which face a world point is looked up
 * through.
 *
 * **The hull.** The camera frustum out to [far] is enclosed in a pyramid whose apex sits [knee]
 * behind the eye on the view axis and whose base is the camera's own far rectangle. At view depth
 * `d` the pyramid's half-width is `(d + s) · f · t / (f + s)` against the frustum's `d · t`, which is
 * never smaller for `d ≤ f`, so the hull is conservative for every knee `s ≥ 0`. A knee of 0 is the
 * frustum itself (perspective); a large knee pulls the sides towards parallel (orthographic). The
 * hull has five planes: four triangular sides and the far quad.
 *
 * **The faces.** A plane with outward normal `h` catches the sun's rays where `h · D > 0`, `D` being
 * the direction the light travels: rays enter the hull through the other faces and leave through
 * these, usually two or three. Every point of the hull lies on exactly one ray, and that ray leaves
 * through exactly one of them.
 *
 * **Depth per face.** Each exit face gets an orthographic projection along `D` onto its own plane,
 * with in-plane axes along the face's longest edge and across it, normalised to the face's bounding
 * rectangle. Depth is `D · x`, normalised over the hull's range extended [reach] upstream so casters
 * between the sun and the hull still land. Because the projection runs along the light, a caster and
 * every receiver it shades project to the same point of the same face, wherever the caster is.
 *
 * **The atlas.** The exit faces are strip-packed side by side into one atlas, each the full height,
 * widths in proportion to their rectangles' aspect ratios so a texel covers the same shape of plane
 * on every face.
 *
 * **Lookup.** A receiver `p` inside the hull follows `D` to the first exit plane it crosses,
 * `argmin (d_i − h_i·p) / (h_i·D)`, and samples that face's tile. Points outside the hull are lit.
 * Neighbouring faces meet along the hull's edges, where both projections agree on the plane line, so
 * there is no cascade seam to blend.
 *
 * Method after FirstFinal Studio's Crosslight Hull explainer
 * (https://firstfinal.studio/media/demos/crosslight-hull/index.html). That design warps the frustum
 * projectively and renders each face in the warped space, where the sun becomes a point light; this
 * version keeps the closed-form knee for the hull's shape and projects orthographically in world
 * space, so each face has uniform texel density. No code was taken from it.
 */
class CrosslightHull {

	/** One exit face, its plane, its projection and its tile of the atlas. */
	class Face(
		/** Index of this face's plane in [planes]: 0 top, 1 left, 2 bottom, 3 right, 4 far. */
		val plane: Int,
		/** World-space corners of the face polygon. */
		val polygon: List<DoubleArray>,
		/** In-plane axes (unit, orthogonal). */
		val e1: DoubleArray,
		val e2: DoubleArray,
		/** The polygon's rectangle in (e1, e2): u0, v0, u1, v1. */
		val rect: DoubleArray,
		/** Atlas uv rectangle: u0, v0, u1, v1. */
		var tile: DoubleArray = doubleArrayOf(0.0, 0.0, 1.0, 1.0),
		/**
		 * World → atlas clip, column-major: x/w, y/w in atlas NDC (uv = 0.5 + 0.5 x/w, 0.5 − 0.5 y/w),
		 * z the depth 0…1 itself (not divided by w), w 1 for the far face and the distance from the
		 * apex along the view for a warped side face.
		 */
		val matrix: FloatArray = FloatArray(16),
		/** True for a side face rendered through the knee warp; false for an orthographic one. */
		val warped: Boolean = false,
		/** A warped face's near distance from the apex: the least any visible point's light ray reaches it at. */
		val t0: Double = 1.0
	)

	/** The view axis, and the far distance from the apex (eye-to-far plus the knee). */
	val axis = DoubleArray(3)
	var t1 = 2.0
		private set

	/** Warp the side faces with the knee (true), or render every face orthographically (false). */
	var warp = true

	/** Apex then the four far corners (right-up, left-up, left-down, right-down). */
	val vertices = Array(5) { DoubleArray(3) }

	/** Outward plane per face as (nx, ny, nz, d) with `n · x ≤ d` inside: four sides, then far. */
	val planes = Array(5) { DoubleArray(4) }

	/** The faces the light leaves through, in plane order, with their tiles. */
	val faces = ArrayList<Face>()

	/** World-space depth range along the light that maps to 0…1. */
	var depthMin = 0.0
		private set
	var depthMax = 1.0
		private set

	/** Light direction this hull was built for (unit, the way the light travels). */
	val light = DoubleArray(3)

	/**
	 * Rebuild for a camera at [eye] looking along [forward] with [right] and [up] (unit, orthogonal),
	 * tangents of the half field of view [tanX], [tanY], out to [far], with warp [knee], for light
	 * travelling along [lightDir], packing into an atlas of [atlasWidth] × [atlasHeight] texels.
	 */
	fun update(
		eye: DoubleArray, forward: DoubleArray, right: DoubleArray, up: DoubleArray,
		tanX: Double, tanY: Double, far: Double, knee: Double,
		lightDir: DoubleArray, reach: Double,
		atlasWidth: Int, atlasHeight: Int
	): CrosslightHull {
		val s = max(knee, 0.0)
		val d = normalize(lightDir.copyOf())
		d.copyInto(light)
		val apex = add(eye, scale(forward, -s))
		apex.copyInto(vertices[0])
		forward.copyInto(axis)
		t1 = far + s
		val signs = arrayOf(intArrayOf(1, 1), intArrayOf(-1, 1), intArrayOf(-1, -1), intArrayOf(1, -1))
		for (k in 0 until 4) {
			val c = add(add(add(eye, scale(forward, far)), scale(right, signs[k][0] * far * tanX)), scale(up, signs[k][1] * far * tanY))
			c.copyInto(vertices[k + 1])
		}
		val centre = DoubleArray(3)
		for (v in vertices) for (i in 0..2) centre[i] += v[i] / 5.0
		for (k in 0 until 4) setPlane(planes[k], vertices[0], vertices[k + 1], vertices[(k + 1) % 4 + 1], centre)
		setPlane(planes[4], vertices[1], vertices[2], vertices[3], centre)

		depthMin = Double.POSITIVE_INFINITY
		depthMax = Double.NEGATIVE_INFINITY
		for (v in vertices) {
			depthMin = min(depthMin, dot(v, d))
			depthMax = max(depthMax, dot(v, d))
		}
		depthMin -= max(reach, 0.0)

		faces.clear()
		for (p in 0 until 5) {
			val n = planes[p]
			if (dot(n, d) <= EXIT_EPSILON) continue
			val polygon = if (p < 4) listOf(vertices[0], vertices[p + 1], vertices[(p + 1) % 4 + 1]) else (1..4).map { vertices[it] }
			var e1 = doubleArrayOf(0.0, 0.0, 0.0)
			var longest = -1.0
			for (i in polygon.indices) {
				val e = sub(polygon[(i + 1) % polygon.size], polygon[i])
				val l = dot(e, e)
				if (l > longest) { longest = l; e1 = e }
			}
			e1 = normalize(e1)
			val e2 = normalize(cross(n, e1))
			val rect = doubleArrayOf(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY)
			for (c in polygon) {
				val u = dot(c, e1); val v = dot(c, e2)
				rect[0] = min(rect[0], u); rect[1] = min(rect[1], v)
				rect[2] = max(rect[2], u); rect[3] = max(rect[3], v)
			}
			// The warp's near distance: the least distance from the apex at which any visible point's
			// light ray meets this plane. The visible points lie in the hull of the eye and the far
			// corners, and sliding onto the plane is affine, so a vertex attains it.
			val k = dot(n, d)
			val t0 = (listOf(eye) + (1..4).map { vertices[it] }).minOf { x ->
				val slid = sub(x, scale(d, (dot(n, x) - n[3]) / k))
				dot(sub(slid, apex), forward)
			}
			// Warp only a face whose visible part spans a real range of distances: when every visible
			// ray meets it near the far end (t0 close to t1) the warp has nothing to spread.
			if (p < 4 && warp && t0 > 0.05 * t1 && t0 < 0.8 * t1) {
				// Warped side face: across = (e·(x'−apex)) / t along the far edge, along = the
				// perspective remap of t; rect holds the across range, 0…1 along.
				// Same handedness as the orthographic faces' (e1, n × e1), so triangles keep their
				// winding in the atlas (CrosslightHullTest checks it).
				var edge = normalize(sub(polygon[2], polygon[1]))
				if (dot(cross(edge, forward), n) < 0) edge = scale(edge, -1.0)
				val ua = dot(sub(polygon[1], apex), edge) / t1
				val ub = dot(sub(polygon[2], apex), edge) / t1
				faces += Face(p, polygon, edge, e2, doubleArrayOf(min(ua, ub), 0.0, max(ua, ub), 1.0), warped = true, t0 = t0)
			} else faces += Face(p, polygon, e1, e2, rect)
		}
		pack(atlasWidth, atlasHeight)
		for (f in faces) writeMatrix(f)
		return this
	}

	/** Strip-pack [faces] into the atlas: full height each, widths by aspect ratio, on whole texels. */
	private fun pack(atlasWidth: Int, atlasHeight: Int) {
		if (faces.isEmpty()) return
		val aspects = faces.map {
			(if (it.warped) (it.rect[2] - it.rect[0]) * t1 / (t1 - it.t0)
			else (it.rect[2] - it.rect[0]) / max(it.rect[3] - it.rect[1], 1e-9)).coerceIn(0.25, 4.0)
		}
		val total = aspects.sum()
		var x = 0
		for ((i, f) in faces.withIndex()) {
			val w = if (i == faces.lastIndex) atlasWidth - x else max(1, Math.round(atlasWidth * aspects[i] / total).toInt()).coerceAtMost(atlasWidth - x - (faces.size - 1 - i))
			f.tile = doubleArrayOf(x.toDouble() / atlasWidth, 0.0, (x + w).toDouble() / atlasWidth, 1.0)
			x += w
		}
		atlasTexels[0] = atlasWidth
		atlasTexels[1] = atlasHeight
	}

	private val atlasTexels = IntArray(2)

	private fun writeMatrix(f: Face) {
		val n = planes[f.plane]
		val k = dot(n, light)
		val m = f.matrix
		// x' = x − D (n·x − d)/k: the point slid along the light onto the face plane. Any linear
		// read of x' is (row · x + const); returns that row and constant for direction e about origin o.
		fun lin(e: DoubleArray, o: DoubleArray): DoubleArray {
			val ed = dot(e, light) / k
			return doubleArrayOf(e[0] - ed * n[0], e[1] - ed * n[1], e[2] - ed * n[2], ed * n[3] - dot(e, o))
		}
		val zero = doubleArrayOf(0.0, 0.0, 0.0)
		val span = depthMax - depthMin
		val zRow = doubleArrayOf(light[0] / span, light[1] / span, light[2] / span, -depthMin / span)
		val xRow: DoubleArray
		val yRow: DoubleArray
		val wRow: DoubleArray
		if (f.warped) {
			val apex = vertices[0]
			val t = lin(axis, apex)            // distance from the apex along the view
			val c = lin(f.e1, apex)            // offset along the far edge
			val (u0, _, u1, _) = f.rect.toList()
			val (tu0, _, tu1, _) = f.tile.toList()
			// clip x = (2 tu0 − 1) t + 2 (tu1 − tu0) (c − u0 t)/(u1 − u0)
			val a = 2.0 * (tu1 - tu0) / (u1 - u0)
			xRow = DoubleArray(4) { (2 * tu0 - 1 - a * u0) * t[it] + a * c[it] }
			// v = t1 (t − t0) / (t (t1 − t0)); clip y = t − 2 t1 (t − t0)/(t1 − t0)
			val g = 2.0 * t1 / (t1 - f.t0)
			yRow = DoubleArray(4) { t[it] - g * t[it] }.also { it[3] += g * f.t0 }
			wRow = t
		} else {
			fun row(e: DoubleArray, lo: Double, hi: Double, tileLo: Double, tileHi: Double, sign: Double): DoubleArray {
				val r = lin(e, zero)
				val a = (tileHi - tileLo) / (hi - lo)
				val b = tileLo - lo * a
				return doubleArrayOf(sign * 2 * a * r[0], sign * 2 * a * r[1], sign * 2 * a * r[2], sign * (2 * (a * r[3] + b) - 1))
			}
			xRow = row(f.e1, f.rect[0], f.rect[2], f.tile[0], f.tile[2], 1.0)
			yRow = row(f.e2, f.rect[1], f.rect[3], f.tile[1], f.tile[3], -1.0)
			wRow = doubleArrayOf(0.0, 0.0, 0.0, 1.0)
		}
		for ((r, row) in listOf(xRow, yRow, zRow, wRow).withIndex()) {
			for (i in 0..2) m[4 * i + r] = row[i].toFloat()
			m[12 + r] = row[3].toFloat()
		}
	}

	/** True when [p] is inside all five planes, within [eps]. */
	fun contains(p: DoubleArray, eps: Double = 1e-6): Boolean = planes.all { dot(it, p) - it[3] <= eps * (1.0 + abs(it[3])) }

	/** Index into [faces] of the face [p] is looked up through, or -1 outside the hull. */
	fun select(p: DoubleArray): Int {
		if (!contains(p)) return -1
		var best = -1
		var bestT = Double.POSITIVE_INFINITY
		for ((i, f) in faces.withIndex()) {
			val n = planes[f.plane]
			val t = (n[3] - dot(n, p)) / dot(n, light)
			if (t < bestT) { bestT = t; best = i }
		}
		return best
	}

	/** Atlas (u, v, depth) of [p] under face [face], in the lighting pass's convention. */
	fun project(face: Int, p: DoubleArray): DoubleArray {
		val m = faces[face].matrix
		val cx = m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12]
		val cy = m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13]
		val cz = m[2] * p[0] + m[6] * p[1] + m[10] * p[2] + m[14]
		val cw = m[3] * p[0] + m[7] * p[1] + m[11] * p[2] + m[15]
		return doubleArrayOf(0.5 + 0.5 * cx / cw, 0.5 - 0.5 * cy / cw, cz)
	}

	/**
	 * World size of one atlas texel on face [face] at distance [t] from the apex along the view
	 * (ignored for an orthographic face): the larger of its two axes.
	 */
	fun texelWorldAt(face: Int, t: Double): Double {
		val f = faces[face]
		val w = (f.tile[2] - f.tile[0]) * atlasTexels[0]
		val h = (f.tile[3] - f.tile[1]) * atlasTexels[1]
		if (!f.warped) return max((f.rect[2] - f.rect[0]) / max(w, 1.0), (f.rect[3] - f.rect[1]) / max(h, 1.0))
		return max(t * (f.rect[2] - f.rect[0]) / max(w, 1.0), t * t * (t1 - f.t0) / (t1 * f.t0 * max(h, 1.0)))
	}

	/**
	 * The GPU layout of this hull: [HEADER] floats (face count, debug view, world bias, 0, light
	 * direction xyz, 0, apex xyz, 0, view axis xyz, 0), the five planes (four floats each), then per
	 * face its matrix (16, column-major), tile (4), plane index, texel-size coefficients (a, b, c:
	 * a texel at apex distance t is max(c, a t², b t) world units), atlas width and height, 0, 0.
	 */
	fun write(out: (Int, Float) -> Unit, debugView: Int = 0, worldBias: Double = 0.03) {
		for (i in 0 until FLOATS) out(i, 0f)
		out(0, faces.size.toFloat())
		out(1, debugView.toFloat())
		out(2, worldBias.toFloat())
		out(3, (1.0 / (depthMax - depthMin)).toFloat())
		for (i in 0..2) {
			out(4 + i, light[i].toFloat())
			out(8 + i, vertices[0][i].toFloat())
			out(12 + i, axis[i].toFloat())
		}
		for (p in 0 until 5) for (i in 0..3) out(HEADER + 4 * p + i, planes[p][i].toFloat())
		for ((fi, f) in faces.withIndex()) {
			val base = HEADER + 20 + FACE_STRIDE * fi
			for (i in 0 until 16) out(base + i, f.matrix[i])
			for (i in 0..3) out(base + 16 + i, f.tile[i].toFloat())
			out(base + 20, f.plane.toFloat())
			if (f.warped) {
				val w = (f.tile[2] - f.tile[0]) * atlasTexels[0]
				out(base + 21, ((t1 - f.t0) / (t1 * f.t0 * atlasTexels[1])).toFloat())
				out(base + 22, ((f.rect[2] - f.rect[0]) / w).toFloat())
			} else out(base + 23, texelWorldAt(fi, 0.0).toFloat())
			out(base + 24, atlasTexels[0].toFloat())
			out(base + 25, atlasTexels[1].toFloat())
		}
	}

	/** One line: the faces lit and their tiles in texels. */
	fun describe(): String =
		"crosslight hull: ${faces.size} lit face(s) " + faces.joinToString(", ") {
			"${FACE_NAMES[it.plane]} ${Math.round((it.tile[2] - it.tile[0]) * atlasTexels[0])}×${atlasTexels[1]}"
		}

	companion object {
		const val HEADER = 16
		const val FACE_STRIDE = 28
		/** Floats the GPU buffer needs: header, planes, five faces. */
		const val FLOATS = HEADER + 20 + 5 * FACE_STRIDE
		val FACE_NAMES = listOf("top", "left", "bottom", "right", "far")
		private const val EXIT_EPSILON = 1e-4

		internal fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
		internal fun add(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[0] + b[0], a[1] + b[1], a[2] + b[2])
		internal fun sub(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[0] - b[0], a[1] - b[1], a[2] - b[2])
		internal fun scale(a: DoubleArray, s: Double) = doubleArrayOf(a[0] * s, a[1] * s, a[2] * s)
		internal fun cross(a: DoubleArray, b: DoubleArray) =
			doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

		internal fun normalize(a: DoubleArray): DoubleArray {
			val l = sqrt(dot(a, a))
			if (l > 0) for (i in 0..2) a[i] /= l
			return a
		}

		/** Plane through [a], [b], [c], normal turned away from [inside]. */
		private fun setPlane(out: DoubleArray, a: DoubleArray, b: DoubleArray, c: DoubleArray, inside: DoubleArray) {
			var n = normalize(cross(sub(b, a), sub(c, a)))
			if (dot(n, inside) - dot(n, a) > 0) n = scale(n, -1.0)
			out[0] = n[0]; out[1] = n[1]; out[2] = n[2]; out[3] = dot(n, a)
		}
	}
}
