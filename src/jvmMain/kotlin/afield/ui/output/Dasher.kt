@file:afield.runtime.completion.CompletionCategory("Visualization")

package afield.ui.output

import afield.document.graph.Box
import afield.graphics.color.okhsl
import afield.math.coding.ContextModel
import afield.math.coding.SymbolModel
import afield.math.coding.WHOLE
import afield.math.coding.spell
import afield.math.coding.withFloor
import afield.math.linalg.Vec4
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Dasher: writing by steering, after David Ward and David MacKay (Ward, Blackwell and MacKay, UIST 2000).
 *
 * Everything you could write is stacked up along one side of a panel in alphabetical order, and each text
 * has room in proportion to how likely a [SymbolModel] finds it. You point at the place where your
 * sentence is and fly in. Zooming in on a line cut up by chances is arithmetic coding run
 * backwards, with a hand supplying the number. The symbols can be letters, notes, turns of a pen: anything
 * a model can guess.
 *
 * The flight is drawn in the browser at the display's own rate (`dasher_view.html`). It asks the box what is inside
 * a box while that is still a few pixels high, so a slow answer shows as an unlabelled box ahead and not as a stutter.
 */

/** What is being written in a [dasher] panel. */
class Dasher internal constructor(model: SymbolModel, private val floor: Double, speed: Double) {
    internal var raised: SymbolModel = if (floor > 0) model.withFloor(floor) else model
        private set
    internal var version = 0
        private set
    internal var command = 0
        private set
    internal var place: IntArray? = null
        private set
    internal var onWrite: () -> Unit = {}

    /** What gives each symbol its room. Set another and the boxes change under what is already written. */
    var model: SymbolModel = model
        set(value) {
            require(value.symbols == field.symbols) { "the new model must have the same symbols, in the same order" }
            field = value
            raised = if (floor > 0) value.withFloor(floor) else value
            version++
        }

    /** The ids of the symbols written so far. Going back takes the last ones off again. */
    var written: IntArray = IntArray(0)
        private set

    /** The names of the symbols written so far, joined up: the text, when the symbols are letters. */
    val text: String get() = model.spell(written)

    /** The cost of what is written, in bits: how many times over the view has doubled in size to get there. */
    var bits: Double = 0.0
        private set

    /** Frames drawn a second, over the last four seconds or so. */
    var rate: Double = 0.0
        private set

    /** The longest gap between two of those frames, in milliseconds. */
    var slowest: Double = 0.0
        private set

    /** How fast to fly: the place under the pointer reaches the crosshair in 1 / speed seconds. */
    var speed: Double = speed
        set(value) {
            field = value.coerceIn(0.05, 6.0)
        }

    internal var follow: IntArray? = null
        private set

    /** Fly to [symbols] by itself, go back to the start and do it again, until somebody takes hold. */
    fun follow(symbols: IntArray) {
        check(symbols)
        follow = symbols
        command++
        place = IntArray(0)
    }

    /** [follow] for a text; letters the model does not have are put into ones it has. */
    fun follow(text: String) = follow(idsOf(text))

    /** Put the view at [symbols], as if somebody had just written them. */
    fun write(symbols: IntArray) {
        check(symbols)
        follow = null
        command++
        place = symbols
    }

    /** [write] for a text; letters the model does not have are put into ones it has. */
    fun write(text: String) = write(idsOf(text))

    /** Back to the start, with nothing written. */
    fun clear() = write(IntArray(0))

    private fun check(symbols: IntArray) =
        require(symbols.all { it in model.symbols.indices }) { "there is a symbol the model does not have" }

    private fun idsOf(text: String): IntArray {
        (model as? ContextModel)?.let { return it.idsOf(it.tidy(text)) }
        val ids = model.symbols.withIndex().associate { it.value to it.index }
        return text.mapNotNull { ids[it.toString()] }.toIntArray()
    }

    // Two pages can show the same panel, a talk and its document say. The one with a hand in it is
    // listened to, and otherwise the one that spoke first, until it falls silent.
    private var speaker = ""
    private var spoke = 0L
    private var hand = false

    internal fun heard(from: String, byHand: Boolean, now: Long, symbols: IntArray, bits: Double, rate: Double, slowest: Double): Boolean {
        if (from != speaker && now - spoke < 1500 && (hand || !byHand)) return false
        speaker = from
        spoke = now
        hand = byHand
        this.rate = rate
        this.slowest = slowest
        this.bits = bits
        if (symbols.contentEquals(written)) return false
        written = symbols
        return true
    }

    /**
     * What is inside the box at [base] + [path], and inside every box in it that would still be [low] pixels high
     * when the first is [high]: a list of ways down from [path], each with the shares found there.
     */
    internal fun open(base: IntArray, path: IntArray, high: Double, low: Double): List<Pair<IntArray, IntArray>> {
        val found = ArrayList<Pair<IntArray, IntArray>>()
        val model = raised
        val soFar = base + path
        val waiting = ArrayDeque<Pair<IntArray, Double>>()
        waiting += IntArray(0) to high
        // The nearest boxes first, and not so many that the answer is late.
        while (waiting.isNotEmpty() && found.size < 160) {
            val (way, size) = waiting.removeFirst()
            val shares = model.shares(soFar + way)
            found += way to shares
            for (s in shares.indices) {
                val inside = size * shares[s] / WHOLE
                if (inside >= low) waiting += (way + s) to inside
            }
        }
        return found
    }
}

private fun JsonElement?.ids(): IntArray = this?.jsonArray?.let { a -> IntArray(a.size) { a[it].jsonPrimitive.int } } ?: IntArray(0)

private fun ids(ids: IntArray): JsonArray = buildJsonArray { for (i in ids) add(JsonPrimitive(i)) }

/** Colours round the wheel in the order the symbols are stacked, with a space dark so that words stand apart. */
fun dasherColour(symbols: List<String>): (Int) -> Vec4 = { i ->
    if (symbols[i].isBlank()) okhsl(0.65, 0.28, 0.19) else okhsl(0.02 + 0.92 * i / symbols.size, 0.78, 0.50)
}

/**
 * A panel in which you write by steering (Dasher). Hold the button down and point at the letter you want: the
 * view flies towards it, and the letters that may follow open out inside it. A letter is written when its box passes the
 * line in the middle. Point to the left of the line and you go back, and the letters come off again.
 *
 * ```kotlin
 * val letters = ContextModel.ofText(mobyDick(), ContextModel.PLAIN)
 * dasher(letters) { markdown("said", "# ${it.text}") }
 * ```
 *
 * [onWrite] runs every time a symbol is added or taken off, and the returned [Dasher] always has what is
 * written so far. [model] can be about anything: see [ContextModel] for one that learns from examples.
 *
 * @param model gives each symbol its room, after what has been written
 * @param channel the output area
 * @param width panel width in CSS pixels
 * @param height panel height in CSS pixels
 * @param speed how fast to fly: the place under the pointer reaches the middle in 1 / speed seconds
 * @param floor added to every symbol's chance so that none is too small to steer into; Dasher's own is 0.002
 * @param follow a text to fly to by itself until somebody takes hold, or null
 * @param colour a colour for each symbol; every other layer is drawn a little darker
 * @param label what to write in a symbol's box
 * @param noun what one symbol is called, for the count underneath
 */
fun Box.dasher(
    model: SymbolModel,
    channel: String = "dasher",
    width: Int = 860,
    height: Int = 560,
    speed: Double = 1.0,
    floor: Double = 0.002,
    follow: String? = null,
    colour: (Int) -> Vec4 = dasherColour(model.symbols),
    label: (String) -> String = { if (it == " ") "␣" else it },
    noun: String = "letter",
    onWrite: (Dasher) -> Unit = {},
): Dasher {
    val dasher = Dasher(model, floor, speed)
    if (follow != null) dasher.follow(follow)
    var failed = ""
    fun changed() {
        try {
            onWrite(dasher)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Say it once: the same mistake comes round with every letter.
            val message = e.message ?: e.toString()
            if (message != failed) displayError("dasher { } threw: $message")
            failed = message
        }
    }
    fun css(c: Vec4, dim: Float) = "rgb(${(c.x * dim * 255).toInt()},${(c.y * dim * 255).toInt()},${(c.z * dim * 255).toInt()})"
    val binding = outputRequests("dasher-$channel") { request ->
        val ask = request.jsonObject
        val answer = when (val op = ask["op"]?.jsonPrimitive?.contentOrNull) {
            "hello" -> buildJsonObject {
                putJsonArray("names") { model.symbols.forEach { add(JsonPrimitive(it)) } }
                putJsonArray("labels") { model.symbols.forEach { add(JsonPrimitive(label(it))) } }
                putJsonArray("colours") {
                    for (i in model.symbols.indices) addJsonArray {
                        add(JsonPrimitive(css(colour(i), 1f)))
                        add(JsonPrimitive(css(colour(i), 0.78f)))
                    }
                }
                put("spell", model.symbols.all { it.length == 1 })
                put("speed", dasher.speed)
                put("one", noun)
                put("many", noun + "s")
                put("text", ids(dasher.written))
            }
            "open" -> withContext(Dispatchers.Default) {
                val base = ask["base"].ids()
                val low = ask["low"]?.jsonPrimitive?.doubleOrNull ?: 5.0
                buildJsonObject {
                    putJsonArray("open") {
                        for (want in ask["want"]!!.jsonArray) addJsonArray {
                            val high = want.jsonObject["high"]?.jsonPrimitive?.doubleOrNull ?: low
                            for ((way, shares) in dasher.open(base, want.jsonObject["path"].ids(), high, low)) addJsonArray {
                                add(ids(way))
                                add(ids(shares))
                            }
                        }
                    }
                }
            }
            "place" -> withContext(Dispatchers.Default) {
                val text = ask["text"].ids()
                val version = dasher.version
                val raised = dasher.raised
                buildJsonObject {
                    put("v", version)
                    putJsonArray("shares") { for (i in text.indices) add(ids(raised.shares(text, i))) }
                }
            }
            "at" -> {
                val byHand = ask["hand"]?.jsonPrimitive?.booleanOrNull ?: false
                fun number(name: String) = ask[name]?.jsonPrimitive?.doubleOrNull ?: 0.0
                if (dasher.heard(
                        ask["me"]?.jsonPrimitive?.contentOrNull ?: "", byHand, System.currentTimeMillis(),
                        ask["text"].ids(), number("bits"), number("rate"), number("slow"),
                    )
                ) changed()
                buildJsonObject {
                    put("v", dasher.version)
                    put("n", dasher.command)
                    put("speed", dasher.speed)
                    dasher.follow?.let { put("follow", ids(it)) }
                    dasher.place?.let { put("place", ids(it)) }
                }
            }
            else -> error("dasher does not know '$op'")
        }
        JsonPrimitive(answer.toString())
    }
    display(
        channel,
        """<iframe src="/dasher_view.html?binding=${binding.id}" """ +
            """style="border:0;display:block;background:#0a0c13;width:${width}px;height:${height}px"></iframe>""",
    )
    displayOpen(channel)
    return dasher
}
