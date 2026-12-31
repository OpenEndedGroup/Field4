@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.lang.solidsl

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * [SolidFaces.nearest] in GLSL: a distance function that also says which face it came from.
 *
 * It is written in the same scalar, straight-line text as [toGlsl], so the same reader can run it back against the
 * Kotlin. It computes a good deal more than a distance does, so march with [toGlsl] and call this once, at the hit.
 */

/**
 * A distance function that names faces.
 *
 * @property glsl `float <functionName>(vec3 p, out vec4 face) { … }`. It returns the distance and sets `face` to
 *   (id, other, share, margin): `id` is the face's place in [faces], `share` how much of the surface here is its own
 *   (1 off a blend), and `margin` how far it was ahead, 0 on an edge. `other` is the face it is blended with, or off a
 *   blend the face past the nearest edge; -1 when there is none.
 * @property faces the faces, in id order.
 */
data class GlslFaces(val glsl: String, val functionName: String, val faces: List<SolidFace>, val statementCount: Int)

/** This shape as a GLSL function that returns the distance and names the face. See [GlslFaces]. */
fun SolidExpr.toGlslFaces(functionName: String = "sdSolidFace"): GlslFaces {
    val w = GlslWriter()
    w.line("float $functionName(vec3 p, out vec4 face) {")
    val r = NameEmitter(w).solid(this, GlslPoint(w.assign("x", "p.x"), w.assign("y", "p.y"), w.assign("z", "p.z")), 0, false)
    // off a blend the second face is the rival
    val other = w.assign("t", "(${r.share2} > 0.0) ? ${r.id2} : ${r.rival}")
    w.line("    face = vec4(${r.id}, $other, ${r.share}, ${r.margin});")
    w.line("    return ${r.d};")
    w.line("}")
    return GlslFaces(w.text(), functionName, faces().all, w.count)
}

/** `Named` in GLSL variables, keeping the two largest shares, which is all that a later choice can need. */
private data class GlslNamed(
    val d: String, val id: String, val share: String, val id2: String, val share2: String, val margin: String, val rival: String,
)

private const val FAR = "1.0E18"
private const val NONE = "-1.0"

private class NameEmitter(val w: GlslWriter) {

    private fun t(expr: String) = w.assign("t", expr)
    private fun pick(c: String, a: String, b: String) = if (a == b) a else t("($c > 0.5) ? $a : $b")
    private fun flag(comparison: String) = t("($comparison) ? 1.0 : 0.0")
    private fun id(n: Int) = "$n.0"

    private fun one(d: String, id: String, margin: String = FAR, rival: String = NONE) = GlslNamed(d, id, "1.0", NONE, "0.0", margin, rival)
    private val nothing = GlslNamed(FAR, NONE, "1.0", NONE, "0.0", FAR, NONE)

    private fun pick(c: String, a: GlslNamed, b: GlslNamed) = GlslNamed(
        pick(c, a.d, b.d), pick(c, a.id, b.id), pick(c, a.share, b.share), pick(c, a.id2, b.id2),
        pick(c, a.share2, b.share2), pick(c, a.margin, b.margin), pick(c, a.rival, b.rival),
    )

    private fun beat(win: GlslNamed, lose: String, gap: String) =
        win.copy(margin = t("min($gap, ${win.margin})"), rival = t("($gap < ${win.margin}) ? $lose : ${win.rival}"))

    private fun choose(a: GlslNamed, b: GlslNamed, test: String): GlslNamed {
        val c = flag("${a.d} $test ${b.d}")
        return beat(pick(c, a, b), pick(c, b.id, a.id), t("abs(${a.d} - ${b.d})"))
    }

    private fun lower(a: GlslNamed, b: GlslNamed) = choose(a, b, "<=")
    private fun higher(a: GlslNamed, b: GlslNamed) = choose(a, b, ">=")
    private fun GlslNamed.negated() = copy(d = t("-$d"))

    private fun blended(d: String, a: GlslNamed, b: GlslNamed, h: String, full: String, gap: String = t("abs(${a.d} - ${b.d})")): GlslNamed {
        val a1 = t("${a.share} * $h"); val a2 = t("${a.share2} * $h")
        val b1 = t("${b.share} * (1.0 - $h)"); val b2 = t("${b.share2} * (1.0 - $h)")
        val c = flag("$a1 >= $b1")
        val lose = pick(c, b, a)
        val inside = t("${flag("$h > 0.0")} * ${flag("$h < 1.0")}")
        val past = t("${lose.margin} + $gap")
        val lead = beat(
            pick(c, a, b),
            pick(t("$inside * ${flag("$past <= $full")}"), lose.rival, lose.id),
            pick(inside, t("min($past, $full)"), gap),
        )
        // the runner-up is the leader's own second, or the other one's first
        val own = pick(c, a2, b2); val theirs = pick(c, b1, a1)
        val s = flag("$own >= $theirs")
        return lead.copy(
            d = d, share = t("max($a1, $b1)"),
            id2 = pick(s, lead.id2, pick(c, b.id, a.id)), share2 = t("max($own, $theirs)"),
        )
    }

    private fun scaled(n: GlslNamed, k: String) =
        n.copy(d = t("${n.d} * $k"), margin = if (n.margin == FAR) FAR else t("${n.margin} * $k"))

    fun solid(e: SolidExpr, p: GlslPoint, base: Int, grown: Boolean): GlslNamed {
        fun starts(): List<Int> = e.children().runningFold(base) { at, c -> at + facesIn(c) }
        fun children(grows: Boolean = false) =
            e.children().zip(starts()).mapIndexed { i, (c, at) ->
                solid(c, p, at, grown || grows).let { if (i > 0 && (e is SolidExpr.Difference || e is SolidExpr.SmoothDifference)) it.negated() else it }
            }
        return when (e) {
            is SolidExpr.Sphere -> one(emitSolid(e, p, w), id(base))

            is SolidExpr.Cuboid -> box(emitSolid(e, p, w), listOf(p.x to e.x / 2, p.y to e.y / 2, p.z to e.z / 2), base, grown)

            is SolidExpr.Cylinder -> cylinder(e, p, base, grown)

            is SolidExpr.Extrude -> extrude(e, p, base, grown)

            is SolidExpr.Revolve -> {
                val body = profile(e.profile, t("sqrt(${p.x} * ${p.x} + ${p.y} * ${p.y})"), p.z, base + 2, grown)
                if (e.degrees >= 360.0) body else {
                    val a = Math.toRadians(e.degrees)
                    val start = one(t("-${p.y}"), id(base))
                    val end = one(t("-(${w.lit(sin(a))} * ${p.x} - ${w.lit(cos(a))} * ${p.y})"), id(base + 1))
                    higher(body, if (e.degrees > 180.0) lower(start, end) else higher(start, end))
                }
            }

            is SolidExpr.Gyroid -> {
                val s = w.lit(e.scale)
                val g = t(
                    "sin(${p.x} * $s) * cos(${p.y} * $s) + sin(${p.y} * $s) * cos(${p.z} * $s) + sin(${p.z} * $s) * cos(${p.x} * $s)",
                )
                val c = flag("$g >= 0.0")
                one(t("abs($g) - ${w.lit(e.thickness)}"), pick(c, id(base), id(base + 1)), t("2.0 * abs($g)"), pick(c, id(base + 1), id(base)))
            }

            SolidExpr.Empty -> nothing

            is SolidExpr.Translate, is SolidExpr.Rotate, is SolidExpr.Mirror, is SolidExpr.Fold, is SolidExpr.Repeat ->
                solid(e.children().single(), emitMoved(e, p, w), base, grown)

            is SolidExpr.Scale -> scaled(solid(e.child, emitMoved(e, p, w), base, grown), w.lit(min(abs(e.x), min(abs(e.y), abs(e.z)))))

            is SolidExpr.Round -> solid(e.child, p, base, grown || e.radius != 0.0).let { it.copy(d = t("${it.d} - ${w.lit(e.radius)}")) }

            is SolidExpr.Shell -> {
                val n = solid(e.child, p, base, true)
                val shift = t("(${n.d} < 0.0) ? ${id(facesIn(e.child))} : 0.0")
                val gap = t("2.0 * abs(${n.d})")
                n.copy(
                    d = t("abs(${n.d}) - ${w.lit(e.thickness)}"),
                    id = t("${n.id} + $shift"), id2 = t("${n.id2} + $shift"), margin = t("min($gap, ${n.margin})"),
                    rival = t(
                        "($gap < ${n.margin}) ? ${n.id} + ${id(facesIn(e.child))} - $shift : ((${n.rival} < 0.0) ? ${n.rival} : ${n.rival} + $shift)",
                    ),
                )
            }

            is SolidExpr.Union -> children().reduceOrNull(::lower) ?: nothing
            is SolidExpr.Intersect -> children().reduceOrNull(::higher) ?: nothing
            is SolidExpr.Difference -> children().reduceOrNull(::higher) ?: nothing

            is SolidExpr.SmoothUnion -> {
                val (a, b) = children(grows = true)
                val k = max(e.k, 1e-9)
                blended(emitSmoothMin(a.d, b.d, k, w), a, b, t("clamp(0.5 + 0.5 * (${b.d} - ${a.d}) / ${w.lit(k)}, 0.0, 1.0)"), full = w.lit(k))
            }

            is SolidExpr.SmoothDifference -> {
                val (a, b) = children(grows = true)
                val k = max(e.k, 1e-9)
                blended(emitSmoothMax(a.d, b.d, k, w), a, b, t("clamp(0.5 - 0.5 * (${b.d} - ${a.d}) / ${w.lit(k)}, 0.0, 1.0)"), full = w.lit(k))
            }
        }
    }

    /** A box of any dimension: the furthest-out side wins, and outside an edge the sides share. */
    private fun box(d: String, axes: List<Pair<String, Double>>, base: Int, grown: Boolean): GlslNamed {
        val q = axes.map { (c, h) -> t("abs($c) - ${w.lit(h)}") }
        val ids = axes.mapIndexed { i, (c, _) -> t("($c >= 0.0) ? ${id(base + 2 * i)} : ${id(base + 2 * i + 1)}") }
        var best = q[0]; var bestId = ids[0]; var next = "-$FAR"; var nextId = NONE; var at = t("abs(${axes[0].first})")
        for (i in 1 until q.size) {
            val c = flag("${q[i]} > $best")
            val s = flag("${q[i]} > $next")
            // the loser of this comparison is in the running for second
            nextId = pick(c, bestId, pick(s, ids[i], nextId))
            next = pick(c, best, pick(s, q[i], next))
            at = pick(c, t("abs(${axes[i].first})"), at)
            bestId = pick(c, ids[i], bestId)
            best = pick(c, q[i], best)
        }
        val gap = t(if (grown) "$best - min($next, 0.0)" else "$best - $next")
        val across = t("2.0 * $at")
        // sides come in pairs from [base], so the opposite one is one up or one down
        val opposite = t("$bestId + 1.0 - 2.0 * (($bestId - ${id(base)}) - 2.0 * floor(($bestId - ${id(base)}) / 2.0))")
        val n = one(d, bestId, t("min($gap, $across)"), t("($gap < $across) ? $nextId : $opposite"))
        if (!grown) return n
        val out = t(q.joinToString(" + ") { "max($it, 0.0)" })
        val c = flag("$next > 0.0")
        return n.copy(
            share = t("($c > 0.5) ? $best / $out : 1.0"), id2 = nextId, share2 = t("($c > 0.5) ? $next / $out : 0.0"),
        )
    }

    private fun cylinder(e: SolidExpr.Cylinder, p: GlslPoint, base: Int, grown: Boolean): GlslNamed {
        val d = emitSolid(e, p, w)
        val h = abs(e.height) / 2
        val (nr, nz) = wallNormal(2 * h, e.radiusLow, e.radiusHigh)
        val r = t("sqrt(${p.x} * ${p.x} + ${p.y} * ${p.y})")
        // outside a leaning wall the nearer rim can be the one at the far end, so go by where along the wall this is
        val dr = e.radiusHigh - e.radiusLow
        val past = t("$r - ${w.lit(e.radiusLow)}"); val over = t("${p.z} + ${w.lit(h)}")
        val outside = flag("$past * ${w.lit(nr)} + $over * ${w.lit(nz)} > 0.0")
        val along = t("$past * ${w.lit(dr)} + $over * ${w.lit(2 * h)}")
        val low = pick(t("$outside * ${flag("$along < 0.0")}"), "0.0", flag("${p.z} >= 0.0"))
        val up = pick(t("$outside * ${flag("$along > ${w.lit(dr * dr + 4 * h * h)}")}"), "1.0", low)
        val end = pick(up, w.lit(e.radiusHigh), w.lit(e.radiusLow))
        val cap = t("(($up > 0.5) ? ${p.z} : -${p.z}) - ${w.lit(h)}")
        val out = t("$r - $end")
        val lean = pick(up, w.lit(nz), w.lit(-nz))
        val wall = t("$out * ${w.lit(nr)} + $cap * $lean")
        val capId = pick(up, id(base + 1), id(base + 2))
        val gap = t("abs($wall - $cap)")
        val across = t("2.0 * abs(${p.z})")
        val onWall = one(d, id(base), gap, capId)
        val onCap = one(d, capId, t("min($across, $gap)"), t("($across < $gap) ? ${pick(up, id(base + 2), id(base + 1))} : ${id(base)}"))
        val sharp = pick(flag("$wall >= $cap"), onWall, onCap)
        if (!grown || nr <= 1e-12) return sharp
        val a = t("$out / ${w.lit(nr)}")
        val b = t("$cap - $a * $lean")
        val c = t("${flag("$a > 0.0")} * ${flag("$b > 0.0")} * ${flag("$end > 0.0")}")
        val h01 = t("($c > 0.5) ? $a / ($a + $b) : 1.0")
        return pick(c, blended(d, one(d, id(base)), one(d, capId), h01, t("max($a, $b) * (1.0 - $lean)"), gap), sharp)
    }

    private fun extrude(e: SolidExpr.Extrude, p: GlslPoint, base: Int, grown: Boolean): GlslNamed {
        val h = w.lit(e.height)
        val u = t("clamp(${p.z} / $h, 0.0, 1.0)")
        val s = t("max(1.0 + ${w.lit(e.scaleTop - 1.0)} * $u, ${if (e.scaleTop >= 0.0) w.lit(SMALLEST_TAPER) else "-$FAR"})")
        val a = t("${w.lit(-Math.toRadians(e.twistDegrees))} * $u")
        val ca = t("cos($a)"); val sa = t("sin($a)")
        val x = t("($ca * ${p.x} - $sa * ${p.y}) / $s"); val y = t("($sa * ${p.x} + $ca * ${p.y}) / $s")
        val wall = scaled(profile(e.profile, x, y, base + 2, grown), s)
        val dz = t("max(-${p.z}, ${p.z} - $h)")
        val up = flag("${p.z} - $h >= -${p.z}")
        val cap = one(dz, pick(up, id(base), id(base + 1)), t("abs(2.0 * ${p.z} - $h)"), pick(up, id(base + 1), id(base)))
        val ox = t("max(${wall.d}, 0.0)"); val oz = t("max($dz, 0.0)")
        val d = t("min(max(${wall.d}, $dz), 0.0) + sqrt($ox * $ox + $oz * $oz)")
        val sharp = higher(wall, cap).copy(d = d)
        if (!grown) return sharp
        val c = t("${flag("${wall.d} > 0.0")} * ${flag("$dz > 0.0")}")
        val h01 = t("($c > 0.5) ? ${wall.d} / (${wall.d} + $dz) : 1.0")
        return pick(c, blended(d, wall, cap, h01, t("max(${wall.d}, $dz)")), sharp)
    }

    fun profile(p: Profile, x: String, y: String, base: Int, grown: Boolean): GlslNamed {
        val starts = p.childProfiles().runningFold(base) { at, c -> at + facesIn(c) }
        fun moved(x: String, y: String) = profile(p.childProfiles().single(), x, y, base, grown)
        fun children() = p.childProfiles().mapIndexed { i, c ->
            profile(c, x, y, starts[i], grown).let { if (i > 0 && p is Profile.Difference) it.negated() else it }
        }
        return when (p) {
            is Profile.Circle -> one(t("sqrt($x * $x + $y * $y) - ${w.lit(p.radius)}"), id(base))
            is Profile.Rect -> box(emitProfile(p, x, y, w), listOf(x to p.x / 2, y to p.y / 2), base, grown)
            is Profile.Polygon -> if (p.points.size < 3) nothing else polygon(p, x, y, base, grown)
            Profile.Empty -> nothing
            is Profile.Offset -> profile(p.child, x, y, base, grown || p.delta != 0.0).let { it.copy(d = t("${it.d} - ${w.lit(p.delta)}")) }
            is Profile.Translate -> moved(t("$x - ${w.lit(p.x)}"), t("$y - ${w.lit(p.y)}"))
            is Profile.Rotate -> {
                val a = Math.toRadians(-p.degrees)
                moved(t("${w.lit(cos(a))} * $x - ${w.lit(sin(a))} * $y"), t("${w.lit(sin(a))} * $x + ${w.lit(cos(a))} * $y"))
            }
            is Profile.Fold -> {
                val a = Math.toRadians(p.degrees)
                val nx = w.lit(-sin(a)); val ny = w.lit(cos(a))
                val k = t("2.0 * max($x * $nx + $y * $ny, 0.0)")
                moved(t("$x - $k * $nx"), t("$y - $k * $ny"))
            }
            is Profile.Repeat -> moved(emitRepeatCell(x, p.x, p.countX, "u", w), emitRepeatCell(y, p.y, p.countY, "v", w))
            is Profile.Scale -> scaled(moved(t("$x / ${w.lit(p.x)}"), t("$y / ${w.lit(p.y)}")), w.lit(min(abs(p.x), abs(p.y))))
            is Profile.Union -> children().reduceOrNull(::lower) ?: nothing
            is Profile.Intersect -> children().reduceOrNull(::higher) ?: nothing
            is Profile.Difference -> children().reduceOrNull(::higher) ?: nothing
        }
    }

    private fun polygon(p: Profile.Polygon, x: String, y: String, base: Int, grown: Boolean): GlslNamed {
        val value = emitProfile(p, x, y, w)
        val n = p.points.size
        val normals = edgeNormals(p.points)
        var d = FAR; var best = NONE; var d2 = FAR; var next = NONE
        val far = mutableListOf<String>()
        for (i in 0 until n) {
            val a = p.points[i]; val b = p.points[(i + 1) % n]
            val ex = b.x - a.x; val ey = b.y - a.y; val e2 = ex * ex + ey * ey
            val wx = t("$x - ${w.lit(a.x)}"); val wy = t("$y - ${w.lit(a.y)}")
            val s = if (e2 < 1e-30) "0.0" else t("clamp(($wx * ${w.lit(ex)} + $wy * ${w.lit(ey)}) / ${w.lit(e2)}, 0.0, 1.0)")
            val bx = t("$wx - ${w.lit(ex)} * $s"); val by = t("$wy - ${w.lit(ey)} * $s")
            val di = t("sqrt($bx * $bx + $by * $by)")
            far += di
            val c = flag("$di < $d"); val second = flag("$di < $d2")
            next = pick(c, best, pick(second, id(base + i), next))
            d2 = pick(c, d, pick(second, di, d2))
            best = pick(c, id(base + i), best)
            d = pick(c, di, d)
        }
        var gapHere = t("$d2 - $d")
        if (grown) {
            // the next edge round a corner is rounded into this one, so it is no nearer than the rounding is wide
            gapHere = FAR
            val turns = cornerTurns(p.points)
            fun rounds(corner: Int) = when (turns[corner]) { 1 -> flag("$value > 0.0"); -1 -> flag("$value <= 0.0"); else -> "0.0" }
            for (i in 0 until n) {
                val before = "${flag("abs($best - ${id(base + (i + n - 1) % n)}) < 0.5")} * ${rounds(i)}"
                val after = "${flag("abs($best - ${id(base + (i + 1) % n)}) < 0.5")} * ${rounds((i + 1) % n)}"
                val g = pick(t("max($before, $after)"), t("max(${far[i]} - $d, $d)"), t("${far[i]} - $d"))
                val nearer = t("${flag("abs($best - ${id(base + i)}) > 0.5")} * ${flag("$g < $gapHere")}")
                gapHere = pick(nearer, g, gapHere)
                next = pick(nearer, id(base + i), next)
            }
        }
        var r = one(value, best, gapHere, next)
        // past a corner both edges are nearest at the corner itself, and the step from it leans on both their normals
        for (corner in 0 until n) {
            val before = (corner + n - 1) % n
            val na = normals[before]; val nb = normals[corner]
            val det = na.x * nb.y - na.y * nb.x
            if (abs(det) <= 1e-12) continue
            val vx = t("$x - ${w.lit(p.points[corner].x)}"); val vy = t("$y - ${w.lit(p.points[corner].y)}")
            val a = t("($vx * ${w.lit(nb.y)} - $vy * ${w.lit(nb.x)}) / ${w.lit(det)}")
            val b = t("(${w.lit(na.x)} * $vy - ${w.lit(na.y)} * $vx) / ${w.lit(det)}")
            val here = t("${flag("sqrt($vx * $vx + $vy * $vy) - $d < 1.0E-9 * (1.0 + $d)")} * ${flag("$a * $b > 0.0")}")
            val gap = t("abs(abs($a) - abs($b))")
            val share = t("($here > 0.5) ? $a / ($a + $b) : 1.0")
            val one = one(value, id(base + before)); val other = one(value, id(base + corner))
            val both = if (grown) blended(value, one, other, share, t("sqrt($vx * $vx + $vy * $vy)"), gap) else {
                val c = flag("abs($a) >= abs($b)")
                beat(pick(c, one, other), pick(c, other.id, one.id), gap)
            }
            r = pick(here, both, r)
        }
        return r
    }
}
