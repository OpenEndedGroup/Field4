# Field Document: explainer_cameras

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 32 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. kilopixel

<!-- field-box id="ec_kilopixel" index="0" -->

```edn [field-box id="ec_kilopixel" role="properties"]
{"id" "ec_kilopixel" "index" 0 "name" "kilopixel" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "kilopixel" "_tombstone" false "frame" #afield/rect [490.0 140.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_kilopixel_code_.kt" "lines" 39 "characters" 1203 "sha256" "30c35225ae42211977ef0b2644032ec35a1725b58c2e36e0a867ca9e3dd53b0d"}]}
```

```kotlin [field-property box="ec_kilopixel" name="code" path="ec_kilopixel_code_.kt"]
import afield.media.image.util.PngEncoder
import afield.simulation.optics.*

// A sensor of 32 × 32 detectors, a kilopixel. Bare, each detector counts all light the same.
// With filters each counts only red, green or blue; filling in guesses the other two from neighbours.
val light =
    SensorCamera(z = -5.0, sensorWidth = 1.2, sensorHeight = 1.2, sensorDistance = 1.0, apertureDiameter = 0.03)
        .render(OpticsScene.testScene(), 32, 32, samples = 32)
var filters = false
var fillIn = false

fun draw() {
    val shown = when {
        !filters ->
            SensorImage(
                32,
                32,
                FloatArray(32 * 32 * 3) {
                    (light.rgb[it / 3 * 3] + light.rgb[it / 3 * 3 + 1] + light.rgb[it / 3 * 3 + 2]) / 3
                },
                light.reference,
            )
        !fillIn -> light.mosaic()
        else -> light.mosaic().demosaic()
    }
    display("sensor", PngEncoder.encode(shown.toArgb(exposure = 1 / light.reference, scale = 12), 384, 384))
}

draw()
controlGroup {
    checkbox("colour filters") {
        filters = it
        draw()
    }
    checkbox("fill in colours") {
        fillIn = it
        draw()
    }
}
```

## 2. slab_ray

<!-- field-box id="ec_slab_ray" index="1" -->

```edn [field-box id="ec_slab_ray" role="properties"]
{"id" "ec_slab_ray" "index" 1 "name" "slab_ray" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "slab_ray" "_tombstone" false "frame" #afield/rect [870.0 220.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_slab_ray_code_.kt" "lines" 68 "characters" 2081 "sha256" "085423aa970e9b3824d5ff4f9592519d0a06f6a5e4c98c62499c57332a680921"}]}
```

```kotlin [field-property box="ec_slab_ray" name="code" path="ec_slab_ray_code_.kt"]
import afield.simulation.optics.*

// One ray through a slab of glass. It bends going in and bends back coming out, so it leaves
// parallel to where it was going, but shifted. The faint line is the path it would have taken.
val glass = 1.5
val unit = 100.0
val top = 100.0
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val guide = vec(1.0, 1.0, 1.0, 0.35)
var slab = 1.0
var angle = 45.0

fun draw() {
    val theta = angle * PI / 180
    val inside = Refraction.snellAngle(theta, 1.0, glass)
    val bottom = top + slab * unit
    val entryX = 200.0
    val exitX = entryX + slab * unit * tan(inside)
    val endY = 360.0
    val start = frameExit(entryX, top, -sin(theta), -cos(theta), 640.0, endY)
    val guideEnd = frameExit(entryX, top, sin(theta), cos(theta), 640.0, endY)
    val parts = [
        fline {
            rect(0, top, 640, slab * unit)
            filled = true
            stroked = false
            color = vec(0.4, 0.9, 1.0, 0.12)
        },
        fline {
            moveTo(entryX, top)
            lineTo(guideEnd[0], guideEnd[1])
            color = guide
            thickness = 1.0
        },
        fline {
            moveTo(start[0], start[1])
            lineTo(entryX, top)
            lineTo(exitX, bottom)
            frameExit(exitX, bottom, sin(theta), cos(theta), 640.0, endY).let { lineTo(it[0], it[1]) }
            color = cyan
            thickness = 2.5
        },
    ]
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, endY),
        interactive = false,
    )
    // How far apart the two parallel paths are, measured square to them.
    val shift = slab * sin(theta - inside) / cos(inside)
    markdown("readout", "slab ${slab.f2} thick: the ray comes out shifted ${shift.f2} sideways")
}

draw()
controlGroup {
    slider("thickness", 0.0, 2.2, step = 0.02, initialValue = 1.0) {
        slab = it
        draw()
    }
    slider("angle", 0.0, 75.0, step = 0.5, initialValue = 45.0) {
        angle = it
        draw()
    }
}
```

## 3. periscope

<!-- field-box id="ec_periscope" index="2" -->

```edn [field-box id="ec_periscope" role="properties"]
{"id" "ec_periscope" "index" 2 "name" "periscope" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "periscope" "_tombstone" false "frame" #afield/rect [1820.0 540.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_periscope_code_.kt" "lines" 41 "characters" 1132 "sha256" "1696a1e640aa1fe13f1672730075b1dd34a60fdb94f0113e284cf759b68ab107"}]}
```

```kotlin [field-property box="ec_periscope" name="code" path="ec_periscope_code_.kt"]
import afield.simulation.optics.*

val triplet = LensPrescription.cookeTriplet(focalLength = 15.0)
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
var index = 1.517

fun draw() {
    val folded = LensPrescription.periscope(triplet, prismSide = 5.0, prismIndex = index, deviationDeg = -90.0)
    val parts = folded.sideView(
        fields = [0.0, 5.0],
        colors = [cyan, orange],
        scale = 13.0,
        left = 60.0,
        axis = 50.0,
        maxFieldDeg = 5.0,
        rays = 11,
    )
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
    val leak = 100 * folded.vignetting(5.0)
    markdown(
        "readout",
        "prism index ${index.f3}: focal length ${folded.paraxialFocalLength().f2} mm (unfolded ${triplet.paraxialFocalLength().f2} mm); ${leak.f0}% of the beam from 5° is lost",
    )
}

draw()
controlGroup {
    slider("prism index", 1.3, 1.8, step = 0.005, initialValue = 1.517) {
        index = it
        draw()
    }
}
```

## 4. pinhole_box

<!-- field-box id="ec_pinhole_box" index="3" -->

```edn [field-box id="ec_pinhole_box" role="properties"]
{"id" "ec_pinhole_box" "index" 3 "name" "pinhole_box" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "pinhole_box" "_tombstone" false "frame" #afield/rect [300.0 220.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_pinhole_box_code_.kt" "lines" 66 "characters" 2589 "sha256" "02b6612376415161c9c481ab347e875c77ba9fd22d91648f63b0a304b63f1256"}]}
```

```kotlin [field-property box="ec_pinhole_box" name="code" path="ec_pinhole_box_code_.kt"]
import afield.simulation.optics.*

// A closed box with a small hole, looking at the test scene. The picture forms on the back wall.
val scene = OpticsScene.testScene()
var hole = 0.04
var distance = 1.0
var fixedExposure = false

// Three points of the scene, each with its ray through the hole to the back wall.
val marked = [Triple(-0.9, 1.4, -0.8), Triple(1.0, 1.2, 1.3), Triple(0.3, 0.0, -2.0)]

fun draw() {
    val pinhole = SensorCamera(z = -5.0, sensorDistance = distance, apertureDiameter = hole)
    val image = pinhole.render(scene, 240, 160, samples = 48)
    // A coarser copy for the back wall of the 3D box, which needs a quad per pixel.
    val wall = pinhole.render(scene, 96, 64, samples = 24)
    // Fixed: right for a hole 0.08 wide at distance 1. Otherwise each picture is scaled to look right.
    val exposure = if (fixedExposure) 1.0 / (PI * 0.04 * 0.04) else 1.0 / image.reference
    // Each ray from 1.8 units in front of the hole, through it, to where it lands.
    val rays = marked.map { (x, y, z) ->
        val landing = pinhole.imageOf(x, y, z)
        val dx = x
        val dy = y - 1.2
        val dz = z + 5.0
        val k = 1.8 / sqrt(dx * dx + dy * dy + dz * dz)
        fline {
            moveTo(dx * k, 1.2 + dy * k, -5.0 + dz * k)
            lineTo(0.0, 1.2, -5.0)
            lineTo(landing[0], landing[1], landing[2])
            color = vec(1.0, 0.6, 0.2, 1.0)
            thickness = 1.5
        }
    }
    /*
    The box, the rays through it and the objects they come from: the view frames the box
    (at its longest, with the sensor 2.5 back) and the two spheres, and lets the floor run
    off the edges.
    */
    three(channel = "box", height = 320, width = 640) {
        mesh(scene.mesh(), wireframe = false)
        mesh(pinhole.sensorMesh(wall, exposure), wireframe = false, unlit = true, cullBackFaces = false)
        lines(pinhole.outline() + rays)
        fitTo(vec(-1.6, 0.0, -7.6), vec(1.6, 2.0, 1.6))
        camera(yaw = 240.0, pitch = 16.0)
        // The scene's bright sky, as in the pictures the camera takes.
        background("#d8dde3")
    }
    // Smoothed: these pixels stand for a picture, not for detectors.
    display("sensor", image.html(exposure, width = 480))
}

draw()
controlGroup {
    slider("hole diameter", 0.005, 0.3, step = 0.005, initialValue = 0.04) {
        hole = it
        draw()
    }
    slider("sensor distance", 0.4, 2.5, step = 0.05, initialValue = 1.0) {
        distance = it
        draw()
    }
    checkbox("fixed exposure") {
        fixedExposure = it
        draw()
    }
}
```

## 5. name_my_shot

<!-- field-box id="ec_name_my_shot" index="4" -->

```edn [field-box id="ec_name_my_shot" role="properties"]
{"id" "ec_name_my_shot" "index" 4 "name" "name_my_shot" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "name_my_shot" "_tombstone" false "frame" #afield/rect [870.0 640.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_name_my_shot_code_.kt" "lines" 59 "characters" 1532 "sha256" "71e9406ad052f129df4708e2583b4a6d267210edb79405215cbf7befd0e2caba"}]}
```

```kotlin [field-property box="ec_name_my_shot" name="code" path="ec_name_my_shot_code_.kt"]
import afield.simulation.optics.*

// Name my shot: move the camera, and nameShot says what the picture is called.
val figure = ShotFigure.standing()
val scene = figure.scene()
var distance = 3.0
var height = 1.6
var lens = 50.0
var roll = 0.0
var orbit = 0.0
var aim = 1.3

fun draw() {
    val a = orbit * PI / 180
    val camera = SensorCamera(
        x = -distance * sin(a),
        y = height,
        z = -distance * cos(a),
        lookY = aim,
        lookZ = 0.0,
        sensorDistance = lens / 24,
        apertureDiameter = 0.005,
        rollDegrees = roll,
    )
    val name = nameShot(camera, figure)?.toString() ?: "no subject in frame"
    display(
        "shot",
        camera.render(scene, 300, 200, samples = 6).html(width = 540) +
            "<p style='font-size:20px;margin:8px 0'>$name</p>",
    )
}

draw()
controlGroup {
    slider("distance (m)", 0.5, 30.0, step = 0.1, initialValue = 3.0) {
        distance = it
        draw()
    }
    slider("camera height (m)", 0.1, 8.0, step = 0.05, initialValue = 1.6) {
        height = it
        draw()
    }
    slider("aim at height (m)", 0.0, 2.0, step = 0.05, initialValue = 1.3) {
        aim = it
        draw()
    }
    slider("lens (mm)", 18.0, 300.0, step = 1.0, initialValue = 50.0) {
        lens = it
        draw()
    }
    slider("roll (°)", -30.0, 30.0, step = 1.0, initialValue = 0.0) {
        roll = it
        draw()
    }
    slider("orbit (°)", -90.0, 90.0, step = 1.0, initialValue = 0.0) {
        orbit = it
        draw()
    }
}
```

## 6. test_scene

<!-- field-box id="ec_test_scene" index="5" -->

```edn [field-box id="ec_test_scene" role="properties"]
{"id" "ec_test_scene" "index" 5 "name" "test_scene" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "test_scene" "_tombstone" false "frame" #afield/rect [680.0 140.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_test_scene_code_.kt" "lines" 7 "characters" 252 "sha256" "fecb4ce1aeb96ee732c838f6ea9fa831d908f58030101cb65e9c2beebce5cbda"}]}
```

```kotlin [field-property box="ec_test_scene" name="code" path="ec_test_scene_code_.kt"]
import afield.simulation.optics.*

// The scene every camera in the talk photographs. Drag to look around it.
three(channel = "scene", height = 400, width = 640) {
    mesh(OpticsScene.testScene().mesh(), wireframe = false)
    background("#d8dde3")
}
```

## 7. asphere_singlet

<!-- field-box id="ec_asphere_singlet" index="6" -->

```edn [field-box id="ec_asphere_singlet" role="properties"]
{"id" "ec_asphere_singlet" "index" 6 "name" "asphere_singlet" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "asphere_singlet" "_tombstone" false "frame" #afield/rect [490.0 540.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_asphere_singlet_code_.kt" "lines" 36 "characters" 1062 "sha256" "8d176cc4337cd242ef2ee9845fe98ceeefba4720031027c9fe2ac7b886575f73"}]}
```

```kotlin [field-property box="ec_asphere_singlet" name="code" path="ec_asphere_singlet_code_.kt"]
import afield.simulation.optics.*

// A 10 mm lens at f/2: spherical front, even-asphere back, sensor at the paraxial focus.
val cyan = vec(0.4, 0.9, 1.0, 1.0)
var a4 = 0.0009

fun draw() {
    val lens = LensPrescription(
        "asphere singlet",
        [
            LensSurface(radius = 7.0, thickness = 3.0, index = 1.545),
            LensSurface(radius = -16.0, thickness = 8.0, index = 1.0, asphere = [a4]),
        ],
        stopSemiDiameter = 2.5,
    ).focused()
    val parts = lens.sideView(fields = [0.0], colors = [cyan], scale = 40.0, left = 100.0, axis = 180.0, rays = 15)
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
    val rms = 1000 * lens.rmsSpotRadius(0.0)
    markdown("readout", "A₄ = ${a4.f5}: the rays meet within ${rms.f1} µm (rms)")
}

draw()
controlGroup {
    slider("A4", -0.0005, 0.002, step = 0.00005, initialValue = 0.0009) {
        a4 = it
        draw()
    }
}
```

## 8. depth_of_field

<!-- field-box id="ec_depth_of_field" index="7" -->

```edn [field-box id="ec_depth_of_field" role="properties"]
{"id" "ec_depth_of_field" "index" 7 "name" "depth_of_field" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "depth_of_field" "_tombstone" false "frame" #afield/rect [680.0 380.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_depth_of_field_code_.kt" "lines" 91 "characters" 2921 "sha256" "3a771f94eea094d24ebd0b264bb59979e484bcd154c693d7b18718383cb8c43f"}]}
```

```kotlin [field-property box="ec_depth_of_field" name="code" path="ec_depth_of_field_code_.kt"]
import afield.simulation.optics.*

// A lens focused at one distance. Points between the near and far limits make blur circles
// smaller than a pixel (here 0.04), so everything in the shaded band looks sharp.
val unit = 60.0
val lensX = 380.0
val axis = 150.0
val pixel = 0.04
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
val guide = vec(1.0, 1.0, 1.0, 0.35)
var aperture = 1.0
var focal = 1.0
var focus = 3.0

fun cone(objectDistance: Double, sensorX: Double, c: Vec4, width: Double) =
    listOf(-1.0, 1.0).map { side ->
        val image = ThinLens.imageDistance(focal, objectDistance)
        val edge = side * aperture / 2 * unit
        fline {
            moveTo(lensX - objectDistance * unit, axis)
            lineTo(lensX, axis + edge)
            // Towards the image point, stopping at the sensor.
            lineTo(sensorX, axis + edge * (1 - (sensorX - lensX) / (image * unit)))
            color = c
            thickness = width
        }
    }

fun draw() {
    val sensor = ThinLens.imageDistance(focal, focus)
    val sensorX = lensX + sensor * unit
    val (near, far) = ThinLens.depthOfField(focal, aperture, focus, pixel).let { it[0] to it[1] }
    val farX = if (far.isInfinite()) 0.0 else max(0.0, lensX - far * unit)
    val parts = mutableListOf(
        fline {
            rect(farX, axis - 70, lensX - near * unit - farX, 140)
            filled = true
            stroked = false
            color = vec(0.4, 0.9, 1.0, 0.12)
        },
        fline {
            moveTo(0, axis)
            lineTo(640, axis)
            color = guide
            thickness = 1.0
        },
        fline {
            moveTo(lensX, axis - aperture / 2 * unit)
            lineTo(lensX, axis + aperture / 2 * unit)
            color = cyan
            thickness = 6.0
        },
        fline {
            moveTo(sensorX, axis - 60)
            lineTo(sensorX, axis + 60)
            color = guide
            thickness = 3.0
        },
    )
    parts += cone(focus, sensorX, cyan, 1.5)
    parts += cone(near, sensorX, orange, 1.0)
    if (!far.isInfinite() && far * unit < lensX) parts += cone(far, sensorX, orange, 1.0)
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 281,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 300.0),
        interactive = false,
    )
    val farText = if (far.isInfinite()) "to infinity" else "to ${far.f2}"
    markdown("readout", "f/${(focal / aperture).f1}, focused at ${focus.f2}: sharp from ${near.f2} $farText")
}

draw()
controlGroup {
    slider("aperture", 0.05, 2.0, step = 0.01, initialValue = 1.0) {
        aperture = it
        draw()
    }
    slider("focal length", 0.6, 1.6, step = 0.01, initialValue = 1.0) {
        focal = it
        draw()
    }
    slider("focus distance", 1.8, 6.0, step = 0.01, initialValue = 3.0) {
        focus = it
        draw()
    }
}
```

## 9. relative_illumination

<!-- field-box id="ec_relative_illumination" index="8" -->

```edn [field-box id="ec_relative_illumination" role="properties"]
{"id" "ec_relative_illumination" "index" 8 "name" "relative_illumination" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "relative_illumination" "_tombstone" false "frame" #afield/rect [1630.0 540.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_relative_illumination_code_.kt" "lines" 71 "characters" 2155 "sha256" "194acef03fdc119343b05350f98d9b7e4f8cd7a37790029e9a5473e63c2c29e0"}]}
```

```kotlin [field-property box="ec_relative_illumination" name="code" path="ec_relative_illumination_code_.kt"]
import afield.simulation.optics.*
import kotlin.math.PI
import kotlin.math.cos

val bare = LensPrescription.cookeTriplet(focalLength = 4.0)
val needed = bare.clearSemiApertures(20.0)
val rimmed = LensPrescription(
    "rimmed triplet",
    bare.surfaces.mapIndexed { i, s -> if (i in [0, 1, 5, 6]) s.copy(semiDiameter = 0.8 * needed[i]) else s },
    bare.stopSemiDiameter,
)
val lenses = [bare, rimmed, LensPrescription.smartphone()]
val colors = [vec(1.0, 0.6, 0.2, 1.0), vec(1.0, 0.6, 0.2, 0.5), vec(0.4, 0.9, 1.0, 1.0)]
val left = 70.0
val right = 610.0
val top = 30.0
val bottom = 330.0
val maxField = 24.0

fun x(field: Double) = left + (right - left) * field / maxField
fun y(brightness: Double) = bottom - (bottom - top) * brightness

val parts = mutableListOf(
    fline {
        moveTo(left, top)
        lineTo(left, bottom)
        lineTo(right, bottom)
        color = vec(1.0, 1.0, 1.0, 0.5)
        thickness = 1.0
    },
)
for (f in [10.0, 20.0]) parts += fline {
    moveTo(x(f), bottom)
    lineTo(x(f), bottom + 6)
    color = vec(1.0, 1.0, 1.0, 0.5)
}
parts += fline {
    for (k in 0..24) {
        val c = cos(k * PI / 180)
        if (k == 0) moveTo(x(0.0), y(1.0)) else lineTo(x(k.toDouble()), y(c * c * c * c))
    }
    color = vec(0.7, 0.7, 0.7, 0.8)
    thickness = 1.0
}
val at20 = mutableListOf<Double>()
for ((n, lens) in lenses.withIndex()) {
    parts += fline {
        for (k in 0..12) {
            val field = 2.0 * k
            val b = lens.relativeIllumination(field, grid = 48)
            if (k == 0) moveTo(x(field), y(b)) else lineTo(x(field), y(b))
        }
        color = colors[n]
        thickness = 2.0
    }
    at20 += lens.relativeIllumination(20.0, grid = 48)
}
showPlane(
    parts,
    channel = "illumination",
    width = 600,
    height = 338,
    padding = 0.0,
    window = Rect(0.0, 0.0, 640.0, 360.0),
    interactive = false,
)
val c20 = cos(20 * PI / 180)
markdown(
    "readout",
    "field angle 0–24° across, brightness 0–1 up. At 20°: cos⁴ ${(100 * c20 * c20 * c20 * c20).f0}%, bare triplet ${(100 * at20[0]).f0}%, rimmed ${(100 * at20[1]).f0}%, phone lens ${(100 * at20[2]).f0}%",
)
```

## 10. deck

<!-- field-box id="ec_deck" index="9" -->

```edn [field-box id="ec_deck" role="properties"]
{"id" "ec_deck" "index" 9 "name" "deck" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "deck" "_tombstone" false "frame" #afield/rect [60.0 140.0 150.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_deck_code_.kt" "lines" 575 "characters" 24694 "sha256" "acf2ed2b77b8aeb8ca2e6e3adaea578eb4df3aa7df6ed8a3db56d2e4a4497113"}]}
```

```kotlin [field-property box="ec_deck" name="code" path="ec_deck_code_.kt"]
import kotlinx.html.*

// Cameras and lenses, in seven sections. Each figure is a box of the same name to the right.
presentation(title = "Cameras and lenses") {
    section("Recording light") {
        step("Cameras and lenses", id = "opening") {
            audience {
                +"""
                # Cameras and lenses

                A photograph is a count of light. This talk builds a camera up from that
                count: a grid of detectors, a box with a hole in it, then glass, shaped and
                stacked until the picture is sharp, bright and in focus where we choose.

                Every picture you will see is computed live, ray by ray.""".md
                p(classes = "muted") {
                    +"After “Cameras and Lenses” by Bartosz Ciechanowski, ciechanow.ski/cameras-and-lenses. Words and figures made in Field."
                }
            }
            markdownNote("The question to hold: what does each part of a camera do to the light? [[next]]")
        }
        step("Counting light", id = "photons") {
            audience {
                figureBeside("photon_grid") {
                    +"""
                    ## Counting light

                    Each detector counts the light that reaches it while the shutter is
                    open. Too little and the count is grain; too much and it fills to
                    white.""".md
                }
            }
            control("photon_grid", "collection time", 0.05)
            cue("Too short") { control("photon_grid", "collection time", 0.003, glideMs = 1500) }
            cue("Too long") { control("photon_grid", "collection time", 0.4, glideMs = 2000) }
            markdownNote(
                "Next shortens the exposure until the grain shows, then lengthens it until the sky burns out. [[back]] [[next]]",
            )
        }
        step("Colour from filters", id = "colour") {
            audience {
                figureBeside("kilopixel") {
                    +"""
                    ## Colour from filters

                    A filter over each detector lets it count only red, green or blue. The
                    two colours a pixel missed are guessed from its neighbours.""".md
                }
            }
            control("kilopixel", "colour filters", false)
            control("kilopixel", "fill in colours", false)
            cue("Filters") { control("kilopixel", "colour filters", true) }
            cue("Fill in") { control("kilopixel", "fill in colours", true) }
            markdownNote(
                "Next puts the filters on (a mosaic), then fills in the missing colours. [[back]] [[next]]",
            )
        }
        step("A scene to photograph", id = "scene") {
            audience {
                figureBeside("test_scene") {
                    +"""
                    ## A scene to photograph

                    Every camera in this talk looks at this. Drag to look around it.""".md
                }
            }
            markdownNote("Invite someone to drag the scene round. [[back]] [[next]]")
        }
        step("A bare sensor", id = "bare-sensor") {
            audience {
                figureBeside("bare_sensor") {
                    +"""
                    ## A bare sensor sees nothing

                    Every detector gets light from every point of the scene, so every
                    count is the same blend.""".md
                }
            }
            markdownNote(
                "The lines run from one point on each ball to every detector. Drag to look. [[back]] [[next]]",
            )
        }
        step("A box with a hole", id = "pinhole") {
            audience {
                figureBeside("pinhole_box") {
                    +"""
                    ## A box with a hole

                    Through a small hole each detector sees one patch of the scene. A
                    picture forms on the back wall, upside down.""".md
                }
            }
            control("pinhole_box", "hole diameter", 0.04)
            control("pinhole_box", "sensor distance", 1.0)
            control("pinhole_box", "fixed exposure", false)
            markdownNote(
                "Top: the box and the picture on its back wall. Bottom: that picture turned upright. [[back]] [[next]]",
            )
        }
        step("How much it sees", id = "field-of-view") {
            audience {
                figureBeside("field_of_view") {
                    +"""
                    ## How much it sees

                    Rays cross at the hole. A sensor further back takes a narrower view,
                    drawn larger.""".md
                }
            }
            control("field_of_view", "sensor distance", 1.0)
            cue("Further back") { control("field_of_view", "sensor distance", 2.2, glideMs = 2000) }
            markdownNote("Next moves the sensor back: the view narrows and the image grows. [[back]] [[next]]")
        }
        step("Darker at the edges", id = "falloff") {
            audience {
                figureBeside("off_axis") {
                    +"""
                    ## Darker at the edges

                    From the edge of the sensor the hole is further away and seen at a
                    slant: the light falls as cos⁴ of the angle.""".md
                }
            }
            control("off_axis", "sensor distance", 0.8)
            cue("Closer") { control("off_axis", "sensor distance", 0.35, glideMs = 1500) }
            markdownNote(
                "Next brings the sensor close to the hole, so the edges look out at steeper angles. [[back]] [[next]]",
            )
        }
        step("Sharp or bright", id = "hole-size") {
            audience {
                figureBeside("pinhole_box") {
                    +"""
                    ## Sharp or bright, not both

                    Each point lights a patch the size of the hole. A smaller hole is
                    sharper, and darker.""".md
                }
            }
            control("pinhole_box", "hole diameter", 0.12)
            control("pinhole_box", "sensor distance", 1.0)
            control("pinhole_box", "fixed exposure", true)
            cue("A smaller hole") { control("pinhole_box", "hole diameter", 0.015, glideMs = 2000) }
            markdownNote(
                "Exposure is now fixed. Next shrinks the hole: sharper, and much darker. [[back]] [[next]]",
            )
        }
    }
    section("Glass") {
        step("Glass moves things", id = "glass") {
            audience {
                figureBeside("slab_ray") {
                    +"""
                    ## Glass moves what you see

                    A ray bends going into glass and bends back coming out: it leaves
                    parallel, but shifted.""".md
                }
            }
            control("slab_ray", "thickness", 1.0)
            control("slab_ray", "angle", 45.0)
            cue("Thicker") { control("slab_ray", "thickness", 2.0, glideMs = 1500) }
            markdownNote("Next doubles the thickness, and the shift doubles. [[back]] [[next]]")
        }
    }
    section("Waves") {
        step("Light is a wave", id = "wave") {
            audience {
                figureBeside("into_glass") {
                    +"""
                    ## Light is a wave

                    In glass the wave travels more slowly, so its crests crowd together.""".md
                }
            }
            control("into_glass", "playing", true)
            control("into_glass", "angle", 0.0)
            control("into_glass", "glass index", 1.5)
            markdownNote("The orange line is the way the wave travels. [[back]] [[next]]")
        }
        step("Why it turns", id = "turning") {
            audience {
                figureBeside("into_glass") {
                    +"""
                    ## Why it turns

                    Arriving at a slant, each crest slows on one side first, and the wave
                    turns.""".md
                }
            }
            control("into_glass", "playing", true)
            control("into_glass", "angle", 0.0)
            control("into_glass", "glass index", 1.5)
            cue("At a slant") { control("into_glass", "angle", 40.0, glideMs = 2000) }
            markdownNote("Next tilts the wave so it meets the glass at 40°. [[back]] [[next]]")
        }
        step("Snell's law", id = "snell") {
            audience {
                figureBeside("snell") {
                    +"""
                    ## How far it turns

                    Snell's law: n₁ sin θ₁ = n₂ sin θ₂. Some light always reflects, more
                    of it at grazing angles.""".md
                }
            }
            control("snell", "angle", 30.0)
            control("snell", "from inside the glass", false)
            cue("More grazing") { control("snell", "angle", 82.0, glideMs = 2000) }
            markdownNote("Next swings the ray towards grazing: watch the reflection thicken. [[back]] [[next]]")
        }
        step("Trapped light", id = "total-reflection") {
            audience {
                figureBeside("snell") {
                    +"""
                    ## Trapped light

                    Leaving glass past about 42°, the light has no angle to take in air,
                    and all of it reflects.""".md
                }
            }
            control("snell", "angle", 30.0)
            control("snell", "from inside the glass", true)
            cue("Past the critical angle") { control("snell", "angle", 50.0, glideMs = 2000) }
            markdownNote("Now the light starts inside the glass. Next tilts it past 42°. [[back]] [[next]]")
        }
    }
    section("Lenses") {
        step("Tilted faces", id = "wedge") {
            audience {
                figureBeside("prism_segments") {
                    +"""
                    ## Tilted faces steer light

                    A tilted face turns a ray. Steeper tilts further out, and the rays can
                    be made to meet.""".md
                }
            }
            control("prism_segments", "segments", 1.0)
            cue("More segments") { control("prism_segments", "segments", 24.0, glideMs = 2500) }
            markdownNote(
                "One segment each side is two prisms. Next adds segments until the face is nearly a curve. [[back]] [[next]]",
            )
        }
        step("A thin lens", id = "thin-lens") {
            audience {
                figureBeside("thin_lens") {
                    +"""
                    ## A lens brings rays together

                    A smooth curve is the limit of the steps. A point at o comes to focus
                    at i, where 1/o + 1/i = 1/f.""".md
                }
            }
            control("thin_lens", "source distance", 5.0)
            control("thin_lens", "focal length", 2.0)
            cue("Closer") { control("thin_lens", "source distance", 2.6, glideMs = 2000) }
            cue("Inside the focal length") { control("thin_lens", "source distance", 1.5, glideMs = 1500) }
            markdownNote(
                "Next brings the source closer: the image moves away. Then inside f, where no image forms. [[back]] [[next]]",
            )
        }
        step("A camera with a lens", id = "lens-camera") {
            audience {
                figureBeside("lens_camera") {
                    +"""
                    ## A camera with a lens

                    A lens bends every ray from a point to one place on the sensor: a wide
                    hole, and still sharp.""".md
                }
            }
            control("lens_camera", "focus distance", 4.0)
            control("lens_camera", "aperture", 0.5)
            control("lens_camera", "focal length", 1.0)
            markdownNote("A wide opening, f/2, and still sharp where it is focused. [[back]] [[next]]")
        }
        step("Out of focus", id = "focus") {
            audience {
                figureBeside("lens_camera") {
                    +"""
                    ## Out of focus

                    Nearer or further, a point meets in front of the sensor or behind it,
                    and lands as a disc.""".md
                }
            }
            control("lens_camera", "focus distance", 4.0)
            control("lens_camera", "aperture", 0.5)
            control("lens_camera", "focal length", 1.0)
            cue("Focus further") { control("lens_camera", "focus distance", 9.0, glideMs = 2000) }
            markdownNote("Next refocuses from the red ball to the far end of the floor. [[back]] [[next]]")
        }
        step("The shape of blur", id = "aperture") {
            audience {
                figureBeside("bokeh") {
                    +"""
                    ## The shape of blur

                    An out-of-focus light is a picture of the opening. Iris blades make it
                    a polygon.""".md
                }
            }
            control("bokeh", "aperture", 0.5)
            control("bokeh", "blades", 0.0)
            cue("Six blades") { control("bokeh", "blades", 6.0) }
            cue("Narrower") { control("bokeh", "aperture", 0.2, glideMs = 1500) }
            markdownNote("Next swaps the round opening for six blades, then closes them down. [[back]] [[next]]")
        }
        step("How deep is sharp", id = "depth-of-field") {
            audience {
                figureBeside("depth_of_field") {
                    +"""
                    ## How deep is sharp

                    Blur smaller than a pixel looks sharp. A smaller opening widens that
                    band, and costs light.""".md
                }
            }
            control("depth_of_field", "aperture", 1.0)
            control("depth_of_field", "focal length", 1.0)
            control("depth_of_field", "focus distance", 3.0)
            cue("Stop down") { control("depth_of_field", "aperture", 0.25, glideMs = 2000) }
            markdownNote(
                "The shaded band is what looks sharp. Next narrows the opening and the band widens. [[back]] [[next]]",
            )
        }
        step("f-numbers", id = "f-number") {
            audience {
                figureBeside("f_stops") {
                    +"""
                    ## f-numbers

                    Focal length over opening. Each stop is √2 narrower and lets in half
                    the light.""".md
                }
            }
            control("f_stops", "stop", 0.0)
            cue("Stop by stop") { control("f_stops", "stop", 7.0, glideMs = 3000) }
            markdownNote("Next walks from f/1.4 to f/16, halving the light each step. [[back]] [[next]]")
        }
    }
    section("Aberrations") {
        step("Spheres miss", id = "spherical") {
            audience {
                figureBeside("spherical_aberration") {
                    +"""
                    ## Spherical lenses miss

                    A spherical face bends rim rays too much: no one place is sharp for
                    all of them.""".md
                }
            }
            control("spherical_aberration", "lens radius", 20.0)
            cue("The whole lens") { control("spherical_aberration", "lens radius", 85.0, glideMs = 2000) }
            markdownNote(
                "Near the middle the rays meet at one point. Next uses the lens out to its rim. [[back]] [[next]]",
            )
        }
        step("Colours split", id = "chromatic") {
            audience {
                figureBeside("dispersion") {
                    +"""
                    ## Colours split

                    Glass bends blue more than red, so each colour has its own focus.""".md
                }
            }
            control("dispersion", "dispersion", 1.0)
            control("dispersion", "angle", 50.0)
            cue("More dispersion") { control("dispersion", "dispersion", 4.0, glideMs = 2000) }
            markdownNote("1 is ordinary crown glass. Next exaggerates the spread four times. [[back]] [[next]]")
        }
    }
    section("Thick lenses") {
        step("Surface by surface", id = "triplet") {
            audience {
                figureBeside("triplet_trace") {
                    +"""
                    ## Surface by surface

                    A real lens is several glasses. Trace each ray to every face and turn it
                    there by Snell's law: this is a Cooke triplet.""".md
                }
            }
            control("triplet_trace", "field angle", 15.0)
            cue("Wider") { control("triplet_trace", "field angle", 25.0, glideMs = 2000) }
            markdownNote("Next tilts the orange star out past the 20° this lens was made for. [[back]] [[next]]")
        }
        step("Aspheres", id = "asphere") {
            audience {
                figureBeside("asphere_singlet") {
                    +"""
                    ## Aspheres

                    A sphere plus a little A₄ρ⁴. One coefficient, and the rim rays meet the
                    middle ones.""".md
                }
            }
            control("asphere_singlet", "A4", 0.0)
            cue("Add A₄") { control("asphere_singlet", "A4", 0.0009, glideMs = 2000) }
            markdownNote("A₄ = 0 is a plain sphere. Next bends its rim until the rays meet. [[back]] [[next]]")
        }
        step("A smartphone lens", id = "smartphone") {
            audience {
                figureBeside("smartphone_lens") {
                    +"""
                    ## A smartphone lens

                    Six plastic elements from an Apple patent, every face an asphere. The
                    rims turn over to steer the steep rays back onto the sensor.""".md
                }
            }
            markdownNote("4 mm focal length, f/1.8, 5 mm from front to sensor. [[back]] [[next]]")
        }
        step("Spot diagrams", id = "spots") {
            audience {
                figureBeside("smartphone_spots") {
                    +"""
                    ## Spot diagrams

                    Where the rays from one star land, 20 µm across. Take the aspheres
                    away and they smear.""".md
                }
            }
            control("smartphone_spots", "asphere strength", 1.0)
            cue("No aspheres") { control("smartphone_spots", "asphere strength", 0.0, glideMs = 2500) }
            markdownNote(
                "Strength 1 is the patent's design. Next fades every asphere term to zero. [[back]] [[next]]",
            )
        }
        step("Three elements against six", id = "triplet-vs-phone") {
            audience {
                figureBeside("triplet_vs_phone_spots") {
                    +"""
                    ## Three elements against six

                    The triplet is sharp in the middle of its field. Out at the phone's
                    corners its rays no longer meet.""".md
                }
            }
            markdownNote("Top: the triplet at f/4. Bottom: the phone lens at f/1.8. [[back]] [[next]]")
        }
        step("A flat field", id = "flat-field") {
            audience {
                figureBeside("field_curvature") {
                    +"""
                    ## A flat field

                    Spheres focus a flat scene onto a bowl. The phone lens's aspheres bend
                    each focus back onto the flat sensor.""".md
                }
            }
            markdownNote(
                "How far off the sensor each angle focuses: orange the triplet, cyan the phone. [[back]] [[next]]",
            )
        }
        step("Rims", id = "rims") {
            audience {
                figureBeside("lens_rims") {
                    +"""
                    ## Rims

                    A real element has an edge. A ray that meets a face beyond its rim is
                    stopped there, and from the corner of the picture the front and back
                    rims cut the beam: vignetting.""".md
                }
            }
            markdownNote(
                "Rim ticks on the triplet's outer elements; from 20° the fan loses its edges to them. [[back]] [[next]]",
            )
        }
        step("Relative illumination", id = "relative-illumination") {
            audience {
                figureBeside("relative_illumination") {
                    +"""
                    ## Relative illumination

                    The corners are darker twice over: the rims cut the beam, and what is
                    left comes in tilted. Traced ray by ray, against cos⁴θ.""".md
                }
            }
            markdownNote(
                "Brightness against field angle: orange the triplet, faint orange with rims, cyan the phone, grey cos⁴θ. [[back]] [[next]]",
            )
        }
        step("Folded light", id = "folded-light") {
            audience {
                figureBeside("periscope") {
                    +"""
                    ## Folded light

                    A phone is thinner than a telephoto lens is long, so a prism turns the
                    light into a lens lying along it. Lower the prism's index and the
                    steepest rays leak out.""".md
                }
            }
            markdownNote(
                "The periscope: a right-angled prism in front of the triplet. Rays that leak through the long face end in red. [[back]] [[next]]",
            )
        }
    }
    section("Film language") {
        step("The dolly zoom", id = "dolly-zoom") {
            audience {
                figureBeside("dolly_zoom") {
                    +"""
                    ## The dolly zoom

                    Walk back and zoom in together: the actor holds still while the
                    world behind them stretches away.""".md
                }
            }
            control("dolly_zoom", "camera distance", 3.0)
            markdownNote(
                "Drag the camera distance slider: the figure holds its size while the pillars close in. [[back]] [[next]]",
            )
        }
        step("Shot sizes", id = "shot-sizes") {
            audience {
                figureBeside("shot_sizes") {
                    +"""
                    ## Shot sizes

                    A shot is named by where the bottom of the frame cuts the body.""".md
                }
            }
            markdownNote("Each caption is nameShot's own answer for the picture above it. [[back]] [[next]]")
        }
        step("Camera angles", id = "camera-angles") {
            audience {
                figureBeside("camera_angles") {
                    +"""
                    ## Camera angles

                    Where the camera stands against the subject's eyes: level, above,
                    below, and tilted.""".md
                }
            }
            markdownNote("Eye level, high, bird's eye, low, worm's eye, Dutch. [[back]] [[next]]")
        }
        step("Name my shot", id = "name-my-shot") {
            audience {
                figureBeside("name_my_shot") {
                    +"""
                    ## Name my shot

                    Move the camera; the name follows.""".md
                }
            }
            markdownNote("Invite someone to find a low-angle close-up. [[back]] [[next]]")
        }
    }
    section("Further reading") {
        step("Further reading", id = "further-reading") {
            audience {
                +"""
                # Further reading

                - Eugene Hecht, [*Optics*](https://archive.org/details/optics0000hech_e5d5): refraction,
                  lenses and aberrations, worked properly.
                - Richard Feynman, [*QED: The Strange Theory of Light and Matter*](https://archive.org/details/qedstrangetheory0000feyn_x8n8):
                  why light seems to take the quickest path.
                - Matt Pharr, Wenzel Jakob and Greg Humphreys, *Physically Based Rendering*,
                  [the chapter on cameras](https://pbr-book.org/4ed/Cameras_and_Film), free online:
                  pinholes, thin lenses and real lens systems in code.
                - Rudolf Kingslake, [*A History of the Photographic Lens*](https://archive.org/details/historyofphotogr0000king).""".md
                p(classes = "muted") {
                    +"After “Cameras and Lenses” by Bartosz Ciechanowski, https://ciechanow.ski/cameras-and-lenses/. Words and figures made in Field."
                }
            }
            markdownNote("The end. [[back]] [[finish]]")
        }
    }
}.arrangeBoxes().present()
```

## 11. lens_rims

<!-- field-box id="ec_lens_rims" index="10" -->

```edn [field-box id="ec_lens_rims" role="properties"]
{"id" "ec_lens_rims" "index" 10 "name" "lens_rims" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "lens_rims" "_tombstone" false "frame" #afield/rect [1440.0 540.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_lens_rims_code_.kt" "lines" 48 "characters" 1352 "sha256" "117173b379358a43465fcc31242b458488caf9077384e31e4101b447a77eb769"}]}
```

```kotlin [field-property box="ec_lens_rims" name="code" path="ec_lens_rims_code_.kt"]
import afield.simulation.optics.*

val bare = LensPrescription.cookeTriplet(focalLength = 4.0)
// How high a ray from 20° meets each surface when nothing stops it.
val needed = bare.clearSemiApertures(20.0)
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
var rim = 0.8

fun draw() {
    // The front element (surfaces 0, 1) and the back one (5, 6) get rims.
    val lens = LensPrescription(
        "rimmed triplet",
        bare.surfaces.mapIndexed { i, s -> if (i in [0, 1, 5, 6]) s.copy(semiDiameter = rim * needed[i]) else s },
        bare.stopSemiDiameter,
    )
    val parts = lens.sideView(
        fields = [0.0, 20.0],
        colors = [cyan, orange],
        scale = 90.0,
        left = 90.0,
        axis = 180.0,
        maxFieldDeg = 20.0,
        rays = 13,
    )
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
    val lost = 100 * lens.vignetting(20.0)
    markdown(
        "readout",
        "rims at ${(100 * rim).f0}% of the clear height: the rims stop ${lost.f0}% of the beam from 20°, none from straight ahead",
    )
}

draw()
controlGroup {
    slider("rim", 0.5, 1.05, step = 0.01, initialValue = 0.8) {
        rim = it
        draw()
    }
}
```

## 12. dolly_zoom

<!-- field-box id="ec_dolly_zoom" index="11" -->

```edn [field-box id="ec_dolly_zoom" role="properties"]
{"id" "ec_dolly_zoom" "index" 11 "name" "dolly_zoom" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "dolly_zoom" "_tombstone" false "frame" #afield/rect [300.0 640.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_dolly_zoom_code_.kt" "lines" 50 "characters" 1684 "sha256" "bf3ce92abd53d5c64b08fb10e090a5e7c1ff4cf529ee505b21d615b7761036be"}]}
```

```kotlin [field-property box="ec_dolly_zoom" name="code" path="ec_dolly_zoom_code_.kt"]
import afield.simulation.optics.*

// A figure between two rows of pillars that run away from the camera.
val figure = ShotFigure.standing()
val pillars =
    [2.0, 5.0, 8.0, 11.0].flatMap { z ->
        [-1.4, 1.4].flatMap { x -> (0 until 8).map { k -> OpticsSphere(x, 0.25 + 0.3 * k, z, 0.25, 0.85, 0.7, 0.45) } }
    }
val scene = figure.scene(pillars)
val chest = 1.3

// The coupling: the lens grows with the distance, so the figure stays the same size in the frame.
val lensPerMetre = 0.55
fun camera(distance: Double) = SensorCamera(
    y = chest,
    z = -distance,
    lookY = chest,
    lookZ = 0.0,
    sensorDistance = lensPerMetre * distance,
    apertureDiameter = 0.005,
)

fun label(c: SensorCamera, distance: Double) =
    "%.1f m, %.0f mm: %s".format(distance, c.equivalentFocalLength, nameShot(c, figure)?.size?.label)

fun draw(distance: Double) {
    val c = camera(distance)
    display(
        "dolly zoom",
        c.render(scene, 330, 220, samples = 6).html(width = 480) +
            "<p style='font-size:14px;margin:6px 0'>" +
            label(c, distance) +
            "</p>",
    )
}

draw(3.0)
slider("camera distance", 1.5, 14.0, step = 0.25, initialValue = 3.0) { draw(it) }

// Four stops along the move, side by side.
val stops =
    [1.5, 3.0, 6.0, 12.0].joinToString("") { d ->
        val c = camera(d)
        "<figure style='margin:0'>" +
            c.render(scene, 180, 120, samples = 6).html(width = 256) +
            "<figcaption style='font-size:12px'>" +
            label(c, d) +
            "</figcaption></figure>"
    }
display("four stops", "<div style='display:grid;grid-template-columns:repeat(2,256px);gap:8px'>$stops</div>")
```

## 13. snell

<!-- field-box id="ec_snell" index="12" -->

```edn [field-box id="ec_snell" role="properties"]
{"id" "ec_snell" "index" 12 "name" "snell" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "snell" "_tombstone" false "frame" #afield/rect [490.0 300.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_snell_code_.kt" "lines" 70 "characters" 2200 "sha256" "5c306826af6856d6ea5bdafd82458541eeb9cb2c87e823436bf702871e018f2d"}]}
```

```kotlin [field-property box="ec_snell" name="code" path="ec_snell_code_.kt"]
import afield.simulation.optics.*

// A ray meets glass (index 1.5). Part of it turns as it crosses, part reflects;
// the line widths show how the light divides.
val glass = 1.5
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
var angle = 40.0
var inside = false

fun ray(x1: Double, y1: Double, share: Double, c: Vec4) = fline {
    moveTo(320.0, 180.0)
    lineTo(x1, y1)
    color = vec(c.x, c.y, c.z, 0.25 + 0.75 * share)
    thickness = 0.8 + 5.0 * share
}

fun draw() {
    val theta = angle * PI / 180
    val (n1, n2) = if (inside) glass to 1.0 else 1.0 to glass
    val side = if (inside) 1.0 else -1.0 // the incoming ray's side of the surface: -1 above, +1 below
    val turned = Refraction.snellAngle(theta, n1, n2)
    val reflected = Refraction.reflectance(theta, n1, n2)
    val parts = mutableListOf(
        fline {
            rect(0, 180, 640, 180)
            filled = true
            stroked = false
            color = vec(0.4, 0.9, 1.0, 0.12)
        },
        fline {
            moveTo(320, 10)
            lineTo(320, 350)
            color = vec(1.0, 1.0, 1.0, 0.35)
            thickness = 1.0
        },
        fline {
            moveTo(320 - 200 * sin(theta), 180 + side * 200 * cos(theta))
            lineTo(320, 180)
            color = cyan
            thickness = 5.8
        },
        ray(320 + 200 * sin(theta), 180 + side * 200 * cos(theta), reflected, orange),
    )
    if (!turned.isNaN()) parts += ray(320 + 200 * sin(turned), 180 - side * 200 * cos(turned), 1 - reflected, cyan)
    showPlane(
        parts,
        channel = "rays",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
    val crossing =
        if (turned.isNaN()) "none crosses: total internal reflection" else "crosses at ${(turned * 180 / PI).f1}°"
    markdown("readout", "arrives at ${angle.f1}°, ${(100 * reflected).f0}% reflects, $crossing")
}

draw()
controlGroup {
    slider("angle", 0.0, 89.0, step = 0.5, initialValue = 40.0) {
        angle = it
        draw()
    }
    checkbox("from inside the glass") {
        inside = it
        draw()
    }
}
```

## 14. spherical_aberration

<!-- field-box id="ec_spherical_aberration" index="13" -->

```edn [field-box id="ec_spherical_aberration" role="properties"]
{"id" "ec_spherical_aberration" "index" 13 "name" "spherical_aberration" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "spherical_aberration" "_tombstone" false "frame" #afield/rect [300.0 460.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_spherical_aberration_code_.kt" "lines" 76 "characters" 2228 "sha256" "7fde7580f4fee08b1b93d14f4623fc52f067b8b7cf92bf45ca4e555fcbe64288"}]}
```

```kotlin [field-property box="ec_spherical_aberration" name="code" path="ec_spherical_aberration_code_.kt"]
import afield.simulation.optics.*

// Parallel rays through a lens with a spherical back face, traced exactly with Snell's law.
// Rays near the rim (orange) cross the axis before those near the middle (cyan).
val glass = 1.5
val axis = 180.0
val flatX = 140.0
val radius = 130.0
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val guide = vec(1.0, 1.0, 1.0, 0.35)
var opening = 40.0

fun draw() {
    val sag = radius - sqrt(radius * radius - 90.0 * 90.0)
    val centreX = flatX + sag + 6 - radius // centre of the spherical face
    val edge = opening + 6
    val outline = fline {
        moveTo(flatX, axis - edge)
        for (k in 0..60) {
            val h = -edge + 2 * edge * k / 60
            lineTo(centreX + sqrt(radius * radius - h * h), axis + h)
        }
        lineTo(flatX, axis + edge)
        close()
        filled = true
        color = vec(0.4, 0.9, 1.0, 0.18)
    }
    val paraxial = centreX + radius + radius / (glass - 1)
    val parts = mutableListOf(
        outline,
        fline {
            moveTo(0, axis)
            lineTo(640, axis)
            color = guide
            thickness = 1.0
        },
        fline {
            moveTo(paraxial, axis - 8)
            lineTo(paraxial, axis + 8)
            color = guide
            thickness = 2.0
        },
    )
    for (k in -8..8) {
        if (k == 0) continue
        val h = opening * k / 8
        val x = centreX + sqrt(radius * radius - h * h)
        val out = Refraction.refract(1.0, 0.0, (x - centreX) / radius, h / radius, glass, 1.0) ?: continue
        val t = abs(h) / 85.0
        val end = frameExit(x, axis + h, out[0], out[1], 640.0, 360.0)
        parts += fline {
            moveTo(0.0, axis + h)
            lineTo(x, axis + h)
            lineTo(end[0], end[1])
            color = vec(0.4 + 0.6 * t, 0.9 - 0.3 * t, 1.0 - 0.8 * t, 1.0)
            thickness = 1.3
        }
    }
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
}

draw()
controlGroup {
    slider("lens radius", 5.0, 85.0, step = 1.0, initialValue = 40.0) {
        opening = it
        draw()
    }
}
```

## 15. smartphone_lens

<!-- field-box id="ec_smartphone_lens" index="14" -->

```edn [field-box id="ec_smartphone_lens" role="properties"]
{"id" "ec_smartphone_lens" "index" 14 "name" "smartphone_lens" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "smartphone_lens" "_tombstone" false "frame" #afield/rect [680.0 540.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_smartphone_lens_code_.kt" "lines" 21 "characters" 680 "sha256" "4fdc5fe20a17a6e3822c011244b72522648d15e3fecedec651cc3f44d7fa5f6c"}]}
```

```kotlin [field-property box="ec_smartphone_lens" name="code" path="ec_smartphone_lens_code_.kt"]
import afield.simulation.optics.*

// US 2017/0299845 A1, lens system 110 (Tables 1, 2A-2C).
val phone = LensPrescription.smartphone()
val fans = [0.0, 15.0, 28.0]
val colors = [vec(0.4, 0.9, 1.0, 1.0), vec(0.6, 1.0, 0.5, 1.0), vec(1.0, 0.6, 0.2, 1.0)]

val parts = phone.sideView(fans, colors, scale = 75.0, left = 90.0, axis = 180.0, maxFieldDeg = 38.0, rays = 9)
showPlane(
    parts,
    channel = "side",
    width = 600,
    height = 338,
    padding = 0.0,
    window = Rect(0.0, 0.0, 640.0, 360.0),
    interactive = false,
)
markdown(
    "readout",
    "paraxial focal length ${phone.paraxialFocalLength().f3} mm (the patent: 4 mm), lens ${phone.sensorZ.f2} mm long",
)
```

## 16. f_stops

<!-- field-box id="ec_f_stops" index="15" -->

### Narrative

From `code`

The opening at each full f-stop for one lens, drawn to scale. Each is √2 narrower than the
last, so it has half the area and lets in half the light.

```edn [field-box id="ec_f_stops" role="properties"]
{"id" "ec_f_stops" "index" 15 "name" "f_stops" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "f_stops" "_tombstone" false "frame" #afield/rect [870.0 380.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_f_stops_code_.kt" "lines" 46 "characters" 1490 "sha256" "5335f8d7f9b4eb97400a133a440f8472a88381950df9d5c901125a78f46fd9bb"}]}
```

```kotlin [field-property box="ec_f_stops" name="code" path="ec_f_stops_code_.kt"]
// The opening at each full f-stop for one lens, drawn to scale. Each is √2 narrower than the
// last, so it has half the area and lets in half the light.
val stops = ["1.4", "2", "2.8", "4", "5.6", "8", "11", "16"]
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
var chosen = 2

fun draw() {
    val parts =
        stops.indices.map { k ->
            val r = 38.0 / sqrt(2.0).pow(k)
            fline {
                for (s in 0..48) {
                    val t = 2 * PI * s / 48
                    if (s == 0) moveTo(40 + 80 * k + r, 60 + 0.0) else lineTo(40 + 80 * k + r * cos(t), 60 + r * sin(t))
                }
                filled = true
                color = if (k == chosen) orange else cyan
            }
        }
    showPlane(
        parts,
        channel = "openings",
        width = 600,
        height = 112,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 120.0),
        interactive = false,
    )
    val labels = stops.mapIndexed { k, s ->
        "<span style='display:inline-block;width:75px;text-align:center;${if (k == chosen) "color:#ff9933" else ""}'>f/$s</span>"
    }
    val share = "1/${1 shl chosen}"
    markdown(
        "readout",
        "<div style='width:600px'>${labels.joinToString("")}</div>\n\nf/${stops[chosen]} lets in $share of the light of f/1.4",
    )
}

draw()
controlGroup {
    slider("stop", 0.0, 7.0, step = 1.0, initialValue = 2.0) {
        chosen = it.toInt()
        draw()
    }
}
```

## 17. bokeh

<!-- field-box id="ec_bokeh" index="16" -->

```edn [field-box id="ec_bokeh" role="properties"]
{"id" "ec_bokeh" "index" 16 "name" "bokeh" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "bokeh" "_tombstone" false "frame" #afield/rect [490.0 380.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_bokeh_code_.kt" "lines" 53 "characters" 1474 "sha256" "e35315be4d0b5475447c8cb4fbf1e53757707c47c036e3b62b7758fe7c0efa58"}]}
```

```kotlin [field-property box="ec_bokeh" name="code" path="ec_bokeh_code_.kt"]
import afield.simulation.optics.*

// Small lights far behind the point the lens is focused on. Each one spreads into a copy of the
// opening: a disc for a round one, a polygon for an iris of blades.
val lights = OpticsScene(
    12 { k ->
        val hue = Refraction.wavelengthColor(450.0 + 20.0 * k)
        OpticsSphere(
            -3.6 + 0.65 * k,
            0.6 + 1.5 * sin(k * 2.4),
            7.0 + 1.5 * cos(k * 1.7),
            0.12,
            hue[0],
            hue[1],
            hue[2],
            emission = 12.0,
        )
    },
    floorY = null,
    sky = doubleArrayOf(0.0, 0.0, 0.0),
    sun = 0.0,
)
var aperture = 0.5
var blades = 0

fun draw() {
    val camera = SensorCamera(
        y = 0.6,
        z = -2.0,
        lookY = 0.6,
        lookZ = 6.0,
        sensorDistance = ThinLens.imageDistance(1.0, 3.0),
        apertureDiameter = aperture,
        focalLength = 1.0,
        blades = blades,
        bladeRotation = 0.3,
    )
    val image = camera.render(lights, 150, 100, samples = 400)
    // Low resolution keeps 400 rays a pixel quick; smoothed, the discs read as discs.
    display("sensor", image.html(exposure = 1.0 / camera.reference, width = 600))
}

draw()
controlGroup {
    slider("aperture", 0.05, 0.8, step = 0.01, initialValue = 0.5) {
        aperture = it
        draw()
    }
    slider("blades", 0.0, 9.0, step = 1.0, initialValue = 0.0) {
        blades = if (it < 3) 0 else it.toInt()
        draw()
    }
}
```

## 18. thin_lens

<!-- field-box id="ec_thin_lens" index="17" -->

```edn [field-box id="ec_thin_lens" role="properties"]
{"id" "ec_thin_lens" "index" 17 "name" "thin_lens" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "thin_lens" "_tombstone" false "frame" #afield/rect [870.0 300.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_thin_lens_code_.kt" "lines" 84 "characters" 2527 "sha256" "44a6484928c8edbe56a4420d00990f7514e429946f3e151c4b9e7d37a1e70582"}]}
```

```kotlin [field-property box="ec_thin_lens" name="code" path="ec_thin_lens_code_.kt"]
import afield.simulation.optics.*

// A thin lens bends each ray in proportion to how far from the middle it passes,
// so the rays from one point meet again on the other side.
val unit = 40.0
val axis = 180.0
val lensX = 320.0
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
val guide = vec(1.0, 1.0, 1.0, 0.35)
var focal = 2.0
var source = 5.0

fun segment(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4, width: Double = 1.5) = fline {
    moveTo(x0, y0)
    lineTo(x1, y1)
    color = c
    thickness = width
}

fun dot(x: Double, y: Double, c: Vec4) = fline {
    moveTo(x, y)
    pointed = true
    pointSize = 2.0
    stroked = false
    color = c
}

fun draw() {
    val lens = fline {
        moveTo(lensX, axis - 110)
        for (k in 0..40) {
            val t = -1 + k / 20.0
            lineTo(lensX + 9 * (1 - t * t), axis + 110 * t)
        }
        for (k in 0..40) {
            val t = 1 - k / 20.0
            lineTo(lensX - 9 * (1 - t * t), axis + 110 * t)
        }
        filled = true
        color = vec(0.4, 0.9, 1.0, 0.25)
    }
    val sx = lensX - source * unit
    val sy = axis - 40.0
    val parts = mutableListOf(
        segment(0.0, axis, 640.0, axis, guide, 1.0),
        lens,
        dot(lensX - focal * unit, axis, guide),
        dot(lensX + focal * unit, axis, guide),
        dot(sx, sy, orange),
    )
    for (k in -4..4) {
        val h = 24.0 * k
        val slope = (axis + h - sy) / (lensX - sx) - h / (focal * unit)
        parts += segment(sx, sy, lensX, axis + h, cyan)
        val end = frameExit(lensX, axis + h, 1.0, slope, 640.0, 360.0)
        parts += segment(lensX, axis + h, end[0], end[1], cyan)
    }
    val image = ThinLens.imageDistance(focal, source)
    if (image > 0 && image * unit < 320) parts += dot(lensX + image * unit, axis + 40.0 * image / source, orange)
    showPlane(
        parts,
        channel = "rays",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
    val where = if (image > 0) "a sharp image ${image.f2} behind the lens" else "no image: the rays spread apart"
    markdown("readout", "focal length ${focal.f1}, source ${source.f1} in front: $where")
}

draw()
controlGroup {
    slider("source distance", 1.0, 7.5, step = 0.05, initialValue = 5.0) {
        source = it
        draw()
    }
    slider("focal length", 1.0, 3.0, step = 0.05, initialValue = 2.0) {
        focal = it
        draw()
    }
}
```

## 19. triplet_trace

<!-- field-box id="ec_triplet_trace" index="18" -->

```edn [field-box id="ec_triplet_trace" role="properties"]
{"id" "ec_triplet_trace" "index" 18 "name" "triplet_trace" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "triplet_trace" "_tombstone" false "frame" #afield/rect [300.0 540.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_triplet_trace_code_.kt" "lines" 42 "characters" 1125 "sha256" "53ff4a3945c2592cb401b04e028cb0158f3ec6a4223104c10da24e9fa880cc1c"}]}
```

```kotlin [field-property box="ec_triplet_trace" name="code" path="ec_triplet_trace_code_.kt"]
import afield.simulation.optics.*

// Geiser's f/4 triplet: radius, distance to the next surface, index after it,
// published at 50 mm and scaled here to the phone lens's 4 mm.
val triplet = LensPrescription.cookeTriplet(focalLength = 4.0)
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
var field = 15.0

fun draw() {
    val parts = triplet.sideView(
        fields = [0.0, field],
        colors = [cyan, orange],
        scale = 90.0,
        left = 90.0,
        axis = 180.0,
        maxFieldDeg = 20.0,
        rays = 9,
    )
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
    val rms = 1000 * triplet.rmsSpotRadius(field)
    markdown(
        "readout",
        "focal length ${triplet.paraxialFocalLength().f2} mm; at ${field.f1}° the rays spread over ${rms.f1} µm (rms) on the sensor",
    )
}

draw()
controlGroup {
    slider("field angle", 0.0, 25.0, step = 0.5, initialValue = 15.0) {
        field = it
        draw()
    }
}
```

## 20. lens_camera

<!-- field-box id="ec_lens_camera" index="19" -->

```edn [field-box id="ec_lens_camera" role="properties"]
{"id" "ec_lens_camera" "index" 19 "name" "lens_camera" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "lens_camera" "_tombstone" false "frame" #afield/rect [300.0 380.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_lens_camera_code_.kt" "lines" 36 "characters" 1186 "sha256" "addb11a818e8fb2c3e119b8793887f56e54bef8170a551fb664f87ae4de9e75e"}]}
```

```kotlin [field-property box="ec_lens_camera" name="code" path="ec_lens_camera_code_.kt"]
import afield.simulation.optics.*

// The test scene through a lens. Choose the distance to focus at and the lens puts its sensor
// where that distance comes out sharp; nearer and further things blur.
val scene = OpticsScene.testScene()
var focus = 4.0
var focal = 1.0
var aperture = 0.5

fun draw() {
    val sensor = ThinLens.imageDistance(focal, focus)
    val camera = SensorCamera(z = -4.5, sensorDistance = sensor, apertureDiameter = aperture, focalLength = focal)
    val image = camera.render(scene, 300, 200, samples = 64)
    // Smoothed when scaled: a picture, not a grid of detectors.
    display("sensor", image.html(width = 600))
    markdown(
        "readout",
        "f/${(focal / aperture).f1}, sensor ${sensor.f3} behind the lens, sharp at ${focus.f1} in front",
    )
}

draw()
controlGroup {
    slider("focus distance", 2.0, 12.0, step = 0.05, initialValue = 4.0, law = ControlLaw.LOGARITHMIC) {
        focus = it
        draw()
    }
    slider("aperture", 0.02, 0.8, step = 0.01, initialValue = 0.5) {
        aperture = it
        draw()
    }
    slider("focal length", 0.7, 1.6, step = 0.01, initialValue = 1.0) {
        focal = it
        draw()
    }
}
```

## 21. off_axis

<!-- field-box id="ec_off_axis" index="20" -->

```edn [field-box id="ec_off_axis" role="properties"]
{"id" "ec_off_axis" "index" 20 "name" "off_axis" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "off_axis" "_tombstone" false "frame" #afield/rect [680.0 220.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_off_axis_code_.kt" "lines" 68 "characters" 2060 "sha256" "faec865c049052c77f22abf941d65009ccb51b68d52573f48595d629adc5b556"}]}
```

```kotlin [field-property box="ec_off_axis" name="code" path="ec_off_axis_code_.kt"]
import afield.media.image.util.PngEncoder
import afield.simulation.optics.*

// A pinhole camera looking at an even sky. Its picture is darker towards the edges: the curve is
// the brightness across the sensor, the faint line cos⁴ of the angle each point looks out at.
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val guide = vec(1.0, 1.0, 1.0, 0.35)
var distance = 0.8

fun draw() {
    val camera = SensorCamera(
        y = 0.0,
        z = 0.0,
        lookY = 0.0,
        lookZ = 1.0,
        sensorWidth = 2.0,
        sensorHeight = 0.25,
        sensorDistance = distance,
        apertureDiameter = 0.01,
    )
    val image = camera.render(OpticsScene.uniformSky(), 160, 20, samples = 8)
    display("sensor", PngEncoder.encode(image.toArgb(scale = 4), 640, 80))
    val measured = fline {
        for (i in 0 until 160) {
            val y = 230 - 200 * image[i, 10, 0] / image.reference
            if (i == 0) moveTo(4.0 * i + 2, y) else lineTo(4.0 * i + 2, y)
        }
        color = cyan
        thickness = 3.0
    }
    val predicted = fline {
        for (i in 0 until 160) {
            val sx = ((i + 0.5) / 160 - 0.5) * 2.0
            val y = 230 - 200 * cos(atan(sx / distance)).pow(4)
            if (i == 0) moveTo(4.0 * i + 2, y) else lineTo(4.0 * i + 2, y)
        }
        color = guide
        thickness = 1.0
    }
    showPlane(
        [
            fline {
                moveTo(0, 230)
                lineTo(640, 230)
                color = guide
                thickness = 1.0
            },
            measured,
            predicted,
        ],
        channel = "brightness",
        width = 600,
        height = 225,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 240.0),
        interactive = false,
    )
    val edge = image[0, 10, 0] / image.reference
    markdown("readout", "the edge of the sensor gets ${(100 * edge).f0}% of the light the middle gets")
}

draw()
controlGroup {
    slider("sensor distance", 0.3, 2.0, step = 0.01, initialValue = 0.8) {
        distance = it
        draw()
    }
}
```

## 22. shot_sizes

<!-- field-box id="ec_shot_sizes" index="21" -->

```edn [field-box id="ec_shot_sizes" role="properties"]
{"id" "ec_shot_sizes" "index" 21 "name" "shot_sizes" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "shot_sizes" "_tombstone" false "frame" #afield/rect [490.0 640.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_shot_sizes_code_.kt" "lines" 38 "characters" 1181 "sha256" "8d39e404d3a37e351999c2e3c4eb308a824ee1a3a6c7183a5c96641cee0740ef"}]}
```

```kotlin [field-property box="ec_shot_sizes" name="code" path="ec_shot_sizes_code_.kt"]
import afield.simulation.optics.*

val figure = ShotFigure.standing()
val scene = figure.scene()
val eyes = 1.75 * BodyLandmark.Eyes.heightFraction

// A camera [distance] in front of the figure at [height], aimed level, with a lens of [mm]. Its
// caption is what nameShot calls the picture.
fun shot(distance: Double, mm: Double, height: Double = eyes): String {
    val camera = SensorCamera(
        y = height,
        z = -distance,
        lookY = height,
        lookZ = 0.0,
        sensorDistance = mm / 24,
        apertureDiameter = 0.005,
    )
    return "<figure style='margin:0'>" +
        camera.render(scene, 210, 140, samples = 8).html(width = 256) +
        "<figcaption style='font-size:12px'>" +
        nameShot(camera, figure)?.size?.label +
        "</figcaption></figure>"
}

val strip = [
    shot(30.0, 50.0, height = 1.0),
    shot(12.0, 50.0, height = 1.0),
    shot(6.0, 50.0, height = 1.0),
    shot(8.5, 100.0),
    shot(5.0, 100.0),
    shot(2.6, 100.0),
    shot(2.0, 150.0),
    shot(1.0, 150.0),
]
display(
    "shot sizes",
    "<div style='display:grid;grid-template-columns:repeat(2,256px);gap:8px'>" + strip.joinToString("") + "</div>",
)
```

## 23. photon_grid

<!-- field-box id="ec_photon_grid" index="22" -->

```edn [field-box id="ec_photon_grid" role="properties"]
{"id" "ec_photon_grid" "index" 22 "name" "photon_grid" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "photon_grid" "_tombstone" false "frame" #afield/rect [300.0 140.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_photon_grid_code_.kt" "lines" 25 "characters" 1051 "sha256" "33c4c468681b1b873623f8aa5ed33bc134cec8fd4f8ba2434de1765fdb6a2ae0"}]}
```

```kotlin [field-property box="ec_photon_grid" name="code" path="ec_photon_grid_code_.kt"]
import afield.media.image.util.PngEncoder
import afield.simulation.optics.*

// A 48 × 32 sensor collecting photons from the test scene. Light arrives at random, so a short
// exposure is grainy; each detector holds at most 400, so a long one turns bright parts flat white.
val full = 400.0
val light =
    SensorCamera(z = -5.0, sensorDistance = 1.0, apertureDiameter = 0.03)
        .render(OpticsScene.testScene(), 48, 32, samples = 32)
val perSecond = 4000.0 / light.reference // photons per second from the bright sky at the middle

fun draw(time: Double) {
    val counts = light.photons(perSecond * time, seed = 3)
    display("sensor", PngEncoder.encode(counts.toArgb(exposure = 1 / full, scale = 10), 480, 320))
    val sky = 4000.0 * time
    markdown(
        "readout",
        "open ${time.f3} s: about ${sky.f0} photons on a detector facing the sky, which holds ${full.toInt()}",
    )
}

draw(0.05)
controlGroup {
    slider("collection time", 0.001, 0.5, step = 0.001, initialValue = 0.05, law = ControlLaw.LOGARITHMIC) { draw(it) }
}
```

## 24. camera_angles

<!-- field-box id="ec_camera_angles" index="23" -->

```edn [field-box id="ec_camera_angles" role="properties"]
{"id" "ec_camera_angles" "index" 23 "name" "camera_angles" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "camera_angles" "_tombstone" false "frame" #afield/rect [680.0 640.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_camera_angles_code_.kt" "lines" 35 "characters" 1342 "sha256" "8ed5f482ce77be6b7c4b62b39d364ad31021faae7c000270e7f1a7afdfd84566"}]}
```

```kotlin [field-property box="ec_camera_angles" name="code" path="ec_camera_angles_code_.kt"]
import afield.simulation.optics.*

val figure = ShotFigure.standing()
val scene = figure.scene()
val eyes = figure.landmarks.getValue(BodyLandmark.Eyes)

// A camera 3 m from the figure's eyes, [elevation] degrees above them (negative: below), aimed at
// the chest, turned by [roll]. Steeply below, it comes closer so as to stay above the floor.
fun shot(elevation: Double, roll: Double = 0.0): String {
    val e = elevation * PI / 180
    val r = if (e < 0) min(3.0, (eyes[1] - 0.05) / -sin(e)) else 3.0
    val camera = SensorCamera(
        y = eyes[1] + r * sin(e),
        z = -r * cos(e) - 0.001,
        lookY = 1.25,
        lookZ = 0.0,
        sensorDistance = 1.0,
        apertureDiameter = 0.005,
        rollDegrees = roll,
    )
    val name = nameShot(camera, figure)!!
    return "<figure style='margin:0'>" +
        camera.render(scene, 210, 140, samples = 8).html(width = 256) +
        "<figcaption style='font-size:12px'>" +
        name.angle.label +
        (if (name.dutch) ", Dutch" else "") +
        " (%+.0f°)".format(name.elevation) +
        "</figcaption></figure>"
}

val strip = [shot(0.0), shot(30.0), shot(80.0), shot(-30.0), shot(-65.0), shot(0.0, roll = 20.0)]
display(
    "angles",
    "<div style='display:grid;grid-template-columns:repeat(2,256px);gap:8px'>" + strip.joinToString("") + "</div>",
)
```

## 25. prism_segments

<!-- field-box id="ec_prism_segments" index="24" -->

```edn [field-box id="ec_prism_segments" role="properties"]
{"id" "ec_prism_segments" "index" 24 "name" "prism_segments" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "prism_segments" "_tombstone" false "frame" #afield/rect [680.0 300.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_prism_segments_code_.kt" "lines" 77 "characters" 2476 "sha256" "0853e1496c4dda97411d29cf1575bbbf4c65977aae66936293c297f41f08d25e"}]}
```

```kotlin [field-property box="ec_prism_segments" name="code" path="ec_prism_segments_code_.kt"]
import afield.simulation.optics.*

// Parallel rays through glass whose back face is made of flat segments. One segment each side is a
// pair of prisms: the rays turn but stay parallel. More segments, closer to a curve, and they meet.
val glass = 1.5
val axis = 180.0
val flatX = 220.0
val radius = 300.0
val rim = 130.0
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val guide = vec(1.0, 1.0, 1.0, 0.35)
var segments = 1

// The curved face these segments approximate, a circle that is `rim` above the axis at its edge.
fun surfaceX(h: Double) = flatX + 10.0 + sqrt(radius * radius - h * h) - sqrt(radius * radius - rim * rim)

fun draw() {
    val n = segments
    // The facets' corners from the rim at the top to the rim at the bottom.
    val corners =
        (0..2 * n).map { k ->
            val h = -rim + rim * k / n
            h to surfaceX(h)
        }
    val outline = fline {
        moveTo(flatX, axis - rim)
        for ((h, x) in corners) lineTo(x, axis + h)
        lineTo(flatX, axis + rim)
        close()
        filled = true
        color = vec(0.4, 0.9, 1.0, 0.18)
    }
    val parts = mutableListOf(
        outline,
        fline {
            moveTo(0, axis)
            lineTo(640, axis)
            color = guide
            thickness = 1.0
        },
    )
    for (k in -6..6) {
        val h = 20.0 * k + if (k == 0) 0.0 else -0.5 * sign(k.toDouble()) // keep rays off the facet corners
        val facet = ((h + rim) / rim * n).toInt().coerceIn(0, 2 * n - 1)
        val (h0, x0) = corners[facet]
        val (h1, x1) = corners[facet + 1]
        val x = x0 + (x1 - x0) * (h - h0) / (h1 - h0)
        // Outward normal of the facet, then Snell's law leaving the glass.
        val len = sqrt((x1 - x0).pow(2) + (h1 - h0).pow(2))
        val out = Refraction.refract(1.0, 0.0, (h1 - h0) / len, -(x1 - x0) / len, glass, 1.0) ?: continue
        val end = frameExit(x, axis + h, out[0], out[1], 640.0, 360.0)
        parts += fline {
            moveTo(0.0, axis + h)
            lineTo(x, axis + h)
            lineTo(end[0], end[1])
            color = cyan
            thickness = 1.5
        }
    }
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
}

draw()
controlGroup {
    slider("segments", 1.0, 24.0, step = 1.0, initialValue = 1.0) {
        segments = it.toInt()
        draw()
    }
}
```

## 26. smartphone_spots

<!-- field-box id="ec_smartphone_spots" index="25" -->

```edn [field-box id="ec_smartphone_spots" role="properties"]
{"id" "ec_smartphone_spots" "index" 25 "name" "smartphone_spots" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "smartphone_spots" "_tombstone" false "frame" #afield/rect [870.0 540.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_smartphone_spots_code_.kt" "lines" 62 "characters" 1980 "sha256" "60ffc86b5030f298dca70e30afebc947d3889e3fa120d72c9bbbf3d5f5527a14"}]}
```

```kotlin [field-property box="ec_smartphone_spots" name="code" path="ec_smartphone_spots_code_.kt"]
import afield.geometry.path.FLine
import afield.simulation.optics.*

val patent = LensPrescription.smartphone()
val fields = [0.0, 15.0, 28.0, 38.0]
val panel = 150.0 // px per panel, 20 µm across
val umPerPanel = 20.0
var strength = 1.0

fun draw() {
    val lens = patent.withAsphereStrength(strength)
    val parts = mutableListOf<FLine>()
    val sizes = mutableListOf<String>()
    for ((n, field) in fields.withIndex()) {
        val left = 10.0 + n * (panel + 10)
        val top = 40.0
        parts += fline {
            moveTo(left, top)
            lineTo(left + panel, top)
            lineTo(left + panel, top + panel)
            lineTo(left, top + panel)
            lineTo(left, top)
            color = vec(1.0, 1.0, 1.0, 0.3)
            thickness = 1.0
        }
        val spot = lens.spot(field, grid = 25)
        if (spot.isEmpty()) continue
        val cx = spot.sumOf { it[0] } / spot.size
        val cy = spot.sumOf { it[1] } / spot.size
        val k = panel / umPerPanel * 1000 // px per mm
        parts += fline {
            for (p in spot) {
                val x = left + panel / 2 + (p[0] - cx) * k
                val y = top + panel / 2 - (p[1] - cy) * k
                if (x in left..left + panel && y in top..top + panel) moveTo(x, y)
            }
            pointed = true
            pointSize = 0.6
            stroked = false
            color = vec(0.4, 0.9, 1.0, 0.9)
        }
        sizes += "${field.f0}°: ${(1000 * lens.rmsSpotRadius(field, grid = 25)).f1} µm"
    }
    showPlane(
        parts,
        channel = "spots",
        width = 600,
        height = 225,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 240.0),
        interactive = false,
    )
    markdown("readout", "asphere strength ${strength.f2}; rms spot radius at " + sizes.joinToString(", "))
}

draw()
controlGroup {
    slider("asphere strength", 0.0, 1.2, step = 0.01, initialValue = 1.0) {
        strength = it
        draw()
    }
}
```

## 27. field_curvature

<!-- field-box id="ec_field_curvature" index="26" -->

```edn [field-box id="ec_field_curvature" role="properties"]
{"id" "ec_field_curvature" "index" 26 "name" "field_curvature" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "field_curvature" "_tombstone" false "frame" #afield/rect [1250.0 540.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_field_curvature_code_.kt" "lines" 61 "characters" 1920 "sha256" "a43f5a1d69416a303da5b1213c6f031e50a6b5b0d2dbeadd386fa385f9b12f4f"}]}
```

```kotlin [field-property box="ec_field_curvature" name="code" path="ec_field_curvature_code_.kt"]
import afield.simulation.optics.*
import kotlin.math.abs

val lenses = [LensPrescription.cookeTriplet(focalLength = 4.0), LensPrescription.smartphone()]
val colors = [vec(1.0, 0.6, 0.2, 1.0), vec(0.4, 0.9, 1.0, 1.0)]
val faint = [vec(1.0, 0.6, 0.2, 0.5), vec(0.4, 0.9, 1.0, 0.5)]
val left = 70.0
val right = 610.0
val top = 30.0
val bottom = 330.0
val maxField = 38.0
val range = 0.1 // mm of focus shift either side of the sensor

fun x(field: Double) = left + (right - left) * field / maxField
fun y(shift: Double) = (top + bottom) / 2 - (bottom - top) / 2 * shift / range

val parts = mutableListOf(
    fline {
        moveTo(left, top)
        lineTo(left, bottom)
        moveTo(left, y(0.0))
        lineTo(right, y(0.0))
        color = vec(1.0, 1.0, 1.0, 0.5)
        thickness = 1.0
    },
)
for (f in [10.0, 20.0, 30.0]) parts += fline {
    moveTo(x(f), y(0.0) - 4)
    lineTo(x(f), y(0.0) + 4)
    color = vec(1.0, 1.0, 1.0, 0.5)
}
for ((n, lens) in lenses.withIndex()) for (tangential in [true, false]) {
    parts += fline {
        var down = false
        for (k in 0..76) {
            val field = maxField * k / 76
            val shift = lens.focusShift(field, tangential)
            if (shift.isNaN() || abs(shift) > range) {
                down = false
                continue
            }
            if (down) lineTo(x(field), y(shift)) else moveTo(x(field), y(shift))
            down = true
        }
        color = if (tangential) colors[n] else faint[n]
        thickness = if (tangential) 2.0 else 1.0
    }
}
showPlane(
    parts,
    channel = "curvature",
    width = 600,
    height = 338,
    padding = 0.0,
    window = Rect(0.0, 0.0, 640.0, 360.0),
    interactive = false,
)
markdown(
    "readout",
    "field angle 0–38° across, ±0.1 mm of focus up and down. Petzval sum: triplet (orange) ${lenses[0].petzvalSum().f3}/mm, phone lens (cyan) ${lenses[1].petzvalSum().f3}/mm",
)
```

## 28. field_of_view

<!-- field-box id="ec_field_of_view" index="27" -->

```edn [field-box id="ec_field_of_view" role="properties"]
{"id" "ec_field_of_view" "index" 27 "name" "field_of_view" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "field_of_view" "_tombstone" false "frame" #afield/rect [490.0 220.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_field_of_view_code_.kt" "lines" 75 "characters" 2597 "sha256" "7eb49ae946eea89a173f6f7ee2b3bc83d6c76e9ec2ad79c248d3d9ffaea55cf5"}]}
```

```kotlin [field-property box="ec_field_of_view" name="code" path="ec_field_of_view_code_.kt"]
import afield.simulation.optics.*

// A pinhole camera from the side. Rays cross at the hole, so the picture is upside down;
// the sensor's edges and its distance from the hole set how wide a view it takes.
val unit = 80.0
val holeX = 400.0
val axis = 150.0
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
val guide = vec(1.0, 1.0, 1.0, 0.35)
var distance = 1.0

fun segment(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4, width: Double = 1.5) = fline {
    moveTo(x0, y0)
    lineTo(x1, y1)
    color = c
    thickness = width
}

fun draw() {
    val sensorX = holeX + distance * unit
    val half = 0.5 * unit
    // The edge rays, from each end of the sensor out through the hole.
    // Where the edge rays leave the picture.
    val low = frameExit(holeX, axis, -distance * unit, half, 640.0, 300.0)
    val high = frameExit(holeX, axis, -distance * unit, -half, 640.0, 300.0)
    val view = fline {
        moveTo(holeX, axis)
        lineTo(low[0], low[1])
        if (low[1] >= 300.0 || high[1] <= 0.0) {
            lineTo(0.0, 300.0)
            lineTo(0.0, 0.0)
        }
        lineTo(high[0], high[1])
        close()
        filled = true
        stroked = false
        color = vec(0.4, 0.9, 1.0, 0.12)
    }
    val tipX = 120.0
    val tipY = axis - 90.0
    val imageY = axis + 90.0 * distance * unit / (holeX - tipX)
    val parts = [
        view,
        segment(sensorX, axis + half, holeX, axis + half, guide),
        segment(sensorX, axis - half, holeX, axis - half, guide),
        segment(holeX, axis - half, holeX, axis - 6, guide, 2.0),
        segment(holeX, axis + 6, holeX, axis + half, guide, 2.0),
        segment(sensorX, axis - half, sensorX, axis + half, cyan, 3.0),
        segment(sensorX, axis - half, low[0], low[1], cyan, 1.0),
        segment(sensorX, axis + half, high[0], high[1], cyan, 1.0),
        segment(tipX, axis + 40, tipX, tipY, orange, 4.0),
        segment(tipX, tipY, sensorX, imageY, orange, 1.0),
        segment(sensorX, axis - 40.0 * distance * unit / (holeX - tipX), sensorX, imageY, orange, 4.0),
    ]
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 281,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 300.0),
        interactive = false,
    )
    val degrees = 2 * atan(0.5 / distance) * 180 / PI
    markdown("readout", "sensor ${distance.f2} behind the hole: a view ${degrees.f0}° wide")
}

draw()
controlGroup {
    slider("sensor distance", 0.3, 2.4, step = 0.02, initialValue = 1.0) {
        distance = it
        draw()
    }
}
```

## 29. into_glass

<!-- field-box id="ec_into_glass" index="28" -->

```edn [field-box id="ec_into_glass" role="properties"]
{"id" "ec_into_glass" "index" 28 "name" "into_glass" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "into_glass" "_tombstone" false "frame" #afield/rect [300.0 300.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_into_glass_code_.kt" "lines" 77 "characters" 2284 "sha256" "607aa88077d5187bbcff7a14b9b728b08e2d0ff94b1e73342c394a0247daf8cc"}]}
```

```kotlin [field-property box="ec_into_glass" name="code" path="ec_into_glass_code_.kt"]
import afield.simulation.optics.*

// The crests of a light wave arriving at glass. In glass the wave is slower, so the crests bunch up;
// arriving at a slant, each crest bends where it crosses, and the wave turns.
val axis = 180.0
val wavelength = 44.0
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
var angle = 0.0
var index = 1.5
var playing = true
var travelled = 0.0

fun draw() {
    val theta = angle * PI / 180
    val turned = Refraction.snellAngle(theta, 1.0, index)
    val parts = mutableListOf(
        fline {
            rect(0, axis, 640, 180)
            filled = true
            stroked = false
            color = vec(0.4, 0.9, 1.0, 0.12)
        },
    )
    for (crest in Refraction.crossingCrests(theta, index, wavelength, travelled, 640.0, 360.0, axis)) {
        for (segment in listOfNotNull(crest.air, crest.glass)) parts += fline {
            moveTo(segment[0], segment[1])
            lineTo(segment[2], segment[3])
            color = cyan
            thickness = 2.0
        }
    }
    // Which way the wave is going, in air and in glass.
    parts += fline {
        moveTo(320 - 150 * sin(theta), axis - 150 * cos(theta))
        lineTo(320.0, axis)
        lineTo(320 + 150 * sin(turned), axis + 150 * cos(turned))
        color = orange
        thickness = 2.0
    }
    showPlane(
        parts,
        channel = "wave",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
}

draw()
controlGroup {
    checkbox("playing", initialValue = true) { playing = it }
    slider("angle", 0.0, 70.0, step = 0.5, initialValue = 0.0) {
        angle = it
        draw()
    }
    slider("glass index", 1.0, 2.4, step = 0.01, initialValue = 1.5) {
        index = it
        draw()
    }
}

// Paced by the clock, not by the loop, which runs far faster than the display: the wave moves
// 25 pixels a second, a wavelength in under two seconds, and is redrawn thirty times a second.
var last = AnimationClock.nowSeconds()
var drawnAt = 0.0
loop {
    val now = AnimationClock.nowSeconds()
    if (playing) travelled += 25.0 * (now - last)
    last = now
    if (now - drawnAt >= 1.0 / 30) {
        drawnAt = now
        draw()
    }
}
```

## 30. dispersion

<!-- field-box id="ec_dispersion" index="29" -->

```edn [field-box id="ec_dispersion" role="properties"]
{"id" "ec_dispersion" "index" 29 "name" "dispersion" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "dispersion" "_tombstone" false "frame" #afield/rect [490.0 460.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_dispersion_code_.kt" "lines" 135 "characters" 4122 "sha256" "e94e848a153e706f3f62f61394842e1490d43c5519e494bd63b5ac8c5ba35701"}]}
```

```kotlin [field-property box="ec_dispersion" name="code" path="ec_dispersion_code_.kt"]
import afield.simulation.optics.*

// White light is every colour at once, and glass bends blue more than red. Through a prism the
// colours fan out; through a lens each colour comes to its own focus.
val cyan = vec(0.4, 0.9, 1.0, 1.0)
var spread = 2.0
var angle = 50.0
val waves = [410.0, 450.0, 490.0, 530.0, 570.0, 610.0, 650.0, 690.0]

fun index(nm: Double) = Refraction.cauchyIndex(nm, b = 4200.0 * spread)
fun colour(nm: Double) = Refraction.wavelengthColor(nm).let { vec(it[0], it[1], it[2], 0.9) }

// Distance along the ray (px, py) + t (dx, dy) to the segment a-b, or null.
fun hit(px: Double, py: Double, dx: Double, dy: Double, a: DoubleArray, b: DoubleArray): Double? {
    val ex = b[0] - a[0]
    val ey = b[1] - a[1]
    val det = dx * -ey + ex * dy
    if (abs(det) < 1e-12) return null
    val t = ((a[0] - px) * -ey + ex * (a[1] - py)) / det
    val u = (dx * (a[1] - py) - dy * (a[0] - px)) / det
    return if (t > 1e-6 && u in 0.0..1.0) t else null
}

fun prism() {
    val a: DoubleArray = [320.0, 50.0]
    val b: DoubleArray = [190.0, 275.0]
    val c: DoubleArray = [450.0, 275.0]
    val parts = mutableListOf(
        fline {
            moveTo(a[0], a[1])
            lineTo(b[0], b[1])
            lineTo(c[0], c[1])
            close()
            filled = true
            color = vec(0.4, 0.9, 1.0, 0.15)
        },
    )
    val phi = (30.0 - angle) * PI / 180
    val dx = cos(phi)
    val dy = sin(phi)
    val px = (a[0] + b[0]) / 2
    val py = (a[1] + b[1]) / 2
    val from = frameExit(px, py, -dx, -dy, 640.0, 320.0)
    parts += fline {
        moveTo(from[0], from[1])
        lineTo(px, py)
        color = vec(1.0, 1.0, 1.0, 1.0)
        thickness = 3.0
    }
    for (nm in waves) {
        val n = index(nm)
        val inside = Refraction.refract(dx, dy, 0.866, 0.5, 1.0, n) ?: continue
        val faces = [a to c, b to c]
        val (t, face) =
            faces
                .mapNotNull { (p, q) -> hit(px, py, inside[0], inside[1], p, q)?.let { it to (p to q) } }
                .minByOrNull { it.first } ?: continue
        val qx = px + t * inside[0]
        val qy = py + t * inside[1]
        val ex = face.second[0] - face.first[0]
        val ey = face.second[1] - face.first[1]
        val len = sqrt(ex * ex + ey * ey)
        val out = Refraction.refract(inside[0], inside[1], ey / len, -ex / len, n, 1.0)
        parts += fline {
            moveTo(px, py)
            lineTo(qx, qy)
            if (out != null) frameExit(qx, qy, out[0], out[1], 640.0, 320.0).let { lineTo(it[0], it[1]) }
            color = colour(nm)
            thickness = 1.5
        }
    }
    showPlane(
        parts,
        channel = "prism",
        width = 600,
        height = 300,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 320.0),
        interactive = false,
    )
}

fun lens() {
    val parts = mutableListOf(
        fline {
            moveTo(160, 20)
            lineTo(160, 220)
            color = vec(0.4, 0.9, 1.0, 0.5)
            thickness = 6.0
        },
        fline {
            moveTo(0, 120)
            lineTo(640, 120)
            color = vec(1.0, 1.0, 1.0, 0.35)
            thickness = 1.0
        },
    )
    val green = index(550.0)
    for (nm in [650.0, 550.0, 450.0]) {
        val focal = 300.0 * (green - 1) / (index(nm) - 1)
        for (h in [-90.0, -60.0, 60.0, 90.0]) parts += fline {
            moveTo(0.0, 120 + h)
            lineTo(160.0, 120 + h)
            frameExit(160.0, 120 + h, 1.0, -h / focal, 640.0, 240.0).let { lineTo(it[0], it[1]) }
            color = colour(nm)
            thickness = 1.3
        }
    }
    showPlane(
        parts,
        channel = "lens",
        width = 600,
        height = 225,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 240.0),
        interactive = false,
    )
}

fun draw() {
    prism()
    lens()
}

draw()
controlGroup {
    slider("dispersion", 0.0, 4.0, step = 0.05, initialValue = 2.0) {
        spread = it
        draw()
    }
    slider("angle", 20.0, 80.0, step = 0.5, initialValue = 50.0) {
        angle = it
        draw()
    }
}
```

## 31. triplet_vs_phone_spots

<!-- field-box id="ec_triplet_vs_phone_spots" index="30" -->

```edn [field-box id="ec_triplet_vs_phone_spots" role="properties"]
{"id" "ec_triplet_vs_phone_spots" "index" 30 "name" "triplet_vs_phone_spots" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "triplet_vs_phone_spots" "_tombstone" false "frame" #afield/rect [1060.0 540.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_triplet_vs_phone_spots_code_.kt" "lines" 57 "characters" 2000 "sha256" "9878e90e11aa858663222dfcaca14cc072d10dc590a70aa9f99af77a52c059a5"}]}
```

```kotlin [field-property box="ec_triplet_vs_phone_spots" name="code" path="ec_triplet_vs_phone_spots_code_.kt"]
import afield.geometry.path.FLine
import afield.simulation.optics.*

val lenses = [LensPrescription.cookeTriplet(focalLength = 4.0), LensPrescription.smartphone()]
val rowColors = [vec(1.0, 0.6, 0.2, 0.9), vec(0.4, 0.9, 1.0, 0.9)]
val fields = [0.0, 15.0, 28.0, 38.0]
val panel = 130.0 // px per panel, 50 µm across
val pxPerMm = panel / 0.050

val parts = mutableListOf<FLine>()
val rows = mutableListOf<String>()
for ((row, lens) in lenses.withIndex()) {
    val sizes = mutableListOf<String>()
    for ((n, field) in fields.withIndex()) {
        val left = 40.0 + n * (panel + 15)
        val top = 20.0 + row * (panel + 25)
        parts += fline {
            moveTo(left, top)
            lineTo(left + panel, top)
            lineTo(left + panel, top + panel)
            lineTo(left, top + panel)
            lineTo(left, top)
            color = vec(1.0, 1.0, 1.0, 0.3)
            thickness = 1.0
        }
        val spot = lens.spot(field, grid = 25)
        if (spot.isEmpty()) {
            sizes += "${field.f0}°: no rays"
            continue
        }
        val cx = spot.sumOf { it[0] } / spot.size
        val cy = spot.sumOf { it[1] } / spot.size
        parts += fline {
            for (p in spot) {
                val x = left + panel / 2 + (p[0] - cx) * pxPerMm
                val y = top + panel / 2 - (p[1] - cy) * pxPerMm
                if (x in left..left + panel && y in top..top + panel) moveTo(x, y)
            }
            pointed = true
            pointSize = 0.6
            stroked = false
            color = rowColors[row]
        }
        sizes += "${field.f0}°: ${(1000 * lens.rmsSpotRadius(field, grid = 25)).f1} µm"
    }
    rows += "${if (row == 0) "triplet" else "phone lens"}: " + sizes.joinToString(", ")
}
showPlane(
    parts,
    channel = "spots",
    width = 600,
    height = 338,
    padding = 0.0,
    window = Rect(0.0, 0.0, 640.0, 360.0),
    interactive = false,
)
markdown("readout", "rms spot radius. " + rows.joinToString("; "))
```

## 32. bare_sensor

<!-- field-box id="ec_bare_sensor" index="31" -->

```edn [field-box id="ec_bare_sensor" role="properties"]
{"id" "ec_bare_sensor" "index" 31 "name" "bare_sensor" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "bare_sensor" "_tombstone" false "frame" #afield/rect [870.0 140.0 170.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ec_bare_sensor_code_.kt" "lines" 25 "characters" 1049 "sha256" "4582cae58a295c75a11e3e6c727c7bc9229eb3350b89c0ba81516efea6ea5c9e"}]}
```

```kotlin [field-property box="ec_bare_sensor" name="code" path="ec_bare_sensor_code_.kt"]
import afield.simulation.optics.*

// A sensor held up to the scene with nothing in front of it. One point on each ball sends light to
// every detector, and so does every other point: each detector gets the same blend.
val scene = OpticsScene.testScene()
val bare = SensorCamera(z = -4.0)
val image = bare.renderBare(scene, 48, 32, samples = 256)
val corners = 5 { i -> 4 { j -> bare.toWorld(-0.6 + 0.3 * i, -0.36 + 0.24 * j, 0.0) } }.flatten()
fun fan(x: Double, y: Double, z: Double, c: Vec4) = corners.map { p ->
    fline {
        moveTo(x, y, z)
        lineTo(p[0], p[1], p[2])
        color = c
        thickness = 1.0
    }
}

three(channel = "rays", height = 320, width = 640) {
    mesh(scene.mesh(), wireframe = false)
    mesh(bare.sensorMesh(image), wireframe = false, unlit = true, cullBackFaces = false)
    lines(fan(-0.9, 1.4, -0.8, vec(1.0, 0.6, 0.2, 1.0)) + fan(1.0, 1.2, 1.3, vec(0.4, 0.9, 1.0, 1.0)))
    camera(yaw = 235.0, pitch = 18.0, distance = 1.5)
    background("#d8dde3")
}
display("sensor", image.html(width = 480))
```

