# Cameras and Lenses

<div data-field-transcript-gallery hidden></div>

<figure class="field-margin-figure" markdown>
![The talk's title slide, “Cameras and Lenses”, with the two opening paragraphs and the credit line.](assets/explainer_cameras/slides/opening.png)
</figure>

A photograph is a count of light. This talk builds a camera up from that count: a grid of detectors,
a box with a hole in it, then glass, shaped and stacked until the picture is sharp, bright and in
focus where we choose.

Every picture you will see is computed live, ray by ray.

After “Cameras and Lenses” by Bartosz Ciechanowski,
[ciechanow.ski/cameras-and-lenses](https://ciechanow.ski/cameras-and-lenses/). Words and figures made in Field.

[Open →](offline.html?file=assets/agent_transcripts/explainer_cameras/metadata.edn)

Follow the talk figure by figure on this page. Each figure is a box in the document: you'll see
its code and what it draws, with the slide that uses it in the margin. **Open →** shows the whole
document beside the page; **Open in Field·4** imports an editable copy. To give the talk, run its
`deck` box in Field's desktop app. [Live figures beside prose](presentation_studio.md#live-figures-beside-prose)
shows how to build a deck like this one.

## Recording light

### Counting light

<figure class="field-margin-figure" markdown>
![The slide “Counting light” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/photons.png)
</figure>

Each detector counts the light that reaches it while the shutter is open. Too little and the count
is grain; too much and it fills to white.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/photon_grid.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-photon_grid" alt="A grainy sensor picture of a red and a green sphere on a checkerboard, every pixel speckled by the photons it happened to count, a readout of about 200 photons on a detector facing the sky, and a collection time slider"}
:::fold imports
import afield.media.image.util.PngEncoder
import afield.simulation.optics.*
:::endfold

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

### Colour from filters

<figure class="field-margin-figure" markdown>
![The slide “Colour from filters” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/colour.png)
</figure>

A filter over each detector lets it count only red, green or blue. The two colours a pixel missed
are guessed from its neighbours.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/kilopixel.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-kilopixel" alt="A blocky grey 32 by 32 pixel picture of the two spheres on the checkerboard, with colour filters and fill in colours checkboxes, both unticked"}
:::fold imports
import afield.media.image.util.PngEncoder
import afield.simulation.optics.*
:::endfold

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

### A scene to photograph

<figure class="field-margin-figure" markdown>
![The slide “A scene to photograph” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/scene.png)
</figure>

Every camera in this talk looks at this. Drag to look around it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/test_scene.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-test_scene" alt="A three-dimensional view of the test scene: a red sphere and a green sphere on a grey and white checkerboard floor against a pale sky"}
:::fold imports
import afield.simulation.optics.*
:::endfold

// The scene every camera in the talk photographs. Drag to look around it.
three(channel = "scene", height = 400, width = 640) {
    mesh(OpticsScene.testScene().mesh(), wireframe = false)
    background("#d8dde3")
}
```

### A bare sensor

<figure class="field-margin-figure" markdown>
![The slide “A bare sensor” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/bare-sensor.png)
</figure>

Every detector gets light from every point of the scene, so every count is the same blend.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/bare_sensor.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-bare_sensor" alt="The scene with a bare sensor beside it and a fan of rays reaching it, and under it the sensor's picture: an even, pale grey with nothing in it"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### A box with a hole

<figure class="field-margin-figure" markdown>
![The slide “A box with a hole” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/pinhole.png)
</figure>

Through a small hole each detector sees one patch of the scene. A picture forms on the back wall,
upside down.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/pinhole_box.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-pinhole_box" alt="A three-dimensional view of a small box with a hole facing the spheres, orange rays crossing at the hole and landing on its back wall, and below it the picture on that wall: the two spheres on the checkerboard, slightly soft, with hole diameter and sensor distance sliders and a fixed exposure checkbox"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### How much it sees

<figure class="field-margin-figure" markdown>
![The slide “How much it sees” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/field-of-view.png)
</figure>

Rays cross at the hole. A sensor further back takes a narrower view, drawn larger.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/field_of_view.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-field_of_view" alt="A side view of a pinhole camera: two cyan rays from the edges of an orange object cross at the hole and reach the sensor, and a readout says a sensor 1.00 behind the hole has a view 53° wide, with a sensor distance slider"}
:::fold imports
import afield.simulation.optics.*
:::endfold

// A pinhole camera from the side. Rays cross at the hole, so the picture is upside down;
// the sensor's edges and its distance from the hole set how wide a view it takes.
val unit = 80.0
val holeX = 400.0
val axis = 150.0
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
val guide = vec(1.0, 1.0, 1.0, 0.35)
var distance = 1.0

:::fold segment: a straight line segment as an FLine
fun segment(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4, width: Double = 1.5) = fline {
    moveTo(x0, y0)
    lineTo(x1, y1)
    color = c
    thickness = width
}
:::endfold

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

### Darker at the edges

<figure class="field-margin-figure" markdown>
![The slide “Darker at the edges” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/falloff.png)
</figure>

From the edge of the sensor the hole is further away and seen at a slant: the light falls as cos⁴ of
the angle.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/off_axis.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-off_axis" alt="A grey strip bright in the middle and dark at both ends, a bell-shaped cyan curve of brightness across the sensor, a readout that the edge gets 19% of the light the middle gets, and a sensor distance slider"}
:::fold imports
import afield.media.image.util.PngEncoder
import afield.simulation.optics.*
:::endfold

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

## Glass

### Glass moves things

<figure class="field-margin-figure" markdown>
![The slide “Glass moves things” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/glass.png)
</figure>

A ray bends going into glass and bends back coming out: it leaves parallel, but shifted.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/slab_ray.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-slab_ray" alt="A side view of a ray crossing a glass slab: it bends toward the vertical inside and leaves parallel to where it came in, shifted sideways from a faint straight continuation, with a readout of the shift and thickness and angle sliders"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

## Waves

### Light is a wave

<figure class="field-margin-figure" markdown>
![The slide “Light is a wave” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/wave.png)
</figure>

In glass the wave travels more slowly, so its crests crowd together.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/into_glass.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-into_glass" alt="Horizontal cyan wave crests over a darker band of glass, closer together inside the glass, with an orange ray line across them, a playing checkbox and angle and glass index sliders"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### Snell's law

<figure class="field-margin-figure" markdown>
![The slide “Snell's law” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/snell.png)
</figure>

Snell's law: n₁ sin θ₁ = n₂ sin θ₂. Some light always reflects, more of it at grazing angles.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/snell.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-snell" alt="A thick cyan ray coming down at 40° to a glass surface and turning toward the vertical as it crosses, a thin orange reflected ray, and a readout that 5% reflects and the ray crosses at 25.4°, with an angle slider and a from inside the glass checkbox"}
:::fold imports
import afield.simulation.optics.*
:::endfold

// A ray meets glass (index 1.5). Part of it turns as it crosses, part reflects;
// the line widths show how the light divides.
val glass = 1.5
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
var angle = 40.0
var inside = false

:::fold ray: one ray as an FLine whose width shows its share of the light
fun ray(x1: Double, y1: Double, share: Double, c: Vec4) = fline {
    moveTo(320.0, 180.0)
    lineTo(x1, y1)
    color = vec(c.x, c.y, c.z, 0.25 + 0.75 * share)
    thickness = 0.8 + 5.0 * share
}
:::endfold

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

## Lenses

### Tilted faces

<figure class="field-margin-figure" markdown>
![The slide “Tilted faces” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/wedge.png)
</figure>

A tilted face turns a ray. Steeper tilts further out, and the rays can be made to meet.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/prism_segments.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-prism_segments" alt="Parallel cyan rays from the left meeting one flat-faced glass segment, all leaving at the same angle, with a segments slider at 1"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### A thin lens

<figure class="field-margin-figure" markdown>
![The slide “A thin lens” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/thin-lens.png)
</figure>

A smooth curve is the limit of the steps. A point at o comes to focus at i, where 1/o + 1/i = 1/f.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/thin_lens.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-thin_lens" alt="An orange source point on the left, cyan rays fanning out to a lens and meeting again at an orange image point behind it, and a readout that a focal length 2.0 lens with the source 5.0 in front makes a sharp image 3.33 behind it, with source distance and focal length sliders"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

:::fold segment: a straight line segment as an FLine
fun segment(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4, width: Double = 1.5) = fline {
    moveTo(x0, y0)
    lineTo(x1, y1)
    color = c
    thickness = width
}
:::endfold

:::fold dot: draws a filled disc into the pixel array
fun dot(x: Double, y: Double, c: Vec4) = fline {
    moveTo(x, y)
    pointed = true
    pointSize = 2.0
    stroked = false
    color = c
}
:::endfold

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

### A camera with a lens

<figure class="field-margin-figure" markdown>
![The slide “A camera with a lens” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/lens-camera.png)
</figure>

A lens bends every ray from a point to one place on the sensor: a wide hole, and still sharp.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/lens_camera.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-lens_camera" alt="A sensor picture through a lens: the red sphere sharp, the green sphere and the far checkerboard blurred, a readout of f/2.0 with the sensor 1.333 behind the lens, sharp at 4.0 in front, and focus distance, aperture and focal length sliders"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### The shape of blur

<figure class="field-margin-figure" markdown>
![The slide “The shape of blur” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/aperture.png)
</figure>

An out-of-focus light is a picture of the opening. Iris blades make it a polygon.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/bokeh.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-bokeh" alt="A dozen out-of-focus coloured lights on black, each a soft round disc, with aperture and blades sliders"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### How deep is sharp

<figure class="field-margin-figure" markdown>
![The slide “How deep is sharp” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/depth-of-field.png)
</figure>

Blur smaller than a pixel looks sharp. A smaller opening widens that band, and costs light.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/depth_of_field.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-depth_of_field" alt="A side view of a lens with orange and cyan ray cones closing to a sensor line, a readout of f/1.0 focused at 3.00 and sharp from 2.78 to 3.26, and aperture, focal length and focus distance sliders"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### f-numbers

<figure class="field-margin-figure" markdown>
![The slide “f-numbers” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/f-number.png)
</figure>

Focal length over opening. Each stop is √2 narrower and lets in half the light.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/f_stops.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-f_stops" alt="A row of circular openings shrinking from left to right, labelled f/1.4 to f/16 with f/2.8 picked out in orange, a readout that f/2.8 lets in a quarter of the light of f/1.4, and a stop slider"}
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

## Aberrations

### Spheres miss

<figure class="field-margin-figure" markdown>
![The slide “Spheres miss” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/spherical.png)
</figure>

A spherical face bends rim rays too much: no one place is sharp for all of them.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/spherical_aberration.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-spherical_aberration" alt="Parallel rays through a spherical lens on the left converging to the right, the rim rays crossing the axis before the central ones so no single point is sharp, with a lens radius slider"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### Colours split

<figure class="field-margin-figure" markdown>
![The slide “Colours split” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/chromatic.png)
</figure>

Glass bends blue more than red, so each colour has its own focus.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/dispersion.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-dispersion" alt="Above, a white ray entering a triangular prism and leaving as a fanned rainbow; below, parallel rays through a lens where each colour comes to focus at its own distance, with dispersion and angle sliders"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

## Thick lenses

A camera lens can contain several pieces of glass, each with two faces that bend rays by Snell’s
law. A lens designer writes a lens down as a *prescription*: one row per surface, with its
radius, the distance to the next surface and the glass that follows. Tracing a ray means following it
from one surface to the next, finding where it meets each face and turning it there. That is all
[`LensPrescription.trace`](reference/simulation.md#sequentiallens-kt-lensprescription) does.

### Surface by surface

<figure class="field-margin-figure" markdown>
![The slide “Surface by surface” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/triplet.png)
</figure>

A Cooke triplet is two positive lenses with a negative one between them, the stop in the gap before
the middle one. This one is Geiser's f/4 design for a 50 mm lens covering ±20°, as tabulated in
José Sasián's [Cooke triplet lecture](https://wp.optics.arizona.edu/jsasian/wp-content/uploads/sites/33/2016/03/L20_OPTI517_Cooke_triplet.pdf)
(slide 7), shrunk here to the phone lens's 4 mm. Each fan below comes from a star at a different angle. Each ray is traced through the prescription,
refracting at each surface. Drag the field angle and watch the fan from the edge of the picture
stop meeting at the sensor.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/triplet_trace.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-triplet_trace" alt="A side view of three lenses, a stop and a sensor, with cyan rays from straight ahead and orange rays from an angle refracting at every face and meeting on the sensor, and a field angle slider"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

The focal length in the readout is the *paraxial* one: the limit for rays very close to the axis,
where every sine is its angle. It comes from a two-line recurrence at each surface (`n′u′ = nu −
y(n′ − n)/R`, then `y` moves on by the thickness times the new slope), which is how lens designers
check a prescription before tracing a single real ray.

### Aspheres

<figure class="field-margin-figure" markdown>
![The slide “Aspheres” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/asphere.png)
</figure>

A sphere is easy to grind, but as [Spheres miss](#spheres-miss) showed, a spherical surface
can bend the rim rays too much. A moulded plastic lens can take any shape, and the usual one is
the *even asphere*: a conic plus a polynomial in the height ρ from the axis,

z(ρ) = cρ² / (1 + √(1 − (1 + k)c²ρ²)) + A₄ρ⁴ + A₆ρ⁶ + A₈ρ⁸ + …

where c is one over the radius at the middle and k the conic constant (0 a sphere, −1 a paraboloid).
Below, a single plastic lens with a spherical front and an aspheric back. At A₄ = 0 it is the lens of
[Spheres miss](#spheres-miss): the rim rays cross the axis short of the middle ones. A positive A₄
pulls the rim of the back face towards the sensor, flatter than the sphere, so the rim rays bend less;
near A₄ = 0.0009 they all meet. Drag past it and the rim rays cross too late.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/asphere_singlet.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-asphere_singlet" alt="A side view of one thick lens with parallel rays converging behind it to a tight focus at the sensor, a readout of the A4 coefficient and the spot size, and an A4 slider"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### A smartphone lens

<figure class="field-margin-figure" markdown>
![The slide “A smartphone lens” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/smartphone.png)
</figure>

A phone camera has no room: the whole lens, from the first glass to the sensor, is about as long as
the picture is wide. The design below is the first example of Apple's patent application
[US 2017/0299845 A1](https://patents.google.com/patent/US20170299845A1/en): six plastic elements,
a 4 mm focal length at f/1.8 and a field 76° across. Every one of its twelve lens surfaces is an even
asphere with up to nine coefficients, typed in from the patent's tables. Four of the elements are the
same plastic (n = 1.545); the second is a denser one (n = 1.640), darker here, which spreads colours
differently and so corrects the others' colour.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/smartphone_lens.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-smartphone_lens" alt="A side view of six thin, strongly wavy plastic lens elements, a filter and a sensor, with three fans of rays from straight ahead, 15 degrees and 28 degrees each meeting at its own point on the flat sensor"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

The last two elements look nothing like lenses. Near the axis the sixth is a weak negative meniscus;
towards its rim it turns over and becomes positive. Rays from the middle of the picture use only its
centre and rays from the edge only its rim, so each part of the picture gets its own correction, and
the steep fan at 28° is bent back to land on the sensor at a gentle angle.

### Spot diagrams

<figure class="field-margin-figure" markdown>
![The slide “Spot diagrams” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/spots.png)
</figure>

To see how sharp a lens is, trace a grid of rays through the whole stop from one star and mark where
each lands on the sensor. A perfect lens puts them all on one point; the cloud is the *spot diagram*.
Here are the phone lens's spots at four angles, each panel 20 µm across. The slider multiplies every
asphere coefficient of the patent lens: at 1 it is the patent's design, at 0 only the spheres and
conics are left.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/smartphone_spots.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-smartphone_spots" alt="Four square panels of dots, the spots of the smartphone lens from 0 to 38 degrees, each a few micrometres across, a readout of their sizes, and an asphere strength slider"}
:::fold imports
import afield.geometry.path.FLine
import afield.simulation.optics.*
:::endfold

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

The sensor's pixels are about 1 µm. At strength 1 the spots are a few pixels at most, out to the
corner of the picture; take the aspheres away and the same lens smears each star over tens of pixels.

### Three elements against six

<figure class="field-margin-figure" markdown>
![The slide “Three elements against six” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/triplet-vs-phone.png)
</figure>

Compare the two designs with spot diagrams: the triplet (top row, at its own f/4) and the phone lens (bottom row, at
f/1.8, more than twice as wide) at the same four angles, every panel 50 µm across. The triplet is fine
in the middle of its ±20° field; at the phone's 28° and 38° its rays no longer meet, or no longer get
through at all.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/triplet_vs_phone_spots.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-triplet_vs_phone_spots" alt="Two rows of four spot diagram panels: the triplet's spots, top, small in the middle and spreading into wide smears at 28 and 38 degrees; the phone lens's spots, bottom, tiny at every angle, with a readout of their sizes"}
:::fold imports
import afield.geometry.path.FLine
import afield.simulation.optics.*
:::endfold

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

### A flat field

<figure class="field-margin-figure" markdown>
![The slide “A flat field” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/flat-field.png)
</figure>

Even a lens without spherical aberration has a deeper problem: the sharp image of a flat scene is not
flat. Each surface curves it a little, by an amount that depends only on its curvature and its glass,
and the curvatures add. The total is the *Petzval sum*, ∑ (n′ − n)/(n n′ R); the image lies on a
bowl of radius about −1/∑. A positive lens needs positive surfaces, so the sum does not want to be
zero, and with only two plastics to choose from the phone lens cannot cancel it with glasses alone.

The plot shows, for each field angle, how far in front of the sensor (negative) or behind it the rays
come to a focus, for the triplet and the phone lens at the same 4 mm focal length. Thick lines are the
tangential fans (in the plane of the drawing above), thin faint ones the sagittal fans (across it).

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/field_curvature.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-field_curvature" alt="A plot of focus shift against field angle: the triplet's curves bend far away from zero as the angle grows, the smartphone lens's curves stay close to the zero line out to 38 degrees, with a readout of both Petzval sums"}
:::fold imports
import afield.simulation.optics.*
import kotlin.math.abs
:::endfold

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

The triplet's curves bend away past 20°, the edge of the field it was designed for, and leave the
plot by 25°: its image is a bowl, and a flat sensor can be sharp only in the middle. The phone lens's curves stay within about 15 µm of the sensor out to the corner,
less than the depth of focus at f/1.8. Its Petzval sum is not zero; the strong aspheres on the last two elements bend each fan's
focus back onto the plane anyway, ray by ray, which a set of spheres cannot do.

This part follows the argument of [The Smartphone Lens](https://www.pencilofrays.com/smartphone-lens/)
on *Pencil of Rays*, which rebuilds the same patent lens and reads it far more closely; the figures here
were traced in Field from the patent's own tables.

### Rims

<figure class="field-margin-figure" markdown>
![The slide “Rims” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/rims.png)
</figure>

So far every lens was as wide as it needed to be. A real element has an edge, held in a barrel, and a
ray that meets a face further out than its rim is stopped there. Give a surface a `semiDiameter` and
`trace` stops such rays; the side view draws each rim as a short white tick and each stopped ray faint,
up to a red bar where it hit. The stop rarely limits the beam from the corner of the picture on its
own: the front and back elements cut off a slice of it too. That loss is *vignetting*.

Below, the triplet's two outer elements are cut down to a fraction of the height a ray from 20° would
need. In the middle of the picture nothing changes; at 20° the bottom of the fan hits the front rim and
the top of it the back rim.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/lens_rims.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-lens_rims" alt="A side view of the triplet with short rim ticks on its outer elements, the cyan fan from straight ahead passing whole, and the orange fan from 20 degrees with its outer rays drawn faint and ending in red bars at the rims, a readout of how much of the beam is lost and a rim slider"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

Designers vignette on purpose. Opening the outer elements to pass the whole corner beam makes them
larger, heavier and harder to correct, for light that only the corners of the picture would get; it
is usually cheaper to let the corners be a little darker.

### Relative illumination

<figure class="field-margin-figure" markdown>
![The slide “Relative illumination” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/relative-illumination.png)
</figure>

How much darker? The rims cut the beam, and the remaining light reaches the sensor obliquely. The stop looks narrower from the side, and the patch of sky it images lands on a larger patch
of sensor. For a thin lens at its stop those multiply to cos⁴θ, the falloff of
[Darker at the edges](#darker-at-the-edges). A real lens departs from cos⁴ both ways: glass in front
of the stop can make it look larger from the side, and distortion spreads or squeezes the corners.
[`relativeIllumination`](reference/simulation.md#sequentiallens-kt-lensprescription) counts all of it:
it traces a lattice of parallel rays over the whole entrance pupil, keeps those that reach the sensor,
and divides that beam by the sensor area the chief ray's image height says it lands on. A lens with no
rims is still bounded by its glass: above an element's edge its two faces have crossed, and a ray
there is stopped.

The plot shows the brightness at each field angle against the centre: the triplet bare (orange), the
triplet with the rims above at 80% (orange, faint), the phone lens (cyan), and cos⁴θ (grey) for
comparison, out to 24°, a little past the 20° the triplet was designed for. The bare triplet stays
above cos⁴ and levels off past 20°: its front element makes the entrance pupil look larger from the
side, so the beam it passes at 20° is 8% wider than on the axis, and 17% at 24°, where a bare stop's
would be 6% and 9% narrower.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/relative_illumination.png" execution="launch" wait-output=true wait="2" timeout="300" embed=true name="explainer-cameras-relative_illumination" alt="A plot of image brightness against field angle from 0 to 24 degrees: a grey cos-to-the-fourth curve, the bare triplet in orange close to it, the rimmed triplet in faint orange dropping well below it, and the phone lens in cyan, with a readout of each at 20 degrees"}
:::fold imports
import afield.simulation.optics.*
import kotlin.math.PI
import kotlin.math.cos
:::endfold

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

### Folded light

<figure class="field-margin-figure" markdown>
![The slide “Folded light” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/folded-light.png)
</figure>

A phone is thinner than a telephoto lens is long. Lay the lens along the phone and turn the
light into it with a prism to make a *periscope* camera. Light comes down through the phone's back,
enters one short face of a right-angled prism, reflects off the long face and leaves through the other
short face, turned by 90°. The long face needs no coating if every ray meets it more steeply than the
glass's critical angle, so that it reflects totally.

Because a plane mirror preserves the angles between the rays, the folded lens has the same
focal length and spot diagrams as the unfolded lens. `trace` follows the rays in that unfolded frame,
where the mirror is just a tilted window, and checks the prism's faces as rims and its long face for
total internal reflection; the side view folds the drawing back.
[`LensPrescription.periscope`](reference/simulation.md#sequentiallens-kt-lensprescription) puts a prism
in front of a lens. Below, it folds the triplet scaled to 15 mm, drawn with the light arriving from the left and the lens lying downward. Lower the prism's index and the
steepest rays fall short of the critical angle and leak out through the long face, ending in red. The rays from one star are parallel, so they meet the face at one angle and leak together: an uncoated prism caps the field a periscope can take, which is why these lenses see only a few degrees either side.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/periscope.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-periscope" alt="A side view of a periscope camera: cyan and orange rays coming in from the left into a right-angled prism, turning 90 degrees downward off its long face and travelling down the triplet to a sensor, with a readout of the focal length and how many rays leak, and a prism index slider"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

Phones that go further fold the light more than once. A *tetraprism* bounces it four times inside one
block of glass, so the light travels several times the block's length before it reaches the lens; each
bounce is another `Fold` in the prescription, and the same tracing applies.

## Film language

Everything so far is about how a camera makes a picture. A film crew also needs words for *which*
picture: how much of the actor the frame holds, where the camera stands, what the lens does as the
camera moves. This part names those choices, using the same ray-traced camera, now pointed at a
person.

The vocabulary is common to film schools and shot lists. The order here follows the catalogue of
techniques at [Scene](https://scene.p10node.org/en), whose "name my shot" lab is the model for the
one at the end of this part.

### The dolly zoom

<figure class="field-margin-figure" markdown>
![The slide “The dolly zoom” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/dolly-zoom.png)
</figure>

Walk the camera back and zoom in at the same rate and the actor stays the same size while the room
behind them stretches away. Hitchcock used it for the vertigo in *Vertigo*; it has been called a
dolly zoom, or a trombone shot, since.

It works because an object's size in the picture is its size times the focal length over its
distance. Hold the ratio of focal length to distance fixed and everything at the actor's distance
keeps its size; everything nearer or further does not. Below, the lens is tied to the slider:
`sensorDistance = lensPerMetre * distance`. Drag it, and the pillars behind the figure close in as
the lens lengthens, while the figure holds still. The four stops underneath are the same move at
1.5, 3, 6 and 12 metres.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/dolly_zoom.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-dolly_zoom" alt="A ray-traced figure in a blue shirt standing between two rows of sandy pillars on a checkerboard, with a camera distance slider, and below it four smaller frames of the same figure at the same size from 1.5 m with a 20 mm lens to 12 m with a 158 mm lens, the pillars behind growing larger and closer from frame to frame"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### Shot sizes

<figure class="field-margin-figure" markdown>
![The slide “Shot sizes” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/shot-sizes.png)
</figure>

A shot's size is named by where the bottom of the frame cuts the body. With the feet in, it is a
wide shot or a full shot, depending on how much of the frame the person fills. Then the cut moves
up: across the legs is a *medium wide* shot (an American shot, in older books), at the waist a
*medium* shot, across the chest a *medium close-up*, at the shoulders a *close-up*, and above the
chin, where only part of the face is left, an *extreme close-up*.

`nameShot(camera, figure)` does the naming. It projects the figure's landmarks (top of head, eyes,
chin, shoulders, waist, knees, feet) through the camera, finds where the frame's bottom edge falls
between them, and reads off the size. Each caption below is its answer for the picture above it;
the cameras are level at eye height (raised to 1 m for the three widest) and only the distance and
lens change.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/shot_sizes.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-shot_sizes" alt="Eight ray-traced frames of the same figure, each captioned with its shot size: a tiny figure on a vast checkerboard (extreme wide shot), a small whole figure (wide shot), the whole figure filling the frame (full shot), the figure cut at the thighs (medium wide shot), at the waist (medium shot), across the chest (medium close-up), head and shoulders (close-up), and the face filling the frame (extreme close-up)"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### Camera angles

<figure class="field-margin-figure" markdown>
![The slide “Camera angles” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/camera-angles.png)
</figure>

The angle is where the camera stands relative to the subject's eyes. Within about ten degrees of
them is *eye level*, the neutral choice. Above, looking down, is a *high angle*, which tends to make
a person look smaller; straight down from overhead is a *bird's-eye view*. Below, looking up, is a
*low angle*, which tends to make them loom; from the ground it becomes a *worm's-eye view*. Rolling
the camera so the horizon tilts gives a *Dutch angle*, a sign that something is off.

`nameShot` measures the angle as the camera's elevation seen from the eyes, and counts a roll of
five degrees or more as Dutch. Each frame below is 3 m from the eyes (closer for the worm's eye, which sits on the floor), aimed at the chest; the
caption gives the elevation it measured.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/camera_angles.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-camera_angles" alt="Six ray-traced frames of the figure, captioned eye level (+0°), high angle (+30°), bird's-eye view (+80°) looking straight down on the head and shoulders, low angle (-30°), worm's-eye view (-65°) looking steeply up, and eye level, Dutch, with the horizon tilted"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### Name my shot

<figure class="field-margin-figure" markdown>
![The slide “Name my shot” in the audience window: its prose on the left and the live figure on the right.](assets/explainer_cameras/slides/name-my-shot.png)
</figure>

Here the camera is yours. Move it, change the lens, roll it, walk it round the figure, and the name
underneath changes with it. Aim it away and there is nothing to name.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/name_my_shot.png" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="explainer-cameras-name_my_shot" alt="A ray-traced frame of the figure from a camera at eye height, with the name of the shot written underneath it, and sliders for distance, camera height, aim, lens, roll and orbit"}
:::fold imports
import afield.simulation.optics.*
:::endfold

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

### Naming real frames

To name the shots of a film of your own, give a vision model the film and the definitions from
this page. It looks for where the frame cuts the body (the shot size) and where the camera is relative to
the eyes (the angle). [`fieldcv.vlm`](python_cv.md) does that for every shot of a clip, from its middle frame, and
asks for an answer it can read: the size, the angle, the person it judged, and one line on where the
frame cuts them.

```diffstatic {data-lang=python}
import fieldcv as cv4
from fieldcv import vlm

path = cv4.sample_path("charade")
for name in vlm.name_shots(path):
    print(name.size, name.angle, name.subject, "-", name.reason)
```

For *Charade*'s first shot, gpt-6.1-sol answered `MCU EyeLevel woman in black with high hair - The
bottom edge cuts across her chest, with her head and shoulders in frame.` The model is whichever one **Film shot namer** (`ai4.film-shots`) is set to on Field's
[LLMs page](llms.md); `vlm.name_shots(path, registration="local")` asks a particular one instead.
Each answer also records how long it took, the tokens, and the cost when the provider reports it.

!!! note "Pick a model that reads images"
    `ai4.film-shots` inherits **AI4 chat**, and not every chat model takes images: DeepSeek's, for
    one, refuses them. OpenAI's `gpt-6.1-sol`, Claude, and a Qwen vision model on a
    [model server of your own](local_ai.md) all do. A shot the model could not name comes back as
    `?` with the error, and the rest of the clip carries on.

The films are three three-minute excerpts that come with `fieldcv`, all public domain and all from
the Internet Archive: the cemetery opening of *Night of the Living Dead* (George A. Romero, 1968,
[source](https://archive.org/details/night_of_the_living_dead_dvd)), Hildy's return to the newsroom
in *His Girl Friday* (Howard Hawks, 1940, [source](https://archive.org/details/his_girl_friday_ipod)),
and the ski-lodge terrace in *Charade* (Stanley Donen, 1963,
[source](https://archive.org/details/charade_202604), marked with the Public Domain Mark). The
answer key is a set of hand labels made by one labeller, a vision model (Claude Opus 5.5) looking at
each shot's middle frame. The cemetery and the newsroom were labelled while the rules below were
built, so the rules have seen their answers; *Charade* was labelled from its frames before any
detector ran on it, and is kept apart as the test.

How the namers agree with the labels, with *Charade* held out:

| namer | size, cemetery and newsroom (31) | size, *Charade* (50) | within one size on *Charade* | cost a shot | time a shot |
| --- | --- | --- | --- | --- | --- |
| Claude Opus 5.5 | 17 | 44 | 48 | $0.14 through Claude Code | 12 s |
| OpenAI gpt-6.1-sol | 15 | 44 | 48 | $0.0024 | 10 s |
| Qwen3.8-27B, on one RTX 4090 at home | 18 | 38 | 48 | none | 26 s |
| the landmark rules below | 20 | 41 | 46 | none | under a second |

On the film none of them had seen, the two large models name more shots than the rules, and every
model finds the person in every shot that has one but a single shot whose middle frame is empty;
the rules find no one in four. Their misses are one
size off, medium against medium close-up, full against medium wide, the same boundaries two people
argue over. The angle is not settled by any of them: nearly every shot in these films is at eye
level, so answering "eye level" every time scores best.

#### The rules, as a cross-check

For a second opinion on the size of a shot, measure where the frame cuts the person. A pose detector finds a person's landmarks in a frame:
`fieldcv` runs MediaPipe's, which reports 33 landmarks per person, how visible it thinks each one is,
and a place for the ones it cannot see, often beyond the edge of the frame.
[`poseLandmarkHeights`](reference/simulation.md#filmshots-kt--poselandmarkheights) turns them into
the seven `nameShot` uses, placing the chin and the top of the head from the eyes and the mouth, and
[`nameFrame`](reference/simulation.md#filmshots-kt--nameframe) names the shot from where the frame
crosses that body. It needs no model, no key and no network, and every answer comes with the number
it was read from. When the rules and the model disagree by more than a size, or one of them finds a
person the other does not, the shot is worth a look.

In the Python box, `find_shots` divides each film at its hard cuts. From one frame to the next,
the brightness histogram and the pixels both jump at a cut and barely move within a shot, even
while the camera pans. `shot_people` then looks for people, twice, so the two versions can be set
side by side. The first version runs the pose detector on five frames from the middle of each shot
and keeps the one with the tallest person. The current one samples nine frames, and when none of
them gives a pose it tries again on four overlapping quarters of the frame, each enlarged: MediaPipe
looks for people in a small copy of the whole frame, where a distant figure is a few pixels. It also
finds the largest face with MediaPipe's face mesh, and measures the camera's tilt from how the
frame's upright lines lean, for the angle.

```diffstatic_runner {data-lang=python screenshot="assets/explainer_cameras/film_shots_found.png" capture="editor" outputs="inline" wait="4" padding="10" w="900" h="560" timeout="900" requires="jep,python:cv2,python:mediapipe" embed=true name="film-shots-find" alt="A Python box that cuts three public-domain film excerpts into shots and runs the pose and face landmarkers on each, printing for each film its shot count and how many shots had a person found, now and in the first version."}
:::static
:::fold imports
import base64, json, os, tempfile
import cv2
import fieldcv as cv4
:::endfold

# Three three-minute public-domain excerpts that come with fieldcv. The first two were labelled
# while the rules were built; Charade was labelled before anything ran on it, to test on.
films = [
    ("cemetery", "Night of the Living Dead (George A. Romero, 1968), 3:20 to 6:20"),
    ("newsroom", "His Girl Friday (Howard Hawks, 1940), 4:00 to 7:00"),
    ("charade", "Charade (Stanley Donen, 1963), 4:20 to 7:20"),
]


:::fold people: each person's landmarks as plain lists, for JSON
def people(found):
    return [dict(pose=p[:, :2].tolist(), world=w.tolist(), visibility=v.tolist())
            for p, w, v in zip(found.poses, found.world_poses, found.visibility)]
:::endfold


out = []
summary = []
for name, title in films:
    path = cv4.sample_path(name)
    shots = cv4.find_shots(path)                                         # split at hard cuts
    first = cv4.shot_people(path, shots, samples=5, fallbacks=False)    # the first version
    found = cv4.shot_people(path, shots)                                 # more frames, tiles, face, lines
:::fold keep a thumbnail, both versions' people and the angle cues for each shot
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
:::endfold

# The Kotlin box beside this one reads the shots from here.
with open(os.path.join(tempfile.gettempdir(), "field_film_shots.json"), "w") as file:
    json.dump(out, file)
print("\n".join(summary))
```

In the Kotlin box, compare the names assigned to the largest figure in each shot under both versions.
The first uses `nameFrame` and the body’s lean. The current one uses MediaPipe’s visibility and
[`shotAngleFromCues`](reference/simulation.md#filmshots-kt--shotanglefromcues). It shows a
selection of shots it names correctly, the first of each size in each film, then the shots it still
names wrongly with the stage each error goes back to, the three films as strips coloured by size,
and the agreement with the labels stage by stage.

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_cameras/film_shots_named.png" scale="1.5" execution="launch" wait-output=true wait="2" timeout="240" embed=true name="film-shots-name" alt="A grid of correctly named film frames, the first of each size in each film, each captioned with its size; a smaller grid of the frames still named wrongly, each captioned with the predicted size, the hand label and the stage at fault; three coloured strips, one per film, a block per shot coloured by size; a table of shots and average shot length per film; and a table of agreement with the hand labels before and after, for size, figure found and angle, on the two films used to build the classifier and on Charade, held out."}
:::fold imports
import afield.simulation.optics.*
import kotlinx.serialization.json.*
import java.io.File
:::endfold

:::fold read the Python box's shots back, and name each one both ways
// The shots the Python box found, read back from where it left them.
val file = File(System.getProperty("java.io.tmpdir"), "field_film_shots.json")
val films = Json.parseToJsonElement(file.readText()).jsonArray.map { it.jsonObject }
fun JsonElement.numbers() = jsonArray.map { p -> p.jsonArray.map { it.jsonPrimitive.double }.toDoubleArray() }
fun JsonElement.values() = jsonArray.map { it.jsonPrimitive.double }
fun JsonObject.number(key: String) = this[key]?.jsonPrimitive?.doubleOrNull

// One shot, named twice: [before] by the first version (pose on five frames, the body's lean for the
// angle), [after] with visibility, and the angle from the frame's lines and the face, or uncertain.
class Named(
    val film: String, val index: Int, val start: Double, val seconds: Double, val thumb: String,
    val before: FrameName?, val after: FrameName?, val angleBefore: ShotAngle?, val angleAfter: ShotAngle?,
)

val named = films.flatMap { film ->
    film["shots"]!!.jsonArray.mapIndexed { k, s ->
        val shot = s.jsonObject
        val first = shot["before"]!!.jsonArray.firstOrNull()?.jsonObject
        val person = shot["people"]!!.jsonArray.firstOrNull()?.jsonObject
        val before = first?.let { nameFrame(it["pose"]!!.numbers(), it["world"]!!.numbers()) }
        val after = person?.let { nameFrame(it["pose"]!!.numbers(), visibility = it["visibility"]!!.values()) }
        Named(
            film["name"]!!.jsonPrimitive.content, k, shot["start"]!!.jsonPrimitive.double,
            shot["seconds"]!!.jsonPrimitive.double, shot["thumb"]!!.jsonPrimitive.content,
            before, after, before?.angle,
            after?.let { shotAngleFromCues(shot.number("camera"), shot.number("head")) },
        )
    }
}

:::endfold

:::fold the hand labels, and the short names for sizes
// The hand label for each shot, from the same frame: the size of the largest figure ("-": no one).
// One labeller, a vision model; the cemetery and the newsroom labelled while the rules were built,
// Charade before they ran.
val labels = mapOf(
    "cemetery" to ["MCU", "F", "M", "-", "EW", "F", "M", "M", "M", "W", "M", "CU", "-", "M", "-", "M", "MW", "M", "CU", "F", "CU", "-"],
    "newsroom" to ["MW", "M", "MW", "M", "MW", "MCU", "MW", "M", "MW"],
    "charade" to [
        "MCU", "MCU", "MCU", "M", "MW", "F", "MCU", "MCU", "M", "MCU", "MCU", "MW", "MCU", "MCU", "MCU", "MCU", "MCU",
        "MCU", "MCU", "MCU", "F", "MCU", "MCU", "-", "MCU", "M", "MW", "M", "MCU", "MCU", "MW", "MCU", "MCU", "MCU",
        "MCU", "MCU", "MW", "M", "MCU", "M", "MCU", "MW", "MCU", "MCU", "MCU", "MCU", "MW", "MCU", "-", "F",
    ],
)
// Every shot is labelled eye level except these.
val notLevel = mapOf(("cemetery" to 10) to ShotAngle.Low, ("cemetery" to 11) to ShotAngle.Low, ("charade" to 21) to ShotAngle.High)
val short = mapOf(
    ShotSize.ExtremeWide to "EW", ShotSize.Wide to "W", ShotSize.Full to "F", ShotSize.MediumWide to "MW",
    ShotSize.Medium to "M", ShotSize.MediumCloseUp to "MCU", ShotSize.CloseUp to "CU", ShotSize.ExtremeCloseUp to "ECU",
)
fun size(name: FrameName?) = name?.let { short[it.size] } ?: "-"
fun label(n: Named) = labels.getValue(n.film)[n.index]
fun angle(n: Named) = notLevel[n.film to n.index] ?: ShotAngle.EyeLevel
:::endfold

// Which stage a wrong name goes back to.
val order = ["EW", "W", "F", "MW", "M", "MCU", "CU", "ECU"]
fun stage(n: Named): String {
    val given = label(n)
    val said = size(n.after)
    return when {
        given == "-" -> "a figure where there is none"
        said == "-" -> "pose missed the figure"
        abs(order.indexOf(given) - order.indexOf(said)) == 1 -> "one step off"
        else -> "wrong frame or wrong person"
    }
}

// Shots named correctly: in each film, the first shot of each size the rules get right.
val right = named.filter { label(it) != "-" && size(it.after) == label(it) }
val shown = right.groupBy { it.film to label(it) }.values.map { it.first() }
    .sortedWith(compareBy({ order.indexOf(label(it)) }, { it.film }))
fun card(n: Named, w: Int, caption: String) =
    "<figure style='margin:0'><img src='data:image/jpeg;base64,${n.thumb}' width='$w' height='${w * 3 / 4}' style='display:block'>" +
        "<figcaption style='font-size:11px;line-height:1.3'>${n.film} ${n.index + 1} · %.1f s<br>".format(n.seconds) +
        "$caption</figcaption></figure>"
val good = shown.joinToString("") { card(it, 160, "<span style='color:#9be39b'>${it.after!!.size.label}</span>") }
display("named", "<div style='display:grid;grid-template-columns:repeat(4,160px);gap:10px 8px'>$good</div>")

// The shots still named wrongly, smaller: what the rules call each, its label, and why.
val wrong = named.filter { size(it.after) != label(it) }
val misses = wrong.joinToString("") { n ->
    card(n, 112, "<span style='color:#ff8a7a'>${n.after?.size?.label ?: "no figure"}</span><br>label: ${label(n)}<br>${stage(n)}")
}
display("misses", "<div style='display:grid;grid-template-columns:repeat(5,112px);gap:8px 6px'>$misses</div>")

// Each film as a strip, one block per shot, as long as the shot and coloured by its size.
val sizes = order + "-"
:::fold one colour per size, widest dark blue to closest red, grey for no figure
val colours = [
    vec(0.10, 0.20, 0.45, 1.0), vec(0.15, 0.35, 0.70, 1.0), vec(0.20, 0.55, 0.85, 1.0), vec(0.30, 0.70, 0.65, 1.0),
    vec(0.55, 0.80, 0.35, 1.0), vec(0.90, 0.80, 0.25, 1.0), vec(0.95, 0.55, 0.20, 1.0), vec(0.85, 0.25, 0.20, 1.0),
    vec(0.35, 0.35, 0.38, 1.0),
]
:::endfold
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
showPlane(strips, channel = "timeline", width = 640, height = 150, padding = 4.0, window = Rect(0.0, 0.0, 612.0, 136.0), interactive = false)

:::fold score each stage against the labels, and count shots and sizes per film
// Before and after, stage by stage, on the films the rules were built on and on the one held out.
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
val confusions = wrong.groupingBy { "label ${label(it)} → ${size(it.after)}" }.eachCount().entries.sortedByDescending { it.value }

fun stats(film: String): String {
    val shots = named.filter { it.film == film }
    val counts = sizes.map { s -> s to shots.count { size(it.after) == s } }.filter { it.second > 0 }
    return "| $film | ${shots.size} | %.1f s | ".format(shots.sumOf { it.seconds } / shots.size) +
        counts.joinToString(", ") { "${it.first} ${it.second}" } + " |"
}
:::endfold

markdown(
    "numbers",
    """
    Strips, top to bottom: the cemetery, the newsroom, Charade, three minutes each. Widest to closest: dark blue EW, W, F, teal MW, green M, yellow MCU, orange CU, red ECU; grey, no figure.

    | film | shots | average shot length | sizes |
    | --- | --- | --- | --- |
    ${stats("cemetery")}
    ${stats("newsroom")}
    ${stats("charade")}

    | agrees with the labels | cemetery and newsroom | Charade, held out |
    | --- | --- | --- |
    | size, first version | ${built[0]} | ${held[0]} |
    | size, now | ${built[1]} | ${held[1]} |
    | figure found | ${built[2]} | ${held[2]} |
    | angle from the body's lean | ${built[3]} | ${held[3]} |
    | angle from lines and face | ${built[4]} | ${held[4]} |
    | "eye level" every time | ${built[5]} | ${held[5]} |

    Still wrong: ${confusions.joinToString("; ") { "${it.key} (${it.value})" }}.
    """.trimIndent(),
)
```

Here is where disagreements can arise in a shot named from landmarks.

- **Cuts.** No errors found: every cut visible in the frames is a cut it finds, and no pan or walk splits a shot.
- **Finding the figure.** The enlarged quarters found the man in the cemetery's third shot, too small
  for the whole frame. The other misses stay: a face thrown back, a man bent double over a grave,
  two people pressed together, figures a few pixels high in the dark. The face mesh finds none of
  those faces either, so it does not help the size. OpenCV's HOG person detector was tried for
  tiny figures too; it found people in empty shots of gravestones, and is not used.
- **Where the frame cuts the body.** MediaPipe places the landmarks it cannot see, and the first
  version trusted them. Holding the cut between the lowest landmark it can see and the one below
  turned that same third shot from medium wide into medium, as it is labelled. The remaining size errors
  are one step apart on the scale, at boundaries that could be argued either way. Fitting the boundaries
  to the first two films leaves them where they were, so they were not moved; on *Charade* most
  misses are medium close-ups called medium, which a boundary a little lower would catch, but
  moving it there would be fitting the test.
- **Hidden or cut off.** A body can end at the frame's edge or behind a desk, a car or another
  actor, and the rule above cannot tell which. `nameFrame` now can: a hidden joint outside the
  frame, or right at its bottom edge, is cut off; one well inside it is hidden behind something, and
  then the cut is where the frame's edge would cross a standing body as tall as the joints it can
  see. It also records which edges each figure touches, and
  [`nameFramePeople`](reference/simulation.md#filmshots-kt--nameframepeople), given everyone in the
  frame, names an over-the-shoulder shot by the person it frames rather than the shoulder in front.
  None of this changed a single answer, on either set. The misses left are boundaries and figures not found, not occlusion: where a desk or a
  railing hides a body, MediaPipe puts the hidden joints below the frame, so they look cut off.
- **The angle.** The first version guessed it from how the body leans towards the lens in
  MediaPipe's 3D pose, and was right in about a third of shots. The current one reads the camera's
  tilt from converging upright lines and the face's pitch from the face mesh, names an angle only
  when the cues agree, and says "uncertain" otherwise. It is right far more often, but look at the
  last row of the table: almost every shot in these films is at eye level, so a classifier that
  always says "eye level" does as well. The two low angles in the cemetery and the high one on the
  terrace are not caught; the angle is not solved.

On *Charade*, held out, the rules agree with the labels in 41 shots of 50, better than on the films they
were built with (20 of 31): its close shots of two people talking are what a pose detector sees
best. What they miss is people the detector cannot find, and sizes on a boundary, the two things a
vision model handles: that is why the model names the shots and the rules check it.

The labels are from one model, and a pair of human labellers might disagree on some of the
one-step misses as well.
Larger labelled sets exist, but not for a page like this: CineScale's labels and frames come under a
research agreement that forbids reproducing them, and MovieShots' project pages no longer load, so
its terms could not be checked. The numbers that matter to a film historian come out regardless:
the cemetery averages about 8 seconds a shot, the newsroom about 20, the terrace under 4.

??? aside "Why the model leads, and the labels it doubts"
    The rules came first, over five rounds: more frames and enlarged tiles to find small figures, the
    visible cut, occlusion, frame edges, a YOLO and SAM 3 pass on an NVIDIA GPU, and a CLIP
    zero-shot that got 8 of 50. They stopped at 20 of 31 and 41 of 50, with the misses split between
    figures not found and boundaries. The names in the answer key were given by a Claude agent from
    each shot's middle frame, so a Claude namer agreeing with them would prove little; the table
    therefore has three families. Claude agrees with its own family's labels on 17 of 31, no more
    than Qwen. Where OpenAI's model and Qwen agree with each other and not with the key, it is
    usually the key that looks wrong: nine shots, among them a cemetery shot labelled close-up whose
    middle frame has nobody in it, and three *Charade* shots labelled full where the frame cuts at the
    thighs. Those are waiting for a person to decide; the key was not changed. A rule that made a
    top-cut forehead a close-up cost a held-out shot and won none, and is gone. The full tables live in
    [the film-shot implementation notes](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/FILM_SHOT_GPU_BACKEND.md), rounds 3 to 6.

## Further reading

<figure class="field-margin-figure" markdown>
![The talk's last slide, “Further reading”, listing the books and sites below.](assets/explainer_cameras/slides/further-reading.png)
</figure>

- Eugene Hecht, [*Optics*](https://archive.org/details/optics0000hech_e5d5): refraction, lenses and aberrations, worked properly. The link is the Internet Archive's lending copy of the third edition.
- Richard Feynman, [*QED: The Strange Theory of Light and Matter*](https://archive.org/details/qedstrangetheory0000feyn_x8n8): why light seems to take the quickest path. The link is the Internet Archive's lending copy.
- Matt Pharr, Wenzel Jakob and Greg Humphreys, *Physically Based Rendering*, [the chapter on cameras and film](https://pbr-book.org/4ed/Cameras_and_Film), free online: pinholes, thin lenses and real lens systems in code.
- Rudolf Kingslake, [*A History of the Photographic Lens*](https://archive.org/details/historyofphotogr0000king) (1989). The link is the Internet Archive's lending copy.
- José Sasián, [*Cooke triplet*](https://wp.optics.arizona.edu/jsasian/wp-content/uploads/sites/33/2016/03/L20_OPTI517_Cooke_triplet.pdf), OPTI 517 lecture notes, University of Arizona: slide 7 tabulates Geiser's f/4 triplet traced in [Thick lenses](#thick-lenses).
- [The Smartphone Lens](https://www.pencilofrays.com/smartphone-lens/), on *Pencil of Rays*: the six-element patent lens of [Thick lenses](#thick-lenses), rebuilt and explained surface by surface, with the Petzval argument in full.
- Yuhong Yao and Yoshikazu Shinohara (Apple), [*Imaging lens system*, US 2017/0299845 A1](https://patents.google.com/patent/US20170299845A1/en) (2017): the patent whose first example (Tables 1–3) is the phone lens traced here.

The talk follows Bartosz Ciechanowski's [Cameras and Lenses](https://ciechanow.ski/cameras-and-lenses/), read for its order of ideas; every word and figure here was made in Field.

## Where to go next

[Sound](explainer_sound.md) and [Lights and Shadows](explainer_lights.md) are the other two talks in this series. [Presenting with Field](presentation_studio.md) shows how the talk is built, and [Aperture playground](aperture_playground.md) is the GPU version, where defocus blur is a chain of GPU render passes you can edit. To trace your own lens, start from
[`LensPrescription`](reference/simulation.md#sequentiallens-kt-lensprescription) and type in a
prescription from a patent: the tables give every number it needs.

## API reference

Implementation and parameter details for the helpers used above:

- [`SensorCamera`](reference/simulation.md#cameraoptics-kt-sensorcamera)
- [`nameShot`](reference/simulation.md#filmshots-kt--nameshot), [`ShotFigure`](reference/simulation.md#filmshots-kt-shotfigure) and [`shotSizeInFrame`](reference/simulation.md#filmshots-kt--shotsizeinframe); [`nameFrame`](reference/simulation.md#filmshots-kt--nameframe) and [`shotAngleFromCues`](reference/simulation.md#filmshots-kt--shotanglefromcues) for film stills
- [`LensPrescription`](reference/simulation.md#sequentiallens-kt-lensprescription) and [`LensSurface`](reference/simulation.md#sequentiallens-kt-lenssurface)
