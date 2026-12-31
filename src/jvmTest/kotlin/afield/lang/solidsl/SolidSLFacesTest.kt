package afield.lang.solidsl

import afield.graphics.shader.ShaderKind
import afield.graphics.shader.ShaderSPIRVUtils
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The names [faces] gives are checked against readings that do not share its code: [only] walks the expression along a
 * name and evaluates that leaf's ordinary field, and a finite difference of [toField3] gives the direction the surface faces.
 */
class SolidSLFacesTest {

    // ---- an independent reading of a name ----------------------------------------------------

    /** The field this solid would have if every boolean took the child [leaf] is in. */
    private fun only(e: SolidExpr, leaf: String): Field3 {
        val rest = leaf.removePrefix(e.nodeName()).removePrefix("/")
        fun step(k: String) = rest.removePrefix("$k/")
        fun i() = rest.substringBefore('/').toInt()
        return when (e) {
            is SolidExpr.Union -> only(e.children[i()], step("${i()}"))
            is SolidExpr.Intersect -> only(e.children[i()], step("${i()}"))
            is SolidExpr.Difference -> only(e.children[i()], step("${i()}")).let { f -> if (i() == 0) f else Field3 { x, y, z -> -f.at(x, y, z) } }
            is SolidExpr.SmoothUnion -> if (rest.startsWith("a/")) only(e.a, step("a")) else only(e.b, step("b"))
            is SolidExpr.SmoothDifference -> if (rest.startsWith("a/")) only(e.a, step("a")) else only(e.b, step("b")).let { f -> Field3 { x, y, z -> -f.at(x, y, z) } }
            is SolidExpr.Round -> only(e.child, rest).let { f -> Field3 { x, y, z -> f.at(x, y, z) - e.radius } }
            is SolidExpr.Shell -> only(e.child, rest).let { f -> Field3 { x, y, z -> abs(f.at(x, y, z)) - e.thickness } }
            is SolidExpr.Translate, is SolidExpr.Rotate, is SolidExpr.Scale, is SolidExpr.Mirror, is SolidExpr.Fold, is SolidExpr.Repeat ->
                moveField(e, only(e.children().single(), rest))
            // An end alone, by making the profile so big that its walls are nowhere near; a wall alone, by putting the ends
            // out of reach. A twist or a taper is over the height, so those walls keep their ends: see [keepsEnds].
            is SolidExpr.Extrude -> when {
                rest.isEmpty() -> e.copy(profile = Profile.Rect(1e6, 1e6)).toField3()
                keepsEnds(e) -> e.copy(profile = only(e.profile, rest.removePrefix("profile/"))).toField3()
                else -> e.copy(profile = only(e.profile, rest.removePrefix("profile/")), height = 1e6).toField3().let { f -> Field3 { x, y, z -> f.at(x, y, z + 5e5) } }
            }
            is SolidExpr.Revolve -> if (rest.isEmpty()) e.copy(profile = Profile.Rect(1e6, 1e6)).toField3() else e.copy(profile = only(e.profile, rest.removePrefix("profile/")), degrees = 360.0).toField3()
            else -> e.toField3()
        }
    }

    private fun keepsEnds(e: SolidExpr): Boolean = if (e is SolidExpr.Extrude) e.twistDegrees != 0.0 || e.scaleTop != 1.0 else e.children().any(::keepsEnds)

    /** A profile with every boolean replaced by the child on the way to [leaf]; a subtracted child is `everything - child`. */
    private fun only(p: Profile, leaf: String): Profile {
        val rest = leaf.removePrefix(p.nodeName()).removePrefix("/")
        fun i() = rest.substringBefore('/').toInt()
        fun next(c: List<Profile>) = only(c[i()], rest.substringAfter('/'))
        return when (p) {
            is Profile.Union -> next(p.children)
            is Profile.Intersect -> next(p.children)
            is Profile.Difference -> next(p.children).let { if (i() == 0) it else Profile.Difference(listOf(Profile.Rect(1e6, 1e6), it)) }
            is Profile.Offset -> p.copy(child = only(p.child, rest))
            is Profile.Translate -> p.copy(child = only(p.child, rest))
            is Profile.Rotate -> p.copy(child = only(p.child, rest))
            is Profile.Scale -> p.copy(child = only(p.child, rest))
            is Profile.Fold -> p.copy(child = only(p.child, rest))
            is Profile.Repeat -> p.copy(child = only(p.child, rest))
            else -> p
        }
    }

    private fun gradient(f: Field3, p: DoubleArray, h: Double = 1e-6) = doubleArrayOf(
        (f.at(p[0] + h, p[1], p[2]) - f.at(p[0] - h, p[1], p[2])) / (2 * h),
        (f.at(p[0], p[1] + h, p[2]) - f.at(p[0], p[1] - h, p[2])) / (2 * h),
        (f.at(p[0], p[1], p[2] + h) - f.at(p[0], p[1], p[2] - h)) / (2 * h),
    )

    private fun DoubleArray.length() = sqrt(sumOf { it * it })

    /** Points where [f] is zero, by bisecting random segments that change sign. A jump in a repeat's field is not one. */
    private fun surface(f: Field3, r: Random, tries: Int, reach: Double): List<DoubleArray> = List(tries) {
        fun any() = DoubleArray(3) { (r.nextDouble() * 2 - 1) * reach }
        var a = any(); var b = any()
        if (f.at(a[0], a[1], a[2]) * f.at(b[0], b[1], b[2]) >= 0) return@List null
        val low = f.at(a[0], a[1], a[2]) < 0
        repeat(60) {
            val m = DoubleArray(3) { i -> (a[i] + b[i]) / 2 }
            if ((f.at(m[0], m[1], m[2]) < 0) == low) a = m else b = m
        }
        a.takeIf { abs(f.at(a[0], a[1], a[2])) < 1e-9 }
    }.filterNotNull()

    private fun reachOf(e: SolidExpr): Double =
        e.bounds()?.let { b -> max(b.min.length(), b.max.length()).toDouble() * 0.8 }?.coerceIn(0.3, 8.0) ?: 2.5

    private data class Tree(val seed: Long, val e: SolidExpr, val points: List<DoubleArray>)

    private val trees: List<Tree> by lazy {
        (0 until 2500L).map { it * 7919 + 20261231 }.mapNotNull { seed ->
            val dice = Dice(seed)
            val e = dice.solid(1 + dice.r.nextInt(3))
            Tree(seed, e, surface(e.toField3(), Random(seed), 60, reachOf(e))).takeIf { it.points.isNotEmpty() }
        }
    }

    // ---- the properties ----------------------------------------------------------------------

    @Test
    fun `on random solids the named leaf makes the surface, and its rival does not`() {
        var sharp = 0; var blends = 0; var flips = 0; var facing = 0
        val wrong = mutableListOf<String>()
        for ((seed, e, points) in trees) {
            val faces = e.faces()
            for (p in points) {
                val name = faces.nearest(p[0], p[1], p[2]) ?: error("seed $seed: no name on the surface of $e")
                val at = "seed $seed at ${p.toList()} on $e: $name"
                assertEquals(1.0, name.shares.sumOf { it.share }, 1e-9, at)
                assertTrue(name.margin >= 0, at)
                assertEquals(0.0, name.value, 1e-8, at)
                if (name.isBlend) { blends++; continue }
                sharp++
                assertEquals(0.0, only(e, name.face.leaf).at(p[0], p[1], p[2]), 1e-7, "the leaf is not at the surface, $at")
                assertEquals(0.0, faces.fieldOf(name.face).at(p[0], p[1], p[2]), 1e-7, "the face is not at the surface, $at")

                // the wrong name is wrong by at least the margin it lost by
                val rival = name.rival
                val told = rival != null && !(keepsEnds(e) && rival.leaf.startsWith("${name.face.leaf}/profile"))
                if (told && rival.leaf != name.face.leaf && name.margin > 1e-3 && !under(e, "Smooth")) {
                    flips++
                    if (abs(only(e, rival.leaf).at(p[0], p[1], p[2])) <= 1e-4) wrong += "the rival fits as well, $at"
                }
                // and the face looks the way the surface does there
                if (name.margin > 1e-3 && smoothAt(e, p)) {
                    val g = gradient(e.toField3(), p); val n = gradient(faces.fieldOf(name.face), p)
                    val cos = (0..2).sumOf { g[it] * n[it] } / (g.length() * n.length())
                    if (cos <= 0.999) wrong += "the face looks another way ($cos), $at"
                    facing++
                }
            }
        }
        println("faces: ${wrong.size} wrong")
        println("faces: ${trees.size} trees, $sharp sharp points, $blends on blends, $flips flips, $facing directions")
        assertTrue(wrong.isEmpty(), wrong.sortedBy { it.length }.take(4).joinToString("\n"))
        assertTrue(sharp > 8000 && blends > 500 && flips > 1500 && facing > 5000, "$sharp $blends $flips $facing")
    }

    /** Whether any node under [e] has a name starting with [kind]. */
    private fun under(e: SolidExpr, kind: String): Boolean = e.nodeName().startsWith(kind) || e.children().any { under(it, kind) }

    /** Whether the finite difference is worth believing here. */
    private fun smoothAt(e: SolidExpr, p: DoubleArray): Boolean {
        val f = e.toField3()
        val a = gradient(f, p, 1e-6); val b = gradient(f, p, 1e-5)
        return a.length() > 1e-3 && DoubleArray(3) { a[it] - b[it] }.length() < 1e-3 * a.length()
    }

    @Test
    fun `the names depend on the tree and not on its numbers`() {
        for ((seed, e) in trees) {
            val r = Random(seed)
            val changed = e.withNumericValues(e.numericSlots().associate { it.path to it.value * (0.8 + 0.4 * r.nextDouble()) }).orThrow()
            assertEquals(e.faces().all, changed.faces().all)
        }
        val names = trees.maxBy { it.e.faces().all.size }.e.faces().all.map { it.address }
        assertEquals(names.size, names.toSet().size, "two faces have one name")
    }

    @Test
    fun `every face's leaf is an address numericSlots knows`() {
        for ((_, e) in trees) {
            val nodes = e.numericSlots().map { it.path.substringBeforeLast('.').substringBefore(".points[") }.toSet()
            for (f in e.faces().all) assertTrue(f.leaf in nodes, "${f.leaf} is not among $nodes")
        }
    }

    @Test
    fun `the GLSL names the same faces`() {
        var compared = 0; var near = 0
        for ((seed, e, points) in trees) {
            val faces = e.faces()
            val glsl = e.toGlslFaces()
            assertEquals(faces.all, glsl.faces)
            val (id, other, share, margin) = listOf(0, 1, 2, 3).map { readBack(glsl, it) }
            val d = readBack(glsl, null)
            val r = Random(seed)
            val anywhere = List(8) { DoubleArray(3) { (r.nextDouble() * 2 - 1) * reachOf(e) } }
            for (p in points.take(20) + anywhere) {
                val n = faces.nearest(p[0], p[1], p[2]) ?: continue
                val at = "seed $seed at ${p.toList()} on $e: $n"
                assertEquals(n.value, d.eval(p[0], p[1], p[2]), 1e-9 * (1 + abs(n.value)), at)
                // a tie can go either way
                if (n.margin < 1e-9 || (n.isBlend && n.shares[0].share - n.shares[1].share < 1e-9)) { near++; continue }
                assertEquals(faces.idOf(n.face).toDouble(), id.eval(p[0], p[1], p[2]), at)
                assertEquals(n.shares[0].share, share.eval(p[0], p[1], p[2]), 1e-9, at)
                val m = margin.eval(p[0], p[1], p[2])
                if (n.margin.isInfinite()) assertTrue(m > 1e17, at) else assertEquals(n.margin, m, 1e-8 * (1 + n.margin), at)
                val second = if (n.isBlend) faces.idOf(n.shares[1].face) else n.rival?.let(faces::idOf) ?: -1
                val theirs = other.eval(p[0], p[1], p[2])
                if (theirs != second.toDouble()) {
                    // two rivals can be exactly as close as each other
                    assertTrue(n.shares.size > 2 || symmetric(e, faces, n, theirs.toInt(), p), "$theirs, not $second, $at")
                }
                compared++
            }
        }
        println("faces in GLSL: $compared points agree, $near on a tie")
        assertTrue(compared > 15000 && near < compared / 50, "$compared $near")
    }

    private fun symmetric(e: SolidExpr, faces: SolidFaces, n: SolidSurfaceName, id: Int, p: DoubleArray): Boolean {
        val rival = n.rival ?: return false
        if (id !in faces.all.indices) return false
        val a = faces.fieldOf(rival).at(p[0], p[1], p[2]); val b = faces.fieldOf(faces.all[id]).at(p[0], p[1], p[2])
        return abs(a - b) < 1e-9 * (1 + abs(a)) || under(e, "Repeat")
    }

    /** The emitted text with its `face` line swapped for a return of one of its four values. */
    private fun readBack(g: GlslFaces, part: Int?): GlslInterpreter {
        val lines = g.glsl.lines()
        val face = lines.single { it.trim().startsWith("face = vec4(") }
        val values = face.substringAfter("vec4(").substringBeforeLast(")").split(", ")
        val text = lines.filter { it !== face }.joinToString("\n") {
            if (part != null && it.trim().startsWith("return ")) "    return ${values[part]};" else it
        }.replace("(vec3 p, out vec4 face)", "(vec3 p)")
        return GlslInterpreter.parse(text, g.functionName)
    }

    @Test
    fun `shaderc accepts the face function`() {
        for ((_, e) in trees.take(60)) {
            val source = """
                #version 450
                layout(location = 0) out vec4 fragColor;
                ${e.toGlslFaces().glsl}
                void main() { vec4 face; float d = sdSolidFace(vec3(gl_FragCoord.xy, 0.0), face); fragColor = face + d; }
            """.trimIndent()
            ShaderSPIRVUtils.compileShader("faces", source, ShaderKind.FRAGMENT_SHADER)
        }
    }

    @Test
    fun `a raymarched fragment can be painted by face, and without a surface is as it was`() {
        val e = smoothUnion(cuboid(2, 2, 1) - cylinder(2, 0.4), sphere(0.6).at(1, 0, 0.3), 0.2)
        val painted = e.toRaymarchFragment(surface = "vec3 surface(vec3 p, vec4 face) { return vec3(face.x / ${e.faces().all.size}.0, face.z, face.w); }")
        ShaderSPIRVUtils.compileShader("painted", painted, ShaderKind.FRAGMENT_SHADER)
        assertTrue("sdSolidFace(" in painted)
        assertTrue("surface(" !in e.toRaymarchFragment() && "sdSolidFace" !in e.toRaymarchFragment())
        assertEquals(e.toRaymarchFragment(), e.toRaymarchFragment(surface = " "))
    }

    // ---- the cases a reader will meet --------------------------------------------------------

    private fun SolidExpr.name(x: Double, y: Double, z: Double) = faces().nameAt(x, y, z).orThrow()

    @Test
    fun `a drilled plate names its sides and the wall of its hole`() {
        val plate = cuboid(4, 2, 0.5) - cylinder(2, 0.4).at(1, 0, 0)
        assertEquals("Difference/0/Cuboid#+x", plate.name(2.0, 0.3, 0.1).face.address)
        assertEquals("Difference/0/Cuboid#+z", plate.name(-1.0, 0.3, 0.25).face.address)
        val hole = plate.name(1.4, 0.0, 0.0)
        assertEquals("Difference/1/Translate/Cylinder#wall", hole.face.address)
        assertTrue(hole.face.isCut)
        // on the rim of the hole the wall and the top are level
        val rim = plate.name(1.4, 0.0, 0.25)
        assertEquals(0.0, rim.margin, 1e-12)
        assertEquals(setOf("Difference/0/Cuboid#+z", "Difference/1/Translate/Cylinder#wall"), setOf(rim.face.address, rim.rival!!.address))
    }

    @Test
    fun `a blend belongs to both leaves in the proportions of its gradient`() {
        val knob = smoothUnion(sphere(1.0), cylinder(3.0, 0.4), k = 0.5)
        val f = knob.toField3(); val faces = knob.faces()
        val points = surface(f, Random(3), 6000, 1.6).filter { faces.nearest(it[0], it[1], it[2])!!.isBlend }
        assertTrue(points.size > 40, "${points.size}")
        for (p in points) {
            val n = faces.nearest(p[0], p[1], p[2])!!
            assertEquals(setOf("SmoothUnion/a/Sphere", "SmoothUnion/b/Cylinder"), n.shares.map { it.face.leaf }.toSet())
            // the only edges are the rims of the cylinder's ends, 1.5 from the middle
            assertTrue(n.margin > minOf(0.3, 1.5 - abs(p[2])) - 1e-9, "there is no edge in a blend, $n at ${p.toList()}")
            val g = gradient(f, p)
            val mix = DoubleArray(3)
            for (s in n.shares) gradient(faces.fieldOf(s.face), p).forEachIndexed { i, v -> mix[i] += s.share * v }
            assertTrue(DoubleArray(3) { g[it] - mix[it] }.length() < 1e-4, "$n")
        }
    }

    @Test
    fun `there is no edge where a rounded corner of an extrusion begins`() {
        val prism = Profile.polygon(listOf(P2(-1.0, -0.8), P2(1.0, -0.8), P2(0.2, 1.0))).extruded(3).rounded(0.2)
        val faces = prism.faces(); val f = prism.toField3()
        // round the outside at half height, dense enough to land close to where each strip starts
        for (k in 0 until 720) {
            val a = 2 * Math.PI * k / 720
            var r = 3.0
            repeat(200) { r -= f.at(r * kotlin.math.cos(a), r * kotlin.math.sin(a), 1.5) }
            val n = faces.nearest(r * kotlin.math.cos(a), r * kotlin.math.sin(a), 1.5)!!
            assertTrue(n.margin > 0.199, "at $a: $n")
        }
    }

    @Test
    fun `growing a box shares its rounded edges between the sides that meet there`() {
        val box = cuboid(2, 2, 2).rounded(0.2)
        assertEquals(listOf("+x"), box.name(1.2, 0.5, 0.0).shares.map { it.face.side })
        val s = 0.2 / sqrt(2.0)
        val edge = box.name(1 + s, 1 + s, 0.0)
        assertEquals(setOf("+x", "+y"), edge.shares.map { it.face.side }.toSet())
        assertEquals(0.5, edge.shares[0].share, 1e-9)
        assertEquals(s, edge.margin, 1e-9, "a rounded edge is not an edge")
        val c = 0.2 / sqrt(3.0)
        assertEquals(3, box.name(1 + c, 1 + c, 1 + c).shares.size)
    }

    @Test
    fun `a shell has an inside, and it is a different face`() {
        val cup = sphere(1.0).shelled(0.1)
        assertEquals("Shell/Sphere#surface", cup.name(1.1, 0.0, 0.0).face.address)
        val inside = cup.name(0.9, 0.0, 0.0).face
        assertEquals("Shell/Sphere#inner surface", inside.address)
        assertTrue(inside.isCut)
    }

    @Test
    fun `copies share a name and say which copy they are`() {
        val pegs = cylinder(1.0, 0.2).repeated(1.0, 0, 0, count = 2)
        val right = pegs.name(2.2, 0.0, 0.0); val left = pegs.name(-1.2, 0.0, 0.0)
        assertEquals(right.face, left.face)
        assertEquals(listOf(SolidCopy("Repeat", listOf(2, 0, 0))), right.copies)
        assertEquals(listOf(SolidCopy("Repeat", listOf(-1, 0, 0))), left.copies)

        val pair = cuboid(1, 1, 1).at(-2, 0, 0).folded(1, 0, 0)
        assertEquals(listOf(SolidCopy("Fold", listOf(0))), pair.name(-2.5, 0.0, 0.0).copies)
        assertEquals(listOf(SolidCopy("Fold", listOf(1))), pair.name(2.5, 0.0, 0.0).copies)
        assertEquals("-x", pair.name(2.5, 0.0, 0.0).face.side, "the image keeps the original's name")
    }

    @Test
    fun `swept solids name the profile's edges and their own caps`() {
        val bar = Profile.ngon(5, 1.0).extruded(2.0)
        assertEquals("Extrude#top", bar.name(0.1, 0.0, 2.0).face.address)
        val sides = (0 until 5).map { k ->
            val a = Math.toRadians(36.0 + 72 * k); val r = Math.cos(Math.toRadians(36.0))
            bar.name(r * Math.cos(a), r * Math.sin(a), 1.0).face.address
        }
        assertEquals((0 until 5).map { "Extrude/profile/Polygon#edge $it" }, sides)
        val wedge = Profile.rect(1.0, 1.0).translated(1.5, 0.0).revolved(90.0)
        assertEquals("Revolve#start", wedge.name(1.5, 0.0, 0.1).face.address)
        assertEquals("Revolve#end", wedge.name(0.0, 1.5, 0.1).face.address)
        assertEquals("Revolve/profile/Translate/Rect#+x", wedge.name(2 * Math.cos(0.7), 2 * Math.sin(0.7), 0.1).face.address)
    }

    @Test
    fun `a face can be asked for by the piece it came from`() {
        val hole = cylinder(2, 0.4).at(1, 0, 0); val peg = cylinder(1, 0.2)
        val faces = (cuboid(4, 2, 0.5) - hole + peg.at(-1, 0, 0.5) + peg.at(-1, 0.5, 0.5)).faces()
        assertTrue(faces[hole, "wall"].let { it.isCut && it.address.endsWith("Difference/1/Translate/Cylinder#wall") })
        assertEquals("Union/1/Translate/Cylinder#top", faces[peg.at(-1, 0, 0.5), "top"].address)
        assertTrue(runCatching { faces[peg, "top"] }.exceptionOrNull()!!.message!!.contains("could be any of"))
        assertTrue(runCatching { faces[hole, "+x"] }.exceptionOrNull()!!.message!!.contains("wall, top, bottom"))
        assertTrue(runCatching { faces[sphere(3), "surface"] }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `there is a refusal where there is no name`() {
        val ball = sphere(1.0).faces()
        assertIs<SolidLowering.Refused>(ball.nameAt(3.0, 0.0, 0.0))
        assertIs<SolidLowering.Refused>(SolidExpr.Empty.faces().nameAt(0.0, 0.0, 0.0))
        val two = (sphere(1.0) + sphere(1.0).at(3, 0, 0)).faces()
        assertTrue((two.find("surface") as SolidLowering.Refused).why.contains("Union/1/Translate/Sphere#surface"))
        assertEquals("Union/1/Translate/Sphere#surface", two["Union/1#surface"].address)
    }

    @Test
    fun `two faces' own functions are zero together on the edge they share`() {
        val plate = cuboid(4, 2, 0.5) - cylinder(2, 0.4)
        val faces = plate.faces()
        val top = faces.fieldOf(faces["Cuboid#+z"]); val wall = faces.fieldOf(faces["wall"])
        assertEquals(0.0, hypot(top.at(0.24, 0.32, 0.25), wall.at(0.24, 0.32, 0.25)), 1e-12)
        assertTrue(wall.at(0.0, 0.0, 0.0) > 0 && wall.at(1.0, 0.0, 0.0) < 0, "positive where the material is not")
    }
}
