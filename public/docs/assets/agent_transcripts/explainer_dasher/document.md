# Field Document: explainer_dasher

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 11 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. deck

<!-- field-box id="dasher_deck" index="0" -->

```edn [field-box id="dasher_deck" role="properties"]
{"id" "dasher_deck" "index" 0 "name" "deck" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "deck" "_tombstone" false "frame" #afield/rect [3920.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_deck_code_.kt" "lines" 216 "characters" 10653 "sha256" "c4cbc660e5705238096ea01e767baf36a9b16b862f2c5e59b88960d6f6437ccb"}]}
```

```kotlin [field-property box="dasher_deck" name="code" path="dasher_deck_code_.kt"]
import kotlinx.html.*

presentation(title = "A sentence is one number") {
    step("A sentence is one number", id = "opening") {
        audience {
            +"""
                # A sentence is one number

                Everything you could ever write is already on the line between 0 and 1. *call me ishmael* is at
                0.07878622392. The rest of the book is there too. It only takes more digits.

                This talk finds the number for a sentence, finds the sentence for a number, and then lets you **fly** to
                the one you want. That last part is Dasher, a way of writing without a keyboard, by David Ward
                and David MacKay.

                Every figure is live. Type in it, steer it, break it.""".md
            p(classes = "muted") {
                +"Dasher: Ward, Blackwell and MacKay, UIST 2000. Words and figures made in Field."
            }
        }
        markdownNote(
            "Ask somebody for a short sentence before you start. You will type it on the next slide and steer to it later. [[next]]",
        )
    }

    section("One number") {
        step("Closing in", id = "interval") {
            audience {
                figureBeside("interval") {
                    +"""
                        ## Closing in

                        Cut the line from 0 to 1 into a piece for every letter. A likely letter gets a long piece.

                        Take the piece for your first letter, and cut *that* up the same way for the second. And
                        so on.

                        Every letter leaves a shorter stretch of line. Any number in the last stretch says the
                        whole sentence.""".md
                }
            }
            markdownNote(
                "It types by itself until somebody types in the box. Type the sentence you were given. Then try the same length of nonsense, and look at how many digits it takes. The letters in each strip are in alphabetical order; the lengths come from having read Moby-Dick. [[back]] [[next]]",
            )
        }
        step("Digits are surprise", id = "price") {
            audience {
                figureBeside("price") {
                    +"""
                        ## Digits are surprise

                        A letter that had half of the line halves the stretch. That is one more binary digit, one
                        **bit**. A letter that had a thousandth costs ten.

                        Add up those prices and you know how long the number will be, to within two bits, for a
                        word or for a book.

                        The line climbs slowly through *whale*. It climbs fast through *quizzical zebra*.""".md
                }
            }
            markdownNote(
                "Two lines, almost on top of each other: the sum of the surprises, and the digits really needed. Type something no whaler would say. The page The Machine Beneath the Chat is about where such prices come from. [[back]] [[next]]",
            )
        }
        step("The end of a whale", id = "whole-book") {
            audience {
                figureBeside("whole_book", "bits") {
                    +"""
                        ## Twenty thousand letters

                        Here the last pages of *Moby-Dick* are packed into one number, and unpacked again.

                        The older way, Huffman's, gives each letter its own little string of bits, and never less than one.
                        With one number, a letter can cost a **tenth** of a bit.

                        So a better guesser is worth something. Each bar looks one letter further back before it
                        guesses.""".md
                }
            }
            markdownNote(
                "The box has read the book except for these pages. Two bits a letter is a quarter of what a plain text file takes. The number has forty thousand binary digits, and it is less than two bits longer than it has to be. [[back]] [[next]]",
            )
        }
    }

    section("The other way round") {
        step("Any number says something", id = "any-number") {
            audience {
                figureBeside("any_number") {
                    +"""
                        ## Any number says something

                        Put your finger on the line anywhere. There is a text there.

                        These are the digits of **pi**, read as writing. It has never been to sea, but it sounds
                        as if it has, because the long pieces of the line belong to things a whaler might say.

                        MacKay's picture of it is a pin stuck in the line at random: likely texts get hit most.""".md
                }
            }
            markdownNote(
                "Press another number a few times and read them aloud. Type in a birthday. Most digits give you likely words, because likely words are where most of the line is. [[back]] [[next]]",
            )
        }
        step("It writes what it has read", id = "reading") {
            audience {
                +"## It writes what it has read".md
                figure("library", height = 310)
                figure("any_number", height = 360)
                +"The same number, another book. Try the code of this document, or paste in your own words.".md
            }
            markdownNote(
                "Press Box Code: pi now says something in Kotlin. For My Writing, paste a page of your own; the box has a line in it to start with, so it knows very little. Press Moby-Dick again before you go on. [[back]] [[next]]",
            )
        }
        step("Steer", id = "dasher") {
            audience {
                figureBeside("dasher") {
                    +"""
                        ## So steer

                        If every text has a place on the line, writing is only going there.

                        **Hold the button and point** at the letter you want. The nearer the right edge, the faster you
                        fly. What is likely next has already opened out for you.

                        Missed it? Point to the left and it comes back out, letter by letter.""".md
                }
            }
            control("dasher", "speed", 1.0)
            cue("Faster") { control("dasher", "speed", 2.0, glideMs = 1500) }
            markdownNote(
                "Until somebody presses, it flies by itself. Give the mouse to the person whose sentence it was. Do not look for the letter: look where it should be in the alphabet, a at the top, and point there. Next doubles the speed. [[back]] [[next]]",
            )
        }
        step("A thing to make with", id = "poster") {
            audience {
                +"## What you steer to is a value".md
                figure("poster", height = 250)
                figure("dasher", height = 440)
                +"Another box sets the text in type. The harder a letter was to guess, the bigger it is.".md
            }
            control("dasher", "speed", 1.0)
            markdownNote(
                "Steer, and the line above it grows. That other box has the text as an ordinary string, and asks the same model what each letter cost. [[back]] [[next]]",
            )
        }
    }

    section("Not only letters") {
        step("A tune", id = "tunes") {
            audience {
                figureBeside("tunes") {
                    +"""
                        ## A tune is a place too

                        Nothing in this knows about letters. It needs a list of things that can come next, and
                        a guess.

                        Here the list is **notes**, high ones at the top, and the guesses come from nine
                        old songs. The pale bars are where the tune is likely to go.

                        Set off into *Ode to Joy* and leave it half way for another song.""".md
                }
            }
            control("tunes", "sound", false)
            cue("Sound on") { control("tunes", "sound", true) }
            markdownNote(
                "Silent at first. Next turns the sound on: each note sounds as you pass it. Play it plays back what is written. Songs meet where they have a few notes in common, and there you can change trains. [[back]] [[next]]",
            )
        }
        step("A drawing", id = "pen") {
            audience {
                figureBeside("pen", figureOnLeft = true) {
                    +"""
                        ## A drawing is a place

                        The pen always moves on. You choose how it **turns**: up for left, down for right.

                        It has seen circles, waves, stars, clouds and petals. The blue lines are everything it thinks
                        you might do next, darkest where it is most sure.

                        Go with it and it draws the thing for you. Lean against it and it has to think
                        again.""".md
                }
            }
            markdownNote(
                "Let it draw for a while first. Then take over in the middle of a loop and turn the wrong way: the fan of blue lines opens. The habits are ten short lists of angles in the box; a new one is a line of code. [[back]] [[next]]",
            )
        }
    }

    step("Where it came from", id = "end") {
        audience {
            +"""
                ## Where it came from

                David MacKay made the first Dasher in 1997. David Ward turned it into a working system for his PhD. It
                is free software, and people who cannot use a keyboard write with it by mouse, by touch or with their
                eyes.

                In the first trial, ten people wrote to dictation from *Emma* for six half hours each. The fastest writer of
                all was one of the authors, at **34 words a minute**.

                Read: Ward, Blackwell and MacKay, *Dasher: a data entry interface using continuous gestures and language
                models*, 2000. MacKay, *Information Theory, Inference, and Learning Algorithms*, chapter 6. Both are free
                on **inference.org.uk**.

                Watch: 3Blue1Brown on arithmetic coding, which set this page off.

                What else could be laid out on that line, if you had a guess for what comes next?""".md
            p(classes = "muted") { +"Dasher is by David Ward and David MacKay. Words and figures made in Field." }
        }
        markdownNote("The end. The page of the same name has the code of every figure. [[back]] [[finish]]")
    }
}.present()
```

## 2. pen

<!-- field-box id="dasher_pen" index="1" -->

```edn [field-box id="dasher_pen" role="properties"]
{"id" "dasher_pen" "index" 1 "name" "pen" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "pen" "_tombstone" false "frame" #afield/rect [3920.0 1180.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_pen_code_.kt" "lines" 131 "characters" 4807 "sha256" "ef5bf57eea6e8381f53c77573d01b3e7ef1cadecd18ff2aa56c02c2d6d3f74d7"}]}
```

```kotlin [field-property box="dasher_pen" name="code" path="dasher_pen_code_.kt"]
import afield.math.coding.*

// Dasher over drawings. The pen always moves on; you choose how it turns. Steer up to turn left, down to turn right.
val turns = [-144, -120, -90, -60, -45, -30, -15, 0, 15, 30, 45, 60, 90, 120, 144]

// What it has seen: a few habits of the hand, each gone over and over. Write one of your own.
val habits = [
    [15], // a circle
    [-15],
    [0, 0, 0, 0, 0, 0, -30, -30, -30, -30, -30, -30, -30, -30, -30, -30, -30, -30], // joined-up loops
    [15, 15, 15, 15, 15, 15, -15, -15, -15, -15, -15, -15], // a wave
    [0, 0, 90, 0, 0, 90, 0, 0, -90, 0, 0, -90], // battlements
    [0, 0, 0, 0, 0, 0, 0, 144], // a star
    [0, 0, 0, 60], // a hexagon
    [30, 30, 30, 30, 30, -120], // clouds
    [15, 15, 15, 15, 15, 15, 15, 15, 120], // petals
    [-15, -15, -15, -15, -15, -15, -15, -15, -120],
]
val hand = ContextModel(
    turns.map { if (it < 0) "left ${-it}" else if (it > 0) "right $it" else "on" },
    habits.map { habit -> IntArray(240) { turns.indexOf(habit[it % habit.size]) } },
    order = 7,
)

// Blue-green for left, grey for straight on, orange for right; the sharper the turn, the stronger.
fun ink(turn: Int): Vec4 {
    val t = turns[turn] / 144.0
    return if (t == 0.0) okhsl(0.7, 0.15, 0.32)
    else okhsl(if (t < 0) 0.50 else 0.10, 0.55 + 0.4 * abs(t), 0.42 + 0.14 * abs(t))
}

// Where the turn would take a pen that was moving to the right.
fun arrow(turn: String) = when (turn.substringAfter(' ', "0").toInt()) {
    0 -> "→"
    in 1..60 -> if ("left" in turn) "↗" else "↘"
    90 -> if ("left" in turn) "↑" else "↓"
    else -> if ("left" in turn) "↖" else "↙"
}

val page = dasher(hand, noun = "step", colour = ::ink, label = ::arrow, width = 640, height = 460)

fun again(habit: Int, times: Int) =
    List(times * habits[habit].size) { turns.indexOf(habits[habit][it % habits[habit].size]) }
page.follow((again(2, 3) + again(3, 2) + again(5, 5) + again(3, 2) + again(8, 6)).toIntArray())

controlGroup {
    slider("speed", 0.2, 3.0, step = 0.1, initialValue = 1.0) { page.speed = it }
    button("another habit") { page.write(hand.babble(160)) }
}

val W = 640.0
val H = 440.0
val step = 10.0

// The points a pen goes through from `from`, facing `facing` degrees, and the way it faces at the end.
fun walk(from: Vec2, facing: Double, path: IntArray): Pair<List<Vec2>, Double> {
    var at = from
    var angle = facing
    val points: MutableList<Vec2> = [from]
    for (turn in path) {
        angle += turns[turn]
        at = at + vec(cos(angle * PI / 180), sin(angle * PI / 180)) * step
        points += at
    }
    return points to angle
}

var middle = vec(0, 0)
var span = 300.0
fun picture(glide: Double): List<FLine> {
    val (drawn, facing) = walk(vec(0, 0), 0.0, page.written)
    // Keep the whole drawing on the page, and glide when it grows.
    val (x0, x1) = drawn.minOf { it.x } to drawn.maxOf { it.x }
    val (y0, y1) = drawn.minOf { it.y } to drawn.maxOf { it.y }
    middle = middle + (vec((x0 + x1) / 2, (y0 + y1) / 2) - middle) * glide.f
    span += (max(260.0, max((x1 - x0) * H / W, (y1 - y0).d) + 110.0) - span) * glide
    fun place(p: Vec2) = (p - middle) * (H / span) + vec(W / 2, H / 2)
    val out: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            color = vec(0.97, 0.95, 0.90, 1.0)
        },
    ]
    for (future in futures) {
        out +=
            polylineFrom(walk(drawn.last(), facing, future.symbols).first.map(::place)).apply {
                color = vec(0.05, 0.45, 0.60, (0.10 + 0.9 * sqrt(future.chance)).coerceAtMost(0.8))
                thickness = 1.5
            }
    }
    if (drawn.size > 1)
        out +=
            polylineFrom(drawn.map(::place)).apply {
                color = vec(0.09, 0.10, 0.16, 1.0)
                thickness = 3.0
            }
    out += fline {
        val tip = place(drawn.last())
        circle(tip.x, tip.y, 6)
        filled = true
        color = vec(0.98, 0.50, 0.20, 1.0)
    }
    return out
}

// Everywhere the pen is likely to go next. It is worked out again whenever the pen moves.
var futures: List<Future> = []
var known: IntArray? = null
var moved = 0.0
var before = 0.0
loop {
    val now = AnimationClock.nowSeconds()
    if (page.written !== known) {
        known = page.written
        futures = hand.futures(page.written, atLeast = 0.004, longest = 30)
        moved = now
    }
    // The page glides for a second after the pen stops, and then there is nothing to draw.
    if (now - moved < 1.5)
        lines(
            picture(1 - exp(-(now - before) * 5)),
            channel = "drawing",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
    before = now
    delay(16)
}
```

## 3. library

<!-- field-box id="dasher_library" index="2" -->

```edn [field-box id="dasher_library" role="properties"]
{"id" "dasher_library" "index" 2 "name" "library" "parents" ["root"] "children" ["dasher_interval" "dasher_price" "dasher_any_number" "dasher_dasher" "dasher_whisper"] "properties" {"children" #{#afield/box "dasher_interval" #afield/box "dasher_price" #afield/box "dasher_any_number" #afield/box "dasher_dasher" #afield/box "dasher_whisper"} "parents" #{#afield/box "root"} "name" "library" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_library_code_.kt" "lines" 33 "characters" 1309 "sha256" "6b75cfcf39640bf6f9657c5f9451a7391bb6e5af13bf90b4e9dc70693347916e"}]}
```

```kotlin [field-property box="dasher_library" name="code" path="dasher_library_code_.kt"]
import afield.math.coding.*

// What the other boxes ask: how likely is each letter, after the ones before it? Choose what it has read.
propUpDown<ContextModel>(letters)

var mine = "type or paste your own writing here. a page or two is enough for it to pick up your habits."

// The code of every box in this document, as something to read.
fun code() = inside.boxes.values.sortedBy { it.id }.joinToString("\n") { it.code ?: "" }

fun read(what: String) {
    letters = when (what) {
        "box code" -> ContextModel.ofText(code(), letters = (' '..'~').joinToString("") + "\n")
        "my writing" -> ContextModel.ofText(mine, letters = ContextModel.PLAIN)
        else -> ContextModel.ofText(mobyDick(), letters = ContextModel.PLAIN)
    }
    markdown("model", "It has read **$what**: ${"%,d".format(letters.read)} letters, of ${letters.symbols.size} kinds.")
}

// Setting up a control calls it once. Only what you do from there on counts.
var ready = false
controlGroup("reading") {
    keys("Moby-Dick", "box code", "my writing") { key, down ->
        if (down && ready) read(["Moby-Dick", "box code", "my writing"][key])
    }
    multilineText("my writing", mine) {
        val new = it != mine
        mine = it
        if (new && ready) read("my writing")
    }
}
ready = true
read("Moby-Dick")
```

## 4. dasher

<!-- field-box id="dasher_dasher" index="3" -->

```edn [field-box id="dasher_dasher" role="properties"]
{"id" "dasher_dasher" "index" 3 "name" "dasher" "parents" ["root" "dasher_library"] "children" ["dasher_poster"] "properties" {"children" #{#afield/box "dasher_poster"} "parents" #{#afield/box "root" #afield/box "dasher_library"} "name" "dasher" "_tombstone" false "frame" #afield/rect [1040.0 1180.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_dasher_code_.kt" "lines" 11 "characters" 423 "sha256" "d96099b6dc014891d2e5395a6f05c5bc2adcc93e1ff0ff55e4cbf62542f838fa"}]}
```

```kotlin [field-property box="dasher_dasher" name="code" path="dasher_dasher_code_.kt"]
import afield.math.coding.*

// Hold the button down and point at the letter you want. Everything you could write is in there.
propUp<ContextModel>(letters)

// What you have written, for any box beneath this one.
propDown<String>(said) = ""

val page = dasher(letters, follow = "call me anything you like") { said = it.text }

controlGroup { slider("speed", 0.3, 4.0, step = 0.1, initialValue = 1.0) { page.speed = it } }
```

## 5. tunes

<!-- field-box id="dasher_tunes" index="4" -->

```edn [field-box id="dasher_tunes" role="properties"]
{"id" "dasher_tunes" "index" 4 "name" "tunes" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "tunes" "_tombstone" false "frame" #afield/rect [2960.0 1180.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_tunes_code_.kt" "lines" 147 "characters" 6000 "sha256" "5fa4604f6db783ef655d95b8186c60e06c57a911ef81e26c16dc17f55c9f11c2"}]}
```

```kotlin [field-property box="dasher_tunes" name="code" path="dasher_tunes_code_.kt"]
import afield.math.coding.*

// Dasher over tunes. Steer up for higher notes. What is likely comes from the nine old songs below.
val songs =
    """
    c1 c1 g1 g1 a1 a1 g2 f1 f1 e1 e1 d1 d1 c2 g1 g1 f1 f1 e1 e1 d2 g1 g1 f1 f1 e1 e1 d2 c1 c1 g1 g1 a1 a1 g2 f1 f1 e1 e1 d1 d1 c2
    c1 d1 e1 c1 c1 d1 e1 c1 e1 f1 g2 e1 f1 g2 g½ a½ g½ f½ e1 c1 g½ a½ g½ f½ e1 c1 c1 G1 c2 c1 G1 c2
    e1 e1 f1 g1 g1 f1 e1 d1 c1 c1 d1 e1 e1 d1 d2 e1 e1 f1 g1 g1 f1 e1 d1 c1 c1 d1 e1 d1 c1 c2
    e1 d1 c1 d1 e1 e1 e2 d1 d1 d2 e1 g1 g2 e1 d1 c1 d1 e1 e1 e1 e1 d1 d1 e1 d1 c4
    c1 c1 c1 d1 e2 d2 c1 e1 d1 d1 c4 c1 c1 c1 d1 e2 d2 c1 e1 d1 d1 c4 d1 d1 d1 d1 A2 A2 d1 c1 B1 A1 G4 c1 c1 c1 d1 e2 d2 c1 e1 d1 d1 c4
    g1 a1 g1 f1 e1 f1 g2 d1 e1 f2 e1 f1 g2 g1 a1 g1 f1 e1 f1 g2 d2 g2 e1 c2
    c1 e1 f1 g4 c1 e1 f1 g4 c1 e1 f1 g2 e2 c2 e2 d4 e1 e1 d1 c2 c1 e2 g2 g1 f4 e1 f1 g2 e2 c2 d2 c4
    G1 c2 e½ c½ e2 d1 c2 A1 G2 G1 c2 e½ c½ e2 d1 g4 e1 g2 g½ e½ c2 G1 A2 c½ A½ G2 G1 c2 e½ c½ e2 d1 c4
    g1 e1 e2 f1 d1 d2 c1 d1 e1 f1 g1 g1 g2 g1 e1 e2 f1 d1 d2 c1 e1 g1 g1 c4
""".trim()
        .split(Regex("\\s+"))

val keyOf =
    ["G" to 55, "A" to 57, "B" to 59, "c" to 60, "d" to 62, "e" to 64, "f" to 65, "g" to 67, "a" to 69, "b" to 71]
        .toMap()
fun pitch(note: String) = keyOf.getValue(note.take(1))
fun beats(note: String) = if (note.endsWith("½")) 0.5 else note.drop(1).toDouble()

// The notes in the order they are stacked: the highest on top, and short before long.
val notes = songs.distinct().sortedWith(compareBy({ -pitch(it) }, { beats(it) }))
val tunes = ContextModel(notes, [notes.let { n -> IntArray(songs.size) { n.indexOf(songs[it]) } }], order = 4)

// In its box a long note has a long tail: g♪, g, g–, g–––.
fun name(note: String) = note.take(1) + if (beats(note) < 1) "♪" else "–".repeat(beats(note).toInt() - 1)

fun ink(note: Int) =
    okhsl(0.95 - 0.055 * (pitch(notes[note]) - 55), 0.78, 0.44 + 0.05 * beats(notes[note]).coerceAtMost(2.0))

// ---- sound: off until you ask ----
var sound = false
var hz = 220f
var strike = -1f // when the last note was struck, by the audio clock; NaN asks for it to be struck now
var length = 0.5f
fun strike(note: Int) {
    hz = (440 * 2.0.pow((pitch(notes[note]) - 69) / 12.0)).toFloat()
    length = (0.45 * beats(notes[note])).toFloat()
    strike = Float.NaN
}
val voice =
    TriOsc(Param { hz }) *
        Param {
            if (strike.isNaN()) strike = time
            if (!sound || strike < 0) 0f else exp(-(time - strike) / length)
        }.smoothed(0.006f)

// ---- the steering, and the page of music beside it ----
var written = 0
var playing = -1 // which note is being played back
var next = 0.0 // and when the one after it is due

val page = dasher(tunes, noun = "note", colour = ::ink, label = ::name, height = 440, speed = 0.6) {
    // A new note sounds as it is written. Going back is silent.
    if (it.written.size > written) strike(it.written.last())
    written = it.written.size
}
page.follow(tunes.idsOf("e1 e1 f1 g1 g1 f1 e1 d1 c1 c1 d1 e1 f1 g2 a1 a1 g2 c4".split(" ")))

controlGroup {
    checkbox("sound", initialValue = false) { sound = it }
    slider("speed", 0.2, 3.0, step = 0.1, initialValue = 0.6) { page.speed = it }
    button("play it") {
        playing = 0
        next = AnimationClock.nowSeconds()
    }
}

val W = 860.0
val H = 230.0
fun high(note: Int) = 18 + 12.0 * (71 - pitch(notes[note]))

fun bar(x: Double, note: Int, wide: Double, c: Vec4, thick: Double) = fline {
    moveTo(x + thick / 2, high(note))
    lineTo(x + max(thick / 2 + 0.1, wide * beats(notes[note]) - thick / 2 - 2), high(note))
    thickness = thick
    color = c
}

// What is written, and pale beside it all the ways it is likely to go on.
fun score(): List<FLine> {
    val beat = 24.0
    val played = page.written
    val before = played.sumOf { beats(notes[it]) }
    val from = max(0.0, before * beat - 480)
    val out: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            color = vec(0.04, 0.05, 0.08, 1.0)
        },
    ]
    for (line in [64, 67, 71]) out +=
        seg(vec(0, 18 + 12.0 * (71 - line)), vec(W, 18 + 12.0 * (71 - line))).apply { color = vec(1, 1, 1, 0.07) }
    // Each way of going on is drawn once, however many longer ones begin with it.
    val done: MutableSet<List<Int>> = mutableSetOf()
    for (future in tunes.futures(played, atLeast = 0.01, longest = 10)) {
        var x = 20 + before * beat - from
        for (k in future.symbols.indices) {
            val note = future.symbols[k]
            if (done.add(future.symbols.take(k + 1)))
                out +=
                    bar(
                        x,
                        note,
                        beat,
                        ink(note).let { vec(it.x, it.y, it.z, (0.12 + 0.8 * sqrt(future.chance)).coerceAtMost(0.7)) },
                        5.0,
                    )
            x += beats(notes[note]) * beat
        }
    }
    var x = 20 - from
    for ((k, note) in played.withIndex()) {
        val wide = beats(notes[note]) * beat
        if (x + wide > 0)
            out +=
                bar(
                    x,
                    note,
                    beat,
                    if (k == playing - 1) vec(1, 1, 1, 1) else ink(note) * 0.8f + vec(0.2, 0.2, 0.2, 0.2),
                    10.0,
                )
        x += wide
    }
    return out
}

var drawn = [-2] to 0
val scene = loop {
    val now = AnimationClock.nowSeconds()
    if (playing in page.written.indices && now >= next) {
        strike(page.written[playing])
        next += 0.45 * beats(notes[page.written[playing]])
        playing++
    } else if (playing >= page.written.size && now >= next) playing = -1
    val state = page.written.toList() to playing
    if (state != drawn) {
        drawn = state
        lines(score(), channel = "score", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
    }
}
scene + audio(voice, gain = 0.12f)
```

## 6. any_number

<!-- field-box id="dasher_any_number" index="5" -->

```edn [field-box id="dasher_any_number" role="properties"]
{"id" "dasher_any_number" "index" 5 "name" "any_number" "parents" ["root" "dasher_library"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "dasher_library"} "name" "any_number" "_tombstone" false "frame" #afield/rect [80.0 1180.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_any_number_code_.kt" "lines" 88 "characters" 3174 "sha256" "50420e8d87a23388a896f8a001d4bca9c7efb44d225440ef7a947d74f7e22e80"}]}
```

```kotlin [field-property box="dasher_any_number" name="code" path="dasher_any_number_code_.kt"]
import afield.math.coding.*

// Any number says something. Here is what this model hears in it.
propUp<ContextModel>(letters)

// The digits after the point of three numbers.
val known = [
    "π" to "1415926535897932384626433832795028841971693993751058209749445923078164062862089986280348253421170679",
    "e" to "7182818284590452353602874713526624977572470936999595749669676277240766303535475945713821785251664274",
    "√2" to "4142135623730950488016887242096980785696718753769480731766797379907324784621070388503875343276415727",
]
var number = known[0].second
var touched = false
var began = 0.0
var round = 0

fun say(digits: String) {
    number = digits.filter { it.isDigit() }.take(600)
    began = AnimationClock.nowSeconds()
    round++
    touched = true
}

controlGroup {
    text("0.", number, everyKey = true) { say(it) }
    button("another number") { say(400 { "${(0..9).random()}" }.joinToString("")) }
}
// Setting up a control calls it once. Only what you do from here on counts.
touched = false

val W = 860.0
val H = 250.0

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4) = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = vec(0, 0, 0, 0)
    caption = LineCaption(s, x, y, size = size, color = ink, baseline = "middle")
}

// Break a text into rows of at most `most` letters, at the spaces.
fun rows(text: String, most: Int): List<String> {
    val out: MutableList<String> = []
    for (word in text.split(" ")) {
        if (out.isEmpty() || out.last().length + word.length + 1 > most) out += word
        else out += out.removeLast() + " " + word
    }
    return out
}

var drawn = "" to 0
loop {
    val since = AnimationClock.nowSeconds() - began
    // Until you choose a number, it goes from one to the next by itself.
    if (!touched && since > number.length / 30.0 + 3.5) {
        say(known[(known.indexOfFirst { it.second == number } + 1) % known.size].second)
        touched = false
    }
    // Thirty digits a second come in, and a letter goes out as soon as it is certain.
    val digits = number.take(((AnimationClock.nowSeconds() - began) * 30).toInt())
    if (digits to round != drawn) {
        drawn = digits to round
        val text = letters.spell(letters.read(digits))
        val ground = fline {
            rect(0, 0, W, H)
            filled = true
            color = vec(0.04, 0.05, 0.08, 1.0)
        }
        val tail = "0." + digits.take(4) + if (digits.length > 82) "…" + digits.takeLast(76) else digits.drop(4)
        val whose = known.find { it.second == number }?.let { "the digits of ${it.first}" } ?: ""
        lines(
            [
                ground,
                words(whose, 18.0, H - 24, 17.0, vec(1, 1, 1, 0.5)),
                words(tail, 18.0, 28.0, 19.0, vec(1.0, 0.65, 0.25, 1.0)),
            ] +
                rows(text, 62).takeLast(5).mapIndexed { i, row ->
                    words(row, 18.0, 74.0 + 32 * i, 26.0, vec(0.94, 0.95, 1.0, 1.0))
                },
            channel = "says",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
    }
    delay(30)
}
```

## 7. price

<!-- field-box id="dasher_price" index="6" -->

```edn [field-box id="dasher_price" role="properties"]
{"id" "dasher_price" "index" 6 "name" "price" "parents" ["root" "dasher_library"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "dasher_library"} "name" "price" "_tombstone" false "frame" #afield/rect [2000.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_price_code_.kt" "lines" 25 "characters" 997 "sha256" "6568438acc9d6d1f50ff3befdb8ab7c8ec58716e646c96e9a97a407430f2a033"}]}
```

```kotlin [field-property box="dasher_price" name="code" path="dasher_price_code_.kt"]
import afield.math.coding.*

// How long is the number, and how surprising is the sentence? Letter by letter, they are the same.
propUp<ContextModel>(letters)

fun plot(text: String) {
    val ids = letters.idsOf(letters.tidy(text))
    val surprise = letters.prices(ids).runningFold(0.0) { sum, bits -> sum + bits }
    val length = (0..ids.size).map { letters.interval(ids.copyOf(it)).shortestBinary().length }
    showSignals(
        "surprise of the letters so far, in bits" to surprise,
        "binary digits in the shortest number" to length,
        channel = "price",
        xTitle = "letters",
        yTitle = "bits",
        width = 860,
        height = 380,
    )
    val gap = length.zip(surprise).maxOf { (l, s) -> l - s }
    markdown("gap", "The number is never more than **${gap.f2} bits** longer than the surprise.")
}

val opening = "a dead whale or a stove boat, and a quizzical zebra"
plot(opening)
controlGroup { text("sentence", opening, everyKey = true) { plot(it) } }
```

## 8. whisper

<!-- field-box id="dasher_whisper" index="7" -->

```edn [field-box id="dasher_whisper" role="properties"]
{"id" "dasher_whisper" "index" 7 "name" "whisper" "parents" ["root" "dasher_library"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "dasher_library"} "name" "whisper" "_tombstone" false "frame" #afield/rect [4880.0 1180.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_whisper_code_.kt" "lines" 86 "characters" 3633 "sha256" "9b349f5b762ec807c1efa627c423fe1eb575a2f7e60796dd521a2d4deb12dfef"}]}
```

```kotlin [field-property box="dasher_whisper" name="code" path="dasher_whisper_code_.kt"]
import afield.math.coding.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

// Dasher with a language model whispering. At every space, a model running on this machine says which words it expects.
propUp<ContextModel>(letters)

val server = "http://127.0.0.1:11434" // where Ollama listens
val name = "llama3.2:3b"

// The letters are guessed as before, and leant towards the words that were whispered at the last space.
class Whispered(val letters: ContextModel, val words: Map<String, Map<String, Double>>) : SymbolModel {
    override val symbols
        get() = letters.symbols

    override fun shares(before: IntArray, count: Int): IntArray {
        val plain = letters.shares(before, count)
        val text = letters.spell(before.copyOf(count))
        val word = text.substringAfterLast(' ')
        val still = (words[text.dropLast(word.length)] ?: return plain).filterKeys {
            it.length > word.length && it.startsWith(word)
        }
        val sure = still.values.sum()
        val trust = 0.8 * sure / (sure + 0.02)
        val weights = DoubleArray(symbols.size) { plain[it] * (1 - trust) / WHOLE }
        for ((expected, chance) in still) weights[symbols.indexOf("${expected[word.length]}")] += trust * chance / sure
        return wholeShares(weights)
    }
}

// Ask for the twenty most likely next words, each with a space after it.
val http = HttpClient.newHttpClient()
fun expected(text: String): Map<String, Double> {
    val ask = buildJsonObject {
        put("model", name)
        put("prompt", text.trimEnd())
        put("raw", true)
        put("stream", false)
        put("logprobs", true)
        put("top_logprobs", 20)
        putJsonObject("options") { put("num_predict", 1) }
    }
    val request =
        HttpRequest.newBuilder(URI("$server/api/generate")).POST(HttpRequest.BodyPublishers.ofString("$ask")).build()
    val reply = Json.parseToJsonElement(http.send(request, HttpResponse.BodyHandlers.ofString()).body()).jsonObject
    val out: MutableMap<String, Double> = mutableMapOf()
    for (one in reply.getValue("logprobs").jsonArray[0].jsonObject.getValue("top_logprobs").jsonArray) {
        val token = one.jsonObject.getValue("token").jsonPrimitive.content
        val word = letters.tidy(token).trim()
        if (token.startsWith(" ") && word.isNotEmpty() && word.all { it.isLetter() })
            out["$word "] = (out["$word "] ?: 0.0) + exp(one.jsonObject.getValue("logprob").jsonPrimitive.double)
    }
    return out
}

var words: Map<String, Map<String, Double>> = mapOf()
val page = dasher(letters)
page.write("the capital of france is ")

loop {
    val text = page.text.dropLast(page.text.substringAfterLast(' ').length)
    if (text.isNotBlank() && text !in words) {
        val heard = runCatching { withContext(Dispatchers.IO) { expected(text) } }
        words = words + (text to (heard.getOrNull() ?: mapOf()))
        page.model = Whispered(letters, words)
        markdown(
            "whisper",
            heard.fold(
                {
                    "After *${text.trim()}* it expects " +
                        it.entries.sortedByDescending { it.value }.take(6).joinToString { "**${it.key.trim()}**" } +
                        "."
                },
                {
                    "Nobody is whispering. Start Ollama on this machine, and get a model for it with `ollama pull $name`."
                },
            ),
        )
    }
    delay(50)
}
```

## 9. poster

<!-- field-box id="dasher_poster" index="8" -->

```edn [field-box id="dasher_poster" role="properties"]
{"id" "dasher_poster" "index" 8 "name" "poster" "parents" ["root" "dasher_dasher"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "dasher_dasher"} "name" "poster" "_tombstone" false "frame" #afield/rect [2000.0 1180.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_poster_code_.kt" "lines" 59 "characters" 1723 "sha256" "53eaca90e8f0cf79d7d2e2873ada9c2062b2602f8325d72d92abbfc0bdbcf4bc"}]}
```

```kotlin [field-property box="dasher_poster" name="code" path="dasher_poster_code_.kt"]
import afield.math.coding.*

// What you write in the dasher box, set in type. The more surprising a letter is, the bigger it gets.
val W = 860.0
val H = 130.0
val ids = letters.idsOf(said)
val sizes = letters.prices(ids).map { min(112.0, 28 + 11 * it) }
val tint = dasherColour(letters.symbols)

// Shrink the line to fit once it is as wide as the page.
val fit = min(1.0, (W - 40) / max(1.0, sizes.sum() * 0.48))

// This box runs again for every letter. How big each one had grown is kept in between, so that nothing jumps.
prop<List<Double>>(grown, [])

fun type(): List<FLine> {
    var x = 20.0
    return ids.indices.map { i ->
        fline {
            moveTo(x, 96.0)
            lineTo(x + 0.1, 96.0)
            color = vec(0, 0, 0, 0)
            caption = LineCaption(
                letters.symbols[ids[i]],
                x,
                96.0,
                size = grown[i],
                color = tint(ids[i]) * 0.7f + vec(0.3, 0.3, 0.3, 0.3),
                baseline = "alphabetic",
            )
            x += grown[i] * 0.48
        }
    }
}
val ground = fline {
    rect(0, 0, W, H)
    filled = true
    color = vec(0.04, 0.05, 0.08, 1.0)
}

var before = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    val part = 1 - exp(-(now - before) * 7)
    before = now
    grown = sizes.mapIndexed { i, size ->
        val was = grown.getOrElse(i) { 1.0 }
        was + (size * fit - was) * part
    }
    lines(
        [ground] + type(),
        channel = "poster",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
    )
    if (sizes.indices.all { abs(grown[it] - sizes[it] * fit) < 0.05 }) end()
}
```

## 10. interval

<!-- field-box id="dasher_interval" index="9" -->

```edn [field-box id="dasher_interval" role="properties"]
{"id" "dasher_interval" "index" 9 "name" "interval" "parents" ["root" "dasher_library"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "dasher_library"} "name" "interval" "_tombstone" false "frame" #afield/rect [1040.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_interval_code_.kt" "lines" 161 "characters" 6319 "sha256" "878ce8589b30698cc5abebf922381bd289b0828b25001d0a6bfb73f4feca747d"}]}
```

```kotlin [field-property box="dasher_interval" name="code" path="dasher_interval_code_.kt"]
import afield.math.coding.*

// Type a sentence and watch the line from 0 to 1 close in on it.
propUp<ContextModel>(letters)

var sentence = "call me ishmael"
var touched = false
var shown = 0 // how many letters of it are on the page
var arrived = 0.0 // when the last of them came

controlGroup {
    text("sentence", sentence, everyKey = true) {
        sentence = it.take(70)
        shown = letters.tidy(sentence).length
        arrived = AnimationClock.nowSeconds()
        touched = true
    }
}
// Setting up a control calls it once. Only what you do from here on counts.
touched = false
shown = 1
arrived = AnimationClock.nowSeconds()

// One strip of the picture: the letter that came, the shares of the whole alphabet just before it, and the stretch
// of the line that is left once it is known.
class Strip(val letter: Int, val shares: IntArray, val left: CodeInterval)

fun strips(text: String): List<Strip> {
    val ids = letters.idsOf(text)
    var stretch = CodeInterval.ALL
    return ids.indices.map { i ->
        val shares = letters.shares(ids, i)
        stretch = stretch.narrow(shares, ids[i])
        Strip(ids[i], shares, stretch)
    }
}

val W = 860.0
val H = 470.0
val top = 12.0
val tall = 330.0
val tint = dasherColour(letters.symbols)

fun block(x: Double, y: Double, w: Double, h: Double, ink: Vec4) = fline {
    rect(x, y, w, h)
    filled = true
    stroked = false
    color = ink
}

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "start") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = vec(0, 0, 0, 0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "middle")
}

fun faded(c: Vec4, a: Double) = vec(c.x, c.y, c.z, a)

// Where letter `s` lies in its strip, from 0 at the top to 1.
fun Strip.span(s: Int) = (0 until s).sumOf { shares[it] } / WHOLE.d to (0..s).sumOf { shares[it] } / WHOLE.d

fun picture(strips: List<Strip>, now: Double): List<FLine> {
    val out: MutableList<FLine> = [block(0.0, 0.0, W, H, vec(0.04, 0.05, 0.08, 1.0))]
    val most = 14
    val seen = strips.takeLast(most)
    val pitch = min(92.0, (W - 30) / max(seen.size, 6))
    val wide = pitch * 0.5
    var y0 = top
    var y1 = top + tall
    for ((i, strip) in seen.withIndex()) {
        val x = 16 + i * pitch
        // The newest strip opens out of the letter before it.
        val open =
            if (i < seen.size - 1) 1.0 else ((now - arrived) / 0.35).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
        val a = y0 + (top - y0) * open
        val b = y1 + (top + tall - y1) * open
        if (i > 0) {
            out +=
                polylineFrom(
                    [vec(x - pitch + wide, y0), vec(x, a), vec(x, b), vec(x - pitch + wide, y1)],
                    closed = true,
                ).apply {
                    filled = true
                    stroked = false
                    color = faded(tint(seen[i - 1].letter), 0.30)
                }
        }
        var at = a
        for (s in strip.shares.indices) {
            val h = (b - a) * strip.shares[s] / WHOLE
            val mine = s == strip.letter
            if (h > 0.4) out += block(x, at, wide, max(0.3, h - 0.6), faded(tint(s), if (mine) 1.0 else 0.38))
            if (h > 9 || mine) {
                val size = if (mine) max(15.0, min(30.0, h * 0.8)) else min(17.0, h * 0.8)
                val name = letters.symbols[s].replace(' ', '␣')
                // The letter that came stands beside the strip when its own box is too thin to hold it.
                if (mine && h < 15) out += words(name, x + wide + 4, at + h / 2, size, vec(1, 1, 1, 1))
                else out += words(name, x + wide / 2, at + h / 2, size, vec(1, 1, 1, if (mine) 1.0 else 0.5), "middle")
            }
            at += h
        }
        val (from, to) = strip.span(strip.letter)
        y0 = a + (b - a) * from
        y1 = a + (b - a) * to
    }
    if (strips.isEmpty()) return out
    // The two ends of the stretch, and the shortest number between them.
    val left = strips.last().left
    val say = left.shortestDecimal()
    val digits = min(80, say.length)
    val low = left.startDecimal(digits)
    val high = left.endDecimal(digits)
    val same = low.zip(high).takeWhile { it.first == it.second }.size
    val size = min(21.0, (W - 90) / (digits + 2) / 0.5)
    for ((row, line) in [Triple("from", low, 0.45), Triple("to", high, 0.45), Triple("say", say, 1.0)].withIndex()) {
        val y = 374.0 + row * 32
        val (name, number, light) = line
        out += words(name, 16.0, y, 17.0, vec(1, 1, 1, 0.5))
        // The digits the two ends share, up to x, and then the ones where they part.
        val x = 70 + same * size * 0.47
        val ink = if (row == 2) vec(1.0, 0.65, 0.25, 1.0) else vec(1, 1, 1, 0.95)
        out += words(number.take(same), x, y, size, ink, "end")
        out += words(number.drop(same), x, y, size, faded(ink, light))
    }
    return out
}

var drawn = -1 to 0.0
loop {
    val now = AnimationClock.nowSeconds()
    val clean = letters.tidy(sentence)
    // Until you type, it types by itself.
    if (!touched && now - arrived > if (shown < clean.length) 0.6 else 5.0) {
        shown = if (shown < clean.length) shown + 1 else 1
        arrived = now
    }
    // Nothing moves once the newest strip is open.
    if (shown to arrived != drawn || now - arrived < 0.5) {
        val strips = strips(clean.take(shown))
        lines(
            picture(strips, now),
            channel = "line",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
        if (shown to arrived != drawn) {
            val left = strips.lastOrNull()?.left ?: CodeInterval.ALL
            val digits = left.shortestDecimal().length - 2
            markdown(
                "size",
                if (strips.isEmpty()) "Nothing typed yet, so it could be anywhere from 0 to 1."
                else
                    "${strips.size} letter${if (strips.size == 1) "" else "s"}: a surprise of **${left.bits.f1} bits**. The shortest number that says them has **${left.shortestBinary().length}** binary digits, or $digits decimal ones.",
            )
        }
        drawn = shown to arrived
    }
}
```

## 11. whole_book

<!-- field-box id="dasher_whole_book" index="10" -->

```edn [field-box id="dasher_whole_book" role="properties"]
{"id" "dasher_whole_book" "index" 10 "name" "whole_book" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "whole_book" "_tombstone" false "frame" #afield/rect [2960.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dasher_whole_book_code_.kt" "lines" 40 "characters" 1651 "sha256" "42956f8b6fd0c361941444429d26274afb262c26407b3d93d722a0b7c4d17ebc"}]}
```

```kotlin [field-property box="dasher_whole_book" name="code" path="dasher_whole_book_code_.kt"]
import afield.math.coding.*

// Learn from all of Moby-Dick but its last pages, then pack those pages into one number and unpack it again.
val book = ContextModel.ofText("", letters = ContextModel.PLAIN).tidy(mobyDick())
val pages = 20_000

fun reader(order: Int) = ContextModel.ofText(book.dropLast(pages), letters = ContextModel.PLAIN, order = order)

val best = reader(5)
val message = best.idsOf(book.takeLast(pages))

// Huffman's code gives each letter a whole number of bits, the same wherever it comes.
val counts = IntArray(best.symbols.size) { 1 }
for (letter in best.idsOf(book.dropLast(pages))) counts[letter]++

val sizes: MutableList<Pair<String, Int>> = ["Huffman" to HuffmanCode(counts).encode(message).size]
for (order in 0..5) {
    val model = if (order == 5) best else reader(order)
    sizes += "$order back" to model.encode(message).size
}

val chart =
    Chart("The last pages of Moby-Dick", xLabel = "how many letters back the model looks", yLabel = "bits a letter")
        .bars("bits", sizes.map { it.first }, sizes.map { it.second.d / pages })
chart.width = 760.0
chart.height = 360.0
showChart(chart, channel = "bits")

val number = best.encode(message)
val back = best.decode(number, pages)
val price = best.price(message)
markdown(
    "back",
    """
    ${"%,d".format(pages)} letters became one number of **${"%,d".format(number.size)} bits**. Their surprise is ${"%,.1f".format(price)}.

    ${if (back.contentEquals(message)) "Unpacked again, **every letter is back**." else "**Something is wrong:** the text that came back is different."}

    > …${best.spell(back.takeLast(118).toIntArray())}""".trimIndent(),
)
```

