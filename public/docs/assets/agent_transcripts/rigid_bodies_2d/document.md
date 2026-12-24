# Field Document: rigid_bodies_2d

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. shapes into a tray

<!-- field-box id="rigid_pile" index="0" -->

```edn [field-box id="rigid_pile" role="properties"]
{"id" "rigid_pile" "index" 0 "name" "shapes into a tray" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "shapes into a tray" "_tombstone" false "frame" #afield/rect [80.0 80.0 360.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rigid_pile_code_.kt" "lines" 54 "characters" 1469 "sha256" "6353aee5243b86865b2fa70abcb96cbcb515e52812f94c5e8f280161979282a5"}]}
```

```kotlin [field-property box="rigid_pile" name="code" path="rigid_pile_code_.kt"]
import afield.simulation.physics.*

val scene = Dyn4jScene(gravityY = 9.8)

// The tray: a floor and two leaning walls, in one line.
val ground =
    FLine()
        .moveTo(-7, -1)
        .lineTo(-6, 5)
        .lineTo(6, 5)
        .lineTo(7, -1)
        .lineTo(8, -1)
        .lineTo(8, 6)
        .lineTo(-8, 6)
        .lineTo(-8, -1)
        .close()
ground.color = vec(0.35, 0.37, 0.42, 1.0)
ground.filled = true
scene.addLine(ground, DynBodyKind.STATIC)

// Three of the four shapes, drawn about the origin. The fourth is a circle.
val star =
    FLine()
        .also { f ->
            for (k in 0 until 10) {
                val r = if (k % 2 == 0) 0.9 else 0.4
                f += vec(r * sin(k * PI / 5), -r * cos(k * PI / 5))
            }
        }
        .close()
val hook =
    FLine()
        .moveTo(-0.8, -0.8)
        .lineTo(0.8, -0.8)
        .lineTo(0.8, -0.4)
        .lineTo(-0.4, -0.4)
        .lineTo(-0.4, 0.4)
        .lineTo(0.8, 0.4)
        .lineTo(0.8, 0.8)
        .lineTo(-0.8, 0.8)
        .close()
val plank = FLine().rect(-1.2, -0.2, 2.4, 0.4)

for (k in 0 until 28) {
    val line = [star, hook, plank, FLine().circle(0, 0, 0.55)][k % 4] + vec(-4.5 + (k * 2.9) % 9, -2.0 - k * 1.1)
    line.color = okhsl(k * 47.0, 0.8, 0.65, 1.0)
    line.filled = true
    scene.addLine(line)
}

loop {
    repeat(4) { scene.step(1.0 / 240) }
    showPlane(scene.lines(), window = Rect(-8.0, -4.0, 16.0, 10.0), width = 720, height = 450)
}
```

## 2. alphabet soup

<!-- field-box id="alphabet_soup" index="1" -->

```edn [field-box id="alphabet_soup" role="properties"]
{"id" "alphabet_soup" "index" 1 "name" "alphabet soup" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "alphabet soup" "_tombstone" false "frame" #afield/rect [860.0 80.0 360.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "alphabet_soup_code_.kt" "lines" 51 "characters" 1842 "sha256" "5729854397573f62516b110ee48047b88a775fa906793d20563fdc46e2d17eff"}]}
```

```kotlin [field-property box="alphabet_soup" name="code" path="alphabet_soup_code_.kt"]
import afield.simulation.physics.*

val word = "alphabet soup"
var turning = 2.0

val scene = Dyn4jScene(gravityY = 9.8)

// The bowl: down the inside, up the outside.
val bowl =
    FLine()
        .moveTo(-6, -4.5)
        .cubicTo(-6, 7, 6, 7, 6, -4.5)
        .lineTo(6.5, -4.5)
        .cubicTo(6.5, 7.7, -6.5, 7.7, -6.5, -4.5)
        .close()
bowl.color = vec(0.35, 0.37, 0.42, 1.0)
bowl.filled = true
scene.addLine(bowl, DynBodyKind.STATIC)

// The paddle is a cross, standing in the bottom of the bowl.
val paddle = FLine().rect(-1.9, 1.25, 3.8, 0.3).rect(-0.15, -0.5, 0.3, 3.8)
paddle.color = vec(0.95, 0.95, 0.95, 1.0)
paddle.filled = true
val stirrer = scene.addLine(paddle, DynBodyKind.STATIC)

// Three helpings of the word, one line per letter.
val letters = (0 until 3).flatMap { layoutText(word, typeface("SansSerif", 170.0)).toFLines() }
letters.forEachIndexed { i, letter ->
    val line = letter * 0.01
    val c = line.center()
    line.color = okhsl(i * 31.0, 0.8, 0.7, 1.0)
    line.filled = true
    scene.addLine(line - c + vec(-3.0 + (i * 2.3) % 6, -4.0 - i * 0.7, 0), friction = 0.3, restitution = 0.2)
}

controlGroup("soup") {
    slider("stirring", min = -5.0, max = 5.0, step = 0.1, initialValue = turning) { turning = it }
    slider("gravity", min = 0.0, max = 20.0, step = 0.1, initialValue = 9.8) { scene.world.setGravity(0.0, it) }
}

loop {
    scene.setBodyVelocity(stirrer, 0.0, 0.0, turning)
    repeat(4) { scene.step(1.0 / 240) }

    // Whatever is flung out of the bowl goes back to where it was drawn.
    for (letter in scene.allBodyStates()) if (letter.position.y > 7) {
        scene.setBodyTransform(letter.handle, 0.0, 0.0, 0.0)
        scene.setBodyVelocity(letter.handle, 0.0, 0.0, 0.0)
    }
    showPlane(scene.lines(), window = Rect(-7.0, -5.0, 14.0, 10.0), width = 720, height = 514)
}
```

