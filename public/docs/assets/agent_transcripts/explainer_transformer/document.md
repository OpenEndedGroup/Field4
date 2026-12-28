# Field Document: explainer_transformer

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 11 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. circuits

<!-- field-box id="hand_circuits" index="0" -->

### Narrative

From `code`

Four circuits, written by hand. None of these numbers was trained: each has a reason, given beside it.

```edn [field-box id="hand_circuits" role="properties"]
{"id" "hand_circuits" "index" 0 "name" "circuits" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "circuits" "_tombstone" false "frame" #afield/rect [1280.0 80.0 440.0 100.0] "box_kind" "shared-kotlin"} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_circuits_code_.kt" "lines" 157 "characters" 7197 "sha256" "63350b1bc3881932ba568bb5f1c0a711d796f5cd7b0001c2a2399b80cb082cc5"}]}
```

```kotlin [field-property box="hand_circuits" name="code" path="hand_circuits_code_.kt"]
// Four circuits, written by hand. None of these numbers was trained: each has a reason, given beside it.
object Circuits {
    // Reads letters. Token 0 stands for the start of the page, and is never predicted.
    // The rest are in the order a typesetter would keep them, commonest first.
    const val LETTERS = "^ etaoinshrdlcumwfgypbvk.,'-jxqz"

    fun letters(text: String) = [0] + text.lowercase().map { max(1, LETTERS.indexOf(it)) }

    // 1. Copy. Find where these last few letters stood before, and bet on the letter that came next.
    fun copying(bet: Double = 10.0, need: Int = 2, sharp: Double = 20.0): Transformer {
        val one = Lane(0)
        val start = Lane(1)
        val place = Lane(2)
        val square = Lane(3)
        val letter = Lane(4, LETTERS.length)
        val back = 3 { Lane(4 + LETTERS.length * (it + 1), LETTERS.length) }
        val guess = Lane(4 + LETTERS.length * 4, LETTERS.length)

        // Three heads, each looking a fixed number of letters back. The score is a parabola over the
        // line, 2(place − k)·place' − place'², and its top is at the letter k back.
        fun lookBack(k: Int) = Head(
            query = Weights([Wire(place.at, 0, 2f), Wire(one.at, 0, -2f * k), Wire(one.at, 1, -1f)]),
            key = Weights([Wire(place.at, 0, sharp.toFloat()), Wire(square.at, 1, sharp.toFloat())]),
            value = Weights(letter.into(back[k - 1], 1)),
        )

        /*
        One head that compares. "My letter, and the two before it" meets "the three letters before me".
        The nearest letter counts for 4, the next for 2, the third for 1; the start of the page offers a fixed
        score, so that a poor match loses to it and the head says nothing.
        */
        val asked = 3 { Lane(it * LETTERS.length, LETTERS.length) }
        val anything = Lane(3 * LETTERS.length)
        val enough = [3.5, 5.5, 6.5][need - 1]
        val compare = Head(
            query = Weights(
                letter.into(asked[0], 4) +
                    back[0].into(asked[1], 2) +
                    back[1].into(asked[2], 1) +
                    one.into(anything, enough),
            ),
            key = Weights(
                back[0].into(asked[0], 20) +
                    back[1].into(asked[1], 20) +
                    back[2].into(asked[2], 20) +
                    start.into(anything, 20),
            ),
            value = Weights(letter.into(guess, 1, skip = 1)),
        )
        return Transformer(
            width = guess.at + guess.width,
            tokens = Weights(
                LETTERS.indices.map { Wire(it, letter[it], 1f) } +
                    LETTERS.indices.map { Wire(it, one.at, 1f) } +
                    Wire(0, start.at, 1f),
            ),
            places =
                Weights((1..99).flatMap { [Wire(it, place.at, it.toFloat()), Wire(it, square.at, it.toFloat() * it)] }),
            layers = [[lookBack(1), lookBack(2), lookBack(3)], [compare]],
            // Before any bet, each letter down the typesetter's order is likelier than the next by a fifth of a bit.
            unembed = Weights(
                guess.into(Lane(0, guess.width), bet) +
                    LETTERS.indices.map { Wire(one.at, it, if (it == 0) -60f else -0.2f * it * ln(2f)) },
            ),
        )
    }

    // 2. Count. Share your attention equally with everything so far, and see how much the start of the page got.
    fun counting(pull: Double = 0.0, longest: Int = 64): Transformer {
        val one = Lane(0)
        val start = Lane(1)
        val share = Lane(2)
        val even = Head(
            query = Weights(one.into(Lane(0), 1)),
            key = Weights(start.into(Lane(0), pull)),
            value = Weights(start.into(share, 1)),
        )
        return Transformer(
            width = 3,
            tokens = Weights(LETTERS.indices.map { Wire(it, one.at, 1f) } + Wire(0, start.at, 1f)),
            places = Weights([]),
            layers = [[even]],
            // One straight line for each answer. With m tokens the share is 1/m, and line m is then the highest.
            unembed = Weights(
                (1..longest + 1).flatMap { m ->
                    [Wire(one.at, m - 1, 12f * m * m), Wire(share.at, m - 1, -8f * m * m * m)]
                },
            ),
        )
    }

    // 3. Erase. Add something huge and take it away again; a Float cannot hold both, and the small one is lost.
    fun erasing(held: Float, power: Int, next: Float = 0f): Transformer {
        val one = Lane(0)
        val cell = Lane(1)
        fun add(x: Float) = Neurons(reads = Weights(one.into(Lane(0), 1)), writes = Weights([Wire(0, cell.at, x)]))
        val huge = 2.0.pow(power).toFloat()
        return Transformer(
            width = 2,
            tokens = Weights([Wire(0, one.at, 1f), Wire(0, cell.at, held)]),
            places = Weights([]),
            layers = [[add(huge)], [add(-huge)], [add(next)]],
            unembed = Weights([Wire(cell.at, 0, 1f)]),
        )
    }

    // 4. Add. Keep each number as its remainders, add those, and let every possible answer say how well it fits.
    const val PLUS = 1001
    const val EQUALS = 1002

    fun adding(dials: List<Int> = [7, 11, 13], wrap: Boolean = true): Transformer {
        val one = Lane(0)
        val number = Lane(1)
        val held = Lane(2, dials.size)
        val sum = Lane(2 + dials.size, dials.size)

        // Half of the attention goes to each number, so twice what it brings back is the sum.
        val gather = Head(
            query = Weights(one.into(Lane(0), 1)),
            key = Weights(number.into(Lane(0), 40)),
            value = Weights(held.into(sum, 2)),
        )
        // Two neurons to a dial. Together they fire 1 when the sum has gone past the top, and take one turn off.
        val turn = Neurons(
            reads = Weights(
                dials.flatMapIndexed { d, p ->
                    val below = sum.wire(d, 2 * d, 1) + one.wire(0, 2 * d, 1 - p)
                    below + sum.wire(d, 2 * d + 1, 1) + one.wire(0, 2 * d + 1, -p)
                },
            ),
            writes = Weights(
                dials.flatMapIndexed { d, p ->
                    Lane(2 * d, 2).let { it.wire(0, sum[d], -p) + it.wire(1, sum[d], p) }
                },
            ),
        )
        return Transformer(
            width = sum.at + dials.size,
            tokens = Weights(
                (0..EQUALS).map { Wire(it, one.at, 1f) } +
                    (0..1000).flatMap { n ->
                        dials.mapIndexed { d, p -> Wire(n, held[d], (n % p).toFloat()) } + Wire(n, number.at, 1f)
                    },
            ),
            places = Weights([]),
            layers = if (wrap) [[gather], [turn]] else [[gather]],
            // The parabola again: 2·r·sum − r² is highest where the answer's remainder r is the sum's.
            unembed = Weights(
                (0..1000).flatMap { n ->
                    dials.flatMapIndexed { d, p ->
                        (n % p).let { r -> sum.wire(d, n, 24 * r) + one.wire(0, n, -12 * r * r) }
                    }
                },
            ),
        )
    }
}
```

## 2. erase

<!-- field-box id="hand_erase" index="1" -->

### Narrative

From `code`

A Float keeps 24 binary digits in a row. Slide them up to make room for a huge number, and the small one falls off.

```edn [field-box id="hand_erase" role="properties"]
{"id" "hand_erase" "index" 1 "name" "erase" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "erase" "_tombstone" false "frame" #afield/rect [3680.0 1040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_erase_code_.kt" "lines" 176 "characters" 6657 "sha256" "1f11300e34735f784dc4fe0d7ecb297359371db378e581eac29ff80bb9f1d45c"}]}
```

```kotlin [field-property box="hand_erase" name="code" path="hand_erase_code_.kt"]
// A Float keeps 24 binary digits in a row. Slide them up to make room for a huge number, and the small one falls off.
var held = 37.625
var power = 124.0
var touched = false

var powerSlider: ControlValueHandle<Double>? = null
controlGroup {
    slider("number", 0.0, 63.0, step = 0.125, initialValue = held) { held = it }
    powerSlider = slider("power of two", 0.0, 127.0, step = 1.0, initialValue = power) {
        power = it
        touched = true
    }
}
// Setting up a control calls it with the value it had last time. Only what you do from here on counts.
touched = false

val W = 860.0
val H = 450.0
val gold = vec(1.0, 0.80, 0.36, 1.0)
val mint = vec(0.36, 0.95, 0.82, 1.0)
val coral = vec(1.0, 0.36, 0.45, 1.0)

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

// A rectangle with round corners.
fun pill(r: Rect, round: Double, ink: Vec4, full: Boolean = true) = fline {
    val k = min(round, min(r.w, r.h) / 2)
    val c = k * 0.45
    val (right, low) = r.x + r.w to r.y + r.h
    moveTo(r.x + k, r.y)
    lineTo(right - k, r.y)
    cubicTo(right - c, r.y, right, r.y + c, right, r.y + k)
    lineTo(right, low - k)
    cubicTo(right, low - c, right - c, low, right - k, low)
    lineTo(r.x + k, low)
    cubicTo(r.x + c, low, r.x, low - c, r.x, low - k)
    lineTo(r.x, r.y + k)
    cubicTo(r.x, r.y + c, r.x + c, r.y, r.x + k, r.y)
    close()
    filled = full
    stroked = !full
    thickness = 1.4
    color = ink
}

fun disc(x: Double, y: Double, r: Double, ink: Vec4, full: Boolean = true) = fline {
    circle(x, y, r)
    filled = full
    stroked = !full
    thickness = 1.2
    color = ink
}

// Above, every binary place from 2^127 to 2^-6, to scale. Below, the eighteen from 2^11 to 2^-6, close up.
fun far(place: Double) = 832 - (place + 6) * 6.06
fun near(place: Double) = 818 - (place + 6) * 44.8

fun digit(x: Double, place: Int) = floor(x / 2.0.pow(place)).mod(2.0) == 1.0

fun picture(at: Double): List<FLine> {
    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    val cells = Circuits.erasing(held.toFloat(), power.toInt()).streams([0]).map { it[0][1] }
    val lowest = at - 23.5 // half a place below the last digit the huge number can hold
    fun kept(place: Double) = place > lowest

    // The window of 24 digits, on both rulers.
    val frame = Rect(far(at + 0.5), 62.0, far(at - 23.5) - far(at + 0.5), 30.0)
    drawn += pill(frame, 8.0, gold.faded(0.12), true)
    drawn += pill(frame, 8.0, gold.faded(0.9), false)
    drawn +=
        words(
            "2^${power.toInt()} and the 23 places below it",
            (frame.x + frame.w / 2).coerceIn(150.0, 700.0),
            46.0,
            13.0,
            gold,
        )
    for (place in 127 downTo -6) {
        val on = place == power.toInt() && abs(at - power) < 0.5
        val small = held > 0 && digit(held, place)
        val ink = if (on) gold else if (small) (if (kept(place.d)) mint else coral) else vec(1, 1, 1, 0.22)
        drawn += disc(far(place.d), 77.0, if (on || small) 2.7 else 1.2, ink)
        if (place % 16 == 0) drawn += words("2^$place", far(place.d), 112.0, 10.0, vec(1, 1, 1, 0.45))
    }
    // The lower ruler opens out of the end of the upper one, like the beam of a lamp.
    drawn += fline {
        moveTo(far(11.5), 88)
        lineTo(far(-6.5), 88)
        lineTo(near(-6.5), 196)
        lineTo(near(11.5), 196)
        close()
        filled = true
        stroked = false
        color = vec(0.5, 0.6, 1.0, 0.055)
    }
    val edge = near(lowest)
    if (edge > near(11.5)) {
        val left = near(min(at, 11.0) + 0.5)
        val shelf = Rect(left, 202.0, min(edge, near(-6.5)) - left, 56.0)
        drawn += pill(shelf, 14.0, gold.faded(0.10), true)
        drawn += pill(shelf, 14.0, gold.faded(0.55), false)
    }
    for (place in 11 downTo -6) {
        val one = digit(held, place)
        // How far past the edge the window's end has gone decides how far the digit has fallen.
        val fall = ((lowest - place) / 3).coerceIn(0.0, 1.0).let { it * it }
        val y = 230 + 118 * fall
        val ink = if (kept(place.d)) mint else coral.faded(1 - 0.5 * fall)
        if (one)
            for ((grow, alpha) in [1.7 to 0.10, 1.35 to 0.16, 1.0 to 1.0]) drawn +=
                disc(near(place.d), y, 14 * grow, ink.faded(alpha * ink.w))
        else drawn += disc(near(place.d), 230.0, 4.0, vec(1, 1, 1, 0.28))
        if (one) drawn += words("1", near(place.d), y + 6, 17.0, vec(0.04, 0.05, 0.1, 1.0))
        val worth = if (place >= 0) "${1 shl place}" else "1/${1 shl -place}"
        drawn += words(worth, near(place.d), 182.0, 11.0, vec(1, 1, 1, 0.5))
    }
    fun plain(x: Float) = if (abs(x) < 1e6) x.toString().removeSuffix(".0") else "2^${power.toInt()}"
    val steps = [
        plain(cells[0]) to "in the cell",
        plain(cells[1]) to "add 2^${power.toInt()}",
        plain(cells[2]) to "take it away",
    ]
    steps.forEachIndexed { k, (number, what) ->
        val ink = if (k == 1) gold else if (k == 2 && cells[2] != cells[0]) coral else mint
        drawn += words(number, 170.0 + 260 * k, 412.0, 34.0, ink)
        drawn += words(what, 170.0 + 260 * k, 434.0, 12.0, vec(1, 1, 1, 0.6))
        if (k < 2) drawn += words("→", 300.0 + 260 * k, 410.0, 22.0, vec(1, 1, 1, 0.4))
    }
    return drawn
}

val began = AnimationClock.nowSeconds()
var at = 0.0
var last = ""
loop {
    // Until you move it, the huge number climbs to 2^124 and comes back, slowly where digits are falling.
    if (!touched) {
        val time = (AnimationClock.nowSeconds() - began) % 17
        at = when {
            time < 7 -> 17.6 + time * 2
            time < 9.5 -> 31.6 + (time - 7) * 36.96
            time < 11 -> 124.0
            time < 13.5 -> 124 - (time - 11) * 36.96
            else -> 31.6 - (time - 13.5) * 4
        }
        power = floor(at + 0.5)
        powerSlider?.show(power)
    } else at += (power - at) * 0.08
    if (abs(power - at) < 0.02) at = power
    val now = "$at $held"
    if (now != last) {
        last = now
        lines(
            picture(at),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
    }
}
```

## 3. deck

<!-- field-box id="hand_deck" index="2" -->

```edn [field-box id="hand_deck" role="properties"]
{"id" "hand_deck" "index" 2 "name" "deck" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "deck" "_tombstone" false "frame" #afield/rect [2480.0 2000.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_deck_code_.kt" "lines" 262 "characters" 13282 "sha256" "f0595d21bd9c47d324e20bc784b132b4e2751ba89eed5ea0ccf1c55b1d7334c0"}]}
```

```kotlin [field-property box="hand_deck" name="code" path="hand_deck_code_.kt"]
import kotlinx.html.*

// The slides start and stop their figures themselves, so quiet any that are already playing.
val figures = ["copy", "look_back", "compare", "count", "answers", "erase", "add"]
thisBox.inside.boxes.values.filter { it.name in figures }.forEach { Server.stop(it) }

// The talk. Every figure is a box beside this one, named as in figureBeside(...).
presentation(title = "A language model built by hand") {
    step("A language model built by hand", id = "opening") {
        audience {
            +"""
                # A language model built by hand

                A language model is a very long list of numbers. Normally nobody chooses them: a computer
                nudges them, billions of times, until the model is good at guessing the next word.

                In 2026 a group of AI agents were asked to write the numbers **themselves**, with a reason for each. It
                worked.

                This talk takes four of their tricks and rebuilds each one small enough to see
                whole. Nothing here was trained.""".md
            p(classes = "muted") {
                +"After “A Language Model Built by Hand” by Geby Jaff, Vals AI. Words and figures made in Field."
            }
        }
        markdownNote(
            "The full thing has 3.6 million numbers that are not zero, and it is not as good as a trained model. That is not the point. The point is that somebody can say what each number is for. [[next]]",
        )
    }

    section("Guessing the next letter") {
        step("The price of a letter", id = "bits") {
            audience {
                figureBeside("copy") {
                    +"""
                        ## The price of a letter

                        After every letter the model gives each possible next letter a chance. Then we look at what
                        came.

                        If the true letter had a chance of ½ it costs **1 bit**. A chance of ¼ costs 2 bits, ⅛ costs 3. A good
                        model is seldom surprised, so it pays little.

                        This one knows a single thing: which letters are common. *z* is always dear.""".md
                }
            }
            control("copy", "bet", 0.0)
            control("copy", "must match", 2.0)
            markdownNote(
                "The bars hang down from each letter: longer is worse. Ask which letters are cheap, and why the space is cheapest of all. *ozravell* is not a word, and it costs about 41 bits both times. Would it surprise you as much the second time? [[back]] [[next]]",
            )
        }
        step("The head that copies", id = "copy") {
            audience {
                figureBeside("copy") {
                    +"""
                        ## The head that copies

                        *Ozravell* is a surprise once.

                        The second time, the model finds the place where the last two letters stood before, and
                        **bets** on the letter that followed them there. The threads show where it looked.

                        No dictionary has this word in it. The model learned it by reading the line.

                        Type your own.""".md
                }
            }
            control("copy", "bet", 0.0)
            control("copy", "must match", 2.0)
            cue("Let it bet") { control("copy", "bet", 10.0, glideMs = 3000) }
            cue("One letter is enough") { control("copy", "must match", 1.0) }
            cue("Three letters") { control("copy", "must match", 3.0) }
            markdownNote(
                "Next raises the bet, and the bars under the second name shrink to nothing. Then two ways to be wrong: with one letter it bets all the time and mostly loses, and red threads cost it dearly. With three it is careful and starts late. Then let somebody type a name twice. [[back]] [[next]]",
            )
        }
    }

    section("How it is built") {
        step("A stream and two kinds of part", id = "parts") {
            audience {
                +"""
                    ## A stream and two kinds of part

                    Every letter has a row of numbers of its own, the **stream**. It starts with which letter this is, and where.

                    A **head** lets letters look at earlier letters. Each one asks a question, each earlier one holds up a key, and
                    the better they fit the higher the score. **Softmax** turns the scores into shares that add up to one:
                    one point more is 2.7 times the share. Then what those letters have to say is mixed in those shares.

                    A **neuron** adds up some numbers, and stays silent if the sum is below zero.

                    Whatever a part says is **added** to the stream. Nothing is ever taken out. (We'll come back to that.)""".md
            }
            markdownNote(
                "This is a real transformer with the usual names: embeddings, queries, keys, values, softmax, a residual stream, an unembedding. The box called transformer is the whole program, about a hundred lines. [[back]] [[next]]",
            )
        }
        step("The letter before", id = "look-back") {
            audience {
                figureBeside("look_back") {
                    +"""
                        ## The letter before

                        How does a head find *the letter before this one*? It can only multiply and add.

                        Give each letter its place and the **square** of its place. From those two numbers a head can
                        make a score that is a hill, with its top exactly one letter back.

                        If the hill is too flat, the neighbours get a share as well and the letters blur.""".md
                }
            }
            control("look_back", "letters back", 1.0)
            control("look_back", "how sharp", 1.0)
            cue("Sharper") { control("look_back", "how sharp", 20.0, glideMs = 4000) }
            cue("Far too flat") { control("look_back", "how sharp", 0.05, glideMs = 4000) }
            markdownNote(
                "Drag along the line to choose who asks. A score of −(j − place)² would do it, but j and place belong to different letters. Multiply it out: 2·place·j − j², and a part with no j in it, which softmax ignores. So the asker brings 2·place and the letter brings j and j². We use this hill three times today. [[back]] [[next]]",
            )
        }
        step("Three letters at once", id = "compare") {
            audience {
                figureBeside("compare") {
                    +"""
                        ## Three letters at once

                        Three such heads write down the letters one, two and three back. Now the stream holds the
                        line four times, each time slid along by one.

                        A second head compares. *My letter and the two before me* against *the three before you*. Where all three
                        agree, **the letter you are is the letter I need**.

                        And if nothing fits? The start of the page always offers 5½ points. It wins, and says nothing.""".md
                }
            }
            control("compare", "how sharp", 20.0)
            markdownNote(
                "Blue: what the asking letter holds. Green: where it fits. Gold: the bet. Point out the gold bar at the left; that is how the head stays silent, and trained models do the same. Drag to other letters. [[back]] [[next]]",
            )
        }
    }

    section("Counting") {
        step("The head that counts", id = "count") {
            audience {
                figureBeside("count") {
                    +"""
                        ## The head that counts

                        How would a model know how long the line is?

                        This head asks nothing in particular, so everything gets the same share. The more letters there
                        are, the less is left for the **start of the page**.

                        With 24 letters it is one part in 25. That slice is a counter.""".md
                }
            }
            control("count", "extra pull", 0.0)
            cue("Pull a little harder") { control("count", "extra pull", 0.69, glideMs = 2500) }
            markdownNote(
                "One ring for each letter, from the middle outwards, each cut into equal slices. Type: a ring at a time. Next gives the start a score of 0.69 instead of 0. That doubles its weight, so the head thinks there are half as many letters. One number, and it miscounts. [[back]] [[next]]",
            )
        }
        step("From a slice to a number", id = "answers") {
            audience {
                figureBeside("answers") {
                    +"""
                        ## From a slice to a number

                        1/25 has to become “24”, and the model may only multiply and add.

                        So each possible answer gets a straight line, and the **highest line wins**. The lines are laid so
                        that together they wrap a curve, and each one is on top just where its own answer is
                        right.

                        It is the hill again, seen from the side.""".md
                }
            }
            markdownNote(
                "Drag the gold line. Every line is two numbers in the last matrix. This is string art, and it is also how a model reads any quantity out of its stream. [[back]] [[next]]",
            )
        }
    }

    section("Forgetting") {
        step("Rubbing out", id = "erase") {
            audience {
                figureBeside("erase") {
                    +"""
                        ## Rubbing out

                        The parts can only add. So how do you clear a cell when you don't know what is in it?

                        A computer keeps 24 binary digits of a number. Add something **huge** and those 24 are all needed
                        at the top. The small digits have nowhere to go.

                        Take the huge number away again. What is left is **nothing**.

                        It is a rounding error, used as an eraser.""".md
                }
            }
            control("erase", "number", 37.625)
            control("erase", "power of two", 12.0)
            cue("Two to the 26") { control("erase", "power of two", 26.0, glideMs = 2500) }
            cue("Two to the 124") { control("erase", "power of two", 124.0, glideMs = 3000) }
            markdownNote(
                "At 2^12 everything still fits. At 2^26 the last places fall off and 37.625 comes back as 40. At 2^124 it all goes. Try 127 by hand; at 128 the number is infinite, and the cell is ruined for good. [[back]] [[next]]",
            )
        }
    }

    section("Adding") {
        step("Three dials", id = "add") {
            audience {
                figureBeside("add") {
                    +"""
                        ## Three dials

                        Adding on paper you have to carry, one column after another. These dials don't.

                        Each keeps only a **remainder**: after dividing by 7, by 11, by 13. Turn it by the first number, then
                        by the second.

                        Each dial lights the answers it could mean. There are 1001 seats, and **only one is lit three
                        times**.""".md
                }
            }
            control("add", "first number", 347.0)
            control("add", "second number", 486.0)
            control("add", "dial of 13", true)
            control("add", "take off full turns", true)
            cue("Another sum") { control("add", "second number", 120.0, glideMs = 4000) }
            cue("Lose a dial") { control("add", "dial of 13", false) }
            markdownNote(
                "7 × 11 × 13 is 1001, and no number under 1001 has the same three remainders as another. Lose the dial of 13 and a whole spoke fits: 13 answers, 77 apart, each with a chance of one in thirteen. The big model uses sixteen dials, with primes from 59 to 131. [[back]] [[next]]",
            )
        }
    }

    step("Change a number", id = "end") {
        audience {
            +"""
                ## Change a number

                Open the box called *circuits*. Every number in all four is there, with its reason beside it. Change one, and
                run the box.

                Then ask the same of a trained model. The copying head was **found** in those before anybody wrote one
                by hand, and so were dials. Most of what is in there, nobody can explain yet.

                Further reading: Geby Jaff, *A Language Model Built by Hand*, vals.ai/research/hand-built-language-model. Olsson and others, *In-context Learning
                and Induction Heads*, 2022. Nanda and others, *Progress Measures for Grokking via Mechanistic Interpretability*, 2023.

                Field's documentation has a page with the code of every figure.""".md
            p(classes = "muted") {
                +"Words and figures made in Field."
            }
        }
        markdownNote("The end. [[back]] [[finish]]")
    }
}.present()
```

## 4. compare

<!-- field-box id="hand_compare" index="3" -->

### Narrative

From `code`

What is in the stream after the first layer: the text, and the text slid along by one, two and three letters.
Drag along the text to ask on behalf of another letter.

```edn [field-box id="hand_compare" role="properties"]
{"id" "hand_compare" "index" 3 "name" "compare" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "compare" "_tombstone" false "frame" #afield/rect [80.0 1040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_compare_code_.kt" "lines" 157 "characters" 6274 "sha256" "cb361d413aa0dc2740cf462499939a51db1f10f30fb555f6e4e49f53e0c1edfd"}]}
```

```kotlin [field-property box="hand_compare" name="code" path="hand_compare_code_.kt"]
// What is in the stream after the first layer: the text, and the text slid along by one, two and three letters.
// Drag along the text to ask on behalf of another letter.
val text = "ozravell at dawn. ozravell"
var sharp = 20.0
var asking = 21.0
var touched = false

controlGroup { slider("how sharp", 0.02, 20.0, initialValue = sharp, law = ControlLaw.LOGARITHMIC) { sharp = it } }

fun drag(e: LinesDragEvent) {
    touched = true
    asking = (e.x - 108) / 27.8
}

val W = 860.0
val H = 420.0
val gold = vec(1.0, 0.80, 0.36, 1.0)
val sky = vec(0.45, 0.78, 1.0, 1.0)
val mint = vec(0.36, 0.95, 0.82, 1.0)
val typed = Circuits.letters(text)
val size = Circuits.LETTERS.length

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

fun ring(x: Double, y: Double, ink: Vec4, full: Boolean) = fline {
    circle(x, y, 14.5)
    filled = full
    stroked = !full
    thickness = 1.8
    color = ink
}

fun x(j: Int) = 108 + 27.8 * j
val rows = [50.0, 112.0, 162.0, 212.0]
val floor = 378.0

// The picture of letter i asking. `grown` runs from 0 to 1 as the question moves there from another letter.
fun picture(from: Int, i: Int, grown: Double): List<FLine> {
    val model = Circuits.copying(sharp = sharp)
    val stream = model.streams(typed)[1]
    val head = model.layers[1][0] as Head
    val scores = head.scores(stream)[i].map { it / 20 }
    val shares = head.attention(stream)[i]

    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    ["letter", "1 back", "2 back", "3 back"].forEachIndexed { r, name ->
        drawn += words(name, 78.0, rows[r] + 5, 13.0, vec(1, 1, 1, 0.5), "end")
    }

    // A thread for each of the three letters the head compares, for every place that won a share.
    for (j in 1..i) if (shares[j] > 0.03f) {
        for (k in 0..2) {
            val same = typed.getOrNull(i - k) == typed.getOrNull(j - 1 - k)
            if (!same) continue
            for ((wide, alpha) in [8.0 to 0.10, 1.8 to 0.9]) {
                drawn += fline {
                    // Down from the letter that asks, along the gap between two rows, and into the letter it matches.
                    val gap = rows[k + 1] - 25
                    val bend = min(12.0, (x(i) - x(j)) / 2)
                    moveTo(x(i), rows[k] + 14.5)
                    cubicTo(x(i), gap, x(i), gap, x(i) - bend, gap)
                    lineTo(x(j) + bend, gap)
                    cubicTo(x(j), gap, x(j), gap, x(j), rows[k + 1] - 14.5)
                    color = mint.faded(alpha * grown * sqrt(shares[j]))
                    thickness = wide
                }
            }
            drawn += ring(x(j), rows[k + 1], mint.faded(0.22 * grown * shares[j]), true)
            drawn += ring(x(j), rows[k + 1], mint.faded(grown * shares[j]), false)
        }
        drawn += ring(x(j), rows[0], gold.faded(0.95 * grown * shares[j]), true)
    }
    for (k in 0..2) drawn += ring(x(from) + (x(i) - x(from)) * grown, rows[k], sky, false)

    // Every letter is drawn as strongly as its channel is lit, so a blurred look back shows as letters on top of each
    // other.
    for (j in typed.indices) for (r in 0..3) for (c in 0 until size) {
        val lit = stream[j][4 + r * size + c].toDouble()
        if (lit < 0.05) continue
        val open = if (j <= i) 1.0 else 0.25
        val bet = r == 0 && j in 1..i && shares[j] > 0.5f && grown > 0.5
        val ink =
            if (bet) vec(0.05, 0.05, 0.1, 1.0)
            else if (c == 0) gold.faded(lit * open) else vec(0.95, 0.96, 1.0, lit * open * if (r == 0) 1.0 else 0.8)
        drawn +=
            words(if (c == 0) "▸" else "${Circuits.LETTERS[c]}", x(j), rows[r] + 7, if (r == 0) 25.0 else 21.0, ink)
    }

    // The scores: 4 for the nearest letter, 2 for the next, 1 for the third. The start of the page always offers 5.5.
    for (j in 0..i) {
        val tall = 17.0 * scores[j] * if (j == 0) 1.0 else grown
        if (tall < 1) continue
        val ink = if (j == 0) gold else if (shares[j] > 0.03f) mint else vec(0.45, 0.5, 0.8, 1.0)
        drawn += fline {
            rect(x(j) - 7, floor - tall, 14, tall)
            filled = true
            stroked = false
            color = ink.faded(0.9)
        }
        if (scores[j] > 0.9) drawn += words(if (j == 0) "5.5" else scores[j].d.f0, x(j), floor - tall - 6, 12.0, ink)
    }
    drawn += seg(vec(x(0), floor - 17 * 5.5), vec(x(typed.size - 1) + 10, floor - 17 * 5.5), color = gold.faded(0.4))
    drawn += seg(vec(x(0) - 10, floor), vec(x(typed.size - 1) + 10, floor), color = vec(1, 1, 1, 0.25))
    drawn += words("score", 78.0, floor - 2, 13.0, vec(1, 1, 1, 0.5), "end")
    val winner = shares.indices.maxBy { shares[it] }
    val verdict =
        if (winner == 0) "nothing beats the start of the page: no bet"
        else "so the next letter should be ${Circuits.LETTERS[typed[winner]].toString().replace(" ", "a space")}"
    drawn += words(verdict, W / 2, floor + 30, 15.0, if (winner == 0) gold else mint)
    return drawn
}

fun column() = asking.roundToInt().coerceIn(1, typed.size - 1)

var last = ""
var from = column()
var here = from
var since = 0.0
val began = AnimationClock.nowSeconds()
loop {
    val time = AnimationClock.nowSeconds()
    // Until you take hold of it, the question steps along the last word.
    if (!touched) asking = 17.0 + ((time - began) * 0.9) % 9
    if (column() != here) {
        from = here
        here = column()
        since = time
    }
    val grown = ((time - since) / 0.6).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
    val now = "$here $sharp $grown"
    if (now != last) {
        last = now
        lines(
            picture(from, here, grown),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
            onDrag = ::drag,
        )
    }
}
```

## 5. count

<!-- field-box id="hand_count" index="4" -->

### Narrative

From `code`

Type, and rings grow outwards, one for each letter. The gold slice is all the head needs in order to count.

```edn [field-box id="hand_count" role="properties"]
{"id" "hand_count" "index" 4 "name" "count" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "count" "_tombstone" false "frame" #afield/rect [1280.0 1040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_count_code_.kt" "lines" 140 "characters" 5044 "sha256" "2d872d26808158367d4ce6f0b9a622b0ee754e164306e8c131ad74f02bf6ddb0"}]}
```

```kotlin [field-property box="hand_count" name="code" path="hand_count_code_.kt"]
// Type, and rings grow outwards, one for each letter. The gold slice is all the head needs in order to count.
var text = "how many letters is this"
var pull = 0.0
var touched = false

// What the model made of the text, and when each letter was typed. The loop at the bottom draws `page`.
class Page(val typed: List<Int>, val born: List<Double>, val shares: List<FloatArray>, val chances: List<FloatArray>)

var page = Page([], [], [], [])

fun read(again: Boolean = false) {
    val now = AnimationClock.nowSeconds()
    val typed = Circuits.letters(text.take(64))
    val born = typed.indices.map {
        if (again) now + 0.5 + it * 0.22 else if (it < page.typed.size) min(page.born[it], now) else now
    }
    val model = Circuits.counting(pull)
    page = Page(typed, born, (model.layers[0][0] as Head).attention(model.streams(typed)[0]), model.predict(typed))
}

read(again = true)

controlGroup {
    text("text", text, everyKey = true) {
        text = it
        touched = true
        read()
    }
    slider("extra pull", -2.0, 2.0, step = 0.01, initialValue = 0.0) {
        pull = it
        touched = true
        read()
    }
}
// Setting up a control calls it with the value it had last time. Only what you do from here on counts.
touched = false

val W = 860.0
val H = 470.0
val middle = vec(262, 235)
val gold = vec(1.0, 0.80, 0.36, 1.0)

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

// A piece of a ring, between two fractions of a turn measured clockwise from the top.
fun slice(inner: Double, outer: Double, from: Double, to: Double, ink: Vec4) = fline {
    val pieces = max(3, ((to - from) * 150).toInt())
    fun at(r: Double, turn: Double) = middle + vec(sin(2 * PI * turn), -cos(2 * PI * turn)) * r
    for (k in 0..pieces) at(outer, from + (to - from) * k / pieces).let { if (k == 0) moveTo(it) else lineTo(it) }
    for (k in pieces downTo 0) lineTo(at(inner, from + (to - from) * k / pieces))
    close()
    filled = true
    stroked = false
    color = ink
}

// Each letter keeps its hue from ring to ring, so its slices line up into a feather.
fun feather(j: Int, of: Int) =
    okhsl(0.42 + 0.50 * j / max(of, 12), 0.82, 0.30 + 0.22 * j / max(of, 12)).let { vec(it.x, it.y, it.z, 1.0) }

fun Page.picture(now: Double): List<FLine> {
    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    fun grown(i: Int) = ((now - born[i]) / 0.45).coerceIn(0.0, 1.0).let { 1 - (1 - it).pow(3) }
    val rings = typed.indices.sumOf { grown(it) }
    val wide = min(26.0, 216 / max(rings, 1.0))
    var inner = 0.0
    var arrived = 0
    for (i in typed.indices) {
        val outer = inner + wide * grown(i)
        if (outer - inner < 0.2) break
        arrived = i
        var from = 0.0
        val gap = min(1.6, wide * 0.14)
        for (j in 0..i) {
            val to = from + shares[i][j]
            // A hairline between neighbours, as wide as the one between rings.
            val hair = if (i == 0) 0.0 else min(0.25 * (to - from), gap / (2 * PI * outer) / 2)
            drawn +=
                slice(
                    if (i == 0) 0.0 else inner + gap,
                    outer,
                    from + hair,
                    to - hair,
                    if (j == 0) gold else feather(j, typed.size),
                )
            from = to
        }
        inner = outer
    }
    val chance = chances[arrived]
    val answer = chance.indices.maxBy { chance[it] }
    val right = answer == arrived
    val side = 690.0
    drawn += words("$answer", side, 262.0, 150.0, if (right) gold else vec(1.0, 0.36, 0.45, 1.0))
    drawn +=
        words(
            if (right) "letters and spaces, says the head" else "says the head; there are $arrived",
            side,
            300.0,
            17.0,
            vec(1, 1, 1, 0.8),
        )
    drawn += words("share of the start: ${(100 * shares[arrived][0]).d.f1}%", side, 330.0, 14.0, gold.faded(0.8))
    drawn += words(text.take(arrived).takeLast(30), side, 120.0, 17.0, vec(1, 1, 1, 0.55))
    return drawn
}

var last: Page? = null
loop {
    val now = AnimationClock.nowSeconds()
    // Until you change something, the line is typed again every so often.
    if (!touched && now > page.born.last() + 4) read(again = true)
    val here = page
    // There is nothing to redraw once the last ring has grown.
    if (here !== last || now < here.born.last() + 1) {
        last = here
        lines(
            here.picture(now),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
    }
}
```

## 6. look_back

<!-- field-box id="hand_look_back" index="5" -->

### Narrative

From `code`

How a head finds the letter before. Drag along the line to ask on behalf of another letter.

```edn [field-box id="hand_look_back" role="properties"]
{"id" "hand_look_back" "index" 5 "name" "look_back" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "look_back" "_tombstone" false "frame" #afield/rect [3680.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_look_back_code_.kt" "lines" 158 "characters" 5623 "sha256" "d50c4c8fc7d8e53358c70555374074b9dd06b31e47638d7394889eec89fc1244"}]}
```

```kotlin [field-property box="hand_look_back" name="code" path="hand_look_back_code_.kt"]
// How a head finds the letter before. Drag along the line to ask on behalf of another letter.
val text = "by noon ozravell was far behind"
var back = 1
var sharp = 1.0
var asking = 14.0
var touched = false

controlGroup {
    slider("how sharp", 0.02, 20.0, initialValue = sharp, law = ControlLaw.LOGARITHMIC) { sharp = it }
    slider("letters back", 1.0, 3.0, step = 1.0, initialValue = 1.0) { back = it.toInt() }
}

fun drag(e: LinesDragEvent) {
    touched = true
    asking = (e.x - 30) / 25.8
}

val W = 860.0
val H = 380.0
val line = 292.0
val gold = vec(1.0, 0.78, 0.34, 1.0)
val sky = vec(0.45, 0.78, 1.0, 1.0)
val typed = Circuits.letters(text)

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

fun disc(x: Double, y: Double, r: Double, ink: Vec4) = fline {
    circle(x, y, r)
    filled = true
    stroked = false
    color = ink
}

fun x(j: Double) = 30 + 25.8 * j

// A score one lower means a share e times smaller. Here one is 13 pixels.
fun y(below: Double) = 46 + 13 * below

// Letter i asks. `grown` runs from 0 to 1 as the question moves there from another letter.
fun picture(from: Int, i: Int, grown: Double): List<FLine> {
    val model = Circuits.copying(sharp = sharp)
    val head = model.layers[0][back - 1] as Head
    val stream = model.streams(typed)[0]
    val scores = head.scores(stream)[i]
    val before = head.attention(stream)[from]
    val after = head.attention(stream)[i]
    val shares = typed.indices.map { (before.getOrElse(it) { 0f } * (1 - grown) + after.getOrElse(it) { 0f } * grown) }
    val asks = from + (i - from) * grown
    val best = scores.max()

    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    // The curve the scores lie on. Its top is `back` letters before the one that asks.
    val top = asks - back
    val curve = (0..400).map { -0.6 + (typed.size + 0.2) * it / 400 }.filter { sharp * (it - top).pow(2) < 15.6 }
    for ((wide, alpha) in [12.0 to 0.07, 5.0 to 0.13, 1.8 to 0.95]) {
        drawn += fline {
            curve.forEachIndexed { k, j ->
                vec(x(j), y(sharp * (j - top).pow(2))).let { if (k == 0) moveTo(it) else lineTo(it) }
            }
            color = sky.faded(alpha)
            thickness = wide
        }
    }
    for (j in typed.indices) {
        val open = j <= i // a head sees only what has already been written
        val share = if (open) shares[j] else 0.0
        // While the hill is on its way, a score rides on it.
        val riding = sharp * ((j - top).pow(2) - (j - i + back).d.pow(2))
        val below = if (open) best - scores[j] + riding else 99.0
        if (below < 15.6) {
            // From each score a line drops to its letter, as strong as the share it won.
            drawn +=
                seg(vec(x(j.d), y(below) + 6), vec(x(j.d), line - 24)).apply {
                    color = gold.faded(0.05 + 0.6 * share)
                    thickness = 1 + 5 * share
                }
            drawn += disc(x(j.d), y(below), 3.6, vec(1, 1, 1, 0.95))
        }
        if (share > 0.002) {
            for ((grow, alpha) in [2.1 to 0.10, 1.5 to 0.16, 1.0 to 0.85]) {
                drawn += disc(x(j.d), line - 6, 17 * sqrt(share) * grow, gold.faded(alpha))
            }
        }
        val glyph = if (j == 0) "▸" else text[j - 1].toString()
        val ink =
            if (share > 0.35) vec(0.05, 0.05, 0.1, 1)
            else if (j == 0) gold else vec(0.95, 0.96, 1.0, if (open) 1.0 else 0.28)
        drawn += words(glyph, x(j.d), line, 25.0, ink)
        if (share > 0.015) drawn += words("${(100 * share).f0}%", x(j.d), line + 32, 11.0, gold)
    }
    // The letter that asks.
    drawn += fline {
        circle(x(asks), line - 7, 17.0)
        color = sky
        thickness = 2.0
    }
    drawn += words("asks", x(asks), line + 52, 13.0, sky)
    return drawn
}

fun readout() {
    val model = Circuits.copying(sharp = sharp)
    val page = Circuits.letters("we sailed to ozravell at dawn. by noon ozravell")
    val chances = model.predict(page)
    val name = (page.size - 8 until page.size).sumOf { -log2(chances[it - 1][page[it]].toDouble()) }
    markdown("readout", "With all three look-back heads this sharp, the second *ozravell* costs **${name.f1} bits**.")
}

fun column() = asking.roundToInt().coerceIn(1, typed.size - 1)

var last = ""
var said = 0.0
var from = column()
var here = from
var since = 0.0
val began = AnimationClock.nowSeconds()
loop {
    val time = AnimationClock.nowSeconds()
    // Until you take hold of it, the question walks along the line.
    if (!touched) asking = 14.0 + 6.0 * sin((time - began) * 0.6)
    if (column() != here) {
        from = here
        here = column()
        since = time
    }
    val grown = ((time - since) / 0.4).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
    val now = "$here $sharp $back $grown"
    if (now != last) {
        last = now
        lines(
            picture(from, here, grown),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
            onDrag = ::drag,
        )
    }
    if (sharp != said) {
        said = sharp
        readout()
    }
}
```

## 7. add

<!-- field-box id="hand_add" index="6" -->

### Narrative

From `code`

An adder with nothing to carry. Each dial knows only a remainder; together they point at one seat of 1001.

```edn [field-box id="hand_add" role="properties"]
{"id" "hand_add" "index" 6 "name" "add" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "add" "_tombstone" false "frame" #afield/rect [80.0 2000.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_add_code_.kt" "lines" 208 "characters" 7826 "sha256" "35ddf00c92e8bc61666a6d372bd09600dcf1d4e9339143b8b6f955033ba1a68c"}]}
```

```kotlin [field-property box="hand_add" name="code" path="hand_add_code_.kt"]
// An adder with nothing to carry. Each dial knows only a remainder; together they point at one seat of 1001.
var first = 347.0
var second = 486.0
var touched = false
val used = [true, true, true].toMutableList()
var wrap = true

var sliders: List<ControlValueHandle<Double>> = []
controlGroup(columns = 2) {
    sliders = [
        slider("first number", 0.0, 500.0, step = 1.0, initialValue = 347.0) {
            first = it
            touched = true
        },
        slider("second number", 0.0, 500.0, step = 1.0, initialValue = 486.0) {
            second = it
            touched = true
        },
    ]
    checkbox("dial of 7", initialValue = true) { used[0] = it }
    checkbox("dial of 11", initialValue = true) { used[1] = it }
    checkbox("dial of 13", initialValue = true) { used[2] = it }
    checkbox("take off full turns", initialValue = true) { wrap = it }
}
// Setting up a control calls it with the value it had last time. Only what you do from here on counts.
touched = false

val W = 860.0
val H = 470.0
val primes = [7, 11, 13]
val inks = [vec(1.0, 0.42, 0.62, 1.0), vec(1.0, 0.76, 0.32, 1.0), vec(0.38, 0.80, 1.0, 1.0)]
val stage = vec(600, 235)

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

fun disc(at: Vec2, r: Double, ink: Vec4) = fline {
    circle(at.x, at.y, r)
    filled = true
    stroked = false
    color = ink
}

fun around(middle: Vec2, r: Double, turn: Double) = middle + vec(sin(2 * PI * turn), -cos(2 * PI * turn)) * r

// Answer n sits on spoke n mod 77 and in row n mod 13. No two of the 1001 answers share a seat.
fun seat(n: Int) = around(stage, 78 + 11.2 * (n % 13), (n % 77) / 77.0)

// Two hands end to end. When they go past the top they climb onto a second turn.
fun hand(middle: Vec2, from: Double, to: Double, ink: Vec4, wide: Double) = fline {
    for (k in 0..40) {
        val turn = from + (to - from) * k / 40
        around(middle, 34 + 9 * turn, turn).let { if (k == 0) moveTo(it) else lineTo(it) }
    }
    color = ink
    thickness = wide
}

fun picture(a: Int, b: Int): List<FLine> {
    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    val on = primes.indices.filter { used[it] }
    if (on.isEmpty()) return drawn + words("no dials, no answer", W / 2, H / 2, 24.0, vec(1, 1, 1, 0.7))
    val chances = Circuits.adding(on.map { primes[it] }, wrap).predict([a, Circuits.PLUS, b, Circuits.EQUALS]).last()
    val said = chances.indices.maxBy { chances[it] }
    fun fits(n: Int) = chances[n] > chances[said] / 2

    for ((d, p) in primes.withIndex()) {
        val middle = vec(100, 88 + 147 * d)
        val live = used[d]
        val ink = inks[d].faded(if (live) 1.0 else 0.18)
        val sum = a % p + b % p
        for (k in 0 until p) {
            val here = live && k == sum % p
            drawn +=
                disc(
                    around(middle, 62.0, k / p.toDouble()),
                    if (here) 9.5 else 1.6,
                    if (here) ink else ink.faded(0.6 * ink.w),
                )
            drawn +=
                words(
                    "$k",
                    around(middle, 62.0, k / p.toDouble()).x.d,
                    around(middle, 62.0, k / p.toDouble()).y + if (here) 4.0 else -5.0,
                    if (here) 12.0 else 9.0,
                    if (here) vec(0.04, 0.05, 0.1, 1.0) else vec(1, 1, 1, if (live) 0.5 else 0.15),
                )
        }
        if (live) {
            for ((wide, alpha) in [9.0 to 0.14, 3.0 to 1.0]) {
                drawn += hand(middle, 0.0, (a % p) / p.toDouble(), ink.faded(alpha), wide)
                drawn += hand(middle, (a % p) / p.toDouble(), sum / p.toDouble(), vec(1, 1, 1, 1).faded(alpha), wide)
            }
        }
        drawn += words("$p", middle.x.d, middle.y + 7.0, 21.0, ink)
        // A ribbon from the dial to the stage.
        if (live) {
            drawn += fline {
                moveTo(middle.x + 76, middle.y)
                cubicTo(
                    middle.x + 190,
                    middle.y,
                    stage.x - 330,
                    stage.y + 40 * (d - 1),
                    stage.x - 226,
                    stage.y + 22 * (d - 1),
                )
                color = ink.faded(0.35)
                thickness = 1.4
            }
        }
    }
    // Seats lit by the same dials share a colour, so each such set is drawn as one shape.
    fun lights(n: Int) = on.filter { n % primes[it] == (a + b) % primes[it] }
    fun row(n: Int) = 0.75 + 0.05 * (n % 13)
    val (best, others) = (0..1000).partition { fits(it) }
    for ((agree, seats) in others.groupBy { lights(it) }.toList().sortedBy { it.first.size }) {
        drawn += fline {
            for (n in seats) {
                circle(seat(n).x, seat(n).y, row(n) * if (agree.isEmpty()) 1.5 else 1.9 + 0.9 * agree.size)
            }
            filled = true
            stroked = false
            val mixed = agree.fold(vec(0.0, 0.0, 0.0, 0.0)) { mix, d -> mix + inks[d] } * (1.0 / max(agree.size, 1))
            color =
                if (agree.isEmpty()) vec(0.55, 0.6, 0.9, 0.30)
                else vec(mixed.x, mixed.y, mixed.z, if (agree.size > 1) 1.0 else 0.8)
        }
    }
    for (n in best) {
        for ((grow, alpha) in [4.6 to 0.10, 3.0 to 0.20, 1.7 to 0.9]) {
            drawn += disc(seat(n), 5.2 * grow * chances[n].d.pow(0.25), vec(1, 1, 0.94, alpha))
        }
    }
    val sure = chances[said] > 0.5f
    val right = said == a + b
    val tied = chances.indices.count { fits(it) }
    drawn +=
        words(
            if (sure) "$said" else "?",
            stage.x.d,
            stage.y + 14.0,
            50.0,
            if (sure && !right) vec(1.0, 0.36, 0.45, 1.0) else vec(1, 1, 0.94, 1.0),
        )
    drawn +=
        words(
            if (!sure) "$tied answers fit" else if (right) "the only fit" else "wrong",
            stage.x.d,
            stage.y + 36.0,
            12.0,
            vec(1, 1, 1, 0.6),
        )
    drawn += words("$a", 262.0, 46.0, 28.0, vec(1, 1, 1, 0.95), "end")
    drawn += words("coloured hand", 262.0, 64.0, 11.0, vec(1, 1, 1, 0.5), "end")
    drawn += words("white hand", 288.0, 64.0, 11.0, vec(1, 1, 1, 0.5), "start")
    drawn += words("+ $b", 270.0, 46.0, 28.0, vec(1, 1, 1, 0.95), "start")
    return drawn
}

// Sums to do until you move a slider.
val sums = [[347, 486], [347, 120], [58, 120], [58, 499], [424, 499], [424, 77]]
val began = AnimationClock.nowSeconds()

var a = first
var b = second
var last = ""
var before = began
loop {
    val time = AnimationClock.nowSeconds()
    if (!touched) {
        val (x, y) = sums[((time - began) / 2.5).toInt() % sums.size]
        first = x.d
        second = y.d
        sliders[0].show(first)
        sliders[1].show(second)
    }
    // The numbers run to where the sliders are, so that you can see the dials turn.
    val part = 1 - exp((before - time) * 3)
    before = time
    a = if (abs(first - a) < 0.6) first else a + (first - a) * part
    b = if (abs(second - b) < 0.6) second else b + (second - b) * part
    val now = "${a.roundToInt()} ${b.roundToInt()} $used $wrap"
    if (now != last) {
        last = now
        lines(
            picture(a.roundToInt(), b.roundToInt()),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
    }
}
```

## 8. answers

<!-- field-box id="hand_answers" index="7" -->

### Narrative

From `code`

The last step of counting: one straight line for each answer. Drag the gold line to change the share.

```edn [field-box id="hand_answers" role="properties"]
{"id" "hand_answers" "index" 7 "name" "answers" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "answers" "_tombstone" false "frame" #afield/rect [2480.0 1040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_answers_code_.kt" "lines" 98 "characters" 3332 "sha256" "b325596831141a9d502e15db1126cee6d905b4af5f260512077191634df40a79"}]}
```

```kotlin [field-property box="hand_answers" name="code" path="hand_answers_code_.kt"]
// The last step of counting: one straight line for each answer. Drag the gold line to change the share.
var share = 1 / 7.0
var touched = false

fun drag(e: LinesDragEvent) {
    touched = true
    share = ((e.x - 60) / 760 * 0.36).coerceIn(0.05, 0.36)
}

val W = 860.0
val H = 440.0
val gold = vec(1.0, 0.80, 0.36, 1.0)
val lines = 2..32

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

fun x(share: Double) = 60 + 760 * share / 0.36
fun y(score: Double) = 392 - 3.0 * score

// The score of answer m when the start's share is a: m² − (2/3) m³ a. In the model both are 12 times larger.
fun score(m: Int, a: Double) = m * m - 2.0 / 3 * m * m * m * a

fun hue(m: Int) = okhsl((0.50 + 0.032 * m) % 1.0, 0.85, 0.64).let { vec(it.x, it.y, it.z, 1.0) }

// The part of line m that is on the page.
fun strand(m: Int): Pair<Vec2, Vec2>? {
    fun at(score: Double) = (m * m - score) / (2.0 / 3 * m * m * m)
    val from = max(0.0, at(121.0))
    val to = min(0.36, at(-8.0))
    return if (from < to) vec(x(from), y(score(m, from))) to vec(x(to), y(score(m, to))) else null
}

fun picture(): List<FLine> {
    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    val best = lines.maxBy { score(it, share) }
    for (m in lines) {
        val (a, b) = strand(m) ?: continue
        val chosen = m == best
        for ((wide, alpha) in if (chosen) [12.0 to 0.16, 5.0 to 0.25, 2.4 to 1.0] else [1.1 to 0.62]) {
            drawn +=
                seg(a, b).apply {
                    color = hue(m).faded(alpha)
                    thickness = wide
                }
        }
    }
    for (m in 2..11) drawn += words("${m - 1}", 44.0, y(score(m, 0.0)) + 4, 12.0, hue(m))
    // The share is a line straight up the page. The highest line it crosses is the answer.
    for ((wide, alpha) in [9.0 to 0.12, 1.6 to 0.95]) {
        drawn +=
            seg(vec(x(share), 24), vec(x(share), 404)).apply {
                color = gold.faded(alpha)
                thickness = wide
            }
    }
    drawn += fline {
        circle(x(share), y(score(best, share)), 6.0)
        filled = true
        stroked = false
        color = vec(1, 1, 1, 1)
    }
    drawn += words("${best - 1}", x(share) + 18, y(score(best, share)) - 14, 44.0, hue(best), "start")
    drawn += words("share of the start ${(100 * share).f1}%", min(x(share), 740.0), 424.0, 13.0, gold)
    return drawn
}

val began = AnimationClock.nowSeconds()
var last = -1.0
loop {
    // Until you take hold of it, the share falls as it does when letters arrive.
    if (!touched) share = 1 / (6.5 + 3.5 * sin((AnimationClock.nowSeconds() - began) * 0.5 - 1.2))
    if (share != last) {
        last = share
        lines(
            picture(),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
            onDrag = ::drag,
        )
    }
}
```

## 9. transformer

<!-- field-box id="hand_transformer" index="8" -->

### Narrative

From `code`

A transformer small enough to read. Every number in it is a Float, 32 bits, as in the real thing.

One number of a matrix: take channel `from`, multiply it by `weight`, add it to channel `to`.

```edn [field-box id="hand_transformer" role="properties"]
{"id" "hand_transformer" "index" 8 "name" "transformer" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "transformer" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0] "box_kind" "shared-kotlin"} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_transformer_code_.kt" "lines" 120 "characters" 5104 "sha256" "1f2d605f644951ef5db644138852f5aff0ab1fda8ec8a86fa62dafdd5f89aa1d"}]}
```

```kotlin [field-property box="hand_transformer" name="code" path="hand_transformer_code_.kt"]
// A transformer small enough to read. Every number in it is a Float, 32 bits, as in the real thing.

// One number of a matrix: take channel `from`, multiply it by `weight`, add it to channel `to`.
class Wire(val from: Int, val to: Int, val weight: Float)

// A matrix, written as the numbers in it that are not zero.
class Weights(val wires: List<Wire>) {
    fun times(x: FloatArray, size: Int): FloatArray {
        val out = FloatArray(size)
        for (w in wires) out[w.to] += x[w.from] * w.weight
        return out
    }
}

// A run of channels in the stream, with a name in the code of whoever made it.
class Lane(val at: Int, val width: Int = 1) {
    operator fun get(i: Int) = at + i

    // A single number, from channel i of this lane.
    fun wire(i: Int, to: Int, weight: Number) = [Wire(at + i, to, weight.toFloat())]

    // One number copied along the lane: channel i of this one feeds channel i of the other.
    fun into(other: Lane, weight: Number, skip: Int = 0) =
        (skip until width).map { Wire(at + it, other.at + it, weight.toFloat()) }
}

// A layer is made of parts. All of them read the same stream, and what they return is added to it.
interface Part {
    fun read(stream: List<FloatArray>): List<FloatArray>
}

object Sums {
    fun dot(a: FloatArray, b: FloatArray) = a.indices.fold(0f) { sum, i -> sum + a[i] * b[i] }

    // Any row of scores becomes shares that add up to 1. A score that is one higher gets e times the share.
    fun softmax(scores: FloatArray): FloatArray {
        val top = scores.max()
        val raised = FloatArray(scores.size) { exp(scores[it] - top) }
        val total = raised.sum()
        return FloatArray(scores.size) { raised[it] / total }
    }
}

// Attention. Each token asks a question; every token up to it holds a key and has something to say.
class Head(val query: Weights, val key: Weights, val value: Weights) : Part {
    private val keys = (query.wires + key.wires).maxOf { it.to } + 1

    fun scores(stream: List<FloatArray>): List<FloatArray> {
        val asked = stream.map { query.times(it, keys) }
        val held = stream.map { key.times(it, keys) }
        return stream.indices.map { i -> FloatArray(i + 1) { j -> Sums.dot(asked[i], held[j]) } }
    }

    fun attention(stream: List<FloatArray>) = scores(stream).map { Sums.softmax(it) }

    override fun read(stream: List<FloatArray>): List<FloatArray> {
        val said = stream.map { value.times(it, it.size) }
        return attention(stream).map { row ->
            FloatArray(stream[0].size) { c -> row.indices.fold(0f) { sum, j -> sum + row[j] * said[j][c] } }
        }
    }
}

// Neurons. Each adds up what it reads, stays silent if that is below zero, and writes the rest.
class Neurons(val reads: Weights, val writes: Weights) : Part {
    private val count = reads.wires.maxOf { it.to } + 1

    override fun read(stream: List<FloatArray>) = stream.map { x ->
        val fired = reads.times(x, count)
        for (n in fired.indices) fired[n] = max(fired[n], 0f)
        writes.times(fired, x.size)
    }
}

class Transformer(
    val width: Int, // channels in the stream
    val tokens: Weights, // what each token puts in the stream
    val places: Weights, // what each position puts in the stream
    val layers: List<List<Part>>,
    val unembed: Weights, // from the stream to one score for each possible next token
) {
    private val inputs = tokens.wires.maxOf { it.from } + 1
    private val longest = (places.wires.maxOfOrNull { it.from } ?: 0) + 1
    private val outputs = unembed.wires.maxOf { it.to } + 1

    // The stream as it leaves each layer, starting with the embeddings: stream[layer][token][channel].
    fun streams(text: List<Int>): List<List<FloatArray>> {
        var stream = text.mapIndexed { i, token ->
            val word = tokens.times(oneHot(token, inputs), width)
            if (places.wires.isEmpty()) word else add(word, places.times(oneHot(i, longest), width))
        }
        return [stream] +
            layers.map { parts ->
                val added = parts.map { it.read(stream) }
                stream = stream.mapIndexed { i, x -> added.fold(x) { sum, more -> add(sum, more[i]) } }
                stream
            }
    }

    // For each token, how likely every token is to come next.
    fun predict(text: List<Int>) = streams(text).last().map { Sums.softmax(unembed.times(it, outputs)) }

    // How many numbers somebody had to write.
    val numbers: Int
        get() =
            tokens.wires.size +
                places.wires.size +
                unembed.wires.size +
                layers.flatten().sumOf {
                    when (it) {
                        is Head -> it.query.wires.size + it.key.wires.size + it.value.wires.size
                        is Neurons -> it.reads.wires.size + it.writes.wires.size
                        else -> 0
                    }
                }

    private fun oneHot(i: Int, size: Int) = FloatArray(size).also { it[i] = 1f }

    private fun add(a: FloatArray, b: FloatArray) = FloatArray(a.size) { a[it] + b[it] }
}
```

## 10. checks

<!-- field-box id="hand_checks" index="9" -->

```edn [field-box id="hand_checks" role="properties"]
{"id" "hand_checks" "index" 9 "name" "checks" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "checks" "_tombstone" false "frame" #afield/rect [1280.0 2000.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_checks_code_.kt" "lines" 60 "characters" 2782 "sha256" "9c0a657ee2cf2b5b1f66cdc9ca1498beb2d395aa851639b34c13c09468e0f4c7"}]}
```

```kotlin [field-property box="hand_checks" name="code" path="hand_checks_code_.kt"]
import kotlin.random.Random

// Is each circuit right? Try it on text and numbers nobody chose, against the answer worked out another way.
val dice = Random(7)
fun sums(model: Transformer, text: List<Int>) =
    check(model.predict(text).all { abs(it.sum() - 1f) < 1e-4 }) { "chances that do not add up to 1" }

// Copying: a made-up word, some filler, and the word again.
val copy = Circuits.copying()
var copied = 0
repeat(300) {
    fun word(n: Int) = String(CharArray(n) { "abcdefghijklmnopqrstuvwxyz".random(dice) })
    val name = word(9)
    val text = Circuits.letters(word(dice.nextInt(30)) + " " + name + " " + word(dice.nextInt(30)) + " " + name)
    val chances = copy.predict(text.dropLast(1))
    sums(copy, text)
    // What a search through the text says: the best match counts 4, 2 and 1 for the last three letters.
    for (i in 3 until text.size - 1) {
        val scores =
            (3..i).associateWith { j -> (0..2).sumOf { k -> if (text[j - 1 - k] == text[i - k]) 4 shr k else 0 } }
        val top = scores.values.max()
        val bets = scores.filter { it.value == top }.keys.map { text[it] }.toSet()
        val best = chances[i].indices.maxBy { chances[i][it] }
        if (top >= 6 && bets.size == 1) check(best == bets.first()) { "bet on the wrong letter" }
        if (top < 5) check(best == 1) { "bet on a poor match" }
        if (i >= text.size - 8 && bets.size == 1) check(best == text[i + 1]) { "missed the name" }
        copied++
    }
}

// Counting: every length up to 64.
val count = Circuits.counting()
val page = Circuits.letters(String(CharArray(64) { "etaoin".random(dice) }))
count.predict(page).forEachIndexed { n, chances ->
    check(chances.indices.maxBy { chances[it] } == n && chances[n] > 0.999f)
}
sums(count, page)

// Adding: random pairs, and what is left of a sum without one of the dials.
val add = Circuits.adding()
repeat(500) {
    val a = dice.nextInt(501)
    val b = dice.nextInt(501)
    val chances = add.predict([a, Circuits.PLUS, b, Circuits.EQUALS]).last()
    check(chances.indices.maxBy { chances[it] } == a + b && chances[a + b] > 0.999f)
}
sums(add, [500, Circuits.PLUS, 500, Circuits.EQUALS])

// Erasing: what survives is the number rounded to the last place the huge one can hold.
repeat(2000) {
    val x = (dice.nextInt(1 shl 20) / 1024f)
    val power = dice.nextInt(11, 128)
    val left = Circuits.erasing(x, power).streams([0]).last()[0][1]
    val step = 2.0.pow(power - 23)
    check(left.toDouble() == Math.rint(x / step) * step) { "$x through 2^$power left $left" }
}
markdown(
    "**All right:** $copied bets on 300 made-up pages, 65 counts, 500 sums and 2,000 erasures.\n\n" +
        "Numbers written by hand: ${copy.numbers} to copy, ${count.numbers} to count, ${add.numbers} to add.",
)
```

## 11. copy

<!-- field-box id="hand_copy" index="10" -->

### Narrative

From `code`

Type in the text field. A name costs a lot the first time and almost nothing the second.

```edn [field-box id="hand_copy" role="properties"]
{"id" "hand_copy" "index" 10 "name" "copy" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "copy" "_tombstone" false "frame" #afield/rect [2480.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "hand_copy_code_.kt" "lines" 188 "characters" 7161 "sha256" "1b29e83a07541fbb4f3880e33905dd8b855abd4bb785064cc9e7f231152fd447"}]}
```

```kotlin [field-property box="hand_copy" name="code" path="hand_copy_code_.kt"]
// Type in the text field. A name costs a lot the first time and almost nothing the second.
var text = "we sailed to ozravell at dawn. by noon ozravell was far behind."
var bet = 10.0
var need = 2
var touched = false

// What the model made of the text, and when each letter was typed. The loop at the bottom draws `page`.
class Page(val typed: List<Int>, val born: List<Double>, val attention: List<FloatArray>, val chances: List<FloatArray>)

var page = Page([], [], [], [])

fun read(again: Boolean = false) {
    val now = AnimationClock.nowSeconds()
    val typed = Circuits.letters(text.take(72))
    val same = if (again) 0 else typed.zip(page.typed).takeWhile { it.first == it.second }.size
    val born = typed.indices.map {
        if (it < same) page.born[it] else if (again) now + 0.5 + it * 0.11 else now + (it - same) * 0.03
    }
    val model = Circuits.copying(bet, need)
    page = Page(typed, born, (model.layers[1][0] as Head).attention(model.streams(typed)[1]), model.predict(typed))
}

// What letter i cost: the bits needed to say it, given the chances the model gave before seeing it.
fun Page.bits(i: Int) = -log2(chances[i - 1][typed[i]].toDouble())

read(again = true)

controlGroup {
    text("text", text, everyKey = true) {
        text = it
        touched = true
        read()
    }
    slider("bet", 0.0, 16.0, step = 0.5, initialValue = bet) {
        bet = it
        touched = true
        read()
    }
    slider("must match", 1.0, 3.0, step = 1.0, initialValue = 2.0) {
        need = it.toInt()
        touched = true
        read()
    }
}
// Setting up a control calls it with the value it had last time. Only what you do from here on counts.
touched = false

val W = 860.0
val H = 450.0
val line = 236.0
val coral = vec(1.0, 0.36, 0.45, 1.0)

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

// A rectangle with round corners.
fun pill(r: Rect, round: Double, ink: Vec4, full: Boolean = true) = fline {
    val k = min(round, min(r.w, r.h) / 2)
    val c = k * 0.45
    val (right, low) = r.x + r.w to r.y + r.h
    moveTo(r.x + k, r.y)
    lineTo(right - k, r.y)
    cubicTo(right - c, r.y, right, r.y + c, right, r.y + k)
    lineTo(right, low - k)
    cubicTo(right, low - c, right - c, low, right - k, low)
    lineTo(r.x + k, low)
    cubicTo(r.x + c, low, r.x, low - c, r.x, low - k)
    lineTo(r.x, r.y + k)
    cubicTo(r.x, r.y + c, r.x + c, r.y, r.x + k, r.y)
    close()
    filled = full
    stroked = !full
    thickness = 1.4
    color = ink
}

// From teal, through violet, to a hot pink: 0 bits to 14.
fun heat(bits: Double) =
    okhsl((0.50 + 0.47 * (bits / 14).coerceIn(0.0, 1.0)), 0.85, 0.62).let { vec(it.x, it.y, it.z, 1.0) }

// Half an ellipse over the line, drawn as far as `upTo`.
fun thread(from: Double, to: Double, upTo: Double, base: Double) = fline {
    // The further along the page it starts, the higher it goes, so that neighbours do not run together.
    val high = min(145.0, 24 + (to - from) * 0.32) + min(from, 420.0) * 0.12
    for (k in 0..40) {
        val a = PI * upTo * k / 40
        val p = vec((from + to) / 2 - (to - from) / 2 * cos(a), base - high * sin(a))
        if (k == 0) moveTo(p) else lineTo(p)
    }
}

fun Page.picture(now: Double): List<FLine> {
    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    val step = min(21.0, (W - 84) / max(typed.size, 24))
    fun x(i: Int) = 14 + (W - step * (typed.size - 1)) / 2 + step * (i - 0.5)
    for (b in [5, 10, 15]) {
        drawn +=
            seg(vec(x(1) - step, line + 14 + b * 11), vec(x(typed.size - 1) + step, line + 14 + b * 11)).apply {
                color = vec(1, 1, 1, 0.08)
            }
        drawn +=
            words(
                if (b == 5) "5 bits" else "$b",
                x(1) - step - 6,
                line + 18.0 + b * 11,
                10.0,
                vec(1, 1, 1, 0.45),
                "end",
            )
    }
    for (i in 1 until typed.size) {
        val grown = ((now - born[i]) / 0.5).coerceIn(0.0, 1.0).let { 1 - (1 - it).pow(3) }
        if (grown <= 0) continue
        val row = attention[i - 1]
        val guess = row.indices.drop(1).maxByOrNull { row[it] }
        // Threads run from each letter the head attended to, to the letter it was betting on.
        for (j in 1 until row.size) if (row[j] > 0.04 && bet > 0) {
            val right = typed[j] == typed[i]
            val ink = if (right) okhsl(0.42 + 0.20 * i / typed.size, 0.9, 0.74) else coral
            for ((wide, alpha) in [7.0 to 0.09, 1.5 to if (right) 0.95 else 0.55]) {
                drawn +=
                    thread(x(j), x(i), grown, line - if (right) 25 else 34).apply {
                        color = ink.faded(alpha * sqrt(row[j]))
                        thickness = wide
                    }
            }
            if (!right && j == guess)
                drawn += words("${Circuits.LETTERS[typed[j]]}", x(i), line - 20.0, 11.0, coral.faded(0.8 * grown))
        }
        val cost = bits(i)
        val ink = heat(cost)
        val tall = min(cost, 17.0) * 11 * grown
        drawn += pill(Rect(x(i) - step * 0.46, line + 12, step * 0.92, tall + 6), step, ink.faded(0.16))
        drawn += pill(Rect(x(i) - step * 0.27, line + 14, step * 0.54, tall + 2), step, ink.faded(0.95))
        val letter = Circuits.LETTERS[typed[i]].toString()
        drawn += words(letter, x(i), line, step * 1.45, vec(0.95, 0.96, 1.0, grown))
    }
    return drawn
}

fun Page.readout() {
    val all = (1 until typed.size).sumOf { bits(it) }
    val clean = typed.drop(1).map { Circuits.LETTERS[it] }.joinToString("")
    val name =
        Regex("[a-z]+").findAll(clean).groupBy { it.value }.filter { it.value.size > 1 }.maxByOrNull { it.key.length }
    fun cost(m: MatchResult) = m.range.sumOf { bits(it + 1) }.f1
    markdown(
        "readout",
        "${all.f0} bits for ${typed.size - 1} letters, **${(all / max(1, typed.size - 1)).f2}** each." +
            (name?.let {
                " **${it.key}** costs ${cost(it.value[0])} bits the first time and **${cost(it.value[1])}** the second."
            } ?: ""),
    )
}

var last: Page? = null
loop {
    val now = AnimationClock.nowSeconds()
    // Until you change something, the line is typed again every so often.
    if (!touched && now > page.born.last() + 4) read(again = true)
    val here = page
    // There is nothing to redraw once the last letter has settled.
    if (here !== last || now < here.born.last() + 1) {
        last = here
        lines(
            here.picture(now),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
        here.readout()
    }
}
```

