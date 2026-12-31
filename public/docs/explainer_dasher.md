# A sentence is one number

<div data-field-transcript-gallery hidden></div>

Everything you could ever write already has a place on the line between 0 and 1, and you can fly to it. This talk finds the
number for a sentence, finds the sentence for a number, and then hands you the controls of
[Dasher](https://www.inference.org.uk/dasher/), David Ward and David MacKay's way of writing without a keyboard.

[Open →](offline.html?file=assets/agent_transcripts/explainer_dasher/metadata.edn)

Follow the talk figure by figure on this page. Each figure is a box in the document: you'll see its code and what it
draws, with the slide that uses it in the margin. **Open →** shows the whole document beside the page; **Open in Field·4** imports a copy you can steer. To give the
talk, run its `deck` box in Field's desktop app.
[Live figures beside prose](presentation_studio.md#live-figures-beside-prose) shows how to build a deck like this one.

Go straight to [the flying](#steer) if you like. It needs nothing from the parts before it.

## Closing in

<figure class="field-margin-figure" markdown>
![The slide “Closing in”: its prose on the left, and on the right a column of letters for each letter of call me ishmael, with the number that says it below.](assets/explainer_dasher/slides/interval.png)
</figure>

Cut the line from 0 to 1 into a piece for every letter, with long pieces for likely letters. Take the piece for the
first letter you want, and cut that up in the same way for the second. Each letter leaves you a shorter stretch of the line,
and any number inside the last stretch says the whole sentence:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_dasher_still.yaml" run-box="dasher_interval" capture-box="dasher_interval" name="explainer-dasher-interval" video="assets/explainer_dasher/interval.mp4" duration="14" fps="20" restart-target=true w="860" alt="A sentence types itself, call me ishmael. For each letter a coloured strip of the whole alphabet opens out of the letter before it, with the chosen letter lit. Below, two long numbers agree in more and more digits, and the shortest number between them grows to 0.07878622392."}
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

:::fold the picture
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
:::endfold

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

Every strip is the same alphabet in the same order. Only the sizes change, because the sizes are guesses, and the guesses depend
on what has been typed: after *ishmae* there is hardly room for anything but *l*.

`letters` holds the guesses. It comes from the box above this one, which has read *Moby-Dick* and is further
down [this page](#what-it-has-read). [`narrow`](reference/math.md#arithmeticcoding-kt--codeinterval--narrow) is all there is to the method:

```diffstatic {data-lang=kotlin}
stretch = stretch.narrow(letters.shares(ids, i), ids[i])
```

Type a sentence of your own. Then type as many letters of nonsense. *call me ishmael* needs 11 decimal digits, and
*xqj vkz wpf hbq*, which is just as long, needs 50.

## Digits are surprise

<figure class="field-margin-figure" markdown>
![The slide “Digits are surprise”: its prose on the left, and on the right two lines climbing together, almost on top of each other.](assets/explainer_dasher/slides/price.png)
</figure>

A letter that had half of the line to itself halves the stretch, and then the number needs one more binary digit. A letter that
had a quarter costs two, and one that had a thousandth costs ten. That is what a **bit** of surprise is:
[The price of a letter](explainer_transformer.md#the-price-of-a-letter) puts one over every letter of a sentence.

Add up the prices and you know how long the number has to be. Here the sum and the real number of digits are drawn together:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_dasher_still.yaml" run-box="dasher_price" capture-box="dasher_price" name="explainer-dasher-price" screenshot="assets/explainer_dasher/price.png" wait="3" w="860" padding="12" alt="Two lines climb together from 0 to about 132 bits over 51 letters, so close that they are hard to tell apart. They climb slowly through a dead whale or a stove boat, and steeply at the end, through quizzical zebra. Underneath it says that the number is never more than 1.81 bits longer than the surprise."}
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

The digits stay within two bits of the surprise, for one word or for a whole book. The two bits pay for landing on a number
that ends somewhere inside the stretch.

## Twenty thousand letters

<figure class="field-margin-figure" markdown>
![The slide “Twenty thousand letters”: its prose on the left, and on the right seven bars that get shorter.](assets/explainer_dasher/slides/whole-book.png)
</figure>

This is **arithmetic coding**, and it is a way to make files small. The last pages of *Moby-Dick* go into one number
here, and come out again. It takes the box about twenty seconds:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-dasher-whole_book" screenshot="assets/explainer_dasher/whole_book.png" wait="6" w="860" padding="12" alt="A bar chart of bits a letter for the last pages of Moby-Dick. Huffman's code and a model that looks at no letters before take about 4.3; looking back one letter takes 3.4, two 2.8, three 2.3, four 2.1 and five just over 2. Below: 20,000 letters became one number of 41,184 bits, their surprise is 41,182.6, and every letter is back."}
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

Huffman's method of 1952 gives each letter its own string of bits, the shorter the commoner. No string is shorter than one bit.
One number for the whole text has no such floor: in these pages one letter in seven costs less than a **tenth** of a
bit, like the *l* at the end of *ishmael*. So every improvement in the guessing shows up in the size. Each bar to the right looks one letter
further back before it guesses.

[`encode`](reference/math.md#arithmeticcoding-kt--encode) never holds a number that long. It works on 32 binary digits at a time and lets go of each one as soon as it
is settled, as a real file packer does. You can keep the result, send it, and [`decode`](reference/math.md#arithmeticcoding-kt--decode) it with the same model:

```diffstatic {data-lang=kotlin}
val number = best.encode(message) // 41,184 bits
best.decode(number, 20_000) // the same letters
```

## Any number says something

<figure class="field-margin-figure" markdown>
![The slide “Any number says something”: its prose on the left, and on the right the digits of pi with three lines of whaling nonsense below them.](assets/explainer_dasher/slides/any-number.png)
</figure>

Now go the other way. Put your finger anywhere on the line, and read off what is there. These are the digits of π, then of *e*, then of √2:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_dasher_still.yaml" run-box="dasher_any_number" capture-box="dasher_any_number" name="explainer-dasher-any_number" video="assets/explainer_dasher/any_number.mp4" duration="20.5" fps="20" restart-target=true w="860" alt="The digits of pi run in along the top. Beneath them words appear as the digits settle them: ed stubb, fir mysters tian, i'll, curling of a maticted itself, crazy. Then the digits of e, which say: t one have the windlass, and not a whale must be the audacing. Then those of the square root of two: ment in some peculiar to drawers."}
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

:::fold the picture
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
:::endfold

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

π has never been to sea. It sounds as if it has because most of the line belongs to things a whaler might say, so that is
where most numbers land. David MacKay's book puts it as sticking a pin into the line at random. **another number** sticks in
another pin; or type a birthday.

### What it has read

<figure class="field-margin-figure" markdown>
![The slide “It writes what it has read”: three buttons for what to read, and below them the digits of pi and what they say.](assets/explainer_dasher/slides/reading.png)
</figure>

The guesses come from this box. It counts which letters followed which in the text it is given, up to five letters
back, and it goes on learning from what you write:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_dasher_still.yaml" run-box="dasher_library" capture-box="dasher_library" name="explainer-dasher-library" screenshot="assets/explainer_dasher/library.png" wait="3" w="860" padding="12" alt="Three buttons, Moby-Dick, box code and my writing, and a field to paste your own writing into. Under them it says that it has read Moby-Dick: 1,187,391 letters, of 36 kinds."}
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

Press **box code** and it reads the code of the document it is in. Then π says something with a lot of brackets in it.
Paste a few pages of your own under **my writing**, and π will sound a little like you.

The boxes beneath ask it through a property, `letters`, and start again when it changes. To train a model on anything else, give
[`ContextModel.ofText`](reference/math.md#contextmodel-kt--contextmodel-companion--oftext) a string.

## Steer

<figure class="field-margin-figure" markdown>
![The slide “So steer”: its prose on the left, and on the right Dasher, flying past the words call me anything.](assets/explainer_dasher/slides/dasher.png)
</figure>

If every text has a place on the line, then writing is only going there. **Hold the mouse button and point at the letter you
want.** The view flies towards it, and the letters likely to follow open out inside it. When a letter passes the upright line it is
written. Point to the left of the line and you fly back out, and the letters come off again:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_dasher_still.yaml" run-box="dasher_dasher" capture-box="dasher_dasher" name="explainer-dasher-dasher" video="assets/explainer_dasher/dasher.mp4" duration="39.35" fps="30" video-width="1440" video-crf="24" w="860" alt="Coloured boxes with letters in them grow and stream from right to left past an upright white line. An orange line reaches from its middle to the place being flown to. As each letter's box passes the line, the letter joins the text along the top: call me anything you like. Then the orange line swings to the left, the boxes shrink back the way they came, and the letters come off one by one until nothing is written."}
import afield.math.coding.*

// Hold the button down and point at the letter you want. Everything you could write is in there.
propUp<ContextModel>(letters)

// What you have written, for any box beneath this one.
propDown<String>(said) = ""

val page = dasher(letters, follow = "call me anything you like") { said = it.text }

controlGroup { slider("speed", 0.3, 4.0, step = 0.1, initialValue = 1.0) { page.speed = it } }
```

Until you take hold it writes by itself, so that you can see how it goes. Three things make it easy to learn:

- The letters are always in alphabetical order, *a* at the top. Aim where the letter *should* be, and it will turn up.
- Further right is faster. Slow down by coming back towards the line.
- Likely words are big. After *anyth* the rest of the word takes up most of the page, so you sail through it. A word it has never seen takes
  longer, but there is always room to get in. Dasher gives every letter 0.002 of the page on top of its chance, and so does this one.

A click without holding also sets off, and another click stops.

The distance flown is the surprise. Every bit is one doubling of the view, whichever letters it goes on, so what you can write
in a minute is how fast you can steer, divided by how surprising you are. In the
[first trial](http://www.inference.org.uk/djw30/papers/uist2000.html), taking dictation from *Emma*, the fastest writer
of all, one of its authors, made 34 words a minute with a mouse.

### In a box of your own

It takes only a few lines. [`write`](reference/visualization.md#dasher-kt--dasher--write) puts the view somewhere to begin with, and the block at the end runs whenever a letter comes or goes:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" screenshot="assets/explainer_dasher/own.png" wait="6" timeout="300" w="860" padding="12" embed=true name="dasher-own" alt="Dasher just after the words a thing like the. Boxes for the letters that may come next are stacked down the page in the order of the alphabet, each in its own colour, with the letters that may follow them inside. Below, the same words again, in bold."}
import afield.math.coding.*

val letters = ContextModel.ofText(mobyDick(), letters = ContextModel.PLAIN)
val page = dasher(letters) { markdown("said", "# ${it.text}") }
page.write("a thing like the ")
```

### What you wrote is a value

<figure class="field-margin-figure" markdown>
![The slide “What you steer to is a value”: call me anything you like in letters of many sizes, above the Dasher that is writing it.](assets/explainer_dasher/slides/poster.png)
</figure>

`page.text` is the text, and [`propDown`](reference/workspace.md#reactiveprops-kt--propdown) hands it to any box beneath. This one sets it in type, with the letters that
were hard to guess made bigger:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_dasher_poster.yaml" run-box="dasher_poster" capture-box="dasher_poster" name="explainer-dasher-poster" video="assets/explainer_dasher/poster.mp4" duration="40" fps="20" restart-target=true w="860" alt="Letters join a line of type on a dark page one at a time and grow into place: call me anything you like. The letters that begin words are large, and the ones that finish them small. Then they leave again, last one first."}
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

It runs again for every letter that comes or goes, so when you go back in the box above, letters leave this one too.

### With somebody whispering

A better guesser makes the likely places bigger, and you get there sooner. This box asks a language model on your own machine, at every space,
which words it expects next, and gives them most of the room:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_dasher_still.yaml" run-box="dasher_whisper" capture-box="dasher_whisper" name="explainer-dasher-whisper" screenshot="assets/explainer_dasher/whisper.png" wait="3" wait-output-contains="it expects" w="860" padding="12" alt="Dasher after the words the capital of france is. The boxes that begin located, not and paris are by far the biggest, already spelled some way in. Below it says: after the capital of france is it expects paris, located, not, actually, a, what."}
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

*the capital of italy is rome and it is hot* is 114 bits long to a model that has only read *Moby-Dick*, and 68 with the whispering. The rest of the letters
are still there in between, so you can always say something else.

It needs [Ollama](https://ollama.com) and a small model, `llama3.2:3b`. Nothing else on this page does. `Whispered` is a whole [`SymbolModel`](reference/math.md#symbolmodel-kt-symbolmodel): a list of names and one
function, and anything that can guess can be one.

## A tune is a place too

<figure class="field-margin-figure" markdown>
![The slide “A tune is a place too”: its prose on the left, and on the right Dasher with the names of notes, and a score below it.](assets/explainer_dasher/slides/tunes.png)
</figure>

Nothing in [`dasher`](reference/visualization.md#dasher-kt--dasher) knows about letters. It needs a list of things that can come next, and something that guesses. Here the
things are notes, high ones at the top, and the guesses come from nine old songs:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-dasher-tunes" video="assets/explainer_dasher/tunes.mp4" duration="37" fps="30" video-width="1440" video-crf="24" wall-clock="The sound is off, and the picture keeps time by AnimationClock." w="860" alt="The same flight through coloured boxes, now with the names of notes in them, a dash for each extra beat. Below, each note written becomes a bright bar on a staff, and pale bars to its right show where the tune is likely to go. It plays into Ode to Joy and leaves for another song, then flies back to the start and the notes come off again."}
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

:::fold the picture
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
:::endfold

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

Tick **sound** and each note sounds as you pass it. The pale bars in the lower picture are everything the songs suggest from here, brightest where they
agree. Set off into *Ode to Joy*, and where it has a few notes in common with another song you can change
over: the film leaves it for *Twinkle, Twinkle*.

Your own tunes go in as text, `e1` for one beat of E and `g½` for half a beat of G.

## A drawing is a place

<figure class="field-margin-figure" markdown>
![The slide “A drawing is a place”: loops, a wave and a star drawn on cream paper above a Dasher full of arrows, and its prose on the right.](assets/explainer_dasher/slides/pen.png)
</figure>

Now the things are **turns**. The pen always moves on by one step, and you choose how sharply it turns: up for left and down for
right.

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-dasher-pen" video="assets/explainer_dasher/pen.mp4" duration="42" fps="30" video-width="960" video-crf="28" w="640" alt="Above, boxes with arrows in them fly past an upright line. Below, a pen draws on cream paper: joined-up loops, then a wave, a star, a wave again and petals. A fan of fine blue lines runs ahead of it, one strong line when it is sure and a spray of many when it is not."}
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

:::fold a drawing for it to make by itself: loops, a wave, a star and petals
fun again(habit: Int, times: Int) =
    List(times * habits[habit].size) { turns.indexOf(habits[habit][it % habits[habit].size]) }
page.follow((again(2, 3) + again(3, 2) + again(5, 5) + again(3, 2) + again(8, 6)).toIntArray())
:::endfold

controlGroup {
    slider("speed", 0.2, 3.0, step = 0.1, initialValue = 1.0) { page.speed = it }
    button("another habit") { page.write(hand.babble(160)) }
}

:::fold the picture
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
:::endfold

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

The blue lines are everywhere the pen may go next, darkest where the guess is surest. It has gone over ten habits of the hand: circles, waves, stars,
battlements, clouds, petals. Go along with it and it finishes the loop for you. Lean the other way in the middle of one and the
lines spray out, because it no longer knows what you are doing. Three or four steps later it has another idea.

A habit is a list of angles, so a new one is one line: `[0, 0, 0, 90]` is a square. **another habit** lets the model draw by itself, with a
random number for a hand.

## Where it came from

David MacKay made the first Dasher in 1997, and David Ward made it into a working system for his PhD. It is
[free software](https://www.inference.org.uk/dasher/), and people who cannot use a keyboard write with it by mouse, by touch,
or by looking where they want to go.

- David J. Ward, Alan F. Blackwell and David J. C. MacKay,
  [*Dasher: a data entry interface using continuous gestures and language models*](http://www.inference.org.uk/djw30/papers/uist2000.pdf),
  UIST 2000.
- David J. C. MacKay, [*Information Theory, Inference, and Learning Algorithms*](https://www.inference.org.uk/itprnn/book.html), 2003, free to
  read on screen. Chapter 6 has arithmetic coding, the pin, and Dasher as an arithmetic coder turned round.
- 3Blue1Brown's [video on arithmetic coding](https://www.youtube.com/watch?v=qbsb9DpdZ6s) set this page off.

The guessing here is a standard method, prediction by partial matching, a plainer relative of the one in the paper.

## Where to go next

- [Open the boxes on this page](agent_transcripts.md#explainer_dasher) as one document, and steer.
- [A language model built by hand](explainer_transformer.md) is about where good guesses come from.
- [Pictures that mend themselves](explainer_mending.md) adds bytes instead of taking them out, so that a picture can lose some.
- [Where the bytes of a GIF go](explainer_gif.md) packs pictures with a dictionary instead of a guess.
- [Local AI](local_ai.md) connects Field to a language model on your own machine, a much better guesser than counting letters.
- [A pen that expects what comes next](learned_pen.md#what-the-pen-expects-next) is the same idea with a learned guesser for handwriting.
- [Sound](sound.md) has better instruments to put behind the notes.
- Things to try: steer through your own diary; give the tunes box a song of yours twice over, so that it leans that way; add a habit that draws
  your initial; make the *things* the colours of a painting, or the steps of a dance.
