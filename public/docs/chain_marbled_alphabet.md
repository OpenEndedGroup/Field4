# An Alphabet in Marbled Ink

Put your cursor in this field and type. The paper grows under the letters, and the pattern runs on from one
letter to the next and from line to line.

<iframe title="Type on marbled paper" src="../assets/figures/font-night-marble.html" loading="lazy" sandbox="allow-scripts allow-downloads" style="width:100%;height:300px;display:block;border:0"></iframe>

There is no program behind the field, only a font. It was drawn in Field's [marbling bath](marbling.md): ink
on water, letters laid on the ink, then combs pulled through both.
[`makeFont`](typography_examples.md#making-a-font) turned the result into a TrueType file that keeps its
colours. *Save the font* downloads it, and it works in your own web pages.

## A first sheet

The trick is that a comb repeats. If its tines are evenly spaced, the sheet looks the same again some way
along. Take a typewriter face, where every letter has the same width, and choose the spacing so that the
pattern repeats after exactly three letters. Then every letter needs only three drawings, one for each piece
of paper it can land on. This box makes all of them:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_marbled_alphabet/first.png" wait="3.0" capture="box" open-outputs="true" timeout="300" w="1080" h="360" padding="12" embed=true name="marbled-alphabet-first" alt="A text field set in heavy dark blue letters, reading Type here and the sheet grows. Behind them small scalloped arches in clay, gold and pale teal run without a break across both lines of type"}
import afield.geometry.marbling.*

val cell = 600.0 // the width of every letter, in thousandths of the type size
val cells = 3 // the paper repeats after this many letters
val comb = Comb(vec(0, 100), spacing = cells * cell / 13)

// stripes of ink on cream paper, and one comb drawn down through them
val inks = [hexColor("#d9826b"), hexColor("#e9b63a"), hexColor("#7fb5b0")]
val bath = marbling(cells * cell, 1200, paper = hexColor("#f6efdf")) {
    for (n in -3..14) ink(fline { rect(-cell, n * 100, (cells + 2) * cell, 45) }, inks[(n + 3) % 3])
    add(comb)
}
// the sheet cut into cells, each moved so that its letter stands at 0, 0
val paper =
    List(cells) { k ->
        bath.tile(Rect(k * cell, 0.0, cell, 1200.0), lap = 60.0).map { it - vec(k * cell, 800) }
    }

// a letter as the comb leaves it in cell k
val face = typeface("Monospaced", 1000, bold = true)
fun letter(key: Char, k: Int): FLine {
    val at = vec(k * cell, 800)
    return comb(face.glyph(key).outline + at).copy {
        color = hexColor("#14233f")
        filled = true
        stroked = false
    } - at
}

val keys = ' '..'~'
val marbled = makeFont("Marbled", colour = true) {
    ascent = 800
    descent = 400
    val typed =
        keys.map { glyph(it, paper[0] + letter(it, 0), cell, plain = letter(it, 0)) }.reduce { a, b -> a or b }
    val second =
        keys.map { glyph("$it 2", paper[1] + letter(it, 1), cell, plain = letter(it, 1)) }.reduce { a, b -> a or b }
    val third =
        keys.map { glyph("$it 3", paper[2] + letter(it, 2), cell, plain = letter(it, 2)) }.reduce { a, b -> a or b }

    step("take turns") {
        typed becomes second after typed
        typed becomes third after second
    }
}
showFigure(
    typeTester(marbled to "Type here and\nthe sheet grows", size = 80, lineHeight = 1.2),
    channel = "type here",
    width = 1000,
    height = 270,
)
println(marbled)
```

`tile` cuts the paper into cells, and `letter` puts a letter in a cell and combs it with the same comb. Here
are six of the results, pulled apart. The peaks along the top of each letter belong to the paper behind it:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_marbled_alphabet/apart.png" wait="3.0" capture="box" open-outputs="true" timeout="300" w="1080" h="420" padding="12" embed=true name="marbled-alphabet-apart" alt="Six tall cells of scalloped paper side by side with a gap between them, holding the letters m, a, r, b, l and e in dark blue. The arches of the paper and the fringes of the letters are cut off at the edges of each cell, and would line up if the gaps were closed"}
:::fold the paper and the letters from above
import afield.geometry.marbling.*

val cell = 600.0 // the width of every letter, in thousandths of the type size
val cells = 3 // the paper repeats after this many letters
val comb = Comb(vec(0, 100), spacing = cells * cell / 13)

// stripes of ink on cream paper, and one comb drawn down through them
val inks = [hexColor("#d9826b"), hexColor("#e9b63a"), hexColor("#7fb5b0")]
val bath = marbling(cells * cell, 1200, paper = hexColor("#f6efdf")) {
    for (n in -3..14) ink(fline { rect(-cell, n * 100, (cells + 2) * cell, 45) }, inks[(n + 3) % 3])
    add(comb)
}
// the sheet cut into cells, each moved so that its letter stands at 0, 0
val paper = List(cells) { k ->
    bath.tile(Rect(k * cell, 0.0, cell, 1200.0), lap = 60.0).map { it - vec(k * cell, 800) }
}

// a letter as the comb leaves it in cell k
val face = typeface("Monospaced", 1000, bold = true)
fun letter(key: Char, k: Int): FLine {
    val at = vec(k * cell, 800)
    return comb(face.glyph(key).outline + at).copy {
        color = hexColor("#14233f")
        filled = true
        stroked = false
    } - at
}
:::endfold

// six letters with their cells of paper, pulled apart
showPlane(
    "marble".flatMapIndexed { n, key -> (paper[n % cells] + letter(key, n % cells)).map { it + vec(n * (cell + 110), 0) } },
    width = 1000,
    height = 330,
)
```

What puts the right cell in the right place is the two-line step at the end of the font. A letter after a
first-cell letter comes from the second cell, a letter after that from the third, and a letter after a
third-cell one stays as typed, which is the first cell again. The font file carries that rule, so a browser
follows it as you type. The space is a glyph like the others: bare paper.

Change the `100` in `comb` to pull harder, or the `13` for wider or narrower arches. It has to stay a whole
number, or the pattern will not have come round again after three letters.

## A night sheet

The font at the top of the page starts from round spots of ink. A wide comb goes through them there and
back. Then the letters go in, a fine comb comes down, and the whole bath sways:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_marbled_alphabet/night.png" wait="3.0" capture="box" open-outputs="true" timeout="300" w="1080" h="460" padding="12" embed=true name="marbled-alphabet-night" alt="Three lines of pale yellow letters, slanting and swaying as if under water: All night the ink ran on, and never missed a letter. They lie on one sheet of dark paper with teal, blue and red ink in wavering scallops, unbroken from letter to letter and line to line"}
import afield.geometry.marbling.*
import kotlin.random.Random

val cell = 600.0 // the width of every letter
val cells = 5 // the paper repeats after this many letters
val wide = cells * cell
val tall = 1200.0 // and after one line of type

/** Round spots of ink. What crosses one edge of the sheet comes in again at the opposite one. */
fun spots(count: Int, radius: Double, seed: Int) = fline {
    val random = Random(seed)
    repeat(count) {
        val x = random.nextDouble() * wide
        val y = random.nextDouble() * tall
        val r = radius * (0.6 + 0.8 * random.nextDouble())
        for (dx in [-wide, 0.0, wide]) for (dy in [-tall, 0.0, tall]) circle(x + dx, y + dy, r)
    }
}

/** A font on marbled paper: [before] is done to the inks alone, [after] to the inks and the letters. */
fun marbledFont(
    name: String,
    paper: String,
    inks: List<Pair<FLine, String>>,
    before: List<MarblingMap>,
    after: List<MarblingMap>,
    letters: String,
    keys: Iterable<Char> = ' '..'~',
): MadeFont {
    val bath = marbling(wide, tall, hexColor(paper)) {
        for ((shape, ink) in inks) ink(shape, hexColor(ink))
        steps += before + after
    }
    val face = typeface("Monospaced", 1000, bold = true)

    return makeFont(name, colour = true, tolerance = 1.0) {
        ascent = 800
        descent = tall - 800

        // one cell of the sheet, moved so that its left edge is at x
        fun paper(k: Int, x: Double) =
            bath.tile(Rect(k * cell, 0.0, cell, tall), lap = 60.0, tolerance = 1.0).map { it + vec(x - k * cell, -800) }

        fun letter(key: Char, k: Int): FLine {
            val at = vec(k * cell, 800)
            return (face.glyph(key).outline + at).marbled(after, tolerance = 1.0).copy { color = hexColor(letters) } -
                at
        }

        // every glyph brings the paper for the letter after it, and the first on a line its own as well
        val next = List(cells) { k -> paper((k + 1) % cells, cell) }
        val own = paper(0, 0.0)
        val typed =
            keys.map { glyph(it, own + next[0] + letter(it, 0), cell, plain = letter(it, 0)) }.reduce { a, b -> a or b }
        val version =
            List(cells) { k ->
                keys
                    .map { glyph("$it $k", next[k] + letter(it, k), cell, plain = letter(it, k)) }
                    .reduce { a, b -> a or b }
            }
        step("take turns") {
            typed becomes version[1] after typed
            for (k in 0 until cells) typed becomes version[(k + 1) % cells] after version[k]
        }
    }
}

val night = marbledFont(
    "Night Marble",
    paper = "#141a2b",
    inks = [
        spots(16, 190.0, seed = 1) to "#22406b",
        spots(18, 150.0, seed = 2) to "#2f7f78",
        spots(16, 120.0, seed = 3) to "#141a2b",
        spots(16, 80.0, seed = 4) to "#c8402f",
    ],
    // a wide comb, there and back again
    before =
        [Comb(vec(420, 0), spacing = tall / 3), Comb(vec(-420, 0), spacing = tall / 3, through = vec(0, tall / 6))],
    // a fine comb, then the whole bath swayed up and down and from side to side
    after =
        [Comb(vec(0, 90), spacing = wide / 16), Wave(vec(0, 60), length = wide / 2), Wave(vec(60, 0), length = tall)],
    letters = "#f7e3a8",
)
showFigure(
    typeTester(night to "All night the ink\nran on, and never\nmissed a letter.", size = 80, lineHeight = 1.2),
    channel = "type here",
    width = 1000,
    height = 370,
)
night.save("night-marble.ttf")
println(night)
```

Three things changed from the first sheet:

- **Everything repeats both ways.** `spots` lays each spot down nine times, one sheet's width or height
  apart, so ink that leaves by one edge comes in at the opposite one. The sheet is one line of type tall, so
  lines set at `lineHeight = 1.2` join as well.
- **Five cells, not three.** More cells means longer before you notice the repeat, and a bigger file: this
  one is about 680 KB.
- **Each letter brings the paper for the next.** The sideways sway pushes letters over the edge of their
  cells. If each brought its own paper, it would cover the part of its neighbour that leans into it. So a
  letter draws the cell to its right and then itself. Only the first letter of a line draws its own cell
  too.

You can use any stroke that comes round again: a comb drawn straight down whose spacing divides `wide`, one
drawn sideways whose spacing divides `tall`, or a wave whose length divides either. A single drop or swirl
does not, but there is a place for those below.

A character that is not in `keys`, such as é, is drawn by the browser in another font. It still lands on
paper, because the letter before it brought some, and the pattern starts again after it.

## Other papers

With the font as a function, a new paper is a list of inks and a list of strokes. Each of these fields has
its own:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_marbled_alphabet/papers.png" wait="3.0" capture="box" open-outputs="true" timeout="600" w="1120" h="720" padding="12" embed=true name="marbled-alphabet-papers" alt="Four one-line text fields. Nonpareil: a comb goes down, in dark blue on fine scallops of red, gold, teal and cream. Shell: then the bath sways, in plum on slanted scallops of salmon and pale teal. Water: ink lies on still water, in red on thin wavy grey-blue lines. Taffy: pulled down and back up, in dark blue on thick folded bands of gold, pink and green"}
:::fold the sheet and the font from above
import afield.geometry.marbling.*
import kotlin.random.Random

val cell = 600.0 // the width of every letter
val cells = 5 // the paper repeats after this many letters
val wide = cells * cell
val tall = 1200.0 // and after one line of type

/** Round spots of ink. What crosses one edge of the sheet comes in again at the opposite one. */
fun spots(count: Int, radius: Double, seed: Int) = fline {
    val random = Random(seed)
    repeat(count) {
        val x = random.nextDouble() * wide
        val y = random.nextDouble() * tall
        val r = radius * (0.6 + 0.8 * random.nextDouble())
        for (dx in [-wide, 0.0, wide]) for (dy in [-tall, 0.0, tall]) circle(x + dx, y + dy, r)
    }
}

/** A font on marbled paper: [before] is done to the inks alone, [after] to the inks and the letters. */
fun marbledFont(
    name: String,
    paper: String,
    inks: List<Pair<FLine, String>>,
    before: List<MarblingMap>,
    after: List<MarblingMap>,
    letters: String,
    keys: Iterable<Char> = ' '..'~',
): MadeFont {
    val bath = marbling(wide, tall, hexColor(paper)) {
        for ((shape, ink) in inks) ink(shape, hexColor(ink))
        steps += before + after
    }
    val face = typeface("Monospaced", 1000, bold = true)

    return makeFont(name, colour = true, tolerance = 1.0) {
        ascent = 800
        descent = tall - 800

        // one cell of the sheet, moved so that its left edge is at x
        fun paper(k: Int, x: Double) =
            bath.tile(Rect(k * cell, 0.0, cell, tall), lap = 60.0, tolerance = 1.0).map { it + vec(x - k * cell, -800) }

        fun letter(key: Char, k: Int): FLine {
            val at = vec(k * cell, 800)
            return (face.glyph(key).outline + at).marbled(after, tolerance = 1.0).copy { color = hexColor(letters) } - at
        }

        // every glyph brings the paper for the letter after it, and the first on a line its own as well
        val next = List(cells) { k -> paper((k + 1) % cells, cell) }
        val own = paper(0, 0.0)
        val typed = keys.map { glyph(it, own + next[0] + letter(it, 0), cell, plain = letter(it, 0)) }.reduce { a, b -> a or b }
        val version = List(cells) { k ->
            keys.map { glyph("$it $k", next[k] + letter(it, k), cell, plain = letter(it, k)) }.reduce { a, b -> a or b }
        }
        step("take turns") {
            typed becomes version[1] after typed
            for (k in 0 until cells) typed becomes version[(k + 1) % cells] after version[k]
        }
    }
}
:::endfold

/** Level stripes of ink, one [every] so many units down the sheet. */
fun stripes(every: Double, thickness: Double, from: Double = 0.0) = fline {
    for (n in -20..(2 * tall / every).toInt()) rect(-wide, from + n * every, 3 * wide, thickness)
}
// a wide comb, there and back again
val thereAndBack: List<MarblingMap> = [Comb(vec(420, 0), spacing = tall / 3), Comb(vec(-420, 0), spacing = tall / 3, through = vec(0, tall / 6))]

val lower = ('a'..'z') + ' '
val nonpareil = marbledFont(
    "Nonpareil",
    paper = "#f6efdf",
    inks = [spots(16, 190.0, 1) to "#2f7f78", spots(16, 170.0, 2) to "#e9b63a", spots(14, 150.0, 3) to "#f6efdf", spots(16, 110.0, 4) to "#c8402f"],
    before = thereAndBack,
    after = [Comb(vec(0, 100), spacing = wide / 25)], // twenty-five tines to five letters
    letters = "#14233f",
    keys = lower,
)
val shell = marbledFont(
    "Shell",
    paper = "#f3dfc1",
    inks = [spots(18, 200.0, 5) to "#e8a07c", spots(18, 160.0, 6) to "#f6efdf", spots(20, 100.0, 7) to "#7fb5b0"],
    before = thereAndBack,
    after = [Comb(vec(0, 130), spacing = wide / 22), Wave(vec(80, 0), length = tall)],
    letters = "#3b1530",
    keys = lower,
)
val water = marbledFont(
    "Water",
    paper = "#eef1ea",
    inks = [stripes(60.0, 16.0) to "#6f8f9f"],
    before = [Wave(vec(0, 90), wide / 2), Wave(vec(120, 0), tall), Wave(vec(0, 60), wide / 3, phase = 0.3)],
    after = [Wave(vec(0, 50), wide / 4), Wave(vec(60, 0), tall / 2)],
    letters = "#c23b2a",
    keys = lower,
)
val taffy = marbledFont(
    "Taffy",
    paper = "#f6efdf",
    inks = [stripes(200.0, 100.0) to "#e9b63a", stripes(200.0, 50.0, from = 100.0) to "#d9826b", stripes(400.0, 50.0) to "#2f7f78"],
    before = [Comb(vec(0, 260), spacing = wide / 5)],
    after = [Comb(vec(0, -120), spacing = wide / 10), Wave(vec(50, 0), tall / 2)],
    letters = "#14233f",
    keys = lower,
)
showFigure(
    typeTester(nonpareil to "a comb goes down", shell to "then the bath sways", water to "ink lies on still water", taffy to "pulled down and back up", size = 70, lineHeight = 1.2),
    channel = "type here",
    width = 1040,
    height = 570,
)
for (font in [nonpareil, shell, water, taffy]) println(font)
```

*Nonpareil* and *Shell* have almost the same strokes, and the sway makes the difference. *Water* is level
stripes and five waves, with no comb. *Taffy* is stripes pulled down by a coarse comb, then half way back up
by a finer one after the letters are in. The two `Comb` lines in its list are the ones to play with. `keys =
lower` keeps these fonts small.

## Every word in another ink

A rule can depend on what is written before a letter, so it can carry more than the number of the cell. Here
it also carries an ink, and a space passes on the next one:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_marbled_alphabet/words.png" wait="3.0" capture="box" open-outputs="true" timeout="300" w="1080" h="460" padding="12" embed=true name="marbled-alphabet-words" alt="Three lines on the dark marbled paper: every word dips its pen in the next ink along. The words are pale yellow, orange and light teal in turn, and each line starts again with yellow"}
:::fold the sheet from above, with a list of inks for the letters
import afield.geometry.marbling.*
import kotlin.random.Random

val cell = 600.0 // the width of every letter
val cells = 5 // the paper repeats after this many letters
val wide = cells * cell
val tall = 1200.0 // and after one line of type

/** Round spots of ink. What crosses one edge of the sheet comes in again at the opposite one. */
fun spots(count: Int, radius: Double, seed: Int) = fline {
    val random = Random(seed)
    repeat(count) {
        val x = random.nextDouble() * wide
        val y = random.nextDouble() * tall
        val r = radius * (0.6 + 0.8 * random.nextDouble())
        for (dx in [-wide, 0.0, wide]) for (dy in [-tall, 0.0, tall]) circle(x + dx, y + dy, r)
    }
}

/** A font on marbled paper, with [letters] a list of inks that the words take in turn. */
fun marbledFont(
    name: String,
    paper: String,
    inks: List<Pair<FLine, String>>,
    before: List<MarblingMap>,
    after: List<MarblingMap>,
    letters: List<String>,
    keys: List<Char> = ('a'..'z') + ' ',
): MadeFont {
    val bath = marbling(wide, tall, hexColor(paper)) {
        for ((shape, ink) in inks) ink(shape, hexColor(ink))
        steps += before + after
    }
    val face = typeface("Monospaced", 1000, bold = true)

    return makeFont(name, colour = true, tolerance = 1.0) {
        ascent = 800
        descent = tall - 800

        // one cell of the sheet, moved so that its left edge is at x
        fun paper(k: Int, x: Double) =
            bath.tile(Rect(k * cell, 0.0, cell, tall), lap = 60.0, tolerance = 1.0).map { it + vec(x - k * cell, -800) }

        fun letter(key: Char, k: Int, ink: String): FLine {
            val at = vec(k * cell, 800)
            return (face.glyph(key).outline + at).marbled(after, tolerance = 1.0).copy { color = hexColor(ink) } - at
        }
        val next = List(cells) { k -> paper((k + 1) % cells, cell) }
        val own = paper(0, 0.0)
        val typed = keys.map { glyph(it, own + next[0] + letter(it, 0, letters[0]), cell, plain = letter(it, 0, letters[0])) }
            .reduce { a, b -> a or b }
:::endfold
        // a version for every ink and every cell
        val version = letters.map { ink ->
            List(cells) { k ->
                keys.map { glyph("$it $k $ink", next[k] + letter(it, k, ink), cell, plain = letter(it, k, ink)) }.reduce { a, b -> a or b }
            }
        }
        val space = typed[keys.indexOf(' ')]
        step("take turns, and change ink at a space") {
            typed becomes version[0][1] after typed
            for (c in letters.indices) for (k in 0 until cells) {
                val then = (k + 1) % cells
                space becomes version[(c + 1) % letters.size][then][keys.indexOf(' ')] after version[c][k]
                typed becomes version[c][then] after version[c][k]
            }
        }
    }
}

val words = marbledFont(
    "Three Inks",
    paper = "#141a2b",
    inks = [
        spots(16, 190.0, seed = 1) to "#22406b",
        spots(18, 150.0, seed = 2) to "#2f7f78",
        spots(16, 120.0, seed = 3) to "#141a2b",
        spots(16, 80.0, seed = 4) to "#c8402f",
    ],
    // a wide comb, there and back again
    before = [Comb(vec(420, 0), spacing = tall / 3), Comb(vec(-420, 0), spacing = tall / 3, through = vec(0, tall / 6))],
    // a fine comb, then the whole bath swayed up and down and from side to side
    after = [Comb(vec(0, 90), spacing = wide / 16), Wave(vec(0, 60), length = wide / 2), Wave(vec(60, 0), length = tall)],
    letters = ["#f7e3a8", "#f0a35c", "#8fd3c7"],
)
showFigure(
    typeTester(words to "every word dips\nits pen in the\nnext ink along", size = 80, lineHeight = 1.2),
    channel = "type here",
    width = 1000,
    height = 370,
)
println(words)
```

Put a space in the middle of a word and everything after it changes colour. The paper stays where it is,
because the cells go on counting as before.

## Back in the bath

`toFLines` sets a piece of text in the font and gives you the shapes, in colour. They are filled lines like
any others, so they can go into a new bath, and now nothing has to repeat. This one gets two swirls, a tine
drawn through the middle and two drops in the same place:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_marbled_alphabet/dip.png" wait="3.0" capture="box" open-outputs="true" timeout="600" scale="2" w="760" h="620" padding="12" embed=true name="marbled-alphabet-dip" alt="The words the bath remembers every hand put in it in pale letters on a full sheet of dark marbled paper. A swirl has wound up the th of the, another has carried off the last word, a tine has pulled a furrow down the middle, and a red and yellow drop pushes the ink aside"}
:::fold the sheet and the font from above
import afield.geometry.marbling.*
import kotlin.random.Random

val cell = 600.0 // the width of every letter
val cells = 5 // the paper repeats after this many letters
val wide = cells * cell
val tall = 1200.0 // and after one line of type

/** Round spots of ink. What crosses one edge of the sheet comes in again at the opposite one. */
fun spots(count: Int, radius: Double, seed: Int) = fline {
    val random = Random(seed)
    repeat(count) {
        val x = random.nextDouble() * wide
        val y = random.nextDouble() * tall
        val r = radius * (0.6 + 0.8 * random.nextDouble())
        for (dx in [-wide, 0.0, wide]) for (dy in [-tall, 0.0, tall]) circle(x + dx, y + dy, r)
    }
}

/** A font on marbled paper: [before] is done to the inks alone, [after] to the inks and the letters. */
fun marbledFont(
    name: String,
    paper: String,
    inks: List<Pair<FLine, String>>,
    before: List<MarblingMap>,
    after: List<MarblingMap>,
    letters: String,
    keys: Iterable<Char> = ' '..'~',
): MadeFont {
    val bath = marbling(wide, tall, hexColor(paper)) {
        for ((shape, ink) in inks) ink(shape, hexColor(ink))
        steps += before + after
    }
    val face = typeface("Monospaced", 1000, bold = true)

    return makeFont(name, colour = true, tolerance = 1.0) {
        ascent = 800
        descent = tall - 800

        // one cell of the sheet, moved so that its left edge is at x
        fun paper(k: Int, x: Double) =
            bath.tile(Rect(k * cell, 0.0, cell, tall), lap = 60.0, tolerance = 1.0).map { it + vec(x - k * cell, -800) }

        fun letter(key: Char, k: Int): FLine {
            val at = vec(k * cell, 800)
            return (face.glyph(key).outline + at).marbled(after, tolerance = 1.0).copy { color = hexColor(letters) } - at
        }

        // every glyph brings the paper for the letter after it, and the first on a line its own as well
        val next = List(cells) { k -> paper((k + 1) % cells, cell) }
        val own = paper(0, 0.0)
        val typed = keys.map { glyph(it, own + next[0] + letter(it, 0), cell, plain = letter(it, 0)) }.reduce { a, b -> a or b }
        val version = List(cells) { k ->
            keys.map { glyph("$it $k", next[k] + letter(it, k), cell, plain = letter(it, k)) }.reduce { a, b -> a or b }
        }
        step("take turns") {
            typed becomes version[1] after typed
            for (k in 0 until cells) typed becomes version[(k + 1) % cells] after version[k]
        }
    }
}
:::endfold

:::fold the night paper
val night = marbledFont(
    "Night Marble",
    paper = "#141a2b",
    inks = [
        spots(16, 190.0, seed = 1) to "#22406b",
        spots(18, 150.0, seed = 2) to "#2f7f78",
        spots(16, 120.0, seed = 3) to "#141a2b",
        spots(16, 80.0, seed = 4) to "#c8402f",
    ],
    // a wide comb, there and back again
    before = [Comb(vec(420, 0), spacing = tall / 3), Comb(vec(-420, 0), spacing = tall / 3, through = vec(0, tall / 6))],
    // a fine comb, then the whole bath swayed up and down and from side to side
    after = [Comb(vec(0, 90), spacing = wide / 16), Wave(vec(0, 60), length = wide / 2), Wave(vec(60, 0), length = tall)],
    letters = "#f7e3a8",
)
:::endfold

// type as filled shapes, with blank paper all round it for the strokes to pull in
val words = ["", "  the bath", "remembers", "every hand", " put in it", ""]
val typed = night.toFLines(words.joinToString("\n") { "  " + it.padEnd(13) }, size = 100)
val sheet = marbling(660, 480, paper = hexColor("#141a2b")) {
    for (shape in typed) ink(shape + vec(-120, -40))
    // none of these repeat, so none of them could have gone into the font
    swirl(150, 60, angle = 2.4, radius = 60)
    drop(560, 236, 36, hexColor("#c8402f"))
    drop(560, 236, 24, hexColor("#f7e3a8"))
    swirl(590, 420, angle = -3.0, radius = 62)
    tine(352, 0, vec(0, 40), width = 12)
}
showImg(sheet.raster(1320, samples = 3), maxSide = 1320)
```

Set your own text at the top, then add strokes. [Marbling with lines](marbling.md#four-things-to-do-to-ink)
has the rest of them.

## Cut it out

A program that shows no colour needs something to draw, and `plain` says what: here, the combed letter
without its paper. That is also what you get from `night.typeface(100)`, which is an ordinary `Typeface`. So
a combed word can go anywhere letters can, for example into a solid to print or mill:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_marbled_alphabet/relief.png" wait="3.0" capture="box" open-outputs="true" timeout="300" w="1000" h="560" padding="12" embed=true name="marbled-alphabet-relief" alt="The word inky as a thick grey solid seen from one side, its strokes slanted and their ends cut into the points and hollows the comb left"}
:::fold the sheet and the font from above
import afield.geometry.marbling.*
import kotlin.random.Random

val cell = 600.0 // the width of every letter
val cells = 5 // the paper repeats after this many letters
val wide = cells * cell
val tall = 1200.0 // and after one line of type

/** Round spots of ink. What crosses one edge of the sheet comes in again at the opposite one. */
fun spots(count: Int, radius: Double, seed: Int) = fline {
    val random = Random(seed)
    repeat(count) {
        val x = random.nextDouble() * wide
        val y = random.nextDouble() * tall
        val r = radius * (0.6 + 0.8 * random.nextDouble())
        for (dx in [-wide, 0.0, wide]) for (dy in [-tall, 0.0, tall]) circle(x + dx, y + dy, r)
    }
}

/** A font on marbled paper: [before] is done to the inks alone, [after] to the inks and the letters. */
fun marbledFont(
    name: String,
    paper: String,
    inks: List<Pair<FLine, String>>,
    before: List<MarblingMap>,
    after: List<MarblingMap>,
    letters: String,
    keys: Iterable<Char> = ' '..'~',
): MadeFont {
    val bath = marbling(wide, tall, hexColor(paper)) {
        for ((shape, ink) in inks) ink(shape, hexColor(ink))
        steps += before + after
    }
    val face = typeface("Monospaced", 1000, bold = true)

    return makeFont(name, colour = true, tolerance = 1.0) {
        ascent = 800
        descent = tall - 800

        // one cell of the sheet, moved so that its left edge is at x
        fun paper(k: Int, x: Double) =
            bath.tile(Rect(k * cell, 0.0, cell, tall), lap = 60.0, tolerance = 1.0).map { it + vec(x - k * cell, -800) }

        fun letter(key: Char, k: Int): FLine {
            val at = vec(k * cell, 800)
            return (face.glyph(key).outline + at).marbled(after, tolerance = 1.0).copy { color = hexColor(letters) } - at
        }

        // every glyph brings the paper for the letter after it, and the first on a line its own as well
        val next = List(cells) { k -> paper((k + 1) % cells, cell) }
        val own = paper(0, 0.0)
        val typed = keys.map { glyph(it, own + next[0] + letter(it, 0), cell, plain = letter(it, 0)) }.reduce { a, b -> a or b }
        val version = List(cells) { k ->
            keys.map { glyph("$it $k", next[k] + letter(it, k), cell, plain = letter(it, k)) }.reduce { a, b -> a or b }
        }
        step("take turns") {
            typed becomes version[1] after typed
            for (k in 0 until cells) typed becomes version[(k + 1) % cells] after version[k]
        }
    }
}
:::endfold

:::fold the night paper
val night = marbledFont(
    "Night Marble",
    paper = "#141a2b",
    inks = [
        spots(16, 190.0, seed = 1) to "#22406b",
        spots(18, 150.0, seed = 2) to "#2f7f78",
        spots(16, 120.0, seed = 3) to "#141a2b",
        spots(16, 80.0, seed = 4) to "#c8402f",
    ],
    // a wide comb, there and back again
    before = [Comb(vec(420, 0), spacing = tall / 3), Comb(vec(-420, 0), spacing = tall / 3, through = vec(0, tall / 6))],
    // a fine comb, then the whole bath swayed up and down and from side to side
    after = [Comb(vec(0, 90), spacing = wide / 16), Wave(vec(0, 60), length = wide / 2), Wave(vec(60, 0), length = tall)],
    letters = "#f7e3a8",
)
:::endfold

// the combed letters by themselves, as an ordinary typeface
val word = layoutText("inky", night.typeface(100))
showMesh(word.toMesh(depth = 22, centre = true), channel = "relief", height = 420)
```

For a pen plotter or a knife, take the outlines with `layoutText("inky", night.typeface(100)).toFLines()`
and write them with [`plotterSvg`](knight_tour_workshop.md#a-plotter-sheet).

## Where to go next

- Open the [marbled_alphabet](agent_transcripts.md#marbled_alphabet) starting point, which has all of these
  boxes ready to change.
- [Marbling with lines](marbling.md) has more papers to borrow strokes from, and a bath to work with your
  hands.
- [Making a font](typography_examples.md#making-a-font) has fonts that draw charts, grow vines and add
  numbers.
- [Growing a floral alphabet](floral_patterns.md) clips Voronoi rings to a letter, and grows vines along their edges.
- [Letters That Dance](chain_dancing_letters.md#type-in-it) has a font in which each letter is one pose further into a dance.
- [A Dancer Combs the Ink](chain_danced_marbling.md) lets a recorded dance hold the comb.
- [A Word Cut as a Stencil](chain_stencil_bridges.md) is for when you do take a knife to the letters.
