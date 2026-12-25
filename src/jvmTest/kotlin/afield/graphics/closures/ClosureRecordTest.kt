package afield.graphics.closures

import afield.document.graph.Box
import afield.graphics.shader.ShaderKind
import afield.graphics.shader.ShaderSPIRVUtils
import afield.lang.solidsl.Profile
import afield.lang.solidsl.SolidExpr
import afield.lang.solidsl.and
import afield.lang.solidsl.at
import afield.lang.solidsl.cuboid
import afield.lang.solidsl.cylinder
import afield.lang.solidsl.extruded
import afield.lang.solidsl.gyroid
import afield.lang.solidsl.minus
import afield.lang.solidsl.plus
import afield.lang.solidsl.repeated
import afield.lang.solidsl.rounded
import afield.lang.solidsl.shelled
import afield.lang.solidsl.smoothUnion
import afield.lang.solidsl.sphere
import afield.lang.solidsl.torus
import afield.lang.solidsl.turned
import afield.lang.stacksl.cpu.GlslValue
import afield.lang.stacksl.cpu.newInvocation
import afield.lang.stacksl.cpu.parseGlslShader
import afield.math.linalg.Vec2
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Closures sent to the GPU as records do what the closures do.
 *
 * The scene's generated GLSL is parsed and run by StackSL's CPU interpreter, in 32-bit floats, reading
 * the packed buffer as the GPU does: count, header, `switch`, then numbers. Each answer is compared with
 * the original lambda called on the JVM with the same point, a path that involves no GLSL and no
 * record.
 */
class ClosureRecordTest {
    private fun circle(c: Vec2, r: Double): (GVec2) -> GFloat = { p -> length(p - c) - r }

    private fun petal(angle: Double, reach: Double, width: Double): (GVec2) -> GFloat = { p ->
        val q = rotate(p, -angle)
        val half = width / 2
        max(length(q - vec(reach / 2, half)), length(q - vec(reach / 2, -half))) - reach / 2
    }

    /** A closure made of closures: the outer one captures the inner ones, and they are traced through. */
    private fun join(a: (GVec2) -> GFloat, b: (GVec2) -> GFloat, k: Double): (GVec2) -> GFloat = { p ->
        val x = a(p)
        val y = b(p)
        val h = saturate(0.5 + 0.5 * (y - x) / k)
        mix(y, x, h) - k * h * (1 - h)
    }

    private fun flower(n: Double, r: Double): (GVec2) -> GFloat = { p -> length(p) - r * (0.7 + 0.3 * cos(atan2(p.y, p.x) * n)) }

    private fun everything(a: Double): (GVec2) -> GFloat = { p ->
        val q = abs(p) * vec(1.5, 0.5) + vec(sin(p.x * a), cos(p.y / 2)) - 0.1
        val s = select(q.x gt q.y, fract(q.x), pow(abs(q.y) + 0.1, a))
        val t = select(q.x lt 0.3, exp(-s), sqrt(abs(s)) + sign(p.x) * floor(p.y * 3))
        t + smoothstep(-0.5, 0.75, p.x) * clamp(p.y, -0.2, 0.3) + mod(p.x, 0.37) + dot(normalize(p + 3.0), vec(0.2, 0.7)) + ln(abs(p.x) + 1) + tan(p.y / 4) - min(p.x, 0.1) * max(p.y, p.x) / 3
    }

    private val shades: List<(GVec2) -> GVec3> = listOf(
        flat(vec(0.9, 0.2, 0.4)),
        { p -> mix(vec(1.0, 0.5, 0.1), vec(0.1, 0.3, 0.9), saturate(length(p))) },
        { p -> vec(p, 0.5) * 0.3 + vec(0.1, 0.2, 0.3) },
    )

    /** [scene]'s GLSL, with its buffer replaced by a function that looks numbers up in [packed]. */
    private fun run(scene: ClosureScene<*>, packed: FloatArray) = parseGlslShader(readable(scene, packed)).newInvocation()

    private fun readable(scene: ClosureScene<*>, packed: FloatArray): String {
        fun look(from: Int, to: Int): String {
            if (to - from == 1) return "return float(${packed[from].toDouble()});"
            val mid = (from + to) / 2
            return "if (at < $mid) { ${look(from, mid)} } else { ${look(mid, to)} }"
        }
        // The interpreter has no arrays, so the two functions that take a list of found drawings, which come
        // last, are left out here. They choose which closures to call; shaderc compiles them below.
        val whole = scene.glsl()
        val text = whole.substringBefore("int ${scene.name}_along(").also { check(it.length < whole.length) } + "#endif\n"
        val buffer = text.lines().single { it.startsWith("layout(std430") }
        val read = text.lines().single { it.startsWith("float ${scene.name}_k(") }
        return text.replace(buffer, "").replace(read, "float ${scene.name}_k(int at) { ${look(0, packed.size)} }")
    }

    private fun close(expected: Double, got: Float, scale: Double) = abs(expected - got) <= 2e-4 * max(1.0, max(abs(expected), scale))

    @Test
    fun `the records give what the closures give`() {
        val random = Random(4)
        val closures = List(24) { circle(vec(random.nextDouble() - 0.5, random.nextDouble() - 0.5), random.nextDouble()) } +
            List(12) { petal(it * PI / 6, 0.6 + 0.02 * it, 0.3) } +
            List(6) { join(circle(vec(-0.2, 0.1 * it), 0.3), petal(it.toDouble(), 0.8, 0.4), 0.05 + 0.03 * it) } +
            List(5) { flower(3.0 + it, 0.6) } + List(4) { everything(1.2 + 0.3 * it) }
        val scene = Closures2D("t", null, binding = 56)
        scene.put(null, 0.0) { closures.forEachIndexed { i, c -> draw(c, shades[i % shades.size], opacity = i / 100.0) } }
        val packed = scene.pack()
        assertEquals(5 + 3, scene.tags, "five shapes and three shades, however many of each")
        val gpu = run(scene, packed)
        assertEquals(closures.size, gpu.call("t_count", emptyList()).c[0].toInt())
        var compared = 0
        repeat(120) {
            val x = random.nextDouble() * 4 - 2
            val y = random.nextDouble() * 4 - 2
            val p = GlslValue.vec2(x.toFloat(), y.toFloat())
            closures.forEachIndexed { i, c ->
                val at = doubleArrayOf(x.toFloat().toDouble(), y.toFloat().toDouble())
                val want = evaluate(c, *at)[0]
                val got = gpu.call("t_shape", listOf(GlslValue.int(i), p)).c[0]
                assertTrue(close(want, got, 0.0), "drawing $i at (${at.toList()}): the closure gives $want and its record $got")
                val colour = evaluate(shades[i % shades.size], *at)
                val shaded = gpu.call("t_shade", listOf(GlslValue.int(i), p)).c
                colour.forEachIndexed { j, v -> assertTrue(close(v, shaded[j], 0.0), "shade $i: $v and ${shaded[j]}") }
                compared++
            }
            val which = closures.indices.minBy { evaluate(closures[it], x.toFloat().toDouble(), y.toFloat().toDouble())[0] }
            val nearest = gpu.call("t_nearest", listOf(p, GlslValue.int(0))).c[0]
            assertTrue(close(evaluate(closures[which], x.toFloat().toDouble(), y.toFloat().toDouble())[0], nearest, 0.0))
        }
        println("$compared closures compared at 120 points, ${packed.size} floats, ${scene.tags} tags")
    }

    private fun solids(s: Double): List<SolidExpr> = listOf(
        sphere(1.0 * s), cuboid(2.0 * s, 1.0, 0.5), cylinder(2.0, 0.6 * s, 0.3), torus(1.2, 0.35 * s),
        (cuboid(2.0, 2.0 * s, 1.0) - cylinder(3.0, 0.4)).turned(30 * s, 40, 50),
        smoothUnion(sphere(0.8), cuboid(1.6, 0.4 * s, 0.4), k = 0.3 * s).at(0.3 * s, -0.4, 0.2),
        (gyroid(3.0 * s, 0.25) and cuboid(2.0, 2.0, 2.0)), sphere(0.3 * s).repeated(0.9, 0.9, 0.0, 1),
        cuboid(1.4, 1.0 * s, 0.6).rounded(0.2) + sphere(1.0).shelled(0.1 * s),
        Profile.star(5, 1.0 * s, 0.45).extruded(0.8), Profile.rect(2.0, 0.6 * s).extruded(2.0, twistDegrees = 90.0 * s),
    )

    @Test
    fun `solids of the same make share a shape, and their records give their distances`() {
        val scene = Closures3D("t", null, binding = 56)
        val all = solids(1.0) + solids(0.8) + solids(1.17)
        scene.put(null, 0.0) { all.forEach { draw(it, flat(vec(1.0, 1.0, 1.0))) } }
        val packed = scene.pack()
        assertEquals(solids(1.0).size + 1, scene.tags)
        solids(1.0).zip(solids(0.8)).forEach { (a, b) -> assertEquals(a.toRecord().shape, b.toRecord().shape) }
        val gpu = run(scene, packed)
        val random = Random(5)
        repeat(100) {
            val at = DoubleArray(3) { (random.nextDouble() * 4 - 2).toFloat().toDouble() }
            val p = GlslValue.vec3(at[0].toFloat(), at[1].toFloat(), at[2].toFloat())
            all.forEachIndexed { i, solid ->
                val want = evaluate<GVec3>({ solid.distance(it) }, *at)[0]
                val got = gpu.call("t_shape", listOf(GlslValue.int(i), p)).c[0]
                assertTrue(close(want, got, 0.0), "$solid at ${at.toList()}: $want and $got")
            }
        }
    }

    @Test
    fun `moving, adding, dropping and reordering keep the GLSL, a new shape changes it`() {
        var list = listOf(circle(vec(0.1, 0.2), 0.3), petal(0.5, 0.8, 0.2))
        val scene = Closures2D("t", null, binding = 56)
        scene.put(null, 0.0) { list.forEach { draw(it, flat(vec(1.0, 0.0, 0.0))) } }
        val first = scene.pack()
        val text = scene.glsl()
        list = listOf(petal(1.5, 0.4, 0.3), circle(vec(0.0, 0.0), 0.3), petal(2.5, 0.4, 0.3), circle(vec(0.7, 0.7), 0.1))
        assertTrue(!first.contentEquals(scene.pack()))
        assertEquals(text, scene.glsl())
        list = listOf(flower(5.0, 0.4))
        scene.pack()
        assertNotEquals(text, scene.glsl())
    }

    @Test
    fun `what Kotlin decides is part of the shape and what it computes is not`() {
        fun ring(r: Double): (GVec2) -> GFloat = { p -> if (r > 1) abs(length(p) - r) - 0.1 else length(p) - r }
        assertEquals(recordOf(ring(0.2)).shape, recordOf(ring(0.9)).shape)
        assertNotEquals(recordOf(ring(0.9)).shape, recordOf(ring(1.1)).shape)
        fun twice(r: Double): (GVec2) -> GFloat = { p -> length(p) - 2 * r }
        assertEquals(recordOf(ring(0.5)).shape, recordOf(twice(0.5)).shape, "2 * r is one number by the time it meets p")
        assertEquals(listOf(1.0), recordOf(twice(0.5)).values.toList())
        // Equal numbers stay apart, or two circles would have different shapes when a centre is on the diagonal.
        assertEquals(recordOf(circle(vec(0.5, 0.5), 0.5)).shape, recordOf(circle(vec(0.1, 0.2), 0.3)).shape)
        assertEquals(3, recordOf(circle(vec(0.5, 0.5), 0.5)).values.size)
    }

    @Test
    fun `a block that throws keeps the last drawings`() {
        var broken = false
        val scene = Closures2D("t", Box("closures-owner"), binding = 56)
        scene.put(null, 0.0) {
            draw(circle(vec(0.0, 0.0), 0.3), flat(vec(1.0, 0.0, 0.0)))
            if (broken) error("not today")
        }
        val before = scene.pack()
        broken = true
        assertTrue(before.contentEquals(scene.pack()))
    }

    @Test
    fun `boxes draw into the scene of a box above them, in order, while they are connected`() {
        val owner = Box("closures-owner")
        val front = Box("closures-front")
        val back = Box("closures-back")
        // The edge sets themselves: Box.connect also wants a live session.
        fun join(child: Box) { owner.children.add(child); child.parents.add(owner) }
        fun part(child: Box) { owner.children.remove(child); child.parents.remove(owner) }
        join(front)
        join(back)
        val scene = owner.closures2DHere("garden")
        assertSame(scene, owner.closures2DHere("garden"), "running the box again keeps the scene")
        front.drawInto(scene, order = 2) { draw(circle(vec(0.0, 0.0), 0.3), shades[0], opacity = 0.75) }
        back.drawInto(scene, order = 1) { draw(petal(0.5, 0.8, 0.2), shades[0], opacity = 0.25) }
        fun opacities() = scene.pack().let { k -> List(k[0].toInt()) { k[1 + it * ClosureScene.HEADER + 4] } }
        assertEquals(listOf(0.25f, 0.75f), opacities())
        part(back)
        assertEquals(listOf(0.75f), opacities())
        join(back)
        assertEquals(listOf(0.25f, 0.75f), opacities())
        assertEquals(scene.glsl(), closuresIncludeSource(front, "garden"), "a box beneath finds the scene by name")

        val table = owner.closures3DHere("table", binding = 55)
        front.drawInto(table) { draw(sphere(0.5), flat(vec(1.0, 1.0, 1.0))) }
        assertEquals(1f, table.pack()[0])
    }

    @Test
    fun `shaderc compiles the include`() {
        val flat = Closures2D("flat", null, binding = 56)
        flat.put(null, 0.0) { listOf(circle(vec(0.1, 0.2), 0.3), petal(0.5, 0.8, 0.2), everything(1.3), flower(5.0, 0.4)).forEach { c -> shades.forEach { draw(c, it) } } }
        val deep = Closures3D("deep", null, binding = 55)
        deep.put(null, 0.0) { solids(1.0).forEach { draw(it, flat(vec(1.0, 1.0, 1.0))) } }
        flat.pack(); deep.pack()
        val source = "#version 450\n${flat.glsl()}\n${deep.glsl()}\nlayout(location = 0) out vec4 c;\nvoid main() { int w; float d = deep_nearest(gl_FragCoord.xyz, w); c = vec4(flat_shade(1, gl_FragCoord.xy) * flat_shape(2, gl_FragCoord.xy), d); }\n"
        val spirv = ShaderSPIRVUtils.compileShader("closures.frag", source, ShaderKind.FRAGMENT_SHADER)
        assertTrue((spirv.bytecode()?.remaining() ?: 0) > 0)
    }
}
