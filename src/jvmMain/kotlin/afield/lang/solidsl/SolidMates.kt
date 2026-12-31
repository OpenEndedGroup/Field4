@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.lang.solidsl

import afield.math.autodiff.AD
import afield.math.autodiff.max
import afield.math.autodiff.sqrt
import afield.math.linalg.Vec3
import afield.math.optimization.LeastSquaresOptions
import afield.math.optimization.leastSquaresAD
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Parts put together by saying which face goes against which.
 *
 * ```kotlin
 * val stand = solidAssembly {
 *     val base = part("base", cylinder(0.3, 1.2), fixed = true)
 *     val post = part("post", cylinder(3, 0.15))
 *     post["bottom"] touches base["top"]
 *     post["bottom"] centredOn base["top"]
 * }
 * val pose = stand.solve()
 * pose["post"]        // the post, standing on the base
 * ```
 *
 * A mate is a few equations between two faces' places ([SolidFaceFrame]), and each part's position and angles are the
 * unknowns, with any numbers inside a shape you [SolidPart.free]. The assembly is one [SolidTemplate], a union of the
 * placed parts, so the equations have exact derivatives in all of them. [leastSquaresAD] solves them, starting from
 * where the parts already are, so the answer is one nearby rather than any that fits.
 */

/** Describe an assembly: see [SolidAssemblyBuilder]. */
fun solidAssembly(build: SolidAssemblyBuilder.() -> Unit): SolidAssembly {
    val b = SolidAssemblyBuilder().apply(build)
    require(b.parts.isNotEmpty()) { "an assembly needs a part" }
    return SolidAssembly(b.parts.toList(), b.mates.toList(), b.apart.toList())
}

/** One part of an assembly: a shape, a name, and where it starts. */
class SolidPart internal constructor(
    val name: String,
    val shape: SolidExpr,
    val isFixed: Boolean,
    internal val at: Vec3,
    internal val turned: Vec3,
) {
    /** The faces of this part's shape. */
    val faces: SolidFaces = shape.faces()

    internal val freed = linkedMapOf<String, List<String>>()

    /** The face called [name], as [SolidFaces.find] looks it up. */
    operator fun get(name: String): SolidPartFace = SolidPartFace(this, faces[name])

    /** The face called [side] of [piece], a solid the part's shape was built from: `bracket[hole, "wall"]`. */
    operator fun get(piece: SolidExpr, side: String): SolidPartFace = SolidPartFace(this, faces[piece, side])

    /** A face found another way, for instance by a click; [copies] says which copy of it. */
    fun face(face: SolidFace, copies: List<SolidCopy> = emptyList()) = SolidPartFace(this, face, copies)

    /**
     * Let the solver change numbers inside the shape too: every one of [slots], an address from [numericSlots] or the
     * end of one (`Cuboid.z`), is tied to one unknown called [name].
     */
    fun free(name: String, vararg slots: String) {
        val all = shape.numericSlots().map { it.path }
        freed[name] = slots.flatMap { s ->
            all.filter { it == s || it.endsWith("/$s") }.ifEmpty { throw IllegalArgumentException("$s is not a number in ${this.name}; there are ${all.joinToString(", ")}") }
        }
    }

    override fun toString(): String = name
}

/** A face of a part. */
class SolidPartFace internal constructor(val part: SolidPart, val face: SolidFace, val copies: List<SolidCopy> = emptyList()) {

    internal val shape: SolidFaceShape = when (val f = part.faces.frameOf(face, copies)) {
        is SolidLowering.Lowered -> f.value.shape
        is SolidLowering.Refused -> throw IllegalArgumentException("${part.name}: ${f.why}")
    }
    internal val isRound get() = shape != SolidFaceShape.PLANE

    override fun toString(): String = "${part.name}'s ${face.side}"
}

/** Something two faces have to do. Made by the functions in [SolidAssemblyBuilder]. */
class SolidMate internal constructor(
    val a: SolidPartFace,
    val b: SolidPartFace,
    private val words: String,
    /** The equations: each is zero when the mate holds. The first list is in directions, the second in lengths. */
    internal val equations: (ADFrame, ADFrame) -> Pair<List<AD>, List<AD>>,
) {
    override fun toString(): String = "$a $words $b"
}

internal class Apart(val a: SolidPart, val b: SolidPart, val clearance: Double)

/** What [solidAssembly]'s block can say. Each mate is an infix function between two faces of parts. */
class SolidAssemblyBuilder internal constructor() {
    internal val parts = mutableListOf<SolidPart>()
    internal val mates = mutableListOf<SolidMate>()
    internal val apart = mutableListOf<Apart>()

    /**
     * Add a part.
     *
     * @param fixed whether it stays where it is put. Without one fixed part the whole assembly is free to drift.
     * @param at where it starts.
     * @param turned how it starts turned, in degrees about x, then y, then z. When mates can be met in more than one
     *   way, the start decides which.
     */
    fun part(name: String, shape: SolidExpr, fixed: Boolean = false, at: Vec3 = Vec3(0f, 0f, 0f), turned: Vec3 = Vec3(0f, 0f, 0f)): SolidPart {
        require(parts.none { it.name == name }) { "there are two parts called $name" }
        return SolidPart(name, shape, fixed, at, turned).also { parts += it }
    }

    private fun mate(a: SolidPartFace, b: SolidPartFace, words: String, equations: (ADFrame, ADFrame) -> Pair<List<AD>, List<AD>>) =
        SolidMate(a, b, words, equations).also { mates += it }

    private fun cannot(a: SolidPartFace, b: SolidPartFace, what: String, instead: String): Nothing =
        throw IllegalArgumentException("$a (${a.shape.name.lowercase()}) and $b (${b.shape.name.lowercase()}) cannot $what; $instead")

    /** The two faces meet, facing each other: two flats, a flat and a round one, or two round ones side by side. */
    infix fun SolidPartFace.touches(other: SolidPartFace): SolidMate = gapTo(other, 0.0)

    /** The two faces look at each other, [distance] apart. */
    fun SolidPartFace.gapTo(other: SolidPartFace, distance: Double): SolidMate {
        val words = if (distance == 0.0) "touches" else "is $distance from"
        fun outside(f: SolidPartFace) = f.shape in listOf(SolidFaceShape.CYLINDER, SolidFaceShape.SPHERE) && !f.face.isCut
        return when {
            !isRound && !other.isRound -> mate(this, other, words) { a, b -> (a.normal + b.normal).list() to listOf(((b.origin - a.origin) dot a.normal) - distance) }
            !isRound && outside(other) -> mate(this, other, words) { a, b -> resting(a, b, distance) }
            !other.isRound && outside(this) -> mate(this, other, words) { a, b -> resting(b, a, distance) }
            outside(this) && outside(other) && shape == other.shape -> mate(this, other, words) { a, b ->
                val apart = if (shape == SolidFaceShape.SPHERE) b.origin - a.origin else (b.origin - a.origin) cross a.normal
                val along = if (shape == SolidFaceShape.SPHERE) emptyList() else (a.normal cross b.normal).list()
                along to listOf(sqrt((apart dot apart) + 1e-24) - a.radius - b.radius - distance)
            }
            else -> cannot(this, other, "touch", "concentricWith puts one round face inside another")
        }
    }

    private fun resting(flat: ADFrame, round: ADFrame, distance: Double) =
        (if (round.shape == SolidFaceShape.SPHERE) emptyList() else listOf(flat.normal dot round.normal)) to
            listOf(((round.origin - flat.origin) dot flat.normal) - round.radius - distance)

    /** Two flat faces lie in one plane, looking the same way. */
    infix fun SolidPartFace.flushWith(other: SolidPartFace): SolidMate {
        if (isRound || other.isRound) cannot(this, other, "be flush", "only flat faces can")
        return mate(this, other, "is flush with") { a, b -> (a.normal - b.normal).list() to listOf((b.origin - a.origin) dot a.normal) }
    }

    /** The middle of one face is straight across from the middle of the other. For a round face its axis goes through that middle. */
    infix fun SolidPartFace.centredOn(other: SolidPartFace): SolidMate =
        mate(this, other, "is centred on") { a, b ->
            val between = b.origin - a.origin
            val line = if (other.isRound) b.normal else if (isRound) a.normal else b.normal
            emptyList<AD>() to (between cross line).list()
        }

    /** Two round faces have one axis, or a ball is on an axis, or two balls have one centre. */
    infix fun SolidPartFace.concentricWith(other: SolidPartFace): SolidMate {
        if (!isRound || !other.isRound) cannot(this, other, "be concentric", "centredOn lines up a flat face")
        val balls = listOf(this, other).count { it.shape == SolidFaceShape.SPHERE }
        return mate(this, other, "is concentric with") { a, b ->
            val between = b.origin - a.origin
            when (balls) {
                2 -> emptyList<AD>() to between.list()
                1 -> emptyList<AD>() to (between cross (if (shape == SolidFaceShape.SPHERE) b.normal else a.normal)).list()
                else -> (a.normal cross b.normal).list() to (between cross a.normal).list()
            }
        }
    }

    /** The two faces, or the axes of round ones, point along one direction, either way. */
    infix fun SolidPartFace.parallelTo(other: SolidPartFace): SolidMate =
        mate(this, other, "is parallel to") { a, b -> (a.normal cross b.normal).list() to emptyList() }

    /** The angle between the two faces' directions is [degrees], more than 0 and less than 180. */
    fun SolidPartFace.atAngleTo(other: SolidPartFace, degrees: Double): SolidMate {
        require(degrees > 0 && degrees < 180) { "use parallelTo for $degrees degrees" }
        return mate(this, other, "is at $degrees° to") { a, b -> listOf((a.normal dot b.normal) - kotlin.math.cos(Math.toRadians(degrees))) to emptyList() }
    }

    /**
     * Two parts may not go into each other: the solver pushes them until they are [clearance] apart.
     *
     * Each further part that collides makes this several times slower, so it suits two or three of them.
     */
    fun keepApart(a: SolidPart, b: SolidPart, clearance: Double = 0.0) {
        apart += Apart(a, b, clearance)
    }
}

/**
 * Parts and the mates between them.
 *
 * @property template the whole assembly as one expression, a union of the placed parts, with every unknown a named parameter.
 */
class SolidAssembly internal constructor(val parts: List<SolidPart>, val mates: List<SolidMate>, internal val apart: List<Apart>) {

    private val base: SolidExpr = SolidExpr.Union(
        parts.map { p -> p.shape.turned(p.turned.x, p.turned.y, p.turned.z).at(p.at.x, p.at.y, p.at.z) },
    )
    private val firstFace = parts.runningFold(0) { at, p -> at + p.faces.all.size }

    val template: SolidTemplate? = base.let {
        val slots = linkedMapOf<String, List<String>>()
        parts.forEachIndexed { i, p ->
            if (!p.isFixed) {
                for (c in listOf("x", "y", "z")) slots["${p.name}.$c"] = listOf("Union/$i/Translate.$c")
                for (c in listOf("x", "y", "z")) slots["${p.name}.turn${c.uppercase()}"] = listOf("Union/$i/Translate/Rotate.$c")
            }
            for ((name, paths) in p.freed) slots["${p.name}.$name"] = paths.map { "Union/$i/Translate/Rotate/$it" }
        }
        if (slots.isEmpty()) null else base.parameterize { slots.forEach { (n, s) -> param(n, *s.toTypedArray()) } }.orThrow()
    }

    /** A length typical of the parts: what a turn of one radian moves something by. */
    private val size: Double = parts.mapNotNull { it.shape.bounds()?.size }.maxOfOrNull { maxOf(it.x, it.y, it.z) }?.toDouble() ?: 1.0

    /** What each unknown is multiplied by, so that one unit of any of them moves things about as far. */
    private val units: DoubleArray = template?.let { t ->
        DoubleArray(t.size) { i -> if (t.slotsOf.getValue(t.names[i]).first().contains("/Rotate.") && t.names[i].substringAfterLast('.').startsWith("turn")) 180 / Math.PI else size }
    } ?: DoubleArray(0)

    /** The parts where they were put, with nothing solved. */
    val start: SolidPose = SolidPose(this, template?.seed ?: DoubleArray(0))

    private fun index(p: SolidPart) = parts.indexOf(p).also { require(it >= 0) { "${p.name} is not in this assembly" } }

    private fun numerics(q: List<AD>): SolidNumerics {
        val t = template!!
        val bound = mutableMapOf<String, AD>()
        t.names.forEachIndexed { i, n -> val v = q[i] * units[i]; t.slotsOf.getValue(n).forEach { bound[it] = v } }
        return SolidNumerics(q[0].tape, bound)
    }

    private fun frame(f: SolidPartFace, numerics: SolidNumerics): ADFrame {
        val i = index(f.part)
        val copies = f.copies.map { it.copy(node = "Union/$i/Translate/Rotate/${it.node}") }
        return faceFrame(base, firstFace[i] + f.part.faces.idOf(f.face), numerics, copies, f.face).orThrow()
    }

    private fun equations(numerics: SolidNumerics, m: SolidMate): List<AD> =
        m.equations(frame(m.a, numerics), frame(m.b, numerics)).let { (directions, lengths) -> directions + lengths.map { it / size } }

    /** Where [local], a point of [part]'s own shape, is. */
    private fun place(numerics: SolidNumerics, part: Int, local: Vec3): AD3 {
        fun n(path: String, v: Float) = numerics.at("Union/$part/$path", v.toDouble())
        val p = parts[part]
        val m = adEulerMatrixTranspose(n("Translate/Rotate.x", p.turned.x), n("Translate/Rotate.y", p.turned.y), n("Translate/Rotate.z", p.turned.z))
        val x = local.x.toDouble(); val y = local.y.toDouble(); val z = local.z.toDouble()
        return AD3(
            m[0] * x + m[3] * y + m[6] * z + n("Translate.x", p.at.x),
            m[1] * x + m[4] * y + m[7] * z + n("Translate.y", p.at.y),
            m[2] * x + m[5] * y + m[8] * z + n("Translate.z", p.at.z),
        )
    }

    /** How far each mate is from holding at [values], as the largest of its equations. */
    internal fun errors(values: DoubleArray): Map<SolidMate, Double> {
        if (mates.isEmpty()) return emptyMap()
        val tape = afield.math.autodiff.ADTape()
        val numerics = if (template == null) SolidNumerics(tape) else numerics(tape.variables(DoubleArray(values.size) { values[it] / units[it] }))
        return mates.associateWith { m -> equations(numerics, m).maxOf { abs(it.value) } * size }
    }

    /**
     * Move the parts until every mate holds.
     *
     * @param from where to start: usually the last answer.
     * @param pull a point of a part to bring as near to somewhere as the mates allow, for dragging.
     * @return the pose. When the mates cannot all be met it is the nearest attempt, with [SolidPose.holds] false and
     *   [SolidPose.unmet] naming the ones that failed.
     */
    fun solve(from: SolidPose = start, pull: SolidPull? = null): SolidPose {
        require(from.assembly === this) { "that pose is of another assembly" }
        template ?: return from
        val q0 = DoubleArray(units.size) { from.values[it] / units[it] }
        fun attempt(q: DoubleArray): SolidPose = SolidPose(this, solveFrom(q, q0, pull).let { r -> DoubleArray(r.size) { r[it] * units[it] } })
        val first = attempt(q0)
        if (first.holds) return first
        // Two directions exactly opposed to what is wanted are a balance point the solver cannot leave, so start again
        // with everything knocked round, and keep the answer that moved least.
        val r = Random(20261231)
        fun moved(p: SolidPose) = p.values.indices.sumOf { ((p.values[it] / units[it]) - q0[it]).let { d -> d * d } }
        // Parts that only overlap have already been tried six ways out, each of them slow, so they get fewer goes.
        val goes = if (first.unmet.isEmpty()) 3 else 16
        return (1..goes).map { k ->
            attempt(DoubleArray(q0.size) { i -> q0[i] + (r.nextDouble() - 0.5) * 2 * minOf(3.0, 0.4 * k) * (if (units[i] == size) 0.2 else 1.0) })
        }.filter { it.holds }.minByOrNull(::moved) ?: first
    }

    private fun solveFrom(start: DoubleArray, keep: DoubleArray, pull: SolidPull?): DoubleArray {
        val options = LeastSquaresOptions(maxIterations = 60, gradientTolerance = 1e-15, stepTolerance = 1e-12, improvementTolerance = 1e-24)
        val contacts = mutableListOf<Contact>()
        fun residuals(q: List<AD>, soft: Boolean): List<AD> {
            val n = numerics(q)
            val out = mutableListOf<AD>()
            mates.forEach { out += equations(n, it) }
            // one field for each part that is touched, however many points touch it
            val fields = contacts.map { it.b }.distinct().associateWith { (base as SolidExpr.Union).children[it].toADField(n, "Union/$it/") }
            contacts.forEach { c -> out += contact(n, c, fields.getValue(c.b)) / size }
            if (soft) {
                if (pull != null) out += (place(n, index(pull.part), pull.local) - AD3(n.literal(pull.to.x.toDouble()), n.literal(pull.to.y.toDouble()), n.literal(pull.to.z.toDouble()))).list().map { it * (0.1 / size) }
                q.indices.forEach { out += (q[it] - keep[it]) * 1e-3 }
            }
            return out
        }
        var q = leastSquaresAD(start, options) { residuals(it, true) }.x
        if (mates.isNotEmpty()) q = leastSquaresAD(q, options) { residuals(it, false) }.x
        if (apart.isEmpty() || apart.all { closest(it, q).isEmpty() }) return q
        // Parts that must stay apart and are not. The way out of an overlap is not the way its deepest points would each
        // go, so try the shortest ways out first, let the mates pull each back, and add contacts where that overlaps.
        val met = q
        fun settle(from: DoubleArray): DoubleArray {
            contacts.clear()
            var r = from
            if (mates.isNotEmpty()) r = leastSquaresAD(r, options) { residuals(it, false) }.x
            repeat(12) {
                val close = apart.flatMap { closest(it, r) }
                if (close.isEmpty()) return r
                contacts += close
                r = leastSquaresAD(r, options) { residuals(it, true) }.x
                r = leastSquaresAD(r, options) { residuals(it, false) }.x
            }
            return r
        }
        fun moved(r: DoubleArray) = r.indices.sumOf { (r[it] - met[it]).let { d -> d * d } }
        fun real(r: DoubleArray) = DoubleArray(r.size) { r[it] * units[it] }
        val ways = waysOut(met).map(::settle)
        return ways.filter { r -> SolidPose(this, real(r)).holds }.minByOrNull(::moved) ?: ways.minByOrNull { overlap(real(it)) } ?: settle(met)
    }

    /** The unknowns that move part [i] about, or null when it is fixed. */
    private fun movesOf(i: Int): List<Int>? = if (parts[i].isFixed) null else listOf("x", "y", "z").map { template!!.names.indexOf("${parts[i].name}.$it") }

    /** The poses that get the worst overlapping pair clear by the shortest straight moves, nearest first. */
    private fun waysOut(q: DoubleArray): List<DoubleArray> {
        val pair = apart.maxBy { overlapOf(it, DoubleArray(q.size) { i -> q[i] * units[i] }) }
        val free = listOfNotNull(movesOf(index(pair.a))?.to(-1.0), movesOf(index(pair.b))?.to(1.0))
        if (free.isEmpty()) return emptyList()
        fun along(d: DoubleArray, s: Double) = q.copyOf().also { r -> free.forEach { (at, sign) -> for (c in 0..2) r[at[c]] += sign * d[c] * s / free.size / size } }
        val ways = (-1..1).flatMap { x -> (-1..1).flatMap { y -> (-1..1).map { z -> doubleArrayOf(x.toDouble(), y.toDouble(), z.toDouble()) } } }
            .filter { d -> d.any { it != 0.0 } }.map { d -> sqrt(d.sumOf { it * it }).let { l -> DoubleArray(3) { d[it] / l } } }
        return ways.mapNotNull { d ->
            // A field never says less than the way left to go, so stepping by the overlap cannot jump past the first gap.
            var s = 0.0
            var n = 0
            while (n++ < 40) {
                val o = overlapOf(pair, along(d, s).let { r -> DoubleArray(r.size) { r[it] * units[it] } })
                if (o <= APART_TOLERANCE * size) break
                s += o
            }
            if (n > 40) null else along(d, s) to s
        }.sortedBy { it.second }.take(6).map { it.first }
    }

    /** A point of part [a]'s surface that has to stay [clearance] outside part [b]. */
    private class Contact(val a: Int, val local: Vec3, val b: Int, val clearance: Double)

    private fun contact(n: SolidNumerics, c: Contact, f: ADField3): AD {
        val p = place(n, c.a, c.local)
        return max(-(f.at(p.x, p.y, p.z) - c.clearance), 0.0)
    }

    private val samples = java.util.concurrent.ConcurrentHashMap<Int, List<Vec3>>()

    /** Points all over a part's surface, close enough together that nothing much gets between them. */
    private fun surfaceOf(i: Int): List<Vec3> = samples.getOrPut(i) { parts[i].shape.marchFaces(24).mesh.let { m -> List(m.vertexCount) { m.position(it) } } }

    private fun closest(pair: Apart, q: DoubleArray): List<Contact> {
        val placed = template!!.withValues(DoubleArray(q.size) { q[it] * units[it] }) as SolidExpr.Union
        val a = index(pair.a); val b = index(pair.b)
        return listOf(a to b, b to a).flatMap { (i, j) ->
            val f = placed.children[j].toField3(); val move = placement(placed.children[i])
            surfaceOf(i).map { it to f.at(move, it) }.filter { it.second < pair.clearance - APART_TOLERANCE * size }
                .sortedBy { it.second }.take(12).map { Contact(i, it.first, j, pair.clearance) }
        }
    }

    /** How far the worst pair that must stay apart is from doing so: 0 when all do. */
    internal fun overlap(values: DoubleArray): Double {
        if (apart.isEmpty()) return 0.0
        return apart.maxOf { overlapOf(it, values) }
    }

    private fun overlapOf(pair: Apart, values: DoubleArray): Double {
        val placed = (template?.withValues(values) ?: base) as SolidExpr.Union
        val a = index(pair.a); val b = index(pair.b)
        return listOf(a to b, b to a).maxOf { (i, j) ->
            val f = placed.children[j].toField3(); val move = placement(placed.children[i])
            surfaceOf(i).maxOf { pair.clearance - f.at(move, it) }
        }.coerceAtLeast(0.0)
    }

    internal fun placedParts(values: DoubleArray): List<SolidExpr> = ((template?.withValues(values) ?: base) as SolidExpr.Union).children

    internal fun met(error: Double) = error < 1e-6 * maxOf(size, 1.0)
    internal fun clear(overlap: Double) = overlap <= 2 * APART_TOLERANCE * size

    override fun toString(): String = "SolidAssembly(${parts.joinToString()}; ${mates.joinToString()})"
}

private const val APART_TOLERANCE = 1e-4

/** A placed part's 3x4 matrix, row by row. */
private fun placement(placed: SolidExpr): DoubleArray {
    val t = placed as SolidExpr.Translate; val r = t.child as SolidExpr.Rotate
    val m = eulerMatrix(r.x, r.y, r.z)
    return doubleArrayOf(m[0], m[1], m[2], t.x, m[3], m[4], m[5], t.y, m[6], m[7], m[8], t.z)
}

private fun DoubleArray.of(p: Vec3) = DoubleArray(3) { this[it * 4] * p.x + this[it * 4 + 1] * p.y + this[it * 4 + 2] * p.z + this[it * 4 + 3] }

private fun Field3.at(move: DoubleArray, p: Vec3): Double = move.of(p).let { at(it[0], it[1], it[2]) }

/** Bring [local], a point of [part]'s own shape, towards [to]. */
class SolidPull(val part: SolidPart, val local: Vec3, val to: Vec3)

/**
 * Where every part of an assembly is.
 *
 * @property values the unknowns, in the order of [SolidTemplate.names].
 */
class SolidPose internal constructor(val assembly: SolidAssembly, val values: DoubleArray) {

    /** How far each mate is from holding, in the parts' own units. */
    val errors: Map<SolidMate, Double> by lazy { assembly.errors(values) }

    /** How far into each other the worst two parts that must stay apart are. */
    val overlap: Double by lazy { assembly.overlap(values) }

    /** The mates that do not hold. */
    val unmet: List<SolidMate> get() = errors.filterValues { !assembly.met(it) }.keys.toList()

    /** Whether every mate holds, and every pair that must stay apart is. */
    val holds: Boolean get() = unmet.isEmpty() && assembly.clear(overlap)

    private val placed by lazy { assembly.placedParts(values) }

    /** Part [name] where it is now, an ordinary expression. */
    operator fun get(name: String): SolidExpr = placed[numberOf(name)]

    /** The whole assembly as one expression. */
    val solid: SolidExpr get() = SolidExpr.Union(placed)

    /**
     * Part [name]'s place as the `transform` of a `three { mesh(…) }`, so that a moving part is one mesh that is moved and
     * never made again.
     */
    fun transform(name: String): FloatArray {
        val m = placement(get(name))
        return FloatArray(16) { i -> val row = i % 4; val col = i / 4; if (row == 3) (if (col == 3) 1f else 0f) else m[row * 4 + col].toFloat() }
    }

    /** Where [local], a point of [name]'s own shape, is now. */
    fun point(name: String, local: Vec3): Vec3 = placement(get(name)).of(local).let { Vec3(it[0].toFloat(), it[1].toFloat(), it[2].toFloat()) }

    /** The point of [name]'s own shape that is at [world] now. */
    fun local(name: String, world: Vec3): Vec3 {
        val m = placement(get(name))
        val d = doubleArrayOf(world.x - m[3], world.y - m[7], world.z - m[11])
        return Vec3(
            (m[0] * d[0] + m[4] * d[1] + m[8] * d[2]).toFloat(),
            (m[1] * d[0] + m[5] * d[1] + m[9] * d[2]).toFloat(),
            (m[2] * d[0] + m[6] * d[1] + m[10] * d[2]).toFloat(),
        )
    }

    /** The value of an unknown by name, such as `post.z` or one from [SolidPart.free]. */
    fun value(name: String): Double {
        val names = assembly.template?.names.orEmpty()
        val i = names.indexOf(name)
        require(i >= 0) { "nothing is called $name; there are ${names.joinToString(", ")}" }
        return values[i]
    }

    private fun numberOf(name: String) = assembly.parts.indexOfFirst { it.name == name }.also {
        require(it >= 0) { "no part is called $name; there are ${assembly.parts.joinToString(", ")}" }
    }

    /** Each mate and whether it holds. */
    fun report(): String = (errors.map { (m, e) -> "${if (assembly.met(e)) "holds" else "off by ${"%.3g".format(e)}"}: $m" } +
        (if (assembly.apart.isEmpty()) emptyList() else listOf(if (assembly.clear(overlap)) "apart" else "overlapping by ${"%.3g".format(overlap)}")))
        .joinToString("\n")

    override fun toString(): String = report()
}
