# Field Document: fonts_that_compute

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 5 — letters that sort themselves

<!-- field-box id="font_sorting" index="0" -->

```edn [field-box id="font_sorting" role="properties"]
{"id" "font_sorting" "index" 0 "name" "5 — letters that sort themselves" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "5 — letters that sort themselves" "_tombstone" false "frame" #afield/rect [60.0 1120.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "font_sorting_code_.kt" "lines" 17 "characters" 508 "sha256" "fcfedeff2a2da7914f1aed5351bdec5d9529086f4f28617ffb2c4eb33f6105d4"}]}
```

```kotlin [field-property box="font_sorting" name="code" path="font_sorting_code_.kt"]
val sorted = makeFont("Sorted") {
    take(typeface("SansSerif"), " ")
    val letter = take(typeface("SansSerif"), 'a'..'z')
    repeat(12) { pass ->
        step("pass ${pass + 1}") {
            for (n in 0..24) letter[n + 1..25] + letter[n] becomes letter[n] + letter[n + 1..25]
        }
    }
}
showFigure(
    typeTester(sorted to "listen silent enlist tinsel", size = 56),
    channel = "type here",
    width = 900,
    height = 160,
)
showTrace(sorted.trace("listen"), width = 620)
println(sorted)
```

## 2. 3 — an ornament you can type

<!-- field-box id="font_vine" index="1" -->

```edn [field-box id="font_vine" role="properties"]
{"id" "font_vine" "index" 1 "name" "3 — an ornament you can type" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 — an ornament you can type" "_tombstone" false "frame" #afield/rect [60.0 560.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "font_vine_code_.kt" "lines" 64 "characters" 2496 "sha256" "206779d5f68810f9ff5b5413498d6241584dd7a5d221e7dcd17ba1edcd398241"}]}
```

```kotlin [field-property box="font_vine" name="code" path="font_vine_code_.kt"]
val stem = vec(0.25, 0.55, 0.32, 1.0)
val green = vec(0.45, 0.75, 0.35, 1.0)
val red = vec(0.86, 0.24, 0.30, 1.0)
val gold = vec(0.98, 0.75, 0.25, 1.0)

fun leaf(x: Double, y: Double, angle: Double, length: Double) = fline {
    moveTo(0, 0)
    cubicTo(length * 0.25, -length * 0.42, length * 0.75, -length * 0.3, length, 0)
    cubicTo(length * 0.7, length * 0.22, length * 0.3, length * 0.2, 0, 0)
    color = green
}.transform { p -> vec(x + p.x * cos(angle) - p.y * sin(angle), y + p.x * sin(angle) + p.y * cos(angle), 0) }

// Every piece enters and leaves at the same height with the same slope, so any two of them join.
fun wave(side: Int) = fline {
    moveTo(0, -300)
    cubicTo(110, -300 - side * 230, 290, -300 - side * 230, 400, -300)
    color = stem
    thickness = 38.0
}

val vine = makeFont("Vine", colour = true) {
    val key = glyph('~', [wave(1)], advance = 400)
    val root = glyph(
        "root",
        [
            fline {
                moveTo(210, -330)
                cubicTo(130, -400, 60, -250, 170, -200)
                cubicTo(330, -140, 420, -420, 220, -480)
                cubicTo(20, -520, -60, -180, 130, -90)
                cubicTo(270, -30, 340, -175, 400, -300)
                color = stem
                thickness = 38.0
            },
        ],
        advance = 400,
    )
    val over =
        glyph("over", [wave(1), leaf(200.0, -480.0, -2.2, 260.0), leaf(215.0, -470.0, -0.75, 300.0)], advance = 400)
    val under =
        glyph("under", [wave(-1), leaf(200.0, -120.0, 2.2, 260.0), leaf(215.0, -130.0, 0.75, 300.0)], advance = 400)
    fun bloom(side: Int) = [
        fline {
            moveTo(0, -300)
            cubicTo(90, -300 - side * 190, 180, -300 - side * 160, 330, -300)
            color = stem
            thickness = 38.0
        },
    ] +
            List(8) { leaf(400.0, -300.0, it * PI / 4, 250.0).copy { color = red } } +
            textCircle(85, vec(400, -300)).copy { color = gold }
    val bloomOver = glyph("bloomOver", bloom(1), advance = 700)
    val bloomUnder = glyph("bloomUnder", bloom(-1), advance = 700)

    step("grow") {
        val rising = root or under
        key becomes over after rising before key
        key becomes under after over before key
        key becomes bloomOver after rising
        key becomes bloomUnder after over
        key becomes root before key
    }
}
showFigure(typeTester(vine to "~~~~~~~~\n~~~~\n~~", size = 72), channel = "type here", width = 900, height = 345)
```

## 3. 2 — letters that take turns

<!-- field-box id="font_cuttings" index="2" -->

```edn [field-box id="font_cuttings" role="properties"]
{"id" "font_cuttings" "index" 2 "name" "2 — letters that take turns" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 — letters that take turns" "_tombstone" false "frame" #afield/rect [1140.0 60.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "font_cuttings_code_.kt" "lines" 26 "characters" 1060 "sha256" "d66ca519eca22ce0bce48ace8182968561e2d63120364500271eabb9dfbf96f1"}]}
```

```kotlin [field-property box="font_cuttings" name="code" path="font_cuttings_code_.kt"]
val sans = typeface("SansSerif", bold = true)
val serif = typeface("Serif", 1000, italic = true)
val mono = typeface("Monospaced", 1000, bold = true)

val cuttings = makeFont("Cuttings") {
    val letters = ('a'..'z') + ('A'..'Z')
    val plain = take(sans, letters)
    take(sans, " .,;:!?'-")

    val italic = glyphs("italic", letters.size) { serif.glyph(letters[it]).outline }
    val tile =
        glyphs("tile", letters.size, advance = 760) { i ->
            val letter = mono.glyph(letters[i])
            val slab = fline {
                data("m l+", [vec(20, 230), vec(735, 200), vec(745, -800), vec(35, -780), vec(20, 230)])
            }
            slab.byDifferenceWith(letter.outline.transform { p -> vec(p.x + 380 - letter.bounds.cx, p.y, 0) })
        }

    step("take turns") {
        plain becomes italic after plain
        plain becomes tile after italic
    }
}
val line = "Mississippi bookkeeper,\nno letter looks like the last"
showFigure(typeTester(cuttings to line, size = 60), channel = "type here", width = 1000, height = 240)
```

## 4. 1 — digits that draw themselves

<!-- field-box id="font_spark" index="3" -->

```edn [field-box id="font_spark" role="properties"]
{"id" "font_spark" "index" 3 "name" "1 — digits that draw themselves" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 — digits that draw themselves" "_tombstone" false "frame" #afield/rect [60.0 60.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "font_spark_code_.kt" "lines" 50 "characters" 1893 "sha256" "254f669e1e4768e245dfa7d8014a0ec0585ac2fd0e3bd5bd218a71a4fd35cbab"}]}
```

```kotlin [field-property box="font_spark" name="code" path="font_spark_code_.kt"]
val face = typeface("SansSerif")
val spark = makeFont("Spark") {
    take(face, ' '..'~')
    val digit = anyOf('0'..'9')
    val letter = anyOf('a'..'z') or anyOf('A'..'Z')

    fun height(n: Int) = -60.0 - n * 75

    // A bar for each digit. The start and stop glyphs take the place of the brackets.
    val start = blank("start", advance = 60)
    val stop = blank("stop", advance = 60)
    val bar =
        glyphs("bar", 10, advance = 130) { n ->
            fline { data("m l+", [vec(15, 0), vec(115, 0), vec(115, height(n)), vec(15, height(n))]) }
        }
    step("bars") {
        // The bracket of x[12] belongs to the x.
        leave(anyOf("[")) after letter
        anyOf("[") becomes start before digit
        digit becomes bar after (start or bar)
        anyOf("]") becomes stop after bar
    }

    // A line needs to know where it is going: one glyph for every pair of neighbouring digits.
    val begin = blank("begin", advance = 90)
    val end = blank("end", advance = 60)
    val link =
        glyphs("link", 100, advance = 150) { n ->
            fline {
                moveTo(0, height(n / 10))
                lineTo(150, height(n % 10))
                thickness = 44.0
            }
        }
    val last = glyphs("last", 10, advance = 60) { n -> textCircle(62, vec(0, height(n))) }
    step("lines") {
        anyOf("{") becomes begin before digit
        for (n in digit.indices) digit becomes link[n..99 step 10] after (begin or link) before digit[n]
        digit becomes last after (begin or link)
        anyOf("}") becomes end after last
    }
}

val note =
    """
    Rain in the last fortnight [02590431000276], and
    the tide at the bridge {135788754210124578875}.
    An array is still an array: x[12] = 7, {a: 1}""".trimIndent()
showFigure(typeTester(spark to note, size = 40), channel = "type here", width = 1000, height = 235)
println(spark)
```

## 5. 4 — a font that adds

<!-- field-box id="font_adder" index="4" -->

### Narrative

From `code`

Ten digits and two signs, each drawn as one or two strokes.

```edn [field-box id="font_adder" role="properties"]
{"id" "font_adder" "index" 4 "name" "4 — a font that adds" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 — a font that adds" "_tombstone" false "frame" #afield/rect [1140.0 560.0 300.0 90.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "font_adder_code_.kt" "lines" 112 "characters" 3875 "sha256" "5b0075c3c291b8f82ff943dc8bbab4f9a2cf30a0d0dc32d734b79a267c9438c2"}]}
```

```kotlin [field-property box="font_adder" name="code" path="font_adder_code_.kt"]
// Ten digits and two signs, each drawn as one or two strokes.
fun pen(draw: FLine.() -> Unit) = fline(draw).also { it.thickness = 64.0 }
fun loop(y: Double, rx: Double, ry: Double) = textCircle(1).transform { p -> vec(250 + p.x * rx, y + p.y * ry, 0) }
fun six() = pen {
    moveTo(350, -665)
    cubicTo(200, -560, 80, -380, 80, -220)
    cubicTo(80, 28, 420, 28, 420, -220)
    cubicTo(420, -460, 130, -470, 85, -250)
}
val strokes: List<FLine> = [
    loop(-350.0, 170.0, 315.0),
    pen {
        moveTo(130, -560)
        lineTo(280, -665)
        lineTo(280, -35)
    },
    pen {
        moveTo(90, -500)
        cubicTo(90, -725, 410, -725, 410, -500)
        cubicTo(410, -330, 120, -200, 85, -35)
        lineTo(420, -35)
    },
    pen {
        moveTo(95, -665)
        lineTo(395, -665)
        lineTo(235, -410)
        cubicTo(480, -410, 480, -35, 235, -35)
        cubicTo(150, -35, 100, -75, 80, -130)
    },
    pen {
        moveTo(340, -35)
        lineTo(340, -665)
        lineTo(65, -205)
        lineTo(440, -205)
    },
    pen {
        moveTo(390, -665)
        lineTo(130, -665)
        lineTo(110, -375)
        cubicTo(200, -460, 420, -430, 420, -230)
        cubicTo(420, 25, 130, 10, 80, -115)
    },
    six(),
    pen {
        moveTo(75, -665)
        lineTo(420, -665)
        cubicTo(300, -480, 215, -280, 195, -35)
    },
    loop(-510.0, 140.0, 155.0).also { it.nodes += loop(-195.0, 170.0, 160.0).nodes },
    six().transform { p -> vec(500 - p.x, -700 - p.y, 0) },
].map { line -> line.copy { thickness = 64.0 } }

val places = 3
val sum = makeFont("Sum") {
    val digit = glyphs('0'..'9', advance = 540) { strokes[it - '0'] }
    val plus = glyph('+', advance = 560) {
        moveTo(90, -300)
        lineTo(470, -300)
        moveTo(280, -490)
        lineTo(280, -110)
        thickness = 64.0
    }
    val equals = glyph('=', advance = 560) {
        moveTo(90, -390)
        lineTo(470, -390)
        moveTo(90, -210)
        lineTo(470, -210)
        thickness = 64.0
    }

    val slot = blank("slot")
    val pad = blank("pad")
    val total =
        glyphs("sum", 19) { typeface("SansSerif", 600).layout("$it").toFLine(filled = true, stroked = false) }
    val done = digit.again("done")
    val carry = digit.again("carry")
    val hidden = blank("hidden")

    step("make room for the answer") {
        // Leave a first number that is too long alone. It would give a wrong answer.
        for (n in 0..places) leave(equals) after digit * (places + 1) + plus + digit * n
        for (n in 1..places) equals becomes equals + slot * (places + 1) after digit + plus + digit * n
    }
    step("line up the columns") {
        for (n in 1 until places) plus becomes plus + pad * (places - n) before digit * n + equals + slot
    }
    step("copy the second number") {
        slot becomes total[0] after equals
        for (place in 0 until places) {
            val between = (digit or pad) * place + equals + total * (places - place)
            for (n in digit.indices) slot becomes total[n] after digit[n] + between
            slot becomes total[0] after pad + between
        }
    }
    step("add the first number") {
        for (place in 0 until places) for (n in 1..9) {
            total[0..9] becomes
                total[n..n + 9] after
                digit[n] + digit * place + plus + (digit or pad) * places + equals + total * (places - place)
        }
    }
    step("carry, from the right", fromEnd = true) {
        val result = done or carry
        total[0..18] becomes result[1..19] before carry
        total becomes result[0..18]
    }
    step("drop the leading zeros") {
        done[0] becomes hidden after (equals or hidden) before (done or carry)
    }
}
showFigure(typeTester(sum to "27+58=\n999+1=\n0+0="), channel = "type here", width = 900, height = 330)
showTrace(sum.trace("27+58="))
```

