/**
 * Following the faces of a drawing while it moves.
 *
 * ```kotlin
 * val tracker = FaceTracker()
 * start(loop {
 *     val drawing = [knot(time), ring].arrangement()
 *     tracker.follow(drawing)
 *     val colour = tracker.colours(5)
 *     lines(drawing.faces.map { it.outline.apply { filled = true; color = palette[colour[it.index]] } })
 * })
 * ```
 *
 * A face's number in [LineArrangement.faces] means nothing from one frame to the next. What lasts is which lines are
 * round it. A [FaceTracker] therefore ignores where faces are, and compares which stretches of which lines
 * border them, and on which side: a face here now is the one that had most of the same border before. So a drawing can be
 * moved right across the canvas, or bent, in a single step without any face losing its identity.
 *
 * Tests: `FaceTrackerTest`.
 */

package afield.geometry.path

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Gives every face of a moving drawing an [id] that it keeps from one [follow] to the next.
 *
 * It needs the same lines in the same order each time, drawn with the same nodes, since it goes by node
 * parameter. If the number of lines changes, every face starts afresh.
 */
class FaceTracker {
    /** a stretch of one side of a line, and the face there. */
    private class Border(val from: Double, val to: Double, val face: Int, val length: Double)

    private class Frame(val drawing: LineArrangement) {
        val borders = HashMap<Int, ArrayList<Border>>()
        val round = DoubleArray(drawing.faces.size)

        init {
            for (f in drawing.faces) for (h in f.halves) for (u in drawing.usesOf(h)) {
                val b = drawing.allPieces[u].bez
                val length = if (b.straight) hypot(b.x3 - b.x0, b.y3 - b.y0)
                else (1..8).sumOf { hypot(b.x(it / 8.0) - b.x((it - 1) / 8.0), b.y(it / 8.0) - b.y((it - 1) / 8.0)) }
                val side = 2 * drawing.strands[drawing.strandOf[u]].line + if (drawing.halfAlong(u) == h) 0 else 1
                borders.getOrPut(side) { ArrayList() }.add(Border(drawing.paramStart(u), drawing.paramEnd(u), f.index, length))
                round[f.index] += length
            }
            for (l in borders.values) l.sortBy { it.from }
        }

        /** the sides of lines round each face, with the middle of each stretch: what a face keeps when it slides along. */
        fun corners(faces: Set<Int>): Map<Int, List<Pair<Int, Border>>> {
            val out = HashMap<Int, ArrayList<Pair<Int, Border>>>()
            for ((side, l) in borders) for (b in l) if (b.face in faces) out.getOrPut(b.face) { ArrayList() }.add(side to b)
            for (l in out.values) l.sortWith(compareBy({ it.first }, { it.second.from }))
            return out
        }
    }

    private var last: Frame? = null
    private var ids = IntArray(0)
    private var fresh = 0
    private val colourOf = HashMap<Int, Int>()

    /** The drawing last given to [follow]. */
    val drawing: LineArrangement? get() = last?.drawing

    /** Faces that the last [follow] saw for the first time. */
    var born: List<LineArrangement.Face> = emptyList()
        private set

    /** Ids of faces that were there before the last [follow] and are gone. */
    var died: List<Int> = emptyList()
        private set

    /** Faces that were there before the last [colours] and had to change colour, because a new neighbour had the same one. */
    var recoloured: List<LineArrangement.Face> = emptyList()
        private set

    /** The lasting number of [face], which must belong to the drawing last given to [follow]. */
    fun id(face: LineArrangement.Face): Int {
        require(!face.isOutside && drawing?.faces?.getOrNull(face.index) === face) { "$face is not a face of the drawing this tracker last followed" }
        return ids[face.index]
    }

    /**
     * Match the faces of [next] with those of the drawing before it, and return the id of each, in the order of
     * [LineArrangement.faces].
     *
     * A face with no counterpart is [born] with a new id. When a line cuts a face in two, the part with more of the old border keeps the
     * id, and when two faces join, the one that made up more of the result does. A face always keeps its
     * [LineArrangement.Face.winding], so when three lines pass through a point the small triangle between
     * them dies, and the one that opens on the other side is a new face.
     */
    fun follow(next: LineArrangement): IntArray {
        val now = Frame(next)
        val before = last?.takeIf { it.drawing.lines.size == next.lines.size }
        val old = last?.drawing?.faces.orEmpty()
        val given = IntArray(next.faces.size) { -1 }
        val taken = BooleanArray(old.size)
        if (before != null) {
            fun give(o: Int, n: Int) {
                if (taken[o] || given[n] >= 0) return
                taken[o] = true; given[n] = ids[o]
            }
            for ((_, o, n) in shared(before, now).sortedByDescending { it.first }) give(o, n)
            slid(before, now, old.indices.filter { !taken[it] }.toSet(), given.indices.filter { given[it] < 0 }.toSet()).forEach { (o, n) -> give(o, n) }
        }
        died = old.indices.filter { !taken[it] }.map { ids[it] }
        born = next.faces.filter { given[it.index] < 0 }
        for (f in born) given[f.index] = fresh++
        died.forEach { colourOf.remove(it) }
        ids = given; last = now
        return ids.copyOf()
    }

    /** how much border each old and new face have in common, as a share of both their borders. */
    private fun shared(before: Frame, now: Frame): List<Triple<Double, Int, Int>> {
        val common = HashMap<Long, Double>()
        for ((side, a) in before.borders) {
            val b = now.borders[side] ?: continue
            var i = 0; var j = 0
            while (i < a.size && j < b.size) {
                val p = a[i]; val q = b[j]
                val both = min(p.to, q.to) - max(p.from, q.from)
                if (both > 0) {
                    val share = both / (p.to - p.from) * p.length / before.round[p.face] + both / (q.to - q.from) * q.length / now.round[q.face]
                    common.merge(p.face.toLong() shl 32 or q.face.toLong(), share / 2, Double::plus)
                }
                if (p.to < q.to) i++ else j++
            }
        }
        return common.mapNotNull { (k, share) ->
            val o = (k ushr 32).toInt(); val n = k.toInt()
            if (before.drawing.faces[o].winding.contentEquals(now.drawing.faces[n].winding)) Triple(share, o, n) else null
        }
    }

    /** a small face can slide right off its old border in one step: then the same sides of the same lines, nearby, will do. */
    private fun slid(before: Frame, now: Frame, old: Set<Int>, new: Set<Int>): List<Pair<Int, Int>> {
        if (old.isEmpty() || new.isEmpty()) return emptyList()
        val a = before.corners(old).entries.groupBy { e -> e.value.map { it.first } }
        val found = ArrayList<Triple<Double, Int, Int>>()
        for ((n, corners) in now.corners(new)) for ((o, was) in a[corners.map { it.first }].orEmpty()) {
            if (!before.drawing.faces[o].winding.contentEquals(now.drawing.faces[n].winding)) continue
            val moved = corners.indices.sumOf { abs(corners[it].second.let { b -> b.from + b.to } - was[it].second.let { b -> b.from + b.to }) / 2 }
            val size = corners.sumOf { it.second.to - it.second.from } + was.sumOf { it.second.to - it.second.from }
            if (moved <= 2 * size) found.add(Triple(moved, o, n))
        }
        return found.sortedBy { it.first }.map { it.second to it.third }
    }

    /**
     * A colour from 0 until [colours] for each face, in the order of [LineArrangement.faces], so that neighbours differ. A
     * face keeps its colour for as long as it lives, unless it comes to share an edge with one of the same colour. Then the
     * smaller of the two changes; [recoloured] lists those. The more colours, the less often that happens.
     */
    @JvmOverloads
    fun colours(colours: Int = 5): IntArray {
        val d = drawing ?: return IntArray(0)
        val had = HashMap(colourOf)
        val colour = d.colouring(colours) { had[ids[it.index]] ?: -1 }
        recoloured = d.faces.filter { f -> had[ids[f.index]].let { it != null && it != colour[f.index] } }
        for (f in d.faces) colourOf[ids[f.index]] = colour[f.index]
        return colour
    }
}
