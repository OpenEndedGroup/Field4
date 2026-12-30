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
