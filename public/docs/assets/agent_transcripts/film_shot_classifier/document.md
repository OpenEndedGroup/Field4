# Field Document: film_shot_classifier

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole" "mainLanguage"]}
```

## 1. python

<!-- field-box id="fsc_python" index="0" -->

```edn [field-box id="fsc_python" role="properties"]
{"id" "fsc_python" "index" 0 "name" "python" "parents" ["root"] "children" ["fsc_find"] "properties" {"children" #{#afield/box "fsc_find"} "parents" #{#afield/box "root"} "name" "python" "_tombstone" false "frame" #afield/rect [40.0 200.0 200.0 60.0] "mainLanguage" "python"} "blockProperties" []}
```

## 2. name shots

<!-- field-box id="fsc_name" index="1" -->

```edn [field-box id="fsc_name" role="properties"]
{"id" "fsc_name" "index" 1 "name" "name shots" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "name shots" "_tombstone" false "frame" #afield/rect [300.0 300.0 220.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "fsc_name_code_.kt" "lines" 260 "characters" 8829 "sha256" "0d88630987ca3bf0b6c7204ac18c1f44515e29f8697a79ed2efee216f59dc6f6"}]}
```

```kotlin [field-property box="fsc_name" name="code" path="fsc_name_code_.kt"]
import afield.simulation.optics.*
import java.io.File
import kotlinx.serialization.json.*

// The shots the Python box found, read back from where it left them.
val file = File(System.getProperty("java.io.tmpdir"), "field_film_shots.json")
val films = Json.parseToJsonElement(file.readText()).jsonArray.map { it.jsonObject }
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
```

## 3. find shots

<!-- field-box id="fsc_find" index="2" -->

```edn [field-box id="fsc_find" role="properties"]
{"id" "fsc_find" "index" 2 "name" "find shots" "parents" ["root" "fsc_python"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "fsc_python"} "name" "find shots" "_tombstone" false "frame" #afield/rect [40.0 300.0 220.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "fsc_find_code_.kt" "lines" 44 "characters" 2120 "sha256" "1f71214cf5929059ac41e201f14548736850ec5b7ec2642ac08be471264a42f9"}]}
```

```kotlin [field-property box="fsc_find" name="code" path="fsc_find_code_.kt"]
import base64, json, os, tempfile
import cv2
import fieldcv as cv4

# Three three-minute public-domain excerpts that come with fieldcv. I named the shots of the first
# two while building the classifier; Charade I named before anything ran on it, to test on.
films = [
    ("cemetery", "Night of the Living Dead (George A. Romero, 1968), 3:20 to 6:20"),
    ("newsroom", "His Girl Friday (Howard Hawks, 1940), 4:00 to 7:00"),
    ("charade", "Charade (Stanley Donen, 1963), 4:20 to 7:20"),
]


def people(found):
    return [dict(pose=p[:, :2].tolist(), world=w.tolist(), visibility=v.tolist())
            for p, w, v in zip(found.poses, found.world_poses, found.visibility)]


out = []
summary = []
for name, title in films:
    path = cv4.sample_path(name)
    shots = cv4.find_shots(path)                                         # split at hard cuts
    first = cv4.shot_people(path, shots, samples=5, fallbacks=False)    # the first version
    found = cv4.shot_people(path, shots)                                 # more frames, tiles, face, lines
    rows = []
    for f, before in zip(found, first):
        thumb = cv2.resize(f.image, (160, 120), interpolation=cv2.INTER_AREA)
        jpeg = base64.b64encode(cv2.imencode(".jpg", thumb, [cv2.IMWRITE_JPEG_QUALITY, 75])[1]).decode()
        rows.append(dict(
            start=f.shot.start_seconds, seconds=f.shot.seconds, thumb=jpeg,
            before=people(before), people=people(f), tiled=f.tiled,
            # Angle cues: the camera's tilt only when six or more upright lines agreed on it.
            camera=f.camera_pitch if f.pitch_lines >= 6 else None,
            head=f.face[2] if f.face else None,
        ))
    out.append(dict(name=name, title=title, shots=rows))
    summary.append(f"{title}: {len(shots)} shots, a person found in {sum(1 for r in rows if r['people'])}"
                   f" (first version {sum(1 for r in rows if r['before'])})")

# The Kotlin box beside this one reads the shots from here.
with open(os.path.join(tempfile.gettempdir(), "field_film_shots.json"), "w") as file:
    json.dump(out, file)
print("\n".join(summary))
```

