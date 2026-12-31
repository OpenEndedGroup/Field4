@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.lang.solidsl

import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Names for the faces of a solid: which term of a [SolidExpr] made a given piece of its surface, and
 * which side of that term it is.
 *
 * ```kotlin
 * val plate = cuboid(4, 2, 0.5) - cylinder(2, 0.4).at(1, 0, 0)
 * val faces = plate.faces()
 *
 * faces.nameAt(2.0, 0.0, 0.0).orThrow().face   // Difference/0/Cuboid#+x
 * faces.nameAt(1.4, 0.0, 0.0).orThrow().face   // Difference/1/Translate/Cylinder#wall
 * ```
 *
 * A name is a structural address in the scheme [numericSlots] uses, then `#`, then the side. It is a
 * property of the tree and not of its numbers, so it stays the same while a slider changes them.
 *
 * # How a face is found
 *
 * On the way from a leaf to the root, every boolean picks one child: a union the lower field, an
 * intersection the higher, a difference the higher after negating what it subtracts. The child that is picked
 * at every boolean made the surface. How far it was ahead of its sibling is a margin, and the smallest margin
 * on the path says how decisively it won. A leaf's own sides compete in the same way, a [SolidExpr.Cuboid]
 * being six half-spaces intersected. The margin is therefore zero exactly on an edge, where two faces meet, and
 * [SolidSurfaceName.rival] is the face on the other side of that edge. There is no edge inside a blend, and the margin
 * does not go to zero there.
 *
 * The method follows "TorchCAD" (arXiv 2612.37246), whose leaves are half-spaces. Naming the sides of whole
 * primitives, blends, copies and offsets is this package's own.
 *
 * # Where one name is not enough
 *
 *  - The fillet of a [SolidExpr.SmoothUnion] lies on neither operand. [SolidSurfaceName.shares] then lists every face
 *    that made it with its share of the blend.
 *  - Growing a shape with [SolidExpr.Round] opens a rounded strip between two sides of a leaf. It is reported in the
 *    same way, shared between the two.
 *  - The copies a [SolidExpr.Fold] or [SolidExpr.Repeat] makes come from one term, so they share its name.
 *    [SolidFaceShare.copies] says which copy a point is on.
 *  - The two skins of a [SolidExpr.Shell] are different faces: the inside one's side begins with `inner`.
 */

/**
 * One face of a solid, by name.
 *
 * @property leaf the structural address of the primitive, or for a swept solid the profile primitive, that made it.
 * @property side which side of the leaf: `+x`, `top`, `wall`, `edge 3`, or `surface` when it has only one.
 * @property isCut whether the material is outside the leaf, as it is for the wall of a drilled hole.
 */
data class SolidFace(val leaf: String, val side: String, val isCut: Boolean = false) {

    /** The whole name, `Difference/1/Translate/Cylinder#wall`. */
    val address: String get() = "$leaf#$side"

    override fun toString(): String = address
}

/**
 * Which copy a point is on, at one [SolidExpr.Repeat] or [SolidExpr.Fold] above its face.
 *
 * @property node the address of the node that made the copies.
 * @property index the cell of a repeat, counted from the original; for a fold, `[1]` on the reflected image and
 *   `[0]` on the original.
 */
data class SolidCopy(val node: String, val index: List<Int>) {
    override fun toString(): String = "$node$index"
}

/**
 * One face's part in a piece of surface.
 *
 * @property share from 0 to 1. The shares at a point add up to 1.
 * @property copies which copy this is, outermost first; empty when nothing above the face makes copies.
 */
data class SolidFaceShare(val face: SolidFace, val share: Double, val copies: List<SolidCopy> = emptyList())

/**
 * What a point of a surface is called.
 *
 * @property value the solid's field there.
 * @property shares every face that made this point, largest share first. One entry unless the point is on a blend or
 *   a rounded edge.
 * @property margin how far [face] was ahead of [rival] in field units: 0 on an edge between the two, infinite when the
 *   solid has no other face.
 * @property rival the face that would have made this point if [face] had not.
 */
data class SolidSurfaceName(
    val value: Double,
    val shares: List<SolidFaceShare>,
    val margin: Double,
    val rival: SolidFace?,
) {
    /** The face with the largest share. */
    val face: SolidFace get() = shares.first().face

    /** Which copy of [face] this is; see [SolidFaceShare.copies]. */
    val copies: List<SolidCopy> get() = shares.first().copies

    /** Whether more than one face made this point. */
    val isBlend: Boolean get() = shares.size > 1

    override fun toString(): String =
        shares.joinToString(" + ") { s ->
            (if (isBlend) "%.0f%% ".format(s.share * 100) else "") + s.face + s.copies.joinToString("") { " copy ${it.index}" }
        } + (if (margin.isInfinite()) "" else ", ahead of $rival by ${"%.3g".format(margin)}")
}

/** The faces of this solid, with the functions that find them. See [SolidFaces]. */
fun SolidExpr.faces(): SolidFaces = SolidFaces(this)

/**
 * Every face an expression can have, and which one a point is on.
 *
 * A face is listed whether or not any of it is left after the booleans, so that the list, and each face's place in it,
 * depends on the shape of the tree only.
 *
 * @property solid the expression these are the faces of.
 */
class SolidFaces internal constructor(val solid: SolidExpr) {

    private val table = mutableListOf<SolidFace>()
    private val root: Namer3 = nameSolid(solid, "", emptyList(), false, false, table)

    /** Every face, in tree order. A face's index here is the id [toGlslFaces] gives it. */
    val all: List<SolidFace> get() = table

    /** [face]'s place in [all], or -1. */
    fun idOf(face: SolidFace): Int = table.indexOf(face)

    /**
     * The one face called [name], or a refusal that lists what there is.
     *
     * [name] can be a whole address, a side (`top`), or a stretch of the address before the side
     * (`Difference/1#wall`), as long as it picks out exactly one face.
     */
    fun find(name: String): SolidLowering<SolidFace> {
        table.firstOrNull { it.address == name }?.let { return SolidLowering.Lowered(it) }
        val leaf = name.substringBefore('#', "")
        val side = name.substringAfter('#')
        val matches = table.filter { it.side == side && (leaf.isEmpty() || "/${it.leaf}/".contains("/$leaf/")) }
        return when (matches.size) {
            1 -> SolidLowering.Lowered(matches.single())
            0 -> refused("no face is called \"$name\"; the faces are ${table.joinToString(", ")}", "one of those names")
            else -> refused("\"$name\" could be any of ${matches.joinToString(", ")}", "more of the address")
        }
    }

    /** [find], throwing its refusal. */
    operator fun get(name: String): SolidFace = when (val f = find(name)) {
        is SolidLowering.Lowered -> f.value
        is SolidLowering.Refused -> throw IllegalArgumentException(f.why)
    }

    /**
     * The face called [side] of [piece], a solid this one was built from. Keep the piece in a `val` and there is no
     * address to write:
     *
     * ```kotlin
     * val hole = cylinder(2, 0.4).at(1, 0, 0)
     * val faces = (cuboid(4, 2, 0.5) - hole).faces()
     * faces[hole, "wall"]
     * ```
     *
     * @param piece an expression equal to one inside this solid, with whatever moves it.
     */
    operator fun get(piece: SolidExpr, side: String): SolidFace {
        val at = mutableListOf<Pair<String, Boolean>>()
        fun walk(e: SolidExpr, prefix: String) {
            val self = prefix + e.nodeName()
            if (e == piece) at += self to (e === piece)
            e.children().zip(childPrefixes(e, self)).forEach { (c, below) -> walk(c, below) }
        }
        walk(solid, "")
        require(at.isNotEmpty()) { "$piece is not a piece of this solid" }
        // two pieces can be written alike, and then the very one that was passed is meant
        val places = at.filter { it.second }.ifEmpty { at }.map { it.first }
        val under = table.filter { f -> places.any { f.leaf == it || f.leaf.startsWith("$it/") } }
        val matches = under.filter { it.side == side }
        return matches.singleOrNull() ?: throw IllegalArgumentException(
            if (matches.isEmpty()) "$piece has no face called $side here; it has ${under.joinToString(", ") { it.side }}"
            else "$side of $piece could be any of ${matches.joinToString(", ")}",
        )
    }

    /**
     * The name of the surface at a point, or a refusal when the point is not on it.
     *
     * @param within how far from zero the field may be. By default 1% of the solid's size, which covers a click on a
     *   mesh.
     */
    fun nameAt(x: Double, y: Double, z: Double, within: Double = defaultWithin): SolidLowering<SolidSurfaceName> {
        val name = nearest(x, y, z)
            ?: return refused("there is no surface here: the solid is empty", "a shape with a surface")
        if (abs(name.value) > within) {
            return refused(
                "($x, $y, $z) is ${"%.3g".format(abs(name.value))} ${if (name.value > 0) "outside" else "inside"} the surface, " +
                    "more than the $within allowed; the face that way is ${name.face}",
                "a point on the surface",
            )
        }
        return SolidLowering.Lowered(name)
    }

    /** [nameAt] for a click or a mesh vertex. */
    fun nameAt(p: Vec3, within: Double = defaultWithin): SolidLowering<SolidSurfaceName> =
        nameAt(p.x.toDouble(), p.y.toDouble(), p.z.toDouble(), within)

    /** The face that decides the field at any point, on the surface or not; `null` when the solid is empty. */
    fun nearest(x: Double, y: Double, z: Double): SolidSurfaceName? {
        val n = root.at(x, y, z)
        if (n.parts.isEmpty()) return null
        return SolidSurfaceName(
            value = n.value,
            shares = n.parts.sortedByDescending { it.share }.map { SolidFaceShare(table[it.id], it.share, it.copies) },
            margin = if (n.margin >= NO_RIVAL / 2) Double.POSITIVE_INFINITY else n.margin,
            rival = table.getOrNull(n.rival),
        )
    }

    /** The id of the face that decides the field at a point, or -1. [nearest] without the rest of its answer. */
    fun idAt(x: Double, y: Double, z: Double): Int = root.at(x, y, z).best

    /**
     * [face]'s own function: zero on the face and on its continuation past its edges, positive on the side the
     * material is not.
     *
     * It is the solid's field wherever [face] has won, so two of these being zero at once is the edge the two faces share.
     */
    fun fieldOf(face: SolidFace): Field3 {
        val id = idOf(face)
        require(id >= 0) { "$face is not a face of this solid" }
        return fields.getOrPut(id) { faceField(solid, id) }
    }

    private val fields = java.util.concurrent.ConcurrentHashMap<Int, Field3>()

    private val defaultWithin: Double by lazy {
        solid.bounds()?.size?.let { 0.01 * sqrt((it.x * it.x + it.y * it.y + it.z * it.z).toDouble()) } ?: 0.02
    }

    private fun refused(why: String, missing: String) = SolidLowering.Refused(why, solid.toString(), closable = true, missing = missing)

    override fun toString(): String = "SolidFaces(${table.joinToString(", ")})"
}

// ==============================================================================================
// Naming a point
// ==============================================================================================

/** A margin nothing competes with. */
private const val NO_RIVAL = 1e18

private class Part(val id: Int, val share: Double, val copies: List<SolidCopy>)

private class Named(val value: Double, val parts: List<Part>, val margin: Double, val rival: Int) {
    val best: Int get() = parts.maxByOrNull { it.share }?.id ?: -1

    fun changed(value: Double = this.value, margin: Double = this.margin) = Named(value, parts, margin, rival)
}

private fun one(value: Double, id: Int, margin: Double = NO_RIVAL, rival: Int = -1) =
    Named(value, listOf(Part(id, 1.0, emptyList())), margin, rival)

private val NOTHING = Named(NO_RIVAL, emptyList(), NO_RIVAL, -1)

private fun interface Namer3 { fun at(x: Double, y: Double, z: Double): Named }
private fun interface Namer2 { fun at(x: Double, y: Double): Named }

/** [win] beat [lose] by [gap]. */
private fun beat(win: Named, lose: Named, gap: Double): Named =
    if (lose.parts.isEmpty() || gap >= win.margin) win else Named(win.value, win.parts, gap, lose.best)

private fun lower(a: Named, b: Named): Named = if (a.value <= b.value) beat(a, b, b.value - a.value) else beat(b, a, a.value - b.value)
private fun higher(a: Named, b: Named): Named = if (a.value >= b.value) beat(a, b, a.value - b.value) else beat(b, a, b.value - a.value)
private fun Named.negated() = changed(value = -value)

/**
 * [a] and [b] blended with [h] of [a]; they were [gap] apart. A rounded edge is a blend of the two sides that meet there.
 *
 * Where the two swap the lead there is nothing to see, so the margin does not fall to 0 there. It stays at [full], what
 * the gap is where the blend begins, unless there is a real edge of either one nearer.
 */
private fun blended(value: Double, a: Named, b: Named, h: Double, full: Double, gap: Double = abs(a.value - b.value)): Named {
    if (h >= 1.0 || b.parts.isEmpty()) return beat(a, b, gap).changed(value)
    if (h <= 0.0 || a.parts.isEmpty()) return beat(b, a, gap).changed(value)
    val parts = a.parts.map { Part(it.id, it.share * h, it.copies) } + b.parts.map { Part(it.id, it.share * (1 - h), it.copies) }
    val aLeads = a.parts.maxOf { it.share } * h >= b.parts.maxOf { it.share } * (1 - h)
    val win = if (aLeads) a else b; val lose = if (aLeads) b else a
    val theirs = lose.margin + gap
    val limit = min(theirs, full)
    return if (limit >= win.margin) Named(value, parts, win.margin, win.rival)
    else Named(value, parts, limit, if (theirs <= full) lose.rival else lose.best)
}

private fun Named.inCopy(copy: SolidCopy) = Named(value, parts.map { Part(it.id, it.share, listOf(copy) + it.copies) }, margin, rival)

private val CUBOID_SIDES = listOf("+x", "-x", "+y", "-y", "+z", "-z")
private val CYLINDER_SIDES = listOf("wall", "top", "bottom")
private val EXTRUDE_SIDES = listOf("top", "bottom")
private val REVOLVE_SIDES = listOf("start", "end")

/** How many faces [e] puts in the table. */
private fun faceCount(e: SolidExpr): Int = when (e) {
    is SolidExpr.Sphere -> 1
    is SolidExpr.Cuboid -> 6
    is SolidExpr.Cylinder -> 3
    is SolidExpr.Extrude -> 2 + faceCount(e.profile)
    is SolidExpr.Revolve -> 2 + faceCount(e.profile)
    is SolidExpr.Gyroid -> 2
    SolidExpr.Empty -> 0
    is SolidExpr.Shell -> 2 * faceCount(e.child)
    else -> e.children().sumOf { faceCount(it) }
}

private fun faceCount(p: Profile): Int = when (p) {
    is Profile.Circle -> 1
    is Profile.Rect -> 4
    is Profile.Polygon -> if (p.points.size < 3) 0 else p.points.size
    Profile.Empty -> 0
    else -> p.childProfiles().sumOf { faceCount(it) }
}

internal fun Profile.childProfiles(): List<Profile> = when (this) {
    is Profile.Circle, is Profile.Rect, is Profile.Polygon, Profile.Empty -> emptyList()
    is Profile.Offset -> listOf(child)
    is Profile.Translate -> listOf(child)
    is Profile.Rotate -> listOf(child)
    is Profile.Scale -> listOf(child)
    is Profile.Fold -> listOf(child)
    is Profile.Repeat -> listOf(child)
    is Profile.Union -> children
    is Profile.Intersect -> children
    is Profile.Difference -> children
}

/** The address of each child of [e], in [children] order: what [rewriteNumbers] calls them. */
internal fun childPrefixes(e: SolidExpr, self: String): List<String> = when (e) {
    is SolidExpr.Union, is SolidExpr.Intersect, is SolidExpr.Difference -> e.children().indices.map { "$self/$it/" }
    is SolidExpr.SmoothUnion, is SolidExpr.SmoothDifference -> listOf("$self/a/", "$self/b/")
    else -> e.children().map { "$self/" }
}

internal fun childPrefixes(p: Profile, self: String): List<String> = when (p) {
    is Profile.Union, is Profile.Intersect, is Profile.Difference -> p.childProfiles().indices.map { "$self/$it/" }
    else -> p.childProfiles().map { "$self/" }
}

/**
 * @param skins `inner` or `outer` for every shell above.
 * @param cut whether an odd number of subtractions is above.
 * @param grown whether the surface can be off the leaf, so that the strip along its edges is part of it.
 */
private fun nameSolid(
    e: SolidExpr, prefix: String, skins: List<String>, cut: Boolean, grown: Boolean, table: MutableList<SolidFace>,
): Namer3 {
    val self = prefix + e.nodeName()
    val base = table.size
    val skin = skinName(skins)
    fun sides(names: List<String>) = names.forEach { table += SolidFace(self, skin + it, cut) }
    val below = childPrefixes(e, self)
    fun walk(i: Int, flip: Boolean = false, grows: Boolean = false): Namer3 =
        nameSolid(e.children()[i], below[i], skins, cut != flip, grown || grows, table)

    return when (e) {
        is SolidExpr.Sphere -> {
            sides(listOf("surface"))
            val f = e.toField3()
            Namer3 { x, y, z -> one(f.at(x, y, z), base) }
        }

        is SolidExpr.Cuboid -> {
            sides(CUBOID_SIDES)
            val h = doubleArrayOf(e.x / 2, e.y / 2, e.z / 2)
            Namer3 { x, y, z -> nameBox(doubleArrayOf(x, y, z), h, base, grown, sdBox3(x, y, z, h[0], h[1], h[2])) }
        }

        is SolidExpr.Cylinder -> {
            sides(CYLINDER_SIDES)
            nameCylinder(e, base, grown)
        }

        is SolidExpr.Extrude -> {
            sides(EXTRUDE_SIDES)
            nameExtrude(e, base, grown, nameProfile(e.profile, "$self/profile/", skin, cut, grown, table))
        }

        is SolidExpr.Revolve -> {
            sides(REVOLVE_SIDES)
            val profile = nameProfile(e.profile, "$self/profile/", skin, cut, grown, table)
            val a = Math.toRadians(e.degrees); val sa = sin(a); val ca = cos(a)
            Namer3 { x, y, z ->
                val body = profile.at(hypot(x, y), z)
                if (e.degrees >= 360.0) body else {
                    val start = one(-y, base)
                    val end = one(-(sa * x - ca * y), base + 1)
                    higher(body, if (e.degrees > 180.0) lower(start, end) else higher(start, end))
                }
            }
        }

        is SolidExpr.Gyroid -> {
            sides(listOf("+side", "-side"))
            val s = e.scale
            Namer3 { x, y, z ->
                val g = gyroidAt(x * s, y * s, z * s)
                one(abs(g) - e.thickness, if (g >= 0) base else base + 1, 2 * abs(g), if (g >= 0) base + 1 else base)
            }
        }

        SolidExpr.Empty -> Namer3 { _, _, _ -> NOTHING }

        is SolidExpr.Translate -> walk(0).let { c -> Namer3 { x, y, z -> c.at(x - e.x, y - e.y, z - e.z) } }

        is SolidExpr.Rotate -> {
            val c = walk(0)
            val m = transpose3(eulerMatrix(e.x, e.y, e.z))
            Namer3 { x, y, z ->
                c.at(m[0] * x + m[1] * y + m[2] * z, m[3] * x + m[4] * y + m[5] * z, m[6] * x + m[7] * y + m[8] * z)
            }
        }

        is SolidExpr.Scale -> {
            val c = walk(0)
            val k = min(abs(e.x), min(abs(e.y), abs(e.z)))
            Namer3 { x, y, z ->
                val n = c.at(x / e.x, y / e.y, z / e.z)
                n.changed(n.value * k, if (n.margin >= NO_RIVAL) NO_RIVAL else n.margin * k)
            }
        }

        is SolidExpr.Mirror -> {
            val c = walk(0)
            val (nx, ny, nz) = normalize3(e.x, e.y, e.z)
            Namer3 { x, y, z ->
                val d = 2.0 * (x * nx + y * ny + z * nz)
                c.at(x - d * nx, y - d * ny, z - d * nz)
            }
        }

        is SolidExpr.Fold -> {
            val c = walk(0)
            val (nx, ny, nz) = normalize3(e.x, e.y, e.z)
            Namer3 { x, y, z ->
                val k = 2.0 * max(x * nx + y * ny + z * nz - e.offset, 0.0)
                c.at(x - k * nx, y - k * ny, z - k * nz).inCopy(SolidCopy(self, listOf(if (k > 0.0) 1 else 0)))
            }
        }

        is SolidExpr.Repeat -> {
            val c = walk(0)
            Namer3 { x, y, z ->
                val i = repeatIndex(x, e.x, e.countX); val j = repeatIndex(y, e.y, e.countY); val k = repeatIndex(z, e.z, e.countZ)
                c.at(x - e.x * i, y - e.y * j, z - e.z * k).inCopy(SolidCopy(self, listOf(i, j, k)))
            }
        }

        is SolidExpr.Round -> {
            val c = walk(0, grows = e.radius != 0.0)
            Namer3 { x, y, z -> c.at(x, y, z).let { it.changed(it.value - e.radius) } }
        }

        // |f| - t is the higher of f - t and -f - t: an outer skin and an inner one, whose material is outside the child.
        is SolidExpr.Shell -> {
            val c = nameSolid(e.child, below[0], skins + "outer", cut, true, table)
            val count = table.size - base
            // the same walk again, only for the inner skin's names
            nameSolid(e.child, below[0], skins + "inner", !cut, true, table)
            Namer3 { x, y, z ->
                val n = c.at(x, y, z)
                val inner = n.value < 0
                val shift = if (inner) count else 0
                val parts = if (inner) n.parts.map { Part(it.id + count, it.share, it.copies) } else n.parts
                val gap = 2 * abs(n.value)
                val near = gap < n.margin
                Named(
                    abs(n.value) - e.thickness, parts, min(gap, n.margin),
                    if (near) n.best + count - shift else if (n.rival < 0) -1 else n.rival + shift,
                )
            }
        }

        is SolidExpr.Union -> foldNames(e.children.indices.map { walk(it) }, ::lower)
        is SolidExpr.Intersect -> foldNames(e.children.indices.map { walk(it) }, ::higher)
        is SolidExpr.Difference -> foldNames(
            e.children.indices.map { i -> walk(i, flip = i > 0).let { n -> if (i == 0) n else Namer3 { x, y, z -> n.at(x, y, z).negated() } } },
            ::higher,
        )

        is SolidExpr.SmoothUnion -> {
            val a = walk(0, grows = true); val b = walk(1, grows = true); val k = max(e.k, 1e-9)
            Namer3 { x, y, z ->
                val na = a.at(x, y, z); val nb = b.at(x, y, z)
                blended(smoothMin(na.value, nb.value, k), na, nb, (0.5 + 0.5 * (nb.value - na.value) / k).coerceIn(0.0, 1.0), full = k)
            }
        }

        is SolidExpr.SmoothDifference -> {
            val a = walk(0, grows = true); val b = walk(1, flip = true, grows = true); val k = max(e.k, 1e-9)
            Namer3 { x, y, z ->
                val na = a.at(x, y, z); val nb = b.at(x, y, z).negated()
                blended(smoothMax(na.value, nb.value, k), na, nb, (0.5 - 0.5 * (nb.value - na.value) / k).coerceIn(0.0, 1.0), full = k)
            }
        }
    }
}

/** `inner ` for the inside of a shell, nothing for its outside; every skin is spelled out when shells are nested. */
private fun skinName(skins: List<String>): String = when {
    skins.isEmpty() || skins == listOf("outer") -> ""
    else -> skins.joinToString(".") + " "
}

private fun foldNames(of: List<Namer3>, op: (Named, Named) -> Named): Namer3 =
    if (of.isEmpty()) Namer3 { _, _, _ -> NOTHING } else Namer3 { x, y, z -> of.map { it.at(x, y, z) }.reduce(op) }

private fun gyroidAt(x: Double, y: Double, z: Double) = sin(x) * cos(y) + sin(y) * cos(z) + sin(z) * cos(x)

internal fun repeatIndex(p: Double, s: Double, n: Int): Int {
    if (s == 0.0) return 0
    val k = kotlin.math.floor(p / s + 0.5)
    return (if (n >= 0) k.coerceIn(-n.toDouble(), n.toDouble()) else k).toInt()
}

/**
 * The side of an origin-centred box, in 2D or 3D: sides are numbered +x, -x, +y, ... from [base].
 *
 * Outside an edge the nearest point of the box is on the edge, so when the surface can be out there ([grown]) the sides
 * that meet at it share it.
 */
private fun nameBox(p: DoubleArray, h: DoubleArray, base: Int, grown: Boolean, value: Double): Named {
    val q = DoubleArray(p.size) { abs(p[it]) - h[it] }
    fun side(i: Int) = base + 2 * i + (if (p[i] >= 0) 0 else 1)
    var best = 0
    for (i in 1 until q.size) if (q[i] > q[best]) best = i
    var next = if (best == 0) 1 else 0
    for (i in q.indices) if (i != best && q[i] > q[next]) next = i
    // its rival is the next axis, or the opposite side of the same one; sides that share an edge are not rivals across it
    val gap = q[best] - (if (grown) min(q[next], 0.0) else q[next]); val across = 2 * abs(p[best])
    val margin = min(gap, across)
    val rival = if (gap < across) side(next) else if (p[best] >= 0) side(best) + 1 else side(best) - 1
    val out = q.sumOf { max(it, 0.0) }
    if (grown && q.count { it > 0 } > 1) {
        return Named(value, q.indices.filter { q[it] > 0 }.map { Part(side(it), q[it] / out, emptyList()) }, margin, rival)
    }
    return one(value, side(best), margin, rival)
}

/** The slope of a cylinder's wall: its unit outward normal in the (radius, z) half-plane. */
internal fun wallNormal(height: Double, low: Double, high: Double): Pair<Double, Double> {
    val l = hypot(height, high - low)
    return if (l < 1e-15) 1.0 to 0.0 else height / l to -(high - low) / l
}

private fun nameCylinder(e: SolidExpr.Cylinder, base: Int, grown: Boolean): Namer3 {
    val f = e.toField3()
    val h = abs(e.height) / 2
    val (nr, nz) = wallNormal(2 * h, e.radiusLow, e.radiusHigh)
    return Namer3 { x, y, z ->
        val r = hypot(x, y)
        // Outside a leaning wall the nearer rim can be the one at the far end, so go by where along the wall this is.
        val outside = (r - e.radiusLow) * nr + (z + h) * nz > 0
        val along = (r - e.radiusLow) * (e.radiusHigh - e.radiusLow) + (z + h) * 2 * h
        val length2 = (e.radiusHigh - e.radiusLow).let { it * it } + 4 * h * h
        val up = if (outside && along > length2) true else if (outside && along < 0) false else z >= 0
        val end = if (up) e.radiusHigh else e.radiusLow
        val cap = (if (up) z else -z) - h
        val out = r - end
        // how far off the wall's line, measured from its rim at this end
        val wall = out * nr + cap * (if (up) nz else -nz)
        val capId = if (up) base + 1 else base + 2
        val value = f.at(x, y, z)
        val gap = abs(wall - cap)
        if (grown && end > 0 && nr > 1e-12) {
            // the step from the rim to here, as so much of the wall's normal and so much of the cap's
            val a = out / nr
            val b = cap - a * (if (up) nz else -nz)
            if (a > 0 && b > 0) {
                return@Namer3 blended(value, one(value, base), one(value, capId), a / (a + b), full = max(a, b) * (1 - (if (up) nz else -nz)), gap)
            }
        }
        if (wall >= cap) one(value, base, gap, capId)
        else if (2 * abs(z) < gap) one(value, capId, 2 * abs(z), if (up) base + 2 else base + 1)
        else one(value, capId, gap, base)
    }
}

private fun nameExtrude(e: SolidExpr.Extrude, base: Int, grown: Boolean, profile: Namer2): Namer3 {
    val h = e.height
    val twist = Math.toRadians(e.twistDegrees)
    return Namer3 { x, y, z ->
        val u = (z / h).coerceIn(0.0, 1.0)
        val s = taperAt(e.scaleTop, u)
        val ca = cos(-twist * u); val sa = sin(-twist * u)
        val wall = profile.at((ca * x - sa * y) / s, (sa * x + ca * y) / s).let {
            it.changed(it.value * s, if (it.margin >= NO_RIVAL) NO_RIVAL else it.margin * s)
        }
        val dz = max(-z, z - h)
        val up = z - h >= -z
        val cap = one(dz, if (up) base else base + 1, abs(2 * z - h), if (up) base + 1 else base)
        when {
            wall.parts.isEmpty() -> NOTHING
            grown && wall.value > 0 && dz > 0 -> blended(hypot(wall.value, dz), wall, cap, wall.value / (wall.value + dz), full = max(wall.value, dz))
            else -> higher(wall, cap).let { it.changed(min(max(wall.value, dz), 0.0) + hypot(max(wall.value, 0.0), max(dz, 0.0))) }
        }
    }
}

private fun nameProfile(
    p: Profile, prefix: String, skin: String, cut: Boolean, grown: Boolean, table: MutableList<SolidFace>,
): Namer2 {
    val self = prefix + p.nodeName()
    val base = table.size
    fun sides(names: List<String>) = names.forEach { table += SolidFace(self, skin + it, cut) }
    val below = childPrefixes(p, self)
    fun walk(i: Int, flip: Boolean = false, grows: Boolean = false): Namer2 =
        nameProfile(p.childProfiles()[i], below[i], skin, cut != flip, grown || grows, table)

    return when (p) {
        is Profile.Circle -> {
            sides(listOf("rim"))
            Namer2 { x, y -> one(hypot(x, y) - p.radius, base) }
        }

        is Profile.Rect -> {
            sides(CUBOID_SIDES.take(4))
            val h = doubleArrayOf(p.x / 2, p.y / 2)
            Namer2 { x, y -> nameBox(doubleArrayOf(x, y), h, base, grown, sdBox2(x, y, h[0], h[1])) }
        }

        is Profile.Polygon -> if (p.points.size < 3) Namer2 { _, _ -> NOTHING } else {
            sides(p.points.indices.map { "edge $it" })
            namePolygon(p, base, grown)
        }

        is Profile.Offset -> {
            val c = walk(0, grows = p.delta != 0.0)
            Namer2 { x, y -> c.at(x, y).let { it.changed(it.value - p.delta) } }
        }

        is Profile.Translate -> walk(0).let { c -> Namer2 { x, y -> c.at(x - p.x, y - p.y) } }

        is Profile.Rotate -> {
            val c = walk(0)
            val a = Math.toRadians(-p.degrees); val ca = cos(a); val sa = sin(a)
            Namer2 { x, y -> c.at(ca * x - sa * y, sa * x + ca * y) }
        }

        is Profile.Scale -> {
            val c = walk(0)
            val k = min(abs(p.x), abs(p.y))
            Namer2 { x, y -> c.at(x / p.x, y / p.y).let { it.changed(it.value * k, if (it.margin >= NO_RIVAL) NO_RIVAL else it.margin * k) } }
        }

        is Profile.Fold -> {
            val c = walk(0)
            val a = Math.toRadians(p.degrees); val nx = -sin(a); val ny = cos(a)
            Namer2 { x, y ->
                val k = 2 * max(x * nx + y * ny, 0.0)
                c.at(x - k * nx, y - k * ny).inCopy(SolidCopy(self, listOf(if (k > 0) 1 else 0)))
            }
        }

        is Profile.Repeat -> {
            val c = walk(0)
            Namer2 { x, y ->
                val i = repeatIndex(x, p.x, p.countX); val j = repeatIndex(y, p.y, p.countY)
                c.at(x - p.x * i, y - p.y * j).inCopy(SolidCopy(self, listOf(i, j)))
            }
        }

        is Profile.Union -> foldNames2(p.children.indices.map { walk(it) }, ::lower)
        is Profile.Intersect -> foldNames2(p.children.indices.map { walk(it) }, ::higher)
        is Profile.Difference -> foldNames2(
            p.children.indices.map { i -> walk(i, flip = i > 0).let { n -> if (i == 0) n else Namer2 { x, y -> n.at(x, y).negated() } } },
            ::higher,
        )

        Profile.Empty -> Namer2 { _, _ -> NOTHING }
    }
}

private fun foldNames2(of: List<Namer2>, op: (Named, Named) -> Named): Namer2 =
    if (of.isEmpty()) Namer2 { _, _ -> NOTHING } else Namer2 { x, y -> of.map { it.at(x, y) }.reduce(op) }

/** The outward unit normal of each edge of a polygon, edge i running from point i to the next. */
internal fun edgeNormals(points: List<P2>): List<P2> {
    val s = if (signedArea(points) < 0) -1.0 else 1.0
    return points.indices.map { i ->
        val a = points[i]; val b = points[(i + 1) % points.size]
        val l = max(hypot(b.x - a.x, b.y - a.y), 1e-300)
        P2(s * (b.y - a.y) / l, -s * (b.x - a.x) / l)
    }
}

/**
 * 1 for each corner of a polygon that sticks out, -1 for one that goes in, 0 for one that is straight. Growing the
 * polygon rounds the first kind and shrinking it rounds the second.
 */
internal fun cornerTurns(points: List<P2>): List<Int> {
    val normals = edgeNormals(points)
    val s = if (signedArea(points) < 0) -1.0 else 1.0
    return points.indices.map { i ->
        val a = normals[(i + points.size - 1) % points.size]; val b = normals[i]
        val turn = s * (a.x * b.y - a.y * b.x)
        if (turn > 1e-12) 1 else if (turn < -1e-12) -1 else 0
    }
}

private fun namePolygon(p: Profile.Polygon, base: Int, grown: Boolean): Namer2 {
    val f = p.toField2()
    val normals = edgeNormals(p.points)
    val turns = cornerTurns(p.points)
    val n = p.points.size
    return Namer2 { x, y ->
        var best = -1; var next = -1
        var d = Double.MAX_VALUE; var d2 = Double.MAX_VALUE
        val far = DoubleArray(n)
        for (i in 0 until n) {
            val a = p.points[i]; val b = p.points[(i + 1) % n]
            val ex = b.x - a.x; val ey = b.y - a.y
            val e2 = ex * ex + ey * ey
            val t = if (e2 < 1e-30) 0.0 else (((x - a.x) * ex + (y - a.y) * ey) / e2).coerceIn(0.0, 1.0)
            val di = hypot(x - a.x - ex * t, y - a.y - ey * t)
            far[i] = di
            if (di < d) { next = best; d2 = d; best = i; d = di } else if (di < d2) { next = i; d2 = di }
        }
        val value = f.at(x, y)
        // Past a corner both edges are nearest at the corner itself, and the step from it leans on both their normals.
        for (corner in 0 until n) {
            val before = (corner + n - 1) % n
            val vx = x - p.points[corner].x; val vy = y - p.points[corner].y
            if (hypot(vx, vy) - d >= 1e-9 * (1 + d)) continue
            val na = normals[before]; val nb = normals[corner]
            val det = na.x * nb.y - na.y * nb.x
            if (abs(det) <= 1e-12) continue
            val a = (vx * nb.y - vy * nb.x) / det
            val b = (na.x * vy - na.y * vx) / det
            if (a * b <= 0) continue
            val gap = abs(abs(a) - abs(b))
            if (grown) return@Namer2 blended(value, one(value, base + before), one(value, base + corner), a / (a + b), full = hypot(vx, vy), gap)
            return@Namer2 if (abs(a) >= abs(b)) one(value, base + before, gap, base + corner) else one(value, base + corner, gap, base + before)
        }
        var gap = d2 - d
        if (grown) {
            // The next edge round a corner is rounded into this one, so what is near is not an edge: see [blended].
            gap = NO_RIVAL
            for (i in 0 until n) {
                if (i == best) continue
                val turn = if (best == (i + n - 1) % n) turns[i] else if (best == (i + 1) % n) turns[best] else 0
                val rounds = if (value > 0) turn > 0 else turn < 0
                val g = if (rounds) max(far[i] - d, d) else far[i] - d
                if (g < gap) { gap = g; next = i }
            }
        }
        one(value, base + best, gap, if (next < 0) -1 else base + next)
    }
}

// ==============================================================================================
// One face's own function
// ==============================================================================================

/** The function of the face with this [id] counted within [e]: see [SolidFaces.fieldOf]. */
private fun faceField(e: SolidExpr, id: Int): Field3 = when (e) {
    is SolidExpr.Sphere -> e.toField3()
    is SolidExpr.Cuboid -> {
        val s = if (id % 2 == 0) 1.0 else -1.0
        val h = when (id / 2) { 0 -> e.x; 1 -> e.y; else -> e.z } / 2
        Field3 { x, y, z -> s * (when (id / 2) { 0 -> x; 1 -> y; else -> z }) - h }
    }
    is SolidExpr.Cylinder -> {
        val h = abs(e.height) / 2
        val (nr, nz) = wallNormal(2 * h, e.radiusLow, e.radiusHigh)
        when (id) {
            0 -> Field3 { x, y, z -> (hypot(x, y) - e.radiusHigh) * nr + (z - h) * nz }
            1 -> Field3 { _, _, z -> z - h }
            else -> Field3 { _, _, z -> -z - h }
        }
    }
    is SolidExpr.Extrude -> when (id) {
        0 -> Field3 { _, _, z -> z - e.height }
        1 -> Field3 { _, _, z -> -z }
        else -> {
            val f = faceField(e.profile, id - 2)
            val twist = Math.toRadians(e.twistDegrees)
            Field3 { x, y, z ->
                val u = (z / e.height).coerceIn(0.0, 1.0)
                val s = taperAt(e.scaleTop, u)
                val ca = cos(-twist * u); val sa = sin(-twist * u)
                f.at((ca * x - sa * y) / s, (sa * x + ca * y) / s) * s
            }
        }
    }
    is SolidExpr.Revolve -> {
        val a = Math.toRadians(e.degrees)
        when (id) {
            0 -> Field3 { _, y, _ -> -y }
            1 -> Field3 { x, y, _ -> -(sin(a) * x - cos(a) * y) }
            else -> faceField(e.profile, id - 2).let { f -> Field3 { x, y, z -> f.at(hypot(x, y), z) } }
        }
    }
    is SolidExpr.Gyroid -> {
        val s = if (id == 0) 1.0 else -1.0
        Field3 { x, y, z -> s * gyroidAt(x * e.scale, y * e.scale, z * e.scale) - e.thickness }
    }
    SolidExpr.Empty -> error("an empty solid has no faces")
    is SolidExpr.Translate, is SolidExpr.Rotate, is SolidExpr.Scale, is SolidExpr.Mirror, is SolidExpr.Fold, is SolidExpr.Repeat ->
        moveField(e, faceField(e.children().single(), id))
    is SolidExpr.Round -> faceField(e.child, id).let { f -> Field3 { x, y, z -> f.at(x, y, z) - e.radius } }
    is SolidExpr.Shell -> {
        val count = faceCount(e.child)
        val f = faceField(e.child, id % count)
        val s = if (id < count) 1.0 else -1.0
        Field3 { x, y, z -> s * f.at(x, y, z) - e.thickness }
    }
    is SolidExpr.Union, is SolidExpr.Intersect, is SolidExpr.SmoothUnion -> childOf(e.children().map { faceCount(it) }, id).let { (i, below) ->
        faceField(e.children()[i], below)
    }
    is SolidExpr.Difference, is SolidExpr.SmoothDifference -> childOf(e.children().map { faceCount(it) }, id).let { (i, below) ->
        val f = faceField(e.children()[i], below)
        if (i == 0) f else Field3 { x, y, z -> -f.at(x, y, z) }
    }
}

/** Which child the [id]th face of a node is in, and its number there. */
internal fun childOf(counts: List<Int>, id: Int): Pair<Int, Int> {
    var left = id
    counts.forEachIndexed { i, n -> if (left < n) return i to left else left -= n }
    error("face $id is past the end")
}

private fun faceField(p: Profile, id: Int): Field2 = when (p) {
    is Profile.Circle -> p.toField2()
    is Profile.Rect -> {
        val s = if (id % 2 == 0) 1.0 else -1.0
        Field2 { x, y -> if (id < 2) s * x - p.x / 2 else s * y - p.y / 2 }
    }
    is Profile.Polygon -> {
        val n = edgeNormals(p.points)[id]; val a = p.points[id]
        Field2 { x, y -> (x - a.x) * n.x + (y - a.y) * n.y }
    }
    Profile.Empty -> error("an empty profile has no faces")
    is Profile.Offset -> faceField(p.child, id).let { f -> Field2 { x, y -> f.at(x, y) - p.delta } }
    is Profile.Translate, is Profile.Rotate, is Profile.Scale, is Profile.Fold, is Profile.Repeat ->
        moveProfile(p, faceField(p.childProfiles().single(), id))
    is Profile.Union, is Profile.Intersect -> childOf(p.childProfiles().map { faceCount(it) }, id).let { (i, below) -> faceField(p.childProfiles()[i], below) }
    is Profile.Difference -> childOf(p.children.map { faceCount(it) }, id).let { (i, below) ->
        val f = faceField(p.children[i], below)
        if (i == 0) f else Field2 { x, y -> -f.at(x, y) }
    }
}

internal fun facesIn(e: SolidExpr): Int = faceCount(e)
internal fun facesIn(p: Profile): Int = faceCount(p)
