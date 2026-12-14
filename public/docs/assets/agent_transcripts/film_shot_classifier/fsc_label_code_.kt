import java.io.File
import kotlinx.serialization.json.*

/*
Name the shots yourself: each shot's frame, a button per size and per angle. Every click is saved
to shot_labels_mine.json beside the films, in the same shape as shot_labels.json, so your names can
stand in for mine as the answer key.
*/
val found =
    Json.parseToJsonElement(File(System.getProperty("java.io.tmpdir"), "field_film_shots.json").readText()).jsonObject
val films = found["films"]!!.jsonArray.map { it.jsonObject }
val saved = File(found["labels"]!!.jsonPrimitive.content)
val shots = films.flatMap { f -> f["shots"]!!.jsonArray.indices.map { f["name"]!!.jsonPrimitive.content to it } }
val sizes = listOf("EW", "W", "F", "MW", "M", "MCU", "CU", "ECU", "-")
val angles = listOf("High", "EyeLevel", "Low", "-")

// What is already saved: film -> size list and angle list, "?" where a shot is not named yet.
val mine = films.associate { f ->
    val name = f["name"]!!.jsonPrimitive.content
    val n = f["shots"]!!.jsonArray.size
    val old =
        if (saved.exists())
            Json.parseToJsonElement(saved.readText()).jsonObject["films"]?.jsonObject?.get(name)?.jsonObject
        else null
    fun column(key: String) =
        MutableList(n) { k -> old?.get(key)?.jsonArray?.getOrNull(k)?.jsonPrimitive?.content ?: "?" }
    name to mapOf("size" to column("size"), "angle" to column("angle"))
}
var at = shots.indexOfFirst { (f, k) -> mine.getValue(f).getValue("size")[k] == "?" }.coerceAtLeast(0)

fun save() {
    val films = mine.mapValues { (_, c) -> JsonObject(c.mapValues { (_, v) -> JsonArray(v.map(::JsonPrimitive)) }) }
    saved.writeText(
        JsonObject(mapOf("labeller" to JsonPrimitive("named in Field's label shots box"), "films" to JsonObject(films)))
            .toString(),
    )
}

fun show() {
    val (film, k) = shots[at]
    val shot = films.first { it["name"]!!.jsonPrimitive.content == film }["shots"]!!.jsonArray[k].jsonObject
    val c = mine.getValue(film)
    val done = shots.count { (f, i) -> mine.getValue(f).getValue("size")[i] != "?" }
    display(
        "shot",
        "<img src='data:image/jpeg;base64,${shot["frame"]!!.jsonPrimitive.content}' style='width:480px'>" +
            "<div>$film shot ${k + 1}: size <b>${c.getValue("size")[k]}</b>, angle <b>${c.getValue("angle")[k]}</b>" +
            " ($done of ${shots.size} named)</div>",
    )
}

controlGroup(columns = 4) {
    for (s in sizes) button(s) { down ->
        if (down) {
            val (f, k) = shots[at]
            mine.getValue(f).getValue("size")[k] = s
            save()
            show()
        }
    }
}
controlGroup(columns = 4) {
    for (a in angles) button(a) { down ->
        if (down) {
            val (f, k) = shots[at]
            mine.getValue(f).getValue("angle")[k] = a
            save()
            show()
        }
    }
    button("back") { down ->
        if (down) {
            at = (at - 1 + shots.size) % shots.size
            show()
        }
    }
    button("next") { down ->
        if (down) {
            at = (at + 1) % shots.size
            show()
        }
    }
}
show()
