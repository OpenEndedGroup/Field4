package afield.lang.solidsl

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Kaleidoscopic fractals built from [Profile.Fold], with the Koch snowflake as the worked case.
 *
 * The method is Matt Keeter's "Koch snowflake as a signed distance field"
 * (mattkeeter.com/blog/2026-11-23-snowflake) with Alexa Schor's fold version of his "hexify" step:
 * a level is the hexagram unioned with six one-third copies of the previous level at the hexagon's
 * vertices. Written as a [Profile.Union] of six children that is 6^N leaves at level N; written as
 * [hexFolded] around one copy it is a constant number of nodes per level, so both the tree and the
 * GLSL [toGlsl] emits grow linearly in N.
 *
 * The 3D cases are the same idea with [SolidExpr.Fold] and [SolidExpr.Repeat]: [mengerSponge] cuts
 * one repeated cross per level out of a cube, and [sierpinskiTetrahedron] folds space by the
 * tetrahedron's three mirror planes around one half-size copy per level. Each has a naive twin
 * ([mengerSpongeNaive], [sierpinskiTetrahedronNaive]) that writes every copy out, kept as the
 * reference the folded and repeated fields are measured against.
 */

/** The hexagram (level-1 Koch snowflake) of circumradius [radius], centred on the origin. */
fun hexagram(radius: Double = 1.0): Profile {
    val inner = radius / sqrt(3.0)
    return Profile.Polygon(
        List(12) { i ->
            val a = PI / 2 + i * PI / 6
            val r = if (i % 2 == 0) radius else inner
            P2(r * cos(a), r * sin(a))
        },
    )
}

/**
 * The Koch snowflake at [level] (1 is the hexagram), circumradius 1, as a fold stack: each level is
 * `hexFolded(union(hexagram, previous level shrunk to 1/3 and moved to (0, 2/3)))`. O(N) nodes.
 */
fun kochSnowflake(level: Int): Profile {
    require(level >= 1) { "the Koch snowflake starts at level 1 (the hexagram), got $level" }
    var shape: Profile = hexagram()
    repeat(level - 1) {
        shape = (hexagram() + shape.sized(1.0 / 3.0).translated(0.0, 2.0 / 3.0)).hexFolded()
    }
    return shape
}

/**
 * The same snowflake as [kochSnowflake], written the naive way: six explicit copies of the previous
 * level per level, so 6^(N-1) hexagram leaves. Kept as the reference the fold version is measured
 * against, not as something to draw with.
 */
fun kochSnowflakeNaive(level: Int): Profile {
    require(level >= 1) { "the Koch snowflake starts at level 1 (the hexagram), got $level" }
    if (level == 1) return hexagram()
    val small = kochSnowflakeNaive(level - 1).sized(1.0 / 3.0)
    val copies = List(6) { i ->
        val a = PI / 2 + i * PI / 3
        small.translated(2.0 / 3.0 * cos(a), 2.0 / 3.0 * sin(a))
    }
    return Profile.Union(listOf(hexagram()) + copies)
}

/** The size of this profile as a tree — every node counted once per occurrence. */
fun Profile.profileNodeCount(): Int = 1 + when (this) {
    is Profile.Offset -> child.profileNodeCount()
    is Profile.Translate -> child.profileNodeCount()
    is Profile.Rotate -> child.profileNodeCount()
    is Profile.Scale -> child.profileNodeCount()
    is Profile.Fold -> child.profileNodeCount()
    is Profile.Repeat -> child.profileNodeCount()
    is Profile.Union -> children.sumOf { it.profileNodeCount() }
    is Profile.Intersect -> children.sumOf { it.profileNodeCount() }
    is Profile.Difference -> children.sumOf { it.profileNodeCount() }
    is Profile.Circle, is Profile.Rect, is Profile.Polygon, Profile.Empty -> 0
}

/** The GLSL body this profile lowers to, as a function `float name(vec2 p)`, via [SolidExpr.toGlsl]'s 2D emitter. */
fun Profile.toGlsl2(functionName: String = "sdProfile"): String = profileGlsl(this, functionName)

// ==============================================================================================
// 3D: the Menger sponge and the Sierpinski tetrahedron
// ==============================================================================================

/**
 * The cross a Menger level cuts: three bars of square section [hole] and length [length] along x,
 * y and z, centred on the origin.
 */
private fun mengerCross(hole: Double, length: Double): SolidExpr = unionOf(
    listOf(cuboid(length, hole, hole), cuboid(hole, length, hole), cuboid(hole, hole, length)),
)

/**
 * The Menger sponge at [level] (0 is the cube), side 2, centred on the origin: the cube minus, for
 * each level k, a cross of bars a third of a cell wide repeated over the 3^(k-1) cells per axis
 * that level divides the cube into. One [SolidExpr.Repeat] and five nodes per level, so the tree
 * has `2 + 5N` nodes where the 20^N cubes it describes would not fit in memory by level 5.
 *
 * The bars are 3 long, longer than the cube, so the copies at the ends of each row pierce the faces
 * cleanly; along its own axis a bar is the same in every cell, so the overrun does not change the
 * cell rule's answer.
 */
fun mengerSponge(level: Int): SolidExpr {
    require(level >= 0) { "the Menger sponge starts at level 0 (the cube), got $level" }
    val holes = (1..level).map { k ->
        val cell = 2.0 / pow3(k - 1)
        val each = (pow3(k - 1) - 1) / 2
        mengerCross(cell / 3.0, 3.0).repeated(cell, cell, cell, each)
    }
    return if (holes.isEmpty()) cuboid(2, 2, 2) else differenceOf(listOf(cuboid(2, 2, 2)) + holes)
}

/**
 * [mengerSponge] with every cross written out: `27^(k-1)` translated crosses at level k. The same
 * set of holes, with no repeat in it, so it is the reference the cell rule is checked against.
 * Grows by 27 per level; level 3 is already 757 crosses.
 */
fun mengerSpongeNaive(level: Int): SolidExpr {
    require(level >= 0) { "the Menger sponge starts at level 0 (the cube), got $level" }
    val holes = (1..level).flatMap { k ->
        val cells = pow3(k - 1)
        val cell = 2.0 / cells
        val cross = mengerCross(cell / 3.0, 3.0)
        val centres = (0 until cells).map { -1.0 + cell * (it + 0.5) }
        centres.flatMap { x -> centres.flatMap { y -> centres.map { z -> cross.at(x, y, z) } } }
    }
    return if (holes.isEmpty()) cuboid(2, 2, 2) else differenceOf(listOf(cuboid(2, 2, 2)) + holes)
}

private fun pow3(k: Int): Int = (0 until k).fold(1) { a, _ -> a * 3 }

/**
 * The half-space `n·p <= offset`, as a [cuboid] of side [extent] turned onto the plane: its top
 * face lies on the plane, and [extent] has to be much larger than the region it is cut against.
 */
fun halfSpace(nx: Double, ny: Double, nz: Double, offset: Double = 0.0, extent: Double = 20.0): SolidExpr {
    val l = sqrt(nx * nx + ny * ny + nz * nz)
    require(l > 1e-12) { "a half-space needs a non-zero normal, got ($nx, $ny, $nz)" }
    val x = nx / l; val y = ny / l; val z = nz / l
    // Rotate's X-then-Z Euler pair takes +z to (sin b sin a, -cos b sin a, cos a).
    val a = Math.toDegrees(acos(z.coerceIn(-1.0, 1.0)))
    val b = if (abs(x) < 1e-12 && abs(y) < 1e-12) 0.0 else Math.toDegrees(atan2(x, -y))
    return cuboid(extent, extent, extent).at(0.0, 0.0, offset - extent / 2).turned(a, 0.0, b)
}

/**
 * The regular tetrahedron with vertices (1, 1, 1), (1, -1, -1), (-1, 1, -1), (-1, -1, 1): four
 * [halfSpace]s, each face at distance `1/√3` from the centre. Its field is a max of planes, so
 * exact inside and on the faces' side, an under-estimate outside an edge or a vertex.
 */
fun tetrahedron(): SolidExpr {
    val d = 1.0 / sqrt(3.0)
    return intersectionOf(
        listOf(
            halfSpace(-1.0, -1.0, -1.0, d), halfSpace(-1.0, 1.0, 1.0, d),
            halfSpace(1.0, -1.0, 1.0, d), halfSpace(1.0, 1.0, -1.0, d),
        ),
    )
}

/**
 * The Sierpinski tetrahedron at [level] (0 is the [tetrahedron]), as a fold stack: each level is
 * the previous one at half size moved to the corner (1/2, 1/2, 1/2), then [tetraFolded] so the
 * corner copy stands at all four vertices. Five nodes per level (three folds, a translate, a
 * scale), one child evaluation; the four-copy union would be 4^N leaves.
 */
fun sierpinskiTetrahedron(level: Int, base: SolidExpr = tetrahedron()): SolidExpr {
    require(level >= 0) { "the Sierpinski tetrahedron starts at level 0, got $level" }
    var shape = base
    repeat(level) { shape = shape.sized(0.5).at(0.5, 0.5, 0.5).tetraFolded() }
    return shape
}

/** [sierpinskiTetrahedron] as four explicit copies per level, 4^N copies of [base]: the reference. */
fun sierpinskiTetrahedronNaive(level: Int, base: SolidExpr = tetrahedron()): SolidExpr {
    require(level >= 0) { "the Sierpinski tetrahedron starts at level 0, got $level" }
    if (level == 0) return base
    val small = sierpinskiTetrahedronNaive(level - 1, base).sized(0.5)
    val corners = listOf(Triple(1, 1, 1), Triple(1, -1, -1), Triple(-1, 1, -1), Triple(-1, -1, 1))
    return unionOf(corners.map { (x, y, z) -> small.at(x * 0.5, y * 0.5, z * 0.5) })
}
