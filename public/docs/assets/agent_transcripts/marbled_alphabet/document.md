# Field Document: marbled_alphabet

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 7 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 5 — every word in another ink

<!-- field-box id="marbled_words" index="0" -->

```edn [field-box id="marbled_words" role="properties"]
{"id" "marbled_words" "index" 0 "name" "5 — every word in another ink" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "5 — every word in another ink" "_tombstone" false "frame" #afield/rect [60.0 1860.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "marbled_words_code_.kt" "lines" 97 "characters" 3816 "sha256" "d4f81e3a990683f2513a1a7908e3395480d58bef07160a6a3a8ffb97c4515e7b"}]}
```

```kotlin [field-property box="marbled_words" name="code" path="marbled_words_code_.kt"]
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
        val typed =
            keys
                .map { glyph(it, own + next[0] + letter(it, 0, letters[0]), cell, plain = letter(it, 0, letters[0])) }
                .reduce { a, b -> a or b }
        // a version for every ink and every cell
        val version = letters.map { ink ->
            List(cells) { k ->
                keys
                    .map { glyph("$it $k $ink", next[k] + letter(it, k, ink), cell, plain = letter(it, k, ink)) }
                    .reduce { a, b -> a or b }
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
    before =
        [Comb(vec(420, 0), spacing = tall / 3), Comb(vec(-420, 0), spacing = tall / 3, through = vec(0, tall / 6))],
    // a fine comb, then the whole bath swayed up and down and from side to side
    after =
        [Comb(vec(0, 90), spacing = wide / 16), Wave(vec(0, 60), length = wide / 2), Wave(vec(60, 0), length = tall)],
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

## 2. 1 — a first sheet

<!-- field-box id="marbled_first" index="1" -->

```edn [field-box id="marbled_first" role="properties"]
{"id" "marbled_first" "index" 1 "name" "1 — a first sheet" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 — a first sheet" "_tombstone" false "frame" #afield/rect [60.0 60.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "marbled_first_code_.kt" "lines" 52 "characters" 1897 "sha256" "b051188ed4d003bfb164eca304d6fab81d49f3e2532815d7cd9cc7230b8a2502"}]}
```

```kotlin [field-property box="marbled_first" name="code" path="marbled_first_code_.kt"]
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

## 3. 2 — six letters pulled apart

<!-- field-box id="marbled_apart" index="2" -->

```edn [field-box id="marbled_apart" role="properties"]
{"id" "marbled_apart" "index" 2 "name" "2 — six letters pulled apart" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 — six letters pulled apart" "_tombstone" false "frame" #afield/rect [1560.0 60.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "marbled_apart_code_.kt" "lines" 36 "characters" 1334 "sha256" "0e0ec797b838c40d292de2bd3b30b61c9ee7e524850eb4a8e7c758e9773620c8"}]}
```

```kotlin [field-property box="marbled_apart" name="code" path="marbled_apart_code_.kt"]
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

// six letters with their cells of paper, pulled apart
showPlane(
    "marble"
        .flatMapIndexed { n, key -> (paper[n % cells] + letter(key, n % cells)).map { it + vec(n * (cell + 110), 0) } },
    width = 1000,
    height = 330,
)
```

## 4. 4 — four other papers

<!-- field-box id="marbled_papers" index="3" -->

```edn [field-box id="marbled_papers" role="properties"]
{"id" "marbled_papers" "index" 3 "name" "4 — four other papers" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 — four other papers" "_tombstone" false "frame" #afield/rect [1560.0 960.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "marbled_papers_code_.kt" "lines" 135 "characters" 4921 "sha256" "3fb7b45c85301540e2497a34cea4ddd46eb8d336d2ebbdc0899ad69ae859bb26"}]}
```

```kotlin [field-property box="marbled_papers" name="code" path="marbled_papers_code_.kt"]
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

/** Level stripes of ink, one [every] so many units down the sheet. */
fun stripes(every: Double, thickness: Double, from: Double = 0.0) = fline {
    for (n in -20..(2 * tall / every).toInt()) rect(-wide, from + n * every, 3 * wide, thickness)
}
// a wide comb, there and back again
val thereAndBack: List<MarblingMap> =
    [Comb(vec(420, 0), spacing = tall / 3), Comb(vec(-420, 0), spacing = tall / 3, through = vec(0, tall / 6))]

val lower = ('a'..'z') + ' '
val nonpareil = marbledFont(
    "Nonpareil",
    paper = "#f6efdf",
    inks = [
        spots(16, 190.0, 1) to "#2f7f78",
        spots(16, 170.0, 2) to "#e9b63a",
        spots(14, 150.0, 3) to "#f6efdf",
        spots(16, 110.0, 4) to "#c8402f",
    ],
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
    inks = [
        stripes(200.0, 100.0) to "#e9b63a",
        stripes(200.0, 50.0, from = 100.0) to "#d9826b",
        stripes(400.0, 50.0) to "#2f7f78",
    ],
    before = [Comb(vec(0, 260), spacing = wide / 5)],
    after = [Comb(vec(0, -120), spacing = wide / 10), Wave(vec(50, 0), tall / 2)],
    letters = "#14233f",
    keys = lower,
)
showFigure(
    typeTester(
        nonpareil to "a comb goes down",
        shell to "then the bath sways",
        water to "ink lies on still water",
        taffy to "pulled down and back up",
        size = 70,
        lineHeight = 1.2,
    ),
    channel = "type here",
    width = 1040,
    height = 570,
)
for (font in [nonpareil, shell, water, taffy]) println(font)
```

## 5. 6 — back in the bath

<!-- field-box id="marbled_dip" index="4" -->

```edn [field-box id="marbled_dip" role="properties"]
{"id" "marbled_dip" "index" 4 "name" "6 — back in the bath" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "6 — back in the bath" "_tombstone" false "frame" #afield/rect [1560.0 1860.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "marbled_dip_code_.kt" "lines" 98 "characters" 4001 "sha256" "5551db4cf7b05db79129f9ec4b9b483536f16171ee97db51e135a89dc42d9f0b"}]}
```

```kotlin [field-property box="marbled_dip" name="code" path="marbled_dip_code_.kt"]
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

## 6. 3 — a night sheet

<!-- field-box id="marbled_night" index="5" -->

```edn [field-box id="marbled_night" role="properties"]
{"id" "marbled_night" "index" 5 "name" "3 — a night sheet" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 — a night sheet" "_tombstone" false "frame" #afield/rect [60.0 960.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "marbled_night_code_.kt" "lines" 92 "characters" 3516 "sha256" "b15718fae33b0a2cbe421f0ac0bb58f6cf56c3d9dc59a49fb42958e9da0c85c7"}]}
```

```kotlin [field-property box="marbled_night" name="code" path="marbled_night_code_.kt"]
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

## 7. 7 — cut it out

<!-- field-box id="marbled_relief" index="6" -->

```edn [field-box id="marbled_relief" role="properties"]
{"id" "marbled_relief" "index" 6 "name" "7 — cut it out" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "7 — cut it out" "_tombstone" false "frame" #afield/rect [60.0 2760.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "marbled_relief_code_.kt" "lines" 88 "characters" 3477 "sha256" "79d3ee42c9036c5cf2b4de0a1ff627cc4a6d8c1e87ba7850d905b19d28105a44"}]}
```

```kotlin [field-property box="marbled_relief" name="code" path="marbled_relief_code_.kt"]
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

// the combed letters by themselves, as an ordinary typeface
val word = layoutText("inky", night.typeface(100))
showMesh(word.toMesh(depth = 22, centre = true), channel = "relief", height = 420)
```

