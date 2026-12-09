package afield.geometry.kinematics

import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.barycentricVertexAreas
import afield.geometry.mesh.meanCurvature
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A closed triangle surface that grows its own metric and buckles in three dimensions.
 *
 * Every edge carries a rest length. A growth cycle calls four phases in turn:
 *
 * - [smooth] moves each vertex toward the average of its neighbours (a plain umbrella Laplacian);
 * - [measureCurvature] takes the cotangent mean curvature of the smoothed surface, averaged over
 *   a neighbourhood, as the growth weight of each vertex;
 * - [grow] lengthens every rest length by the same factor in each direction around a vertex,
 *   faster where the weight is high;
 * - [buckle] relaxes the mesh toward its rest lengths under a small bending stiffness. Parts of
 *   the surface that face each other closer than the wall spacing push apart, and the enclosed
 *   volume follows a power of the area, so the extra area has to fold.
 *
 * Rest lengths also creep toward the current shape ([grow]'s `remodel`), so compression cannot
 * pile up and then release all at once as a crumple.
 *
 * [remesh] splits edges longer than 1.4 × [edgeTarget] and flips edges toward
 * valence six, so the triangles keep their size while the area grows. Once [vertexLimit] is
 * reached, [grow] stops rather than letting the triangles coarsen.
 *
 * Every move is limited by the continuous clearance of unconnected features
 * ([SurfaceStepClearance]), so the surface never passes through itself.
 */
class GrowingShell(seed: TriMesh, val edgeTarget: Double, val vertexLimit: Int = 40_000) {
    private var positions = DoubleArray(seed.positions.size) { seed.positions[it].toDouble() }
    private var indices = seed.indices.copyOf()
    private var edgeA = IntArray(0)
    private var edgeB = IntArray(0)
    private var rest = DoubleArray(0)
    private var neighbors: Array<IntArray> = emptyArray()
    private var clearance = SurfaceStepClearance(positions, indices)
    private var growthWeight = DoubleArray(seed.vertexCount)

    // The radius each vertex rests on over the soft core, carried through splits.
    private var coreRadius = DoubleArray(seed.vertexCount) { v ->
        val x = seed.x(v).toDouble()
        val y = seed.y(v).toDouble()
        val z = seed.z(v).toDouble()
        sqrt(x * x + y * y + z * z)
    }
    private val seedVolume: Double
    private val seedArea: Double

    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3

    /** Moves the clearance check had to shorten. */
    var limitedMoves = 0
        private set

    /** True once [remesh] has run out of vertices. Growth stops so that triangles do not coarsen. */
    var saturated = false
        private set

    init {
        rebuild(emptyMap())
        seedVolume = volume(null)
        seedArea = area()
    }

    fun mesh(): TriMesh = TriMesh(FloatArray(positions.size) { positions[it].toFloat() }, indices.copyOf())

    /** Umbrella Laplacian: every vertex moves [strength] of the way toward its neighbours' average. */
    fun smooth(strength: Double, iterations: Int = 1) {
        if (strength <= 0.0) return
        val delta = DoubleArray(positions.size)
        repeat(iterations) {
            for (v in neighbors.indices) {
                val ring = neighbors[v]
                for (axis in 0..2) {
                    var sum = 0.0
                    for (n in ring) sum += positions[n * 3 + axis]
                    delta[v * 3 + axis] = strength * (sum / ring.size - positions[v * 3 + axis])
                }
            }
            move(delta)
        }
    }

    /**
     * Measures signed cotangent mean curvature, averages it with Gaussian weights of the given
     * [radius] and turns its magnitude into a growth weight between 0 and 1. Returns the averaged
     * signed curvature.
     */
    fun measureCurvature(radius: Double): DoubleArray {
        val surface = mesh()
        var field = surface.meanCurvature()
        if (radius > 0.0) {
            val areas = surface.barycentricVertexAreas()
            val meanEdge = rest.indices.sumOf { length(edgeA[it], edgeB[it]) } / rest.size
            val passes = (2.0 * (radius / meanEdge).pow(2)).toInt().coerceIn(1, 32)
            val weights = Array(neighbors.size) { v ->
                DoubleArray(neighbors[v].size) { i ->
                    val n = neighbors[v][i]
                    val d = length(v, n) / radius
                    areas[n] * exp(-0.5 * d * d)
                }
            }
            val totals = DoubleArray(weights.size) { weights[it].sum() }
            var next = DoubleArray(field.size)
            repeat(passes) {
                for (v in field.indices) {
                    var average = 0.0
                    for (i in neighbors[v].indices) average += weights[v][i] * field[neighbors[v][i]]
                    next[v] = if (totals[v] > 0.0) 0.5 * (field[v] + average / totals[v]) else field[v]
                }
                val previous = field
                field = next
                next = previous
            }
        }
        val scale = 2.0 * radius.coerceAtLeast(edgeTarget)
        growthWeight = DoubleArray(field.size) { v ->
            val x = abs(field[v]) * scale
            x / (1.0 + x)
        }
        return field
    }

    /**
     * Lets each rest length creep [remodel] of the way toward the edge's current length, then
     * multiplies it by `exp(rate · (1 + bias · weight))`. The creep keeps stored compression
     * small, so the surface folds as it grows instead of storing the growth and crumpling later.
     */
    fun grow(rate: Double, bias: Double, remodel: Double = 0.01) {
        if (saturated || rate == 0.0) return
        for (e in rest.indices) {
            val weight = 0.5 * (growthWeight[edgeA[e]] + growthWeight[edgeB[e]])
            val relaxed = rest[e] + remodel * (length(edgeA[e], edgeB[e]) - rest[e])
            rest[e] = relaxed * exp(rate * (1.0 + bias * weight))
        }
    }

    /**
     * Relaxes edges toward their rest lengths. Non-adjacent vertices closer than [spacing] whose
     * surfaces face each other push apart with [repulsion] (in units of [edgeTarget]). The volume
     * follows `seedVolume · (area / seedArea)^volumeExponent`. [bending] pulls each vertex along
     * its normal by the Laplacian of the Laplacian, which resists short folds far more than long
     * ones. Without it, a compressed spring network wrinkles at the size of one triangle.
     * With [core] above zero, each vertex rests on a soft core of its seed radius times
     * [coreScale] instead of the volume constraint.
     */
    fun buckle(
        spacing: Double,
        repulsion: Double = 0.35,
        volumeExponent: Double = 0.5,
        iterations: Int = 8,
        bending: Double = 0.1,
        core: Double = 0.0,
        coreScale: Double = 1.0,
    ) {
        // Relax on a trial copy until the stress has spread, then certify the straight-line move
        // from where the step started. Too few iterations per growth step leave the stress local,
        // and the mesh answers it by wrinkling at the size of one triangle.
        val start = positions.copyOf()
        val delta = DoubleArray(positions.size)
        val pull = DoubleArray(positions.size)
        repeat(iterations) {
            pull.fill(0.0)
            for (e in rest.indices) {
                val a = edgeA[e] * 3
                val b = edgeB[e] * 3
                val dx = positions[b] - positions[a]
                val dy = positions[b + 1] - positions[a + 1]
                val dz = positions[b + 2] - positions[a + 2]
                val l = sqrt(dx * dx + dy * dy + dz * dz)
                if (l < 1e-12) continue
                val t = (l - rest[e]) / l
                pull[a] += t * dx
                pull[a + 1] += t * dy
                pull[a + 2] += t * dz
                pull[b] -= t * dx
                pull[b + 1] -= t * dy
                pull[b + 2] -= t * dz
            }
            // A Jacobi step scaled by valence stays stable on every mode of the spring network.
            for (v in neighbors.indices) {
                val scale = 0.5 / neighbors[v].size
                for (axis in 0..2) delta[v * 3 + axis] = scale * pull[v * 3 + axis]
            }
            if (bending > 0.0) resistBending(delta, bending)
            if (spacing > 0.0 && repulsion > 0.0) repel(delta, spacing, repulsion * edgeTarget)
            if (core > 0.0) {
                restOnCore(delta, core, coreScale)
            } else {
                correctVolume(delta, seedVolume * (area() / seedArea).pow(volumeExponent))
            }
            limitStep(delta)
            for (i in positions.indices) positions[i] += delta[i]
        }
        for (i in positions.indices) {
            delta[i] = positions[i] - start[i]
            positions[i] = start[i]
        }
        move(delta)
    }

    /**
     * Splits edges longer than 1.4 × [edgeTarget], longest first, then flips edges
     * that bring their four vertices closer to valence six. Returns true when anything changed.
     */
    fun remesh(): Boolean {
        val split = split()
        val flipped = flip()
        return split || flipped
    }

    private fun repel(delta: DoubleArray, spacing: Double, strength: Double) {
        val normals = vertexNormals()
        val grid = HashMap<Long, MutableList<Int>>()
        for (v in 0 until vertexCount) {
            val key = cellKey(
                floor(positions[v * 3] / spacing).toLong(),
                floor(positions[v * 3 + 1] / spacing).toLong(),
                floor(positions[v * 3 + 2] / spacing).toLong(),
            )
            grid.getOrPut(key) { ArrayList(8) }.add(v)
        }
        val reach = spacing * spacing
        for (v in 0 until vertexCount) {
            val i = v * 3
            val cx = floor(positions[i] / spacing).toLong()
            val cy = floor(positions[i + 1] / spacing).toLong()
            val cz = floor(positions[i + 2] / spacing).toLong()
            for (ox in -1L..1L) for (oy in -1L..1L) for (oz in -1L..1L) {
                val bucket = grid[cellKey(cx + ox, cy + oy, cz + oz)] ?: continue
                for (u in bucket) {
                    if (u <= v) continue
                    val j = u * 3
                    val dx = positions[i] - positions[j]
                    val dy = positions[i + 1] - positions[j + 1]
                    val dz = positions[i + 2] - positions[j + 2]
                    val d2 = dx * dx + dy * dy + dz * dz
                    if (d2 >= reach || d2 < 1e-24) continue
                    if (neighbors[v].contains(u)) continue
                    val d = sqrt(d2)
                    var push = 0.0
                    // Any two unconnected vertices closer than a third of an edge are a pinched
                    // fan or a crease about to close: push them apart whatever their normals.
                    val close = 0.35 * edgeTarget
                    if (d < close) push = strength * (1.0 - d / close) / d
                    // Beyond that, only walls that face each other repel. On one smooth sheet nearby
                    // normals agree, so this also opens a crease that starts to close.
                    val facing = normals[i] * normals[j] + normals[i + 1] * normals[j + 1] + normals[i + 2] * normals[j + 2]
                    val w = ((-0.2 - facing) / 0.8).coerceIn(0.0, 1.0)
                    val s = 1.0 - d / spacing
                    push += strength * w * s * s / d
                    if (push == 0.0) continue
                    delta[i] += push * dx
                    delta[i + 1] += push * dy
                    delta[i + 2] += push * dz
                    delta[j] -= push * dx
                    delta[j + 1] -= push * dy
                    delta[j + 2] -= push * dz
                }
            }
        }
    }

    /**
     * A soft core under the skin: each vertex is pulled along the radial direction toward its
     * rest radius times [scale]. Only the radius is held, so the skin slides and folds freely
     * over the core. A stiff skin on a soft foundation wrinkles at a width set by the ratio of
     * bending to core stiffness, not by how hard it is compressed.
     */
    private fun restOnCore(delta: DoubleArray, stiffness: Double, scale: Double) {
        for (v in 0 until vertexCount) {
            val i = v * 3
            val r = sqrt(positions[i] * positions[i] + positions[i + 1] * positions[i + 1] + positions[i + 2] * positions[i + 2])
            if (r < 1e-12) continue
            val pull = -stiffness * (r - coreRadius[v] * scale) / r
            for (axis in 0..2) delta[i + axis] += pull * positions[i + axis]
        }
    }

    private fun umbrella(values: DoubleArray): DoubleArray {
        val out = DoubleArray(values.size)
        for (v in neighbors.indices) {
            val ring = neighbors[v]
            for (axis in 0..2) {
                var sum = 0.0
                for (n in ring) sum += values[n * 3 + axis]
                out[v * 3 + axis] = sum / ring.size - values[v * 3 + axis]
            }
        }
        return out
    }

    private fun resistBending(delta: DoubleArray, bending: Double) {
        val normals = vertexNormals()
        val second = umbrella(umbrella(positions))
        for (v in neighbors.indices) {
            val i = v * 3
            var along = 0.0
            for (axis in 0..2) along -= bending * second[i + axis] * normals[i + axis]
            for (axis in 0..2) delta[i + axis] += along * normals[i + axis]
        }
    }

    private fun correctVolume(delta: DoubleArray, target: Double) {
        val gradient = DoubleArray(positions.size)
        val current = volume(gradient)
        var g2 = 0.0
        var drift = 0.0
        for (i in delta.indices) {
            g2 += gradient[i] * gradient[i]
            drift += delta[i] * gradient[i]
        }
        if (g2 == 0.0) return
        val lambda = (0.2 * (target - current) - drift) / g2
        for (i in delta.indices) delta[i] += lambda * gradient[i]
    }

    /** No vertex moves more than a fifth of its shortest edge, so a step stays local. */
    private fun limitStep(delta: DoubleArray) {
        for (v in neighbors.indices) {
            val i = v * 3
            val limit = 0.2 * neighbors[v].minOf { length(v, it) }
            val d = sqrt(delta[i] * delta[i] + delta[i + 1] * delta[i + 1] + delta[i + 2] * delta[i + 2])
            if (d > limit) for (axis in 0..2) delta[i + axis] *= limit / d
        }
    }

    private fun move(delta: DoubleArray): Double {
        limitStep(delta)
        val local = DoubleArray(vertexCount) { 1.0 }
        var accepted = clearance.fraction(positions, delta, local)
        if (accepted < 0.999) {
            limitedMoves++
            // Slow only the vertices at a contact, so one closing crease cannot freeze the
            // whole shell, then check the whole move again.
            for (attempt in 0 until 3) {
                if (accepted >= 0.85) break
                for (i in delta.indices) delta[i] *= local[i / 3]
                local.fill(1.0)
                accepted = clearance.fraction(positions, delta, local)
            }
        }
        for (i in positions.indices) positions[i] += accepted * delta[i]
        return accepted
    }

    private fun split(): Boolean {
        val threshold = 1.4 * edgeTarget
        val current = DoubleArray(rest.size) { length(edgeA[it], edgeB[it]) }
        val candidates = rest.indices.filter { current[it] > threshold }.sortedByDescending { current[it] }
        if (candidates.isEmpty()) return false
        val budget = (vertexLimit - vertexCount).coerceAtLeast(0)
        if (candidates.size > budget) saturated = true
        val chosen = candidates.take(budget)
        if (chosen.isEmpty()) return false

        val oldCount = vertexCount
        val newPositions = positions.copyOf(positions.size + 3 * chosen.size)
        val newWeights = growthWeight.copyOf(oldCount + chosen.size)
        val newCore = coreRadius.copyOf(oldCount + chosen.size)
        val restByKey = HashMap<Long, Double>(rest.size * 2)
        for (e in rest.indices) restByKey[key(edgeA[e], edgeB[e])] = rest[e]
        val midpoint = HashMap<Long, Int>(chosen.size * 2)
        for ((k, e) in chosen.withIndex()) {
            val a = edgeA[e]
            val b = edgeB[e]
            val m = oldCount + k
            for (axis in 0..2) newPositions[m * 3 + axis] = 0.5 * (positions[a * 3 + axis] + positions[b * 3 + axis])
            newWeights[m] = 0.5 * (growthWeight[a] + growthWeight[b])
            newCore[m] = 0.5 * (coreRadius[a] + coreRadius[b])
            val half = 0.5 * rest[e]
            restByKey.remove(key(a, b))
            restByKey[key(a, m)] = half
            restByKey[key(m, b)] = half
            midpoint[key(a, b)] = m
        }

        val out = IntArray(indices.size * 4)
        var n = 0
        fun triangle(a: Int, b: Int, c: Int) {
            out[n++] = a
            out[n++] = b
            out[n++] = c
        }
        positions = newPositions
        for (start in indices.indices step 3) {
            val c = IntArray(3) { indices[start + it] }
            val m = IntArray(3) { midpoint[key(c[it], c[(it + 1) % 3])] ?: -1 }
            when (m.count { it >= 0 }) {
                0 -> triangle(c[0], c[1], c[2])
                3 -> {
                    triangle(c[0], m[0], m[2])
                    triangle(c[1], m[1], m[0])
                    triangle(c[2], m[2], m[1])
                    triangle(m[0], m[1], m[2])
                }
                1 -> {
                    val r = m.indexOfFirst { it >= 0 }
                    triangle(c[r], m[r], c[(r + 2) % 3])
                    triangle(m[r], c[(r + 1) % 3], c[(r + 2) % 3])
                }
                else -> {
                    // Cuts on (a, b) and (b, c); the quad a, ab, bc, c takes its shorter diagonal.
                    val r = (m.indexOfFirst { it < 0 } + 1) % 3
                    val a = c[r]
                    val b = c[(r + 1) % 3]
                    val cc = c[(r + 2) % 3]
                    val ab = m[r]
                    val bc = m[(r + 1) % 3]
                    triangle(ab, b, bc)
                    if (length(a, bc) <= length(ab, cc)) {
                        triangle(a, ab, bc)
                        triangle(a, bc, cc)
                    } else {
                        triangle(a, ab, cc)
                        triangle(ab, bc, cc)
                    }
                }
            }
        }
        indices = out.copyOf(n)
        growthWeight = newWeights
        coreRadius = newCore
        // A new cross edge takes the rest-to-current ratio of the face it cuts, so the metric
        // stays consistent instead of freezing the edge at its compressed length.
        for (start in indices.indices step 3) for (k in 0..2) {
            val u = indices[start + k]
            val w = indices[start + (k + 1) % 3]
            if (restByKey.containsKey(key(u, w))) continue
            var ratio = 0.0
            var count = 0
            for (j in 1..2) {
                val p = indices[start + (k + j) % 3]
                val q = indices[start + (k + j + 1) % 3]
                val r = restByKey[key(p, q)] ?: continue
                ratio += r / length(p, q)
                count++
            }
            restByKey[key(u, w)] = length(u, w) * (if (count > 0) ratio / count else 1.0)
        }
        rebuild(restByKey)
        return true
    }

    private fun flip(): Boolean {
        val faceCount = triangleCount
        val faces = indices.copyOf()
        val owner = HashMap<Long, Int>(faces.size * 2)
        for (f in 0 until faceCount) for (k in 0..2) owner[directed(faces[f * 3 + k], faces[f * 3 + (k + 1) % 3])] = f
        val valence = IntArray(vertexCount) { neighbors[it].size }
        val existing = HashSet<Long>(rest.size * 2)
        val restByKey = HashMap<Long, Double>(rest.size * 2)
        for (e in rest.indices) {
            existing.add(key(edgeA[e], edgeB[e]))
            restByKey[key(edgeA[e], edgeB[e])] = rest[e]
        }
        val touched = BooleanArray(faceCount)
        var flips = 0
        for (e in rest.indices) {
            val a = edgeA[e]
            val b = edgeB[e]
            val f1 = owner[directed(a, b)] ?: continue
            val f2 = owner[directed(b, a)] ?: continue
            if (touched[f1] || touched[f2]) continue
            val c = third(faces, f1, a, b)
            val d = third(faces, f2, b, a)
            if (c == d || existing.contains(key(c, d))) continue
            if (valence[a] <= 4 || valence[b] <= 4) continue
            val before = sq(valence[a] - 6) + sq(valence[b] - 6) + sq(valence[c] - 6) + sq(valence[d] - 6)
            val after = sq(valence[a] - 7) + sq(valence[b] - 7) + sq(valence[c] - 5) + sq(valence[d] - 5)
            if (after >= before) continue
            // Only flip across a nearly flat crease; the new triangles must face the same way.
            val n1 = faceNormal(a, b, c) ?: continue
            val n2 = faceNormal(b, a, d) ?: continue
            if (dot(n1, n2) < 0.94) continue
            val m1 = faceNormal(a, d, c) ?: continue
            val m2 = faceNormal(d, b, c) ?: continue
            if (dot(m1, n1) < 0.9 || dot(m2, n2) < 0.9 || dot(m1, m2) < 0.94) continue
            // Never trade a valence gain for a sliver: a vertex on the new diagonal is a contact.
            val oldAngle = minOf(minAngle(a, b, c), minAngle(b, a, d))
            val newAngle = minOf(minAngle(a, d, c), minAngle(d, b, c))
            if (newAngle < 0.35 || newAngle < 0.8 * oldAngle) continue

            faces[f1 * 3] = a
            faces[f1 * 3 + 1] = d
            faces[f1 * 3 + 2] = c
            faces[f2 * 3] = d
            faces[f2 * 3 + 1] = b
            faces[f2 * 3 + 2] = c
            touched[f1] = true
            touched[f2] = true
            valence[a]--
            valence[b]--
            valence[c]++
            valence[d]++
            existing.remove(key(a, b))
            existing.add(key(c, d))
            // The new diagonal takes the rest-to-current ratio of the quad around it, so a flip in
            // a compressed region does not plant one taut edge that puckers its neighbours.
            var ratio = 0.0
            for ((p, q) in listOf(a to d, d to b, b to c, c to a)) ratio += (restByKey[key(p, q)] ?: length(p, q)) / length(p, q)
            restByKey.remove(key(a, b))
            restByKey[key(c, d)] = length(c, d) * ratio / 4.0
            flips++
        }
        if (flips == 0) return false
        indices = faces
        rebuild(restByKey)
        return true
    }

    private fun rebuild(restByKey: Map<Long, Double>) {
        val index = HashMap<Long, Int>(indices.size)
        val first = IntArray(indices.size)
        val second = IntArray(indices.size)
        var count = 0
        for (i in indices.indices) {
            val u = indices[i]
            val v = indices[if (i % 3 == 2) i - 2 else i + 1]
            if (index.putIfAbsent(key(u, v), count) == null) {
                first[count] = minOf(u, v)
                second[count] = maxOf(u, v)
                count++
            }
        }
        edgeA = first.copyOf(count)
        edgeB = second.copyOf(count)
        rest = DoubleArray(count) { restByKey[key(edgeA[it], edgeB[it])] ?: length(edgeA[it], edgeB[it]) }
        val degree = IntArray(vertexCount)
        for (e in 0 until count) {
            degree[edgeA[e]]++
            degree[edgeB[e]]++
        }
        val ring = Array(vertexCount) { IntArray(degree[it]) }
        degree.fill(0)
        for (e in 0 until count) {
            ring[edgeA[e]][degree[edgeA[e]]++] = edgeB[e]
            ring[edgeB[e]][degree[edgeB[e]]++] = edgeA[e]
        }
        neighbors = ring
        if (growthWeight.size != vertexCount) growthWeight = growthWeight.copyOf(vertexCount)
        clearance = SurfaceStepClearance(positions, indices)
    }

    private fun vertexNormals(): DoubleArray {
        val normals = DoubleArray(positions.size)
        for (f in indices.indices step 3) {
            val n = faceNormalRaw(indices[f], indices[f + 1], indices[f + 2])
            for (k in 0..2) {
                val corner = indices[f + k] * 3
                normals[corner] += n[0]
                normals[corner + 1] += n[1]
                normals[corner + 2] += n[2]
            }
        }
        for (i in normals.indices step 3) {
            val l = sqrt(normals[i] * normals[i] + normals[i + 1] * normals[i + 1] + normals[i + 2] * normals[i + 2])
            if (l > 0.0) for (axis in 0..2) normals[i + axis] /= l
        }
        return normals
    }

    /** Signed volume; adds its gradient with respect to each coordinate into [gradient] when given. */
    private fun volume(gradient: DoubleArray?): Double {
        var total = 0.0
        for (f in indices.indices step 3) {
            val a = indices[f] * 3
            val b = indices[f + 1] * 3
            val c = indices[f + 2] * 3
            val ax = positions[a]
            val ay = positions[a + 1]
            val az = positions[a + 2]
            val bx = positions[b]
            val by = positions[b + 1]
            val bz = positions[b + 2]
            val cx = positions[c]
            val cy = positions[c + 1]
            val cz = positions[c + 2]
            total += (ax * (by * cz - bz * cy) + ay * (bz * cx - bx * cz) + az * (bx * cy - by * cx)) / 6.0
            if (gradient != null) {
                gradient[a] += (by * cz - bz * cy) / 6.0
                gradient[a + 1] += (bz * cx - bx * cz) / 6.0
                gradient[a + 2] += (bx * cy - by * cx) / 6.0
                gradient[b] += (cy * az - cz * ay) / 6.0
                gradient[b + 1] += (cz * ax - cx * az) / 6.0
                gradient[b + 2] += (cx * ay - cy * ax) / 6.0
                gradient[c] += (ay * bz - az * by) / 6.0
                gradient[c + 1] += (az * bx - ax * bz) / 6.0
                gradient[c + 2] += (ax * by - ay * bx) / 6.0
            }
        }
        return total
    }

    private fun area(): Double {
        var total = 0.0
        for (f in indices.indices step 3) {
            val n = faceNormalRaw(indices[f], indices[f + 1], indices[f + 2])
            total += 0.5 * sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
        }
        return total
    }

    private fun faceNormalRaw(a: Int, b: Int, c: Int): DoubleArray {
        val ux = positions[b * 3] - positions[a * 3]
        val uy = positions[b * 3 + 1] - positions[a * 3 + 1]
        val uz = positions[b * 3 + 2] - positions[a * 3 + 2]
        val vx = positions[c * 3] - positions[a * 3]
        val vy = positions[c * 3 + 1] - positions[a * 3 + 1]
        val vz = positions[c * 3 + 2] - positions[a * 3 + 2]
        return doubleArrayOf(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx)
    }

    private fun faceNormal(a: Int, b: Int, c: Int): DoubleArray? {
        val n = faceNormalRaw(a, b, c)
        val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
        if (l < 1e-14) return null
        return doubleArrayOf(n[0] / l, n[1] / l, n[2] / l)
    }

    private fun minAngle(a: Int, b: Int, c: Int): Double {
        fun angle(o: Int, p: Int, q: Int): Double {
            var dot = 0.0
            for (axis in 0..2) dot += (positions[p * 3 + axis] - positions[o * 3 + axis]) * (positions[q * 3 + axis] - positions[o * 3 + axis])
            val l = length(o, p) * length(o, q)
            return if (l == 0.0) 0.0 else kotlin.math.acos((dot / l).coerceIn(-1.0, 1.0))
        }
        return minOf(angle(a, b, c), angle(b, c, a), angle(c, a, b))
    }

    private fun third(faces: IntArray, f: Int, a: Int, b: Int): Int {
        for (k in 0..2) {
            val v = faces[f * 3 + k]
            if (v != a && v != b) return v
        }
        return a
    }

    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    private fun sq(x: Int) = x * x

    private fun length(a: Int, b: Int): Double {
        val dx = positions[a * 3] - positions[b * 3]
        val dy = positions[a * 3 + 1] - positions[b * 3 + 1]
        val dz = positions[a * 3 + 2] - positions[b * 3 + 2]
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    private fun key(a: Int, b: Int): Long = (minOf(a, b).toLong() shl 32) or maxOf(a, b).toLong()

    private fun directed(a: Int, b: Int): Long = (a.toLong() shl 32) or b.toLong()

    private fun cellKey(x: Long, y: Long, z: Long): Long =
        ((x and 0x1FFFFF) shl 42) or ((y and 0x1FFFFF) shl 21) or (z and 0x1FFFFF)
}
