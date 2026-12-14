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
{"id" "fsc_name" "index" 1 "name" "name shots" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "name shots" "_tombstone" false "frame" #afield/rect [300.0 300.0 220.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "fsc_name_code_.kt" "lines" 173 "characters" 6084 "sha256" "2ee8876e2dcbb01812e43e975221bd32336f69b131ee959727b130888de57500"}]}
```

```kotlin [field-property box="fsc_name" name="code" path="fsc_name_code_.kt"]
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
```

## 3. find shots

<!-- field-box id="fsc_find" index="2" -->

```edn [field-box id="fsc_find" role="properties"]
{"id" "fsc_find" "index" 2 "name" "find shots" "parents" ["root" "fsc_python"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "fsc_python"} "name" "find shots" "_tombstone" false "frame" #afield/rect [40.0 300.0 220.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "fsc_find_code_.kt" "lines" 32 "characters" 1417 "sha256" "b05f55ad69605c9f98e27ad1e90cd128395f944a859af824faf28e1013115408"}]}
```

```kotlin [field-property box="fsc_find" name="code" path="fsc_find_code_.kt"]
import base64, json, os, tempfile
import cv2
import fieldcv as cv4

# Two three-minute public-domain excerpts that come with fieldcv: a horror film cut into many
# shots, and a comedy staged in long takes.
films = [
    ("cemetery", "Night of the Living Dead (George A. Romero, 1968), 3:20 to 6:20"),
    ("newsroom", "His Girl Friday (Howard Hawks, 1940), 4:00 to 7:00"),
]

out = []
summary = []
for name, title in films:
    path = cv4.sample_path(name)
    shots = cv4.find_shots(path)              # split at hard cuts
    found = cv4.shot_people(path, shots)      # pose landmarks for everyone, largest first
    rows = []
    for f in found:
        thumb = cv2.resize(f.image, (240, 180), interpolation=cv2.INTER_AREA)
        jpeg = base64.b64encode(cv2.imencode(".jpg", thumb, [cv2.IMWRITE_JPEG_QUALITY, 80])[1]).decode()
        rows.append(dict(
            start=f.shot.start_seconds, seconds=f.shot.seconds, thumb=jpeg,
            people=[dict(pose=p[:, :2].tolist(), world=w.tolist()) for p, w in zip(f.poses, f.world_poses)],
        ))
    out.append(dict(name=name, title=title, shots=rows))
    summary.append(f"{title}: {len(shots)} shots, a person found in {sum(1 for r in rows if r['people'])}")

# The Kotlin box beside this one reads the shots from here.
with open(os.path.join(tempfile.gettempdir(), "field_film_shots.json"), "w") as file:
    json.dump(out, file)
print("\n".join(summary))
```

