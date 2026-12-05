package afield.geometry.railcube

import kotlin.math.abs
import kotlin.math.max

/**
 * Rail Cube: a toy train track built from cube-sized blocks, laid out as one closed circuit.
 *
 * The model follows Chen's "Rail Cube in Prolog" (https://chen.cat/prolog/railcube/), re-implemented
 * from its description and piece tables. A train [RailPose] is a cell plus an [RailOrientation] — which
 * way is the floor and which way the train is heading, one of 24. Each [RailPiece] is a local move:
 * a displacement and a new floor and heading, all in the train's own frame, rotated into the current
 * pose before it is applied.
 *
 * ```kotlin
 * val layout = RailLayout.parse("XOISISLISSISSSOSLSLLOSXSRRIROSISIRIS")
 * val m = layout.metrics()        // 32 close calls, 15 orientations, 1 repeat, a trefoil: score 47
 * ```
 */
object RailCube {
    /** The page's best known layout: 47 points, a trefoil in a 9 x 7 x 6 box. */
    const val TREFOIL_47 = "XOISISLISSISSSOSLSLLOSXSRRIROSISIRIS"

    /** The track the page's Prolog program starts its search from (score 42). */
    const val ARTICLE_42 = "IRSSIIXLSLSOLLSSOSSIIRISSIXSORROSSSI"

    /** The pose every layout starts and ends in: the cross block at the origin, heading +x, floor -z. */
    val START = RailPose(V3i(0, 0, 0), RailOrientation(V3i(0, 0, -1), V3i(1, 0, 0)))
}

/** An integer vector: a cell, a displacement or a unit axis. */
data class V3i(val x: Int, val y: Int, val z: Int) {
    /** Sum. */
    operator fun plus(o: V3i) = V3i(x + o.x, y + o.y, z + o.z)
    /** Difference. */
    operator fun minus(o: V3i) = V3i(x - o.x, y - o.y, z - o.z)
    /** Negation. */
    operator fun unaryMinus() = V3i(-x, -y, -z)
    /** Scale. */
    operator fun times(k: Int) = V3i(x * k, y * k, z * k)
    /** Dot product. */
    infix fun dot(o: V3i) = x * o.x + y * o.y + z * o.z
    /** Cross product. */
    infix fun cross(o: V3i) = V3i(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    /** Manhattan length. */
    val manhattan: Int get() = abs(x) + abs(y) + abs(z)
    override fun toString() = "[$x,$y,$z]"
}

/**
 * Which way is down and which way is forward for the train: one of the 24 rotations of the cube.
 *
 * Its frame is heading, left (= up x heading) and up (= -floor); a local vector `(f, l, u)` is
 * `f * heading + l * left + u * up` in the world.
 */
data class RailOrientation(val floor: V3i, val heading: V3i) {
    /** Up, the opposite of the floor. */
    val up: V3i get() = -floor
    /** The train's left. */
    val left: V3i get() = up cross heading

    /** A local `(forward, left, up)` vector in the world. */
    fun toWorld(v: V3i): V3i = heading * v.x + left * v.y + up * v.z

    /** A world vector in this frame's `(forward, left, up)` terms. */
    fun toLocal(v: V3i): V3i = V3i(heading dot v, left dot v, up dot v)

    /** A local orientation composed onto this one. */
    fun compose(local: RailOrientation) = RailOrientation(toWorld(local.floor), toWorld(local.heading))

    /** [other] seen from this frame. */
    fun relative(other: RailOrientation) = RailOrientation(toLocal(other.floor), toLocal(other.heading))

    /** A dense index 0..35 (floor axis * 6 + heading axis); only 24 are reachable. */
    val index: Int get() = axisIndex(floor) * 6 + axisIndex(heading)

    override fun toString() = "floor $floor heading $heading"

    companion object {
        /** 0..5 for +x, -x, +y, -y, +z, -z. */
        fun axisIndex(v: V3i): Int = when {
            v.x == 1 -> 0; v.x == -1 -> 1; v.y == 1 -> 2; v.y == -1 -> 3; v.z == 1 -> 4; else -> 5
        }

        /** The unit axis for [axisIndex]. */
        val AXES = listOf(V3i(1, 0, 0), V3i(-1, 0, 0), V3i(0, 1, 0), V3i(0, -1, 0), V3i(0, 0, 1), V3i(0, 0, -1))

        /** All 24 orientations. */
        val ALL: List<RailOrientation> = AXES.flatMap { f -> AXES.filter { (it dot f) == 0 }.map { RailOrientation(f, it) } }
    }
}

/** Where the train is at the entrance of the next block, and how it stands. */
data class RailPose(val position: V3i, val orientation: RailOrientation) {
    /** The pose after [piece]. */
    fun after(piece: RailPiece) = RailPose(
        position + orientation.toWorld(piece.delta),
        orientation.compose(piece.turn),
    )

    /** [target] in this pose's own frame — what a short ending must achieve, whatever the world orientation. */
    fun relative(target: RailPose) = RailPose(orientation.toLocal(target.position - position), orientation.relative(target.orientation))
}

/**
 * The six blocks. Each is a local move (displacement and new floor/heading in the incoming frame),
 * plus the cells its material fills and the cells its train needs clear, from the material cube at
 * the entrance.
 *
 * [I] (inside curve) climbs a wall: the floor becomes the wall it ran into. [O] (outside curve)
 * drops over an edge onto the face below. [X] is the cross, traversed twice: the second pass reuses
 * the block, perpendicular to the first.
 */
enum class RailPiece(
    val letter: Char,
    internal val delta: V3i,
    internal val turn: RailOrientation,
    internal val material: List<V3i>,
    internal val train: List<V3i>,
) {
    /** Straight. */
    S('S', V3i(1, 0, 0), RailOrientation(V3i(0, 0, -1), V3i(1, 0, 0)), listOf(V3i(0, 0, 0)), listOf(V3i(0, 0, 1))),
    /** Left curve, two cubes square. */
    L('L', V3i(1, 2, 0), RailOrientation(V3i(0, 0, -1), V3i(0, 1, 0)),
        listOf(V3i(0, 0, 0), V3i(1, 0, 0), V3i(0, 1, 0), V3i(1, 1, 0)),
        listOf(V3i(0, 0, 1), V3i(1, 0, 1), V3i(0, 1, 1), V3i(1, 1, 1))),
    /** Right curve. */
    R('R', V3i(1, -2, 0), RailOrientation(V3i(0, 0, -1), V3i(0, -1, 0)),
        listOf(V3i(0, 0, 0), V3i(1, 0, 0), V3i(0, -1, 0), V3i(1, -1, 0)),
        listOf(V3i(0, 0, 1), V3i(1, 0, 1), V3i(0, -1, 1), V3i(1, -1, 1))),
    /** Inside curve: up a wall. The train runs inside the block's own cubes. */
    I('I', V3i(1, 0, 2), RailOrientation(V3i(1, 0, 0), V3i(0, 0, 1)),
        listOf(V3i(0, 0, 0), V3i(1, 0, 0), V3i(0, 0, 1), V3i(1, 0, 1)), emptyList()),
    /** Outside curve: over an edge and down the far face. */
    O('O', V3i(0, 0, -1), RailOrientation(V3i(-1, 0, 0), V3i(0, 0, -1)),
        listOf(V3i(0, 0, 0)), listOf(V3i(0, 0, 1), V3i(1, 0, 1), V3i(1, 0, 0))),
    /** Cross: a straight that the circuit passes through twice. */
    X('X', V3i(1, 0, 0), RailOrientation(V3i(0, 0, -1), V3i(1, 0, 0)), listOf(V3i(0, 0, 0)), listOf(V3i(0, 0, 1)));

    /** Whether this block turns the train (one quarter turn). */
    val isCurve: Boolean get() = this == L || this == R || this == I || this == O

    companion object {
        /** The piece for a letter, either case. */
        fun of(c: Char): RailPiece = entries.firstOrNull { it.letter == c.uppercaseChar() }
            ?: throw IllegalArgumentException("'$c' is not a Rail Cube piece (S L R I O X)")
    }
}

/** How many of each block a set holds; [crosses] is the number of times the cross is passed (two for one block). */
data class RailInventory(val s: Int, val l: Int, val r: Int, val i: Int, val o: Int, val crosses: Int = 2) {
    /** The boxed toy: 14 straights, 4 left, 4 right, 8 inside, 4 outside, one cross. */
    companion object {
        /** The commercial Rail Cube set. */
        val STANDARD = RailInventory(14, 4, 4, 8, 4)

        /** Count the blocks in a route. */
        fun of(route: List<RailPiece>) = RailInventory(
            route.count { it == RailPiece.S }, route.count { it == RailPiece.L }, route.count { it == RailPiece.R },
            route.count { it == RailPiece.I }, route.count { it == RailPiece.O }, route.count { it == RailPiece.X },
        )
    }

    /** Letters in a route using every block. */
    val length: Int get() = s + l + r + i + o + crosses

    override fun toString() = "S$s L$l R$r I$i O$o X${crosses / 2}"
}

/** One block put down: its index along the route, the pose the train entered with, and the cells it took. */
data class PlacedPiece(
    val index: Int,
    val piece: RailPiece,
    val entry: RailPose,
    val material: List<V3i>,
    val train: List<V3i>,
) {
    /** The pose the train leaves with. */
    val exit: RailPose get() = entry.after(piece)
}

/**
 * A walk that either closed into a valid layout or stopped at the first block that broke a rule.
 *
 * Build one with [parse]; [valid] says whether the circuit closed, [failure] why not.
 */
class RailLayout private constructor(
    /** The route, rotated to start at the cross. */
    val route: List<RailPiece>,
    /** Every block placed before the walk stopped (all of them for a valid layout). */
    val placed: List<PlacedPiece>,
    /** Null for a valid closed layout; otherwise what went wrong. */
    val failure: String?,
) {
    /** Whether every block fit and the train came back to the start pose. */
    val valid: Boolean get() = failure == null

    /** The route as letters, starting at the cross. */
    val letters: String get() = route.joinToString("") { it.letter.toString() }

    /** Every material cell, with the indices of the block(s) that own it (the cross cell has two). */
    fun materialOwners(): Map<V3i, Set<Int>> = owners { it.material }

    /** Every train-clearance cell, including the cell above each block's entrance where the train sits. */
    fun trainOwners(): Map<V3i, Set<Int>> = owners { p -> p.train + (p.entry.position + p.entry.orientation.up) }

    private fun owners(cells: (PlacedPiece) -> List<V3i>): Map<V3i, Set<Int>> {
        val crosses = placed.filter { it.piece == RailPiece.X }.map { it.index }.toSet()
        val out = LinkedHashMap<V3i, MutableSet<Int>>()
        for (p in placed) {
            val who = if (p.piece == RailPiece.X) crosses else setOf(p.index)
            for (c in cells(p)) out.getOrPut(c) { LinkedHashSet() }.addAll(who)
        }
        return out
    }

    /**
     * Close calls: train cells that sit face to face with material belonging to a block that is not
     * this one's neighbour along the circuit. Each counted cell is returned with the material cell it
     * almost touches.
     */
    fun closeCalls(): List<Pair<V3i, V3i>> {
        val n = placed.size
        val material = materialOwners()
        fun distant(a: Set<Int>, b: Set<Int>) = a.all { i -> b.all { j -> abs(i - j).let { it > 1 && it < n - 1 } } }
        val out = ArrayList<Pair<V3i, V3i>>()
        for ((cell, who) in trainOwners()) {
            for (axis in RailOrientation.AXES) {
                val next = cell + axis
                val other = material[next] ?: continue
                if (distant(who, other)) { out += cell to next; break }
            }
        }
        return out
    }

    /** Bounding box of the material, in cubes. */
    fun size(): V3i {
        val cells = placed.flatMap { it.material } + V3i(0, 0, 0)
        return V3i(
            cells.maxOf { it.x } - cells.minOf { it.x } + 1,
            cells.maxOf { it.y } - cells.minOf { it.y } + 1,
            cells.maxOf { it.z } - cells.minOf { it.z } + 1,
        )
    }

    /** Distinct orientations the train takes: the start and every block exit. */
    fun orientations(): Int = (listOf(RailCube.START.orientation) + placed.map { it.exit.orientation }).toSet().size

    /** Blocks that repeat the two before them (a run of k identical blocks costs k - 2). */
    fun repeats(): Int = route.indices.count { k -> k >= 2 && route[k] == route[k - 1] && route[k] == route[k - 2] }

    /** Score every term. Requires a [valid] layout. */
    fun metrics(): RailMetrics {
        check(valid) { "cannot score an invalid layout: $failure" }
        val size = size()
        val side = max(size.x, max(size.y, size.z))
        val knot = RailKnot.analyse(this)
        return RailMetrics(closeCalls().size, orientations(), side, repeats(), knot.knotted, size, knot.alexander)
    }

    override fun toString() = if (valid) "RailLayout($letters)" else "RailLayout($letters: $failure)"

    companion object {
        /**
         * Walk [track] (letters S L R I O X, spaces ignored) from the cross and check every rule:
         * blocks never overlap each other or the train's clearance; the second pass of the cross
         * arrives at the origin perpendicular to the first; the circuit ends in [RailCube.START].
         */
        fun parse(track: String): RailLayout {
            val raw = track.filterNot { it.isWhitespace() }.map(RailPiece::of)
            val k = raw.indexOf(RailPiece.X)
            require(k >= 0) { "a Rail Cube circuit passes the cross block; '$track' has no X" }
            return walk(raw.drop(k) + raw.take(k))
        }

        /** Walk a route that already starts with the cross. */
        fun walk(route: List<RailPiece>): RailLayout {
            require(route.firstOrNull() == RailPiece.X) { "route must start at the cross" }
            val placed = ArrayList<PlacedPiece>()
            val material = HashSet<V3i>()
            val train = HashSet<V3i>()
            var pose = RailCube.START
            fun fail(why: String) = RailLayout(route, placed.toList(), why)
            for ((index, piece) in route.withIndex()) {
                if (piece == RailPiece.X && index > 0) {
                    if (pose.position != RailCube.START.position || pose.orientation.floor != RailCube.START.orientation.floor ||
                        abs(pose.orientation.heading.y) != 1
                    ) return fail("block $index: the second pass of the cross must arrive at the origin heading ±y, got $pose")
                    placed += PlacedPiece(index, piece, pose, emptyList(), emptyList())
                } else {
                    val m = piece.material.map { pose.position + pose.orientation.toWorld(it) }
                    val t = piece.train.map { pose.position + pose.orientation.toWorld(it) }
                    m.firstOrNull { it in material || it in train }?.let { return fail("block $index (${piece.letter}) hits track at $it") }
                    t.firstOrNull { it in material }?.let { return fail("block $index (${piece.letter}): the train hits track at $it") }
                    material += m; train += t
                    placed += PlacedPiece(index, piece, pose, m, t)
                }
                pose = pose.after(piece)
            }
            if (route.count { it == RailPiece.X } != 2) return fail("the cross must be passed exactly twice")
            if (pose != RailCube.START) return fail("the circuit ends at $pose, not back at the start")
            return RailLayout(route, placed, null)
        }
    }
}

/**
 * The page's score: close calls + orientations - longest side - repeats, plus 10 for a knot.
 *
 * @property alexander the Alexander polynomial's coefficients, lowest power first (`[1, -1, 1]` for a
 * trefoil); `[1]` for a track the test sees as unknotted.
 */
data class RailMetrics(
    val closeCalls: Int,
    val orientations: Int,
    val longestSide: Int,
    val repeats: Int,
    val knot: Boolean,
    val size: V3i,
    val alexander: List<Long>,
) {
    /** The total. */
    val score: Int get() = closeCalls + orientations - longestSide - repeats + if (knot) 10 else 0

    /** The terms as one line, the way the page writes them. */
    override fun toString() =
        "score $score = $closeCalls close calls + $orientations orientations - $longestSide side - $repeats repeats" +
            (if (knot) " + 10 knot" else "") + "  (${size.x}x${size.y}x${size.z})"
}
