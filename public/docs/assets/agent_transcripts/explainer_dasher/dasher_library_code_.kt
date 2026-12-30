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
