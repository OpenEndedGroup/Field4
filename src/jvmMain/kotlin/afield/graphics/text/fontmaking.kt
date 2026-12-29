@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.text

import afield.document.graph.Box
import afield.document.workspace.loaderFile
import afield.geometry.path.FLine
import afield.geometry.spatial.planeFigureHtml
import afield.geometry.path.java2d.FLinesAndJavaShapes
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.fline
import afield.graphics.render.stroked
import afield.graphics.render.thicken
import afield.graphics.render.thickness
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import afield.ui.output.PortableFigure
import afield.simulation.agents.flineBounds
import java.awt.BasicStroke
import java.awt.Font
import java.awt.geom.Area
import java.awt.geom.PathIterator
import java.io.File
import java.util.Base64

/**
 * Making a font: glyphs drawn as [FLine]s, and rules that turn one run of glyphs into another.
 *
 * [makeFont] returns a [MadeFont], which is an ordinary TrueType file in memory. It comes back into
 * Field as a [Typeface] ([MadeFont.typeface]), goes to disk ([MadeFont.save]) and into a web page
 * ([MadeFont.css]). The rules travel inside the file, in its `GSUB` table, so any program that shapes
 * text follows them with no script running.
 *
 * ```kotlin
 * val bars = makeFont("Bars") {
 *     val digit = glyphs('0'..'9') { typeface("SansSerif", em).glyph(it).outline }
 *     val open = glyph('[') { … }
 *     val bar = glyphs("bar", 10, advance = 200) { n -> … }
 *     step("a digit after [ or after a bar is a bar") {
 *         digit becomes bar after (open or bar)
 *     }
 * }
 * bars.typeface(80).layout("2026: [31415926]")
 * ```
 *
 * # Steps
 *
 * The rules are grouped into steps, which run in the order written, each over the whole run the step
 * before it left. Inside a step the text is read once from left to right. At each position the first
 * rule that fits is applied, reading resumes after what it wrote, and the rules further along can see
 * what it wrote behind them. That last part is what lets a state travel along a line of text.
 *
 * A step made with `fromEnd = true` reads the other way, so a state can travel right to left, as a
 * carry does. Its rules replace one glyph with one glyph.
 *
 * `fontcompiler.kt` writes the file. [MadeFont.trace] runs the same rules here, in Kotlin, and keeps
 * the run after every step.
 */

/** Glyphs in reading order, each place holding one glyph or a choice of several. Join two with `+`, repeat with `*`. */
interface GlyphRun {
    /** One [GlyphClass] for each place in the run. */
    val slots: List<GlyphClass>

    /** This run and then [next]. */
    operator fun plus(next: GlyphRun): GlyphRun = GlyphSequence(slots + next.slots)

    /** This run [count] times over; zero times is an empty run, which fits anywhere. */
    operator fun times(count: Int): GlyphRun = GlyphSequence(List(count) { slots }.flatten())
}

private class GlyphSequence(override val slots: List<GlyphClass>) : GlyphRun {
    override fun toString() = slots.joinToString(" ")
}

/**
 * Some glyphs of one font, in an order that matters: `digit becomes bar` pairs the first digit with the
 * first bar. As a [GlyphRun] it is one place that any of its glyphs can fill.
 */
class GlyphClass internal constructor(internal val maker: FontMaker, internal val ids: List<Int>) : GlyphRun {
    override val slots: List<GlyphClass> get() = listOf(this)

    /** How many glyphs are in the class. */
    val size: Int get() = ids.size

    /** The positions in the class, for a loop that writes one rule per glyph. */
    val indices: IntRange get() = ids.indices

    /** The names the glyphs have in the font, as [ShapingTrace] prints them. */
    val names: List<String> get() = ids.map { maker.glyphs[it].name }

    /** One glyph of the class. */
    operator fun get(index: Int): GlyphClass = GlyphClass(maker, listOf(ids[index]))

    /** Several glyphs of the class: a range, or every tenth with `n..99 step 10`. */
    operator fun get(indices: Iterable<Int>): GlyphClass = GlyphClass(maker, indices.map { ids[it] })

    /** Any glyph of this class or of [other]. */
    infix fun or(other: GlyphClass): GlyphClass = GlyphClass(maker, (ids + other.ids).distinct())

    /** Any glyph of this class that is not in [other]. */
    infix fun except(other: GlyphClass): GlyphClass = GlyphClass(maker, ids - other.ids.toSet())

    override fun toString() = if (size == 1) names[0] else "{${names.joinToString(" ")}}"
}

/** A glyph as the file will hold it: rings of quadratic Béziers in font units, y up. */
internal class GlyphShape(
    val name: String,
    val advance: Int,
    val rings: List<List<OutlinePoint>>,
    /** Colour layers, bottom first; empty for a glyph that takes the colour of the text. */
    val layers: List<Pair<Vec4, List<List<OutlinePoint>>>> = emptyList(),
)

/** A point of a TrueType outline. Two neighbours that are both off the curve have a curve point halfway between them. */
internal data class OutlinePoint(val x: Int, val y: Int, val on: Boolean)

/** One rule of a step. [after] and [before] say what has to stand beside it. */
class GlyphRule internal constructor(internal val input: List<GlyphClass>, internal val output: List<GlyphClass>?) {
    internal var behind: List<GlyphClass> = emptyList()
    internal var ahead: List<GlyphClass> = emptyList()

    /** Apply only where [run] stands immediately to the left, written in reading order. */
    infix fun after(run: GlyphRun): GlyphRule = apply { behind = run.slots }

    /** Apply only where [run] stands immediately to the right. */
    infix fun before(run: GlyphRun): GlyphRule = apply { ahead = run.slots }

    override fun toString() = buildString {
        append(input.joinToString(" "))
        append(if (output == null) " stays" else " becomes " + output.joinToString(" "))
        if (behind.isNotEmpty()) append(" after " + behind.joinToString(" "))
        if (ahead.isNotEmpty()) append(" before " + ahead.joinToString(" "))
    }
}

/** The rules of one [FontMaker.step], tried in the order they are written. */
class GlyphStep internal constructor(internal val name: String, internal val fromEnd: Boolean) {
    internal val rules = mutableListOf<GlyphRule>()

    /**
     * Replace this run with [output].
     *
     * A place in [output] holding one glyph writes that glyph. A place holding a class of the same size
     * as a class in this run writes the glyph with the same index as the one that was read: the class in
     * the same position, or else the only class of that size.
     */
    infix fun GlyphRun.becomes(output: GlyphRun): GlyphRule {
        require(slots.isNotEmpty()) { "step \"$name\": a rule has to replace at least one glyph" }
        require(output.slots.isNotEmpty()) {
            "step \"$name\": a font may not delete a glyph. Replace it with one made by blank(\"…\"), which takes no space."
        }
        return GlyphRule(slots, output.slots).also { rules += it }
    }

    /**
     * Where [run] fits, leave it alone and try no later rule on it: how a step says "except here". Write
     * it above the rules it protects against.
     */
    fun leave(run: GlyphRun): GlyphRule = GlyphRule(run.slots, null).also { rules += it }
}

/**
 * The receiver of [makeFont]: draw glyphs, then write steps.
 *
 * Glyphs are drawn in text space, like every outline in `typography.kt`: x to the right, y **down**,
 * with the baseline at 0, so a capital letter occupies negative y. The unit is a thousandth of the type
 * size unless [em] says otherwise.
 *
 * A line with `thickness` set is drawn as a stroke of that width with round ends, one with
 * `filled = true` is filled, one with both is both, and a line with neither is taken as an outline and
 * filled.
 */
class FontMaker internal constructor(
    /** The family name the font will carry. */
    val name: String,
    /** How many drawing units make up the type size. */
    val em: Int,
    private val inColour: Boolean,
    private val tolerance: Double,
    internal val feature: String,
) {
    internal val glyphs = mutableListOf<GlyphShape>()
    internal val characters = sortedMapOf<Int, Int>()
    internal val steps = mutableListOf<GlyphStep>()
    private val byName = HashMap<String, Int>()

    /** Shapes already turned into rings, by what they look like: a ground that every glyph stands on is worked out once. */
    private val worked = HashMap<List<Any?>, List<List<OutlinePoint>>>()

    /** Height above the baseline that a line of this font reserves. */
    var ascent: Number = em * 0.8

    /** Depth below the baseline that a line of this font reserves. */
    var descent: Number = em * 0.2

    /** Extra space between lines. */
    var leading: Number = 0

    init {
        val w = em * 0.5
        val h = em * 0.7
        add(".notdef", w, listOf(fline {
            moveTo(em * 0.06, 0.0); lineTo(w - em * 0.06, 0.0); lineTo(w - em * 0.06, -h); lineTo(em * 0.06, -h); lineTo(em * 0.06, 0.0)
            thickness = em * 0.03
        }))
    }

    /** Draw the glyph for the character [char]. Without an [advance], the space after it matches the space before it. */
    fun glyph(char: Char, advance: Number? = null, draw: FLine.() -> Unit): GlyphClass = glyph(char, listOf(fline(draw)), advance)

    /**
     * The glyph for the character [char], from lines you already have.
     *
     * @param plain in a font with colours, what a program that cannot show them draws instead. Without it, that
     *   is all of [lines] together, which for a letter on a painted ground is a solid block.
     */
    fun glyph(char: Char, lines: List<FLine>, advance: Number? = null, plain: FLine? = null): GlyphClass =
        typed(char, add(nameOf(char), advance, lines, plain = plain))

    /** Draw a glyph that no key types, for the rules to use. */
    fun glyph(name: String, advance: Number? = null, draw: FLine.() -> Unit): GlyphClass = glyph(name, listOf(fline(draw)), advance)

    /**
     * A glyph that no key types, from lines you already have.
     *
     * @param plain what a program that cannot show colours draws instead of [lines], as for a typed glyph.
     */
    fun glyph(name: String, lines: List<FLine>, advance: Number? = null, plain: FLine? = null): GlyphClass =
        one(add(name, advance, lines, plain = plain))

    /** A glyph for each of [chars], in that order. */
    fun glyphs(chars: Iterable<Char>, advance: Number? = null, draw: (Char) -> FLine): GlyphClass =
        many(chars.map { glyph(it, listOf(draw(it)), advance) })

    /** [count] glyphs that no key types, named [name]0, [name]1 and so on. */
    fun glyphs(name: String, count: Int, advance: Number? = null, draw: (Int) -> FLine): GlyphClass =
        many(List(count) { glyph("$name$it", listOf(draw(it)), advance) })

    /**
     * The glyphs [face] has for [chars], with their widths. The height of a line follows [face] too. The
     * pairs that [face] kerns are not copied, so its letters sit a little further apart here.
     */
    fun take(face: Typeface, chars: Iterable<Char>): GlyphClass {
        val at = face.atSize(em)
        ascent = at.ascent
        descent = at.descent
        leading = at.leading
        return many(chars.map { c ->
            require(face.canDisplay(c.toString())) { "$face has no glyph for '$c'" }
            val g = at.glyph(c)
            typed(c, add(nameOf(c), g.advance, listOf(g.outline), overlaps = false))
        })
    }

    /** The glyphs [face] has for the characters of [chars]. */
    fun take(face: Typeface, chars: String): GlyphClass = take(face, chars.asIterable())

    /** A glyph that draws nothing, to hold a place or a state. Give it an [advance] to make a space. */
    fun blank(name: String, advance: Number = 0): GlyphClass = one(add(name, advance, emptyList()))

    /**
     * The glyphs of this class again under other names, for rules that need to tell the two apart.
     * [change] can redraw them; without it they look the same.
     */
    fun GlyphClass.again(name: String, advance: Number? = null, change: (FLine) -> FLine = { it }): GlyphClass =
        many(ids.map { id ->
            val from = glyphs[id]
            val lines = if (from.rings.isEmpty()) emptyList() else listOf(change(from.outline()))
            one(add("$name.${from.name}", advance ?: from.advance, lines))
        })

    /** Any one of the characters of [chars], which must have glyphs already. */
    fun anyOf(chars: String): GlyphClass = anyOf(chars.asIterable())

    /** Any one of [chars], such as `'0'..'9'`, which must have glyphs already. */
    fun anyOf(chars: Iterable<Char>): GlyphClass = GlyphClass(this, chars.map { idOf(it) })

    /** The characters of [text] one after another, which must have glyphs already. */
    fun run(text: String): GlyphRun = GlyphSequence(text.map { one(idOf(it)) })

    /**
     * Add a step. Its rules see the run every step above has finished with.
     *
     * @param name what the step does, which is how [MadeFont.trace] labels it.
     * @param fromEnd read the text from its last glyph to its first, so that a rule sees what the rules
     *   wrote to its right.
     */
    fun step(name: String, fromEnd: Boolean = false, rules: GlyphStep.() -> Unit) {
        steps += GlyphStep(name, fromEnd).apply(rules)
    }

    private fun one(id: Int) = GlyphClass(this, listOf(id))

    private fun many(classes: List<GlyphClass>) = GlyphClass(this, classes.flatMap { it.ids })

    private fun typed(char: Char, id: Int): GlyphClass = one(id).also { characters[char.code] = id }

    private fun idOf(char: Char) = requireNotNull(characters[char.code]) { "\"$name\" has no glyph for '$char' yet" }

    private fun nameOf(char: Char) = when (char) {
        in 'a'..'z', in 'A'..'Z' -> char.toString()
        in '0'..'9' -> DIGIT_NAMES[char - '0']
        ' ' -> "space"
        else -> "uni%04X".format(char.code)
    }

    private fun add(name: String, advance: Number?, lines: List<FLine>, overlaps: Boolean = true, plain: FLine? = null): Int {
        require(name !in byName) { "\"${this.name}\" already has a glyph called $name" }
        require(glyphs.size < 65535) { "a font holds at most 65,535 glyphs" }
        val rings = inkOf(if (plain != null) listOf(plain) else lines, overlaps)
        val points = rings.flatten()
        val width = advance?.toDouble() ?: if (points.isEmpty()) 0.0 else points.maxOf { it.x } + maxOf(0, points.minOf { it.x }).toDouble()
        require(width in 0.0..65535.0) { "glyph $name has an advance of $width; a font needs 0 to 65535" }
        val layers = if (!inColour) emptyList() else lines.map { Vec4(it.color) to inkOf(listOf(it), overlaps) }.filter { it.second.isNotEmpty() }
        glyphs += GlyphShape(name, Math.round(width).toInt(), rings, layers)
        byName[name] = glyphs.lastIndex
        return glyphs.lastIndex
    }

    private fun inkOf(lines: List<FLine>, overlaps: Boolean) =
        worked.getOrPut(lines.flatMap { inkKey(it) } + overlaps) { ringsFrom(lines, tolerance, overlaps) }

    internal fun build(): MadeFont {
        worked.clear()
        if (' '.code !in characters) typed(' ', add("space", em * 0.28, emptyList()))
        return MadeFont(this)
    }

    private companion object {
        val DIGIT_NAMES = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
    }
}

/**
 * Make a font from drawings and rules. See [FontMaker] for how glyphs are drawn and [GlyphStep] for the
 * rules.
 *
 * @param name the family name, as a font menu shows it.
 * @param em how many drawing units make up the type size.
 * @param colour keep the colours of the lines. Browsers and most current programs show them. Field's own
 *   text works from outlines and shows such a glyph in the one colour of the text; [MadeFont.toFLines] keeps them.
 * @param tolerance how far, in drawing units, a curve in the file may lie from the cubic it was drawn
 *   with. TrueType has only quadratic curves, and it also rounds every point to a whole unit.
 * @param feature the OpenType feature the rules are filed under. `rlig`, required ligatures, is the one
 *   that every engine applies and that no setting turns off. Under `calt` a program can switch the rules
 *   off, and some do so by default. Under `ss01` they wait until somebody asks for stylistic set 1.
 */
fun makeFont(
    name: String,
    em: Int = 1000,
    colour: Boolean = false,
    tolerance: Double = 0.3,
    feature: String = "rlig",
    make: FontMaker.() -> Unit,
): MadeFont {
    require(em in 16..16384) { "a TrueType em is 16 to 16384 units, not $em" }
    require(tolerance > 0) { "tolerance must be positive, got $tolerance" }
    require(feature.length == 4 && feature.all { it.code in 33..126 }) { "an OpenType feature is four characters, like rlig or ss01, not \"$feature\"" }
    require(name.isNotBlank() && name.length <= 31) { "a font name is 1 to 31 characters, got \"$name\"" }
    require(name.none { it in "\"'\\<>&" }) { "a font name goes into CSS as it is, so it may not hold quotes, backslashes, < > or &: $name" }
    return FontMaker(name, em, colour, tolerance, feature).apply(make).build()
}

/** A font made by [makeFont]: a TrueType file, and the rules that went into it. */
class MadeFont internal constructor(internal val maker: FontMaker) {
    /** The family name. */
    val name: String get() = maker.name

    /** The font file. */
    val bytes: ByteArray = FontCompiler(maker).compile()

    /** Every glyph's name, in the order the file numbers them. */
    val glyphNames: List<String> = maker.glyphs.map { it.name }

    /**
     * The font as Field's text functions take it, so `layoutText`, `toMesh`, `onCurve` and the rest work
     * on it. They follow its rules.
     */
    fun typeface(size: Number = 64.0): Typeface = Typeface(loaded.deriveFont(size.toFloat()))

    private val loaded: Font by lazy {
        Typefaces.warm()
        Font.createFont(Font.TRUETYPE_FONT, bytes.inputStream())
    }

    /** Write the font to [path] as a `.ttf` that other programs can open. A relative path is the document's own. */
    fun save(path: String): File = loaderFile(path).absoluteFile.also { it.parentFile?.mkdirs(); it.writeBytes(bytes) }

    /** A CSS `@font-face` rule holding the whole font, which makes `font-family: "[name]"` work in an output. */
    fun css(): String =
        "@font-face{font-family:\"$name\";src:url(data:font/ttf;base64,${Base64.getEncoder().encodeToString(bytes)}) format(\"truetype\")}"

    /**
     * [text] set in this font as filled lines in the font's own colours, with its rules followed. A glyph without
     * colours is left for you to colour. The first baseline is at y = 0 and starts at x = 0; a line break in [text]
     * starts a new line.
     *
     * @param size the type size.
     */
    fun toFLines(text: String, size: Number = 64.0): List<FLine> {
        val scale = size.toDouble() / maker.em
        val down = (maker.ascent.toDouble() + maker.descent.toDouble() + maker.leading.toDouble()) * scale
        return text.lines().flatMapIndexed { row, words ->
            var pen = 0.0
            trace(words).stages.last().ids.flatMap { id ->
                val glyph = maker.glyphs[id]
                val x = pen
                pen += glyph.advance * scale
                val drawn = if (glyph.layers.isEmpty()) listOf(glyph.outline())
                    else glyph.layers.map { (tint, rings) -> outlineOf(rings).also { it.color = tint } }
                drawn.filter { it.nodes.isNotEmpty() }.map { line -> line.transform { p -> vec(x + p.x * scale, row * down + p.y * scale, 0.0) } }
            }
        }
    }

    /** The outline of the glyph called [glyphName], as the file holds it. */
    fun outline(glyphName: String): FLine = maker.glyphs[numberOf(glyphName)].outline()

    /** How far the glyph called [glyphName] moves the pen, in drawing units. */
    fun advance(glyphName: String): Double = maker.glyphs[numberOf(glyphName)].advance.toDouble()

    private fun numberOf(glyphName: String) =
        glyphNames.indexOf(glyphName).also { require(it >= 0) { "\"$name\" has no glyph called $glyphName" } }

    /** Run the rules on [text] here, keeping the glyphs after every step. */
    fun trace(text: String): ShapingTrace {
        var now = text.codePoints().toArray().map { maker.characters[it] ?: 0 }
        val stages = mutableListOf(ShapingStage("as typed", now, emptySet(), this))
        maker.steps.forEach { step ->
            val (next, written) = step.apply(now)
            stages += ShapingStage(step.name, next, written, this)
            now = next
        }
        return ShapingTrace(text, this, stages)
    }

    override fun toString() = "MadeFont($name, ${glyphNames.size} glyphs, ${maker.steps.size} steps, ${bytes.size} bytes)"
}

/** The run of glyphs one step of a font left behind. */
class ShapingStage internal constructor(
    /** The step's name, or `as typed` for the run the text started as. */
    val step: String,
    internal val ids: List<Int>,
    /** Positions in the run that this step wrote. */
    val written: Set<Int>,
    private val font: MadeFont,
) {
    /** The glyphs' names, in order. */
    val glyphs: List<String> get() = ids.map { font.glyphNames[it] }

    /** True when the step replaced something. */
    val changed: Boolean get() = written.isNotEmpty()

    override fun toString() = "$step: ${glyphs.joinToString(" ")}"
}

/** What a font's rules did to a piece of text, step by step. */
class ShapingTrace internal constructor(
    /** The text that went in. */
    val text: String,
    internal val font: MadeFont,
    /** The run as typed, then the run after each step. */
    val stages: List<ShapingStage>,
) {
    /** The glyphs that end up on the page. */
    val glyphs: List<String> get() = stages.last().glyphs

    override fun toString() = stages.joinToString("\n")
}

/** The step over one run: the new run, and the positions in it that a rule wrote. */
internal fun GlyphStep.apply(run: List<Int>): Pair<List<Int>, Set<Int>> {
    fun fits(places: List<GlyphClass>, glyphs: List<Int>, from: Int) =
        from >= 0 && from + places.size <= glyphs.size && places.indices.all { glyphs[from + it] in places[it].ids }
    if (fromEnd) {
        val out = run.toMutableList()
        val written = HashSet<Int>()
        for (i in run.indices.reversed()) {
            val rule = rules.firstOrNull { fits(it.input, out, i) && fits(it.behind, out, i - it.behind.size) && fits(it.ahead, out, i + 1) } ?: continue
            if (rule.output == null) continue
            out[i] = rule.write(listOf(out[i]))[0]
            written += i
        }
        return out to written
    }
    val out = ArrayList<Int>()
    val written = HashSet<Int>()
    var i = 0
    while (i < run.size) {
        val rule = rules.firstOrNull {
            fits(it.input, run, i) && fits(it.behind, out, out.size - it.behind.size) && fits(it.ahead, run, i + it.input.size)
        }
        if (rule?.output == null) {
            repeat(rule?.input?.size ?: 1) { out += run[i++] }
        } else {
            rule.write(run.subList(i, i + rule.input.size)).forEach { written += out.size; out += it }
            i += rule.input.size
        }
    }
    return out to written
}

/** Which place of the input each place of the output copies its choice from, or -1 for a glyph that is always the same. */
internal fun GlyphRule.sources(): List<Int> = output.orEmpty().mapIndexed { j, place ->
    if (place.size == 1) return@mapIndexed -1
    if (input.getOrNull(j)?.size == place.size) return@mapIndexed j
    val same = input.indices.filter { input[it].size == place.size }
    require(same.size == 1) {
        "$this: the output class $place has ${place.size} glyphs, and " +
            (if (same.isEmpty()) "no class in the input has as many" else "more than one class in the input does") +
            ". Write one rule per glyph in a loop."
    }
    same[0]
}

private fun GlyphRule.write(read: List<Int>): List<Int> {
    val from = sources()
    return output!!.mapIndexed { j, place -> if (from[j] < 0) place.ids[0] else place.ids[input[from[j]].ids.indexOf(read[from[j]])] }
}

/** This glyph's rings as a drawable line in text space, y down. */
internal fun GlyphShape.outline(): FLine = outlineOf(rings)

private fun outlineOf(rings: List<List<OutlinePoint>>): FLine = FLine().also { line ->
    rings.forEach { ring ->
        // Start on the curve, so that every quadratic below has both of its ends.
        val at = ring.indexOfFirst { it.on }
        val points = if (at >= 0) ring.drop(at) + ring.take(at) else ring
        val first = if (at >= 0) points[0].x.toDouble() to points[0].y.toDouble() else mid(points.last(), points[0])
        var pen = first
        line.moveTo(pen.first, -pen.second)
        fun curve(c: OutlinePoint, to: Pair<Double, Double>) {
            line.cubicTo(
                pen.first + (c.x - pen.first) * 2 / 3, -(pen.second + (c.y - pen.second) * 2 / 3),
                to.first + (c.x - to.first) * 2 / 3, -(to.second + (c.y - to.second) * 2 / 3), to.first, -to.second,
            )
            pen = to
        }
        var control: OutlinePoint? = null
        points.drop(if (at >= 0) 1 else 0).forEach { p ->
            val c = control
            when {
                p.on && c == null -> { pen = p.x.toDouble() to p.y.toDouble(); line.lineTo(pen.first, -pen.second) }
                p.on -> { curve(c!!, p.x.toDouble() to p.y.toDouble()); control = null }
                else -> { if (c != null) curve(c, mid(c, p)); control = p }
            }
        }
        val last = control
        if (last != null) curve(last, first) else if (pen != first) line.lineTo(first.first, -first.second)
    }
    line.filled = true
    line.stroked = false
}

private fun mid(a: OutlinePoint, b: OutlinePoint) = (a.x + b.x) / 2.0 to (a.y + b.y) / 2.0

/** Everything about [line] that decides which points its ink covers. */
private fun inkKey(line: FLine): List<Any?> {
    val path = FLinesAndJavaShapes.flineToJavaShape_notThickened(line).getPathIterator(null)
    val points = java.io.ByteArrayOutputStream()
    val out = java.io.DataOutputStream(points)
    val c = FloatArray(6)
    out.writeInt(path.windingRule)
    while (!path.isDone) {
        val kind = path.currentSegment(c)
        out.writeByte(kind)
        val used = when (kind) { PathIterator.SEG_CLOSE -> 0; PathIterator.SEG_QUADTO -> 4; PathIterator.SEG_CUBICTO -> 6; else -> 2 }
        for (i in 0 until used) out.writeFloat(c[i])
        path.next()
    }
    return listOf(java.nio.ByteBuffer.wrap(points.toByteArray()), line.filled, line.stroked, line.thickness, line.thicken)
}

/**
 * The ink of [lines] as TrueType rings. Overlapping parts are joined first, because a font fills by
 * winding and two shapes that cross in opposite directions would cut a hole in each other.
 */
private fun ringsFrom(lines: List<FLine>, tolerance: Double, overlaps: Boolean): List<List<OutlinePoint>> {
    if (!overlaps) return quadraticRings(FLinesAndJavaShapes.flineToJavaShape_notThickened(lines.single()), tolerance)
    val ink = Area()
    lines.filter { it.nodes.isNotEmpty() }.forEach { line ->
        val path = FLinesAndJavaShapes.flineToJavaShape_notThickened(line)
        val pen = line.thicken ?: line.thickness?.let { BasicStroke(it.toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND) }
        val inked = pen != null && line.stroked
        if (line.filled || !inked) ink.add(Area(path))
        if (inked) ink.add(Area(pen.createStrokedShape(path)))
    }
    return quadraticRings(ink, tolerance)
}

// ---- figures ----

/**
 * A piece of text going through a font's rules, one row for each step, as drawable lines.
 *
 * Every glyph has a cell. The cells a step wrote are tinted, and a glyph that no key types has its name
 * underneath, which is how a glyph that draws nothing can be seen. A step that changed nothing is left
 * out unless [everyStep] is true.
 *
 * @param cell the width of a cell; everything else is in proportion.
 */
fun ShapingTrace.toFLines(cell: Double = 60.0, everyStep: Boolean = false): List<FLine> {
    val maker = font.maker
    val typed = maker.characters.values.toSet()
    val small = Typefaces.field(cell * 0.18)
    val label = Typefaces.field(cell * 0.3)
    val shown = stages.filterIndexed { i, s -> i == 0 || everyStep || s.changed }
    val margin = shown.maxOf { textWidth(it.step, label) } + cell * 0.4
    val height = cell * 1.45
    val scale = cell * 0.62 / maker.em
    val out = mutableListOf<FLine>()
    fun put(line: FLine, x: Double, y: Double, scale: Double = 1.0, tint: Vec4) {
        out += line.transform { p -> vec(x + p.x * scale, y + p.y * scale, 0.0) }.apply { color = tint; filled = true; stroked = false }
    }
    shown.forEachIndexed { row, stage ->
        val top = row * height
        val base = top + cell * 0.82
        label.layout(stage.step).let { put(it.toFLine(), margin - cell * 0.3 - it.advanceWidth, base, tint = vec(0.62, 0.7, 0.8, 1.0)) }
        stage.ids.forEachIndexed { i, id ->
            val x = margin + i * cell
            out += fline {
                moveTo(x + 2, top + 2); lineTo(x + cell - 2, top + 2); lineTo(x + cell - 2, top + height - 6)
                lineTo(x + 2, top + height - 6); lineTo(x + 2, top + 2)
                val fresh = i in stage.written
                color = if (fresh) vec(0.95, 0.6, 0.25, 0.28) else vec(0.5, 0.6, 0.7, 0.10)
                filled = true
                stroked = false
            }
            val glyph = maker.glyphs[id]
            if (glyph.rings.isNotEmpty()) {
                val b = glyph.rings.flatten()
                val middle = (b.minOf { it.x } + b.maxOf { it.x }) / 2.0
                // A glyph wider or taller than the cell is drawn smaller rather than over its neighbours.
                val fit = minOf(scale, (cell * 0.86) / (b.maxOf { it.x } - b.minOf { it.x }).coerceAtLeast(1), (cell * 0.7) / b.maxOf { it.y }.coerceAtLeast(1))
                put(glyph.outline(), x + cell / 2 - middle * fit, base, fit, vec(0.95, 0.97, 1.0, 1.0))
            }
            if (id !in typed) small.layout(glyph.name.substringBefore('.')).let {
                val fit = minOf(1.0, cell * 0.9 / it.advanceWidth)
                put(it.toFLine(), x + (cell - it.advanceWidth * fit) / 2, top + height - cell * 0.17, fit, vec(0.98, 0.72, 0.42, 1.0))
            }
        }
    }
    return out
}

/** Draw [ShapingTrace.toFLines] in this box's output. */
fun Box.showTrace(trace: ShapingTrace, channel: String = "main", title: String? = null, caption: String? = null, width: Int = 900, everyStep: Boolean = false) {
    val lines = trace.toFLines(everyStep = everyStep)
    val b = flineBounds(lines)!!
    val height = (width * (b[3] - b[1]) / (b[2] - b[0])).toInt() + 28
    display(channel, planeFigureHtml(lines, title, caption, width, height))
}

/**
 * A text field for each font, to type in. Show it with `showFigure(typeTester(font to "text"))`, or keep
 * the page it makes: the fonts are inside it, and the browser alone applies their rules. A short script in the page
 * only keeps each field's text in one piece when two lines are joined.
 *
 * @param fonts each font with the text its field starts with.
 * @param size the type size, in pixels.
 * @param lineHeight the distance from one line to the next, in type sizes.
 */
fun typeTester(vararg fonts: Pair<MadeFont, String>, size: Int = 64, lineHeight: Number = 1.3): PortableFigure {
    require(fonts.isNotEmpty()) { "typeTester needs at least one font" }
    val labels = Base64.getEncoder().encodeToString(Typefaces.fieldFontFile)
    fun safe(text: String) = text.replace("&", "&amp;").replace("<", "&lt;")
    val fields = fonts.joinToString("\n") { (font, text) ->
        val file = Base64.getEncoder().encodeToString(font.bytes)
        """
        <p>${font.name} <a download="${font.name}.ttf" href="data:font/ttf;base64,$file">Save the font</a></p>
        <textarea aria-label="Text set in ${font.name}" spellcheck="false" autocomplete="off" autocapitalize="off" wrap="off" rows="${text.lines().size}"
          style="font-family:'${font.name}'">${safe(text)}</textarea>
        """.trimIndent()
    }
    return PortableFigure(
        fonts.joinToString(", ") { it.first.name },
        """
        <!doctype html><html lang="en"><head><meta charset="utf-8"><title>${fonts.joinToString(", ") { it.first.name }}</title><style>
        @font-face{font-family:"Field label";src:url(data:font/ttf;base64,$labels) format("truetype")}
        ${fonts.joinToString("\n") { it.first.css() }}
        body{margin:0;padding:6px 18px 14px;background:#0a0d12;color:#8fa1b5;font:15px "Field label",monospace}
        p{margin:14px 0 4px}a{color:#f0a35c;margin-left:1em}
        textarea{display:block;width:100%;box-sizing:border-box;padding:.1em .2em;border:1px solid #2a3542;border-radius:6px;outline:0;resize:none;overflow-x:auto;overflow-y:hidden;background:#10151c;color:#eef4ff;font-size:${size}px;line-height:$lineHeight;letter-spacing:0;caret-color:#f0a35c}
        textarea:focus{border-color:#f0a35c}
        </style></head><body>
        $fields
        <script>
        // Deleting a line break leaves two pieces of text on one line, and a browser starts the rules again at the second. Put the text back whole.
        document.querySelectorAll('textarea').forEach(t => {
          let lines = t.value.split('\n').length
          t.addEventListener('input', () => {
            const now = t.value.split('\n').length
            if (now < lines) {
              const [text, from, to] = [t.value, t.selectionStart, t.selectionEnd]
              t.value = ''
              t.value = text
              t.setSelectionRange(from, to)
            }
            lines = now
          })
        })
        </script>
        </body></html>
        """.trimIndent(),
    )
}
