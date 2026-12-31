# FLine examples (Field graphics)

`FLine` is Field’s core geometry container type: it’s basically an ordered list of drawing instructions (`moveTo`, `lineTo`, `cubicTo`, `close`) plus style properties (`color`, `thickness`, `filled`, `stroked`, `pointed`, and so on). This isn’t a new idea — it’s essentially a “path” like you’ll find in [SVG](https://en.wikipedia.org/wiki/Scalable_Vector_Graphics), [PDF](https://en.wikipedia.org/wiki/PDF), and [PostScript](https://en.wikipedia.org/wiki/PostScript). Unlike those formats, Field stores points in 3D when that makes sense.

The examples below run inside a box in Field. Many use `lines(...)` to show what they've drawn;
others use a 3D viewer or build on an earlier example.

If you're new to FLines, start with [seeing one](#seeing-an-fline-static-and-editable-viewers),
then try [building a path](#building-paths-moveto-lineto-cubicto-close) and changing its
[style](#styling-color-stroked-filled-pointed). There is much more here to return to when you
need it. To draw a stroke by hand and have code read it, continue to
[Drawing and Notation](drawing_and_notation.md).

Every example on this page is also in the document below; click a box to read its code.

<iframe
    src="offline.html?file=assets/fline_examples/metadata.edn&amp;focus=outputs"
    title="FLine examples (offline viewer)"
    style="width:100%; height:720px; border:1px solid #444; border-radius:8px; background:#111;"
    loading="lazy"
    allowfullscreen>
</iframe>

## Some syntax, before we get started

In Field sketches you’ll often see `fline { ... }`. It’s a small helper around Kotlin’s `apply { ... }`: create an `FLine`, run setup code on it, and return the line. A comparison:

```diffstatic_runner {data-lang=kotlin screenshot="assets/some_syntax_before_we_get_started.png" embed=true}
:::static
// 1) Preferred in Field: build inside `fline { ... }`.
val f1 = fline {
    moveTo(20, 20)
    lineTo(120, 20)
    lineTo(120, 120)
    close()

    filled = true
    stroked = true
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 0.25)
}

// 2) The explicit style: make a var and reuse it.
val f3 = FLine()
f3.moveTo(20, 20)
f3.lineTo(120, 20)
f3.lineTo(120, 120)
f3.close()
f3.filled = true
f3.stroked = true
f3.thickness = 1.0
f3.color = vec(1.0, 1.0, 1.0, 0.25)

// Show they really are the same geometry (offset so you can see them).
lines(f1 + vec(0, 0, 0), f3 + vec(180, 0, 0), w = 320.0, h = 170.0, fitToSize = true)
```


## Seeing an `FLine`: static and editable viewers

There are two main ways to inspect `FLine` geometry in Field:

- `lines(...)` renders an SVG-style 2D view in an output area.
- `threeLines(...)` renders the same geometry in the Three.js viewer.

Both accept `editable = true`, which lets you change the underlying `FLine` in the view.

### 2D output: `lines(...)`

Use plain `lines(...)` when you want the usual fast 2D display: diagrams, plotted curves, path debugging, anything that lives in screen space.

```diffstatic {data-lang=kotlin}
:::static
fun Box.lines(
    vararg m: FLine,
    channel: String = "lines",
    w: Double = -1.0,
    h: Double = -1.0,
    fitToSize: Boolean = false,
    editable: Boolean = false,
)
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/lines_static.png" embed=true}
:::static
val wave = fline {
    moveTo(40, 170)
    cubicTo(120, 40, 180, 40, 250, 170)
    cubicTo(320, 300, 380, 300, 460, 170)
    thickness = 2.0
    color = vec(0.98, 0.88, 0.28, 1.0)
}

val fill = fline {
    moveTo(40, 170)
    cubicTo(120, 40, 180, 40, 250, 170)
    cubicTo(320, 300, 380, 300, 460, 170)
    lineTo(460, 300)
    lineTo(40, 300)
    close()
    filled = true
    stroked = false
    color = vec(0.32, 0.82, 1.0, 0.18)
}

val nodes = wave.copy().apply {
    stroked = false
    pointed = true
    pointSize = 4.0
    color = vec(1.0, 0.5, 0.25, 1.0)
}

lines(fill, wave, nodes, w = 520.0, h = 320.0, fitToSize = true)
```

If you switch on `editable = true`, the same output becomes an editor. You can click points, edges, or filled regions, drag a selection, marquee-select, and press `e` to hide or reveal the edit UI.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/lines_editable.png" embed=true}
:::static
val petal = fline {
    moveTo(0, -120)
    cubicTo(90, -100, 140, -20, 0, 120)
    cubicTo(-140, -20, -90, -100, 0, -120)
    close()
    filled = true
    stroked = true
    thickness = 1.0
    color = vec(0.95, 0.42, 0.6, 0.34)
}

val stem = fline {
    moveTo(0, 120)
    cubicTo(10, 180, -20, 230, 0, 300)
    thickness = 1.0
    color = vec(0.45, 0.95, 0.62, 1.0)
}

lines(petal, stem, w = 420.0, h = 420.0, fitToSize = true, editable = true)
```

The editor changes the `FLine` you passed in. Use it as a geometry sketchpad, a control-shape
editor, or a quick way to bring a hand-tuned curve back into your code.

### 3D output: `threeLines(...)`

Use `threeLines(...)` when depth matters or when you want to orbit around the geometry instead of looking at a projected SVG. It draws ordinary 2D paths too, and takes 3D points directly.

```diffstatic {data-lang=kotlin}
:::static
fun Box.threeLines(
    lines: Collection<FLine>,
    channel: String = "debug",
    name: String = "threejs",
    height: Int = 420,
    samplesPerCubic: Int = 48,
    autoFrame: Boolean = true,
    editable: Boolean = false,
): ThreeGeometryViewState
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/three_lines_static.png" wait="1.0" capture="box" open-outputs="true" w="1200"}
:::static
val rings =
    (0 until 14).map { i ->
        val radius = 60.0 + i * 11.0
        val z = -90.0 + i * 14.0
        fline {
            val steps = 80
            breakNext()
            for (s in 0..steps) {
                val t = s / steps.toDouble() * Math.PI * 2.0
                val p = vec(Math.cos(t) * radius, Math.sin(t) * radius, z)
                lineTo(p)
            }
            close()
            color = vec(0.35 + i / 20.0, 0.85, 1.0 - i / 18.0, 0.7)
            thickness = 1.8
        }
    }

threeLines(rings, channel = "rings3d", height = 430, editable = false)
```

![Static Three.js FLine viewer](assets/fline_examples/three_lines_static.png)

If you pass `editable = true`, the Three.js viewer grows an edit mode alongside camera control. In camera mode you orbit as usual. In edit mode you can select and drag points, edges, and faces; press `e` to hide or reveal the edit chrome without leaving the view.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/three_lines_editable.png" wait="1.0" capture="box" open-outputs="true" w="1200"}
:::static
fun ribbon(z: Double, phase: Double, color: Vec4): FLine = fline {
    val steps = 42
    breakNext()
    for (i in 0..steps) {
        val t = i / steps.toDouble()
        val x = -220.0 + t * 440.0
        val y = Math.sin(t * Math.PI * 2.0 + phase) * 70.0
        val edge = Math.cos(t * Math.PI * 4.0 + phase) * 24.0
        lineTo(x, y - edge, z)
    }
    for (i in steps downTo 0) {
        val t = i / steps.toDouble()
        val x = -220.0 + t * 440.0
        val y = Math.sin(t * Math.PI * 2.0 + phase) * 70.0
        val edge = Math.cos(t * Math.PI * 4.0 + phase) * 24.0
        lineTo(x, y + edge, z)
    }
    close()
    filled = true
    stroked = true
    thickness = 1.4
    this.color = color
}

val ribbons = [
    ribbon(-50.0, 0.0, vec(1.0, 0.6, 0.24, 0.32)),
    ribbon(0.0, 0.8, vec(0.4, 0.92, 1.0, 0.28)),
    ribbon(55.0, 1.6, vec(0.72, 0.58, 1.0, 0.28)),
]

threeLines(ribbons, channel = "editable3d", height = 430, editable = true)
```

![Editable Three.js FLine viewer](assets/fline_examples/three_lines_editable.png)

Use `lines(...)` for 2D inspection and editing, and `threeLines(...)` when you want to orbit or
work with geometry in depth. The controls are similar across both views.

### The 3D output area as an instrument: `threeInspect(...)`

How far apart are two parts? What does the assembly look like in section, or with its pieces
pulled apart? `threeInspect(...)` adds measurement, section and explode controls to the
`threeLines(...)` view. You can adjust them live without rerunning the box.

```diffstatic {data-lang=kotlin}
:::static
fun Box.threeInspect(
    lines: Collection<FLine>,
    channel: String = "debug",
    name: String = "inspector",
    height: Int = 520,
    samplesPerCubic: Int = 48,
    autoFrame: Boolean = true,
    groupBy: (FLine) -> String = { it.explodeGroup ?: it.label ?: "" },
    explode: ThreeExplode = ThreeExplode(),
    section: ThreeSection = ThreeSection(),
    measurements: List<ThreeMeasurement> = emptyList(),
    units: String = "",
    decimals: Int = 2,
    pickToMeasure: Boolean = true,
): ThreeInspectorView
```

`groupBy` decides what counts as one *part* of the assembly. It defaults to the FLine's `explodeGroup`, then its `label`, so a figure that already labels its pieces explodes sensibly with no extra work.

#### Measuring

To put a dimension on the drawing, pass `measurements`. Each `ThreeMeasurement` names two elements (a face, a segment) and draws the shortest distance between them as a number with a line to each element, so it turns with the figure. The example below dimensions a wall's thickness and a conduit's clearance.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/three_inspect_measure.png" wait="3.0" capture="box" open-outputs="true" w="1200"}
:::static
// A wall detail in millimetres, plus a conduit run threaded through it.
fun skin(name: String, x: Double, c: Vec4) = fline {
    moveTo(x, 0.0, 0.0)
    lineTo(x, 1600.0, 0.0)
    lineTo(x, 1600.0, 1800.0)
    lineTo(x, 0.0, 1800.0)
    close()
    label = name
    filled = true
    stroked = true
    thickness = 1.4
    color = c
}

val wall = [
    skin("sheathing", 0.0, vec(0.36, 0.46, 0.58, 0.5)),
    skin("studs", 90.0, vec(0.85, 0.62, 0.32, 0.28)),
    skin("services", 140.0, vec(0.35, 0.72, 0.86, 0.28)),
    skin("lining", 152.0, vec(0.90, 0.92, 0.96, 0.4)),
]

val conduit = fline {
    moveTo(120.0, 1300.0, 1500.0)
    lineTo(120.0, 500.0, 1500.0)
    label = "conduit"
    stroked = true
    thickness = 5.0
    color = vec(1.0, 0.45, 0.30, 1.0)
}

threeInspect(
    wall + conduit,
    channel = "wall-measured",
    height = 520,
    units = "mm",
    measurements = [
        // the build-up: sheathing face to lining face, which is 152 by construction
        ThreeMeasurement(
            ThreeMeasureElement.face(wall[0]),
            ThreeMeasureElement.face(wall[3]),
            "build-up ",
        ),
        // and the clearance from the conduit to the inside face of the lining,
        // which is 152 - 120 = 32 and is nowhere written down in the figure
        ThreeMeasurement(
            ThreeMeasureElement.segment(120.0, 1300.0, 1500.0, 120.0, 500.0, 1500.0),
            ThreeMeasureElement.face(wall[3]),
            "clear ",
        ),
    ],
)
```

![Two dimensions drawn in the Three.js inspector](assets/fline_examples/three_inspect_measure.png)

The distance is closest approach, not centre to centre, which on a panel drawing is a different number. It is measured on the unexploded geometry, so the explode slider does not change it; scrub the explode back to zero to read a dimension against what it dimensions. You can also click the ruler in the viewer's toolbar and pick two elements yourself.

#### Exploding

Exploding pulls the parts of an assembly apart with a slider, so you can see the layers hidden inside it. `ThreeExplode` has two modes:

- `radial` moves each part away from the figure's centre. It suits an irregular assembly, like a routed conduit run.
- `axis` moves the parts along one direction, evenly spaced in their order along it rather than in proportion to their distance. A layered wall needs this: with proportional spacing, four skins 12 mm apart stay in a clump while the far one leaves the frame.

The spacing is centred on the middle part, so the assembly stays in view as the slider moves.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/three_inspect_explode.png" wait="3.0" capture="box" open-outputs="true" w="1200"}
:::static
fun skin(name: String, x: Double, c: Vec4) = fline {
    moveTo(x, 0.0, 0.0)
    lineTo(x, 2400.0, 0.0)
    lineTo(x, 2400.0, 2600.0)
    lineTo(x, 0.0, 2600.0)
    close()
    label = name
    filled = true
    stroked = true
    thickness = 1.4
    color = c
}

val wall = [
    skin("sheathing", 0.0, vec(0.36, 0.46, 0.58, 0.75)),
    skin("studs", 90.0, vec(0.85, 0.62, 0.32, 0.6)),
    skin("services", 140.0, vec(0.35, 0.72, 0.86, 0.6)),
    skin("lining", 152.0, vec(0.90, 0.92, 0.96, 0.7)),
]

val view = threeInspect(
    wall,
    channel = "wall-exploded",
    height = 520,
    units = "mm",
    explode = ThreeExplode(
        amount = 200.0,
        mode = "axis",
        axis = floatArrayOf(1f, 0f, 0f),
        sliderMax = 800.0,
    ),
)

/*
`amount` is a parameter, not a literal you retype: the view can be driven again.
view.explode(800.0)
view.explodeAlong(0.0, 0.0, 1.0, 600.0)
*/
```

![A wall build-up exploded along its own axis](assets/fline_examples/three_inspect_explode.png)

You can explode parts in a [`three { }` scene](three_output.md#measuring-and-sectioning-a-solid) as well, where meshes carry a `group` index. Set `line.explodeGroup = "R02-01"` on an FLine to attach it to the mesh group of that name from `inspect(groups = …)`. Leave it unset for a line that should stay put while the parts move.

#### Sectioning

`ThreeSection` cuts the figure at a **fraction of its own bounds** measured along the section normal, so `0.42` means the same thing on a 3 m wall and a 30 mm bracket and the slider is meaningful without knowing the model's scale.

The viewer draws the cut outline brightly over the clipped figure, finding where the plane
crosses each filled triangle and line segment. Hiding the front half reveals the inside; the
outline shows where the section passes through it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/three_inspect_section.png" wait="3.0" capture="box" open-outputs="true" w="1200"}
:::static
fun skin(name: String, x: Double, c: Vec4) = fline {
    moveTo(x, 0.0, 0.0)
    lineTo(x, 2400.0, 0.0)
    lineTo(x, 2400.0, 2600.0)
    lineTo(x, 0.0, 2600.0)
    close()
    label = name
    filled = true
    stroked = true
    thickness = 1.4
    color = c
}

val wall = [
    skin("sheathing", 0.0, vec(0.36, 0.46, 0.58, 0.7)),
    skin("studs", 90.0, vec(0.85, 0.62, 0.32, 0.5)),
    skin("services", 140.0, vec(0.35, 0.72, 0.86, 0.5)),
    skin("lining", 152.0, vec(0.90, 0.92, 0.96, 0.6)),
]

val conduit =
    (0 until 5).map { i ->
        fline {
            val y = 300.0 + i * 450.0
            moveTo(120.0, y, 0.0)
            lineTo(120.0, y, 2600.0)
            label = "conduit $i"
            stroked = true
            thickness = 4.0
            color = vec(1.0, 0.45, 0.30, 1.0)
        }
    }

threeInspect(
    wall + conduit,
    channel = "wall-sectioned",
    height = 520,
    units = "mm",
    section = ThreeSection(
        enabled = true,
        normal = floatArrayOf(0f, 0f, 1f),
        fraction = 0.62,
    ),
)
```

![A section through the wall, with the cut outline drawn over it](assets/fline_examples/three_inspect_section.png)

The status line reports the total length of the cut and where the plane sits, both in the figure's own units — `cut 9600 mm` above is exactly four 2400-wide skins.

The section clips everything: fills, strokes and points.

#### A complete example

This box draws a wall detail with four skins and five conduit runs, two dimensions, and all three controls live. Run it and drag the explode slider. The same box is the [`three_inspector_wall`](agent_transcripts.md#three_inspector_wall) starting point on the welcome screen.

```diffstatic_runner {data-lang=kotlin screenshot="assets/three_inspector_demo/opened.png" wait="3.0" capture="box" open-outputs="true" w="1200" embed=true}
:::static
/*
The three.js output area as an INSTRUMENT.

Run this box. A wall detail appears -- four skins and five conduit runs -- and
the viewer's toolbar has three things a 3D preview never had before:

  [ruler]    click it, then click two things in the scene. The CLOSEST APPROACH
             between them is drawn as a dimension, in millimetres. Not centroid
             to centroid: on a panel drawing those are different numbers, and
             only one of them is the one you would take to a saw. Click a third
             time to start over.

  [section]  turn it on and a second slider appears. The fills clip -- and the
             CUT is drawn over them in cyan, with a dot wherever a conduit
             crosses the plane. The status line, top right, reports the total
             length of the cut and where the plane sits. Hiding the front half
             shows you the inside of a shell; the cut line is the section.

  explode    drag it and the four skins come apart, spaced evenly by their
             ORDER through the wall rather than by how far apart they actually
             are -- 90, 50 and 12 mm, which under a distance-proportional
             explode would leave three of them in a clump. Drag it back to 0
             and the geometry is exactly what the server sent, bit for bit.

The two dimensions below are authored from Kotlin, so the figure carries them
from the moment it is drawn. `ThreeMeasureElement.face(line)` names a whole
panel; `.segment(...)` and `.point(...)` name the other two shapes a hit can
resolve to, which is not a coincidence -- a measurement you pick in the viewer
produces exactly these.
*/

fun skin(name: String, x: Double, c: Vec4) = fline {
    moveTo(x, 0.0, 0.0)
    lineTo(x, 1600.0, 0.0)
    lineTo(x, 1600.0, 1800.0)
    lineTo(x, 0.0, 1800.0)
    close()
    label = name
    filled = true
    stroked = true
    thickness = 1.4
    color = c
}

// x is the depth through the wall, in millimetres. 152 mm of build-up.
val wall = [
    skin("sheathing", 0.0, vec(0.36, 0.46, 0.58, 0.5)),
    skin("studs", 90.0, vec(0.85, 0.62, 0.32, 0.28)),
    skin("services", 140.0, vec(0.35, 0.72, 0.86, 0.28)),
    skin("lining", 152.0, vec(0.90, 0.92, 0.96, 0.4)),
]

val conduits =
    (0 until 5).map { i ->
        fline {
            val y = 200.0 + i * 320.0
            moveTo(120.0, y, 80.0)
            lineTo(120.0, y, 1720.0)
            label = "conduit $i"
            stroked = true
            thickness = 4.0
            color = vec(1.0, 0.45, 0.30, 1.0)
        }
    }

/*
`groupBy` decides what counts as one PART of the assembly. It defaults to the
FLine's label, which is why the five conduits fan out separately here; group
them together with `groupBy = { if (it.label?.startsWith("conduit") == true) "conduits" else it.label ?: "" }`.
*/
val view = threeInspect(
    wall + conduits,
    channel = "wall",
    height = 560,
    units = "mm",
    explode = ThreeExplode(mode = "axis", axis = floatArrayOf(1f, 0f, 0f), sliderMax = 1400.0),
    measurements = [
        // the build-up: 152 by construction, and the figure now says so
        ThreeMeasurement(
            ThreeMeasureElement.face(wall[0]),
            ThreeMeasureElement.face(wall[3]),
            "build-up ",
        ),
        // the clearance from the second conduit to the inside of the lining: 152 - 120 = 32,
        // which is written down nowhere in the geometry
        ThreeMeasurement(
            ThreeMeasureElement.segment(120.0, 520.0, 80.0, 120.0, 520.0, 1720.0),
            ThreeMeasureElement.face(wall[3]),
            "clear ",
        ),
    ],
)

/*
And because the explosion is a PARAMETER rather than a literal you retype, the
box can drive it. Uncomment any of these and re-run -- no rebuild of the
geometry, just a new question:

view.explode(700.0)                                  // pull it apart
view.explodeAlong(0.0, 0.0, 1.0, 500.0)              // ...along z instead
view.section(0.0, 0.0, 1.0, fraction = 0.55)         // cut it
view.clearSection()
view.measureFaces(wall[1], wall[2], "cavity ")       // one more dimension
view.clearMeasurements()
*/

println("wall: ${view.inspector().groups.size} assembly groups, ${view.inspector().measurements.size} dimensions")
println("drag the explode slider; press the ruler and click two things")
```

### Callbacks: `onClick` and `hoverColor`

`FLine` can also be interactive without being editable. If you set `onClick`, Field registers a callback for that line. If you set `hoverColor`, the line brightens or changes color when the pointer moves over it.

The callback receives an `FLineIntersection`, a record of what was clicked: which line, which part of it (a node, a segment, or the inside of a closed shape), and where. Most callbacks only need `closestVertexIndex` or `label`:

```diffstatic {data-lang=kotlin}
:::static
enum class FLineHitKind {
    POINT,
    EDGE,
    FACE,
    UNKNOWN,
}

data class FLineIntersection(
    val closestVertexIndex: Int,
    val position: Vec3,
    val kind: FLineHitKind = FLineHitKind.UNKNOWN,
    val lineIndex: Int = -1, // which line of the ones you drew
    val label: String? = null, // that line's FLine.label
    val nodeIndex: Int = -1, // the node that IS the element
    val subPathIndex: Int = -1,
    val elementIndex: Int = -1, // edge 0, 1, 2... / face 0, 1...
    val u: Double = Double.NaN, // along the edge, or across the face
    val v: Double = Double.NaN, // up the face
    val onElement: Vec3? = null, // the point on the element, z included
)

enum class FLineFaceCoordinates {
    NONE,
    BILINEAR,
    BOUNDING_BOX,
}

var FLine.onClick: ((FLineIntersection) -> Unit)?
var FLine.hoverColor: Vec4?
var FLine.label: String?
```

This works in both the 2D `lines(...)` renderer and the Three.js `threeLines(...)` renderer.

#### 2D callbacks

This draws a triangle and a closed curve. Hover over either to see it brighten, and click it to print its name and the nearest vertex below the drawing.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/callbacks_2d.png" wait="1.0" capture="box" open-outputs="true" w="1200" embed=true name="fline-callbacks-2d"}
:::static
val status: (String) -> Unit = { message ->
    markdown("callback-log", "2D callback: ${message.md}")
}

status("click a shape")

val triangle = fline {
    moveTo(70, 250)
    lineTo(200, 40)
    lineTo(330, 250)
    close()
    filled = true
    stroked = true
    thickness = 1.5
    color = vec(1.0, 0.63, 0.24, 0.30)
    hoverColor = vec(1.0, 0.82, 0.42, 0.92)
    onClick = { hit -> status("triangle @ ${hit.closestVertexIndex}") }
}

val blob = fline {
    moveTo(420, 150)
    cubicTo(470, 30, 620, 40, 650, 150)
    cubicTo(620, 290, 470, 300, 420, 150)
    close()
    filled = true
    stroked = true
    thickness = 1.5
    color = vec(0.34, 0.88, 1.0, 0.24)
    hoverColor = vec(0.48, 1.0, 1.0, 0.92)
    onClick = { hit -> status("blob @ ${hit.closestVertexIndex}") }
}

lines(triangle, blob, channel = "callbacks2d", w = 760.0, h = 340.0, fitToSize = true)
```

In practice this is useful for picking diagram elements, selecting generated forms, or turning a sketch into a tiny control surface without writing separate HTML.

#### 3D callbacks

This stacks three rings at different depths in the Three.js viewer. Orbit the view, then click a ring to print which one you hit.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/callbacks_3d.png" wait="1.0" capture="box" open-outputs="true" w="1200" name="fline-callbacks-3d" embed=true}
:::static
val status: (String) -> Unit = { message ->
    markdown("callback-log-3d", "3D callback: ${message.md}")
}

status("orbit, hover, then click")

fun ring(radius: Double, z: Double, color: Vec4, hover: Vec4, name: String): FLine = fline {
    val steps = 72
    breakNext()
    for (i in 0..steps) {
        val t = i / steps.toDouble() * Math.PI * 2.0
        val p = vec(Math.cos(t) * radius, Math.sin(t) * radius, z)
        lineTo(p)
    }
    close()
    thickness = 1.0
    this.color = color
    hoverColor = hover
    onClick = { hit -> status("$name @ ${hit.closestVertexIndex}") }
}

val stack = [
    ring(90.0, -80.0, vec(1.0, 0.58, 0.22, 0.70), vec(1.0, 0.82, 0.42, 1.0), "front ring"),
    ring(130.0, 0.0, vec(0.42, 0.92, 1.0, 0.70), vec(0.72, 1.0, 1.0, 1.0), "middle ring"),
    ring(170.0, 90.0, vec(0.74, 0.60, 1.0, 0.70), vec(0.92, 0.82, 1.0, 1.0), "back ring"),
]

threeLines(stack, channel = "callbacks3d", height = 430, editable = false)
```

The 3D version is the same idea, just with ray-picking instead of SVG hit testing. That makes it useful for picking generated layers, debugging spatial structures, or attaching lightweight behavior to procedural geometry.

#### Where on the element you clicked

Both renderers fill in the whole `FLineIntersection`. Past `closestVertexIndex` and `position` it says
*where* on the element you clicked: `u` runs along a segment (for a cubic, the curve parameter), and
`(u, v)` runs across a face. `onElement` is the point on the element itself rather than under the
pointer, so its `z` is interpolated along the element: a 3D line drawn into the flat 2D output still
reports a depth. Every field past `position` is defaulted, so a two-field callback still compiles.

Two cautions before you read a number off it. `u` on a **cubic** is the Bézier parameter, not
arc length, and on a curve whose control points crowd its start the two can be far apart: `u = 0.5`
can sit well short of halfway along. And `(u, v)` means different things on different faces, so the
record's `faceCoordinates` says which. It is `BILINEAR` for a four-corner face, where `(u, v)` is a
position on that panel (Field checks the solve, and falls back if it fails); `BOUNDING_BOX` for any
other face, where it is a position in the face's bounding box; and `NONE` (with `NaN`) for a face with
no plane.

`lineIndex` and `label` let **one** closure serve a whole figure instead of one closure per
part. `Box.inspect(lines)` is that pattern packaged: it renders exactly what `lines(...)` renders and
names whatever you click. The [`fline_hit_records`](agent_transcripts.md#fline_hit_records) starting
point is a wall of panels to try it on.

### Keyed lines that morph: `key`, `caption` and `transition`

Give a line a `key` and it keeps its identity from one `lines(...)` display to the next, wherever it sits
in the list. Pass `transition` (in seconds) and the viewer morphs each keyed line from where it was to
where it is now. Points and colours glide, and so do captions. A key that is new fades in, and a key that
has gone fades out. A `caption` is a `LineCaption`: text drawn with the line, in its coordinates, cheap
enough to put on hundreds of shapes.

These five bars shuffle whenever you click one:

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/keyed_morph.png" wait="1.0" capture="box" open-outputs="true" w="1200" embed=true alt="Five blue bars named alpha, beta, gamma, delta and epsilon, each name written in white near the top of its bar"}
var order = ["alpha", "beta", "gamma", "delta", "epsilon"]

fun draw() {
    val bars = order.mapIndexed { i, name ->
        val x = 20.0 + i * 110.0
        val height = 60.0 + name.length * 28.0
        fline {
            moveTo(x, 300.0)
            lineTo(x + 90.0, 300.0)
            lineTo(x + 90.0, 300.0 - height)
            lineTo(x, 300.0 - height)
            close()
            filled = true
            color = vec(0.35, 0.68, 0.92, 0.85)
            hoverColor = vec(0.55, 0.82, 1.0, 1.0)
            key = name
            caption = LineCaption(
                name,
                x + 45.0,
                310.0 - height,
                size = 14.0,
                color = vec(1.0, 1.0, 1.0, 1.0),
                anchor = "middle",
            )
            onClick = { _ ->
                order = order.shuffled()
                draw()
            }
        }
    }
    lines(bars, channel = "morph", w = 600.0, h = 340.0, transition = 0.6)
}

draw()
```

An update that arrives mid-morph starts from wherever the drawing is at that moment. So a `loop { }` can
redraw every frame with a short `transition`, or with none.

You can make these lines respond to the pointer, too. `tooltip` gives a line a browser tooltip. `onHover` is called when the
pointer enters or leaves the line. On a figure with thousands of clickable shapes, `pickDetail = false`
sends only where a click landed, its `key` and its `lineIndex`, not which segment was hit, which keeps the
drawing small. `lines(..., onView = { view -> ... })` hears where the user has panned and zoomed to, in the
lines' own coordinates, so a drawing can add detail where it is being looked at. The
[treemap](treemaps.md) is built from all of these.

## Styling: `color`, `stroked`, `filled`, `pointed`

`FLine` geometry (where the points are) is separate from `FLine` styling (how it’s drawn). You’ll use these properties constantly:

```diffstatic {data-lang=kotlin}
:::static
// from afield.graphics.render.StandardDrawing
var FLine.color: Vec4
var FLine.thickness: Double
var FLine.filled: Boolean
var FLine.stroked: Boolean
var FLine.pointed: Boolean

var FLine.pointSize: Double
var FLine.Node.pointSize: Double
```

`color` is RGBA in [sRGB](https://en.wikipedia.org/wiki/SRGB) (`vec(r,g,b,a)` with numbers between 0 and 1). Setting `stroked` to true draws the outline (the default), `filled` fills closed shapes (not the default), and `pointed` draws a dot at every node (useful for debugging, or for
[particle systems](physics.md#the-debug-view-draws-what-the-solver-holds), whose debug view is built
out of exactly this).

```diffstatic_runner {data-lang=kotlin screenshot="assets/styling_color_stroked_filled_pointed.png" embed=true}
:::static
val shape = fline {
    moveTo(60, 60)
    cubicTo(120, 20, 300, 240, 360, 180)
    lineTo(360, 240)
    lineTo(60, 240)
    close()
}

val strokedOnly = shape.copy().apply {
    stroked = true
    filled = false
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

val filledOnly = shape.copy().apply {
    stroked = false
    filled = true
    color = vec(0.4, 1.0, 0.6, 0.25)
}

val debugPoints = shape.copy().apply {
    stroked = false
    filled = false
    pointed = true
    pointSize = 4.0
    color = vec(1.0, 0.5, 0.2, 1.0)
}

// side by side: each property alone, then all three together
lines(
    strokedOnly,
    filledOnly + vec(400, 0),
    debugPoints + vec(800, 0),
    filledOnly + vec(1200, 0),
    strokedOnly + vec(1200, 0),
    debugPoints + vec(1200, 0),
    w = 1000.0,
    h = 260.0,
    fitToSize = true,
)
```

Left to right: `stroked` alone, `filled` alone, `pointed` alone, and all three drawn together.

## Building paths: `moveTo`, `lineTo`, `cubicTo`, `close`

These four calls are the core of `FLine`: you `moveTo` to place the pen, then add segments (`lineTo` / `cubicTo`), and optionally `close()` to seal a shape. Most other helpers ultimately build on these four calls.

### `moveTo(...)` overloads

Moves the pen without drawing; starts a new subpath when followed by segments.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.moveTo(x: Number, y: Number, z: Number = 0): FLine.Node
fun FLine.moveTo(v: Vec3): FLine.Node
fun FLine.moveTo(v: Vec2): FLine.Node
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/moveto_overloads.png" embed=true}
:::static
val a = vec(50, 50)
val b = vec(350, 200)

val f = fline {
    moveTo(a) // Vec2
    lineTo(b.x, b.y) // Numbers

    thickness = 1.0
    color = vec(0.9, 0.9, 1.0, 1.0)
}

lines(f, w = 400.0, h = 250.0, fitToSize = true)
```

### `lineTo(...)` overloads

Adds a straight segment from the current point to the new point. Equivalent to `.moveTo( ... )` if there isn't a current point.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.lineTo(x: Number, y: Number, z: Number = 0): FLine.Node
fun FLine.lineTo(v: Vec3): FLine.Node
fun FLine.lineTo(v: Vec2): FLine.Node
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/lineto_overloads.png" embed=true}
:::static
val poly = fline {
    moveTo(50, 50)
    lineTo(350, 50)
    lineTo(350, 200)
    lineTo(50, 200)
    close()

    stroked = true
    filled = true
    thickness = 3.0
    color = vec(0.2, 0.9, 0.6, 0.35)
}

lines(poly, w = 420.0, h = 260.0, fitToSize = true)
```

### `cubicTo(...)` (Bézier curves)

Adds a cubic [Bézier curve](https://en.wikipedia.org/wiki/B%C3%A9zier_curve) segment (two control points plus an end point). Most smooth vector shapes are made of cubics.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.cubicTo(
    x0: Number,
    y0: Number,
    z0: Number = 0,
    x1: Number,
    y1: Number,
    z1: Number = 0,
    x: Number,
    y: Number,
    z: Number = 0,
): FLine.Node

fun FLine.cubicTo(x0: Number, y0: Number, x1: Number, y1: Number, x: Number, y: Number): FLine.Node
fun FLine.cubicTo(v0: Vec3, v1: Vec3, v: Vec3): FLine.Node
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/cubicto_bezier_curves.png" embed=true}
:::static
// We'll draw the curve AND its control handles.
val p0 = vec(50, 160)
val c1 = vec(150, 20)
val c2 = vec(250, 300)
val p3 = vec(350, 160)

val curve = fline {
    moveTo(p0)
    cubicTo(c1.v3, c2.v3, p3.v3)
    thickness = 5.0
    color = vec(1.0, 0.8, 0.2, 1.0)
}

// The "handle lines" show how tangents are determined.
val handles = [
    seg(p0, c1, pointed = false, color = vec(1.0, 1.0, 1.0, 0.35)).apply { thickness = 2.0 },
    seg(p3, c2, pointed = false, color = vec(1.0, 1.0, 1.0, 0.35)).apply { thickness = 2.0 },
]

// Dots for endpoints and control points.
fun dot(p: Vec2, color: Vec4) = fline {
    moveTo(p.x, p.y)
    lineTo(p.x + 0.001, p.y + 0.001)
    pointed = true
    pointSize = 4.5
    stroked = false
    filled = true
    this.color = color
}

val pts = [
    dot(p0, vec(1.0, 1.0, 1.0, 1.0)),
    dot(p3, vec(1.0, 1.0, 1.0, 1.0)),
    dot(c1, vec(0.4, 1.0, 0.6, 1.0)),
    dot(c2, vec(0.4, 1.0, 0.6, 1.0)),
]

val curveLines: List<FLine> = [curve]
lines(handles + curveLines + pts, w = 420.0, h = 320.0, fitToSize = true)
```

### `close()`

Closes the current subpath by drawing a segment back to the last `moveTo`.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.close(): FLine.Node
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/close.png" embed=true}
:::static
val tri = fline {
    moveTo(200, 40)
    lineTo(360, 240)
    lineTo(40, 240)
    close()

    filled = true
    stroked = true
    thickness = 2.0
    color = vec(0.9, 0.4, 0.9, 0.35)
}

lines(tri, w = 420.0, h = 300.0, fitToSize = true)
```

## Terser construction: pen operators, literals, and the `data` mini-language

For quick sketches, you can also use a shorter vocabulary. These forms build the same path
instructions as `moveTo`, `lineTo` and `cubicTo`, so you can mix them freely.

```diffstatic {data-lang=kotlin}
:::static
/*
1) FLine.of — a polyline through the points (first point -> moveTo, the
   rest -> lineTo). Elements may be a mix of Number runs, Vec2 and Vec3.
*/
val poly = FLine.of(vec(0, 0), vec(1, 0), vec(1, 1))
val square = FLine.of(0, 0, 1, 0, 1, 1, 0, 1)

// 2) Pen operators — MEMBERS of FLine, so they only light up when an FLine is the
//    receiver, i.e. inside `fline { }`, `copy { }`. `-v` draws, `+v` lifts the pen.
operator fun Vec3.unaryMinus(): FLine // -v : lineTo (a dash looks like a segment); moveTo if the line is empty
operator fun Vec2.unaryMinus(): FLine
operator fun Vec3.unaryPlus(): FLine // +v : moveTo — pen up, start a new subpath
operator fun Vec2.unaryPlus(): FLine

// 3) A segment as a range, plus point/line appends
operator fun Vec3.rangeTo(other: Vec3): FLine // vec(a)..vec(b)  == a two-point line
operator fun Vec2.rangeTo(other: Vec2): FLine
operator fun FLine.plusAssign(p: Vec3) // f += vec(...)   appends a lineTo
operator fun FLine.plusAssign(p: Vec2) // (FLine += FLine still concatenates paths)

// 4) Node-scoped styling — style the node you just added, inline
fun FLine.moveTo(v: Vec3, style: FLine.Node.() -> Unit): FLine
fun FLine.lineTo(v: Vec3, style: FLine.Node.() -> Unit): FLine
fun FLine.cubicTo(c1: Vec3, c2: Vec3, to: Vec3, style: FLine.Node.() -> Unit): FLine

// 5) The `data` string mini-language (now variadic — no hand-rolled list)
fun FLine.data(format: String, vararg parameters: Any): FLine
```

The `data` format is a tiny path grammar: `m` moveTo, `l` lineTo, `c` cubicTo (3 points), `s` smoothTo, `z` close, `( )` groups, and a trailing `+` that greedily repeats a group over the remaining points. Parameters are packed into points (a run of numbers becomes `x,y[,z]`; `Vec2`/`Vec3` pass through). So `data("m l+", 0,0, 1,0, 1,1)` is “move to the first point, then line to every point after it”.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/terser_construction.png" embed=true}
:::static
// Pen operators inside fline { }: `-` draws, `+` lifts the pen to a new subpath.
val zig = fline {
    -vec(40, 40) // first point -> promoted to moveTo
    -vec(140, 40) // lineTo
    -vec(140, 140)
    +vec(200, 40) // pen up: a second subpath starts here
    -vec(300, 140)
    thickness = 3.0
    color = vec(0.98, 0.88, 0.28, 1.0)
}

// FLine.of: first point is a moveTo, the rest lineTo.
val tri = FLine.of(vec(60, 220), vec(180, 300), vec(300, 220))
tri.apply {
    close()
    thickness = 2.0
    color = vec(0.4, 1.0, 0.6, 1.0)
}

// `..` makes a segment; `+=` extends it with another point.
val seg = (vec(340, 40)..vec(460, 40)).apply {
    thickness = 2.0
    color = vec(1.0, 0.5, 0.25, 1.0)
}
seg += vec(460, 160)

// The `data` mini-language, driven variadically, with per-node styling on the box.
val box = FLine().data("m l l l z", 340, 200, 460, 200, 460, 300, 340, 300).apply {
    stroked = true
    color = vec(0.34, 0.82, 1.0, 1.0)
}

lines(zig, tri, seg, box, w = 520.0, h = 340.0, fitToSize = true)
```

Because `+` repeats a group over whatever points remain, one short format can stamp a whole pattern. Here `m c+ z` turns a list of points into a flower of cubic petals, with each `c` taking three of them:

```diffstatic_runner {data-lang=kotlin screenshot="assets/bonus_the_tiny_path_mini_language_data_format_parameters.png" embed=true}
:::static
// A little "flower" made from repeated cubic petals.
val f = fline {
    val petalPoints: List<Vec3> = [
        vec(200, 130, 0),

        // Each repetition of `c` consumes 3 points: c1, c2, end.
        vec(260, 40, 0),
        vec(340, 80, 0),
        vec(300, 130, 0),
        vec(340, 180, 0),
        vec(260, 220, 0),
        vec(200, 190, 0),
        vec(140, 220, 0),
        vec(60, 180, 0),
        vec(100, 130, 0),
        vec(60, 80, 0),
        vec(140, 40, 0),
        vec(200, 130, 0),
    ]
    data(format = "m c+ z", parameters = petalPoints)

    filled = true
    stroked = true
    thickness = 3.0
    color = vec(1.0, 0.7, 0.2, 0.35)
}

lines(f, w = 420.0, h = 260.0, fitToSize = true)
```

Node-scoped styling is handy when a single node needs to stand out — for example a colored, larger point at the end of a stroke:

```diffstatic {data-lang=kotlin}
:::static
fline {
    moveTo(vec(0, 0, 0))
    lineTo(vec(100, 0, 0)) {
        color = vec(1, 0.5, 0.2, 1)
        pointSize = 6.0
    }
    pointed = true
}
```

A note on scope: the `+`/`-` pen operators and the `style`-lambda overloads only resolve when an `FLine` is the receiver, which in practice means inside `fline { }` (or `copy { }`). `FLine.of`, `..`, and `+=` work anywhere.

## Multiple subpaths: `breakNext()` and `pieces()`

One `FLine` can contain several separate strokes, each beginning with a `moveTo`. Use `breakNext`
to start another stroke while building a line, or `pieces` to split an existing line into separate
FLines.

### `breakNext()`

Forces the next segment call (`lineTo`, `cubicTo`) to start a new subpath (internally inserts a `moveTo`). Use it to build an FLine out of several separate strokes.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.breakNext()
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/breaknext.png" embed=true}
:::static
val f = fline {
    moveTo(50, 50)
    lineTo(350, 50)

    breakNext()
    lineTo(50, 200) // starts a new subpath
    lineTo(350, 200)

    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

lines(f, w = 420.0, h = 260.0, fitToSize = true)
```

### `pieces()`

Splits an `FLine` into separate `FLine`s at each `moveTo`.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.pieces(): List<FLine>
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/pieces.png" embed=true}
:::static
val f = fline {
    moveTo(50, 50)
    lineTo(350, 50)

    moveTo(50, 200)
    lineTo(350, 200)

    thickness = 5.0
    color = vec(0.7, 0.9, 1.0, 1.0)
}

// Each piece is its own FLine; colour them separately to show the split.
val colors = [vec(1.0, 0.5, 0.25, 1.0), vec(0.4, 1.0, 0.6, 1.0)]
val ps = f.pieces().mapIndexed { i, p -> p.apply { color = colors[i % colors.size] } }
lines(ps, w = 420.0, h = 260.0, fitToSize = true)
```

## Copying and transforms

These are the everyday tools for reusing a shape without rebuilding it: `copy()` duplicates geometry, `transform {}` maps every node through a function, and the operator overloads (`+`, `*`, etc.) make common transforms concise.

### `copy()` and `transform(...)`

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.copy(): FLine` | Returns a new line with copied nodes and properties. |
| `fun FLine.transform(by: (Vec3) -> Vec3): FLine` | Returns a new line by applying `by` to every stored point, including Bézier control points. The original geometry is unchanged and drawing properties are copied. |

</div>

`copy()` duplicates the geometry. `transform` maps every control point through a function (translate, scale, warp, …).

```diffstatic_runner {data-lang=kotlin screenshot="assets/copy_and_transform.png" embed=true}
:::static
val base = fline {
    moveTo(60, 60)
    cubicTo(120, 20, 240, 200, 320, 140)
    thickness = 2.0
    color = vec(1.0, 1.0, 1.0, 0.35)
    pointed = true
    pointSize = 3.0
}

// Every stored point, control points included, goes through the function:
// here each one moves 60 down and spreads 20% wider.
val moved =
    base
        .transform { p -> vec(p.x * 1.2f, p.y + 60, p.z) }
        .apply {
            thickness = 4.0
            color = vec(1.0, 0.4, 0.4, 1.0)
        }

lines(base, moved, w = 420.0, h = 260.0, fitToSize = true)
```

### Operator transforms: `+`, `-`, `*`

These are convenience transforms: translate (`+`/`-`), scale (`*` with a `Number` or `Vec3`), and rotate (`*` with a `Quat`).

```diffstatic {data-lang=kotlin}
:::static
operator fun FLine.plus(n: Vec3): FLine
operator fun FLine.minus(n: Vec3): FLine
operator fun FLine.times(n: Vec3): FLine
operator fun FLine.times(n: Quat): FLine
operator fun FLine.times(n: Number): FLine

operator fun List<FLine>.plus(offset: Vec3): List<FLine>
operator fun List<FLine>.times(scale: Number): List<FLine>
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/operator_transforms.png" embed=true}
:::static
val square = fline {
    rect(0, 0, 100, 100)
    thickness = 3.0
    filled = true
    color = vec(0.3, 0.8, 1.0, 0.35)
}

val a = square + vec(20, 60, 0) // moved only
val b = ((square * 1.4) + vec(150, 40, 0)).apply { color = vec(0.4, 1.0, 0.6, 0.35) } // scaled 1.4x, then moved
val c = ((square * 0.7) + vec(320, 75, 0)).apply { color = vec(1.0, 0.7, 0.2, 0.35) } // scaled 0.7x, then moved

lines(a, b, c, w = 420.0, h = 260.0, fitToSize = true)
```

## Quick path construction helpers

When you already have points (samples, mouse input, a polyline) or you want a specific primitive (like an arc), these helpers get you to an `FLine` quickly and readably.

### Polylines: `polylineFrom(...)` and `byAppendingPolyline(...)`

Builds a line strip from points. Great for samples, plots, and quick geometry.

```diffstatic {data-lang=kotlin}
:::static
fun polylineFrom(points: List<Vec3>, closed: Boolean = false): FLine
fun polylineFrom(points: List<Vec2>, z: Number = 0, closed: Boolean = false): FLine

fun FLine.byAppendingPolyline(points: Iterable<Vec3>, closed: Boolean = false): FLine
fun FLine.byAppendingPolyline(points: Iterable<Vec2>, z: Number = 0, closed: Boolean = false): FLine
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/polylines_polylinefrom_and_byappendingpolyline.png" embed=true}
:::static
val pts =
    (0..80).map { i ->
        val x = 20 + i * 5
        val y = 120 + 60 * sin(i * 0.2)
        vec(x, y)
    }

val wave = polylineFrom(pts, closed = false).apply {
    thickness = 3.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

lines(wave, w = 420.0, h = 260.0, fitToSize = true)
```

### Arrows: `arrow(...)`

`arrow(...)` builds a real shaft plus one or two arrowheads, so it reads better in diagrams and annotations than faking direction with a fat point at the end of a line.

```diffstatic {data-lang=kotlin}
:::static
fun arrow(
    x0: Double,
    y0: Double,
    x1: Double,
    y1: Double,
    color: Vec4 = vec(1.0, 1.0, 1.0, 1.0),
    thickness: Double = 2.0,
    headLength: Double = Double.NaN,
    headWidth: Double = Double.NaN,
    startHead: Boolean = false,
    endHead: Boolean = true,
): FLine

fun arrow(
    from: Vec2,
    to: Vec2,
    color: Vec4 = vec(1.0, 1.0, 1.0, 1.0),
    thickness: Double = 2.0,
    headLength: Double = Double.NaN,
    headWidth: Double = Double.NaN,
    startHead: Boolean = false,
    endHead: Boolean = true,
): FLine
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/arrows_arrow.png" embed=true}
:::static
fun card(x: Double, y: Double, tint: Vec4) = fline {
    rect(x, y, 72, 54)
    filled = true
    stroked = true
    thickness = 2.0
    color = tint
}

val left = card(24.0, 102.0, vec(0.32, 0.84, 1.0, 0.18))
val top = card(174.0, 42.0, vec(1.0, 0.72, 0.24, 0.18))
val right = card(324.0, 152.0, vec(0.48, 1.0, 0.66, 0.18))

val flow = arrow(
    96.0,
    129.0,
    174.0,
    69.0,
    color = vec(0.92, 0.96, 1.0, 0.95),
    thickness = 3.0,
)

val feedback = arrow(
    vec(246.0, 69.0),
    vec(324.0, 179.0),
    color = vec(1.0, 0.72, 0.24, 0.95),
    thickness = 4.0,
    headLength = 22.0,
    headWidth = 16.0,
)

val sync = arrow(
    vec(324.0, 194.0),
    vec(96.0, 144.0),
    color = vec(0.46, 1.0, 0.72, 0.92),
    thickness = 2.6,
    headLength = 16.0,
    headWidth = 12.0,
    startHead = true,
    endHead = true,
)

lines(left, top, right, flow, feedback, sync, w = 420.0, h = 260.0, fitToSize = true)
```

### Smooth polylines: cubic splines

This turns a list of points into a smooth cubic spline ([Catmull–Rom spline](https://en.wikipedia.org/wiki/Centripetal_Catmull%E2%80%93Rom_spline), approximately). Reach for it first when you have gesture data and want a smooth curve through it.

```diffstatic {data-lang=kotlin}
:::static
fun cubicSplineFrom(points: List<Vec3>, closed: Boolean = false, tension: Float = 1f): FLine
fun cubicSplineFrom(points: List<Vec2>, z: Number = 0, closed: Boolean = false, tension: Float = 1f): FLine
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/smooth_polylines_cubic_splines.png" embed=true}
:::static
val pts2 =
    (0..10).map { i ->
        val x = 40 + i * 34
        val y = 130 + 70 * sin(i * 0.8)
        vec(x, y)
    }

val poly2 = polylineFrom(pts2, closed = false).apply {
    thickness = 2.0
    color = vec(1.0, 1.0, 1.0, 0.25)
    pointed = true
    pointSize = 3.0
}

val spline = cubicSplineFrom(pts2, closed = false, tension = 1f).apply {
    thickness = 5.0
    color = vec(0.7, 0.9, 1.0, 1.0)
}

lines(poly2, spline, w = 420.0, h = 260.0, fitToSize = true)
```

### Incremental smoothing: `smoothTo(...)` and `tcbTo(...)`

You call these builders point-by-point (like `lineTo`), but they try to maintain smooth tangents. `tcbTo` gives you explicit control over the feel of the spline via [Kochanek–Bartels (TCB) spline](https://en.wikipedia.org/wiki/Kochanek%E2%80%93Bartels_spline) parameters.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.smoothTo(endPoint: Vec3, smoothness: Float = 1f): FLine.Node
fun FLine.smoothTo(x: Number, y: Number, z: Number = 0, smoothness: Float = 1f): FLine.Node
fun FLine.smoothTo(v: Vec2, smoothness: Float = 1f): FLine.Node

fun FLine.tcbTo(endPoint: Vec3, tension: Float = 0f, continuity: Float = 0f, bias: Float = 0f): FLine.Node
fun FLine.tcbTo(
    x: Number,
    y: Number,
    z: Number = 0,
    tension: Float = 0f,
    continuity: Float = 0f,
    bias: Float = 0f,
): FLine.Node
fun FLine.tcbTo(v: Vec2, tension: Float = 0f, continuity: Float = 0f, bias: Float = 0f): FLine.Node
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/incremental_smoothing_smoothto_and_tcbto.png" embed=true}
:::static
val s1 = fline {
    moveTo(60, 200)
    smoothTo(120, 60)
    smoothTo(220, 240)
    smoothTo(360, 120)
    thickness = 5.0
    color = vec(1.0, 0.7, 0.2, 0.9)
}

val s2 = fline {
    moveTo(60, 200)
    tcbTo(vec(120, 60), tension = 0.0f, continuity = -0.8f, bias = 0.0f)
    tcbTo(vec(220, 240), tension = 0.0f, continuity = -0.8f, bias = 0.0f)
    tcbTo(vec(360, 120), tension = 0.0f, continuity = -0.8f, bias = 0.0f)
    thickness = 5.0
    color = vec(0.4, 1.0, 0.6, 0.9)
}

// The four points both curves pass through.
val knots = polylineFrom([vec(60, 200), vec(120, 60), vec(220, 240), vec(360, 120)]).apply {
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 0.25)
    pointed = true
    pointSize = 4.0
}

lines(knots, s1, s2, w = 420.0, h = 260.0, fitToSize = true)
```

Negative continuity pulls the green `tcbTo` curve toward a corner at each point; `smoothTo` (orange) stays rounded.

### Curvature-continuous splines: `clothoidSplineFrom(...)`

`cubicSplineFrom` passes through its points, but its curvature jumps at each one. On a shape that should be round, those jumps can show up as slight flats and kinks. `clothoidSplineFrom` keeps the curvature continuous, even at the points it passes through. Try it for lettering, outlines and other shapes where the curve itself is the drawing.

```diffstatic {data-lang=kotlin}
:::static
fun clothoidSplineFrom(
    points: List<Vec2>,
    z: Number = 0,
    closed: Boolean = false,
    samplesPerSegment: Int = 48,
    corners: Collection<Int> = emptyList(),
    startDirection: Vec2? = null,
    endDirection: Vec2? = null,
    weight: Double? = 1.0,
): FLine
fun clothoidSplineFrom(
    points: List<Vec3>,
    closed: Boolean = false,
    samplesPerSegment: Int = 48,
    corners: Collection<Int> = emptyList(),
    startDirection: Vec3? = null,
    endDirection: Vec3? = null,
    planeNormal: Vec3? = vec(0, 0, 1),
    weight: Double? = 1.0,
): FLine

fun FLine.curvatureComb(scale: Double = 2000.0, samples: Int = 120): FLine
fun FLine.curvaturePlot(
    width: Double = 400.0,
    height: Double = 120.0,
    samples: Int = 300,
    maxCurvature: Double? = null,
): FLine
```

Each piece between two points is an [Euler spiral](https://en.wikipedia.org/wiki/Euler_spiral), the curve whose curvature changes at a constant rate along its length. An Euler spiral is fixed by the direction it leaves one point and the direction it arrives at the next, so the spline only has to choose one direction per point. It turns each point's direction until the curvature arriving at the point equals the curvature leaving it. An open spline starts and ends with an arc of a circle.

Two tools make the difference visible on any line. `curvatureComb` draws a tooth along the normal at each sample, as long as the curvature there, and joins the tips; the teeth swap sides where the line changes from turning left to turning right. `curvaturePlot` draws curvature against distance along the line, in a box `width` by `height` with zero on the middle row. A spline from `clothoidSplineFrom` carries its exact curvature, and both tools read that, still correctly after you scale, rotate, move or mirror the line.

The comparison below puts both splines through the same eight points. The plots underneath share one vertical scale. The cubic's curvature (orange) steps at every point; the clothoid's (blue) is a chain of straight runs that meet without steps, and its comb tips run on without a break.

```diffstatic_runner {data-lang=kotlin screenshot="assets/clothoid_spline_vs_cubic.png" embed=true}
:::static
val knots = (0..7).map { i -> vec(40 + i * 50, 130 + 70 * sin(i * 0.9)) }

val cubic = cubicSplineFrom(knots).apply {
    thickness = 3.0
    color = vec(1.0, 0.7, 0.3, 1.0)
}
val clothoid = clothoidSplineFrom(knots).apply {
    thickness = 3.0
    color = vec(0.5, 0.8, 1.0, 1.0)
}

val cubicComb = cubic.curvatureComb(scale = 1500.0).apply { color = vec(1.0, 0.7, 0.3, 0.5) }
val clothoidComb = clothoid.curvatureComb(scale = 1500.0).apply { color = vec(0.5, 0.8, 1.0, 0.5) }

// curvature against distance, cubic above, clothoid below
val cubicPlot = (cubic.curvaturePlot(400.0, 70.0, maxCurvature = 0.05) + vec(20, 240)).apply {
    thickness = 2.0
    color = vec(1.0, 0.7, 0.3, 1.0)
}
val clothoidPlot = (clothoid.curvaturePlot(400.0, 70.0, maxCurvature = 0.05) + vec(20, 320)).apply {
    thickness = 2.0
    color = vec(0.5, 0.8, 1.0, 1.0)
}

val dots = polylineFrom(knots).apply {
    stroked = false
    pointed = true
    pointSize = 2.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

lines(cubicComb, clothoidComb, cubic, clothoid, dots, cubicPlot, clothoidPlot, w = 420.0, h = 400.0, fitToSize = true)
```

Points on a circle give back the circle: every piece is then an arc with the same curvature, and the comb's tips form a second, larger circle. Seven unevenly spaced points on a radius-100 circle, closed:

```diffstatic_runner {data-lang=kotlin screenshot="assets/clothoid_spline_circle.png" embed=true}
:::static
val knots =
    (0 until 7).map { i ->
        val a = 2 * PI * i / 7 + 0.3 * sin(i * 1.7)
        vec(200 + 100 * cos(a), 150 + 100 * sin(a))
    }

val round = clothoidSplineFrom(knots, closed = true).apply {
    thickness = 3.0
    color = vec(0.5, 0.8, 1.0, 1.0)
}
val cubic = cubicSplineFrom(knots, closed = true).apply {
    thickness = 1.5
    color = vec(1.0, 0.7, 0.3, 0.9)
}
val comb = round.curvatureComb(scale = 2000.0, samples = 140).apply { color = vec(0.5, 0.8, 1.0, 0.4) }

lines(comb, cubic, round, w = 420.0, h = 320.0, fitToSize = true)
```

The thin orange cubic through the same points bulges between them. On a closed shape of your own, the clothoid spline gives the round version: curvature peaks only near the points, and each piece turns from left to right at most once.

```diffstatic_runner {data-lang=kotlin screenshot="assets/clothoid_spline_closed_shape.png" embed=true}
:::static
val knots = [vec(60, 80), vec(200, 40), vec(330, 110), vec(300, 240), vec(170, 200), vec(80, 260)]

val shape = clothoidSplineFrom(knots, closed = true).apply {
    thickness = 3.0
    color = vec(0.5, 0.8, 1.0, 1.0)
}
val fill = shape.copy().apply {
    stroked = false
    filled = true
    color = vec(0.5, 0.8, 1.0, 0.15)
}
val comb = shape.curvatureComb(scale = 1200.0, samples = 200).apply { color = vec(1.0, 1.0, 1.0, 0.35) }
val dots = polylineFrom(knots).apply {
    stroked = false
    pointed = true
    pointSize = 2.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

lines(fill, comb, shape, dots, w = 420.0, h = 320.0, fitToSize = true)
```

#### Corners: `corners = ...`

Letters and outlines mix smooth stretches with corners. Pass the indices of the corner points as `corners` and the curve may change direction there; each stretch between corners is solved on its own, starting and ending in an arc of a circle, and two corners next to each other are joined by a straight line. A closed shape with corners starts at its first corner.

The "D" below is one call: points 0 and 1 are the corners at the bottom and top of the straight back, and the bowl runs smoothly through the other three. The "S" is open, with no corners, and its ends are left free.

```diffstatic_runner {data-lang=kotlin screenshot="assets/clothoid_spline_corners.png" embed=true}
:::static
val d = clothoidSplineFrom(
    [vec(40, 280), vec(40, 40), vec(130, 50), vec(190, 160), vec(130, 270)],
    closed = true,
    corners = [0, 1],
).apply {
    thickness = 4.0
    color = vec(0.5, 0.8, 1.0, 1.0)
}
val s = clothoidSplineFrom(
    [vec(370, 70), vec(300, 40), vec(250, 100), vec(320, 160), vec(370, 230), vec(310, 280), vec(240, 250)],
).apply {
    thickness = 4.0
    color = vec(1.0, 0.7, 0.3, 1.0)
}
val dComb = d.curvatureComb(scale = 800.0, samples = 160).apply { color = vec(1.0, 1.0, 1.0, 0.35) }
val sComb = s.curvatureComb(scale = 800.0, samples = 160).apply { color = vec(1.0, 1.0, 1.0, 0.35) }

lines(dComb, sComb, d, s, w = 420.0, h = 320.0, fitToSize = true)
```

#### Fixed end directions: `startDirection`, `endDirection`

An open spline normally ends in an arc, leaving the direction at its ends to the solve. To join the spline to something else without a kink, give the direction it should leave its first point (`startDirection`) or arrive at its last (`endDirection`). The rest of the spline stays curvature-continuous; at a fixed end the direction matches, but the curvature need not.

Here a spline picks up the white straight line coming in from the left and hands over to the one going down to the right; `endDirection` is the direction of that second line, from its first point to its last.

```diffstatic_runner {data-lang=kotlin screenshot="assets/clothoid_spline_end_directions.png" embed=true}
:::static
val knots = [vec(100, 200), vec(180, 80), vec(260, 60), vec(330, 140)]

val free = clothoidSplineFrom(knots).apply {
    thickness = 1.5
    color = vec(1.0, 0.7, 0.3, 0.9)
}
val joined = clothoidSplineFrom(knots, startDirection = vec(1, 0), endDirection = vec(70, 140)).apply {
    thickness = 3.0
    color = vec(0.5, 0.8, 1.0, 1.0)
}

// the straight lines the spline joins
val leadIn = polylineFrom([vec(20, 200), vec(100, 200)]).apply { thickness = 3.0 }
val leadOut = polylineFrom([vec(330, 140), vec(400, 280)]).apply { thickness = 3.0 }

lines(leadIn, leadOut, free, joined, w = 420.0, h = 320.0, fitToSize = true)
```

The thin orange spline through the same points, with free ends, meets both straights at an angle.

#### Heights and other planes: 3D points, `planeNormal`

Give the points different Z values and the spline climbs between them. It is solved in the XY plane, where it is exactly the flat spline through the same points, and each point's height is carried along a smooth curve against distance travelled. The result passes through every point and its curvature stays continuous in 3D, so points on a helix give back that helix.

The picture views a winding, climbing path from above and to the side. The grey line on the ground is the flat spline through the same points; the orange posts are the points' heights.

```diffstatic_runner {data-lang=kotlin screenshot="assets/clothoid_spline_heights.png" embed=true}
:::static
// a path that climbs as it winds: x and y on the ground, z up
val knots = [
    vec(0, 0, 0),
    vec(140, -30, 10),
    vec(240, 40, 30),
    vec(220, 150, 50),
    vec(100, 180, 60),
    vec(20, 120, 75),
    vec(70, 60, 95),
    vec(170, 80, 120),
]
val path = clothoidSplineFrom(knots, samplesPerSegment = 64)
// its shadow on the ground is the flat spline through the same points
val shadow = clothoidSplineFrom(knots.map { vec(it.x, it.y, 0) }, samplesPerSegment = 64)

// a slanted view from above and to the side: x across, y going back, z up
fun view(p: Vec3) = vec(p.x + 0.3 * p.y, 240 - 0.6 * p.y - p.z, 0)

val drawnPath =
    path
        .transform { view(it) }
        .apply {
            thickness = 3.0
            color = vec(0.5, 0.8, 1.0, 1.0)
        }
val drawnShadow =
    shadow
        .transform { view(it) }
        .apply {
            thickness = 1.5
            color = vec(1.0, 1.0, 1.0, 0.35)
        }
val posts = knots.map { k ->
    polylineFrom([view(vec(k.x, k.y, 0)), view(k)]).apply { color = vec(1.0, 0.7, 0.3, 0.8) }
}

val curves: List<FLine> = [drawnShadow, drawnPath]
lines(posts + curves, w = 420.0, h = 320.0, fitToSize = true)
```

A 3D `startDirection` or `endDirection` sets the climb at that end as well as the heading: `vec(1, 0, 1)` leaves along X rising at 45 degrees.

`planeNormal` picks a different plane to solve in, with heights measured along that normal: `vec(0, 1, 0)` treats Y as up. `planeNormal = null` fits the plane to the points, which suits a nearly flat curve drawn in space, such as a stroke from a VR controller; seven points on a tilted circle give back that circle. `curvatureComb` and `curvaturePlot` read the line from above (plan curvature in XY), so they are for splines solved in the XY plane.

#### Many points

The time the solve takes grows in proportion to the number of points, so a spline through hundreds of them, such as a traced outline or a stroke read back from the drawing layer, is cheap: a closed spline through 600 points takes about a fifth of a second, and through 5,000 a second or two. Most of that is fitting the pieces, so a lower `samplesPerSegment` saves drawing time but not solving time.

The solve can fail where the curve has to double back on itself between neighbouring points, as in a path that runs out and back along nearly the same line, or a zigzag with tall, narrow teeth. That stretch is then drawn as `cubicSplineFrom` would draw it, and the comb and plot measure it from its shape. A corner at each sharp turn usually fixes it.

#### Sharper turns at the points: `weight = ...`

With the default `weight = 1.0`, curvature changes at a steady rate along each piece. Below 1, each piece keeps its curvature close to its gentler end for most of its length and changes it quickly next to the point that needs the sharper turn. The curvature still runs one way between two points, so a piece still turns from left to right at most once, its sharpest curvature is at one of its points, and points on a circle still give the circle. `weight` runs from 1 down to 0.1; 0.5 is a good first try, and `null` picks one per piece (below).

The same five points of a lopsided drop are drawn below at weights 1, 0.5 and 0.3, with a three-times enlargement of the lower right in the box and each curvature plot underneath on one shared scale (the tight end runs off the top). At weight 1 (blue) the plot is straight runs, and the long sides bulge out past the other two curves on their way into the tight end. As the weight drops, each run stays flat longer and bends into the point at its higher end, and the long sides stay closer to straight.

```diffstatic_runner {data-lang=kotlin screenshot="assets/clothoid_spline_weights.png" embed=true}
:::static
val knots = [vec(0, 50), vec(150, 0), vec(260, 40), vec(270, 70), vec(150, 110)]

val weights = [1.0, 0.5, 0.3]
val colors = [vec(0.5, 0.8, 1.0, 1.0), vec(1.0, 0.7, 0.3, 1.0), vec(1.0, 0.45, 0.6, 1.0)]

val curves = weights.indices.map { i ->
    clothoidSplineFrom(knots, closed = true, weight = weights[i]).apply {
        thickness = 1.5
        color = colors[i]
    }
}

// the lower right, enlarged three times: the drawn points inside a 70-unit window round (205, 100)
val centre = vec(205, 100)
fun enlarge(line: FLine): FLine {
    val inside = line.nodes.mapNotNull { it.toOrNull }.filter { abs(it.x - centre.x) < 35 && abs(it.y - centre.y) < 35 }
    return polylineFrom(inside.map { vec(400 + 3 * (it.x - centre.x), 55 + 3 * (it.y - centre.y)) })
}
val enlarged = curves.indices.map { i ->
    enlarge(curves[i]).apply {
        thickness = 2.0
        color = colors[i]
    }
}
val frame = polylineFrom([vec(295, -50), vec(505, -50), vec(505, 160), vec(295, 160), vec(295, -50)]).apply {
    color = vec(1.0, 1.0, 1.0, 0.3)
}

// curvature against distance, one row per weight, all on one scale
val plots = curves.indices.map { i ->
    (curves[i].curvaturePlot(500.0, 60.0, maxCurvature = 0.03) + vec(0, 180 + i * 70)).apply {
        thickness = 2.0
        color = colors[i]
    }
}
val dots = polylineFrom(knots).apply {
    stroked = false
    pointed = true
    pointSize = 2.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

lines(curves + enlarged + plots + frame + dots, w = 420.0, h = 400.0, fitToSize = true)
```

A lower weight helps most on a round outline with uneven spacing. Through the seven points of the egg below, weight 1 (orange, top) lets the curvature on the long sides run down past zero: in the plot beside it the curve dips under the white zero line twice, and the outline flattens and dents very slightly there, where it should stay round. At weight 0.5 (blue, below) the turn is gathered at the tight end and the curvature stays above zero all the way round.

```diffstatic_runner {data-lang=kotlin screenshot="assets/clothoid_spline_weight_egg.png" embed=true}
:::static
val egg = [vec(0, 0), vec(110, -5), vec(190, 35), vec(190, 65), vec(110, 105), vec(0, 100), vec(-30, 50)]

val euler = clothoidSplineFrom(egg, closed = true).apply {
    thickness = 2.5
    color = vec(1.0, 0.7, 0.3, 1.0)
}
// the same points, moved down so the two outlines sit one above the other
val lower = egg.map { it + vec(0, 200) }
val weighted = clothoidSplineFrom(lower, closed = true, weight = 0.5).apply {
    thickness = 2.5
    color = vec(0.5, 0.8, 1.0, 1.0)
}

val eulerComb = euler.curvatureComb(scale = 900.0, samples = 200).apply { color = vec(1.0, 0.7, 0.3, 0.45) }
val weightedComb = weighted.curvatureComb(scale = 900.0, samples = 200).apply { color = vec(0.5, 0.8, 1.0, 0.45) }
val dots = polylineFrom(egg + lower).apply {
    stroked = false
    pointed = true
    pointSize = 2.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

// beside each egg, its curvature once round from the first point; the white line is zero, and
// the scale is set low so the dip shows (the tight end runs off the top)
val eulerPlot = (euler.curvaturePlot(170.0, 80.0, maxCurvature = 0.01) + vec(240, 10)).apply {
    thickness = 2.0
    color = vec(1.0, 0.7, 0.3, 1.0)
}
val weightedPlot = (weighted.curvaturePlot(170.0, 80.0, maxCurvature = 0.01) + vec(240, 210)).apply {
    thickness = 2.0
    color = vec(0.5, 0.8, 1.0, 1.0)
}
val zeros = [50, 250].map { y -> polylineFrom([vec(240, y), vec(410, y)]).apply { color = vec(1.0, 1.0, 1.0, 0.5) } }

val drawn: List<FLine> = [eulerComb, weightedComb, euler, weighted, dots, eulerPlot, weightedPlot]
lines(zeros + drawn, w = 420.0, h = 340.0, fitToSize = true)
```

`weight = null` chooses a weight for each piece from the directions at its two ends. A piece shaped like a lopsided C, curling tightly at one end and leaving the other almost along its chord, gets a weight as low as 0.3; a symmetric arc, an S-shaped piece or a straight one keeps weight 1. So on the egg the long sides are drawn with low weights, while a wave like the one at the top of this section comes out almost exactly as at weight 1. This rule is our own: S9 also chooses its weights from the end directions, but its rule is not published.

#### Compared with Hobby's spline: `hobbySplineFrom(...)`

```diffstatic {data-lang=kotlin}
:::static
fun hobbySplineFrom(points: List<Vec2>, z: Number = 0, closed: Boolean = false): FLine
```

John Hobby's spline is the one METAFONT and MetaPost draw. It also chooses one direction per point so that curvature matches across the point, but it matches an approximation of curvature that is only accurate for gentle turns. In return it solves for the directions in one step and draws each piece as a cubic Bézier, a form that fonts and plotters take directly. On the egg, Hobby's spline (orange, top) and `clothoidSplineFrom(..., weight = null)` (blue, below) look alike, and so do their curvature plots, drawn beside them on one scale. The difference is in the detail: Hobby's curvature has small steps and ripples at the points, while the clothoid's is made of smooth runs that meet without a step. For a drawing that ends up as Béziers, Hobby's spline is the simpler choice; where the curvature itself matters, use the clothoid.

```diffstatic_runner {data-lang=kotlin screenshot="assets/clothoid_spline_vs_hobby.png" embed=true}
:::static
val egg = [vec(0, 0), vec(110, -5), vec(190, 35), vec(190, 65), vec(110, 105), vec(0, 100), vec(-30, 50)]
val lower = egg.map { it + vec(0, 200) }

val hobby = hobbySplineFrom(egg, closed = true).apply {
    thickness = 2.5
    color = vec(1.0, 0.7, 0.3, 1.0)
}
val clothoid = clothoidSplineFrom(lower, closed = true, weight = null).apply {
    thickness = 2.5
    color = vec(0.5, 0.8, 1.0, 1.0)
}

val hobbyComb = hobby.curvatureComb(scale = 900.0, samples = 200).apply { color = vec(1.0, 0.7, 0.3, 0.45) }
val clothoidComb = clothoid.curvatureComb(scale = 900.0, samples = 200).apply { color = vec(0.5, 0.8, 1.0, 0.45) }
val hobbyPlot = (hobby.curvaturePlot(170.0, 80.0, maxCurvature = 0.03) + vec(240, 10)).apply {
    thickness = 2.0
    color = vec(1.0, 0.7, 0.3, 1.0)
}
val clothoidPlot = (clothoid.curvaturePlot(170.0, 80.0, maxCurvature = 0.03) + vec(240, 210)).apply {
    thickness = 2.0
    color = vec(0.5, 0.8, 1.0, 1.0)
}
val zeros = [50, 250].map { y -> polylineFrom([vec(240, y), vec(410, y)]).apply { color = vec(1.0, 1.0, 1.0, 0.5) } }
val dots = polylineFrom(egg + lower).apply {
    stroked = false
    pointed = true
    pointSize = 2.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

val drawn: List<FLine> = [hobbyComb, clothoidComb, hobby, clothoid, dots, hobbyPlot, clothoidPlot]
lines(zeros + drawn, w = 420.0, h = 340.0, fitToSize = true)
```

A lower weight is not better everywhere. Where a piece runs between two points of equal curvature, as on the long sides of a symmetric rounded rectangle, every weight gives the same arc. On a wave whose curvature changes sign in every piece, a low weight squeezes each change of direction toward the points, and the curve reads more like arcs joined end to end.

This spline is Aurimas Gasiulis's [S9 spline](https://gasiulis.name/new-spline) family; at weight 1 it is the Euler-spiral spline. That page describes what the weights do but not their formula, so the weighted pieces here are our own choice: curvature times piece length is `sign(F)·|F|^(1/weight)`, with `F` changing linearly along the piece. S9 itself picks two weights per piece from the piece's end directions; here a piece has one weight, either yours or the rule's. The Euler-spiral spline itself is Raph Levien's, from his thesis [*From Spiral to Spline*](https://levien.com/phd/thesis.pdf) (2009); Henry Moreton's [*Minimum Curvature Variation Curves*](https://www2.eecs.berkeley.edu/Pubs/TechRpts/1993/CSD-93-732.pdf) (1992) is the background on why curves like this look fair.

??? aside "How the captures were checked"
    `src/jvmTest/kotlin/afield/geometry/path/ClothoidSplineTest.kt` measures the drawn polylines: the curvature jump at each point is under 1% of the peak, circle points stay within 0.1% of the radius, and no piece of the test shapes has more than one inflection. The same file checks weights 0.8 down to 0.2: curvature stays continuous at the points, runs monotonically inside each piece, matches the curvature measured from the drawn shape, and a circle stays a circle; weight 0.99999 lands within 0.01 units of weight 1, whose code path is unchanged. The egg was found by trying round outlines with uneven spacing: weight 1's curvature dips to −0.08 of its peak there, while weight 0.7 and below stay positive.

### Biarcs: `biarcTo(...)` and `biarcBetween(...)`

A biarc is two circular arcs joined together. Use one when you want the smoothness of circular arcs without a cubic Bézier.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.biarcTo(
    endPoint: Vec3,
    startTangent: Vec3? = null,
    endTangent: Vec3? = null,
    join: Float = 0.5f,
    joinTangentMix: Float = 0.5f,
    bulge: Float = 0f,
    segments: Int = 32,
    planeNormal: Vec3? = null,
    joinTangent: Vec3? = null,
): FLine.Node

fun FLine.biarcTo(
    endPoint: Vec2,
    startHeading: Float? = null,
    endHeading: Float? = null,
    join: Float = 0.5f,
    joinTangentMix: Float = 0.5f,
    bulge: Float = 0f,
    segments: Int = 32,
): FLine.Node

fun biarcBetween(
    start: Vec3,
    end: Vec3,
    startTangent: Vec3,
    endTangent: Vec3,
    join: Float = 0.5f,
    joinTangentMix: Float = 0.5f,
    bulge: Float = 0f,
    segments: Int = 32,
    planeNormal: Vec3? = null,
    joinTangent: Vec3? = null,
): FLine
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/biarcs_biarcto_and_biarcbetween.png" embed=true}
:::static
val a = vec(70, 190)
val b = vec(350, 90)

val f1 = fline {
    moveTo(a)
    // Headings are in radians in the current drawing plane. With the default join this is the
    // classic biarc: two circular arcs, meeting both headings exactly.
    biarcTo(b, startHeading = 0.0f, endHeading = (-1.2f), segments = 40)
    thickness = 3.0
    color = vec(1.0, 0.7, 0.2, 0.9)
}

val f2 = fline {
    moveTo(a.x, a.y - 60)
    // Moving the join and bulging it sideways reshapes the pair; the join stays smooth.
    biarcTo(vec(b.x, b.y - 60), startHeading = 0.0f, endHeading = (-1.2f), join = 0.35f, bulge = -0.10f, segments = 40)
    thickness = 3.0
    color = vec(0.4, 1.0, 0.6, 0.9)
}

// Endpoints as dots
fun dot(p: Vec2, c: Vec4) = fline {
    moveTo(p)
    lineTo(p.x + 0.001, p.y + 0.001)
    pointed = true
    pointSize = 4.0
    stroked = false
    filled = true
    color = c
}

val white = vec(1, 1, 1, 1)
lines(
    f1,
    f2,
    dot(a, white),
    dot(b, white),
    dot(vec(a.x, a.y - 60), white),
    dot(vec(b.x, b.y - 60), white),
    w = 420.0,
    h = 260.0,
    fitToSize = true,
)
```

### Arcs: `arcTo(...)`

Creates a circular arc that smoothly rounds the corner between the current point → `p1` → `p2` with a given radius.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.arcTo(p1: Vec3, p2: Vec3, radius: Float, segments: Int = 32): FLine.Node
fun FLine.arcTo(p1: Vec2, p2: Vec2, radius: Number, segments: Int = 32): FLine.Node
fun FLine.arcTo(p1x: Number, p1y: Number, p2x: Number, p2y: Number, radius: Number, segments: Int = 32): FLine.Node
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/arcs_arcto.png" embed=true}
:::static
// The sharp path we are rounding, drawn faintly with its corners marked.
val sharp = fline {
    moveTo(60, 200)
    lineTo(60, 60)
    lineTo(360, 60)
    lineTo(360, 200)
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 0.3)
    pointed = true
    pointSize = 4.0
}

// arcTo(corner, next, radius): a line toward `corner`, then an arc turning toward `next`.
val rounded = fline {
    moveTo(60, 200)
    arcTo(vec(60, 60), vec(360, 60), radius = 40)
    arcTo(vec(360, 60), vec(360, 200), radius = 40)
    lineTo(360, 200)

    thickness = 4.0
    color = vec(1.0, 0.9, 0.5, 1.0)
}

lines(sharp, rounded, w = 420.0, h = 260.0, fitToSize = true)
```

### Circular arc through a point: `circleThroughTo(...)`

Creates an arc that passes through a given point and ends at `end`.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.circleThroughTo(through: Vec3, end: Vec3, segments: Int = 32): FLine.Node
fun FLine.circleThroughTo(through: Vec2, end: Vec2, segments: Int = 32): FLine.Node
fun FLine.circleThroughTo(
    throughX: Number,
    throughY: Number,
    endX: Number,
    endY: Number,
    segments: Int = 32,
): FLine.Node
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/circular_arc_through_a_point_circlethroughto.png" embed=true}
:::static
val f = fline {
    moveTo(60, 200)
    circleThroughTo(through = vec(220, 40), end = vec(360, 200), segments = 48)

    thickness = 5.0
    color = vec(0.6, 0.9, 1.0, 1.0)
}

// The three points that define the arc: start, through, end.
val defining = polylineFrom([vec(60, 200), vec(220, 40), vec(360, 200)]).apply {
    stroked = false
    pointed = true
    pointSize = 2.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

lines(f, defining, w = 420.0, h = 260.0, fitToSize = true)
```

### Squircles: `squircleFrom(...)` and `squircleRectFrom(...)`

A squircle is a rounded square whose corners are smoother than a quarter circle: the straight side eases into the corner instead of meeting an arc head on. There are several ways to build one, and `squircleFrom` draws the common ones so you can compare them. `squircleRectFrom` puts the same corners on a rectangle with straight sides, which is the rounded rectangle you usually want.

```diffstatic {data-lang=kotlin}
:::static
fun squircleFrom(
    center: Vec2,
    rx: Double,
    ry: Double = rx,
    gauge: Double = squircleGauge(4.0),
    style: SquircleStyle = SquircleStyle.Superellipse,
): FLine
fun squircleRectFrom(
    x: Double,
    y: Double,
    w: Double,
    h: Double,
    radius: Double,
    gauge: Double = squircleGauge(4.0),
    style: SquircleStyle = SquircleStyle.Superellipse,
): FLine

fun squircleGauge(n: Double): Double
fun squircleExponent(gauge: Double): Double
fun squircleCurvatureProfile(style: SquircleStyle, gauge: Double, samplesPerPiece: Int = 200): List<Vec2>
fun FLine.superellipseDeviation(
    n: Double,
    center: Vec2 = vec(0, 0),
    rx: Double = 1.0,
    ry: Double = rx,
    samples: Int = 2000,
): Double
```

Every style takes the same number, the **gauge**: on a squircle of radius 1, the point halfway round each corner sits at `(gauge, gauge)`. A circle has gauge 0.707 and a square has gauge 1. The best-known squircle, the superellipse `|x|^n + |y|^n = 1`, has gauge `0.5^(1/n)`; `squircleGauge(n)` and `squircleExponent(gauge)` convert between the two. With one gauge, all the styles pass through the same midpoint and differ only in how they get there. The constructions and the comparison follow the Linebender wiki's [survey of squircles](https://linebender.org/wiki/curves/squircle/).

- `Superellipse`: the curve itself, sampled finely enough to be exact on screen.
- `SuperellipseCubic`: one cubic Bézier per quarter, through the exact midpoint.
- `Chromium`: two cubics per quarter, the fit Chromium uses for CSS `corner-shape: superellipse()` ([Chromium's write-up](https://developer.chrome.com/blog/implementing-corner-shape)).
- `Figma`: a circular arc with a cubic on each side, Figma's "corner smoothing" ([Figma's write-up](https://www.figma.com/blog/desperately-seeking-squircles/)).
- `Clothoid`: a circular arc with an [Euler spiral](https://en.wikipedia.org/wiki/Euler_spiral) on each side, the curve `clothoidSplineFrom` is made of.

The figure below draws all five at gauge 0.794 (a superellipse with `n = 3`), in that order, and under each its curvature along one corner, from the right side round to the top. `squircleCurvatureProfile` gives that curvature exactly, piece by piece, for a squircle of radius 1; where two pieces meet it lists both values, so a jump in curvature plots as a vertical step.

```diffstatic_runner {data-lang=kotlin screenshot="assets/squircle_styles_curvature.png" embed=true}
:::static
val gauge = squircleGauge(3.0)
val styles = [
    SquircleStyle.Superellipse,
    SquircleStyle.SuperellipseCubic,
    SquircleStyle.Chromium,
    SquircleStyle.Figma,
    SquircleStyle.Clothoid,
]
val colors = [
    vec(1.0, 1.0, 1.0, 1.0),
    vec(1.0, 0.55, 0.45, 1.0),
    vec(1.0, 0.8, 0.3, 1.0),
    vec(0.7, 0.6, 1.0, 1.0),
    vec(0.5, 0.8, 1.0, 1.0),
]

val drawn = ArrayList<FLine>()
for ((i, style) in styles.withIndex()) {
    val left = 20.0 + i * 130

    drawn +=
        squircleFrom(vec(left + 55, 70), 50.0, gauge = gauge, style = style).apply {
            thickness = 3.0
            color = colors[i]
        }

    // curvature against distance round one corner: 110 wide, 25 per unit of curvature
    val profile = squircleCurvatureProfile(style, gauge)
    val length = profile.last().x
    drawn +=
        polylineFrom(profile.map { vec(left + it.x / length * 110, 230 - it.y * 25) }).apply {
            thickness = 2.0
            color = colors[i]
        }
    drawn += polylineFrom([vec(left, 230), vec(left + 110, 230)]).apply { color = vec(1.0, 1.0, 1.0, 0.3) }
}

lines(drawn, w = 660.0, h = 240.0, fitToSize = true)
```

Look at the curvature plots to see how shapes that look almost identical turn through each corner.

- The superellipse's curvature starts at zero on the straight-looking side, rises to a peak at the midpoint and falls back to zero, with no breaks. In general a superellipse with exponent `n` is G(`ceil(n) - 1`) where it crosses the axes: `n = 3` is curvature-continuous there, larger `n` smoother still. Below `n = 2` its curvature there is infinite.
- The single cubic (red) starts with a curvature that is not zero, so where four of them meet, or where one meets a straight side, curvature jumps even though the tangent direction is continuous (G1).
- Chromium's fit (yellow) tracks the superellipse's curve closely, but it too starts above zero.
- Figma's corner (purple) leaves the side with zero curvature, but its cubics end at a different curvature from the arc they meet, so the plot steps twice.
- The clothoid corner (blue) rises in a straight line to the arc's curvature, stays flat along the arc and falls in a straight line. The curvature is continuous (G2) throughout.

Without straight sides, Figma's corner reaches gauges from 0.707 to 0.854 and the clothoid corner from 0.707 to about 0.790. Above those, both grow a short straight run along each side, which is what has happened to the clothoid here.

#### How close is Chromium's fit?

Two cubics cannot follow a superellipse exactly. `superellipseDeviation(n)` reports how far a line strays from `|x|^n + |y|^n = 1`, as a fraction of the radius. The plot below traces that deviation for `n = 4` round the whole shape, magnified 10,000 times, for Chromium's fit (yellow) and the single cubic (red), with zero as the white line.

```diffstatic_runner {data-lang=kotlin screenshot="assets/squircle_chromium_error.png" embed=true}
:::static
val n = 4.0

fun deviationPlot(style: SquircleStyle, y0: Double): FLine {
    val shape = squircleFrom(vec(0, 0), 1.0, gauge = squircleGauge(n), style = style)
    val cursor = shape.cursor()
    val total = cursor.lengthD()
    val points =
        (0..800).map { i ->
            cursor.setD(total * i / 800)
            val p = cursor.position()
            val r = Math.pow(Math.pow(Math.abs(p.x.toDouble()), n) + Math.pow(Math.abs(p.y.toDouble()), n), 1 / n)
            vec(20 + i * 0.75, y0 - (r - 1) * 10000)
        }
    return polylineFrom(points)
}

val chromium = deviationPlot(SquircleStyle.Chromium, 70.0).apply {
    thickness = 2.0
    color = vec(1.0, 0.8, 0.3, 1.0)
}
val oneCubic = deviationPlot(SquircleStyle.SuperellipseCubic, 70.0).apply {
    thickness = 2.0
    color = vec(1.0, 0.55, 0.45, 1.0)
}
val zero = polylineFrom([vec(20, 70), vec(620, 70)]).apply { color = vec(1.0, 1.0, 1.0, 0.4) }

lines(zero, oneCubic, chromium, w = 640.0, h = 140.0, fitToSize = true)
```

Both fits meet the curve at the sides and at each midpoint, where the formulas pin them. Between, the single cubic strays by up to 0.6% of the radius at `n = 3`, `4` and `8`; Chromium's fit stays within about 0.1% for `n` from 2 to 8 (0.07% at `n = 3`, 0.11% at `n = 4`). On a 100-pixel corner that is a tenth of a pixel. At `n = 2`, the circle, the single cubic is the better of the two (0.03% against 0.1%).

#### Rounded rectangles

`squircleRectFrom(x, y, w, h, radius, gauge, style)` draws a rectangle whose corners reach `radius` along each side and whose sides stay straight between them. Because only the corners curve, the same corner fits any aspect ratio. The comparison below draws one rectangle twice: on the left with Figma's corners (purple), on the right with clothoid corners (blue), both at gauge 0.79, each over ordinary circular corners (gauge 0.707, the thin white line). The combs show their curvature: Figma's tips step where each cubic meets the arc, the clothoid's rise and fall without a break.

```diffstatic_runner {data-lang=kotlin screenshot="assets/squircle_rect_corners.png" embed=true}
:::static
val drawn = ArrayList<FLine>()
for ((i, style) in [SquircleStyle.Figma, SquircleStyle.Clothoid].withIndex()) {
    val x = 20.0 + i * 230
    val tint = if (i == 0) vec(0.7, 0.6, 1.0, 1.0) else vec(0.5, 0.8, 1.0, 1.0)

    val corners = squircleRectFrom(x, 20.0, 200.0, 120.0, radius = 50.0, gauge = 0.79, style = style).apply {
        thickness = 3.0
        color = tint
    }
    drawn += corners.curvatureComb(scale = 500.0, samples = 300).apply { color = vec(tint.x, tint.y, tint.z, 0.5) }
    drawn +=
        squircleRectFrom(x, 20.0, 200.0, 120.0, radius = 50.0, gauge = Math.sqrt(0.5)).apply {
            thickness = 1.0
            color = vec(1.0, 1.0, 1.0, 0.7)
        }
    drawn += corners
}

lines(drawn, w = 460.0, h = 160.0, fitToSize = true)
```

[A drawn outline, repaired and offset](chain_squircle_offsets.md) turns two clothoid-cornered
rectangles into distance fields, blends them into one shape, and steps inwards from its outline to
make a pocketing toolpath.

## 2D transformations (geometry-aware)

These transforms are for 2D shapes in the XY plane: rotate around a centre, reflect across a line, shear. They save writing a custom `transform { p -> ... }`.

### Rotate / scale / reflect / shear

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.byRotating2D(angle: Float, center: Vec2 = vec(0f, 0f)): FLine` | Rotates the XY geometry around `center` by an angle in radians, preserving Z. The default center is the origin; the result is a new line. |
| `fun FLine.byScaling2D(scale: Float, center: Vec2 = vec(0f, 0f)): FLine` | Scales XY positions uniformly about `center`, leaving Z unchanged. |
| `fun FLine.byScaling2D(scaleX: Float, scaleY: Float, center: Vec2 = vec(0f, 0f)): FLine` | Scales X and Y by separate factors about `center`, to stretch the shape. Z is unchanged. |
| `fun FLine.byReflecting2D(linePoint1: Vec2, linePoint2: Vec2): FLine` | Mirrors XY positions across the infinite line through two distinct points. It preserves Z and returns a new line. |
| `fun FLine.byShearing2D(shearX: Float, shearY: Float): FLine` | Adds `shearX * y` to X and `shearY * x` to Y, preserving Z. This skews the shape about the origin without changing the input line. |

</div>

Each panel below draws the original house faintly with the result over it. From left to right: rotate by 0.5 rad about its centre, scale by 0.6, mirror across the vertical line x = 50 (drawn), and shear by `shearX = 0.4`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/rotate_scale_reflect_shear.png" embed=true}
:::static
// An asymmetric "house" (the roof peak is off-centre), so every transform shows which way it went.
fun house() = fline {
    moveTo(0, 0)
    lineTo(100, 0)
    lineTo(100, 60)
    lineTo(30, 90)
    lineTo(0, 60)
    close()
}

fun ghost(dx: Double) = (house() + vec(dx, 0.0)).apply {
    stroked = true
    filled = false
    thickness = 1.5
    color = vec(1.0, 1.0, 1.0, 0.35)
}

fun styled(f: FLine, dx: Double, c: Vec4) = (f + vec(dx, 0.0)).apply {
    stroked = true
    filled = true
    thickness = 2.5
    color = c
}

val center = vec(50f, 45f)

val rot = styled(house().byRotating2D(angle = 0.5f, center = center), 0.0, vec(1.0, 0.5, 0.2, 0.45))
val scaled = styled(house().byScaling2D(scale = 0.6f, center = center), 170.0, vec(0.7, 0.9, 1.0, 0.45))
val mirror = fline {
    moveTo(50 + 340, -20)
    lineTo(50 + 340, 110)
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 0.5)
}
val reflected = styled(house().byReflecting2D(vec(50f, 0f), vec(50f, 100f)), 340.0, vec(0.8, 0.6, 1.0, 0.45))
val sheared = styled(house().byShearing2D(shearX = 0.4f, shearY = 0f), 510.0, vec(0.4, 1.0, 0.6, 0.45))

lines(
    ghost(0.0),
    rot,
    ghost(170.0),
    scaled,
    ghost(340.0),
    mirror,
    reflected,
    ghost(510.0),
    sheared,
    w = 720.0,
    h = 220.0,
    fitToSize = true,
)
```

### Bending a line: `through(...)`

`transform { }` moves the points a line is made of. If your function turns straight lines into curves, that is
not enough: a long straight segment has only two points, so it stays straight. `through` moves the whole curve and puts in new
points where it bends. Here the same function is given to both:

```diffstatic_runner {data-lang=kotlin screenshot="assets/plane_maps/bend.png" alt="Two panels. On the left a straight white line crosses a lopsided white oval with corners in it. On the right the same line and circle in orange, both rippling smoothly all the way along" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true name="plane-maps-bend"}
// one long straight line and one circle, bent by the same function
val source = [
    fline {
        moveTo(20, 40)
        lineTo(300, 180)
    },
    fline { circle(160, 110, 80) },
]

fun draw(size: Double) {
    val bend = { p: Vec2 -> vec(p.x + size * sin(p.y / 9.0), p.y + size * sin(p.x / 14.0)) }
    val stored = source.map { it.transform { p -> bend(vec(p.x, p.y)).v3 } }
    val carried = source.through(map = bend)
    for (line in carried) line.color = vec(1.0, 0.7, 0.35, 1.0)
    showPlaneGrid(
        "transform { }\n${stored.sumOf { it.nodes.size }} nodes" to stored,
        "through { }\n${carried.sumOf { it.nodes.size }} nodes" to carried,
        columns = 2,
        cellWidth = 380,
        cellHeight = 270,
        window = Rect(0.0, 0.0, 320.0, 220.0),
    )
}

controlGroup("bend") { slider("size", min = 0.0, max = 20.0, initialValue = 10.0) { draw(it) } }
draw(10.0)
```

`through` takes a function from point to point, or a `PlaneMap`, which is a function you can keep and
combine. `planeMap { p -> … }` makes one from a point, and `complexMap { z -> … }` from a complex number `x + iy`. The second is
the short way to write a surprising number of maps. This is one grid and seven one-line formulas:

```diffstatic_runner {data-lang=kotlin screenshot="assets/plane_maps/formulas.png" alt="Eight panels of blue and orange grid lines: a plain square grid, then the same grid as crossing parabolas, as a four-petalled flower of circles, as a three-lobed one, as a polar fan, as a scalloped comb, as ellipses crossed by hyperbolas, and as a folded sheet around two eyes" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="12" embed=true scale="1.2" name="plane-maps-formulas"}
// a grid of squares around 0, and what each formula does to it
val grid =
    (-10..10).flatMap { k ->
        val at = k / 5.0 + 0.0001 // just off the axes, where some of these jump
        val shade = if (k % 5 == 0) vec(1.0, 0.7, 0.35, 1.0) else vec(0.55, 0.8, 1.0, 0.7)
        [
            fline {
                moveTo(at, -2)
                lineTo(at, 2)
                color = shade
            },
            fline {
                moveTo(-2, at)
                lineTo(2, at)
                color = shade
            },
        ]
    }
val view = Rect(-3.0, -3.0, 6.0, 6.0)
fun after(f: (Complexd) -> Complexd) = grid.through(complexMap(map = f), within = view)

showPlaneGrid(
    "z" to grid,
    "z * z" to after { z -> z * z },
    "1 / z" to after { z -> 1 / z },
    "(z - 1) / (z + 1)" to after { z -> (z - 1) / (z + 1) },
    "z.exp()" to after { z -> z.exp() },
    "z.ln()" to after { z -> z.ln() },
    "z.sin()" to after { z -> z.sin() },
    "z + 1 / z" to after { z -> z + 1 / z },
    columns = 4,
    cellWidth = 210,
    cellHeight = 210,
    padding = 0.0,
    window = view,
    yUp = true,
)
```

`1 / z` sends points near 0 off to infinity, and `z.ln()` jumps along the negative half of the axis. `through` breaks the
line at places like these instead of drawing across them.

An exponential turns "along" into "outwards" and "up" into "round", so a flat repeating pattern becomes one that shrinks into the middle
for ever. Multiply by a tilted number first and it spirals. Sliding the wallpaper along makes it pour outwards:

```diffstatic_runner {data-lang=kotlin video="assets/plane_maps/spiral.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="8" fps="20" timeout="300" embed=true name="plane-maps-spiral" alt="Round drops in yellow, orange, cream, blue and green on dark blue, in spiral arms that start as specks in the middle and grow steadily as they stream outwards past the edges"}
// one drop in a unit square, repeated over a flat wallpaper
val inks = [hexColor("#f2b134"), hexColor("#e4572e"), hexColor("#f6efdf"), hexColor("#2e86ab"), hexColor("#76b39d")]
val wallpaper =
    (-22..5).flatMap { i ->
        (0 until 14).map { j ->
            fline {
                moveTo(i + 0.06, j + 0.5)
                cubicTo(i + 0.2, j - 0.15, i + 0.98, j + 0.0, i + 0.98, j + 0.45)
                cubicTo(i + 0.98, j + 0.95, i + 0.4, j + 1.1, i + 0.06, j + 0.5)
                close()
                filled = true
                stroked = false
                color = inks[(i + 2 * j).mod(5)]
            }
        }
    }

var arms = 5
controlGroup("spiral") { slider("arms", min = -7.0, max = 7.0, step = 1.0, initialValue = 5.0) { arms = it.toInt() } }

val view = Rect(-1.0, -0.75, 2.0, 1.5)
val paper = fline {
    rect(view)
    filled = true
    stroked = false
    color = hexColor("#14213d")
}

loop {
    // 14 drops up and `arms` along make one whole turn, so the wallpaper meets itself all the way in
    val turn = Complexd(0.0, 2 * PI) / Complexd(arms, 14.0)
    // five drops along, the colours repeat: slide that far and start again
    val slide = (AnimationClock.nowSeconds() * 0.8) % 5.0
    val roll = complexMap { z -> ((z + slide) * turn).exp() }
    showPlane(
        [paper] + wallpaper.through(roll, within = view),
        window = view,
        width = 720,
        height = 540,
        padding = 0.0,
        interactive = false,
    )
}
```

`first then second` joins two maps into one, whatever kinds they are. Several parts of Field are plane maps already:

- the drops, combs and swirls of [marbling](marbling.md#a-sheet-on-a-table);
- `Affine2D` and `Homography` from [the imaging page](imaging_examples.md#geometry-affine-and-projective-warps),
  which put a flat drawing into perspective;
- the [fan of central paths](lp_curves.md#the-fan-as-a-map) in a polygon;
- the map [`transportDensity`](reference/graphics.md#density-transport-kt--transportdensity) finds, from [an even page to a picture](optimal_transport.md#drawing-with-the-map);
- a [`MeshMap`](reference/math.md#meshmap-kt-meshmap), a mesh of triangles whose corners have moved. [`teichmullerMap`](imaging_examples.md#pictures-through-any-map) and
  [a sheet held by pins](imaging_examples.md#a-sheet-held-by-pins) move a few places and bring the rest along.

A map given its `inverse` as well can carry [pictures](imaging_examples.md#pictures-through-any-map).

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.through(map: PlaneMap, tolerance: Double? = null, within: Rect? = null, maxPieces: Int = 6000): FLine` | Carries the line through `map` as cubics that stay within `tolerance` of the true curve, by default a 4000th of the result's size. `within` names the part you will look at, and the rest is worked out less finely. |
| `fun FLine.through(tolerance: Double? = null, within: Rect? = null, map: (Vec2) -> Vec2): FLine` | The same for a plain function. |
| `fun List<FLine>.through(...)` | Carries a whole drawing, with one tolerance for all of it. |
| `fun FLine.inkThrough(map: PlaneMap, width: Double, tolerance: Double? = null, maxPieces: Int = 6000): FLine` | The line drawn with a pen `width` wide and carried with its ink, as a filled outline: thinner where the map stretches it and thicker where it is squeezed. See [Drawing with the map](optimal_transport.md#drawing-with-the-map). |
| `fun planeMap(inverse: ((Vec2) -> Vec2)? = null, map: (Vec2) -> Vec2): PlaneMap` | Makes a map from a function of a point. |
| `fun complexMap(inverse: ((Complexd) -> Complexd)? = null, map: (Complexd) -> Complexd): PlaneMap` | Makes a map from a function of `x + iy`. |
| `infix fun PlaneMap.then(next: PlaneMap): PlaneMap` | This map, then `next`. |
| `fun PlaneMap.reversed(): PlaneMap` | The map that undoes this one. |

</div>

Z, colours and other attributes come through unchanged; a node's own attributes go to every point made from it. The
[plane_maps starting point](agent_transcripts.md#plane_maps) has these boxes to change.

### 3D transforms and projections

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.byRotating3D(angle: Float, axis: Vec3, center: Vec3 = vec(0f, 0f, 0f)): FLine ` | Rotates the geometry about the chosen axis through `center`, using radians. Returns a new line so the source can be drawn alongside the rotated result. |
| `fun FLine.byPerspectiveProjecting(cameraPos: Vec3, planePoint: Vec3 = vec(0f, 0f, 0f), planeNormal: Vec3 = vec(0f, 0f, 1f)): FLine ` | Projects points along rays from `cameraPos` onto the plane defined by a point and normal. Points whose intersection is behind the camera are kept at their original positions. |
| `fun FLine.byOrthographicProjecting(planePoint: Vec3 = vec(0f, 0f, 0f), planeNormal: Vec3 = vec(0f, 0f, 1f)): FLine` | Projects every point onto the plane along its normal. The default plane is Z = 0, and the result is a new line. |

</div>

Field’s `FLine` nodes are 3D, so you can transform them in 3D and then project down into 2D for drawing.

```diffstatic_runner {data-lang=kotlin screenshot="assets/3d_transforms_and_projections.png" embed=true}
:::static
// A little 3D helix, projected onto the Z=0 plane.
val helix = fline {
    moveTo(330, 130, -80)
    for (i in 1..160) {
        val t = i / 160.0
        val a = t * PI * 6.0
        val r = 120.0
        val x = 210 + r * cos(a)
        val y = 130 + r * sin(a)
        val z = -80 + 160 * t
        lineTo(x, y, z)
    }
}

val rotated = helix.byRotating3D(angle = 0.7f, axis = vec(0f, 1f, 0f), center = vec(210f, 130f, 0f))

val ortho = rotated.byOrthographicProjecting(planePoint = vec(0f, 0f, 0f), planeNormal = vec(0f, 0f, 1f)).apply {
    thickness = 3.0
    color = vec(1.0, 1.0, 1.0, 0.45)
}

val persp = rotated.byPerspectiveProjecting(cameraPos = vec(210f, 130f, -320f)).apply {
    thickness = 4.5
    color = vec(1.0, 0.7, 0.2, 0.9)
}

lines(ortho, persp, w = 420.0, h = 260.0, fitToSize = true)
```

### Depth-ordered 3D vector scenes: `vectorScene { }`

Projecting lines is enough for wireframes. For solid little objects (a tower, a house, rocks) the
faces have to be drawn in the right order, back to front, so nearer faces cover farther ones.
`vectorScene { }` builds a scene from round primitives (`dot`, `line`, `ellipse`, `rect`, `box`,
`cylinder`, `cone`, `hemisphere`) placed with `group({ translate(...); rotateY(...) }) { ... }`, and
`render(yaw, pitch)` returns filled `FLine`s already in drawing order. Y is up; `cylinder` and
`cone` stand on the origin and rise along +Y.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/vector_scene_lighthouse.png" embed=true}
:::static
val white = vec(0.94, 0.93, 0.89, 1.0)
val red = vec(0.82, 0.22, 0.2, 1.0)
val lighthouse = vectorScene {
    segments(20)
    group({ translate(0.0, -6.0, 0.0) }) { box(260.0, 12.0, 200.0, vec(0.35, 0.55, 0.4, 1.0)) }
    cylinder(34.0, 70.0, white, topRadius = 30.0)
    group({ translate(0.0, 70.0, 0.0) }) { cylinder(30.0, 60.0, red, topRadius = 26.0) }
    group({ translate(0.0, 130.0, 0.0) }) { cylinder(26.0, 50.0, white, topRadius = 22.0) }
    group({ translate(0.0, 180.0, 0.0) }) { cylinder(30.0, 6.0, vec(0.25, 0.25, 0.28, 1.0)) }
    group({ translate(0.0, 186.0, 0.0) }) { cylinder(18.0, 22.0, vec(1.0, 0.85, 0.35, 1.0)) }
    group({ translate(0.0, 208.0, 0.0) }) { cone(24.0, 26.0, red) }
    group({ translate(80.0, 25.0, 30.0) }) { box(70.0, 50.0, 50.0, white, top = red) }
    group({ translate(-70.0, 0.0, 50.0) }) { hemisphere(22.0, vec(0.55, 0.52, 0.5, 1.0)) }
    group({ translate(-40.0, 0.0, 75.0) }) { hemisphere(14.0, vec(0.5, 0.48, 0.47, 1.0)) }
}

// four quarter turns, side by side
val views =
    (0 until 4).flatMap { k ->
        lighthouse.render(yaw = 0.4 + k * Math.PI / 2, pitch = -0.35).map { it + vec(k * 330.0, 0.0) }
    }
lines(views, w = 720.0, h = 220.0, fitToSize = true)
```

Turn the camera with a slider and the keeper's house passes behind the tower:

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/vector_scene_turn.png" embed=true}
:::static
val white = vec(0.94, 0.93, 0.89, 1.0)
val red = vec(0.82, 0.22, 0.2, 1.0)
val scene = vectorScene {
    cylinder(30.0, 200.0, white)
    group({ translate(0.0, 200.0, 0.0) }) { cone(36.0, 40.0, red) }
    group({ translate(90.0, 20.0, 0.0) }) { box(60.0, 40.0, 40.0, vec(0.4, 0.6, 0.85, 1.0), top = red) }
    group({ translate(-80.0, 0.0, 20.0) }) { hemisphere(24.0, vec(0.55, 0.52, 0.5, 1.0)) }
}

var yaw = 1.2
fun draw() = lines(scene.render(yaw = yaw, pitch = -0.25), w = 420.0, h = 300.0, fitToSize = true)

slider("camera", min = 0.0, max = 6.28, step = 0.01, initialValue = yaw, channel = "camera") {
    yaw = it
    draw()
}
draw()
```

`shading` picks the lighting: `Shading.FLAT` darkens faces turned from the light, `Shading.SOFT`
(the default) keeps them readable, and `Shading.NONE` uses the colours as given. `outline` adds a
stroke around every face, which is what a plotter wants.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/vector_scene_shading.png" embed=true}
:::static
val model = vectorScene {
    segments(28)
    hemisphere(50.0, vec(0.95, 0.75, 0.3, 1.0))
    group({ translate(0.0, -60.0, 0.0) }) { cylinder(50.0, 60.0, vec(0.3, 0.6, 0.9, 1.0)) }
    group({ translate(0.0, 50.0, 0.0) }) { cone(14.0, 30.0, vec(0.85, 0.25, 0.25, 1.0)) }
}
val flat = model.render(yaw = 0.5, pitch = -0.3, shading = Shading.FLAT)
val soft = model.render(yaw = 0.5, pitch = -0.3, shading = Shading.SOFT).map { it + vec(160.0, 0.0) }
val plotted = model.render(yaw = 0.5, pitch = -0.3, shading = Shading.NONE, outline = vec(0.1, 0.1, 0.1, 1.0)).map {
    it + vec(320.0, 0.0)
}
lines(flat + soft + plotted, w = 600.0, h = 220.0, fitToSize = true)
```

#### Why the order is the hard part

Sorting faces by the depth of their centres (`order = DepthOrder.CENTROID`) is quick, and it goes
wrong whenever a big face's centre is nearer than a small face it should sit behind or in front of,
like a long floor and the house standing on it. The default, `DepthOrder.PAIRWISE`, looks only at
pairs of faces whose outlines overlap on screen, compares their depths at the middle of that
overlap, and draws in an order that respects every such comparison. When the comparisons go round
in a circle (three sticks woven over one another) it draws the farthest remaining face next.

Compare the two orders with `wrongOrderShare(yaw, pitch, mode)`, which counts covered pixels
where the face on top differs from the one found by a per-pixel depth test. Here are the averages
over eight camera turns of the scenes above:

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/vector_scene_benchmark.png" embed=true}
:::static
val white = vec(0.94, 0.93, 0.89, 1.0)
val red = vec(0.82, 0.22, 0.2, 1.0)
val scenes = mapOf(
    "lighthouse" to
        vectorScene {
            segments(20)
            group({ translate(0.0, -6.0, 0.0) }) { box(260.0, 12.0, 200.0, vec(0.35, 0.55, 0.4, 1.0)) }
            cylinder(34.0, 180.0, white, topRadius = 22.0)
            group({ translate(0.0, 180.0, 0.0) }) { cone(24.0, 26.0, red) }
            group({ translate(80.0, 25.0, 30.0) }) { box(70.0, 50.0, 50.0, white, top = red) }
            group({ translate(-70.0, 0.0, 50.0) }) { hemisphere(22.0, vec(0.55, 0.52, 0.5, 1.0)) }
        },
    "village" to
        vectorScene {
            segments(16)
            group({ translate(0.0, -4.0, 0.0) }) { box(400.0, 8.0, 400.0, vec(0.4, 0.6, 0.4, 1.0)) }
            for (i in 0 until 4) for (j in 0 until 4) group(
                {
                    translate(i * 90.0 - 135.0, 20.0, j * 90.0 - 135.0)
                    rotateY(i * 0.7 + j)
                },
            ) {
                box(50.0, 40.0, 36.0, white, top = red)
                group({ translate(30.0, -20.0, 30.0) }) { cylinder(6.0, 50.0, vec(0.5, 0.35, 0.2, 1.0)) }
            }
        },
    "sticks" to
        vectorScene {
            for (k in 0 until 12) group(
                {
                    rotateY(k * 0.52)
                    rotateZ(0.3)
                },
            ) {
                line(
                    -120.0,
                    k * 6.0,
                    -30.0,
                    120.0,
                    k * 6.0,
                    30.0,
                    width = 12.0,
                    color = vec(0.3 + k * 0.05, 0.5, 0.8, 1.0),
                )
            }
        },
)
fun pct(s: VectorScene, mode: DepthOrder): String {
    var wrong = 0
    var covered = 0
    for (k in 0 until 8) {
        val (w, c) = s.wrongOrderShare(yaw = k * Math.PI / 4, pitch = -0.35, mode = mode, w = 200, h = 200)
        wrong += w
        covered += c
    }
    return "%.2f%%".format(100.0 * wrong / covered)
}
val rows =
    scenes.entries.joinToString("\n") { (name, s) ->
        "| $name | ${pct(s, DepthOrder.CENTROID)} | ${pct(s, DepthOrder.PAIRWISE)} |"
    }
markdown(
    "main",
    "| scene | centroid sort | pairwise |\n|:---|---:|---:|\n$rows",
)
```

??? aside "Where this comes from"
    The primitives and the pairwise order follow Zpup (https://github.com/rxolve/zpup, MIT, by
    rxolve), which in turn builds on Zdog by Dave DeSandro. Zpup reports about 3–4% wrong pixels
    for Zdog's centroid sort and about 0.4% for its pairwise order; the table above is measured on
    our own scenes with our own per-pixel reference, so the numbers differ. Faces are not split at
    cycles, so woven geometry keeps a small residue.


#### Meshes and curves on them

`mesh(triMesh)` adds every triangle of a `TriMesh` as a face, so anything that makes one (a Manifold
solid's `toTriMesh()`, `heightfieldMesh`, `torusMesh`, a lattice) draws as ordered vector lines,
ready to plot or save as SVG. Faces take the mesh's vertex colours, which is how `colouredBy(...)`
shows a field; `color = ...` overrides them. A closed mesh hides the triangles facing away; pass
`solid = false` for an open sheet such as a relief.

`polyline(points)` draws a 3D curve, a `List<Vec3>`, as round-capped strokes, one per segment.
Isolines and toolpaths lie on the surface they came from, so each stroke is lifted toward the eye
by `lift` (its width, unless you say otherwise) for the depth test: it draws over the face it lies
on and is still hidden by faces in front. Below, the spiral toolpath from
[the carving section of the mesh page](mesh_examples.md#distance-along-the-surface-and-carving-toolpaths)
on its relief, and the geodesic rings of a torus measured from a point on its outer rim; the rings
that run over the top of the tube into the hole go out of sight behind it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/vector_scene_meshes.png" embed=true}
:::static
// The carved boss from the mesh page, with its geodesic spiral toolpath.
val relief =
    heightfieldMesh(80, 80, 2.0, 2.0) { x, z ->
        val r = sqrt(x * x + z * z)
        0.5f * exp(-r * r * 2.2f) + 0.05f * cos(r * 14f) * exp(-r * 1.5f)
    }
val fromEdge = relief.geodesicDistanceFromBoundary()
val spiral = spiralFromRings(relief.evenIsolines(fromEdge, 0.06).map { level -> level.maxBy { it.size } })
val carved = vectorScene {
    mesh(relief, color = vec(0.86, 0.84, 0.8, 1.0), solid = false)
    polyline(spiral, width = 0.01, color = vec(0.9, 0.3, 0.15, 1.0))
}

// A ring, measured along its surface from one point: the far rings pass behind the tube.
val ring = torusMesh(96, 40, 1.0, 0.4)
val fromPoint = ring.geodesicDistance(ring.nearestVertex(1.4, 0, 0))
val rings = ring.evenIsolines(fromPoint, 0.12).flatten()
val ringed = vectorScene {
    mesh(ring.colouredBy(fromPoint))
    for (r in rings) polyline(r, width = 0.012, color = vec(1.0, 1.0, 1.0, 1.0))
}

val t0 = System.nanoTime()
val left = carved.render(yaw = 0.45, pitch = -0.75, scale = 150.0, shading = Shading.FLAT)
val right = ringed.render(yaw = 0.3, pitch = -0.6, scale = 120.0).map { it + vec(380.0, 0.0) }
println(
    "${relief.triangleCount + ring.triangleCount} triangles, ${left.size + right.size} FLines, ordered in ${(System.nanoTime() - t0) / 1_000_000} ms",
)
lines(left + right, w = 680.0, h = 300.0, fitToSize = true)
```

Ordering compares only faces whose outlines overlap on screen, found through a grid, so it grows
with the number of faces rather than its square: about 90 ms for 18,000 visible triangles, and the
figure above, 26,000 shapes, renders in about 0.6 s.


## Sampling and traversal

Sample a path to get points you can use for animation, particle emission, evenly spaced markers
or measurement. `Cursor` lets you walk the path directly; `sampleBy...` provides shorter calls
for common sampling jobs.

### Cursor: continuous traversal over segments

A `Cursor` walks along an `FLine` by node index (`t`) or arc-length distance (`d`). Sampling at a fixed distance, and many other geometry operations, are built on it.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.cursor(tol: Float = 0.01f): afield.geometry.path.java2d.FLinesAndJavaShapes.Cursor
fun FLine.cursor(closestTo: Vec3): afield.geometry.path.java2d.FLinesAndJavaShapes.Cursor
```

Use `Cursor` to step by distance with `setD`, or to read the tangent, normal and curvature as
you move along a curve.

```diffstatic {data-lang=kotlin}
:::static
// In afield.geometry.path.java2d.FLinesAndJavaShapes.Cursor
class Cursor {
    fun reset()

    fun hasNext(): Boolean

    // Parameterization
    val t: Float

    fun setT(q: Float): Cursor

    val d: Float

    fun setD(d: Float): Cursor

    fun lengthT(): Int

    fun lengthD(): Float

    // Geometry at current position
    fun position(): Vec3

    fun location(): FLineLocation? // everything below, at once

    fun tangent(): Vec3? // unit length

    fun normal(): Vec3? // principal normal, towards the centre; null on straight runs

    fun binormal(): Vec3? // tangent x normal; null on straight runs

    fun curvature(): Float // unsigned, 3D

    fun normal2D(): Vec2? // unit, (tangent.y, -tangent.x)

    fun signedCurvature2D(): Float // positive bending towards normal2D

    fun radiusOfCurvature(): Vec3? // from here to the centre of the osculating circle

    fun setNearest(point: Vec3): Cursor

    // Analysis helpers (mostly for cubics)
    fun extremalInnerPoints(): List<Float>

    fun tangentBreaks(): List<Float>

    fun inflectionPointsXY(): List<Float>

    // Editing / splitting
    fun split(): Pair<FLine?, FLine?>

    fun splitD(d: List<Float>): List<FLine>

    fun splitT(t: List<Float>): List<FLine>

    fun segment(): FLine.Node?
}
```

This example uses a `Cursor` to space dots by distance, and also draws short tangent tick-marks so you can see direction:

```diffstatic_runner {data-lang=kotlin screenshot="assets/cursor_continuous_traversal_over_segments.png" embed=true}
:::static
val f = fline {
    moveTo(50, 180)
    cubicTo(120, 20, 300, 280, 350, 120)
    thickness = 4.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

val c = f.cursor(tol = 0.01f)
val total = c.lengthD()

val dots = mutableListOf<FLine>()
val ticks = mutableListOf<FLine>()

fun dot(p: Vec3, color: Vec4) = fline {
    moveTo(p.x, p.y)
    lineTo(p.x + 0.001, p.y + 0.001)
    pointed = true
    pointSize = 1.0
    stroked = false
    filled = true
    this.color = color
}

val step = 24f
var d = 0f
while (d <= total) {
    c.setD(d)
    val p = c.position()
    dots.add(dot(p, vec(1.0, 0.4, 0.3, 1.0)))

    val t = c.tangent()
    if (t != null && t.sq > 1e-9) {
        val dir = t.n
        val a = p - dir * 12f
        val b = p + dir * 12f
        ticks.add(
            fline {
                moveTo(a)
                lineTo(b)
                thickness = 1.5
                color = vec(0.7, 0.9, 1.0, 0.8)
            },
        )
    }

    d += step
}

lines([f] + ticks + dots, w = 420.0, h = 260.0, fitToSize = true)
```

### `sampleByNumber(...)` and `sampleByDistance(...)`

Samples points along the path either by count (`steps`) or by approximate arc-length spacing (`distance`).

```diffstatic {data-lang=kotlin}
:::static
fun FLine.sampleByNumber(steps: Int): List<Vec3>
fun FLine.sampleByDistance(distance: Float): List<Vec3>
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/samplebynumber_and_samplebydistance.png" embed=true}
:::static
fun curve(dy: Double) = fline {
    moveTo(60, 150 + dy)
    cubicTo(120, 20 + dy, 300, 260 + dy, 360, 120 + dy)
    thickness = 2.0
    color = vec(1.0, 1.0, 1.0, 0.4)
}

fun dot(p: Vec3, color: Vec4) = fline {
    moveTo(p.x, p.y)
    lineTo(p.x + 0.001, p.y + 0.001)
    pointed = true
    pointSize = 1.5
    stroked = false
    filled = true
    this.color = color
}

// Top: exactly 12 points, both ends included.
val top = curve(0.0)
val byNumber = top.sampleByNumber(12).map { dot(it, vec(1.0, 0.5, 0.2, 1.0)) }

// Bottom: one point every 40 units; the end is only hit if the length divides evenly.
val bottom = curve(200.0)
val byDistance = bottom.sampleByDistance(40f).map { dot(it, vec(0.4, 1.0, 0.6, 1.0)) }

lines([top, bottom] + byNumber + byDistance, w = 420.0, h = 420.0, fitToSize = true)
```

Both space their points evenly along the curve. `sampleByNumber(12)` (top) always lands on both ends; `sampleByDistance(40f)` (bottom) steps a fixed 40 units, so its last point can stop short of the end.

## Geometry operations (simple → complex)

These functions take an existing `FLine` and return new geometry: smoothing/simplifying (cleanup), offsetting (stroke outlines), and dashing (segmenting). For all of the gesture-style filters (EMA / One Euro / alpha-beta / One-Dollar) and Gaussian-process interpolation, see [Smoothing a hand-drawn stroke](#filters-and-gp).

### Simplify and smooth

Smoothing reduces jitter; simplifying removes points while keeping the shape within a tolerance. Together they turn a noisy polyline into a clean stroke.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.byGaussianSmoothing(sigma: Float, samples: Int = 100): FLine
fun FLine.bySimplifying(epsilon: Float): FLine
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/simplify_and_smooth.png" embed=true}
:::static
val noisy = fline {
    moveTo(20, 130)
    for (i in 0..90) {
        val x = 20 + i * 4
        val y = 130 + 50 * sin(i * 0.2) + 12 * sin(i * 1.7)
        lineTo(x, y)
    }
    thickness = 2.0
    color = vec(1.0, 1.0, 1.0, 0.25)
}

val smooth = noisy.byGaussianSmoothing(sigma = 2.0f, samples = 120).apply {
    thickness = 2.5
    color = vec(0.4, 1.0, 0.6, 1.0)
}

// The red dots are the vertices that survive simplifying.
val simple = smooth.bySimplifying(epsilon = 2.0f).apply {
    thickness = 1.5
    pointed = true
    pointSize = 1.2
    color = vec(1.0, 0.4, 0.4, 1.0)
}

lines(noisy, smooth, simple, w = 420.0, h = 260.0, fitToSize = true)
```

### Cleanup and resampling

For raw input: simplify away redundant detail, then rebuild the line with evenly spaced samples along arc length. If you need the raw samples themselves, `sampleByNumber(...)` and `sampleByDistance(...)` expose them directly.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.bySimplifying(epsilon: Float): FLine
fun FLine.byArcLengthParameterizing(spacing: Float): FLine
fun FLine.sampleByNumber(steps: Int): List<Vec3>
fun FLine.sampleByDistance(distance: Float): List<Vec3>
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/cleanup_and_resampling.png" embed=true}
:::static
val raw = fline {
    moveTo(40, 140)
    for (i in 1..240) {
        val t = i / 240.0
        val x = 40 + t * 340
        val y = 140 + 55 * sin(t * 7.0 * PI) + 8 * sin(t * 60.0)
        lineTo(x, y)
    }
    thickness = 2.0
    color = vec(1.0, 1.0, 1.0, 0.25)
}

val simplified = raw.bySimplifying(epsilon = 1.5f).apply {
    thickness = 3.0
    color = vec(0.7, 0.9, 1.0, 0.75)
}

val resampled = simplified.byArcLengthParameterizing(spacing = 12f).apply {
    thickness = 1.5
    color = vec(1.0, 0.6, 0.2, 0.95)
    pointed = true
    pointSize = 1.0
    stroked = true
    filled = false
}

lines(raw, simplified, resampled, w = 420.0, h = 260.0, fitToSize = true)
```

Both of these move or thin the points of one line. When a transform bends straight stretches into
curves, as combing marbled ink does, [`line.marbled(...)`](marbling.md#how-it-works) adds points where
the result bends.

### Noise utilities (make it organic)

These reconstruct a new polyline by sampling your curve, perturbing the samples, and stitching them back together. `byOrientedGaussianNoising` and `byPerlinNoising` try to push mostly along the curve’s normal, which often looks more hand-drawn.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.byGaussianNoising(amplitude: Float, seed: Long = System.currentTimeMillis(), samples: Int = 100): FLine
fun FLine.byOrientedGaussianNoising(
    normalAmplitude: Float,
    tangentAmplitude: Float = 0f,
    seed: Long = System.currentTimeMillis(),
    samples: Int = 100,
): FLine
fun FLine.byPerlinNoising(
    amplitude: Float,
    frequency: Float = 1f,
    octaves: Int = 4,
    seed: Long = System.currentTimeMillis(),
    samples: Int = 100,
): FLine
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/noise_utilities_make_it_organic.png" embed=true}
:::static
fun base(dy: Double) = fline {
    moveTo(0, dy)
    cubicTo(80, dy - 60, 220, dy + 60, 300, dy)
}

fun ghost(dy: Double) = base(dy).apply {
    thickness = 4.0
    color = vec(1.0, 1.0, 1.0, 0.25)
}

// One row per kind of noise, each over a faint copy of the clean curve.
val gauss = base(0.0).byGaussianNoising(amplitude = 6f, seed = 1L, samples = 140).apply {
    thickness = 2.5
    color = vec(1.0, 0.6, 0.2, 0.9)
}

val oriented =
    base(110.0)
        .byOrientedGaussianNoising(normalAmplitude = 10f, tangentAmplitude = 1.5f, seed = 2L, samples = 140)
        .apply {
            thickness = 2.5
            color = vec(0.4, 1.0, 0.6, 0.9)
        }

val perlin = base(220.0).byPerlinNoising(amplitude = 12f, frequency = 0.02f, octaves = 4, seed = 3L, samples = 140).apply {
    thickness = 2.5
    color = vec(0.7, 0.9, 1.0, 0.9)
}

lines(ghost(0.0), gauss, ghost(110.0), oriented, ghost(220.0), perlin, w = 420.0, h = 340.0, fitToSize = true)
```

Top to bottom: `byGaussianNoising`, `byOrientedGaussianNoising` (mostly across the curve), `byPerlinNoising`.

### Smoothing a hand-drawn stroke {#filters-and-gp}

These functions resample your path and return a smoothed polyline. `byGaussianProcessInterpolating` fits a smooth curve through samples of the path; `byEmaFiltering` averages each point with the ones before it (an exponential moving average); `byOneEuroFiltering` smooths slow parts of the stroke heavily and fast parts lightly, so it removes jitter without lagging behind quick movements; `byAlphaBetaFiltering` tracks position and velocity together; and `byDriverSmoothing` steers a point that follows the path, rounding off its corners.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.byGaussianProcessInterpolating(
    trainingSamples: Int = 48,
    samples: Int = 200,
    lengthScale: Float = 0.15f,
    variance: Float = 1f,
    noise: Float = 1e-3f,
    dryWet: Float = 1f,
    wetModulator: ParameterFunction? = null,
    drawSamples: Boolean = false,
    seed: Long? = null,
): FLine

fun FLine.byEmaFiltering(
    alpha: Float = 0.18f,
    samples: Int = 200,
    dryWet: Float = 1f,
    wetModulator: ParameterFunction? = null,
): FLine

fun FLine.byOneEuroFiltering(
    minCutoffHz: Float = 1.5f,
    beta: Float = 0.03f,
    dCutoffHz: Float = 1f,
    fpsHint: Float = 60f,
    samples: Int = 200,
    dryWet: Float = 1f,
    wetModulator: ParameterFunction? = null,
): FLine

fun FLine.byAlphaBetaFiltering(
    alpha: Float = 0.25f,
    beta: Float = 0.08f,
    fpsHint: Float = 90f,
    samples: Int = 200,
    dryWet: Float = 1f,
    wetModulator: ParameterFunction? = null,
): FLine

enum class FLineDriverTargetUpdateMode {
    FORWARD_ONLY,
    WINDOWED_NEAREST,
    STICKY_WINDOWED_NEAREST,
}

data class FLineDriverSmoothingConfig(
    maxAngularVelocity: Float = 0.3f,
    maxAngularAcceleration: Float = 0.06f,
    lookaheadSamples: Int = 4,
    forwardSearchSamples: Int = 18,
    backwardSearchSamples: Int = 6,
    backwardRetargetHysteresis: Float = 0.15f,
    linearStepScale: Float = 1f,
    targetUpdateMode: FLineDriverTargetUpdateMode = FLineDriverTargetUpdateMode.STICKY_WINDOWED_NEAREST,
)

fun FLine.byDriverSmoothing(
    config: FLineDriverSmoothingConfig = FLineDriverSmoothingConfig(),
    samples: Int = 200,
    dryWet: Float = 1f,
    wetModulator: ParameterFunction? = null,
): FLine

fun FLine.byOneDollarFiltering(
    targetSamples: Int = 64,
    targetSize: Float = 200f,
    rotateToZero: Boolean = true,
    dryWet: Float = 1f,
    wetModulator: ParameterFunction? = null,
): FLine
```

- `byEmaFiltering` is a simple [exponential moving average](https://en.wikipedia.org/wiki/Exponential_smoothing) (cheap, effective, but it lags).
- `byOneEuroFiltering` adapts smoothing based on speed (good for interactive cursors/gestures; see the [1€ filter](https://cristal.univ-lille.fr/~casiez/1euro/)).
- `byAlphaBetaFiltering` is a light constant-velocity tracker (good for jitter + latency tradeoffs; [alpha-beta filter](https://en.wikipedia.org/wiki/Alpha_beta_filter)).
- `byDriverSmoothing` is a pursuit-style smoother: it samples the source, looks ahead on that sampled path, and steers a driver toward the target with bounded angular acceleration and bounded angular velocity. The search policy controls whether the driver can revisit earlier samples when they become closer.
- `byGaussianProcessInterpolating` fits a GP along arc length and draws coherent whole-curve samples with `drawSamples=true`. For posterior variances, full XYZ covariance, uncertainty bands, kernel choice, and scalar fields over 1D/2D/3D inputs, use the [Gaussian processes tutorial](gaussian_processes.md) and `FLine.gaussianProcess`.
- `byOneDollarFiltering` normalizes a gesture (rotate + scale + resample; the [$1 Recognizer](https://depts.washington.edu/madlab/proj/dollar/)) so noisy input becomes more comparable.

```diffstatic_runner {data-lang=kotlin screenshot="assets/filtering_interpolation_gaussian_process_ema_one_euro_alpha_beta_filters_and_gp.png" embed=true}
:::static
fun raw(dx: Double, dy: Double) = fline {
    moveTo(dx, dy)
    for (i in 1..240) {
        val t = i / 240.0
        lineTo(dx + t * 340, dy + 55 * sin(t * 7.0 * PI) + 11 * sin(t * 70.0))
    }
}

fun ghost(dx: Double, dy: Double) = raw(dx, dy).apply {
    thickness = 1.5
    color = vec(1.0, 1.0, 1.0, 0.25)
}

fun styled(f: FLine, c: Vec4) = f.apply {
    thickness = 3.0
    color = c
}

// A grid: each filter over a faint copy of the same noisy input.
val ema = styled(raw(0.0, 0.0).byEmaFiltering(alpha = 0.10f, samples = 220), vec(0.7, 0.9, 1.0, 0.95))
val oneEuro = styled(
    raw(400.0, 0.0)
        .byOneEuroFiltering(minCutoffHz = 1.0f, beta = 0.05f, dCutoffHz = 1.0f, fpsHint = 60f, samples = 220),
    vec(0.4, 1.0, 0.6, 0.95),
)
val ab = styled(
    raw(0.0, 170.0).byAlphaBetaFiltering(alpha = 0.25f, beta = 0.08f, fpsHint = 60f, samples = 220),
    vec(1.0, 0.6, 0.2, 0.95),
)
val gpMean = styled(
    raw(400.0, 170.0)
        .byGaussianProcessInterpolating(
            trainingSamples = 44,
            samples = 220,
            lengthScale = 0.11f,
            variance = 1f,
            noise = 0.02f,
            drawSamples = false,
        ),
    vec(1.0, 0.4, 0.4, 0.95),
)
// One-Dollar normalizes the gesture around the origin (rotated, scaled to 220, resampled), so it gets its own cell.
val oneDollar = styled(
    raw(0.0, 0.0).byOneDollarFiltering(targetSamples = 64, targetSize = 220f, rotateToZero = true),
    vec(0.8, 0.6, 1.0, 0.95),
) + vec(370, 340, 0)

lines(
    ghost(0.0, 0.0),
    ema,
    ghost(400.0, 0.0),
    oneEuro,
    ghost(0.0, 170.0),
    ab,
    ghost(400.0, 170.0),
    gpMean,
    oneDollar,
    w = 720.0,
    h = 480.0,
    fitToSize = true,
)
```

Row by row: EMA, One Euro; alpha-beta, the Gaussian-process mean; and below, the One-Dollar normalization of the same gesture.

#### Driver smoothing in 2D

```diffstatic_runner {data-lang=kotlin screenshot="assets/driver_smoothing_2d.png" embed=true}
:::static
val f = fline {
    moveTo(0, 0)
    cubicTo(10, 20, 30, 20, 20, 40)
    cubicTo(60, 20, 30, 20, 40, 20)
} * 3

val sweep =
    10.alphas { t ->
        f.byDriverSmoothing(
                config = FLineDriverSmoothingConfig(
                    maxAngularVelocity = 1f / (1f + t.f * 20f),
                    maxAngularAcceleration = 0.10f,
                    targetUpdateMode = FLineDriverTargetUpdateMode.FORWARD_ONLY,
                    forwardSearchSamples = 20,
                ),
                samples = 180,
            )
            .apply {
                filled = false
                stroked = true
                thickness = 3.0
                color = vec(
                    0.28 + t * 0.58,
                    0.94 - t * 0.24,
                    1.0 - t * 0.36,
                    0.90,
                )
            } + vec(t * 300.0, 0.0)
    }

lines(sweep, w = 720.0, h = 220.0, fitToSize = true)
```

Here one path is chased with different turning limits. On the left the driver can turn quickly, so it hugs the source. As `maxAngularVelocity` drops, the chased line has to commit earlier and sweep wider.

#### Driver smoothing in 3D

```diffstatic_runner {data-lang=kotlin screenshot="assets/driver_smoothing_3d.png" embed=true wait="1.0" capture="box" open-outputs="true" w="1200"}
:::static
val f = fline {
    moveTo(0, 0, 0)
    cubicTo(30, 10, 20, 2, 30, 20, 20, 40)
    cubicTo(20, 60, 20, 2, 30, -50, 40, 20)
} * 3

val sweep3d =
    10.alphas { t ->
        f.byDriverSmoothing(
                config = FLineDriverSmoothingConfig(
                    maxAngularVelocity = 1f / (1f + t.f * 20f),
                    maxAngularAcceleration = 0.10f,
                    targetUpdateMode = FLineDriverTargetUpdateMode.FORWARD_ONLY,
                    forwardSearchSamples = 20,
                ),
                samples = 180,
            )
            .apply {
                filled = false
                stroked = true
                thickness = 3.0
                color = vec(
                    0.32 + t * 0.54,
                    0.86 - t * 0.22,
                    1.0 - t * 0.26,
                    0.88,
                )
            } + vec(t * 300.0, 0.0, 0.0)
    }

threeLines(sweep3d, channel = "driver3d", height = 430, editable = false)
```

Here the source curve bends through depth, and the smoothed curves follow it in 3D. The driver
uses quaternions to turn towards its lookahead target, with bounds on angular acceleration and
velocity.

### Offsetting / parallel curves

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.byOffsetting(distance: Float, samples: Int = 50): FLine` | Samples the path and displaces each point along its XY normal by `distance`, returning a polyline of `samples` points **per segment**. |
| `fun FLine.byCreatingParallelCurves(distance: Float, samples: Int = 50): Pair<FLine, FLine>` | Returns two offsets, first at `-distance` and then at `+distance`. Use the pair as the two sides of a stroke or ribbon. |

</div>

Offsetting creates a curve parallel to the original at a given distance, for stroke outlines and tubes.

```diffstatic_runner {data-lang=kotlin screenshot="assets/offsetting_parallel_curves.png" embed=true}
:::static
val base = fline {
    moveTo(60, 180)
    cubicTo(120, 20, 260, 280, 360, 120)
    thickness = 3.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

val (l, r) = base.byCreatingParallelCurves(distance = 12f, samples = 80)

val left = l.apply {
    color = vec(0.4, 1.0, 0.6, 1.0)
    thickness = 3.0
}
val right = r.apply {
    color = vec(1.0, 0.4, 0.4, 1.0)
    thickness = 3.0
}

lines(base, left, right, w = 420.0, h = 260.0, fitToSize = true)
```

### Variable-width strokes: the swept-circle envelope

Turn a pen's path and pressure into a filled stroke. These functions build the outline and let you
compare it with another one.

See [`sweptCircleStroke`](reference/graphics.md#flinethickening-kt--sweptcirclestroke) and [`FLine.bySweptCircleEnveloping`](reference/graphics.md#flinethickening-kt--bysweptcircleenveloping) for the outline controls,
and [`thinPenSamples`](reference/graphics.md#flinethickening-kt--thinpensamples) and [`penCorners`](reference/graphics.md#flinethickening-kt--pencorners) for preparing tablet samples.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.bySweptCircleEnveloping(radius: ParameterFunction, samples: Int = 200, sampler: FLineSampler? = null, flatness: Double = 0.25): FLineRibbon` | The outline of a circle of radius `radius(t)` swept along the line, with round ends. `left` and `right` are the two flanks; `shell` is the filled outline. |
| `fun sweptCircleStroke(knots: List<Vec3>, samplesPerSegment: Int = 24, flatness: Double = 0.25, corners: Collection<Int> = emptyList()): FLineRibbon` | The same outline for pen samples: each knot is `(x, y, r)`, joined by cubic Béziers in all three, with tangents from the neighbouring knots. At the knots listed in `corners` the path turns sharply, with a round join. |
| `fun sweptCircleBeziers(knots: List<Vec3>, corners: Collection<Int> = emptyList()): List<List<Vec3>>` | The Bézier spans `sweptCircleStroke` uses, four `(x, y, r)` control points each. |
| `fun sweptCircleDegenerateSpans(knots: List<Vec3>, corners: Collection<Int> = emptyList()): List<ClosedFloatingPointRange<Double>>` | Where the radius changes faster than the centre moves, so there is no envelope. Span `i` covers knots `i` to `i + 1`. |
| `fun thinPenSamples(knots: List<Vec3>, tolerance: Double = 0.5, widthSmoothing: Double = 3.0): List<Vec3>` | Fewer pen samples for the same stroke: averages the radius over `widthSmoothing` units of path, then drops every knot within `tolerance` of the line between its kept neighbours. |
| `fun penCorners(knots: List<Vec3>, degrees: Double = 60.0): List<Int>` | The knots where the path turns by more than `degrees`, for `corners`. |
| `fun Mark.penKnots(width: Double, exponent: Double = 1.75): List<Vec3>` | A drawing-layer stroke as pen samples, radius `width · pressure^exponent`. |
| `fun FLine.outlineDistanceTo(other: FLine, flatness: Double = 0.1): Double` | The largest distance between two outlines' boundaries, for checking one against another. |

</div>

A pen stroke is a list of samples: where the pen was and how hard it pressed. Give each sample a radius, `r = w · p^1.5` to `w · p^2` for pressure `p`, and the stroke is the shape a circle of that radius sweeps as it travels through the samples. There are three ways to fill in between samples, from cheap to smooth: a *pill* per span (a fixed radius, the span's average), a *trapezoid pill* per span (the radius changes linearly, and the flanks are the straight lines touching both end circles), and a *swept spline*, where `x`, `y` and `r` are all joined by one cubic Bézier through every sample. Here is a quick hand-written "o" of fourteen samples, drawn all three ways:

```diffstatic_runner {data-lang=kotlin screenshot="assets/swept_circle_o.png" wait="1.0" capture="box" open-outputs="true" embed=true name="fline-swept-o"}
:::static
// A quick hand-written "o": fourteen pen samples, pressure rising and falling.
val w = 20.0
val knots =
    (0..13).map { i ->
        val a = 2.2 + 2 * PI * i / 12.5
        val p = 0.3 + 0.7 * sin(PI * i / 13)
        val r = w * p.pow(1.75)
        vec(90 + 70 * cos(a) * (1 + 0.04 * i), 100 + 80 * sin(a), r)
    }

fun ink(f: FLine, dx: Double) = (f + vec(dx, 0.0)).apply {
    filled = true
    stroked = false
    color = vec(0.95, 0.95, 0.9, 1.0)
}

// pill: each span at its mean radius
val pills = knots.zipWithNext { a, b ->
    val m = (a.z + b.z) / 2
    sweptCircleStroke([vec(a.x, a.y, m), vec(b.x, b.y, m)]).shell
}
// trapezoid pill: each span straight, radius linear from end to end
val trapezoids = knots.zipWithNext { a, b -> sweptCircleStroke([a, b]).shell }
// swept spline: cubic Béziers in (x, y, r) through every sample
val spline = sweptCircleStroke(knots).shell

val samples = knots.map { k ->
    fline {
        moveTo(k.x, k.y)
        lineTo(k.x + 0.01, k.y)
    }
        .apply {
            pointed = true
            pointSize = 1.5
            color = vec(1.0, 0.4, 0.3, 1.0)
        }
}

lines(
    pills.map { ink(it, 0.0) } +
        trapezoids.map { ink(it, 220.0) } +
        ink(spline, 440.0) +
        samples +
        samples.map { it + vec(220.0, 0.0) } +
        samples.map { it + vec(440.0, 0.0) },
    w = 900.0,
    h = 280.0,
    fitToSize = true,
)
```

The pills show a knuckle at every sample. The trapezoid pills are smooth in width but still a polygon in direction. The spline is smooth in both.

A circle growing as it moves touches its neighbour behind the centre. To find the flank, offset the centre by `r` along a normal tilted back by an angle `θ`, where `sin θ = r′ / |P′|`: the rate the radius grows divided by the speed of the centre. `byVariableRibboning` offsets along the untilted normal and cuts the ends square. Below, one cubic swells from a radius of 2 to about 17 and back. The faint circles show the sweep, blue is `bySweptCircleEnveloping`, and orange is `byVariableRibboning` at the same width:

```diffstatic_runner {data-lang=kotlin screenshot="assets/swept_circle_cubic.png" wait="1.0" capture="box" open-outputs="true" embed=true name="fline-swept-cubic"}
:::static
// One cubic whose radius swells from 2 to about 17 and back to 2: the envelope against the plain ribbon.
val centre = fline {
    moveTo(0, 0)
    cubicTo(40, 45, 80, -30, 120, 20)
}
val radius = parameterFromLambda { t, _ -> 2f + 26f * t * t * (1f - t) * 4f }

val swept = centre.bySweptCircleEnveloping(radius, samples = 200, flatness = 0.02)
val ribbon = centre.byVariableRibboning(parameterFromLambda { t, p -> 2f * radius.evaluate(t, p) }, samples = 200)
// reference: the union of 1500 discs along the line
val reference = centre.byJtsVariableBuffering(
    numSamples = 1500,
    distance = { t -> radius.evaluate(t.toFloat(), vec(0f, 0f, 0f)).toDouble() },
)

println("swept envelope: %.3f from the union of discs".format(swept.shell.outlineDistanceTo(reference)))
println("byVariableRibboning: %.3f".format(ribbon.outlineDistanceTo(reference)))

val circles =
    centre.sampleSeries(17).map { s ->
        val r = radius.evaluate(s.t, s.point).toDouble()
        fline { circle(s.point.x.toDouble(), s.point.y.toDouble(), r) }
            .apply {
                thickness = 0.8
                color = vec(1.0, 1.0, 1.0, 0.35)
            }
    }
val outlines: List<FLine> = [
    centre.copy().apply { color = vec(1.0, 1.0, 1.0, 0.5) },
    ribbon.copy().apply {
        color = vec(1.0, 0.45, 0.3, 1.0)
        thickness = 1.5
    },
    swept.left.copy().apply {
        color = vec(0.4, 0.9, 1.0, 1.0)
        thickness = 2.0
    },
    swept.right.copy().apply {
        color = vec(0.4, 0.9, 1.0, 1.0)
        thickness = 2.0
    },
]
lines(
    circles + outlines,
    w = 900.0,
    h = 380.0,
    fitToSize = true,
)
```

Against the union of 1500 circles along the line, the envelope is within 0.22 units (most of that is the reference itself, which draws each circle as a polygon); the ribbon is 2 units out, the radius at its square ends, and it falls inside the circles on the flank where the radius grows fastest.

Where `|r′| ≥ |P′|`, the pen pressing harder faster than it moves, a circle contains its neighbours and there is no envelope at all. On each Bézier span `|P′|² − r′²` is a polynomial of degree four, and `sweptCircleDegenerateSpans` finds its roots. `left` and `right` stop there, and `shell` fills the span with the circles themselves, so it stays one filled shape. Here the pen nearly stops at the middle sample and presses down:

```diffstatic_runner {data-lang=kotlin screenshot="assets/swept_circle_degenerate.png" wait="1.0" capture="box" open-outputs="true" embed=true name="fline-swept-degenerate"}
:::static
// The pen nearly stops and presses: around the middle sample the radius changes faster than
// the centre moves, and the circle swallows itself.
val knots = [
    vec(0.0, 0.0, 4.0),
    vec(60.0, 20.0, 7.0),
    vec(66.0, 22.0, 30.0),
    vec(72.0, 20.0, 8.0),
    vec(150.0, 0.0, 4.0),
]
val spans = sweptCircleDegenerateSpans(knots)
println("no envelope on " + spans.joinToString { "%.4f..%.4f".format(it.start, it.endInclusive) })

val outline = sweptCircleStroke(knots)
val beziers = sweptCircleBeziers(knots)
val path = fline {
    moveTo(beziers[0][0].x, beziers[0][0].y)
    for (b in beziers) cubicTo(b[1].x, b[1].y, b[2].x, b[2].y, b[3].x, b[3].y)
}
lines(
    outline.shell.copy().apply {
        filled = true
        stroked = false
        color = vec(0.95, 0.95, 0.9, 0.35)
    },
    outline.left.copy().apply {
        color = vec(0.4, 0.9, 1.0, 1.0)
        thickness = 2.0
    },
    outline.right.copy().apply {
        color = vec(0.4, 0.9, 1.0, 1.0)
        thickness = 2.0
    },
    path.copy().apply { color = vec(1.0, 1.0, 1.0, 0.6) },
    w = 900.0,
    h = 320.0,
    fitToSize = true,
)
```

A stroke from the [drawing layer](drawing_and_notation.md) carries its pressure. `Mark.points` and `Mark.pressures` give the pen samples, so the stroke can be outlined at the width it was drawn. This box writes the stroke itself, with `pressure =`, so that the page has one to read; a stroke drawn with a tablet pen reads the same way:

```diffstatic_runner {data-lang=kotlin screenshot="assets/swept_circle_notation.png" wait="1.0" capture="box" open-outputs="true" embed=true name="fline-swept-notation"}
:::static
// Write a pressure stroke onto the drawing layer, then read it back as pen samples.
notation {
    stroke(
        (0..40).map { i -> vec(-300.0 + 9.0 * i, 420.0 + 40.0 * sin(i / 5.0)) },
        name = "ink",
        pressure = { 0.15 + 0.85 * sin(PI * it).pow(0.7) },
    )
}
val mark = notation.named("ink")!!
val knots = mark.points.zip(mark.pressures) { p, pressure -> vec(p.x, p.y, 12.0 * pressure.pow(1.75)) }
val outline = sweptCircleStroke(knots)
println("${knots.size} pen samples, ${sweptCircleDegenerateSpans(knots).size} spans without an envelope")
lines(
    outline.shell.copy().apply {
        filled = true
        stroked = false
        color = vec(0.95, 0.95, 0.9, 1.0)
    },
    w = 900.0,
    h = 260.0,
    fitToSize = true,
)
```

#### Tablet strokes: `thinPenSamples(...)`

A tablet reports a point every pixel or two, with pressure that wobbles a little from one point to the next. Outline the raw stroke and you may have hundreds of Bézier spans to draw. Where the pen moves slowly, the width can change faster than the pen moves, leaving short spans with no envelope. `thinPenSamples` averages the radius over a few units of path, then keeps only the knots needed to stay within `tolerance` of the rest. It leaves positions alone, so corners stay sharp. Below, a stroke of a thousand samples is drawn as recorded (top) and thinned (bottom), with its knots marked:

```diffstatic_runner {data-lang=kotlin screenshot="assets/swept_circle_thinned.png" wait="1.0" capture="box" open-outputs="true" embed=true name="fline-swept-thinned"}
:::static
// A tablet-like stroke: a point every 0.6 units, and pressure with a little sensor wobble.
val rnd = java.util.Random(1)
val raw =
    (0 until 1000).map { i ->
        val s = i / 999.0
        val p = (0.15 + 0.85 * sin(PI * s).pow(0.7) + 0.03 * rnd.nextGaussian()).coerceIn(0.0, 1.0)
        vec(600 * s, 60 * sin(9 * s) + 0.1 * rnd.nextGaussian(), 12 * p.pow(1.75))
    }
val thin = thinPenSamples(raw, tolerance = 0.5)

val rawOutline = sweptCircleStroke(raw, samplesPerSegment = 4).shell
val thinOutline = sweptCircleStroke(thin).shell
println("raw: ${raw.size} samples, ${sweptCircleDegenerateSpans(raw).size} spans without an envelope")
println("thinned: ${thin.size} samples, ${sweptCircleDegenerateSpans(thin).size} spans without an envelope")

fun ink(f: FLine, dy: Double) = (f + vec(0.0, dy)).apply {
    filled = true
    stroked = false
    color = vec(0.95, 0.95, 0.9, 1.0)
}
fun dots(knots: List<Vec3>, dy: Double, size: Double) = knots.map { k ->
    fline {
        moveTo(k.x, k.y + dy)
        lineTo(k.x + 0.01, k.y + dy)
    }
        .apply {
            pointed = true
            pointSize = size
            color = vec(1.0, 0.4, 0.3, 1.0)
        }
}
lines(
    [ink(rawOutline, 0.0), ink(thinOutline, 170.0)] + dots(raw, 0.0, 0.5) + dots(thin, 170.0, 1.2),
    w = 900.0,
    h = 380.0,
    fitToSize = true,
)
```

The raw stroke's edge follows the widest circles, so the pressure wobble makes it lumpy. The thinned stroke has a smoother width and uses about sixty knots; its outline is also several times faster to build.

The spline's tangents are shared out between the two spans at each knot by their lengths. A pen bunches its samples where it slows down, and thinning leaves long and short spans side by side. With an equal share, a short span next to a long one overshoots in a loop.

#### Sharp turns: `penCorners(...)`

The spline passes smoothly through every knot, rounding off the point of a "v" or the corners of a "z" and overshooting them. Pass the knots that should stay sharp as `corners`: each side takes its direction from its own span, and a circle makes the round join at the corner. `penCorners` finds knots where the path turns by more than a chosen angle. Run it on thinned samples; on raw tablet points, every small wobble can look like a sharp turn. Here is a "z" written quickly, smooth (left) and with its corners kept (right):

```diffstatic_runner {data-lang=kotlin screenshot="assets/swept_circle_corners.png" wait="1.0" capture="box" open-outputs="true" embed=true name="fline-swept-corners"}
:::static
// A "z" written quickly: a sample every 1.5 units along three strokes, pressing less as it goes.
val turns = [vec(0.0, 0.0), vec(160.0, 0.0), vec(0.0, 140.0), vec(160.0, 140.0)]
val path =
    turns
        .zipWithNext { a, b ->
            val n = ((a dist b) / 1.5).toInt()
            (0 until n).map { j -> a lerp j.toDouble() / n to b }
        }
        .flatten() + turns.last()
val raw = path.mapIndexed { i, p -> vec(p.x, p.y, 9.0 * (0.95 - 0.5 * i / path.size).pow(1.75)) }

val knots = thinPenSamples(raw)
val corners = penCorners(knots)
println("${raw.size} samples thin to ${knots.size}; corners at $corners")

fun ink(f: FLine, dx: Double) = (f + vec(dx, 0.0)).apply {
    filled = true
    stroked = false
    color = vec(0.95, 0.95, 0.9, 1.0)
}
val smooth = sweptCircleStroke(knots).shell
val sharp = sweptCircleStroke(knots, corners = corners).shell
lines(ink(smooth, 0.0), ink(sharp, 260.0), w = 900.0, h = 320.0, fitToSize = true)
```

#### Outlining strokes as they are drawn

`Mark.penKnots(width)` reads a drawing-layer stroke as pen samples, radius `width · pressure^1.75`. A stroke drawn with a mouse has no pressure, and reads at full width. Together with `notation.onStroke` this outlines each stroke when you lift the pen, at the width it was drawn:

```diffstatic {data-lang=kotlin}
// Outline every stroke drawn by hand from now on, at the width the pen pressed.
val inked = mutableListOf<FLine>()
notation.onStroke { mark ->
    val knots = thinPenSamples(mark.penKnots(10.0))
    inked +=
        sweptCircleStroke(knots, corners = penCorners(knots)).shell.apply {
            filled = true
            stroked = false
            color = vec(0.95, 0.95, 0.9, 1.0)
        }
    lines(inked, w = 900.0, h = 400.0, fitToSize = true)
}
```

This box only does something when you draw, so there is no picture of it here. Run it, open the drawing layer (++alt+d++) and draw with a pen.

#### In a Vulkan scene

`shell` is an ordinary filled `FLine`. To draw it in a Vulkan scene, turn it into triangles with `FLine.tessellate` (or `trianglesOut`, which writes them straight into vertex buffers) and give those to a `Mesh` with `primitiveType = triangles`, as in [Hello triangle, first attempt](afield_four_graphics.md#hello-triangle-first-attempt). The tessellation keeps holes, so the inside of an "o" stays empty. `SweptCircleEnvelopeTest` checks this on a ring-shaped stroke, whose triangles cover the ring's area and not its centre. For a filled shape whose curved edge stays smooth at any size, [Slug filled paths](slug_paths.md) draws the outline itself in the fragment shader instead of its triangles.

This box sits beneath a renderer box and draws the "o" from the top of this section beside a "z" with its corners kept. Its `vertex` and `fragment` shaders are the pass-through pair from that first triangle, with the fragment shader returning `fcol` unchanged:

```diffstatic_runner {data-lang=kotlin screenshot="assets/swept_circle_gpu.png" alt="a hand-written o, thick on its right side and with a thin tail at the lower left, beside a z whose top bar is heavier than its bottom one, both cream on black in a native Vulkan window; the inside of the o is empty and the corners of the z are sharp" wait="0.25" timeout="30" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="fline-swept-gpu" macro-file="../../dev_docs/agents/transcripts/variable_width_strokes_gpu.yaml" capture-box="swept_gpu"}
// A hand-written "o" and a quickly written "z", outlined as swept circles and filled on the GPU.
val w = 20.0
val o =
    (0..13).map { i ->
        val a = 2.2 + 2 * PI * i / 12.5
        val p = 0.3 + 0.7 * sin(PI * i / 13)
        vec(90 + 70 * cos(a) * (1 + 0.04 * i), 100 + 80 * sin(a), w * p.pow(1.75))
    }
val z = [vec(240.0, 30.0, 9.0), vec(400.0, 30.0, 8.0), vec(240.0, 170.0, 6.0), vec(400.0, 170.0, 4.0)]
val shells = [sweptCircleStroke(o).shell, sweptCircleStroke(z, corners = penCorners(z)).shell]

// The shells become triangles: tessellate keeps the hole inside the "o".
val strokeVertices = ArrayList<Vec3>()
val strokeIndices = ArrayList<Int>()
for (s in shells) s.tessellate { v, idx ->
    val base = strokeVertices.size
    for (k in 0 until v.size / 3) strokeVertices += vec(v[3 * k], v[3 * k + 1], 0f)
    idx.forEach { strokeIndices += base + it }
}
println("${strokeVertices.size} vertices, ${strokeIndices.size / 3} triangles")

// Page coordinates have y down; clip space has y up and runs -1..1 across the window.
val aspect = window.width.toDouble() / window.height
renderer += moduleHere {
    primitiveType = triangles

    +Mesh("strokes") {
        set(strokeVertices.size, strokeIndices.size) {
            for (c in strokeVertices) {
                pos.add((c.x - 225) / 240 / aspect, -(c.y - 100) / 240, 0)
                col.add(0.95, 0.95, 0.9, 1)
            }
            for (t in strokeIndices.chunked(3)) tri.add(t[0], t[1], t[2])
        }
    }
}
```

??? aside "Where this method comes from"
    The construction follows Luther Tychonievich's post
    [Variable-width Bézier strokes](https://luthert.web.illinois.edu/blog/posts/775.html)
    (CC BY-NC-SA): the pressure-to-radius curve, Béziers in `(x, y, r)` with neighbour tangents, the
    tilted normal and the case where the circle swallows itself. The code and figures here are
    Field's own. `SweptCircleEnvelopeTest` pins the analytic cases: a constant radius equals
    `byBidirectionalOffsetting`, a linear radius on a straight line lies on the two tangent lines,
    the degenerate span ends are roots of `|P′|² − r′²`, and the 0.025 against 2.0 outline error
    against a finely drawn union of circles. Later additions pin a kept corner at constant radius
    (it equals the round-joined buffer of the polyline, to 0.03), a turn tighter than the radius
    (the shell is still the union of the circles), the thinned thousand-sample stroke (61 knots, no
    span without an envelope, closer to the noise-free stroke than the raw one) and the ring that
    tessellates with its hole.

### Dashing

Breaks a path into multiple `FLine`s representing dash segments. Both lengths are measured *along
the curve*, and each dash follows the curve rather than cutting across it — `resolution` is the
longest straight piece used to do that, so lower it if a dash around a tight bend still looks
faceted.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.byDashing(dashLength: Float, gapLength: Float, resolution: Float = 2f): List<FLine>
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/dashing.png" embed=true}
:::static
val f = fline {
    moveTo(50, 180)
    cubicTo(120, 20, 300, 280, 350, 120)
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

val dashes =
    f.byDashing(dashLength = 18f, gapLength = 10f).mapIndexed { i, seg ->
        seg.apply {
            thickness = 1.0
            color = if (i % 2 == 0) vec(1.0, 0.7, 0.2, 1.0) else vec(0.4, 1.0, 0.6, 1.0)
        }
    }

lines(dashes, w = 420.0, h = 260.0, fitToSize = true)
```

### Intersections

To find where two curves cross in the xy plane, use `crossings2D`; `selfCrossings2D` finds loops and crossings inside a single stroke. Each hit has its `point` and its `t` on both lines; [Crossings, bounds and orientation](#crossings-bounds-and-orientation) has the details.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.crossings2D(other: FLine, tolerance: Float = 0.01f): List<FLineCrossing>
fun FLine.selfCrossings2D(tolerance: Float = 0.01f): List<FLineCrossing>
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/intersections.png" embed=true}
:::static
val a = fline {
    moveTo(40, 130)
    cubicTo(140, -40, 260, 300, 380, 130)
    thickness = 4.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

// A straight line that crosses the S three times.
val b = fline {
    moveTo(40, 100)
    lineTo(380, 160)
    thickness = 3.0
    color = vec(0.7, 0.9, 1.0, 0.9)
}

val hits = a.crossings2D(b, tolerance = 1f).map { it.point }
val hitDots = polylineFrom(hits.map { it.v2 }).apply {
    pointed = true
    pointSize = 2.0
    stroked = false
    filled = true
    color = vec(1.0, 0.5, 0.2, 1.0)
}

lines(a, b, hitDots, w = 420.0, h = 260.0, fitToSize = true)
```

### Curvature + tangents/normals

Curvature is how fast the direction is turning. These helpers find corners and other features, and are useful for debugging and stylization.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.curvatureAnalysis(samples: Int = 100): List<Pair<Vec3, Float>>
fun FLine.findHighCurvaturePoints(threshold: Float = 0.1f, samples: Int = 100): List<Vec3>
fun FLine.byCurvatureAdaptiveSampling(minSamples: Int = 20, maxSamples: Int = 200): FLine

fun FLine.byCreatingTangentLines(samples: Int = 20, length: Float = 10f): List<FLine>
fun FLine.byCreatingNormalLines(samples: Int = 20, length: Float = 10f): List<FLine>
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/curvature_tangents_normals.png" embed=true}
:::static
val f = fline {
    moveTo(60, 190)
    cubicTo(120, 20, 260, 280, 360, 120)
    thickness = 2.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

val tangents = f.byCreatingTangentLines(samples = 18, length = 22f).onEach {
    it.thickness = 1.5
    it.color = vec(0.7, 0.9, 1.0, 0.7)
}

val normals = f.byCreatingNormalLines(samples = 18, length = 18f).onEach {
    it.thickness = 1.5
    it.color = vec(0.4, 1.0, 0.6, 0.7)
}

val highCurvature = f.findHighCurvaturePoints(threshold = 0.02f, samples = 120)
val corners =
    if (highCurvature.isEmpty()) emptyList()
    else
        [
            polylineFrom(highCurvature.map { it.v2 }).apply {
                pointed = true
                pointSize = 1.2
                stroked = false
                filled = true
                color = vec(1.0, 0.5, 0.2, 1.0)
            },
        ]

lines([f] + tangents + normals + corners, w = 420.0, h = 260.0, fitToSize = true)
```

### Convex hull + inflections

`byConvexHull2D()` wraps a stroke’s points with a tight convex polygon (useful for quick outlines and coarse collision). Splitting at inflections breaks a curve into pieces that each bend one way.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.byConvexHull2D(): FLine
fun FLine.bySplittingAtInflections(): List<FLine>
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/convex_hull_inflections.png" embed=true}
:::static
val scribble = fline {
    moveTo(60, 160)
    cubicTo(120, 10, 160, 280, 220, 120)
    cubicTo(280, -10, 320, 280, 360, 140)
    thickness = 3.0
    color = vec(1.0, 1.0, 1.0, 0.6)
}

val hull = scribble.byConvexHull2D().apply {
    filled = true
    stroked = true
    thickness = 2.0
    color = vec(0.4, 1.0, 0.6, 0.20)
}

val pieces =
    scribble.bySplittingAtInflections().mapIndexed { i, p ->
        p.apply {
            thickness = 4.0
            color = if (i % 2 == 0) vec(1.0, 0.5, 0.2, 0.65) else vec(0.7, 0.9, 1.0, 0.65)
        }
    }

// A dot where each piece begins: the inflections, plus the start.
val splits = pieces.map { p ->
    val s = p.sampleByNumber(2).first()
    fline {
        moveTo(s.x, s.y)
        lineTo(s.x + 0.001, s.y + 0.001)
        pointed = true
        pointSize = 1.5
        stroked = false
        color = vec(1.0, 1.0, 1.0, 1.0)
    }
}

lines([hull] + pieces + splits, w = 420.0, h = 260.0, fitToSize = true)
```

## Parameterized operations (vary along the curve)

Sometimes you want an effect that changes along the path: offset more near one end, add noise only in the middle, or scale based on curvature. A `ParameterFunction` is a number that varies with position along the curve.

```diffstatic {data-lang=kotlin}
:::static
interface ParameterFunction {
    fun evaluate(t: Float, position: Vec3): Float
}

class ConstantParameter(val value: Float) : ParameterFunction
class LinearParameter(val start: Float, val end: Float) : ParameterFunction
class SineParameter(val amplitude: Float, val frequency: Float, val phase: Float = 0f, val offset: Float = 0f) :
    ParameterFunction
class DistanceParameter(val point: Vec3, val minValue: Float, val maxValue: Float, val maxDistance: Float) :
    ParameterFunction
class CurvatureParameter(val line: FLine, val minValue: Float, val maxValue: Float, val maxCurvature: Float = 1f) :
    ParameterFunction

fun parameterFromLambda(func: (t: Float, pos: Vec3) -> Float): ParameterFunction

fun FLine.byOffsettingParameterized(distanceFunc: ParameterFunction, samples: Int = 100): FLine
fun FLine.byNoisingParameterized(
    amplitudeFunc: ParameterFunction,
    seed: Long = System.currentTimeMillis(),
    samples: Int = 100,
): FLine
fun FLine.byScalingParameterized(scaleFunc: ParameterFunction, center: Vec2 = vec(0f, 0f), samples: Int = 100): FLine
```

This example varies a *scale factor* along the same base curve, about a fixed centre. A `SineParameter` makes the curve breathe in and out as you travel it, and a `DistanceParameter` makes it swell the farther a point sits from a chosen “quiet point”. (`byOffsettingParameterized` and `byNoisingParameterized` vary an offset or a jitter along the curve normal the same way; scaling is shown here because it reads cleanly in a single still.)

```diffstatic_runner {data-lang=kotlin screenshot="assets/parameterized_operations_vary_along_the_curve.png" wait="1.0" capture="box" open-outputs="true" embed=true name="fline-parameterized"}
:::static
// A multi-segment base curve. byScalingParameterized samples along the whole
// path and scales each sample about a fixed centre by a per-position factor.
val base = fline {
    moveTo(60, 300)
    cubicTo(180, 40, 300, 40, 420, 300)
    cubicTo(520, 470, 660, 470, 760, 220)
}
val centre = vec(410f, 260f)

val clean = base.copy().apply {
    thickness = 4.0
    color = vec(1.0, 1.0, 1.0, 0.35)
}

// Scale oscillates along the path (0.72 .. 1.28): the curve breathes in and out.
val breathing =
    base
        .byScalingParameterized(
            scaleFunc = SineParameter(amplitude = 0.28f, frequency = 3.0f, phase = 0f, offset = 1.0f),
            center = centre,
            samples = 220,
        )
        .apply {
            thickness = 3.0
            color = vec(0.7, 0.9, 1.0, 0.9)
        }

// Scale grows with distance from a quiet point (0.9 near it .. 1.5 far away):
// the curve hugs the base near the point and swells away from it.
val quietPoint = vec(120, 120, 0)
val swell = DistanceParameter(point = quietPoint, minValue = 0.9f, maxValue = 1.5f, maxDistance = 620f)
val flared = base.byScalingParameterized(scaleFunc = swell, center = centre, samples = 220).apply {
    thickness = 4.5
    color = vec(1.0, 0.6, 0.2, 0.9)
}

val qp = fline {
    moveTo(quietPoint.x, quietPoint.y)
    lineTo(quietPoint.x + 0.001, quietPoint.y + 0.001)
    pointed = true
    pointSize = 6.0
    stroked = false
    filled = true
    color = vec(0.4, 1.0, 0.6, 1.0)
}

lines(clean, breathing, flared, qp, w = 900.0, h = 520.0, fitToSize = true)
```

### Curve combination utilities

These helpers sample two curves and combine their points, or map one curve onto another using closest-point projection.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.byAddingWith(other: FLine, samples: Int = 100): FLine
fun FLine.bySubtractingWith(other: FLine, samples: Int = 100): FLine
fun FLine.byMultiplyingWith(other: FLine, samples: Int = 100): FLine

fun FLine.byProjectingOnto(other: FLine, samples: Int = 100): FLine
fun FLine.byInverting(center: Vec2 = vec(0f, 0f), radius: Float = 100f, samples: Int = 100): FLine
```

`byInverting` is [geometric inversion](https://en.wikipedia.org/wiki/Inversion_%28geometry%29); if you want the bigger picture, see [inversive geometry](https://en.wikipedia.org/wiki/Inversive_geometry).

```diffstatic_runner {data-lang=kotlin screenshot="assets/curve_combination_utilities.png" embed=true}
:::static
// A smooth target curve (a circle-ish polyline)
val center = vec(210.0, 130.0)
val radius = 95.0

val circle = fline {
    breakNext()
    for (i in 0..140) {
        val a = (i / 140.0) * PI * 2.0
        val p = vec(center.x + radius * cos(a), center.y + radius * sin(a))
        lineTo(p)
    }
    thickness = 8.0
    color = vec(1.0, 1.0, 1.0, 0.35)
}

// A “messy” version of it
val messy = circle.byPerlinNoising(amplitude = 26f, frequency = 0.03f, octaves = 4, seed = 10L, samples = 180).apply {
    thickness = 2.5
    color = vec(1.0, 0.6, 0.2, 0.65)
}

// Project the messy samples back onto the circle: the green dots land on the pale band.
val projected = messy.byProjectingOnto(circle, samples = 60).apply {
    thickness = 1.5
    pointed = true
    pointSize = 3.0
    color = vec(0.4, 1.0, 0.6, 1.0)
}

lines(circle, messy, projected, w = 420.0, h = 260.0, fitToSize = true)
```

### Wiggling one line along another: `wiggledBy(...)`

`path.wiggledBy(wave)` lays `wave` along `path`. The wave's x says how far along the path a point goes, and its y pushes the point out along the path's normal. A wave that doubles back in x doubles back along the path, so loops come through as loops.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.wiggledBy(
    a: FLine,
    repeats: Int = 1,
    subtractChord: Boolean = true,
    amplitude: Number = 1.0,
    resolution: Int = 200,
    up: Vec3? = Vec3(0f, 0f, 1f),
): FLine

fun FLine.sweptFrames(samples: Int = 400, up: Vec3? = Vec3(0f, 0f, 1f)): SweptFrames?
```

`repeats` plays the wave back that many times, each copy over an equal share of the path. `amplitude` scales the sideways push. With `subtractChord` on (the default), the wave is read relative to the straight line from its start to its end, so a wave drawn on a slope wiggles just as well as a level one, and each copy starts and ends on the path. Turn it off and the wave is read in world axes: its y is measured from y = 0, so whatever height it gains by its end stays in the result.

Below, the same sloped wave goes along one curve three ways: once with the slope removed, eight times, and once with the slope kept (orange), which leaves the end of the line up off the curve.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/wiggled_by_2d.png" embed=true}
:::static
// A wave drawn on a slope: two bumps and a little ripple.
val wave = fline {
    moveTo(0, 0)
    for (i in 1..120) {
        val x = i / 120.0
        lineTo(x, 0.6 * x + Math.sin(x * 4 * Math.PI) * 0.25 + Math.sin(x * 14 * Math.PI) * 0.05)
    }
}

val path = fline {
    moveTo(30, 60)
    cubicTo(160, -40, 260, 220, 400, 90)
    color = vec(1.0, 1.0, 1.0, 0.3)
}

val once = path.wiggledBy(wave, amplitude = 60).apply {
    color = vec(0.4, 0.9, 1.0, 0.9)
    thickness = 2.0
}
val eight = (path + vec(0.0, 110.0)).wiggledBy(wave, repeats = 8, amplitude = 25).apply {
    color = vec(0.5, 1.0, 0.6, 0.9)
    thickness = 2.0
}
val kept = (path + vec(0.0, 220.0)).wiggledBy(wave, subtractChord = false, amplitude = 60).apply {
    color = vec(1.0, 0.6, 0.2, 0.9)
    thickness = 2.0
}

lines(
    path,
    path + vec(0.0, 110.0),
    path + vec(0.0, 220.0),
    once,
    eight,
    kept,
    w = 440.0,
    h = 360.0,
    fitToSize = true,
)
```

In 3D the wave's y follows the path's normal and its z the binormal. With `subtractChord = false` those offsets are measured from y = z = 0, so a circle drawn around the origin winds a coil centred on the path. The frames come from the path's own shape (they turn as little as the path forces them to, starting from the side the path bends toward), so rotating the path turns the coil with it and the coil never flips. Only a straight path, which bends toward no side, takes its starting normal from `up`. `path.sweptFrames()` gives you the frames themselves, and its `strength` (0 to 1) says how clearly the path's shape chose the starting side.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/wiggled_by_3d.png" wait="1.0" capture="box" open-outputs="true" w="1200" embed=true}
:::static
// One turn of a circle around y = z = 0, with x running along: a coil when laid on a path.
val turn = fline {
    moveTo(0, 1, 0)
    for (i in 1..60) {
        val a = i / 60.0 * 2 * Math.PI
        lineTo(i / 60.0, Math.cos(a), Math.sin(a))
    }
}

val path = fline {
    moveTo(-150, 0, -60)
    cubicTo(-60, 160, 120, 60, -160, -120, 150, 40, 80)
    color = vec(1.0, 1.0, 1.0, 0.4)
}

val coil = path.wiggledBy(turn, repeats = 30, subtractChord = false, amplitude = 14, resolution = 60).apply {
    color = vec(0.4, 0.9, 1.0, 0.9)
    thickness = 1.5
}

threeLines(path, coil, channel = "coil3d", height = 430, editable = false)
```

## Path operations and fitting

These are higher-level operations that treat an `FLine` as something you can edit, split, reverse, or fit/smooth into a new representation.

### Reverse / blend / extract

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.byReversing(): FLine` | Reverses each subpath while preserving its closed or open status. Use it to change traversal direction without resampling the curve. |
| `fun FLine.byBlendingWith(other: FLine, t: Float): FLine` | Samples both curves and linearly blends corresponding positions into a polyline: `t = 0` selects the first curve and `t = 1` the second. Use `FLineInterpolator` below when contour matching and preserved structure matter. |
| `fun FLine.byExtracting(tStart: Float, tEnd: Float): FLine` | Returns the portion between two cursor parameters. These use segment coordinates, not a normalized fraction of total arc length; a start beyond the curve returns an empty line. |

</div>

```diffstatic_runner {data-lang=kotlin screenshot="assets/reverse_blend_extract.png" embed=true}
:::static
val a = fline {
    moveTo(0, 150)
    cubicTo(40, 0, 160, 200, 200, 50)
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 0.35)
}

// 1: reversed. The same shape; the dot marks where it now starts.
val b = a.byReversing().apply {
    thickness = 2.0
    color = vec(1.0, 0.4, 0.4, 1.0)
}
val bStart = b.sampleByNumber(2).first()
val startDot = fline {
    moveTo(bStart.x, bStart.y)
    lineTo(bStart.x + 0.001, bStart.y + 0.001)
    pointed = true
    pointSize = 5.0
    stroked = false
    color = vec(1.0, 0.4, 0.4, 1.0)
}

// 2: half way between a and a flat line.
val flat = fline {
    moveTo(0, 150)
    lineTo(200, 150)
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 0.35)
}
val mid = a.byBlendingWith(flat, t = 0.5f).apply {
    thickness = 2.0
    color = vec(0.4, 1.0, 0.6, 1.0)
}

// 3: the piece of the cubic between t = 0.3 and t = 0.8
val snippet = a.byExtracting(tStart = 0.3f, tEnd = 0.8f).apply {
    thickness = 3.0
    color = vec(1.0, 0.7, 0.2, 1.0)
}

val dx = vec(260.0, 0.0)
val dx2 = vec(520.0, 0.0)
lines(
    a,
    b,
    startDot,
    a + dx,
    flat + dx,
    mid + dx,
    a + dx2,
    snippet + dx2,
    w = 720.0,
    h = 220.0,
    fitToSize = true,
)
```

Left: the reversed line, starting at the dot. Middle: half way between the curve and a flat line. Right: the piece of the cubic between t = 0.3 and t = 0.8.

### Contour-aware morphing: `FLineInterpolator`

`FLineInterpolator` resamples and matches two contours before morphing between them. This helps
when the shapes have different point counts or their outlines start in different places. It works
reliably on a single contour: one `moveTo(...)`, with open contours as the safest default.

```diffstatic {data-lang=kotlin}
:::static
class FLineInterpolator(
    from: FLine,
    to: FLine,
    config: FLineInterpolationConfig = FLineInterpolationConfig(),
)

fun FLine.interpolatorTo(
    other: FLine,
    config: FLineInterpolationConfig = FLineInterpolationConfig(),
): FLineInterpolator

fun FLine.byInterpolatingTo(
    other: FLine,
    t: Float,
    config: FLineInterpolationConfig = FLineInterpolationConfig(),
    motion: FLineInterpolationMotion = config.motion,
): FLine

fun FLineInterpolator.lineAt(
    t: Float,
    motion: FLineInterpolationMotion = config.motion,
): FLine
```

#### Vanilla: one interpolator, several frames

```diffstatic_runner {data-lang=kotlin screenshot="assets/flineinterpolator_vanilla.png" embed=true}
:::static
// An S that morphs into a curl. They have different numbers of segments:
// the interpolator resamples both so that they can be matched point for point.
val f = fline {
    moveTo(0, 50)
    cubicTo(30, 0, 70, 100, 100, 50)
}

val f2 = fline {
    moveTo(0, 90)
    cubicTo(0, 0, 100, 0, 100, 60)
    cubicTo(100, 100, 45, 100, 45, 65)
}

fun ink(line: FLine, tint: Vec4, thick: Double) = line.apply {
    filled = false
    stroked = true
    thickness = thick
    color = tint
}

// blue at t = 0, through to orange at t = 1
fun tint(t: Float) = vec(0.4 + 0.6 * t, 0.85 - 0.25 * t, 1.0 - 0.75 * t, 1.0)

val n = 7
val step = 140.0

val ii = FLineInterpolator(f, f2)

// One frame per column, left to right, rather than all of them on top of each other.
val frames =
    (0 until n).map { i ->
        val t = i / (n - 1f)
        ink(ii.lineAt(t), tint(t), 3.0) + vec(i * step, 0.0)
    }

lines(frames, w = 720.0, h = 160.0, fitToSize = true)
```

This is the basic pattern: two contours in, one reusable interpolator out, then sample `lineAt(t)` as many times as you want. The seven frames run from t = 0 (the S, blue) to t = 1 (the curl, orange).

#### Spicy 1: rotation-aware matching

```diffstatic_runner {data-lang=kotlin screenshot="assets/flineinterpolator_rotation_matching.png" embed=true}
:::static
fun asymmetricStroke() = polylineFrom(
    [
        vec(-150, 20),
        vec(-80, -110),
        vec(-10, -30),
        vec(35, 120),
        vec(90, 40),
        vec(150, -60),
    ],
).apply {
    filled = false
    stroked = true
    thickness = 2.0
}

val start = asymmetricStroke()
val end =
    asymmetricStroke()
        .byRotating2D(1.7f, center = vec(0f, 0f))
        .byScaling2D(0.78f, 1.24f, center = vec(0f, 0f))
        .byShearing2D(0.18f, -0.08f)

val vanilla = start.interpolatorTo(end)
val aligned = start.interpolatorTo(
    end,
    config = FLineInterpolationConfig(
        alignment = FLineInterpolationAlignment(
            rotationMode = FLineInterpolationRotationMode.FIT_LINE_2D,
            scaleMode = FLineInterpolationScaleMode.BOUNDS_DIAGONAL,
        ),
    ),
)

// Nine in-between shapes, t = 0.1 ... 0.9, shaded from the start's blue to the end's orange.
fun sweep(interpolator: FLineInterpolator) =
    (1..9).map { i ->
        val t = i / 10f
        interpolator.lineAt(t).apply {
            filled = false
            stroked = true
            thickness = 1.6
            color = vec(0.45 + 0.55 * t, 0.75 - 0.2 * t, 1.0 - 0.75 * t, 0.85)
        }
    }

fun ghost(line: FLine, tint: Vec4) = line.copy().apply {
    filled = false
    stroked = true
    thickness = 1.8
    color = tint
}

val leftShift = vec(-190, 0, 0)
val rightShift = vec(190, 0, 0)

val panels = [
    fline {
        rect(-330, -160, 300, 320)
        filled = true
        stroked = false
        color = vec(0.12, 0.15, 0.19, 0.28)
    },
    fline {
        rect(30, -160, 300, 320)
        filled = true
        stroked = false
        color = vec(0.15, 0.12, 0.09, 0.28)
    },
]

val alignedLines: List<FLine> = [
    ghost(start, vec(0.76, 0.9, 1.0, 0.20)) + leftShift,
    ghost(end, vec(1.0, 0.8, 0.5, 0.20)) + leftShift,
    ghost(start, vec(0.76, 0.9, 1.0, 0.20)) + rightShift,
    ghost(end, vec(1.0, 0.8, 0.5, 0.20)) + rightShift,
] + sweep(vanilla).map { it + leftShift } + sweep(aligned).map { it + rightShift }
val comparison = panels + alignedLines

lines(comparison, w = 720.0, h = 360.0, fitToSize = true)
```

Both panels show nine in-between shapes from `t = 0.1` (blue) to `t = 0.9` (orange). On the left, the default interpolator moves each point straight to its partner, so the in-between shapes zigzag and collapse toward the centre as they cut across the rotation. On the right, `FIT_LINE_2D` aligns the shapes before matching points, so the in-between strokes sweep around more smoothly, though they still pinch near the centre.

#### Spicy 2: extra motion at evaluation time

```diffstatic_runner {data-lang=kotlin screenshot="assets/flineinterpolator_motion_spins.png" embed=true}
:::static
// An S that morphs into a curl. They have different numbers of segments:
// the interpolator resamples both so that they can be matched point for point.
val f = fline {
    moveTo(0, 50)
    cubicTo(30, 0, 70, 100, 100, 50)
}

val f2 = fline {
    moveTo(0, 90)
    cubicTo(0, 0, 100, 0, 100, 60)
    cubicTo(100, 100, 45, 100, 45, 65)
}

fun ink(line: FLine, tint: Vec4, thick: Double) = line.apply {
    filled = false
    stroked = true
    thickness = thick
    color = tint
}

// blue at t = 0, through to orange at t = 1
fun tint(t: Float) = vec(0.4 + 0.6 * t, 0.85 - 0.25 * t, 1.0 - 0.75 * t, 1.0)

val n = 7
val step = 140.0

val plain = FLineInterpolator(f, f2)
val spun = FLineInterpolator(
    f,
    f2,
    FLineInterpolationConfig(
        motion = FLineInterpolationMotion(
            spatialSpinAngle = 1f,
            spatialSpinAxis = vec(0f, 1f, 0.25f),
            spatialSpinMode = FLineInterpolationSpinMode.MIDPOINT_RETURN,
        ),
    ),
)

// Both rows go through the same perspective camera, looking at the middle of the shapes.
fun seen(line: FLine) = line.byPerspectiveProjecting(cameraPos = vec(50f, 50f, -400f))

// Top row: the plain morph. Bottom row: the same morph with the spin.
val frames =
    (0 until n).flatMap { i ->
        val t = i / (n - 1f)
        val at = vec(i * step, 0.0)
        [
            ink(seen(plain.lineAt(t)), vec(1.0, 1.0, 1.0, 0.45), 2.0) + at,
            ink(seen(spun.lineAt(t)), tint(t), 3.0) + at + vec(0.0, 150.0),
        ]
    }

lines(frames, w = 720.0, h = 300.0, fitToSize = true)
```

This is the same morph with `spatialSpinAngle = 1f` in the interpolator config, and both rows go through a perspective projection. The top row is the plain morph, for comparison. In the bottom row the first and last frames still match the source and target, and the spin turns the line away from the camera only in the middle of the morph.

### A tree of lines, arcs and quadratics

How much of a drawing can you throw away and still recognize it? Start with the whole stroke as one curve. Pick a point to cut it in two, fit both halves and keep the original fit as well. Now you can change your mind about how much detail you want, even partway along a stroke.

Here’s the same grey line four times. The orange line is a cut through the tree at depths 0, 2, 4 and 6. The white dots mark the ends of the pieces. Try changing the tolerance from 1.5 to 6.0. Watch where the dots disappear first.

```diffstatic {data-lang=kotlin}
:::static
import afield.geometry.path.*

val stroke = (0..360).map { i ->
    val t = i / 360.0
    val y = 32 * Math.sin(10 * t) + 12 * Math.sin(27 * t) + 2 * Math.sin(91 * t)
    vec(i, y, 0)
}
val tree = stroke.fitCurveTree(CurveFit(tolerance = 1.5))
val rows = (0..3).flatMap { row ->
    val cut = tree.cut(depth = 2 * row)
    val shift = vec(0, 104 * row)
    val original = fline {
        moveTo(stroke.first())
        stroke.drop(1).forEach { lineTo(it) }
        color = vec(0.55, 0.55, 0.55, 0.85)
        thickness = 1.5
    }
    val fit = cut.curve.toFLine().apply {
        thickness = 2.0
        color = vec(1, 0.65, 0.2, 1)
    }
    val joins = fline {
        cut.curve.knots.forEach { moveTo(cut.curve.at(it)) }
        pointed = true
        pointSize = 1.2
        color = vec(1, 1, 1, 1)
    }
    [original + shift, fit + shift, joins + shift]
}
lines(rows, w = 480.0, h = 520.0, fitToSize = true)
```

`tree.cut()` goes all the way down. For a drawing that gets more precise as you move across it, try `tree.cut { it.depth >= 2 && it.range.last < 180 }`. The predicate says “keep this piece”. Each node remembers its inclusive range in the original list, its fitted `piece`, its errors and its two children, if it split. Adjacent ranges share one vertex.

[Arc Survey](afield_four_graphics.md#arc-survey-on-apple-silicon) fits this same stroke on the GPU.
Choose **Four cuts** to compare the rows, then **Spatial stroke** to see a moving 3D curve
change from a circular arc to a line or a quadratic. Each colour shows which fit won.

Pass a list of `Vec3`s to `fitCurveTree`, a list of `Vec2`s to `fitCurveTree2D`, or call `fitCurveTree` directly on a single-contour `FLine`. An open polyline keeps its vertices. Other FLines are sampled first, so the ranges then refer to samples. A stroke that comes back to its start has a quadratic at the root even if you turn off quadratics. Its first and last ends stay independent.

Where would you cut? On **Stroke**, turn on **Source** and set **Depth** to 2.
Follow the blue quadratic into the first dip on the left. Now go to 3. Two
orange arcs take its place. Turn **Centres** off and on to see which radii
belong to each arc. The pink marks show where two pieces blend.

<iframe title="Curve construction" src="../assets/figures/curve-construction.html" loading="lazy" sandbox="allow-scripts allow-downloads" style="width:100%;height:580px;display:block;border:0"></iframe>

[Open the construction sheet](offline.html?file=assets/agent_transcripts/curve_construction/metadata.edn).
Run **Refinement** to move continuously between those two depths. To see your own
stroke in that viewer, fit the tree and show its cuts. Pass `spatial = true` to
`constructionFigure` to turn a 3D stroke with the mouse.

```diffstatic {data-lang=kotlin}
:::static
import afield.geometry.path.*
import afield.ui.output.showFigure

val stroke = (0..180).map { i -> vec(i, 36 * sin(i / 24.0), 0) }
val tree = stroke.fitCurveTree(CurveFit(0.8))
showFigure(tree.constructionFigure())
```

#### What changed when we split?

The shape between two cuts can be as interesting as either line. In the next drawing the blue
patches are the outlines you get by following a parent forwards and its children backwards.
Each short mark runs from the parent to the input. Its colour tells you which side of the
parent the input lies on. Drag **refinement** through zero, one and beyond.

```diffstatic {data-lang=kotlin}
:::static
import afield.geometry.path.*

val ink = (0..420).map { x ->
    val y = 34 * sin(x * 0.025) + 18 * sin(x * 0.071) + 4 * sin(x * 0.21)
    vec(x, y, 0)
}
val prices = CurveCosts(quadratic = 3.0)
val drawingTree = ink.fitCurveTree(CurveFit(1.0, costs = prices))
val change = drawingTree.refinement(2)
val bands = change.shapes().onEach {
    it.filled = true
    it.stroked = false
    it.color = vec(0.4, 0.7, 1, 0.4)
}
val edges = change.blend(0.0).apply { color = vec(0.6, 0.8, 1, 0.7) }
val marks = change.coarse.errors(96).map { e ->
    fline {
        moveTo(e.approximation)
        lineTo(e.source)
        color = if ((e.lateral ?: 0.0) > 0) vec(1, 0.6, 0.2, 0.8) else vec(0.5, 0.8, 1, 0.8)
    }
}
fun redraw(amount: Double) {
    val stroke = change.blend(amount).apply {
        color = vec(1, 1, 1, 1)
        thickness = 1.8
    }
    lines(bands + edges + marks + stroke, w = 720.0, h = 250.0, fitToSize = true)
}
redraw(1.0)
controlGroup {
    slider("refinement", -1.0, 2.0, step = 0.01, initialValue = 1.0) { redraw(it) }
}
```

Both cuts use the same ruler, distance along the input. At `s`, find the input interval that
contains it. Go the same fraction of the way along the fitted piece for that interval, including
its blends. `change.at(s, 0.5)` is halfway between the two points you get this way. At 2 it
continues as far again. The correspondence preserves the order of the stroke, even where it
crosses itself. It doesn't guarantee that an extrapolated stroke won't fold over.

- `change.bands()` gives you the paired points and distances behind the outlines. There is a
  strip for each changed parent. You can draw the crossbars or use the pairs for a mesh.
  These are closed paths in space. A patch that crosses itself may have several lobes.
- `val cut = change.coarse`, then `cut.errorAt(cut.maxErrorAt)` picks out the worst sample.
  `residual` points from the approximation to the source. `magnitude` includes the whole
  displacement. `lateral` is its signed component along the unit vector perpendicular to
  the tangent, positive to the left in an XY plane with Y up. Pass `normal` to `errorAt` or
  `errors` to choose a reference plane in 3D. A zero tangent or a tangent parallel to the
  normal leaves the side undefined (`null`).
- `CurveCosts(line = 1.0, arc = 1.0, quadratic = 3.0)` triples the cost of a quadratic's error
  when choosing the model and split. The default quadratic multiplier is 1.35. Set it to 1
  for equal costs. A simple piece that meets the target gets first refusal. The reported
  errors and tolerance stay in drawing units.

Add these lines to the same box to see just the first join. An explicit edit keeps the width you ask for
even if the fit now misses its tolerance. Check `edited.maxError` to see how much it cost.

```diffstatic {data-lang=kotlin}
:::static
val cut = drawingTree.cut()
val width = 0.4 * min(cut.curve.pieces[0].length, cut.curve.pieces[1].length)
val edited = cut.withBlend(0, width, CurveKernel.CUBIC)
lines(edited.curve.toFLine())
println(edited.maxError)
```

To work with a radial basis of your own, use `basis = CurveBasis { r -> (1 - r) * (1 - r) }`.
The two weights are normalized together. Keep them nonnegative with a positive sum. For
uniform widths as a fraction of the shorter neighbour use
`tree.cut(blendFraction = 0.25, autoNarrow = false)`.

#### Six studies of a stroke

Choose **Scroll** and open **Venation**. Each thread connects points the same distance along
the original stroke. Try **Alternate**. Half the changes now go in the opposite direction.
Click a pair of depths under the drawing to isolate that change, then click again to bring
the others back.

<iframe title="Six studies of a stroke" src="../assets/figures/ornament.html" loading="lazy" sandbox="allow-scripts allow-downloads" style="width:100%;height:980px;display:block;border:0"></iframe>

[Open all six drawings](assets/figures/ornament.html) for more room. **Save SVG** gives you
the six together, or just the study you've opened.

**Skeleton** is the cut you start with. **Construction** shows the finest fit, with its
pieces extended, the centres of its arcs and the normals where the blends begin and end.
Their geometry stays fixed as you change the gains. The six views share a scale and zoom out together when needed.

**Foliation** fills the space swept by each change. **Venation** divides each parent interval
in half, then in half again, drawing a thread at each division. For **Volutes**, take three
nearby points and draw the circle through them. Follow its centre as you add a level a little
at a time. Near a straight line the centre can go off to infinity. The drawing breaks the
trail there and clips distant centres.

To make the last drawing, **Reconstruction**, keep the first split, exaggerate the second
and reverse the third. Continue alternating. Here's the same calculation in a box. The
first panel draws the result as an FLine. In the second, choose **Alternate** to match it.

```diffstatic {data-lang=kotlin}
:::static
import afield.geometry.path.*
import afield.ui.output.showFigure

val ink = (0..480).map { i ->
    val t = i / 480.0
    val a = t * 6.2831853
    vec(460 * t + 45 * sin(3 * a), 70 * sin(a) + 36 * sin(3 * a + 0.45) + 9 * sin(8 * a), 0)
}
val tree = ink.fitCurveTree(CurveFit(1.05, costs = CurveCosts(quadratic = 2.5)))
val pyramid = CurvePyramid(tree)
val gains = List(pyramid.depth) { i ->
    when {
        i == 0 -> 1.0
        i % 2 == 1 -> 1.35
        else -> -1.6
    }
}
val stroke = pyramid.reconstruct(gains)
lines(stroke, w = 720.0, h = 360.0, fitToSize = true)
showFigure(tree.ornamentFigure(), width = 1150, height = 760)
```

At distance `s`, `pyramid.detail(i, s)` is the vector from cut `i` to cut `i + 1`.
`pyramid.at(s, gains)` adds these vectors, each multiplied by its gain, to the root.
Set all gains to one and the intermediate points cancel in pairs. You get the final fit,
including its blends. Set all gains to zero to recover the root. In the viewer, the
**Skeleton** slider fixes the first few gains at one. **Zero** and **Unity** act on the rest.

The vectors and the FLine keep all three coordinates. The [portable figure](box_output.md#portable-figures)
shows the XY projection. To compare several strokes, pass a map of names to pyramids to
`ornamentFigure(drawings)`.

#### A lobe of its own

Pick a patch between two cuts. Where does it start? At the point where the two edges
meet. They can get there at different distances along the input. Keep both addresses and
you can still walk from one end of the patch to the other along either edge.

[Open the lobe garden](assets/figures/lobes.html). Choose **Quill** and click a patch.
The big drawing shows where you are. The smaller one turns your patch until the line
between its attachments runs horizontally. Drag across the thickness graph to move a
crossbar along it. Try **Descendants** and follow a numbered child.

<iframe title="Lobe garden" src="../assets/figures/lobes.html" loading="lazy" sandbox="allow-scripts allow-downloads" style="width:100%;height:min(1540px, 740px + 130vw);display:block;border:0"></iframe>

[Open the Garden sheet](offline.html?file=assets/agent_transcripts/lobe_garden/metadata.edn)
to draw inside one of these patches yourself. Run **Garden**. Click a patch on the
left to enlarge it on the right. Click under the graph to put a crossbar through the
drawing. The graph gives the length of that bar, all the way along the patch.

Start in **Leaf**. Walk from the root to the tip and back. We visit each value of
`u` twice, once on each side. Change `u * u` to `u` and run **Leaf** again. The
tips stay put. Try `sin(3 * PI * u)` in place of `sin(PI * u)` to make the
two sides cross on their way to the tip.

```diffstatic {data-lang=kotlin}
:::static
// One lap of a leaf. x travels towards the tip, y reaches out from the spine,
// z separates the two sides. Change the sine, then run just this box.
val width = 0.41
val blade = (0..48).map { i ->
    val u = 1.0 - abs(i - 24) / 24.0
    val side = if (i < 24) -1 else 1
    vec(u * u, u, side * width * sin(PI * u))
}
propUpDown(leafShape) = blade
```

**Grow** draws the leaf in the coordinates of a patch. Here is the loop for one
side of the spine, inside `fline`.

```diffstatic {data-lang=kotlin}
:::static
blade.forEachIndexed { j, p ->
    val t = root + p.x * (tip - root) + p.z / pairs
    val v = side * p.y * spread
    val q = lobe.point(t.coerceIn(0.0, 1.0), v.coerceIn(-1.0, 1.0))
    if (j == 0) moveTo(q) else lineTo(q)
}
close()
```

The first coordinate walks along the patch and the second walks across it.
Dividing the bend by the number of pairs keeps the leaf in proportion to the
space between neighbours. Remove the division and see how far it travels.
Click near either end of **pairs**, **sweep** or **spread** to change the value.

Follow a click through the sheet. **Map** gives each outline an
`onClick = { pick(lobe) }`. **Garden** supplies `pick` when it calls
`drawMap(book, leaf) { show(book, it) }`. The same lobe is now drawn twice,
once in the whole curve and once on its own. **Paper** fits each drawing to its
rectangle. **Profile** takes the click position back to a fraction along the
patch.

Change **Ink** for a different stroke, or change the cost of a quadratic in
**Fit** and see which patches survive. In **Garden**, `books.getValue("Quill")`
gives you the fitted lobes. For a collection called `lobes`, `lobes[1, 0]` and
`lobes["1.0"]` both give the first patch at depth 1. Refitting can renumber
the patches. A straight line has none.

- `lobe.start` and `lobe.end` each have a `coarseDistance` and a `fineDistance`.
  Both are measured along the input. Walk the same fraction `t` of each interval to
  get `lobe.section(t)`. Join the two points with a straight line.
- `lobe.point(t, -1.0)` is on the coarse edge, `lobe.point(t, 1.0)` on the fine one.
  `lobe.point(t)` is halfway across. The midpoints give us an axis, even for a very
  crooked leaf. `lobe.profile` holds the samples. `lobe.widest.t` locates the longest
  crossbar. Its length is a convenient thickness, which can exceed the shortest distance
  between the edges.
- `lobe.parent` is the lobe one level up with the greatest positive overlap along the
  input, or null if there isn't one. `lobe.children` gives the next generation and
  `lobe.descendants()` walks the whole family. A child can grow outside its parent's outline.

Within each parent piece the two sampled edges are split at crossings, keeping contacts in
order along both edges. Exact shared samples take precedence. Increase `perSpan` to find
smaller features. The default projection is XY. Pass a plane normal to `lobes` for another
view. `signedArea` goes round the coarse edge forwards and the fine edge backwards.
`minArea` tests its absolute value. The crossbars still use all three coordinates, so
a projected crossing can have nonzero thickness. The viewer always looks down Z.

The standalone study above clips its leaves to the projected outline. The sheet
draws ordinary FLines on the strip. Where it folds over, a leaf may cross the
outline. The sheet's click handlers run in Field. Editing them leaves the
standalone study unchanged.

#### Editing a join

You can also build the curve by hand. Here the arc starts at the end of the straight line. Move its middle point out of the plane by changing its z coordinate, or set the width to zero to put a corner back in.

```diffstatic {data-lang=kotlin}
:::static
import afield.geometry.path.*

val a = vec(0, 80, 0)
val b = vec(120, 80, 0)
val arc = CurvePiece.Arc(b, vec(200, 0, 0), vec(280, 80, 0))
val curve = BlendedCurve([CurvePiece.Line(a, b), arc]).withWidth(0, 48.0)
lines(curve.toFLine())
```

The middle point sets the height and plane of the bow. Any displacement along the chord drops out. Pull it further than half the chord length for an arc of more than 180 degrees. A `CurvePiece.Quadratic` takes a Bézier control point there instead. Use `curve.replace(1, newPiece)` to swap the arc for another piece with matching ends.

`curve.at(s)` measures from the beginning in drawing units. Lines and arcs use their exact lengths. Quadratics invert a table of 128 chord lengths. Around a join each piece continues along its tangent into its neighbour. Two radial weights, centred at opposite ends of that interval, mix the positions. The default is Wendland’s compact kernel. Try `CurveKernel.CUBIC` for a broader transition. The width reaches that far **each side** and can use up to half of the shorter piece.

Changing a width leaves the distances in `curve.knots` fixed. Speed can change inside the blend. For even travel along the resulting drawing, use [the FLine distance tools](#measuring-along-a-line) on `curve.toFLine()`.

#### What counts as a good fit?

The fitter compares points the same fraction of the way along each span by distance. That keeps a stroke that doubles back in order. It tries a straight line first, estimates a circle through the endpoints, then adjusts a quadratic control point by least squares and checks the result in distance coordinates. A split competes with two others, near the halfway mark, the sharpest turn and the largest error. The worst remaining span gets the next split.

`cut.maxError` checks vertices, quarter points of each edge and extra samples inside the blends. A blend that spoils a fit gets narrower. `cut.rmsError` weights the samples by length. These are sampled errors. Check `cut.meetsTolerance` if you limit `maxPieces` or `maxDepth`, or take a coarse cut.

### Circle fitting + subdivision

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.fitCircle(samples: Int = 20): Triple<Vec2, Float, Float>` | Fits a circle to samples of the XY curve and returns its center, radius and fitting error. This is an approximation rather than an exact recognition of circular arcs. |
| `fun FLine.bySubdividing(levels: Int = 1): FLine` | Splits each line or cubic segment in half for every level, while retaining subpath boundaries and closure. Cubics use De Casteljau subdivision, preserving the curve rather than replacing it with a polyline. |

</div>

Use fitting to summarize a shape, and subdivision when later editing needs more segments without changing its geometry.

Here a jittered ring is fitted, and one cubic is subdivided zero, one and two times, with its nodes drawn as dots:

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_fit_circle_subdivide.png" capture="box" open-outputs="true" wait="1.5" padding="12" embed=true name="fline-fit-circle-subdivide" alt="Left, a jagged grey ring with the orange circle fitCircle found drawn through it; right, the same blue S-curve three times, with two, three and five orange nodes on it, the curve unchanged; above, a line giving the fitted centre, radius and error"}
// A rough, hand-drawn-looking circle: 40 points at a jittered radius around (60, 60).
val rnd = java.util.Random(4)
val rough = fline {
    for (i in 0..40) {
        val a = 2 * Math.PI * i / 40
        val r = 50 + 6 * rnd.nextGaussian()
        if (i == 0) moveTo(60 + r * Math.cos(a), 60 + r * Math.sin(a))
        else lineTo(60 + r * Math.cos(a), 60 + r * Math.sin(a))
    }
}.apply { color = vec(1.0, 1.0, 1.0, 0.8) }

val (centre, radius, error) = rough.fitCircle(samples = 80)
val fitted = FLine().circle(centre.x.toDouble(), centre.y.toDouble(), radius.toDouble()).apply {
    color = vec(1.0, 0.55, 0.2, 1.0)
    thickness = 2.0
}

// One cubic, subdivided 0, 1 and 2 times: the nodes multiply, the curve does not move.
val wave = fline {
    moveTo(0, 60)
    cubicTo(30, -10, 70, 130, 100, 60)
}
val levels =
    (0..2).flatMap { level ->
        val at = vec(170.0 + level * 150.0, 0.0)
        val sub = wave.bySubdividing(level)
        [
            sub.copy().apply { color = vec(0.32, 0.82, 1.0, 1.0) } + at,
            sub.copy().apply {
                stroked = false
                pointed = true
                pointSize = 1.2
                color = vec(1.0, 0.5, 0.25, 1.0)
            } + at,
        ]
    }

display(
    "fit",
    "fitCircle: centre (%.1f, %.1f), radius %.1f, error %.2f · bySubdividing levels 0, 1, 2"
        .format(centre.x, centre.y, radius, error),
)
lines([rough, fitted] + levels, w = 720.0, h = 220.0, fitToSize = true)
```

### String art: `stringArt(...)`

`shape.stringArt()` winds one string around a ring of pins until its straight chords trace `shape`. It works the way [Erik and Martin Demaine's 1,500-string font](https://erikdemaine.org/fonts/stringart/) does, using [Petros Vrellis's](http://artof01.com/vrellis/works/knit.html) method: from the pin the string is on, take the chord that runs over the most of the shape not yet covered, wrap the pin at its far end, and repeat.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.stringArt(
    strings: Int = 1500,
    pins: Int = 200,
    frame: FLine? = null,
    resolution: Int = 400,
    lineWidth: Double? = null,
    filled: Boolean = false,
    stringWeight: Double = 0.2,
    background: Double = 0.5,
    minSkip: Int? = null,
    stopWhenNoGain: Boolean = false,
    lengthBias: Double = 1.0,
): StringArt
```

Try winding the string to trace a glyph from `layoutText`, a curve you drew or a polygon. Any `FLine` will do. The pins go on a circle around it unless you pass a `frame`. Draw the result with `art.chordLines()`, which gives one line per chord. A single line is painted as one stroke at one opacity, so where it crosses itself nothing builds up. Separate lines composite over each other, and the shape appears where they bunch together. `art.string()` is the whole winding as one continuous line, for a plotter or an export, and `art.path` is the order the string visits the pins.

Here is a Helvetica "m" with 200 pins and 1,500 strings, the setup of the Demaine font. On the left is the default scoring. On the right, `lengthBias = 0` ranks chords by their total coverage rather than their average, which favours long chords; their tangents trace the curves more loosely. Total coverage needs a light `background` penalty: with a heavy one, once the long chords are used up the cheapest move is a short chord along the rim, and the string spends the rest of its length there.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/string_art_m.png" embed=true alt="Two discs of thin white chords on black, each ringed by 200 orange pins. In both, the chords bunch along the outline of a lowercase m. On the left the outline is sharp; on the right, made of longer chords, it is softer and the chords sweep across the whole disc."}
:::static
val m = layoutText("m", typeface("Helvetica", 400.0)).toFLine()

val sharp = m.stringArt(strings = 1500, pins = 200)
val long = m.stringArt(strings = 1500, pins = 200, lengthBias = 0.0, background = 0.05)

val gap = vec(sharp.pins.maxOf { it.x } - sharp.pins.minOf { it.x } + 40.0, 0.0)
lines(
    sharp.chordLines() + sharp.pinDots() + (long.chordLines() + long.pinDots()).map { it + gap },
    w = 720.0,
    h = 350.0,
    fitToSize = true,
)
```

`frame` puts the pins anywhere: they are spaced evenly along whatever line you give it, closed or open. `filled = true` fits the inside of the shape instead of its outline (a glyph's counters stay empty). Below, the same cubic heart is strung on a square frame of 160 pins, first as an outline, then filled.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/string_art_frame.png" embed=true alt="Two squares edged with orange pins. In the left one, thin white chords outline a heart. In the right one, the chords pile up inside the heart, so it shows as a bright filled shape crossed by a fine grid of brighter lines."}
:::static
val heart = fline {
    moveTo(0, -60)
    cubicTo(40, -140, 160, -80, 0, 90)
    cubicTo(-160, -80, -40, -140, 0, -60)
}
val square = fline {
    moveTo(-140, -160)
    lineTo(140, -160)
    lineTo(140, 130)
    lineTo(-140, 130)
    close()
}

val outline = heart.stringArt(strings = 1200, pins = 160, frame = square)
val filled = heart.stringArt(strings = 1200, pins = 160, frame = square, filled = true)

val gap = vec(320.0, 0.0)
lines(
    outline.chordLines() + outline.pinDots() + (filled.chordLines() + filled.pinDots()).map { it + gap },
    w = 640.0,
    h = 330.0,
    fitToSize = true,
)
```

The string is fitted on a raster of the shape, `resolution` pixels on its longer side. The outline is `lineWidth` wide, 1.2% of the frame's size by default. Each chord covers `stringWeight` of every pixel it crosses, so a pixel on the outline wants about five chords. Each pixel of empty space a chord crosses costs `background`. The string never takes the same chord twice, and it skips pins closer than `minSkip` along the frame. When no chord from the current pin would help, it still takes the least bad one, because a wound string has to go somewhere; `stopWhenNoGain = true` makes it stop there instead. `art.remaining` says how much of the shape the string left uncovered, from 0 to 1. `art.chordLines(upTo = n)` draws only the first `n` chords, so you can show the string being wound.

#### The chords as points on a Möbius strip

Every chord joins two pins, and which end is which does not matter, so a chord is an unordered pair of pin indices. Ordered pairs `(a, b)` fill a square whose sides both wrap round the ring, a torus. Forgetting the order folds that torus in half along its diagonal, and what is left is a Möbius strip. [*Möbius string art*](https://arxiv.org/abs/2611.33918) (CC-BY-4.0) uses this strip to look at string art as a whole rather than one chord at a time.

`pinPairToStrip(a, b, pins)` gives a chord's place on the strip as two numbers. The gap `k` is how many pins the chord spans going forward from one end to the other: near 0 or `pins` it is a short chord by the rim, and at `pins / 2` it is a diameter. The middle `m` is the pin halfway along that span, so it says which way the chord faces. Before folding the torus, swapping the endpoints changes `m` by half the ring and replaces `k` by `pins - k`, while leaving the chord itself in place. So we only need `m` from 0 to `pins / 2`. That is where the twist comes in: the left and right edges of the strip are glued with a flip, `(pins / 2, k)` being the same chord as `(0, pins - k)`. `stripToPinPair(m, k, pins)` goes back.

```diffstatic {data-lang=kotlin}
:::static
fun pinPairToStrip(a: Int, b: Int, pins: Int): Pair<Double, Double>   // (m, k)
fun stripToPinPair(m: Double, k: Double, pins: Int): Pair<Double, Double>
fun pinPairStrip(width: Double = 400.0, height: Double = 400.0, ...): List<FLine>
fun StringArt.stripDots(width: Double = 400.0, height: Double = 400.0, upTo: Int = strings, ...): FLine
```

`pinPairStrip()` draws the strip, gap upward and middle across, with the line of diameters dashed through it and arrows on the glued edges pointing opposite ways. `art.stripDots()` puts a dot on it for every chord the string took. Here is the "m" from above beside its 1,500 chords on the strip. The greedy string, picking one chord at a time, still leaves trails: runs of chords that turn together, each a tangent to one of the letter's curves, show as streaks of dots.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/string_art_strip.png" embed=true alt="Left, the string-art m: a disc of white chords ringed by orange pins. Right, a square with arrows on its left and right edges pointing opposite ways and a dashed line across its middle; it is scattered with white dots, which gather into curved streaks crossing the square and dense clusters along its left and right edges."}
:::static
val m = layoutText("m", typeface("Helvetica", 400.0)).toFLine()
val art = m.stringArt(strings = 1500, pins = 200)

val side = (art.pins.maxOf { it.y } - art.pins.minOf { it.y }).d
val corner = vec(art.pins.maxOf { it.x } + 60.0, art.pins.minOf { it.y })
val strip = pinPairStrip(width = side, height = side) + art.stripDots(width = side, height = side, size = 0.5)

lines(art.chordLines() + art.pinDots() + strip.map { it + corner }, w = 720.0, h = 350.0, fitToSize = true)
```

#### Families of strings: `stringArtGeneratrix(...)`

Classic thread-on-nails pieces are not wound chord by chord. They take a rule: join pin `t` to pin `2t` for every `t`, and the chords envelope a cardioid; pin `t` to pin `3t` gives a nephroid; pin `t` to pin `t + 60` keeps every chord the same length and envelopes a circle. Each rule is a curve on the strip, the paper's *generatrix*, and its chords are the points along that curve. `Generatrix` is such a rule. `multiplier` and `offset` give the straight ones; `amplitude`, `frequency` and `phase` bend the rule with a sine round the whole ring; `start` and `span` keep an arc of it, so it envelopes part of a curve; and `harmonics` bend it further along that arc. `g.chords(count, pins)` lays `count` chords evenly along it, and `g.stripCurve(pins)` draws it on the strip.

```diffstatic {data-lang=kotlin}
:::static
data class Generatrix(
    val offset: Double,
    val multiplier: Double = 2.0,
    val amplitude: Double = 0.0,
    val frequency: Double = 1.0,
    val phase: Double = 0.0,
    val start: Double = 0.0,
    val span: Double = 1.0,
    val harmonics: List<Double> = emptyList(),
)

fun FLine.stringArtGeneratrix(
    strings: Int = 1500,
    families: Int = 3,
    pins: Int = 200,
    frame: FLine? = null,
    resolution: Int = 400,
    lineWidth: Double? = null,
    filled: Boolean = false,
    stringWeight: Double = 0.2,
    background: Double = 0.5,
    multipliers: List<Double> = [-1.0, 1.0, 2.0, 3.0, 4.0, -2.0],
    spans: List<Double> = [1.0, 0.5, 0.25],
    harmonics: Int = 4,
    iterations: Int = 12,
): StringFamilies
```

`shape.stringArtGeneratrix(strings, families)` fits `families` generatrices to a shape, `strings` chords between them. It fits them one after another, each against what the earlier ones left uncovered, scoring a family the way `stringArt` scores a chord. A coarse search tries each of `multipliers` at many offsets, round the whole ring and over arcs of it; then coordinate descent nudges every parameter in turn with shrinking steps. The paper fits its curves with a differentiable renderer. Field uses the same raster as `stringArt`, so you can compare the two results using `remaining`. The result has `chordLines()` and `pinDots()` like `StringArt`, a colour per family if you pass `colors`, and `stripCurves()` for the fitted curves. Its chords are not one wound string: each family is a set of strings.

Here is the heart outline with 900 strings both ways. On the left, the greedy string. In the middle, six families of 150 strings, one colour each. On the right are the six curves on the strip, drawn over the greedy string's chords as grey dots. The fitted curves are short arcs with a few wiggles, running along the streaks the greedy chords make.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/string_art_families.png" embed=true alt="Three panels. Left, a disc of faint white chords in which a heart outline shows clearly. Middle, a disc of chords in six colours that fan out in bundles; their envelopes make a lopsided loop that only loosely follows the heart. Right, the Möbius strip square with faint grey dots and six coloured curves, short slanting arcs that follow the streaks of dots."}
:::static
val heart = fline {
    moveTo(0, -60)
    cubicTo(40, -140, 160, -80, 0, 90)
    cubicTo(-160, -80, -40, -140, 0, -60)
}
val budget = 900
val colors = [
    vec(1.0, 0.45, 0.35, 0.2),
    vec(1.0, 0.8, 0.3, 0.2),
    vec(0.45, 0.9, 0.45, 0.2),
    vec(0.35, 0.8, 1.0, 0.2),
    vec(0.65, 0.5, 1.0, 0.2),
    vec(1.0, 0.5, 0.85, 0.2),
]

val greedy = heart.stringArt(strings = budget, pins = 160)
val families = heart.stringArtGeneratrix(strings = budget, families = 6, pins = 160)
println("greedy $greedy")
println("families $families")

val left = greedy.pins.minOf { it.x }
val top = greedy.pins.minOf { it.y }
val side = (greedy.pins.maxOf { it.y } - top).d
val middle = vec(side + 30.0, 0.0)
val right = vec(left + 2 * (side + 30.0), top)
val solid = colors.map { vec(it.x, it.y, it.z, 0.95) }
val strip = pinPairStrip(width = side, height = side) +
    greedy.stripDots(width = side, height = side, size = 0.4, color = vec(1.0, 1.0, 1.0, 0.25)) +
    families.stripCurves(width = side, height = side, colors = solid)

lines(
    greedy.chordLines() + greedy.pinDots() +
        (families.chordLines(colors = colors) + families.pinDots()).map { it + middle } +
        strip.map { it + right },
    w = 900.0,
    h = 280.0,
    fitToSize = true,
)
```

Compare the two pictures. On the shared raster the greedy string leaves about 15% of the outline uncovered and the six families about 19%, so at this budget the greedy string is the better tracer by its own measure as well as by eye: it spends its chords one at a time where the outline still needs them. Each family is a fan of chords whose envelope is one smooth sweep, and where six sweeps meet they leave bold edges and stray tangents. A shape of straight strokes, like the "m", suits families even less: an envelope of chords bends everywhere, so a straight stem is only ever touched by tangents. Try varying the parameters of a `Generatrix` and watching its curve move on the strip as you design a pattern of strings.

## Advanced / experimental curves (FLineGeometry)

These are more specialized tools that are still extremely useful when you need them.

### Euler spiral in 3D (clothoid-ish connection)

This builds the curve between two points that leaves along one direction and arrives along another, with curvature changing at a constant rate along its length. It’s good for motion paths and for joining strokes without a kink. The curve is solved in the plane of the two directions; if the end point is out of that plane, the curve climbs to it at a constant slope.

```diffstatic {data-lang=kotlin}
:::static
fun eulerSpiralBetween3D(
    start: Vec3,
    startDirection: Vec3,
    end: Vec3,
    endDirection: Vec3,
    samples: Int = 200,
    iterations: Int = 6,
    lengthScale: Float = 1f,
    headingScale: Float = 1f,
    turn: Float = 0f,
): FLine

fun FLine.byEulerSpiralTo(
    endPoint: Vec3,
    startDirection: Vec3? = null,
    endDirection: Vec3? = null,
    samples: Int = 200,
    iterations: Int = 6,
    lengthScale: Float = 1f,
    headingScale: Float = 1f,
    turn: Float = 0f,
): FLine

fun FLine.eulerSpiralTo(
    endPoint: Vec3,
    startDirection: Vec3? = null,
    endDirection: Vec3? = null,
    samples: Int = 200,
    iterations: Int = 6,
    lengthScale: Float = 1f,
    headingScale: Float = 1f,
    turn: Float = 0f,
): FLine.Node
```

This is essentially an [Euler spiral](https://en.wikipedia.org/wiki/Euler_spiral) / [clothoid](https://en.wikipedia.org/wiki/Clothoid).

```diffstatic_runner {data-lang=kotlin screenshot="assets/euler_spiral_in_3d_clothoid_ish_connection.png" embed=true}
:::static
val start = vec(60, 180, 0)
val end = vec(360, 120, 0)

val f = fline {
    moveTo(start)
    // Start direction points right; end direction points up-left.
    eulerSpiralTo(
        endPoint = end,
        startDirection = vec(1f, 0f, 0f),
        endDirection = vec(-0.2f, -1f, 0f),
        samples = 160,
        iterations = 6,
    )
    thickness = 2.0
    color = vec(1.0, 0.7, 0.2, 1.0)
}

val endDirs = [
    seg(start.v2, (start + vec(60, 0, 0)).v2, pointed = false, color = vec(1.0, 1.0, 1.0, 0.25)).apply {
        thickness = 2.0
    },
    seg(end.v2, (end + vec(-15, -60, 0)).v2, pointed = false, color = vec(1.0, 1.0, 1.0, 0.25)).apply {
        thickness = 2.0
    },
]

val baseLine: List<FLine> = [f]
lines(endDirs + baseLine, w = 420.0, h = 260.0, fitToSize = true)
```


### Hyperbezier (curvature-controlled stand-in for a cubic)

`hyperbezierTo` takes exactly the four points `cubicTo` takes — a start, two control points, an end — and draws a *different* curve through that polygon: a [hyperbezier](https://linebender.org/blog/hyperbezier/), whose curvature is a rational function of arc length rather than whatever a cubic's polynomial happens to give you. So it is a drop-in swap: change the call, keep the handles.

```diffstatic {data-lang=kotlin}
:::static
fun FLine.hyperbezierTo(
    control1: Vec3,
    control2: Vec3,
    endPoint: Vec3,
    tolerance: Number = 1e-4,
    maxSegments: Int = 16,
    cornerBias: Number = 1.0,
    armResponse: Number = 2.0
): FLine

fun FLine.byHyperbezierTo(control1: Vec3, control2: Vec3, endPoint: Vec3, ...): FLine

fun hyperbezierBetween(p0: Vec3, control1: Vec3, control2: Vec3, p3: Vec3, ...): FLine

fun hyperbezierThrough(
    points: List<Vec3>,
    tension: Number = 1.0,
    closed: Boolean = false,
    ...
): FLine

fun fitHyperbezierCubics(p0: Vec3, control1: Vec3, control2: Vec3, p3: Vec3, ...): HyperbezierFit

fun circleArm(angle: Double): Double
```

It hands back several ordinary `CubicTo` nodes fitted to that curve, which means nothing downstream has to know about any of it — renderers, boolean ops, offsetting and hit-testing all keep working. The joins are G1 by construction, because every one of them uses the hyperbezier's own tangent.

The interesting behaviour is what happens as the arms grow. `circleArm(theta)` is the arm length at which the curve is an *exact* circular arc — and an exact Euler spiral when the two tangent angles disagree. Push the arms out past that and a hyperbezier tightens towards a corner, where a cubic merely bulges.

```diffstatic_runner {data-lang=kotlin screenshot="assets/hyperbezier_arm_length_progression.png" embed=true}
:::static
// Six panels, reading left to right then top to bottom. The chord and the +/-45 degree
// end tangents are held fixed; only the arm length changes, as a multiple of circleArm.
val chord = 200.0
val theta = Math.PI / 4
val multiples = [0.4, 0.7, 1.0, 1.4, 1.9, 2.4]

val out = mutableListOf<FLine>()
multiples.forEachIndexed { i, multiple ->
    val arm = multiple * circleArm(theta)
    val ox = (i % 3) * (chord + 55.0)
    val oy = (i / 3) * 195.0
    val p0 = vec(ox, oy, 0)
    val p3 = vec(ox + chord, oy, 0)
    // y grows downwards in the 2D outputs, so the arms lift by going negative.
    val c1 = vec(ox + arm * chord * Math.cos(theta), oy - arm * chord * Math.sin(theta), 0)
    val c2 = vec(ox + chord - arm * chord * Math.cos(theta), oy - arm * chord * Math.sin(theta), 0)

    // the control polygon both curves are reading
    out += fline {
        moveTo(p0)
        lineTo(c1)
        lineTo(c2)
        lineTo(p3)
        thickness = 1.0
        color = vec(1.0, 1.0, 1.0, 0.18)
    }
    // the ordinary cubic through it
    out += fline {
        moveTo(p0)
        cubicTo(c1, c2, p3)
        thickness = 6.0
        color = vec(1.0, 1.0, 1.0, 0.22)
    }
    // the hyperbezier, as fitted cubics
    out += fline {
        moveTo(p0)
        hyperbezierTo(c1, c2, p3)
        thickness = 2.0
        color = vec(0.35, 0.66, 1.0, 1.0)
    }
}

lines(out, w = 700.0, h = 320.0, fitToSize = true)
```

The thick pale line is the plain cubic, the blue one is the hyperbezier, and the faint outline is the control polygon they are both reading. The first two panels have short arms and the curves are nearly flat and nearly identical. The third is `circleArm` exactly: here the hyperbezier is a true circular arc, and the cubic — which is only ever an approximation to one — is close enough to hide underneath it. The bottom row is where they part company. At 1.4x, 1.9x and 2.4x the circle arm the cubic is pulled up into a near-point at the control polygon's apex, while the hyperbezier stays lower and keeps its curvature spread along the arc.

The one thing the family cannot do is a cubic's *second* inflection, so a polygon that crosses itself in an S-of-an-S is not representable. Everything else about the shape is fair game.

Use `fitHyperbezierCubics` directly when you want the numbers rather than the line:

```diffstatic {data-lang=kotlin}
:::static
val fit = fitHyperbezierCubics(p0, c1, c2, p3, tolerance = 1e-4)
fit.segmentCount // how many cubics it took
fit.maxError // worst distance from the true curve, in world units
fit.toleranceMet // false if maxSegments ran out first
fit.solved // false if the solver stalled; cubics is then your input, unchanged
fit.cubics // the (control1, control2, end) triples
```

`tolerance` is a fraction of the chord length, so a fit does not change character with scale, and `maxSegments` is spent on whichever piece is currently worst — which matters for short-armed shapes, where all the error lives in a tight hook at each end and none of it in the middle.

`hyperbezierThrough` runs the same machinery over a whole point list, estimating tangents Catmull-Rom style and fitting each span:

```diffstatic_runner {data-lang=kotlin screenshot="assets/hyperbezier_spline_through_points.png" embed=true}
:::static
val pts = [
    vec(40, 70, 0),
    vec(150, 200, 0),
    vec(260, 80, 0),
    vec(370, 210, 0),
    vec(470, 60, 0),
]

val loose = hyperbezierThrough(pts, tension = 1.0).apply {
    thickness = 2.5
    color = vec(0.35, 0.66, 1.0, 1.0)
}
val tight = hyperbezierThrough(pts, tension = 0.45).apply {
    thickness = 2.0
    color = vec(1.0, 0.62, 0.25, 0.9)
}

val dots = pts.map { p ->
    rect(p.x - 3.0, p.y - 3.0, 6.0, 6.0).toFLine(color = vec(1.0, 1.0, 1.0, 0.75), filled = true, stroked = false)
}

val curves: List<FLine> = [loose, tight]
lines(dots + curves, w = 520.0, h = 260.0, fitToSize = true)
```

Blue is the default `tension = 1.0`; orange is `tension = 0.45`, which shortens the estimated arms and pulls the curve tighter to the polyline. Raising tension past `circleArm` territory is what turns the corners sharp rather than round — the same dial as the panels above, applied to every span at once.

## Boolean ops (2D)

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.byUnionWith(other: FLine, exact: Boolean = false): FLine` | Returns the union of the two filled XY regions using Java2D Area. The resulting boundary includes all regions covered by either input. |
| `fun FLine.byDifferenceWith(other: FLine, exact: Boolean = false): FLine` | Subtracts the other filled XY region from this one, returning a new boundary. Swapping the two inputs changes which region is cut away. |
| `fun FLine.byIntersectionWith(other: FLine, exact: Boolean = false): FLine` | Returns the filled XY region shared by both inputs. Disjoint regions produce an empty result. |
| `fun FLine.byExclusiveOrWith(other: FLine, exact: Boolean = false): FLine` | Returns the XY regions covered by exactly one input. Overlap is removed from the result. |
| `fun FLine.booleanExact(other: FLine, op: FLineBooleanOp): FLineBooleanResult` | The curve-preserving boolean (`Union`, `Intersect`, `Subtract`, `Xor`): `line` is the result, `exact` says whether it came from the exact engine or from the Area fallback, and `fallbackReason` says why. |

</div>

By default these use Java2D `Area` (via `FLinesAndJavaShapes`). Both inputs are read as filled regions under the non-zero rule, whatever their `thickness`, and an open line is closed with a straight segment; pass `stroke = true` to use a styled input's stroke outline instead. Pass `exact = true` to get the curve-preserving engine described under [Exact booleans and offsets](#exact-booleans-and-offsets) below.

```diffstatic_runner {data-lang=kotlin screenshot="assets/boolean_ops_2d.png" embed=true}
:::static
// The inputs' style does not enter the boolean; the results are styled below.
val a = fline {
    moveTo(80, 80)
    lineTo(260, 80)
    lineTo(260, 220)
    lineTo(80, 220)
    close()
}

val b = fline {
    moveTo(170, 40)
    lineTo(340, 140)
    lineTo(170, 240)
    lineTo(40, 140)
    close()
}

val u = a.byUnionWith(b).apply {
    color = vec(0.4, 1.0, 0.6, 0.40)
    filled = true
    stroked = true
    thickness = 3.0
}
val i = a.byIntersectionWith(b).apply {
    color = vec(1.0, 0.5, 0.2, 0.55)
    filled = true
    stroked = true
    thickness = 3.0
}

// Faint copies of the inputs to draw underneath.
fun ghost(f: FLine, offset: Vec2) = (f + offset).apply {
    filled = true
    stroked = true
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 0.15)
}

// inputs on the left, then the union, then the intersection, each over faint copies of the inputs
val dx = vec(340.0, 0.0)
val dx2 = vec(680.0, 0.0)
val none = vec(0.0, 0.0)
lines(
    ghost(a, none),
    ghost(b, none),
    ghost(a, dx),
    ghost(b, dx),
    u + dx,
    ghost(a, dx2),
    ghost(b, dx2),
    i + dx2,
    w = 720.0,
    h = 220.0,
    fitToSize = true,
)
```

Left: the square and the diamond. Middle: their union (green). Right: their intersection (orange).

### Exact booleans and offsets

`booleanExact` cuts both outlines exactly where they cross and keeps the pieces of the original curves. A cubic in the result is a piece of a cubic you drew, and a straight edge stays a `LineTo`. `Area` also keeps cubics, and it is just as accurate, but it splits every curve at its highest and lowest points, so its answers have more segments than they need. Each dot below is a node: the Area union of the blob and the circle has 9 segments and the exact one has 7. Before returning, the exact engine checks its answer's area against the Area answer. If they disagree, or the outline will not close into loops, you get the Area answer, and `exact = false` tells you so.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_exact_booleans.png" embed=true alt="The union (top) and difference (bottom) of a blob and a circle, orange through Area on the left with a dot on each of its nodes, blue through booleanExact on the right with fewer dots"}
:::static
fun circle(cx: Double, cy: Double, r: Double) = FLine().circle(cx, cy, r)

fun blob(x: Double, y: Double) = fline {
    moveTo(x, y)
    cubicTo(x + 40, y - 30, x + 90, y + 10, x + 100, y + 50)
    cubicTo(x + 110, y + 90, x + 60, y + 70, x + 50, y + 110)
    cubicTo(x + 40, y + 150, x - 20, y + 120, x - 10, y + 80)
    cubicTo(x, y + 50, x - 30, y + 30, x, y)
    close()
}

fun dot(x: Float, y: Float, c: Vec4) = fline {
    circle(x, y, 2.5)
    filled = true
    stroked = false
    color = c
}

val out = mutableListOf<FLine>()
for ((row, op) in [FLineBooleanOp.Union, FLineBooleanOp.Subtract].withIndex()) {
    for (col in 0..1) {
        val x = 40.0 + col * 260
        val y = 40.0 + row * 190
        val a = blob(x + 20, y)
        val b = circle(x + 90, y + 60, 45.0)
        val r =
            if (col == 1) a.booleanExact(b, op).line
            else if (op == FLineBooleanOp.Union) a.byUnionWith(b) else a.byDifferenceWith(b)
        val c = if (col == 0) vec(1.0, 0.45, 0.25, 1.0) else vec(0.3, 0.8, 1.0, 1.0)
        r.filled = true
        r.stroked = true
        r.thickness = 1.5
        r.color = vec(c.x, c.y, c.z, 0.35)
        out.add(r)
        r.nodes.mapNotNull { it.toOrNull }.forEach { out.add(dot(it.x, it.y, c)) }
    }
}

lines(out, w = 460.0, h = 380.0, fitToSize = true)
```

Offsets are where the difference shows. `byOffsetting` samples the curve and joins the samples with straight lines, 50 per node, and leaves the corners open. `byOffsettingExact` returns cubics, typically one to four per input cubic, within `tolerance` of the true offset. It gives corners a `join` (`FLineStrokeJoin.ROUND`, `MITER` or `BEVEL`, with `miterLimit`). On a closed outline it removes the loops that form at concave corners and the parts that collapse when you shrink a shape. On an open line it trims the inner corners and cuts out the loops that form where the line bends tighter than the offset distance. Positive distances go the same way as in `byOffsetting`, towards `normal2D`.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.byOffsettingExact(distance: Float, tolerance: Float = 0.01f, join: FLineStrokeJoin = FLineStrokeJoin.ROUND, miterLimit: Float = 4f): FLine` | Offsets every subpath by `distance` with cubic output, held within `tolerance` of the true offset, with `join` at corners. Closed subpaths come back as clean outlines; open ones as a single run each. |
| `fun FLine.segmentCount2D(): Int` | The number of drawn, non-degenerate segments, the count the comparisons on this page use. |

</div>

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_exact_offsets.png" embed=true alt="A star and an S-shaped line, each offset both ways: orange through byOffsetting on the left, a dense run of dots with crossed lines at the star's corners, blue through byOffsettingExact on the right with rounded outer corners and a few dots"}
:::static
fun star(cx: Double, cy: Double) = fline {
    breakNext()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) 70.0 else 32.0
        val a = PI * i / 5
        lineTo(cx + r * cos(a), cy + r * sin(a))
    }
    close()
}

fun sCurve(x: Double, y: Double) = fline {
    moveTo(x, y)
    cubicTo(x + 40, y - 55, x + 70, y + 55, x + 110, y)
    cubicTo(x + 140, y - 35, x + 170, y + 30, x + 200, y + 5)
    lineTo(x + 215, y + 55)
}

fun dot(x: Float, y: Float, c: Vec4) = fline {
    circle(x, y, 2.0)
    filled = true
    stroked = false
    color = c
}

val out = mutableListOf<FLine>()
for (col in 0..1) {
    val x = 30.0 + col * 280
    for (s in [star(x + 110, 100.0), sCurve(x, 270.0)]) {
        s.thickness = 1.0
        s.color = vec(1.0, 1.0, 1.0, 0.6)
        out.add(s)
        for (d in [12f, -12f]) {
            val o = if (col == 0) s.byOffsetting(d) else s.byOffsettingExact(d)
            val c = if (col == 0) vec(1.0, 0.45, 0.25, 1.0) else vec(0.3, 0.8, 1.0, 1.0)
            o.thickness = 1.5
            o.color = c
            out.add(o)
            o.nodes.mapNotNull { it.toOrNull }.forEach { out.add(dot(it.x, it.y, c)) }
        }
    }
}

lines(out, w = 560.0, h = 360.0, fitToSize = true)
```

The star's offsets have 20 and 15 segments here, against 501 each from `byOffsetting`, and the S-curve's have 16 and 13 against 150. `FLineExactOffsetTest` measures sixteen cases, including a star shrunk until its points vanish and a glyph-like ring. At the default tolerance the largest distance error is under 0.01, where `byOffsetting` is off by 0.002 to 30 units. The closed results' areas are within 1e-4 of the shape grown or shrunk by a round brush.

??? aside "How these numbers were measured"
    `FLineExactBooleanTest` builds a corpus of circles, overlapping rounded rectangles, a ring with a bar, a blob, and the hard cases (tangent circles, a shared edge, a shape with itself, nested circles), plus 60 seeded random blob pairs, under all four operations. For each result it measures how far points on the result's own segments stray from the nearest input curve (Area and exact both stay within about 1e-8 of the size, which is float storage), and the Hausdorff distance to the operation applied to polygons flattened to 1e-5 of the size. Exact answers came back for all 240 random cases, with 2141 segments against Area's 3020. The first plan assumed Area flattened its output to polylines; the measurements showed it does not, and that its only cost is the extra splits. The working notes are in `dev_docs/fline_exact_booleans.md`.

### The faces of a drawing

`arrangement()` takes any lines, closed or open, crossing each other or crossing themselves, and finds every region they enclose. Each region is a face. Its `outline` is an `FLine` made of pieces of the curves you drew, so you can fill it, move it or cut it out of paper.

This window is a rectangle, two circles, sixteen straight rays and three wavy lines. The rays and the hills run past the frame, and that does no harm, since they enclose nothing out there. What a face is made of depends on where it is: `winding` says which of the closed lines go round it. The shade comes from `colouring(4)`, which gives every face a number from 0 to 3 so that no two faces sharing an edge have the same one.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/faces_window.png" embed=true alt="A stained-glass landscape with dark leading: a yellow sun with an orange halo cut into wedges, blue sky divided by its rays, and three rows of green hills, each pane a different shade from its neighbours"}
:::static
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
    return if (below > 0) greens[below - 1] else if (face.winding[1] != 0) gold else if (face.winding[2] != 0) ember else sky
}

val shade = drawing.colouring(4)
val panes = drawing.faces.map { face ->
    face.outline.apply {
        filled = true
        stroked = false
        val light = 0.72 + 0.16 * shade[face.index]
        color = glass(face) * vec(light, light, light, 1.0)
    }
}
val lead = drawing.edges.filter { it.divides }.map { edge ->
    edge.path.apply {
        thickness = 3.5
        color = vec(0.05, 0.05, 0.07, 1.0)
    }
}

println(drawing)
lines(panes + lead, w = 720.0, h = 480.0, fitToSize = true)
```

Besides `outline`, a face has its `area`, `centroid`, `neighbours` and `edges`, a point well `inside` it for a label, and its `depth`: how many lines you have to cross to get there from outside. Any of these can choose the colour. Nine overlapping circles, by depth on the left and by area on the right:

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/faces_depth.png" embed=true alt="Two rosettes of nine overlapping circles. Left, coloured by depth: dark blue petals at the rim turning red and then pale yellow at the centre. Right, coloured by area: purple and red large faces, bright small ones round a dark blue middle"}
:::static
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

Draw a closed line, however tangled, and two colours are enough. `twoColouring()` gives each face 0 or 1, with the faces next to the outside all 1. It returns `null` when a drawing needs more, which only happens where an odd number of edges meet at a point, as where one line stops at another.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/faces_two_colours.png" embed=true alt="A tangled closed curve filled in yellow and black, the colours swapping at every crossing"}
:::static
// a closed line through 26 random points
val random = java.util.Random(11)
val points = 26 { vec(random.nextDouble(620.0), random.nextDouble(380.0)) }
val tangle = hobbySplineFrom(points, closed = true)

val drawing = tangle.arrangement()
val side = drawing.twoColouring()!!
val inked = drawing.faces.filter { side[it.index] == 1 }.map { face ->
    face.outline.apply {
        filled = true
        stroked = false
        color = vec(0.96, 0.80, 0.42, 1.0)
    }
}
tangle.thickness = 1.5
tangle.color = vec(0.96, 0.80, 0.42, 1.0)
lines(inked + tangle, w = 720.0, h = 460.0, fitToSize = true, framing = tangle.tightBounds2D().let { LinesFraming.Fixed(it.x - 5, it.y - 5, it.w + 10, it.h + 10) })
```

#### Weaving

`weave(gap, width)` passes the lines over and under each other. Give it a width and each line comes back as filled bands, with the ends of the lower band cut to follow the upper one and `gap` left clear between them. Two bands that stay close from one crossing to the next share the space, and each narrows towards the end where it goes under. Where three or more nearly meet there is no room for a gap, so it closes and each band stays whole where it is on top. Leave the width out and you get the lines themselves, broken where they go under.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/faces_weave.png" embed=true alt="Three knots of flat bands on black: a red trefoil, a green eight-lobed knot, and a yellow and a green five-lobed knot woven through each other"}
:::static
val gap = 3.0
val width = 13.0

// a line that goes round `turns` times while it swings in and out `lobes` times
fun knot(turns: Int, lobes: Int, swing: Double, tint: Vec4) =
    hobbySplineFrom(
            (24 * lobes) { i ->
                val t = 2 * PI * i / (24 * lobes)
                val r = 100 * (1 + swing * cos(lobes * t))
                vec(r * cos(turns * t), r * sin(turns * t))
            },
            closed = true,
        )
        .apply { color = tint }

val gold = vec(0.93, 0.74, 0.33, 1.0)
val sea = vec(0.36, 0.70, 0.66, 1.0)
val clay = vec(0.86, 0.42, 0.32, 1.0)
val knots = [
    [knot(2, 3, 0.5, clay)],
    [knot(3, 8, 0.38, sea)],
    [knot(2, 5, 0.42, gold), knot(2, 5, 0.42, sea).rot(PI / 5, vec(0.0, 0.0))],
]

lines(
    knots.flatMapIndexed { i, knot -> knot.arrangement().weave(gap, width).lines + vec(325.0 * i, 0.0) },
    w = 980.0,
    h = 330.0,
    framing = LinesFraming.Fixed(-165.0, -165.0, 980.0, 330.0),
)
```

Over and under take turns along every line. When all the lines are closed that is always possible, no matter how many there are. A line with loose ends can make it impossible. Run a line from the middle of a circle to the outside, and the circle meets just one crossing: it goes over there, and the next crossing it comes to is the same one. `weave` then alternates where it can and lists the rest in `repeats`. When three or more lines cross at one point, one goes over and the others are all cut. To decide a crossing yourself, pass `top`, a function from the crossing to the position in its `passes` of the line you want on top.

#### Moving drawings

If you find the faces again on every frame, their numbers come out differently each time and the colours flicker. A `FaceTracker` recognizes them. It goes by which stretches of which lines run round a face, not by where the face is, so you can drag a drawing right across the canvas in one step and every face is still itself. `follow` returns a lasting number for each face, and `colours(n)` keeps each face's colour for as long as the face lives.

```diffstatic_runner {data-lang=kotlin video="assets/fline_examples/faces_moving.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="30" timeout="240" w="760" embed=true name="fline-faces-moving" alt="A closed curve with eleven lobes drifts and tangles. Its faces, in six colours of glass with dark leading, stretch and slide while keeping their colours; small new ones open where lines cross and others close up"}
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

When a line cuts a face in two, the part with more of the old border keeps the number and the other part is new. When two faces join, the one that brought more of the border carries on. Where three lines pass through one point, the small triangle between them closes and another opens on the far side, which counts as a new face. Sometimes two faces of one colour come to share an edge, and then the smaller one has to change; `recoloured` lists these. The more colours you allow, the less often it happens. The lines have to be the same ones, in the same order and with the same nodes, from frame to frame.

#### Which side is inside

`region { }` joins all the faces you pick into one outline, with no edges left between them. With `winding` it works as a fill rule, and you can write whichever one you like. This line loops twice one way and twice the other, and the numbers are its winding in each face.

```diffstatic_runner {data-lang=kotlin screenshot="assets/fline_examples/faces_rules.png" embed=true alt="The same figure-of-eight line with a double loop at each end, four times, with winding numbers 2 and 1 on the right and -2 and -1 on the left. Non-zero fills everything, even-odd leaves the inner loops empty, positive fills the right half and negative the left"}
:::static
// one line with loops that turn both ways
val scribble = hobbySplineFrom(
    [
        vec(150.0, 85.0), vec(85.0, 25.0), vec(20.0, 85.0), vec(80.0, 145.0), vec(130.0, 90.0), vec(85.0, 50.0), vec(45.0, 85.0), vec(85.0, 118.0),
        vec(160.0, 75.0), vec(225.0, 25.0), vec(285.0, 85.0), vec(225.0, 145.0), vec(180.0, 90.0), vec(225.0, 55.0), vec(255.0, 85.0), vec(225.0, 115.0),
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
    out += (drawing.region { inside(it.winding[0]) } + at).apply {
        filled = true
        stroked = false
        color = vec(0.35, 0.68, 0.92, 0.8)
    }
    out += (scribble + at).apply {
        thickness = 1.5
        color = vec(1.0, 1.0, 1.0, 0.9)
        caption = LineCaption(name, at.x + 152.0, at.y + 168.0, size = 15.0, color = vec(1.0, 1.0, 1.0, 1.0), anchor = "middle")
    }
    for (face in drawing.faces) {
        val p = face.inside + at
        out += FLine().circle(p.x, p.y, 0.1).apply {
            stroked = false
            caption = LineCaption("${face.winding[0]}", p.x.toDouble(), p.y.toDouble(), size = 15.0, color = vec(1.0, 0.95, 0.7, 1.0), anchor = "middle", baseline = "middle")
        }
    }
}
lines(out, w = 720.0, h = 460.0, framing = LinesFraming.Fixed(0.0, 0.0, 625.0, 390.0))
```

It is also a boolean of any number of shapes at once: `region { f -> f.winding.count { it != 0 } == 2 }` is where exactly two of them overlap.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun Collection<FLine>.arrangement(): LineArrangement` | Finds the `faces`, `edges`, `vertices` and `crossings` of these lines drawn over each other. `FLine.arrangement()` does the same for one line. |
| `LineArrangement.Face` | `outline`, `area`, `centroid`, `inside`, `depth`, `winding` (one number per line), `neighbours`, `edges`. |
| `LineArrangement.Edge` | `path`, the faces to its `left` and `right`, and its `sources`: which line it is a piece of, and from which node parameter to which. |
| `fun LineArrangement.faceAt(point: Vec2): Face` | The face under a point, or `outside`. |
| `fun LineArrangement.region(keep: (Face) -> Boolean): FLine` | The faces that `keep` picks, joined into one outline. |
| `fun LineArrangement.twoColouring(): IntArray?` | 0 or 1 for each face, neighbours always differing, or `null` where two colours cannot do it. |
| `fun LineArrangement.colouring(colours: Int = 4): IntArray` | A number for each face, neighbours always differing, with the colours used about equally often. |
| `fun LineArrangement.weave(gap: Number, width: Number = 0.0, mirrored: Boolean = false, top: (Crossing) -> Int?): LineWeave` | The `lines` passed over and under each other, as lines or as bands. `mirrored` swaps over and under. |
| `FaceTracker` | `follow(drawing)` gives each face a number that lasts from frame to frame, and `colours(n)` a colour that does. |

</div>

Everything is worked out in the xy plane. A few hundred lines take a few hundredths of a second: 300 circles, which make about 2,000 faces, took 40 ms on a laptop, and 120 chords across a disc, about 2,300 faces, took 11 ms. Lines may touch, share edges or cross many at a point. If a drawing is too finely tangled for the arithmetic, some of its faces can come out wrong. `isConsistent` is then false, and Field's log says so.

The method is to cut the lines at their crossings and then walk round each region, always taking the next edge clockwise. Lior Sinai explains it, for straight edges, in [Segments to paths](https://liorsinai.github.io/mathematics/2026/11/28/graph-computation.html), the last of his notes on polygon clipping.

Open the [faces_of_a_drawing starting point](agent_transcripts.md#faces_of_a_drawing) to change these pictures. It also has a knot whose points you can drag. From there, try filling a [string-art](#string-art-stringart) pattern or the lines of a [de Bruijn tiling](debruijn_tilings.md), or run the finished glass [through a plane map](#bending-a-line-through) to bend it. In [A machine ties a knot](chain_machine_knots.md), a crank and three bars draw the line that is woven.

## Queries and analysis

These don’t change geometry — they help you *measure* it. Use them for picking (nearest location), hit-testing (`contains2D`), and computing basic shape properties like area and centroid.

### Measuring along a line

Ask for a point by how far along the line it is, and you get its whole local frame back: position, unit tangent, normal and curvature. This is what you want for placing things evenly along a path, orienting them to it, or reading off how tightly it bends.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.length(): Float` | Total drawn length. Jumps between subpaths do not count; `close()` segments do. |
| `fun FLine.locationAt(distance: Float): FLineLocation?` | The location `distance` units along the line, clamped to the line. `null` if nothing is drawn. |
| `fun FLine.locationAtFraction(fraction: Float): FLineLocation?` | The same by fraction of the length: `0.5f` is half way by distance, not by node. |
| `fun FLine.nearestLocation(point: Vec3): FLineLocation?` | The location on the line nearest to `point`. |
| `fun Cursor.location(): FLineLocation?` | The same answer from a cursor you are already walking with `setD` / `setT` / `setNearest`. |

</div>

An `FLineLocation` has `point`, `tangent` (unit length), `distance` along the line and `t`, the same parameter `cursor().setT(...)` takes. It carries two kinds of normal:

- `normal`, `binormal` and `curvature` are the 3D frame: `normal` points towards the centre of the bend in whatever plane the line is turning, and `curvature` is one over the radius. On a straight run there is no bend, so `normal` and `binormal` are `null` and `curvature` is 0.
- `normal2D` and `signedCurvature2D` are for drawings in the xy plane. `normal2D` is the tangent turned a quarter turn, `(tangent.y, -tangent.x)`, which on Field's canvas is to the left of the direction of travel; it exists on straight runs too. `signedCurvature2D` is positive when the line bends towards `normal2D`, so the centre of the bend is at `point + normal2D / signedCurvature2D`.

The example places thirteen locations evenly along a two-piece curve, draws each `normal2D`, and at three of them draws the circle with the curve's radius of curvature.

```diffstatic_runner {data-lang=kotlin screenshot="assets/locate_along_line.png" embed=true}
:::static
val curve = fline {
    moveTo(40, 210)
    cubicTo(90, 30, 230, 30, 260, 140)
    cubicTo(280, 220, 360, 230, 390, 90)
    thickness = 2.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

// thirteen locations, evenly spaced by distance
val stops = (0..12).mapNotNull { curve.locationAtFraction(it / 12f) }

val normals = stops.map { loc ->
    fline {
        moveTo(loc.point.x, loc.point.y)
        lineTo(loc.point.x + loc.normal2D.x * 22, loc.point.y + loc.normal2D.y * 22)
        thickness = 1.5
        color = vec(0.4, 0.9, 1.0, 1.0)
    }
}

// the circle that matches the bend, at three of them
val bends =
    [stops[3], stops[7], stops[10]].map { loc ->
        val r = 1.0 / loc.signedCurvature2D
        fline {
            circle(loc.point.x + loc.normal2D.x * r, loc.point.y + loc.normal2D.y * r, abs(r))
            thickness = 1.0
            color = vec(1.0, 0.6, 0.2, 0.8)
        }
    }

lines([curve] + normals + bends, w = 420.0, h = 260.0, fitToSize = true)
```

The 3D frame is for lines that leave the xy plane. On a helix the principal normal points straight at the axis, the binormal tilts with the rise, and the curvature is the same everywhere. This one is built from cubics, a quarter turn each, so its curvature comes out within a few percent of a true helix's:

```diffstatic_runner {data-lang=kotlin screenshot="assets/locate_along_helix.png" embed=true}
:::static
// a helix of radius 80 rising 30 units per turn, one cubic per quarter turn
val r = 80.0
val rise = 30.0
val k = 0.5522847 * r
val helix = fline {
    moveTo(r, 0, 0)
    for (q in 0 until 12) {
        val a0 = q * PI / 2
        val a1 = a0 + PI / 2
        val z0 = rise * q / 4
        val z1 = rise * (q + 1) / 4
        cubicTo(
            r * cos(a0) - k * sin(a0),
            r * sin(a0) + k * cos(a0),
            z0 + (z1 - z0) / 3,
            r * cos(a1) + k * sin(a1),
            r * sin(a1) - k * cos(a1),
            z0 + 2 * (z1 - z0) / 3,
            r * cos(a1),
            r * sin(a1),
            z1,
        )
    }
}

// look at it from the side and a little above: x across, z up, y into the page
fun view(p: Vec3) = vec(p.x + 0.35 * p.y, -p.z - 0.35 * p.y)

val drawn = fline {
    breakNext()
    helix.sampleByNumber(400).forEach { p -> lineTo(view(p)) }
    thickness = 1.5
    color = vec(1.0, 1.0, 1.0, 1.0)
}

// the 3D frame at 16 evenly spaced places: tangent orange, normal blue, binormal green
fun tick(p: Vec3, d: Vec3?, c: Vec4) = fline {
    if (d != null) {
        moveTo(view(p))
        lineTo(view(p + d * 18.0))
    }
    thickness = 2.0
    color = c
}
val frames =
    (0..15).flatMap { i ->
        val loc = helix.locationAtFraction(i / 15f)!!
        [
            tick(loc.point, loc.tangent, vec(1.0, 0.6, 0.2, 1.0)),
            tick(loc.point, loc.normal, vec(0.4, 0.8, 1.0, 1.0)),
            tick(loc.point, loc.binormal, vec(0.5, 1.0, 0.5, 1.0)),
        ]
    }

// a helix has constant curvature r / (r^2 + c^2), with c the rise per radian
val c = rise / (2 * PI)
val mid = helix.locationAtFraction(0.5f)!!
println("curvature %.5f, a true helix %.5f".format(mid.curvature, r / (r * r + c * c)))
println("normal points at the axis: %.3f".format(mid.normal!!.dot(vec(-mid.point.x, -mid.point.y, 0.0).normalize())))

lines([drawn] + frames, w = 420.0, h = 260.0, fitToSize = true)
```

### Trimming and splitting by distance

`trim` keeps the part of a line between two distances, and `splitAt` cuts it in two. Curves are cut exactly, so the pieces sit on top of the original.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.trim(from: Float, to: Float): FLine` | The piece from `from` to `to` units along the line. Both are clamped, and swapped if `to < from`. |
| `fun FLine.splitAt(distance: Float): Pair<FLine, FLine>` | The line before and after `distance`. The two lengths add up to `length()`. |

</div>

Animate the second argument of `trim` to draw a line on over time. Here the thick blue run is the stretch from a quarter of the way to 60%, and the orange start is the first half of `splitAt(100f)`:

```diffstatic_runner {data-lang=kotlin screenshot="assets/trim_and_split.png" embed=true}
:::static
val curve = fline {
    moveTo(40, 200)
    cubicTo(100, 20, 220, 20, 250, 130)
    lineTo(380, 60)
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 0.35)
}

val total = curve.length()

// from a quarter to 60% of the way, by distance, drawn over the original
val middle = curve.trim(0.25f * total, 0.6f * total).apply {
    thickness = 5.0
    color = vec(0.4, 0.9, 1.0, 1.0)
}

// cut at 100 units: two pieces whose lengths add up to the whole
val (head, tail) = curve.splitAt(100f)
head.apply {
    thickness = 2.0
    color = vec(1.0, 0.6, 0.2, 1.0)
}

print("total ${total.f1} = ${head.length().f1} + ${tail.length().f1}")

lines(curve, head, middle, w = 420.0, h = 260.0, fitToSize = true)
```

### Crossings, bounds and orientation

`crossings2D` finds where two lines cross in the xy plane and `selfCrossings2D` where one crosses itself, including the loop inside a single cubic. Each hit carries the point and its `t` on both lines, so you can cut there with `cursor().setT(t).split()`.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.crossings2D(other: FLine, tolerance: Float = 0.01f): List<FLineCrossing>` | Every crossing with `other`, sorted along this line. Each has `point`, `t` (on this line) and `otherT`. |
| `fun FLine.selfCrossings2D(tolerance: Float = 0.01f): List<FLineCrossing>` | Every place the line crosses itself, with `t < otherT`. Corners where one segment meets the next are not crossings. |
| `fun FLine.tightBounds2D(): Rect` | Bounds of what is drawn, hugging the curves. `fast2DBounds()` encloses the control points instead. |
| `fun FLine.area2D(): Float` | Signed area, exact on curves. Each subpath adds its own; a counter wound the other way subtracts. |
| `fun FLine.isClockwise2D(): Boolean` | Whether the line winds clockwise on screen, with y pointing down. |
| `fun FLine.contains2D(point: Vec2, rule: FLineFillRule = <the line's fillRule, else NON_ZERO>): Boolean` | Point-in-shape that follows the curves, under `FLineFillRule.NON_ZERO` or `EVEN_ODD`. With no `rule` it uses the line's own `fillRule`, as every renderer does ([Overlaps and fill rules](afield_four_graphics.md#overlaps-and-fill-rules)). Every subpath counts as closed. |
| `fun FLine.windingNumber2D(point: Vec2): Int` | The winding number about `point`, following the curves; non-zero is inside. |

</div>

The example finds where a looping curve crosses a ring and itself, and draws its tight bounds in green over the control-point bounds in grey:

```diffstatic_runner {data-lang=kotlin screenshot="assets/crossings_and_bounds.png" embed=true}
:::static
val loop = fline {
    moveTo(60, 200)
    cubicTo(420, 40, 0, 40, 340, 210)
    thickness = 2.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

val ring = fline {
    circle(200, 130, 70)
    thickness = 2.0
    color = vec(0.6, 0.8, 1.0, 1.0)
}

// where the loop crosses the ring, and where it crosses itself
val hits = [loop.crossings2D(ring), loop.selfCrossings2D()].flatten().map { it.point }
val dots = polylineFrom(hits.map { it.v2 }).apply {
    pointed = true
    pointSize = 3.0
    stroked = false
    color = vec(1.0, 0.5, 0.2, 1.0)
}

// bounds that hug the curve, against the control-point bounds
val tight = fline {
    rect(loop.tightBounds2D())
    thickness = 1.0
    color = vec(0.4, 1.0, 0.6, 1.0)
}
val loose = fline {
    rect(loop.fast2DBounds())
    thickness = 1.0
    color = vec(1.0, 1.0, 1.0, 0.25)
}

print("${hits.size} crossings; clockwise on screen: ${ring.isClockwise2D()}")

lines(loose, tight, ring, loop, dots, w = 420.0, h = 260.0, fitToSize = true)
```

#### Plain points and segments { #plain-points-and-segments }

If all you have are a few segments or a list of points (walls in a simulation, edges of a graph, corners of a polygon), you can query them directly with these functions. They take plain coordinates in doubles, and they are the ones Field's own layout, typography and agent code use.

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun pointSegmentDistance2D(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double` | Distance from the point to the nearest point of segment `a`–`b`. `pointSegmentDistanceSquared2D` skips the square root. |
| `fun segmentParameter2D(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double` | Where that nearest point is along the segment, from 0 at `a` to 1 at `b`. |
| `fun segmentsCrossProperly2D(px: Double, py: Double, qx: Double, qy: Double, rx: Double, ry: Double, sx: Double, sy: Double): Boolean` | Whether `p`–`q` and `r`–`s` cross at a point inside both. A shared endpoint or a T does not count. |
| `fun segmentsTouch2D(px: Double, py: Double, qx: Double, qy: Double, rx: Double, ry: Double, sx: Double, sy: Double): Boolean` | Whether they meet at all: a crossing, a T, a shared endpoint or a collinear overlap. |
| `fun orient2D(ax: Double, ay: Double, bx: Double, by: Double, cx: Double, cy: Double): Double` | Which side of `a`→`b` the point `c` is on: positive on one side, negative on the other, zero on the line. |
| `fun signedArea2D(points: List<Vec2>): Double` | Signed area of the closed polygon through the points, with the same sign that `area2D` gives an equivalent FLine. |
| `fun pointBounds2D(points: List<Vec2>): Rect` | The rectangle around the points. |
| `fun signedArea2D(xy: DoubleArray): Double` | The same for a flat `x0, y0, x1, y1, ...` array. `signedArea2D(count, { x(it) }, { y(it) })` reads the coordinates by index, for points that are not `Vec2`. |
| `fun pointInRing2D(points: List<Vec2>, px: Double, py: Double): Boolean` | Whether the point is inside the closed polygon, by the even-odd rule; the direction the polygon runs does not matter. Also takes a flat `DoubleArray` or the by-index form. For a line with curves or holes use `contains2D`. |

</div>

The example shades a grid of dots by their distance to eight segments, then tests every pair: the X is a proper crossing (orange), while the T, the V and the two overlapping pieces only touch (yellow):

```diffstatic_runner {data-lang=kotlin screenshot="assets/plain_points_and_segments.png" embed=true}
:::static
// segments as (ax, ay, bx, by)
val segments = [
    // an X: a proper crossing
    [30.0, 30.0, 150.0, 150.0],
    [30.0, 150.0, 150.0, 30.0],
    // a T: one segment ends on the other
    [200.0, 40.0, 340.0, 40.0],
    [270.0, 40.0, 270.0, 140.0],
    // a V: a shared endpoint
    [200.0, 200.0, 270.0, 260.0],
    [270.0, 260.0, 340.0, 200.0],
    // two collinear pieces that overlap
    [30.0, 230.0, 120.0, 230.0],
    [90.0, 230.0, 160.0, 230.0],
]

val drawn = segments.map { s ->
    fline {
        moveTo(s[0], s[1])
        lineTo(s[2], s[3])
        thickness = 2.0
        color = vec(1.0, 1.0, 1.0, 1.0)
    }
}

// each dot shaded by its distance to the nearest segment
val reach = 40.0
val dots = mutableListOf<FLine>()
for (gx in 0..20) for (gy in 0..14) {
    val x = 10.0 + gx * 19.0
    val y = 10.0 + gy * 19.0
    val d = segments.minOf { s -> pointSegmentDistance2D(x, y, s[0], s[1], s[2], s[3]) }
    val near = 1.0 - (d / reach).coerceIn(0.0, 1.0)
    dots += fline {
        circle(x, y, 1.0 + 4.0 * near)
        filled = true
        stroked = false
        color = vec(0.3 + 0.1 * near, 0.5 + 0.4 * near, 1.0, 0.25 + 0.6 * near)
    }
}

// every pair: a proper crossing, a touch only, or apart
val marks = mutableListOf<FLine>()
var crossing = 0
var touching = 0
for (i in segments.indices) for (j in i + 1 until segments.size) {
    val (a, b) = segments[i] to segments[j]
    val proper = segmentsCrossProperly2D(a[0], a[1], a[2], a[3], b[0], b[1], b[2], b[3])
    val touch = segmentsTouch2D(a[0], a[1], a[2], a[3], b[0], b[1], b[2], b[3])
    if (!touch) continue
    if (proper) crossing++ else touching++
    // a crossing is where the lines meet; a touch is the endpoint nearest the other segment
    val ends = [a[0] to a[1], a[2] to a[3], b[0] to b[1], b[2] to b[3]]
    val (mx, my) =
        if (proper) drawn[i].crossings2D(drawn[j]).first().point.let { it.x.toDouble() to it.y.toDouble() }
        else
            ends.minBy { (x, y) ->
                val other = if (a[0] == x && a[1] == y || a[2] == x && a[3] == y) b else a
                pointSegmentDistance2D(x, y, other[0], other[1], other[2], other[3])
            }
    marks += fline {
        circle(mx, my, 7.0)
        thickness = 2.5
        color = if (proper) vec(1.0, 0.55, 0.2, 1.0) else vec(1.0, 0.9, 0.2, 1.0)
    }
}

print("$crossing proper crossings, $touching touching pairs")

lines(dots + drawn + marks, w = 420.0, h = 300.0, fitToSize = true)
```

The `planar_queries` starting point in the [agent transcript gallery](agent_transcripts.md#planar_queries) has this box and a second one that colours polygons by the sign of `signedArea2D` and draws their `pointBounds2D`.

### Nearest location

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.nearestLocation(point: Vec3): FLineLocation?` | The location on the curve nearest to `point`, by 3D distance, with its frame, `distance` and `t`. |
| `fun FLine.cursor(closestTo: Vec3): Cursor` | A cursor parked there, to walk on from. |

</div>

Finds the point on the curve nearest a query position.

```diffstatic_runner {data-lang=kotlin screenshot="assets/closest_point.png" embed=true}
:::static
val curve = fline {
    moveTo(50, 180)
    cubicTo(120, 20, 300, 280, 350, 120)
    thickness = 2.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

val query = vec(260, 60, 0)
val closest = curve.nearestLocation(query)!!.point

val marker = polylineFrom([query.v2, closest.v2]).apply {
    thickness = 2.0
    color = vec(1.0, 0.4, 0.4, 1.0)
    pointed = true
    pointSize = 3.0
}

lines(curve, marker, w = 420.0, h = 260.0, fitToSize = true)
```

### Containment and area

<div class="field-reference" data-code-lang="kotlin" markdown>

| Operation | Behavior |
| --- | --- |
| `fun FLine.contains2D(point: Vec2, rule: FLineFillRule = FLineFillRule.NonZero): Boolean` | Whether an xy point is inside, following the curves. Each open subpath is implicitly closed; jumps between subpaths do not form edges. |
| `fun FLine.area2D(): Float` | Signed area in the xy plane, exact on cubics, subpaths adding. |
| `fun FLine.centroid2D(): Vec2` | The centroid of the polygon through the node end points. Near zero area it returns the average endpoint position, or the origin for an empty line. |

</div>

Containment respects separate subpaths. `centroid2D` uses the end-point polygon, so on a curved outline it is approximate.

```diffstatic_runner {data-lang=kotlin screenshot="assets/containment_and_area.png" embed=true}
:::static
val poly = fline {
    moveTo(60, 60)
    lineTo(360, 80)
    lineTo(320, 220)
    lineTo(80, 200)
    close()

    filled = true
    stroked = true
    thickness = 3.0
    color = vec(0.7, 0.9, 1.0, 0.25)
}

val c = poly.centroid2D()
val center = fline {
    moveTo(c.x, c.y)
    lineTo(c.x + 0.001, c.y + 0.001) // tiny segment so it shows
    pointed = true
    pointSize = 5.0
    stroked = false
    filled = true
    color = vec(1.0, 0.5, 0.2, 1.0)
}

lines(poly, center, w = 420.0, h = 260.0, fitToSize = true)
```

## Java2D bridge

Java's standard 2D library (`java.awt.geom`) already has shapes such as ellipses, rounded rectangles and arcs, and operations on them. These functions turn a Java2D `Shape` into an `FLine` and back, so you can draw any of them, or run an `FLine` through a Java2D operation. `intersect` returns the points where two lines cross.

```diffstatic {data-lang=kotlin}
:::static
// In afield.geometry.path.java2d.FLinesAndJavaShapes.Companion
fun flineToJavaShape(f: FLine): java.awt.Shape
fun flineToJavaShape(f: Collection<FLine>): java.awt.Shape
fun javaShapeToFLine(f: java.awt.Shape): FLine

fun intersect(a: FLine, b: FLine): List<Vec3>
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/java2d_bridge_advanced_but_incredibly_useful.png" embed=true}
:::static
import afield.geometry.path.java2d.FLinesAndJavaShapes
import java.awt.geom.Ellipse2D

val circleShape = Ellipse2D.Double(80.0, 60.0, 220.0, 220.0)
val circle = FLinesAndJavaShapes.javaShapeToFLine(circleShape).apply {
    thickness = 5.0
    color = vec(1.0, 1.0, 1.0, 1.0)
}

val diag = fline {
    moveTo(40, 260)
    lineTo(380, 40)
    thickness = 3.0
    color = vec(1.0, 0.4, 0.4, 1.0)
}

val hits = FLinesAndJavaShapes.intersect(circle, diag)
val hitPts = polylineFrom(hits.map { it.v2 }).apply {
    pointed = true
    pointSize = 4.0
    stroked = false
    filled = true
    color = vec(0.4, 1.0, 0.6, 1.0)
}

lines(circle, diag, hitPts, w = 420.0, h = 320.0, fitToSize = true)
```

For analytic intersections of circles, lines and arcs, use
`afield.geometry.euclid`. [Euclid's Elements](euclid_elements.md) builds Byrne's constructions from
those intersections.

## Reference

Every public declaration used on this page is listed, with its KDoc, in the codebase reference under [`StandardDrawing.kt`](reference/graphics.md#standarddrawing-kt). The rest of the standard library is in [what's already in the box](reference/index.md).

Next on the Tour, [Drawing and Notation](drawing_and_notation.md) draws by hand on the canvas and has a box read each stroke back as an `FLine`.

## Where to go next

- [Drawing and Notation](drawing_and_notation.md) draws by hand on the canvas; a box can
  [read each stroke](drawing_and_notation.md#reading-the-drawing) as an `FLine` and pass its
  points to `clothoidSplineFrom`, `cubicSplineFrom` or the [stroke smoothing](#filters-and-gp)
  above.
- [Functions](functions_examples.md#piecewiselinear-catmullromspline-monotonecubic) has the 1-D
  splines (`catmullRomSpline`, `monotoneCubic`) for curves of a single variable.
- On this page: the single [Euler spiral between two directions](#euler-spiral-in-3d-clothoid-ish-connection)
  that each piece of `clothoidSplineFrom` is made from, [biarcs](#biarcs-biarcto-and-biarcbetween)
  for smooth joins out of circular arcs, and [curvature, tangents and normals](#curvature-tangentsnormals)
  and [measuring along a line](#measuring-along-a-line) for reading a curve back.
- [Variable-width strokes](#variable-width-strokes-the-swept-circle-envelope) above outline a pen stroke from its pressure, with [thinning for tablet strokes](#tablet-strokes-thinpensamples), [sharp turns](#sharp-turns-pencorners) and [outlining strokes as they are drawn](#outlining-strokes-as-they-are-drawn); open the [variable_width_strokes starting point](agent_transcripts.md#variable_width_strokes) to try them. Source: [`FLineThickening.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/path/FLineThickening.kt) and [`SweptCircleEnvelopeTest.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmTest/kotlin/afield/geometry/path/SweptCircleEnvelopeTest.kt).
- Open the [clothoid_spline starting point](agent_transcripts.md#clothoid_spline) to try the
  spline boxes in your own document, and add `weight = 0.5` to any `clothoidSplineFrom` call to
  see [the sharper-turn pieces](#sharper-turns-at-the-points-weight), or swap in
  [`hobbySplineFrom`](#compared-with-hobbys-spline-hobbysplinefrom) to compare with Hobby's spline.
- Source: [`FLineGeometry.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/path/FLineGeometry.kt)
  (`clothoidSplineFrom`, `hobbySplineFrom`, `curvatureComb`, `curvaturePlot`, `eulerSpiralBetween3D`) and its test,
  [`ClothoidSplineTest.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmTest/kotlin/afield/geometry/path/ClothoidSplineTest.kt).

- [Content-aware resizing](imaging_examples.md#steering-a-cut-by-hand) on the imaging page takes an
  `FLine` as the medial axis of a strip to cut out of a photo, and hands back each automatic cut's
  axis as an `FLine` you can draw over the picture and edit.

- [String art](#string-art-stringart) above winds one string over pins to trace any `FLine`.
  Source: [`StringArt.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/path/StringArt.kt)
  and its test, [`StringArtTest.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmTest/kotlin/afield/geometry/path/StringArtTest.kt).

Open questions and next builds:

- **A true 3D member of the family.** In space this spline is a flat Euler-spiral spline with heights
  carried along it, so it bends in one plane and only climbs out of it. A 3D curve whose curvature
  and torsion both change linearly with arc length would bend in any direction; each piece would be
  fixed by its two end directions in 3D (the 3D version of the per-piece fit), and the knot solve
  would match the curvature vector rather than one number. [`eulerSpiralBetween3D`](#euler-spiral-in-3d-clothoid-ish-connection)
  is the two-point version with a ramp, the place such a piece would start.
- **Weights for lettering.** `weight = null` lowers the weight on lopsided C-shaped pieces only.
  Whether that helps lettering, where S9 is aimed, is the thing to look at next, on the "D" and "S"
  above and on traced glyphs.
- **Draggable knots.** Read the knots from the drawing layer through `notation` and redraw on
  `notation.onChange`, so the spline follows the points as they move. Corners could come from the
  drawing too, as points marked differently.
- **Curvature-matched ends.** A fixed end direction matches the direction of what it joins but not
  its curvature. Fixing the end curvature as well (zero, to run on smoothly from a straight line)
  takes one more unknown at that end, such as an extra piece whose length the solve chooses.
- **Strokes as curves, not polygons.** A stroke's `shell` is a polygon of thousands of points, which
  makes a heavy SVG. Fitting cubic Béziers to each flank, within the flatness, would give a few
  dozen curves per stroke, the form a font or a plotter wants.
- **Fewer stations where nothing happens.** `samplesPerSegment` is the same on every span. Placing
  stations by how fast the direction and the radius change would make long, gentle strokes cheaper
  still; a stroke of a few hundred thinned knots still takes a fraction of a second.
- **Width from speed for mouse strokes.** A stroke with no pressure reads at full width. Excalidraw
  thins a mouse stroke where it moves fast; reading the same speed into the radius would give mouse
  strokes some life.
- **Ink back on the drawing layer.** The outline is drawn into the box's output. Writing it onto
  the drawing layer as a filled shape, beside the stroke it came from, would let the ink sit on the
  canvas.
- **Other nibs.** A circle is a round nib. An ellipse at a fixed angle is a calligraphy pen, whose
  width depends on the direction of travel; its envelope comes from the same tangency condition.
- **Tubes in 3D.** The same construction with spheres gives a tube whose radius varies, for
  `threeLines` and the Vulkan scene.
- **String art without seams on straight frames.** Pins in rows along a square line up, so chords
  parallel to its sides pile up into a grid of brighter lines across the filled heart above. Jittering
  the pins slightly, or penalising a chord by how many near-parallel chords already sit beside it,
  should break the pattern.
- **Real additive blending for chords.** `chordLines()` gets crossings to build up by stacking
  translucent lines, which saturates toward the chord colour rather than adding. A per-line blend
  mode in the `lines(...)` SVG (Chromium's `mix-blend-mode: plus-lighter`), or drawing the chords
  in a Vulkan scene with additive blending, would show density as it really adds up.
- **Several threads.** One string per colour, each fitted to its own channel of an image or its own
  shape, wound over the same pins.

- [Marbling with lines](marbling.md) combs and swirls filled FLines as if they were ink on water.
- [Charts as FLines](chart.md) puts data on axes as editable geometry.
- [Typography as geometry](typography_examples.md) starts with the outlines of letters.
- [Points into structure](spatial_geometry_examples.md) draws regions and contours from point sets.

- [PostScript in a Box](postscript.md) creates paths from PostScript drawing commands.
