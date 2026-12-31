# Field Document: solidsl_faces

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. click a face

<!-- field-box id="faces_click" index="0" -->

```edn [field-box id="faces_click" role="properties"]
{"id" "faces_click" "index" 0 "name" "click a face" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "click a face" "_tombstone" false "frame" #afield/rect [60.0 60.0 380.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "faces_click_code_.kt" "lines" 82 "characters" 2781 "sha256" "530bde66820832bb8814bc70911ce46b6290a79bd001924519fe8f516dea01f5"}]}
```

```kotlin [field-property box="faces_click" name="code" path="faces_click_code_.kt"]
import afield.lang.solidsl.*

/*
Click any face. The panel says which piece of the expression made it and which numbers shape it,
and the flower moves there. Then drag the sliders: every face keeps its name, so the flower stays on it.
*/
var width = 3.4
var hole = 0.5
var post = 1.2
// the chosen face, and where on it the flower is: along it and up it from its middle
var chosen = "Union/1/Translate/Cylinder#wall"
var spot = vec(0, 0)

val shades = ["#c38d9e", "#41b3a3", "#85cdca", "#7fb069", "#8d8dda", "#6a9fb5", "#d36582"].map {
    hexColor(it).let { c -> floatArrayOf(c.x, c.y, c.z) }
}

// six petals round the origin, as one closed curve
val flower = fline {
    for (i in 0..180) {
        val a = 2 * PI * i / 180
        val r = 0.22 + 0.09 * cos(6 * a)
        if (i == 0) moveTo(r, 0) else lineTo(r * cos(a), r * sin(a))
    }
    color = vec(1, 1, 1, 1)
    thickness = 3.0
}

fun draw() {
    val part =
        (cuboid(width, 2, 0.6) - cylinder(2, hole).at(width / 2 - 1, 0, 0)) +
            cylinder(post, 0.5).at(-width / 2 + 0.9, 0, 0.3 + post / 2)
    val faces = part.faces()
    val labelled = part.faceMesh()
    three(name = "faces", width = 760, height = 480) {
        for ((face, piece) in labelled.pieces()) {
            val here = face.address == chosen
            mesh(
                piece,
                id = face.address,
                wireframe = false,
                hoverColor = vec(1, 1, 1, 1),
                material = ThreeSurfaceMaterial(
                    color = if (here) [0.95f, 0.65f, 0.12f] else shades[faces.idOf(face) % shades.size],
                ),
                onClick = { hit ->
                    chosen = hit.id
                    spot = faces.frameOf(face).orThrow().locate(hit.position)
                    draw()
                },
            )
        }
        val face = faces[chosen]
        lines(faces.frameOf(face).orThrow().draw(flower.transform { it + vec(spot.x, spot.y, 0) }, lift = 0.01))
        val numbers = part.numericSlots().filter { it.path.startsWith(face.leaf + ".") }
        markdown(
            "**${face.side}** of `${face.leaf}`\n\n" +
                numbers.joinToString("\n") { "- ${it.path.substringAfterLast('.')} = %.2f".format(it.value) },
            corner = "top-left",
        )
        camera(yaw = 58.0, pitch = 32.0, upAxis = ThreeUpAxis.Z)
        fitTo(vec(-2.3, -1, -0.3), vec(2.3, 1, 1.8))
        background("#1b1e24")
    }
}

draw()
controlGroup("the solid") {
    slider("width", 2.4, 5.0, 0.01, width) {
        width = it
        draw()
    }
    slider("hole radius", 0.2, 0.8, 0.01, hole) {
        hole = it
        draw()
    }
    slider("post height", 0.4, 2.0, 0.01, post) {
        post = it
        draw()
    }
}
displayOpen("the solid")
```

## 2. a lamp to pull about

<!-- field-box id="faces_lamp" index="1" -->

```edn [field-box id="faces_lamp" role="properties"]
{"id" "faces_lamp" "index" 1 "name" "a lamp to pull about" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a lamp to pull about" "_tombstone" false "frame" #afield/rect [920.0 60.0 380.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "faces_lamp_code_.kt" "lines" 91 "characters" 3681 "sha256" "373b67a1680e3e9d9d6622b743e28e6e2a3e452884943eb58295aaf1825b6066"}]}
```

```kotlin [field-property box="faces_lamp" name="code" path="faces_lamp_code_.kt"]
import afield.lang.solidsl.*

/*
A lamp put together by its faces. Drag the yellow handle: only the shade is told where to go, and the
joints work out what every other part has to do. Take a mate out and the lamp comes apart there.
*/
val bolt = cylinder(0.5, 0.075).turned(90, 0, 0)
fun hole(z: Double) = cylinder(1, 0.08).turned(90, 0, 0).at(0, 0, z)

// a bar with a bolt at its low end and a hole at its high end
fun arm(length: Double) = cuboid(0.3, 0.16, length + 0.3).at(0, 0, length / 2) - hole(length) + bolt

val plug = cylinder(0.16, 0.42).at(0, 0, 0.08)
val stand = cuboid(0.4, 0.16, 0.8).at(0, 0, 0.4) + plug - hole(0.62)
val pivot = bolt.at(0, 0, 1)
val inside = cylinder(0.9, 0.82, 0.24).at(0, 0, -0.05)
val shade = cylinder(0.9, 0.86, 0.3) - inside + cuboid(0.3, 0.16, 0.8).at(0, 0, 0.75) + pivot

lateinit var held: SolidPart
val lamp = solidAssembly {
    val foot = part("foot", cylinder(0.2, 1.1), fixed = true)
    val turret = part("turret", stand, at = vec(0, 0, 0.1))
    val lower = part("lower arm", arm(2.2), at = vec(0, 0.16, 0.7), turned = vec(0, -25, 0))
    val upper = part("upper arm", arm(1.8), at = vec(-0.9, 0, 2.7), turned = vec(0, 60, 0))
    held = part("shade", shade, at = vec(0.9, 0.16, 2.6))

    turret[plug, "bottom"] touches foot["top"]
    turret[plug, "wall"] concentricWith foot["wall"]

    // a hinge is a bolt in a hole, and two sides that touch
    lower[bolt, "wall"] concentricWith turret[hole(0.62), "wall"]
    lower["-y"] touches turret["+y"]
    upper[bolt, "wall"] concentricWith lower[hole(2.2), "wall"]
    upper["+y"] touches lower["-y"]
    held[pivot, "wall"] concentricWith upper[hole(1.8), "wall"]
    held["-y"] touches upper["+y"]
}

val brass = vec(1.0, 0.55, 0.12)
val paint = mapOf(
    "foot" to vec(0.9, 0.85, 0.72),
    "turret" to brass,
    "lower arm" to vec(0.95, 0.22, 0.08),
    "upper arm" to brass,
    "shade" to vec(0.04, 0.42, 0.36),
)
val meshes = lamp.parts.associate { it.name to it.shape.faceMesh().pieces() }
val lit = shade.faces()[inside, "wall"]
val beam = cylinder(2.4, 1.9, 0.82).at(0, 0, -1.65).let { it.faceMesh().pieces().getValue(it.faces()["wall"]) }

// the point of the shade that the handle holds
val grip = vec(0, 0, -0.45)
var pose = lamp.solve()

fun draw() {
    three(name = "lamp", width = 760, height = 560) {
        for ((part, faces) in meshes) for ((face, piece) in faces) {
            val glows = part == "shade" && face == lit
            val c = if (glows) vec(1.0, 0.85, 0.5) else paint.getValue(part)
            mesh(
                piece,
                id = "$part ${face.address}",
                wireframe = false,
                transform = pose.transform(part),
                // a little light of its own keeps the colours up
                material = ThreeSurfaceMaterial(
                    [c.x, c.y, c.z],
                    emissive = [c.x, c.y, c.z],
                    emissiveIntensity = if (glows) 1f else 0.25f,
                ),
            )
        }
        mesh(
            beam,
            id = "light",
            wireframe = false,
            opacity = 0.12,
            material = ThreeSurfaceMaterial([1f, 0.8f, 0.4f], emissive = [1f, 0.8f, 0.4f], emissiveIntensity = 1f),
            transform = pose.transform("shade"),
            cullBackFaces = false,
        )
        handle("shade", at = pose.point("shade", grip)) { drag ->
            pose = lamp.solve(from = pose, pull = SolidPull(held, grip, drag.position))
            draw()
        }
        camera(yaw = -20.0, pitch = 14.0, upAxis = ThreeUpAxis.Z)
        fitTo(vec(-1.8, -1.1, -0.1), vec(2.4, 1.1, 3.6))
        background("#1b1e24")
    }
}
draw()
```

