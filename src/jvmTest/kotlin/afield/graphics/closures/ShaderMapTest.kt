package afield.graphics.closures

import afield.document.graph.Box
import afield.examples.four.mapCases
import afield.geometry.conformal.PlanarMesh
import afield.geometry.conformal.harmonicMap
import afield.geometry.marbling.Comb
import afield.geometry.marbling.Drop
import afield.geometry.marbling.MarblingMap
import afield.geometry.marbling.MarblingSequence
import afield.geometry.marbling.Stylus
import afield.geometry.marbling.marbling
import afield.geometry.path.FLine
import afield.geometry.path.MapPoint
import afield.geometry.path.PlaneMap
import afield.geometry.path.complexMap
import afield.geometry.path.planeMap
import afield.geometry.path.through
import afield.geometry.spatial.transportDensity
import afield.graphics.render.circle
import afield.graphics.shader.ShaderKind
import afield.graphics.shader.ShaderSPIRVUtils
import afield.graphics.shader.macro_moduleHere
import afield.lang.solidsl.repeated
import afield.lang.solidsl.sphere
import afield.lang.stacksl.cpu.GlslInvocation
import afield.lang.stacksl.cpu.GlslType
import afield.lang.stacksl.cpu.GlslValue
import afield.lang.stacksl.cpu.newInvocation
import afield.lang.stacksl.cpu.parseGlslShader
import afield.math.linalg.Complexd
import afield.math.linalg.Vec4
import afield.math.linalg.div
import afield.math.linalg.minus
import afield.math.linalg.vec
import afield.media.image.Affine2D
import afield.media.image.Img
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * [ShaderMap]'s GLSL agrees with the Kotlin maps it was made from.
 *
 * The include is parsed and run by StackSL's CPU interpreter in 32-bit floats, over the packed buffer. `PlaneMapGpuSmoke` runs the
 * same cases on a real GPU.
 */
class ShaderMapTest {
    private fun shader(map: PlaneMap): ShaderMap = ShaderMap("t", null, 1 shl 20, 57) { map }

    /** [glsl] of a map over [packed], where the interpreter can read it: it has neither buffers nor bits. */
    private fun run(map: ShaderMap, packed: FloatArray): GlslInvocation {
        fun look(from: Int, to: Int): String {
            if (to - from == 1) return "return float(${packed[from].toDouble()});"
            val mid = (from + to) / 2
            return "if (at < $mid) { ${look(from, mid)} } else { ${look(mid, to)} }"
        }
        var text = map.glsl()
        fun swap(line: String, with: String) {
            check(line in text) { "no longer in the include: $line" }
            text = text.replace(line, with)
        }
        swap(text.lines().single { it.startsWith("layout(std430") }, "")
        swap("return t_records.k[at];", look(0, packed.size))
        swap("uvec2 b = floatBitsToUint(q) & 0x7f800000u;", "")
        swap("return b.x != 0x7f800000u && b.y != 0x7f800000u;", "return !(any(isnan(q)) || any(isinf(q)));")
        return parseGlslShader(text).newInvocation()
    }

    /** What `t_pull` or `t_push` did: null for false, else p and the columns of d, which began as the identity. */
    private fun GlslInvocation.moved(function: String, x: Float, y: Float): FloatArray? {
        val args = mutableListOf(GlslValue.vec2(x, y), GlslValue(GlslType.MAT2, floatArrayOf(1f, 0f, 0f, 1f)))
        val ok = callInOut(function, args).asBool
        // the version without slopes has to say the same thing
        val plain = mutableListOf(GlslValue.vec2(x, y))
        assertEquals(ok, callInOut(function, plain).asBool)
        if (ok) assertEquals(args[0].c.toList(), plain[0].c.toList())
        return if (ok) args[0].c + args[1].c else null
    }

    /** The same from Kotlin, in doubles. */
    private fun PlaneMap.moved(forwards: Boolean, x: Double, y: Double): DoubleArray? {
        val there = if (forwards) this else reversed()
        val a = MapPoint(x, y, 1.0, 0.0).also { there.push(it) }
        val b = MapPoint(x, y, 0.0, 1.0).also { there.push(it) }
        return doubleArrayOf(a.x, a.y, a.dx, a.dy, b.dx, b.dy).takeIf { a.x.isFinite() && a.y.isFinite() }
    }

    @Test
    fun `the shader's steps go where the maps go`() {
        val random = Random(7)
        println("| map | points | worst, in ulps of the size moved | worst slope | nothing there | disagree on that |")
        for (case in mapCases()) {
            val scene = shader(case.map)
            scene.pack(case.map)
            val packed = scene.whole()
            val gpu = run(scene, packed)
            for (forwards in listOf(false, true)) {
                if (forwards && packed[2] < 0f) continue
                var worst = 0.0
                var slope = 0.0
                var none = 0
                var differ = 0
                val points = if (scene.steps > 20) 800 else 3000
                repeat(points) {
                    val x = (case.from + random.nextDouble() * case.size).toFloat()
                    val y = (case.from + random.nextDouble() * case.size).toFloat()
                    val want = case.map.moved(forwards, x.toDouble(), y.toDouble())
                    val got = gpu.moved(if (forwards) "t_push" else "t_pull", x, y)
                    if (want == null) none++
                    if ((want == null) != (got == null)) {
                        differ++
                        return@repeat
                    }
                    if (want == null || got == null) return@repeat
                    val way = if (forwards) case.map else case.map.reversed()
                    val error = case.compare(way, x.toDouble(), y.toDouble(), DoubleArray(6) { got[it].toDouble() })
                    worst = max(worst, error.ulps)
                    slope = max(slope, error.slope)
                }
                println("| ${case.name}, ${if (forwards) "push" else "pull"} | $points | %.1f | %.1e | $none | $differ |".format(worst, slope))
                val steps = scene.steps
                assertTrue(worst < 40 + 8 * steps, "${case.name}: $worst")
                assertTrue(slope < 2e-2, "${case.name}: slope $slope")
                assertTrue(differ <= points / 400, "${case.name}: $differ of $points disagree on whether there is anything there")
            }
        }
    }

    @Test
    fun `the slope of a closure is exact`() {
        val everything = gpuMap { p ->
            val q = abs(p) * vec(1.5, 0.5) + vec(sin(p.x * 1.3), cos(p.y / 2)) - 0.1
            val s = select(q.x gt q.y, fract(q.x), pow(abs(q.y) + 0.1, 1.7))
            val t = select(q.x lt 0.3, exp(-s), sqrt(abs(s) + 0.01) + sign(p.x) * floor(p.y * 3))
            val u = smoothstep(-0.5, 0.75, p.x) * clamp(p.y, -0.2, 0.3) + mod(p.x, 0.37) + dot(normalize(p + 3.0), vec(0.2, 0.7))
            val v = ln(abs(p.x) + 1) + tan(p.y / 4) - min(p.x, 0.1) * max(p.y, p.x) / 3
            vec(mix(t, u, saturate(v)) / (length(p) + 1), atan2(v, u + 3) + pow(q + 1, 1.5).x) + rotate(p, 0.4) * min(q, 0.7)
        } as GpuMap
        val closure = everything.forwards!!
        val shape = recordOf(closure).shape
        assertTrue(SlopedShape.of(shape) != null, "every function a closure can call has a slope")
        val gpu = shader(everything.reversed()).let { run(it, it.pack(everything.reversed())) }
        val random = Random(3)
        var worst = 0.0
        var corners = 0
        repeat(2000) {
            val x = (random.nextDouble() * 4 - 2).toFloat()
            val y = (random.nextDouble() * 4 - 2).toFloat()
            val exact = everything.moved(true, x.toDouble(), y.toDouble())!!
            fun at(dx: Double, dy: Double) = evaluate(closure, x + dx, y + dy)
            val h = 1e-6
            val a = at(h, 0.0)
            val b = at(-h, 0.0)
            val c = at(0.0, h)
            val d = at(0.0, -h)
            val measured = listOf(a[0] - b[0], a[1] - b[1], c[0] - d[0], c[1] - d[1]).map { it / (2 * h) }
            // Where the two sides differ, h away, there is a corner or a jump between the neighbours and no slope to measure.
            val here = at(0.0, 0.0)
            val corner = listOf(a[0] + b[0] - 2 * here[0], a[1] + b[1] - 2 * here[1], c[0] + d[0] - 2 * here[0], c[1] + d[1] - 2 * here[1])
            if (corner.any { abs(it) / h > 1e-3 }) {
                corners++
                return@repeat
            }
            worst = max(worst, (0..3).maxOf { abs(measured[it] - exact[2 + it]) / (1 + abs(exact[2 + it])) })
            val shaded = gpu.moved("t_pull", x, y)!!
            val apart = (2..5).maxOf { abs(shaded[it] - exact[it]) }
            assertTrue(apart < 2e-2 * (1 + (2..5).maxOf { abs(exact[it]) }), "$apart at $x, $y")
        }
        println("worst difference from a central difference: $worst, with $corners of 2000 on a corner")
        assertTrue(worst < 1e-6)
        assertTrue(corners < 10)
    }

    private fun circle() = FLine().circle(200, 200, 120)

    @Test
    fun `a map a shader cannot run says so`() {
        val hidden = planeMap(inverse = { it }) { it }
        assertTrue("gpuMap" in assertFailsWith<UnsupportedOperationException> { shader(hidden).pack(hidden) }.message!!)
        val oneWay = gpuMap { p -> p * 2 }
        assertTrue("inverse" in assertFailsWith<UnsupportedOperationException> { shader(oneWay).pack(oneWay) }.message!!)
        // the other way round it runs backwards, which is all a pixel needs
        assertTrue(shader(oneWay).pack(oneWay.reversed())[2] < 0f, "and has no way forwards")
    }

    @Test
    fun `moving numbers and adding steps leave the shader's text alone, and a new closure does not`() {
        var size = 1.0
        val ripple = gpuMap(inverse = { p -> vec(p.x, p.y - size * sin(p.x)) }) { p -> vec(p.x, p.y + size * sin(p.x)) }
        val bath = ArrayList<MarblingMap>()
        val scene = shader(ripple)
        val first = scene.pack(ripple then MarblingSequence(bath))
        val text = scene.glsl()
        size = 2.0
        bath += Comb(vec(0, 30), 20.0)
        bath += Drop(vec(3, 4), 5.0)
        bath += Stylus(listOf(vec(0, 0), vec(100, 40)))
        val second = scene.pack(ripple then MarblingSequence(bath) then Affine2D.rotation(0.3))
        assertTrue(second.size > first.size)
        assertEquals(text, scene.glsl())
        scene.pack(gpuMap(inverse = { p -> p + 1 }) { p -> p - 1 })
        assertNotEquals(text, scene.glsl())
    }

    @Test
    fun `a map longer than its buffer is written whole`() {
        // forty long drags across the painting, which is past the 65,536 floats a buffer starts with
        val drags = MarblingSequence(List(40) { i -> Stylus(listOf(vec(20, 15 * i), vec(520, 15 * i + 8)), radius = 22.0) })
        val scene = ShaderMap("t", null, 65536, 57) { drags }
        val whole = scene.pack(drags)
        println("40 drags take ${whole.size} floats")
        assertTrue(whole.size > 65536)
        assertEquals(whole.size, whole[3].toInt(), "the last list of steps ends inside what was written")
        val gpu = run(scene, whole)
        for ((x, y) in listOf(100f to 95f, 260f to 305f, 505f to 590f)) {
            val want = drags.moved(false, x.toDouble(), y.toDouble())!!
            val got = gpu.moved("t_pull", x, y)!!
            assertTrue(hypot(got[0] - want[0], got[1] - want[1]) < 0.05, "at $x, $y: ${got.toList()} and ${want.toList()}")
        }
    }

    @Test
    fun `a picture's grid lies before the steps, once however often it is used`() {
        val small = { seed: Int -> transportDensity(Img.generate(12, 10) { x, y -> 1f + ((x * 7 + y * 5 + seed) % 11) / 20f }) }
        val one = small(1)
        val two = small(2)
        val scene = shader(one)
        scene.pack(one)
        val grid = 2 * 16 * 14
        assertEquals(4 + 2 * 11, scene.packed.size, "a step each way, and the grid apart")
        assertEquals(grid + scene.packed.size, scene.whole().size)
        assertEquals(grid + 4, scene.whole()[0].toInt())
        // the grid stays where it is when steps are added, which is what lets it be written once
        val before = scene.whole().copyOfRange(4, 4 + grid)
        scene.pack(one.partWay(0.3) then Comb(vec(0, 3), 4.0) then one.reversed())
        assertContentEquals(before, scene.whole().copyOfRange(4, 4 + grid))
        assertEquals(grid + scene.packed.size, scene.whole().size)
        scene.pack(one then two)
        assertEquals(2 * grid + scene.packed.size, scene.whole().size)
    }

    @Test
    fun `a mesh that moves leaves its triangles where they are in the buffer`() {
        val mesh = PlanarMesh.grid(5)
        fun bent(by: Double) = harmonicMap(mesh, mesh.boundaryIdentity() + (mesh.nearest(0.4, 0.4) to doubleArrayOf(0.4 + by, 0.4)))
        val picture = transportDensity(Img.generate(12, 10) { x, y -> 1f + ((x * 7 + y * 5) % 11) / 20f })
        val first = bent(0.1)
        val scene = shader(first)
        // the mesh comes first in the map, and still last in the buffer, where a change of size moves nothing else
        scene.pack(first then picture)
        val still = mesh.corners.size + mesh.finder.numbers.size + picture.steps.size
        val before = scene.whole()
        scene.pack(bent(0.35) then Comb(vec(0, 1), 4.0) then picture)
        val after = scene.whole()
        assertContentEquals(before.copyOfRange(4, 4 + still), after.copyOfRange(4, 4 + still))
        assertNotEquals(before.copyOfRange(4 + still, before.size).toList(), after.copyOfRange(4 + still, after.size).toList())
        // the same mesh moved in two ways shares what does not move
        scene.pack(first then bent(0.2))
        assertEquals(4 + mesh.corners.size + mesh.finder.numbers.size + first.there.numbers.size + bent(0.2).there.numbers.size, scene.whole().size - scene.packed.size + 4)
    }

    @Test
    fun `a map too long for any buffer leaves the last one`() {
        val drop = Drop(vec(3, 4), 5.0)
        val scene = shader(drop)
        val whole = scene.pack(drop)
        assertFailsWith<IllegalArgumentException> { scene.pack(MarblingSequence(List(900_000) { drop })) }
        assertSame(whole, scene.packed, "what the shader reads is still the last map that worked")
    }

    @Test
    fun `lines follow a captured number as it changes`() {
        var size = 0.0
        val map = gpuMap { p -> vec(p.x + size * sin(p.y / 20), p.y) }
        val straight = circle().through(map)
        size = 30.0
        val bent = circle().through(map)
        assertTrue(bent.nodes.size > straight.nodes.size, "${bent.nodes.size} and ${straight.nodes.size}")
    }

    @Test
    fun `gpuComplexMap is complexMap`() {
        val w = Complexd(0.4, -0.7)
        val pairs: List<Pair<PlaneMap, PlaneMap>> = listOf(
            complexMap { z -> z * z + w } to gpuComplexMap { z -> z * z + w },
            complexMap { z -> 1 / z } to gpuComplexMap { z -> 1 / z },
            complexMap { z -> (z - 1) / (z + 1) } to gpuComplexMap { z -> (z - 1) / (z + 1) },
            complexMap { z -> z.exp() * w } to gpuComplexMap { z -> w * z.exp() },
            complexMap { z -> (2 - z).ln() / w } to gpuComplexMap { z -> (2 - z).ln() / w },
            complexMap { z -> z.sin() + z.cos() } to gpuComplexMap { z -> z.sin() + z.cos() },
            complexMap { z -> z.sqrt() - z.conj } to gpuComplexMap { z -> z.sqrt() - z.conj },
            complexMap { z -> z.pow(3) + z.pow(w) } to gpuComplexMap { z -> z.pow(3) + z.pow(w) },
            complexMap { z -> -z * z.abs + z.arg } to gpuComplexMap { z -> -z * z.abs + z.arg },
        )
        val random = Random(2)
        for ((i, pair) in pairs.withIndex()) repeat(200) {
            val at = MapPoint(random.nextDouble() * 3 - 1.5, random.nextDouble() * 3 - 1.5, 0.6, 0.8)
            val a = MapPoint(at.x, at.y, at.dx, at.dy).also { pair.first.push(it) }
            val b = MapPoint(at.x, at.y, at.dx, at.dy).also { pair.second.push(it) }
            assertTrue(hypot(a.x - b.x, a.y - b.y) < 1e-9 * (1 + hypot(a.x, a.y)), "formula $i at ${at.x}, ${at.y}")
            assertTrue(hypot(a.dx - b.dx, a.dy - b.dy) < 1e-4 * (1 + hypot(a.dx, a.dy)), "slope of formula $i at ${at.x}, ${at.y}")
        }
    }

    @Test
    fun `the ink on a bath is the ink raster finds`() {
        val word = FLine().circle(150, 140, 45).also { it.circle(150, 140, 20) }
        val bath = marbling(300, 300) {
            sprinkle(40, radius = 20, colors = listOf(vec(0.9, 0.1, 0.1, 1.0), vec(0.1, 0.1, 0.9, 1.0)), seed = 2)
            comb(vec(0, 40), spacing = 30)
            ink(word, vec(0.0, 1.0, 0.0, 1.0))
            swirl(140, 150, angle = 1.5, radius = 60)
            drop(80, 90, 25, vec(1.0, 1.0, 0.0, 1.0))
        }
        val map = MarblingSequence(bath.steps)
        val scene = shader(map)
        val gpu = run(scene, scene.pack(map))
        val sheet = bath.raster(300, samples = 1)
        var mixed = 0
        var paper = 0
        val random = Random(6)
        repeat(1500) {
            val i = random.nextInt(300)
            val j = random.nextInt(300)
            // a hundredth of a pixel wide, so that almost nothing is on an edge
            val args = mutableListOf(GlslValue.vec2(i + 0.5f, j + 0.5f), GlslValue(GlslType.MAT2, floatArrayOf(0.01f, 0f, 0f, 0.01f)))
            val ink = gpu.callInOut("t_ink", args).c
            if (ink[3] > 0.001f && ink[3] < 0.999f) {
                mixed++
                return@repeat
            }
            if (ink[3] == 0f) paper++
            val want = if (ink[3] == 0f) bath.paper else vec(ink[0], ink[1], ink[2], 1f)
            val got = Vec4(sheet.data[3 * (300 * j + i)], sheet.data[3 * (300 * j + i) + 1], sheet.data[3 * (300 * j + i) + 2], 1f)
            assertTrue(want.distance(got) < 1e-3, "at $i, $j: the shader gives $want and raster $got")
        }
        println("$mixed of 1500 pixels on an edge, $paper on the paper")
        assertTrue(mixed < 30 && paper in 100..1400)
    }

    @Test
    fun `a closure around a solid falls back on differences`() {
        val beads = sphere(0.3).repeated(0.9, 0.9, 0.0, 1)
        val map = gpuMap(inverse = { p -> p * (1 + beads.distance(vec(p, 0.1)) * 0.2) }) { p -> p * (1 + beads.distance(vec(p, 0.1)) * 0.2) }
        val scene = shader(map)
        val gpu = run(scene, scene.pack(map))
        val random = Random(9)
        repeat(300) {
            val x = (random.nextDouble() * 2 - 1).toFloat()
            val y = (random.nextDouble() * 2 - 1).toFloat()
            val want = map.moved(false, x.toDouble(), y.toDouble())!!
            val got = gpu.moved("t_pull", x, y)!!
            assertTrue((0..1).all { abs(want[it] - got[it]) < 1e-5 })
        }
    }

    @Test
    fun `boxes find a map above them, and shaderc compiles all of it`() {
        val owner = Box("maps-owner")
        val below = Box("maps-below")
        owner.children.add(below)
        below.parents.add(owner)
        val warp = owner.mapHere("warp") { Comb(vec(0, 30), 20.0) }
        assertSame(warp, owner.mapHere("warp") { mapCases().map { it.map }.reduce { a, b -> a then b } }, "running the box again keeps the map")
        val source = mapsIncludeSource(below, "warp")
        assertEquals(warp.glsl(), source)
        assertEquals(1, warp.compiles)
        assertFailsWith<IllegalStateException> { mapsIncludeSource(owner, "weft") }
        // a map that cannot be used leaves the one before it running
        assertFailsWith<UnsupportedOperationException> { owner.mapHere("warp") { planeMap { it } } }
        assertEquals(source, warp.glsl())
        val main = "layout(location = 0) out vec4 c;\nvoid main() {\n    vec2 p = gl_FragCoord.xy;\n    mat2 d = mat2(1.0);\n" +
            "    vec4 ink = warp_ink(p, d);\n    bool a = warp_pull(p, d);\n    bool b = warp_pull(p);\n    bool e = warp_push(p, d);\n    bool f = warp_push(p);\n" +
            "    c = ink + vec4(p, a && b && e && f ? 1.0 : 0.0, d[0].x);\n}\n"
        val spirv = ShaderSPIRVUtils.compileShader("maps.frag", "#version 450\n$source\n$main", ShaderKind.FRAGMENT_SHADER)
        assertTrue((spirv.bytecode()?.remaining() ?: 0) > 0)
    }

    @Test
    fun `a box beneath a map that has not been made can still set what its shader pushes`() {
        val owner = Box("maps-later")
        val below = Box("maps-later-below")
        owner.children.add(below)
        below.parents.add(owner)
        val head = "#version 450\n#include \"maps/warp\"\nlayout(push_constant) uniform Push { vec4 view; } pc;\n"
        val tail = "layout(location = 0) out vec4 c;\nvoid main() { vec2 p = pc.view.xy; mat2 d = mat2(1.0); c = warp_ink(p, d); }\n"
        below.setPropertyRaw("fragment", head + tail)
        fun declared() = below.macro_moduleHere(listOf("{ }"))!!.preambleAfterImports.orEmpty()
        val shown = HashMap<String, Any?>()
        below.output.errorProxy = { message, property, _ -> shown[property] = message }

        assertTrue("var Mesh.view by" in declared(), "the box's own code can say sheet.view = …")
        assertTrue("there is no map called 'warp'" in shown["fragment"].toString(), "and the missing map is still an error: $shown")

        owner.mapHere("warp") { Comb(vec(0, 30), 20.0) }
        assertTrue("var Mesh.view by" in declared())
        assertTrue(shown.values.all { it == null }, "with the map there, nothing is wrong: $shown")

        // a mistake of the shader's own is not covered up
        below.setPropertyRaw("fragment", head.replace("maps/warp", "maps/weft") + tail.replace("warp_ink(p, d)", "vec3(1.0)"))
        assertTrue("Mesh.view" !in declared())
    }
}
