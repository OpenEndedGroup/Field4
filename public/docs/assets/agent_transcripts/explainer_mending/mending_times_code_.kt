import afield.math.coding.*

// Multiply every byte of a photograph by the same number, and then divide it again.
val photo = imgFromFile("public/docs/assets/madp_tetra/tabby_cat.jpg")
val bytes = ByteArray(photo.data.size) { (photo.data[it] * 255).roundToInt().toByte() }

var by = 87
var ordinary = false

fun ByteArray.each(change: (Int) -> Int): ByteArray {
    val table = ByteArray(256) { change(it).toByte() }
    return ByteArray(size) { table[this[it].toInt() and 255] }
}

// A control can move while the last picture is still being drawn. They take turns, so the newest is the one that stays.
fun draw() = synchronized(photo) {
    val times: ByteArray
    val back: ByteArray
    if (ordinary) {
        times = bytes.each { it * by % 256 }
        // Several bytes can give the same answer. Which one was it? Take the first that fits.
        back = times.each { answer -> (0..255).firstOrNull { it * by % 256 == answer } ?: 0 }
    } else {
        times = bytes.each { GF256.times(it, by) }
        back = times.each { GF256.over(it, by) }
    }
    fun seen(b: ByteArray) = bytesToImg(b, photo.width * 3, look = ByteLook.RGB)
    showImgGrid("× $by" to seen(times), "÷ $by" to seen(back), channel = "photograph", columns = 2, cellSide = 512)
    val wrong = back.indices.count { back[it] != bytes[it] }
    markdown(
        "back",
        if (wrong == 0) "Every one of the ${"%,d".format(bytes.size)} bytes is back."
        else "**${"%,d".format(wrong)}** of the ${"%,d".format(bytes.size)} bytes came back wrong.",
    )
}

controlGroup {
    slider("times", 1.0, 255.0, step = 1.0, initialValue = by.d) {
        by = it.toInt()
        draw()
    }
    checkbox("the ordinary way, and start again at 256", ordinary) {
        ordinary = it
        draw()
    }
}
draw()
displayOpen("photograph")
