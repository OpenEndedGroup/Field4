package afield.graphics.scene.fabricated

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Crosslight Hull's math without a GPU: the hull holds the camera frustum for any knee, only
 * faces with `h · D > 0` get a tile, the tiles fill the atlas without overlapping, every point in
 * the hull is looked up through a face whose tile holds it, and a caster upstream of a receiver
 * lands on the same texel at a smaller depth.
 */
class CrosslightHullTest {

	private val eye = doubleArrayOf(1.0, 2.0, -3.0)
	private val forward = doubleArrayOf(0.0, 0.0, 1.0)
	private val right = doubleArrayOf(1.0, 0.0, 0.0)
	private val up = doubleArrayOf(0.0, 1.0, 0.0)
	private val tanX = 0.7
	private val tanY = 0.45
	private val far = 30.0

	private fun hull(light: DoubleArray, knee: Double = 12.0, warp: Boolean = true) =
		CrosslightHull().also { it.warp = warp }.update(eye, forward, right, up, tanX, tanY, far, knee, light, 20.0, 2048, 1024)

	private fun frustumPoint(r: Random): DoubleArray {
		val d = 0.05 + r.nextDouble() * (far - 0.05)
		val x = (r.nextDouble() * 2 - 1) * d * tanX
		val y = (r.nextDouble() * 2 - 1) * d * tanY
		return doubleArrayOf(eye[0] + x, eye[1] + y, eye[2] + d)
	}

	private val lights = listOf(
		doubleArrayOf(0.3, -1.0, 0.2), doubleArrayOf(-0.8, -0.3, 0.5), doubleArrayOf(0.1, -0.2, -1.0),
		doubleArrayOf(0.95, -0.1, 0.0), doubleArrayOf(0.0, -1.0, 0.0), doubleArrayOf(0.4, -0.15, 1.0)
	)

	@Test
	fun theHullHoldsTheFrustumForEveryKnee() {
		val r = Random(4)
		for (knee in listOf(0.0, 1.0, 12.0, 1000.0)) {
			val h = hull(doubleArrayOf(0.3, -1.0, 0.2), knee)
			repeat(2000) { assertTrue(h.contains(frustumPoint(r)), "knee $knee") }
		}
	}

	@Test
	fun onlyFacesTheLightLeavesThroughGetTiles() {
		for (l in lights) {
			val h = hull(l)
			val d = CrosslightHull.normalize(l.copyOf())
			val expected = (0 until 5).filter { CrosslightHull.dot(h.planes[it], d) > 1e-4 }
			assertEquals(expected, h.faces.map { it.plane })
			assertTrue(h.faces.size in 1..4, "faces ${h.faces.size}")
		}
		// Straight down onto a level camera: the bottom side and nothing else... plus the far quad
		// only when it tilts towards the light, which a level camera's far quad does not.
		assertEquals(listOf(2), hull(doubleArrayOf(0.0, -1.0, 0.0)).faces.map { it.plane })
	}

	@Test
	fun tilesFillTheAtlasWithoutOverlap() {
		for (l in lights) {
			val h = hull(l)
			var x = 0.0
			for (f in h.faces) {
				assertEquals(x, f.tile[0], 1e-12)
				assertTrue(f.tile[2] > f.tile[0])
				assertEquals(0.0, f.tile[1]); assertEquals(1.0, f.tile[3])
				x = f.tile[2]
			}
			assertEquals(1.0, x, 1e-12)
		}
	}

	@Test
	fun everyPointProjectsIntoItsFacesTile() {
		val r = Random(9)
		for (l in lights) {
			val h = hull(l)
			repeat(3000) {
				val p = frustumPoint(r)
				val face = h.select(p)
				assertTrue(face >= 0)
				val (u, v, z) = h.project(face, p).toList()
				val t = h.faces[face].tile
				assertTrue(u >= t[0] - 1e-6 && u <= t[2] + 1e-6 && v >= -1e-6 && v <= 1 + 1e-6, "uv ($u, $v) outside tile ${t.toList()}")
				assertTrue(z in 0.0..1.0, "depth $z")
			}
		}
	}

	@Test
	fun anUpstreamCasterLandsOnTheSameTexelNearer() {
		val r = Random(11)
		for (l in lights) {
			val h = hull(l)
			repeat(500) {
				val p = frustumPoint(r)
				val face = h.select(p)
				val step = 0.5 + r.nextDouble() * 15.0
				val caster = CrosslightHull.add(p, CrosslightHull.scale(h.light, -step))
				val a = h.project(face, p)
				val b = h.project(face, caster)
				assertEquals(a[0], b[0], 1e-5)
				assertEquals(a[1], b[1], 1e-5)
				assertTrue(b[2] < a[2])
			}
		}
	}

	@Test
	fun neighbouringFacesAgreeAlongTheirSharedEdge() {
		// No seam: a point on the edge two exit faces share projects to the same depth through both.
		for (l in lights) {
			val h = hull(l)
			for (i in h.faces.indices) for (j in h.faces.indices) {
				if (i >= j) continue
				val shared = h.faces[i].polygon.filter { a -> h.faces[j].polygon.any { it === a } }
				if (shared.size < 2) continue
				val mid = CrosslightHull.scale(CrosslightHull.add(shared[0], shared[1]), 0.5)
				assertEquals(h.project(i, mid)[2], h.project(j, mid)[2], 1e-6)
			}
		}
	}

	@Test
	fun outsideTheHullIsLit() {
		val h = hull(doubleArrayOf(0.3, -1.0, 0.2))
		assertEquals(-1, h.select(doubleArrayOf(eye[0], eye[1], eye[2] + far + 1)))
		assertEquals(-1, h.select(doubleArrayOf(eye[0] + 100, eye[1], eye[2] + 5)))
		assertTrue(abs(h.depthMax - h.depthMin) > 0)
	}

	@Test
	fun theWarpKeepsCasterAndReceiverOnOneTexelEitherWay() {
		val r = Random(21)
		for (warp in listOf(true, false)) for (l in lights) {
			val h = hull(l, warp = warp)
			if (!warp) assertTrue(h.faces.none { it.warped })
			repeat(300) {
				val p = frustumPoint(r)
				val face = h.select(p)
				val caster = CrosslightHull.add(p, CrosslightHull.scale(h.light, -(0.3 + r.nextDouble() * 12.0)))
				val a = h.project(face, p)
				val b = h.project(face, caster)
				assertEquals(a[0], b[0], 1e-5)
				assertEquals(a[1], b[1], 1e-5)
				assertTrue(b[2] < a[2])
			}
		}
	}

	@Test
	fun theWarpShrinksTexelsNearTheCameraAndGrowsThemFarAway() {
		// Sun from the side and above: the bottom side face carries the ground near the camera.
		val l = doubleArrayOf(0.3, -1.0, 0.6)
		val warped = hull(l, warp = true)
		val flat = hull(l, warp = false)
		val bottomW = warped.faces.indexOfFirst { it.plane == 2 }
		val bottomF = flat.faces.indexOfFirst { it.plane == 2 }
		assertTrue(bottomW >= 0 && bottomF >= 0)
		val near = 12.0 + 2.0   // 2 m in front of the eye
		val farT = 12.0 + far
		assertTrue(warped.texelWorldAt(bottomW, near) < flat.texelWorldAt(bottomF, near),
			"near: warped ${warped.texelWorldAt(bottomW, near)} vs flat ${flat.texelWorldAt(bottomF, near)}")
		assertTrue(warped.texelWorldAt(bottomW, farT) > flat.texelWorldAt(bottomF, farT))
		// ... and the real projection agrees: one atlas texel spans less ground near the eye.
		val p = doubleArrayOf(eye[0], eye[1] - 1.5, eye[2] + 2.0)
		fun span(h: CrosslightHull, f: Int): Double {
			val a = h.project(f, p)
			val b = h.project(f, doubleArrayOf(p[0], p[1], p[2] + 0.01))
			return 0.01 / kotlin.math.hypot((a[0] - b[0]) * 2048, (a[1] - b[1]) * 1024)
		}
		assertEquals(bottomW, warped.select(p))
		assertTrue(span(warped, bottomW) < span(flat, flat.select(p)))
	}

	@Test
	fun everyFaceKeepsTheWindingOfTheOrthographicMap() {
		// A triangle on the face plane must not be mirrored in the atlas, or culling drops it.
		for (warp in listOf(true, false)) for (l in lights) {
			val h = hull(l, warp = warp)
			for ((i, f) in h.faces.withIndex()) {
				val n = h.planes[f.plane]
				val c = f.polygon.reduce { a, b -> CrosslightHull.add(a, b) }.let { CrosslightHull.scale(it, 1.0 / f.polygon.size) }
				val a = CrosslightHull.add(c, CrosslightHull.scale(f.e1, 0.1))
				val b = CrosslightHull.add(c, CrosslightHull.scale(CrosslightHull.cross(n, f.e1), 0.1))
				val pc = h.project(i, c); val pa = h.project(i, a); val pb = h.project(i, b)
				// u follows e1 and v follows n × e1 on every face, warped or not.
				val z = (pa[0] - pc[0]) * (pb[1] - pc[1]) - (pa[1] - pc[1]) * (pb[0] - pc[0])
				assertTrue(z > 0, "warp $warp face ${f.plane} winding $z")
			}
		}
	}
}
