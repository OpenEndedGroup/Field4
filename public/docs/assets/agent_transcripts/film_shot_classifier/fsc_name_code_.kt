import afield.simulation.optics.*
import java.io.File
import kotlinx.serialization.json.*

// The shots the Python box found, read back from where it left them.
val file = File(System.getProperty("java.io.tmpdir"), "field_film_shots.json")
val films = Json.parseToJsonElement(file.readText()).jsonObject["films"]!!.jsonArray.map { it.jsonObject }
fun JsonElement.numbers() = jsonArray.map { p -> p.jsonArray.map { it.jsonPrimitive.double }.toDoubleArray() }
fun JsonElement.values() = jsonArray.map { it.jsonPrimitive.double }
fun JsonObject.number(key: String) = this[key]?.jsonPrimitive?.doubleOrNull

// One shot, named twice: [before] by the first version (pose on five frames, the body's lean for the
// angle), [after] with visibility, and the angle from the frame's lines and the face, or uncertain.
class Named(
    val film: String,
    val index: Int,
    val start: Double,
    val seconds: Double,
    val thumb: String,
    val before: FrameName?,
    val after: FrameName?,
    val angleBefore: ShotAngle?,
    val angleAfter: ShotAngle?,
)

val named = films.flatMap { film ->
    film["shots"]!!.jsonArray.mapIndexed { k, s ->
        val shot = s.jsonObject
        val first = shot["before"]!!.jsonArray.firstOrNull()?.jsonObject
        val person = shot["people"]!!.jsonArray.firstOrNull()?.jsonObject
        val before = first?.let { nameFrame(it["pose"]!!.numbers(), it["world"]!!.numbers()) }
        val after = person?.let { nameFrame(it["pose"]!!.numbers(), visibility = it["visibility"]!!.values()) }
        Named(
            film["name"]!!.jsonPrimitive.content,
            k,
            shot["start"]!!.jsonPrimitive.double,
            shot["seconds"]!!.jsonPrimitive.double,
            shot["thumb"]!!.jsonPrimitive.content,
            before,
            after,
            before?.angle,
            after?.let { shotAngleFromCues(shot.number("camera"), shot.number("head")) },
        )
    }
}

// What I call each shot, looking at the same frame: the size of the largest figure ("-": no one).
// One labeller, me; the cemetery and the newsroom named while building this, Charade before it ran.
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
    "charade" to
        [
            "MCU",
            "MCU",
            "MCU",
            "M",
            "MW",
            "F",
            "MCU",
            "MCU",
            "M",
            "MCU",
            "MCU",
            "MW",
            "MCU",
            "MCU",
            "MCU",
            "MCU",
            "MCU",
            "MCU",
            "MCU",
            "MCU",
            "F",
            "MCU",
            "MCU",
            "-",
            "MCU",
            "M",
            "MW",
            "M",
            "MCU",
            "MCU",
            "MW",
            "MCU",
            "MCU",
            "MCU",
            "MCU",
            "MCU",
            "MW",
            "M",
            "MCU",
            "M",
            "MCU",
            "MW",
            "MCU",
            "MCU",
            "MCU",
            "MCU",
            "MW",
            "MCU",
            "-",
            "F",
        ],
)
// Every shot is eye level to me except these.
val notLevel =
    mapOf(("cemetery" to 10) to ShotAngle.Low, ("cemetery" to 11) to ShotAngle.Low, ("charade" to 21) to ShotAngle.High)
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
fun size(name: FrameName?) = name?.let { short[it.size] } ?: "-"
fun label(n: Named) = labels.getValue(n.film)[n.index]
fun angle(n: Named) = notLevel[n.film to n.index] ?: ShotAngle.EyeLevel

// Which stage a wrong name goes back to.
val order = ["EW", "W", "F", "MW", "M", "MCU", "CU", "ECU"]
fun stage(n: Named): String {
    val mine = label(n)
    val said = size(n.after)
    return when {
        mine == "-" -> "a figure where there is none"
        said == "-" -> "pose missed the figure"
        abs(order.indexOf(mine) - order.indexOf(said)) == 1 -> "one step off"
        else -> "wrong frame or wrong person"
    }
}

// The shots still named wrongly, each with its frame, what it is called and what I call it.
val wrong = named.filter { size(it.after) != label(it) }
val sheet =
    wrong.joinToString("") { n ->
        "<figure style='margin:0'><img src='data:image/jpeg;base64,${n.thumb}' width='160' height='120' style='display:block'>" +
            "<figcaption style='font-size:11px;line-height:1.3'>${n.film} ${n.index + 1} · %.1f s<br>"
                .format(n.seconds) +
            "<span style='color:#ff8a7a'>${n.after?.size?.label ?: "no figure"}</span><br>mine: ${label(n)}<br>${stage(n)}</figcaption></figure>"
    }
display("still wrong", "<div style='display:grid;grid-template-columns:repeat(4,160px);gap:10px 8px'>$sheet</div>")

// Each film as a strip, one block per shot, as long as the shot and coloured by its size.
val sizes = order + "-"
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
val rows = ["cemetery", "newsroom", "charade"]
val strips = named.map { n ->
    val row = 50.0 * rows.indexOf(n.film)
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
        color = colours[sizes.indexOf(size(n.after))]
    }
}
showPlane(
    strips,
    channel = "timeline",
    width = 640,
    height = 150,
    padding = 4.0,
    window = Rect(0.0, 0.0, 612.0, 136.0),
    interactive = false,
)

// Before and after, stage by stage, on the films I built it on and on the one held out.
fun scores(shots: List<Named>): List<String> {
    val withFigure = shots.filter { label(it) != "-" }
    fun angles(pick: (Named) -> ShotAngle?): String {
        val given = withFigure.filter { pick(it) != null }
        return "${given.count { pick(it) == angle(it) }} of ${given.size}, ${withFigure.size - given.size} unnamed"
    }
    return [
        "${shots.count { size(it.before) == label(it) }} of ${shots.size}",
        "${shots.count { size(it.after) == label(it) }} of ${shots.size}",
        "${withFigure.count { it.before != null }} → ${withFigure.count { it.after != null }} of ${withFigure.size}",
        angles { it.angleBefore },
        angles { it.angleAfter },
        "${withFigure.count { angle(it) == ShotAngle.EyeLevel }} of ${withFigure.size}",
    ]
}
val built = scores(named.filter { it.film != "charade" })
val held = scores(named.filter { it.film == "charade" })
val confusions =
    wrong.groupingBy { "mine ${label(it)} → ${size(it.after)}" }.eachCount().entries.sortedByDescending { it.value }

fun stats(film: String): String {
    val shots = named.filter { it.film == film }
    val counts = sizes.map { s -> s to shots.count { size(it.after) == s } }.filter { it.second > 0 }
    return "| $film | ${shots.size} | %.1f s | ".format(shots.sumOf { it.seconds } / shots.size) +
        counts.joinToString(", ") { "${it.first} ${it.second}" } +
        " |"
}

markdown(
    "numbers",
    """
    Strips, top to bottom: the cemetery, the newsroom, Charade, three minutes each. Widest to closest: dark blue EW, W, F, teal MW, green M, yellow MCU, orange CU, red ECU; grey, no figure.

    | film | shots | average shot length | sizes |
    | --- | --- | --- | --- |
    ${stats("cemetery")}
    ${stats("newsroom")}
    ${stats("charade")}

    | agrees with me | cemetery and newsroom | Charade, held out |
    | --- | --- | --- |
    | size, first version | ${built[0]} | ${held[0]} |
    | size, now | ${built[1]} | ${held[1]} |
    | figure found | ${built[2]} | ${held[2]} |
    | angle from the body's lean | ${built[3]} | ${held[3]} |
    | angle from lines and face | ${built[4]} | ${held[4]} |
    | "eye level" every time | ${built[5]} | ${held[5]} |

    Still wrong: ${confusions.joinToString("; ") { "${it.key} (${it.value})" }}.""".trimIndent(),
)
