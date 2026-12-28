# Field Document: faces_of_a_drawing

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 7 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 - Coloured by depth and by area

<!-- field-box id="faces-depth" index="0" -->

```edn [field-box id="faces-depth" role="properties"]
{"id" "faces-depth" "index" 0 "name" "2 - Coloured by depth and by area" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - Coloured by depth and by area" "_tombstone" false "frame" #afield/rect [840.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "faces-depth_code_.kt" "lines" 27 "characters" 947 "sha256" "47e912fc667f35f1cb4a90ca095a7df714a46f5c45056b4273e4f018e087fe25"}]}
```

```kotlin [field-property box="faces-depth" name="code" path="faces-depth_code_.kt"]
val petals = 9 { i ->
    val a = 2 * PI * i / 9
    FLine().circle(80 * cos(a), 80 * sin(a), 120.0)
}
val drawing = petals.arrangement()

val night = vec(0.05, 0.08, 0.25, 1.0)
val dawn = vec(1.0, 0.82, 0.45, 1.0)
val rust = vec(0.85, 0.25, 0.15, 1.0)
fun ramp(t: Double) = if (t < 0.5) night * (1 - 2 * t) + rust * (2 * t) else rust * (2 - 2 * t) + dawn * (2 * t - 1)

fun paint(value: (LineArrangement.Face) -> Double): List<FLine> {
    val low = drawing.faces.minOf(value)
    val high = drawing.faces.maxOf(value)
    return drawing.faces.map { face ->
        face.outline.copy {
            filled = true
            thickness = 1.0
            color = ramp((value(face) - low) / (high - low))
        }
    }
}

// depth: how many edges you cross to get in from the outside
val byDepth = paint { it.depth.toDouble() }
val byArea = paint { -ln(it.area) }
lines(byDepth + (byArea + vec(430.0, 0.0)), w = 860.0, h = 420.0, fitToSize = true)
```

## 2. 7 - Which side is inside

<!-- field-box id="faces-rules" index="1" -->

### Narrative

From `code`

one line with loops that turn both ways

```edn [field-box id="faces-rules" role="properties"]
{"id" "faces-rules" "index" 1 "name" "7 - Which side is inside" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "7 - Which side is inside" "_tombstone" false "frame" #afield/rect [1620.0 840.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "faces-rules_code_.kt" "lines" 72 "characters" 2099 "sha256" "74d6cedd2e80ed49ea61d1220ab445886e50f69a19ac968afcf634be440ec2c3"}]}
```

```kotlin [field-property box="faces-rules" name="code" path="faces-rules_code_.kt"]
// one line with loops that turn both ways
val scribble = hobbySplineFrom(
    [
        vec(150.0, 85.0),
        vec(85.0, 25.0),
        vec(20.0, 85.0),
        vec(80.0, 145.0),
        vec(130.0, 90.0),
        vec(85.0, 50.0),
        vec(45.0, 85.0),
        vec(85.0, 118.0),
        vec(160.0, 75.0),
        vec(225.0, 25.0),
        vec(285.0, 85.0),
        vec(225.0, 145.0),
        vec(180.0, 90.0),
        vec(225.0, 55.0),
        vec(255.0, 85.0),
        vec(225.0, 115.0),
    ],
    closed = true,
)
val drawing = scribble.arrangement()

val rules: Map<String, (Int) -> Boolean> = mapOf(
    "non-zero" to { it != 0 },
    "even-odd" to { it % 2 != 0 },
    "positive" to { it > 0 },
    "negative" to { it < 0 },
)

val out: MutableList<FLine> = []
rules.entries.forEachIndexed { i, (name, inside) ->
    val at = vec(320.0 * (i % 2), 185.0 * (i / 2))
    // the faces the rule picks, joined into one outline
    out +=
        (drawing.region { inside(it.winding[0]) } + at).apply {
            filled = true
            stroked = false
            color = vec(0.35, 0.68, 0.92, 0.8)
        }
    out +=
        (scribble + at).apply {
            thickness = 1.5
            color = vec(1.0, 1.0, 1.0, 0.9)
            caption = LineCaption(
                name,
                at.x + 152.0,
                at.y + 168.0,
                size = 15.0,
                color = vec(1.0, 1.0, 1.0, 1.0),
                anchor = "middle",
            )
        }
    for (face in drawing.faces) {
        val p = face.inside + at
        out +=
            FLine().circle(p.x, p.y, 0.1).apply {
                stroked = false
                caption = LineCaption(
                    "${face.winding[0]}",
                    p.x.toDouble(),
                    p.y.toDouble(),
                    size = 15.0,
                    color = vec(1.0, 0.95, 0.7, 1.0),
                    anchor = "middle",
                    baseline = "middle",
                )
            }
    }
}
lines(out, w = 720.0, h = 460.0, framing = LinesFraming.Fixed(0.0, 0.0, 625.0, 390.0))
```

## 3. 1 - Stained glass

<!-- field-box id="faces-window" index="2" -->

### Narrative

From `code`

a sun with rays, over three hills, in a frame

```edn [field-box id="faces-window" role="properties"]
{"id" "faces-window" "index" 2 "name" "1 - Stained glass" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - Stained glass" "_tombstone" false "frame" #afield/rect [60.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "faces-window_code_.kt" "lines" 50 "characters" 1813 "sha256" "6c64c361bd929a254bcbb4a321ae6b2ed1fb55192d60a81be2edccd8583added"}]}
```

```kotlin [field-property box="faces-window" name="code" path="faces-window_code_.kt"]
// a sun with rays, over three hills, in a frame
val frame = fline { rect(0.0, 0.0, 640.0, 420.0) }
val sun = FLine().circle(430.0, 150.0, 48.0)
val halo = FLine().circle(430.0, 150.0, 105.0)
val rays = 16 { i ->
    val a = 2 * PI * (i + 0.3) / 16
    fline {
        moveTo(430 + 48 * cos(a), 150 + 48 * sin(a))
        lineTo(430 + 800 * cos(a), 150 + 800 * sin(a))
    }
}
fun hill(k: Int, x: Double) = 250 + 55 * k + (42 - 8 * k) * sin(x / (120 - 22 * k) + 2.1 * k)
val hills = 3 { k -> hobbySplineFrom(23 { i -> vec(30.0 * i - 10, hill(k, 30.0 * i - 10)) }) }

val drawing = ([frame, sun, halo] + rays + hills).arrangement()

// where a face is picks its glass, and colouring picks one of four shades, so neighbours always differ
val sky = vec(0.13, 0.33, 0.68, 1.0)
val gold = vec(0.98, 0.70, 0.16, 1.0)
val ember = vec(0.86, 0.30, 0.14, 1.0)
val greens = [vec(0.36, 0.60, 0.42, 1.0), vec(0.13, 0.46, 0.38, 1.0), vec(0.10, 0.26, 0.30, 1.0)]
fun glass(face: LineArrangement.Face): Vec4 {
    val p = face.inside
    val below = (0..2).count { k -> p.y > hill(k, p.x.toDouble()) }
    return if (below > 0) greens[below - 1]
    else if (face.winding[1] != 0) gold else if (face.winding[2] != 0) ember else sky
}

val shade = drawing.colouring(4)
val panes =
    drawing.faces.map { face ->
        face.outline.apply {
            filled = true
            stroked = false
            val light = 0.72 + 0.16 * shade[face.index]
            color = glass(face) * vec(light, light, light, 1.0)
        }
    }
val lead =
    drawing.edges
        .filter { it.divides }
        .map { edge ->
            edge.path.apply {
                thickness = 3.5
                color = vec(0.05, 0.05, 0.07, 1.0)
            }
        }

println(drawing)
lines(panes + lead, w = 720.0, h = 480.0, fitToSize = true)
```

## 4. 3 - One line, two colours

<!-- field-box id="faces-two" index="3" -->

### Narrative

From `code`

a closed line through 26 random points

```edn [field-box id="faces-two" role="properties"]
{"id" "faces-two" "index" 3 "name" "3 - One line, two colours" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - One line, two colours" "_tombstone" false "frame" #afield/rect [1620.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "faces-two_code_.kt" "lines" 26 "characters" 792 "sha256" "f739c8aca4b09049e09ef6d5a0c551444cf42baae27f6306654135601b2d91cf"}]}
```

```kotlin [field-property box="faces-two" name="code" path="faces-two_code_.kt"]
// a closed line through 26 random points
val random = java.util.Random(11)
val points = 26 { vec(random.nextDouble(620.0), random.nextDouble(380.0)) }
val tangle = hobbySplineFrom(points, closed = true)

val drawing = tangle.arrangement()
val side = drawing.twoColouring()!!
val inked =
    drawing.faces
        .filter { side[it.index] == 1 }
        .map { face ->
            face.outline.apply {
                filled = true
                stroked = false
                color = vec(0.96, 0.80, 0.42, 1.0)
            }
        }
tangle.thickness = 1.5
tangle.color = vec(0.96, 0.80, 0.42, 1.0)
lines(
    inked + tangle,
    w = 720.0,
    h = 460.0,
    fitToSize = true,
    framing = tangle.tightBounds2D().let { LinesFraming.Fixed(it.x - 5, it.y - 5, it.w + 10, it.h + 10) },
)
```

## 5. 4 - Knots

<!-- field-box id="faces-weave" index="4" -->

```edn [field-box id="faces-weave" role="properties"]
{"id" "faces-weave" "index" 4 "name" "4 - Knots" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 - Knots" "_tombstone" false "frame" #afield/rect [2400.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "faces-weave_code_.kt" "lines" 34 "characters" 1126 "sha256" "ea912329bf42c99aa07d2ce71e0939bb4183d6bc1e51bfd1bab6e9ce39bfc0cd"}]}
```

```kotlin [field-property box="faces-weave" name="code" path="faces-weave_code_.kt"]
var gap = 3.0
var width = 13.0
controlGroup("weave") {
    slider("gap", min = 0.0, max = 12.0, step = 0.5, initialValue = 3.0) { gap = it }
    slider("width", min = 2.0, max = 24.0, step = 0.5, initialValue = 13.0) { width = it }
}

// a line that goes round `turns` times while it swings in and out `lobes` times
fun knot(turns: Int, lobes: Int, swing: Double, tint: Vec4) = hobbySplineFrom(
    (24 * lobes) { i ->
        val t = 2 * PI * i / (24 * lobes)
        val r = 100 * (1 + swing * cos(lobes * t))
        vec(r * cos(turns * t), r * sin(turns * t))
    },
    closed = true,
).apply { color = tint }

val gold = vec(0.93, 0.74, 0.33, 1.0)
val sea = vec(0.36, 0.70, 0.66, 1.0)
val clay = vec(0.86, 0.42, 0.32, 1.0)
val knots = [
    [knot(2, 3, 0.5, clay)],
    [knot(3, 8, 0.38, sea)],
    [knot(2, 5, 0.42, gold), knot(2, 5, 0.42, sea).rot(PI / 5, vec(0.0, 0.0))],
]

loop {
    lines(
        knots.flatMapIndexed { i, knot -> knot.arrangement().weave(gap, width).lines + vec(325.0 * i, 0.0) },
        w = 980.0,
        h = 330.0,
        framing = LinesFraming.Fixed(-165.0, -165.0, 980.0, 330.0),
    )
}
```

## 6. 6 - Drag the knot

<!-- field-box id="faces-drag" index="5" -->

```edn [field-box id="faces-drag" role="properties"]
{"id" "faces-drag" "index" 5 "name" "6 - Drag the knot" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "6 - Drag the knot" "_tombstone" false "frame" #afield/rect [840.0 840.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "faces-drag_code_.kt" "lines" 45 "characters" 1441 "sha256" "45d1c5788aa0fcd393c4b3da55628d6586769c678b03ed107fe60bb5c1d79919"}]}
```

```kotlin [field-property box="faces-drag" name="code" path="faces-drag_code_.kt"]
val points =
    (10 { i ->
            val a = 2 * PI * i * 3 / 10
            val r = if (i % 2 == 0) 170 else 95
            vec(300 + r * cos(a), 215 + r * sin(a))
        })
        .toMutableList()
val tracker = FaceTracker()

fun draw() {
    val knot = hobbySplineFrom(points, closed = true).apply { color = vec(0.98, 0.93, 0.80, 1.0) }
    val drawing = knot.arrangement()
    val ids = tracker.follow(drawing)
    // a hue for each face's lasting number
    val panes =
        drawing.faces.map { face ->
            face.outline.apply {
                filled = true
                stroked = false
                val hue = 2 * PI * ids[face.index] * 0.381966
                color = vec(0.42 + 0.3 * cos(hue), 0.40 + 0.3 * cos(hue - 2.1), 0.45 + 0.3 * cos(hue + 2.1), 1.0)
            }
        }
    val dots = points.map { p ->
        FLine().circle(p.x, p.y, 5.0).apply {
            filled = true
            color = vec(0.85, 0.25, 0.2, 1.0)
        }
    }
    lines(
        panes + drawing.weave(gap = 4.0, width = 8.0).lines + dots,
        w = 640.0,
        h = 460.0,
        framing = LinesFraming.Fixed(0.0, 0.0, 600.0, 430.0),
        handles = points.mapIndexed { i, p -> LinesHandle.xy("$i", p.x.toDouble(), p.y.toDouble(), radius = 14.0) },
        onDrag = { e ->
            e.handle?.let {
                points[it.toInt()] = vec(e.x, e.y)
                draw()
            }
        },
    )
}

draw()
```

## 7. 5 - Panes that keep their colour

<!-- field-box id="faces-moving" index="6" -->

```edn [field-box id="faces-moving" role="properties"]
{"id" "faces-moving" "index" 6 "name" "5 - Panes that keep their colour" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "5 - Panes that keep their colour" "_tombstone" false "frame" #afield/rect [60.0 840.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "faces-moving_code_.kt" "lines" 39 "characters" 1178 "sha256" "8d9c6a85f67a2b6413387c4c9715028073074831b1aacf21c2bb7dabcaf859e2"}]}
```

```kotlin [field-property box="faces-moving" name="code" path="faces-moving_code_.kt"]
val glass = [
    vec(0.80, 0.12, 0.16, 1.0),
    vec(0.10, 0.27, 0.62, 1.0),
    vec(0.95, 0.70, 0.18, 1.0),
    vec(0.09, 0.50, 0.42, 1.0),
    vec(0.45, 0.18, 0.52, 1.0),
    vec(0.93, 0.90, 0.80, 1.0),
]

// eleven points on a star, each going round its own small circle
val random = java.util.Random(4)
val phases = 11 { random.nextDouble(2 * PI) }
fun tangle(t: Double) = cubicSplineFrom(
    11 { i ->
        val a = 2 * PI * i * 4 / 11
        vec(240 * cos(a) + 55 * cos(t + phases[i]), 170 * sin(a) + 55 * sin(t + phases[i]))
    },
    closed = true,
)

val tracker = FaceTracker()
loop {
    val line = tangle(AnimationClock.nowSeconds() * 0.6).apply {
        thickness = 4.0
        color = vec(0.05, 0.05, 0.07, 1.0)
    }
    val drawing = line.arrangement()
    tracker.follow(drawing)
    val colour = tracker.colours(glass.size)
    val panes =
        drawing.faces.map { face ->
            face.outline.apply {
                filled = true
                stroked = false
                color = glass[colour[face.index]]
            }
        }
    lines(panes + line, w = 660.0, h = 500.0, framing = LinesFraming.Fixed(-330.0, -250.0, 660.0, 500.0))
}
```

