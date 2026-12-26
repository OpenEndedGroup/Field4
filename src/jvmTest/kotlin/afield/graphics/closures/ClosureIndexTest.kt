package afield.graphics.closures

import afield.document.graph.Box
import afield.lang.stacksl.cpu.GlslValue
import afield.lang.stacksl.cpu.newInvocation
import afield.lang.stacksl.cpu.parseGlslShader
import afield.math.linalg.vec
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * A scene's index leaves nothing out: whatever a look at every drawing finds, the searches of the
 * include find too, in the same order. The include runs in StackSL's CPU interpreter, as in
 * [ClosureRecordTest]; `<name>_along` needs an array, which that lacks, and is checked by [ClosureSceneGpuSmoke].
 */
class ClosureIndexTest {
    private class Disc(val x: Double, val y: Double, val r: Double, val bounded: Boolean)

    private fun discs(n: Int, random: Random, large: Double) = List(n) {
        val r = if (random.nextDouble() < large) random.nextDouble() * 2 else 0.01 + random.nextDouble() * 0.06
        Disc(random.nextDouble() * 4 - 2, random.nextDouble() * 2 - 1, r, random.nextInt(12) != 0)
    }

    private fun Closures2D.show(discs: List<Disc>) = put(null, 0.0) {
        for (d in discs) {
            val at = vec(d.x, d.y)
            draw({ p -> length(p - at) - d.r }, flat(vec(1, 1, 1)), within = if (d.bounded) ball(at, d.r) else null)
        }
    }

    /**
     * The k-th drawing each walk comes to. The interpreter passes every argument by value, so the walks' cursor
     * is made a global for it, here and in the include's own text; the GPU smoke runs the text as it is.
     */
    private val walks = listOf("forwards" to ("first" to "next"), "backwards" to ("last" to "previous")).joinToString("") { (name, way) ->
        """
        int $name(vec2 p, float margin, int k) {
            int i = t_${way.first}(p, margin);
            for (int n = 0; n < k; n++) i = t_${way.second}(p, margin);
            return i;
        }
        """
    }

    private fun invocation(scene: Closures2D) = scene.pack().let { packed ->
        fun look(from: Int, to: Int): String {
            if (to - from == 1) return "return float(${packed[from].toDouble()});"
            val mid = (from + to) / 2
            return "if (at < $mid) { ${look(from, mid)} } else { ${look(mid, to)} }"
        }
        val text = scene.glsl().substringBefore("const int ${scene.name}_room") + "#endif\n"
        parseGlslShader(
            text.lines().filterNot { it.startsWith("layout(std430") }.joinToString("\n") {
                if (it.startsWith("float ${scene.name}_k(")) "float ${scene.name}_k(int at) { ${look(0, packed.size)} }" else it
            }.replace("int t_next(", "ivec2 at = ivec2(0);\nint t_next(").replace(Regex(", (in)?out ivec2 at\\)"), ")").replace(", at)", ")") + walks,
        ).newInvocation()
    }

    @Test
    fun `every drawing near a point is found, in order, from either end`() {
        val random = Random(11)
        var compared = 0
        for ((n, large) in listOf(0 to 0.0, 1 to 0.0, 7 to 0.5, 60 to 0.1, 250 to 0.02)) {
            val discs = discs(n, random, large)
            val scene = Closures2D("t", null).also { it.show(discs) }
            val gpu = invocation(scene)
            repeat(25) {
                // Some of these are well outside everything, where the nearest square is still the right one to ask.
                val x = (random.nextDouble() * 7 - 3.5).toFloat()
                val y = (random.nextDouble() * 5 - 2.5).toFloat()
                val margin = listOf(0.0, 0.03, 0.2, 1.7, 50.0)[it % 5]
                val want = discs.indices.filter { i -> discs[i].let { d -> !d.bounded || hypot(x - d.x, y - d.y) - d.r <= margin } }
                fun walk(which: String) = List(want.size + 1) { k ->
                    gpu.call(which, listOf(GlslValue.vec2(x, y), GlslValue.float(margin.toFloat()), GlslValue.int(k))).c[0].toInt()
                }
                assertEquals(want + -1, walk("forwards"), "$n discs at ($x, $y), margin $margin")
                assertEquals(want.reversed() + -1, walk("backwards"), "$n discs at ($x, $y), margin $margin, backwards")
                compared += want.size
            }
        }
        assertTrue(compared > 500, "only $compared drawings were found at all")
    }

    @Test
    fun `the nearest is the nearest`() {
        val random = Random(12)
        for (n in listOf(1, 5, 90, 300)) {
            val discs = discs(n, random, 0.05)
            val gpu = invocation(Closures2D("t", null).also { it.show(discs) })
            repeat(60) {
                val x = (random.nextDouble() * 7 - 3.5).toFloat()
                val y = (random.nextDouble() * 5 - 2.5).toFloat()
                val want = discs.minOf { hypot(x - it.x, y - it.y) - it.r }
                val got = gpu.call("t_nearest", listOf(GlslValue.vec2(x, y), GlslValue.int(0))).c[0]
                assertEquals(want, got.toDouble(), 1e-4, "$n discs at ($x, $y)")
            }
        }
    }

    @Test
    fun `most drawings are not looked at`() {
        val random = Random(13)
        val n = 4000
        val balls = FloatArray(n * 4) { if (it % 4 == 3) 0.02f else if (it % 4 == 2) 0f else random.nextFloat() * 2 }
        val index = ClosureIndex(2, balls)
        val finest = index.levels.first()
        val listed = finest.lists.count { it in 0 until n } / finest.starts.size.toDouble()
        assertTrue(listed < 30, "a square lists $listed of $n drawings")
        assertTrue(index.size < 60 * n, "${index.size} floats for $n drawings")
    }

    @Test
    fun `a still box is drawn once and a moving one every time`() {
        val scene = Closures2D("t", null)
        val box = Box("closures-still")
        var still = 0
        var moving = 0
        fun put(on: Box?, still: Boolean, count: () -> Unit) = scene.put(on, 0.0, still) {
            count()
            val at = vec(moving, 0)
            draw({ p -> length(p - at) - 0.1 }, flat(vec(1, 1, 1)), within = ball(at, 0.1))
        }
        put(box, true) { still++ }
        val first = scene.pack()
        assertTrue(first.contentEquals(scene.pack()))
        assertEquals(1, still)
        put(null, false) { moving++ }
        assertTrue(!scene.pack().contentEquals(scene.pack()), "the moving one moved")
        assertEquals(1 to 2, still to moving)
        put(box, true) { still++ }
        scene.pack()
        assertEquals(2, still, "running the box again draws it again")
    }

    @Test
    fun `a long list is taken apart by several threads and comes out the same`() {
        val random = Random(14)
        val discs = discs(3000, random, 0.0)
        val whole = Closures2D("t", null).also { it.show(discs) }.pack()
        // The same drawings from boxes too small to share out.
        val parts = Closures2D("t", null)
        discs.chunked(400).forEachIndexed { i, some ->
            parts.put(Box("closures-part-$i"), i.toDouble()) {
                for (d in some) {
                    val at = vec(d.x, d.y)
                    draw({ p -> length(p - at) - d.r }, flat(vec(1, 1, 1)), within = if (d.bounded) ball(at, d.r) else null)
                }
            }
        }
        assertTrue(whole.contentEquals(parts.pack()))
    }

    @Test
    fun `asking for more room keeps the scene`() {
        val box = Box("closures-room")
        val scene = box.closures2DHere("s", capacity = 100)
        assertSame(scene, box.closures2DHere("s", capacity = 100000))
        assertNotSame(scene, box.closures2DHere("s", binding = 55))
    }
}
