import afield.simulation.optics.*
import java.io.File
import kotlinx.serialization.json.*

// The shots the Python box found, read back from where it left them.
val file = File(System.getProperty("java.io.tmpdir"), "field_film_shots.json")
val films = Json.parseToJsonElement(file.readText()).jsonArray.map { it.jsonObject }
fun JsonElement.numbers() = jsonArray.map { p -> p.jsonArray.map { it.jsonPrimitive.double }.toDoubleArray() }

// One shot: when it starts and how long it lasts, its frame, and the name of its largest figure.
class Named(
    val film: String,
    val index: Int,
    val start: Double,
    val seconds: Double,
    val thumb: String,
    val name: FrameName?,
    val people: Int,
)

val named = films.flatMap { film ->
    film["shots"]!!.jsonArray.mapIndexed { k, s ->
        val shot = s.jsonObject
        val people = shot["people"]!!.jsonArray.map { it.jsonObject }
        // The largest figure, if there is one; nameFrame is null when its eyes are out of frame.
        val name = people.firstOrNull()?.let { nameFrame(it["pose"]!!.numbers(), it["world"]!!.numbers()) }
        Named(
            film["name"]!!.jsonPrimitive.content,
            k,
            shot["start"]!!.jsonPrimitive.double,
            shot["seconds"]!!.jsonPrimitive.double,
            shot["thumb"]!!.jsonPrimitive.content,
            name,
            people.size,
        )
    }
}

// What I call each shot, looking at the same frame: the size of the largest figure, and the angle.
// "-" is a shot with no one in it.
val labels = mapOf(
    "cemetery" to
        [
            "MCU",
            "F",
            "M",
            "-",
            "EW",
            "F",
            "M",
            "M",
            "M",
            "W",
            "M",
            "CU",
            "-",
            "M",
            "-",
            "M",
            "MW",
            "M",
            "CU",
            "F",
            "CU",
            "-",
        ],
    "newsroom" to ["MW", "M", "MW", "M", "MW", "MCU", "MW", "M", "MW"],
)
val lowAngle = setOf("cemetery" to 10, "cemetery" to 11)
val short = mapOf(
    ShotSize.ExtremeWide to "EW",
    ShotSize.Wide to "W",
    ShotSize.Full to "F",
    ShotSize.MediumWide to "MW",
    ShotSize.Medium to "M",
    ShotSize.MediumCloseUp to "MCU",
    ShotSize.CloseUp to "CU",
    ShotSize.ExtremeCloseUp to "ECU",
)
fun predicted(n: Named) = n.name?.let { short[it.size] } ?: "-"
fun label(n: Named) = labels.getValue(n.film)[n.index]

// The contact sheet: every shot's frame, what nameShot says, and what I said.
val sheet =
    named.joinToString("") { n ->
        val ok = predicted(n) == label(n)
        val colour = if (ok) "#7fd18b" else "#ff8a7a"
        "<figure style='margin:0'><img src='data:image/jpeg;base64,${n.thumb}' width='160' height='120' style='display:block'>" +
            "<figcaption style='font-size:11px;line-height:1.3'>${n.film} ${n.index + 1} · %.1f s<br>"
                .format(n.seconds) +
            "<span style='color:$colour'>${n.name ?: "no figure"}</span>" +
            (if (ok) "" else "<br>mine: ${label(n)}") +
            "</figcaption></figure>"
    }
display("contact sheet", "<div style='display:grid;grid-template-columns:repeat(4,160px);gap:10px 8px'>$sheet</div>")

// Each film as a strip, one block per shot, as long as the shot and coloured by its predicted size.
val sizes = ["EW", "W", "F", "MW", "M", "MCU", "CU", "ECU", "-"]
val colours = [
    vec(0.10, 0.20, 0.45, 1.0),
    vec(0.15, 0.35, 0.70, 1.0),
    vec(0.20, 0.55, 0.85, 1.0),
    vec(0.30, 0.70, 0.65, 1.0),
    vec(0.55, 0.80, 0.35, 1.0),
    vec(0.90, 0.80, 0.25, 1.0),
    vec(0.95, 0.55, 0.20, 1.0),
    vec(0.85, 0.25, 0.20, 1.0),
    vec(0.35, 0.35, 0.38, 1.0),
]
val strips = named.map { n ->
    val row = if (n.film == "cemetery") 0.0 else 50.0
    val x0 = 3.4 * n.start
    val x1 = x0 + 3.4 * n.seconds - 1.0
    fline {
        moveTo(x0, row)
        lineTo(x1, row)
        lineTo(x1, row + 36.0)
        lineTo(x0, row + 36.0)
        close()
        filled = true
        stroked = false
        color = colours[sizes.indexOf(predicted(n))]
    }
}
showPlane(
    strips,
    channel = "timeline",
    width = 640,
    height = 100,
    padding = 4.0,
    window = Rect(0.0, 0.0, 612.0, 86.0),
    interactive = false,
)

// The numbers a film historian asks for first.
fun stats(film: String): String {
    val shots = named.filter { it.film == film }
    val counts = sizes.map { s -> s to shots.count { predicted(it) == s } }.filter { it.second > 0 }
    return "| $film | ${shots.size} | %.1f s | ".format(shots.sumOf { it.seconds } / shots.size) +
        counts.joinToString(", ") { "${it.first} ${it.second}" } +
        " |"
}
val right = named.count { predicted(it) == label(it) }
val withFigure = named.filter { label(it) != "-" }
val found = withFigure.count { it.name != null }
val confusions =
    named
        .filter { predicted(it) != label(it) }
        .groupingBy { "mine ${label(it)} → named ${predicted(it)}" }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
val angles = named.filter { it.name?.angle != null }
val angleRight = angles.count { n ->
    val mine = if ((n.film to n.index) in lowAngle) ShotAngle.Low else ShotAngle.EyeLevel
    n.name!!.angle == mine
}

markdown(
    "numbers",
    """
    Top strip the cemetery, bottom the newsroom, each three minutes long, one block per shot. Colours, widest to closest: dark blue EW, W, F, teal MW, green M, yellow MCU, orange CU, red ECU; grey, no figure.

    | film | shots | average shot length | predicted sizes |
    | --- | --- | --- | --- |
    ${stats("cemetery")}
    ${stats("newsroom")}

    **Shot size:** $right of ${named.size} shots agree with my labels. A figure was found in $found of the ${withFigure.size} shots that have one.
    Disagreements: ${confusions.joinToString("; ") { "${it.key} (${it.value})" }}.

    **Angle:** $angleRight of ${angles.size} figures given an angle agree with mine (two low angles, the rest eye level).""".trimIndent(),
)
