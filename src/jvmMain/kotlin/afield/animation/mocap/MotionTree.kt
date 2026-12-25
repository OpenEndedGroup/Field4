@file:afield.runtime.completion.CompletionCategory("Animation")

package afield.animation.mocap

import afield.math.linalg.Vec3
import kotlin.math.*

/** Durations in seconds, fractional length gain for a swap, epsilon in world units. */
data class MotionTreeConfig(
    val grace: Double = .1,
    val fade: Double = .5,
    val attack: Double = .1,
    val response: Double = .08,
    val mutationPeriod: Double = .1,
    val gain: Double = .03,
    val collapseTime: Double = .15,
    val vestigeLifetime: Double = 3.0,
    val epsilon: Double = 1e-6,
    /**
     * One carries junctions with the leaves and resists stretching. Zero gives the original damped
     * solver.
     */
    val rigidity: Double = 1.0,
) {
    init {
        require(
            listOf(
                    grace,
                    fade,
                    attack,
                    response,
                    mutationPeriod,
                    gain,
                    collapseTime,
                    vestigeLifetime,
                    epsilon,
                )
                .all(Double::isFinite),
        )
        require(
            rigidity in 0.0..1.0 &&
                grace >= 0 &&
                fade > 0 &&
                attack > 0 &&
                response > 0 &&
                mutationPeriod > 0 &&
                gain >= 0 &&
                collapseTime > 0 &&
                vestigeLifetime >= 0 &&
                epsilon > 0,
        )
    }
}

/**
 * Per-update event with tree-local IDs. A bud names the new junction and its leaf. Contract and
 * reconnect name the two surviving junctions. Arrival and departure name the leaf, vestige and
 * expired the detached junction.
 */
data class MotionTreeEvent(val kind: String, val ids: List<Long>)

/**
 * A persistent, single-owner living Steiner network. Keep one per stream. Keys identify
 * observations, including across short gaps. The first frame's iteration order seeds the tree.
 * Change config between updates to keep history.
 */
class MotionTree<K : Any>(var config: MotionTreeConfig = MotionTreeConfig()) {
    private data class V(val x: Double, val y: Double, val z: Double) {
        operator fun plus(b: V) = V(x + b.x, y + b.y, z + b.z)

        operator fun minus(b: V) = V(x - b.x, y - b.y, z - b.z)

        operator fun times(k: Double) = V(x * k, y * k, z * k)

        fun dot(b: V) = x * b.x + y * b.y + z * b.z

        fun length() = sqrt(dot(this))

        fun mix(b: V, t: Double) = this + (b - this) * t

        fun vec() = Vec3(x.toFloat(), y.toFloat(), z.toFloat())
    }

    private inner class Node(val id: Long, var p: V, val source: K? = null) {
        var v = V(0.0, 0.0, 0.0)
        var previous = p
        var parent: Node? = null
        var stiffness = 0.0
        var weight = 0.0
        var shift = v
        var observed = p
        var missing = 0.0
        var presence = if (source == null) 1.0 else 0.0
        var age = 0.0
        val adj = linkedSetOf<Long>()
    }

    private inner class Ghost(
        val n: Node,
        val a: Long,
        val b: Long,
        val lifetime: Double,
        var remaining: Double = lifetime,
    )

    private data class Swap(
        val u: Long,
        val v: Long,
        val a: Long,
        val c: Long,
        var elapsed: Double = 0.0,
    )

    private val nodes = linkedMapOf<Long, Node>()
    private val lengths = mutableMapOf<Pair<Long, Long>, Double>()
    private val sources = mutableMapOf<K, Long>()
    private val ghosts = mutableListOf<Ghost>()
    private var next = 1L
    private var clock = 0.0
    private var swap: Swap? = null
    private val changes = mutableListOf<MotionTreeEvent>()

    private fun n(id: Long) = nodes.getValue(id)

    private fun link(a: Long, b: Long) {
        n(a).adj.add(b)
        n(b).adj.add(a)
    }

    private fun cut(a: Long, b: Long) {
        lengths.remove(min(a, b) to max(a, b))
        n(a).adj.remove(b)
        n(b).adj.remove(a)
    }

    private fun emit(kind: String, vararg ids: Long) {
        changes.add(MotionTreeEvent(kind, ids.toList()))
    }

    private fun add(p: V, source: K? = null): Node =
        Node(next++, p, source).also { nodes[it.id] = it }

    private fun pairs() =
        nodes.values.flatMap { a -> a.adj.filter { it > a.id }.map { a.id to it } }

    private fun tension(a: Node, b: Node) = min(a.presence, b.presence)

    private fun snapshot(): MotionTreeFrame<K> {
        val points = nodes.values.associate { it.id to it.point() }
        val ghosts = ghosts.map { it.n.point(it.remaining / it.lifetime, true) }
        val edges =
            pairs().map { (a, b) ->
                MotionBranch(points.getValue(a), points.getValue(b), tension(n(a), n(b)))
            }
        return MotionTreeFrame(sources.toMap(), points, edges, ghosts, changes.toList())
    }

    private fun Node.point(weight: Double = presence, ghost: Boolean = false) =
        MotionTreePoint(id, p.vec(), v.vec(), age, weight, ghost)

    /** Clear history on a seek or a change of performer. IDs are never recycled. */
    fun reset() {
        nodes.clear()
        lengths.clear()
        sources.clear()
        ghosts.clear()
        swap = null
        changes.clear()
        clock = 0.0
    }

    private fun project(p: V, a: V, b: V): V {
        val d = b - a
        return a +
            d * ((p - a).dot(d) / max(d.dot(d), config.epsilon * config.epsilon)).coerceIn(0.0, 1.0)
    }

    // Three neighbours per junction. Keep the inner Weiszfeld iterations scalar
    // because a mutation scan evaluates hundreds of these per internal edge.
    private fun median(
        a: V,
        b: V,
        c: V,
        start: V,
        iterations: Int = 16,
        wa: Double = 1.0,
        wb: Double = 1.0,
        wc: Double = 1.0,
    ): V {
        var x = start.x
        var y = start.y
        var z = start.z
        val e2 = config.epsilon * config.epsilon
        fun weight(p: V, w: Double): Double {
            val dx = p.x - x
            val dy = p.y - y
            val dz = p.z - z
            return w / sqrt(dx * dx + dy * dy + dz * dz + e2)
        }
        repeat(iterations) {
            val i = weight(a, wa)
            val j = weight(b, wb)
            val k = weight(c, wc)
            val total = i + j + k
            if (total > 0) {
                x = (a.x * i + b.x * j + c.x * k) / total
                y = (a.y * i + b.y * j + c.y * k) / total
                z = (a.z * i + b.z * j + c.z * k) / total
            }
        }
        return V(x, y, z)
    }

    // Each side of the triangle is at most the sum of its two spokes.
    // Half the perimeter therefore bounds any three-spoke tree from below.
    // Skip the median solve when even this bound cannot beat the best split.
    private fun splitEdge(p: V): Pair<Long, Long> {
        var best = Double.POSITIVE_INFINITY
        var edge: Pair<Long, Long>? = null
        for (a in nodes.values) {
            val x = a.p
            val xp = (x - p).length()
            for (id in a.adj) {
                if (id <= a.id) continue
                val y = n(id).p
                val xy = (x - y).length()
                if ((xp + (y - p).length() - xy) * .5 >= best) continue
                val s = median(x, y, p, (x + y + p) * (1.0 / 3))
                val extra = (x - s).length() + (y - s).length() + (p - s).length() - xy
                if (extra < best) {
                    best = extra
                    edge = a.id to id
                }
            }
        }
        return checkNotNull(edge)
    }

    private fun insert(id: K, position: V) {
        val t = add(position, id)
        sources[id] = t.id
        if (nodes.size == 2) link(nodes.keys.first(), t.id)
        if (nodes.size > 2) {
            val (a, b) = splitEdge(position)
            val s = add(project(t.p, n(a).p, n(b).p))
            cut(a, b)
            link(a, s.id)
            link(b, s.id)
            link(t.id, s.id)
            emit("bud", s.id, t.id)
        }
        emit("arrival", t.id)
    }

    private fun retire(t: Node) {
        val s = t.adj.firstOrNull()?.let { n(it) }
        if (s != null) {
            cut(t.id, s.id)
            if (s.source == null) {
                val (a, b) = s.adj.toList()
                cut(s.id, a)
                cut(s.id, b)
                link(a, b)
                nodes.remove(s.id)
                if (config.vestigeLifetime > 0) {
                    ghosts.add(Ghost(s, a, b, config.vestigeLifetime))
                    emit("vestige", s.id)
                }
            }
        }
        nodes.remove(t.id)
        sources.remove(t.source)
        emit("departure", t.id)
    }

    // Solve the weighted graph Laplacian for *displacements*, with the leaves fixed.
    // Eliminating from the tips inward turns each subtree into a displacement and
    // a scalar stiffness. A return pass transports motion throughout the tree in
    // the same sample, even when many junctions separate us from an observation.
    private fun transport(root: Node) {
        val order = arrayListOf(root)
        root.parent = null
        var i = 0
        while (i < order.size) {
            val a = order[i++]
            a.weight = 0.0
            a.shift = V(0.0, 0.0, 0.0)
            for (id in a.adj) {
                val b = n(id)
                if (b === a.parent) continue
                b.parent = a
                b.stiffness =
                    tension(a, b) / max(config.epsilon, (b.previous - a.previous).length())
                order.add(b)
            }
        }
        for (j in order.lastIndex downTo 1) {
            val node = order[j]
            val parent = node.parent!!
            val k =
                if (node.source != null) {
                    node.shift = node.p - node.previous
                    node.stiffness
                } else {
                    node.shift = node.shift * (1.0 / node.weight)
                    node.stiffness * node.weight / (node.stiffness + node.weight)
                }
            parent.shift += node.shift * k
            parent.weight += k
        }
        root.shift = root.shift * (1.0 / root.weight)
        for (node in order) {
            if (node.source == null) {
                node.parent?.let { parent ->
                    node.shift =
                        node.shift.mix(
                            parent.shift,
                            node.stiffness / (node.stiffness + node.weight),
                        )
                }
                node.p += node.shift * config.rigidity
            }
            node.parent = null
        }
    }

    // Project onto remembered branch lengths, alternating sweep direction.
    // Keep tracked leaves pinned. Let incompatible lengths yield and let new
    // branches establish their lengths after insertion or reconnection.
    private fun constrainLengths(dt: Double) {
        val reconnecting = swap
        val edges =
            pairs().mapNotNull { key ->
                val (a, b) = key
                val u = n(a)
                val v = n(b)
                val length = (u.previous - v.previous).length()
                if (
                    length <= config.epsilon ||
                        reconnecting?.let { it.u == a || it.u == b || it.v == a || it.v == b } ==
                            true
                ) {
                    lengths.remove(key)
                    return@mapNotNull null
                }
                val rest = lengths[key] ?: length
                val target = length + (rest - length) * exp(-dt / .45)
                lengths[key] = target
                Triple(u, v, target)
            }
        repeat(6) { pass ->
            for (index in edges.indices) {
                val (a, b, rest) = edges[if (pass % 2 == 0) index else edges.lastIndex - index]
                val delta = b.p - a.p
                val distance = delta.length()
                if (distance <= config.epsilon) continue
                val fraction = if (a.source == null && b.source == null) .5 else 1.0
                val correction =
                    delta *
                        ((distance - rest) / distance * fraction * config.rigidity * tension(a, b))
                if (a.source == null) a.p += correction
                if (b.source == null) b.p -= correction
            }
        }
    }

    private fun relax(dt: Double) {
        val moving = nodes.values.filter { it.source == null }
        if (moving.isEmpty()) return
        if (config.rigidity > 0) transport(moving.first()) else lengths.clear()
        // Settle the insertion geometry before remembering any lengths.
        val fresh = moving.all { it.age == dt } && config.rigidity > 0
        val steps = if (fresh) 32 else max(1, ceil(dt / .01).toInt())
        val blend = if (fresh) .65 else 1 - exp(-dt / steps / config.response)
        repeat(steps) {
            val targets = moving.map { s ->
                val (a, b, c) = s.adj.map { n(it) }
                median(a.p, b.p, c.p, s.p, 4, a.presence, b.presence, c.presence)
            }
            moving.forEachIndexed { i, s ->
                s.p = s.p.mix(targets[i], blend)
            }
        }
        if (config.rigidity > 0 && !fresh) constrainLengths(dt)
        // The provisional split point has never been published. A new junction
        // has no displacement sample until its second frame.
        moving.forEach { if (it.age > dt) it.v = (it.p - it.previous) * (1 / dt) }
    }

    // The only two alternative splits of four exterior branches can both be
    // reached by moving the first left branch. Hold all exterior positions fixed.
    private fun propose(): Swap? {
        var best: Swap? = null
        var score = config.gain
        for ((u, v) in pairs()) {
            if (n(u).source != null || n(v).source != null) continue
            val left = n(u).adj.filter { it != v }
            val right = n(v).adj.filter { it != u }
            if ((left + right).any { n(it).presence < .99 }) continue
            fun cost(l: List<Long>, r: List<Long>): Double {
                var x = n(u).p
                var y = n(v).p
                repeat(12) {
                    x = median(n(l[0]).p, n(l[1]).p, y, x, 5)
                    y = median(n(r[0]).p, n(r[1]).p, x, y, 5)
                }
                return l.sumOf { (n(it).p - x).length() } +
                    r.sumOf { (n(it).p - y).length() } +
                    (x - y).length()
            }
            val base = cost(left, right)
            for (c in right) {
                val a = left[0]
                val alt = cost(listOf(left[1], c), listOf(a, right.first { it != c }))
                val g = (base - alt) / max(base, config.epsilon)
                if (g > score) {
                    score = g
                    best = Swap(u, v, a, c)
                }
            }
        }
        return best
    }

    /** Advance once per source frame, passing only observed keys. dt is in seconds. */
    fun update(inputs: Map<K, Vec3>, dt: Double): MotionTreeFrame<K> =
        advance(inputs, dt, retireMissing = false)

    internal fun advance(inputs: Map<K, Vec3>, dt: Double, retireMissing: Boolean): MotionTreeFrame<K> {
        require(dt.isFinite() && dt > 0 && dt <= 1)
        require(inputs.values.all { it.isFinite() })
        changes.clear()
        val existingGhosts = ghosts.size
        // An upstream junction that retired cannot return. Remove it before seeding new branches.
        if (retireMissing) {
            for ((key, id) in sources.toMap()) {
                if (key !in inputs) {
                    swap = null
                    retire(n(id))
                }
            }
        }
        for ((id, p) in inputs) if (id !in sources) {
            swap = null
            insert(id, V(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()))
        }
        // Retirements can remove a junction before its turn. Age all vertices once,
        // and start each new ghost at full presence on its last active position.
        nodes.values.forEach {
            it.age += dt
            it.previous = it.p
        }
        for (t in nodes.values.toList()) {
            val id = t.source ?: continue
            val input = inputs[id]
            if (input != null) {
                val position = V(input.x.toDouble(), input.y.toDouble(), input.z.toDouble())
                val velocity = (position - t.observed) * (1 / (dt + t.missing))
                t.v = t.v.mix(velocity, 1 - exp(-dt / .05))
                t.observed = position
                t.missing = 0.0
                t.p = t.p.mix(position, 1 - (1 - config.rigidity) * exp(-dt / config.attack))
                t.presence = min(1.0, t.presence + dt / config.attack)
            } else {
                t.missing += dt
                val decay = exp(-dt / .1)
                t.p += t.v * (.1 * (1 - decay))
                t.v = t.v * decay
                if (t.missing > config.grace)
                    t.presence =
                        max(0.0, t.presence - min(dt, t.missing - config.grace) / config.fade)
                if (
                    t.missing >= config.grace + config.fade ||
                        t.presence == 0.0 && t.missing > config.grace
                ) {
                    swap = null
                    retire(t)
                }
            }
        }
        relax(dt)
        clock += dt
        if (swap == null && clock >= config.mutationPeriod) {
            clock = 0.0
            swap = propose()
            swap?.let { emit("contract", it.u, it.v) }
        }
        swap?.let { s ->
            val u = n(s.u)
            val v = n(s.v)
            val oldU = u.p
            val oldV = v.p
            val mid = (u.p + v.p) * .5
            val f = (dt / max(dt, config.collapseTime - s.elapsed)).coerceIn(0.0, 1.0)
            u.p = u.p.mix(mid, f)
            v.p = v.p.mix(mid, f)
            u.v += (u.p - oldU) * (1 / dt)
            v.v += (v.p - oldV) * (1 / dt)
            s.elapsed += dt
            if (s.elapsed >= config.collapseTime) {
                u.p = mid
                v.p = mid
                cut(s.u, s.a)
                cut(s.v, s.c)
                link(s.u, s.c)
                link(s.v, s.a)
                emit("reconnect", s.u, s.v)
                swap = null
            }
        }
        val it = ghosts.iterator()
        var remaining = existingGhosts
        while (remaining-- > 0) {
            val g = it.next()
            g.remaining -= dt
            g.n.age += dt
            val a = nodes[g.a]
            val b = nodes[g.b]
            val old = g.n.p
            if (a != null && b != null)
                g.n.p = old.mix(project(old, a.p, b.p), 1 - exp(-dt / config.response))
            else if (a != null || b != null)
                g.n.p = old.mix((a ?: b)!!.p, 1 - exp(-dt / config.response))
            g.n.v = (g.n.p - old) * (1 / dt)
            if (g.remaining <= 0) {
                emit("expired", g.n.id)
                it.remove()
            }
        }
        return snapshot()
    }

    internal fun validate() {
        val terminals = nodes.values.count { it.source != null }
        check(nodes.values.count { it.source == null } == max(0, terminals - 2))
        for (a in nodes.values) {
            check(a.adj.size == if (a.source == null) 3 else if (nodes.size == 1) 0 else 1)
            for (b in a.adj) check(a.id in n(b).adj)
        }
        if (nodes.isNotEmpty()) {
            val seen = mutableSetOf<Long>()
            val queue = ArrayDeque<Long>()
            queue.add(nodes.keys.first())
            while (queue.isNotEmpty()) {
                val id = queue.removeFirst()
                if (seen.add(id)) queue.addAll(n(id).adj)
            }
            check(seen.size == nodes.size)
            check(pairs().size == nodes.size - 1)
        }
    }
}
