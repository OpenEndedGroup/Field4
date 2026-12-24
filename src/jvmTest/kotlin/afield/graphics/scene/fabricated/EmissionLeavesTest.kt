package afield.graphics.scene.fabricated

import afield.math.linalg.Vector3f
import afield.media.image.Img
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The sampling half of a picture that lights a scene: leaves, alias table, and the way back from a hit. */
class EmissionLeavesTest {
    /** Mostly black, with a soft bright blob, a hard bright bar and some faint grain. */
    private fun picture(width: Int, height: Int): FloatArray {
        val random = Random(7)
        return FloatArray(width * height * 4) { i ->
            val x = (i / 4) % width; val y = (i / 4) / width
            val dx = (x - width * 0.7f) / (width * 0.08f); val dy = (y - height * 0.35f) / (height * 0.1f)
            val bar = if (x in width / 8..width / 8 + 3 && y > height / 2) 3f else 0f
            val grain = if (y > height * 0.8f) 0.02f * random.nextFloat() else 0f
            when (i % 4) { 3 -> 1f; 0 -> 4f * exp(-dx * dx - dy * dy) + bar + grain; 1 -> 2f * exp(-dx * dx - dy * dy) + bar; else -> grain }
        }
    }
    private val sizes = listOf(160 to 120, 101 to 67, 1 to 9, 640 to 360)

    @Test fun leavesTileTheImageWithinBudgetAndTheirProbabilitiesSumToOne() {
        for ((w, h) in sizes) for (budget in listOf(1, 64, 1000)) {
            val leaves = EmissionLeaves.build(w, h, picture(w, h), budget = budget)
            assertTrue(leaves.count <= budget, "${leaves.count} leaves for a budget of $budget at ${w}x$h")
            val covered = IntArray(w * h)
            leaves.leaves.forEachIndexed { i, l ->
                for (y in l.y until l.y + l.height) for (x in l.x until l.x + l.width) {
                    covered[y * w + x]++
                    assertEquals(i, leaves.leafAt((x + 0.5f) / w, (y + 0.5f) / h))
                }
            }
            assertTrue(covered.all { it == 1 }, "leaves must cover each texel exactly once")
            assertEquals(1.0, leaves.leaves.sumOf { it.probability.toDouble() }, 1e-6)
        }
    }

    @Test fun bothTablesReproduceTheLeafProbabilities() {
        val leaves = EmissionLeaves.build(160, 120, picture(160, 120), budget = 200)
        for (table in EmissionLeaves.Table.entries) {
            // Stratified selectors resolve the table exactly, to one part in the number of draws.
            val draws = 2_000_000
            val hits = IntArray(leaves.count)
            repeat(draws) { hits[assertNotNull(leaves.sample((it + 0.5) / draws, 0.5f, 0.5f, table)).leaf]++ }
            hits.forEachIndexed { i, n ->
                assertEquals(leaves.leaves[i].probability.toDouble(), n.toDouble() / draws, 2.0 * leaves.count / draws, "$table, leaf $i")
            }
        }
    }

    @Test fun aliasTableNeverReachesAZeroWeight() {
        val random = Random(3)
        repeat(200) {
            val weights = DoubleArray(1 + random.nextInt(40)) { if (random.nextInt(3) == 0) 0.0 else random.nextDouble() * 10.0 }
            if (weights.sum() == 0.0) weights[0] = 1.0
            val threshold = FloatArray(weights.size); val alias = IntArray(weights.size)
            val p = EmissionLeaves.aliasTable(weights, threshold, alias)
            weights.indices.forEach { assertEquals(weights[it] / weights.sum(), p[it].toDouble(), 1e-6) }
            weights.indices.filter { weights[it] == 0.0 }.forEach { assertEquals(0f, p[it]) }
        }
    }

    @Test fun densityLookedUpAtASampledPointIsTheDensityItWasSampledWith() {
        for ((w, h) in sizes) {
            val leaves = EmissionLeaves.build(w, h, picture(w, h), budget = 500)
            val random = Random(11)
            repeat(20_000) {
                // The margin keeps a point off its leaf's own edge, where rounding may name the neighbour.
                val s = assertNotNull(leaves.sample(random.nextDouble(), 0.001f + 0.998f * random.nextFloat(), 0.001f + 0.998f * random.nextFloat(), EmissionLeaves.Table.entries[it % 2]))
                assertEquals(s.leaf, leaves.leafAt(s.u, s.v))
                assertEquals(s.density, leaves.density(leaves.leafAt(s.u, s.v)))
            }
        }
    }

    @Test fun samplingEstimatesTheMeanOfTheInterpolatedPictureWithoutBias() {
        val w = 160; val h = 120; val rgba = picture(w, h)
        val leaves = EmissionLeaves.build(w, h, rgba, budget = 300)
        fun luminance(x: Int, y: Int): Double {
            val i = 4 * (y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1))
            return 0.2126 * rgba[i] + 0.7152 * rgba[i + 1] + 0.0722 * rgba[i + 2]
        }
        fun bilinear(u: Float, v: Float): Double {
            val px = u * w - 0.5; val py = v * h - 0.5
            val x = kotlin.math.floor(px).toInt(); val y = kotlin.math.floor(py).toInt()
            val fx = px - x; val fy = py - y
            return (luminance(x, y) * (1 - fx) + luminance(x + 1, y) * fx) * (1 - fy) +
                (luminance(x, y + 1) * (1 - fx) + luminance(x + 1, y + 1) * fx) * fy
        }
        val random = Random(5); val n = 400_000
        var sum = 0.0; var squares = 0.0
        repeat(n) {
            val s = assertNotNull(leaves.sample(random.nextDouble(), random.nextFloat(), random.nextFloat()))
            val e = bilinear(s.u, s.v) / s.density
            sum += e; squares += e * e
        }
        val mean = sum / n; val error = sqrt((squares / n - mean * mean) / n)
        assertEquals(leaves.meanLuminance, mean, 4 * error)
        assertEquals(leaves.relativeVariance, squares / n / (mean * mean) - 1, 0.1 * leaves.relativeVariance + 0.01)
        // Wherever the interpolated picture glows, the sampler has to be able to land. Below a billionth
        // of the mean the summed-area tables may round a leaf to black (this blob's tail is 1e-21
        // there); such a point has density zero on both sides, so the BSDF arm carries it whole.
        repeat(100_000) {
            val u = random.nextFloat(); val v = random.nextFloat()
            if (bilinear(u, v) > 1e-9 * leaves.meanLuminance) assertTrue(leaves.density(leaves.leafAt(u, v)) > 0f, "unreachable light at $u, $v")
        }
    }

    @Test fun blackAndFlatPicturesAreNotCut() {
        val black = EmissionLeaves.build(32, 32, FloatArray(4096))
        assertEquals(1, black.count); assertNull(black.sample(0.5, 0.5f, 0.5f)); assertEquals(0f, black.density(0))
        val flat = EmissionLeaves.build(32, 32, FloatArray(4096) { 0.5f })
        assertEquals(1, flat.count); assertEquals(1f, flat.density(0)); assertEquals(0.0, flat.relativeVariance, 1e-9)
    }

    // ---------------------------------------------------------------- panels

    private fun corners(z: Float, w: Float = 4f, h: Float = 3f) =
        listOf(Vector3f(0f, 0f, z), Vector3f(w, 0f, z), Vector3f(w, h, z), Vector3f(0f, h, z))
    private fun PathTraceScene.panel(material: Int, z: Float, across: Float = 1f, down: Float = 1f) {
        val (a, b, c, d) = corners(z); texturedQuad(a, b, c, d, material, across, down)
    }
    private fun lit(wrap: Int = 0, build: PathTraceScene.(Int) -> Unit): PathTraceScene.Packed = PathTraceScene().run {
        val image = texture(PathTraceTexture(64, 48, picture(64, 48), wrap, wrap))
        build(material(PathTraceMaterial.emissive(1f, 1f, 1f).copy(emissionTexture = image)))
        pack()
    }

    @Test fun onlyOneToOneMappingsBecomePanels() {
        assertEquals(listOf(2), lit { panel(it, 0f) }.panels.map { it.triangles.size })
        // Flipping, and showing another copy of a repeating picture, still visit each point once.
        assertEquals(1, lit { val (a, b, c, d) = corners(0f); texturedQuad(b, a, d, c, it) }.panels.size)
        assertEquals(1, lit { panel(it, 0f, across = -1f) }.panels.size)
        assertEquals(1, lit(wrap = 2) { panel(it, 0f, across = -1f, down = -1f) }.panels.size)
        // Tiled, clamped outside the picture, or showing a corner of it: back to the triangles.
        assertEquals(0, lit { panel(it, 0f, across = 2f) }.panels.size)
        assertEquals(0, lit(wrap = 1) { panel(it, 0f, across = -1f) }.panels.size)
        assertEquals(0, lit { panel(it, 0f, across = 0.5f, down = 0.5f) }.panels.size)
        // The same picture on two walls is two panels sharing the power, not one overlapping one.
        val two = lit { panel(it, 0f); panel(it, 5f) }
        assertEquals(2, two.panels.size); assertEquals(2, two.emitterCount)
        two.panels.forEach { assertEquals(0.5f, it.probability, 1e-6f) }
        // No coordinates at all.
        assertEquals(0, lit { val (a, b, c, d) = corners(0f); quad(a, b, c, d, it) }.panels.size)
    }

    @Test fun surfaceDensityFromTheUploadedBufferIntegratesToThePanelsProbability() {
        val scene = lit { m ->
            panel(m, 0f)
            quad(Vector3f(9f, 0f, 0f), Vector3f(10f, 0f, 0f), Vector3f(10f, 1f, 0f), Vector3f(9f, 1f, 0f), material(PathTraceMaterial.emissive(1f, 1f, 1f)))
        }
        val bytes = ByteBuffer.allocate(scene.panelByteSize.toInt()).order(ByteOrder.nativeOrder())
        scene.writePanels(bytes)
        assertEquals(bytes.capacity(), bytes.position())
        fun vec(i: Int, c: Int) = bytes.getFloat(16 * i + 4 * c)
        assertEquals(3, scene.emitterCount)
        val panel = scene.panels.single()
        assertEquals(panel.probability, vec(0, 0))
        assertEquals(1f, panel.probability + scene.triangles.indices.filter { it !in panel.triangles }.map { scene.emitterLookup[2 * it] }.sum(), 1e-6f)
        // Walk the buffer as emitterPdf does, over a fine grid of the panel's surface.
        val block = vec(0, 1).toInt(); var integral = 0.0
        for (id in panel.triangles) {
            assertEquals(-1f, scene.emitterLookup[2 * id])
            val record = scene.emitterLookup[2 * id + 1].toInt()
            assertEquals(id, vec(record, 0).toInt())
            val n = 600; val p = scene.triangles[id].p
            val area = 0.5 * Vector3f(p[1]).sub(p[0]).cross(Vector3f(p[2]).sub(p[0])).length()
            for (i in 0 until n) for (j in 0 until n - i) for (half in 0..1) {
                val b = (i + (if (half == 0) 1 else 2) / 3.0) / n; val c = (j + (if (half == 0) 1 else 2) / 3.0) / n
                if (b + c >= 1) continue
                val u = vec(record, 2) + vec(record + 2, 0) * b + vec(record + 2, 2) * c
                val v = vec(record, 3) + vec(record + 2, 1) * b + vec(record + 2, 3) * c
                val cell = (v * vec(block + 1, 1)).toInt() / vec(block, 2).toInt() * vec(block, 1).toInt() + (u * vec(block + 1, 0)).toInt() / vec(block, 2).toInt()
                val leaf = vec(block + vec(block, 3).toInt() + cell / 4, cell % 4).toInt()
                integral += vec(0, 0) * vec(block + 3 + 2 * leaf, 2) * vec(record, 1) * area / (n * n)
                // The stored inverse has to take the picture point back to the same corner weights.
                val du = u - vec(record, 2); val dv = v - vec(record, 3)
                assertEquals(b, vec(record + 1, 0) * du + vec(record + 1, 1) * dv, 1e-4)
                assertEquals(c, vec(record + 1, 2) * du + vec(record + 1, 3) * dv, 1e-4)
            }
        }
        assertEquals(panel.probability.toDouble(), integral, 0.004 * panel.probability)
    }

    @Test fun scenesWithoutATexturedEmitterHaveNoPanelsAndTheSameTableEitherWay() {
        val scene = PathTraceScene().apply {
            sphere(Vector3f(), 1f, material(PathTraceMaterial.emissive(1f, 2f, 3f)), 8, 4)
            val white = texture(PathTraceTexture(1, 1, floatArrayOf(1f, 1f, 1f, 1f)))
            panel(material(PathTraceMaterial.emissive(2f, 2f, 2f).copy(emissionTexture = white)), 3f)
        }.pack()
        assertEquals(0, scene.panels.size); assertEquals(16L, scene.panelByteSize)
        val table = scene.emitterDistribution; val lookup = scene.emitterLookup
        scene.weighEmitters(usePanels = false)
        assertTrue(table.contentEquals(scene.emitterDistribution) && lookup.contentEquals(scene.emitterLookup))
        assertTrue(lookup.all { it >= 0f })
    }

    @Test fun aScreenTakesNewPicturesAndIgnoresTheOneAlreadyShowing() {
        val scene = PathTraceScene()
        val (a, b, c, d) = corners(0f)
        val screen = scene.screen(a, b, c, d, 64, 48, brightness = 5f)
        val packed = scene.pack()
        assertEquals(1, packed.panels.size); assertEquals(0, packed.emitterCount, "a black screen lights nothing")
        val picture = Img(64, 48, 3, FloatArray(64 * 48 * 3) { if ((it / 3) % 64 > 48) 1f else 0f })
        screen.show(picture)
        assertTrue(packed.takePicture(0)); packed.weighEmitters(true)
        assertEquals(1, packed.emitterCount); assertEquals(1f, packed.panels.single().probability)
        assertTrue(abs(screen.leaves.meanLuminance - 15.0 / 64) < 0.01)
        screen.show(picture)
        assertTrue(!packed.takePicture(0), "the same picture again is not a change")
        val (offset, size) = packed.leafRange(screen.index)
        assertEquals(packed.panelByteSize, offset + size)
        val block = ByteBuffer.allocate(size.toInt()).order(ByteOrder.nativeOrder())
        packed.writeLeaves(screen.index, block)
        assertEquals(size.toInt(), block.position(), "every picture's block is the same length")
    }
}
