# Glass that throws a picture

Sunlight through a glass of water draws bright lines on the table, because the curved glass gathers light in
some places and takes it from others. `causticGlass` works out the curves the other way round: you choose the picture,
and it shapes a pane of clear glass that gathers a plain beam of light into it.

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="glass_lamp" transcript="dev_docs/agents/transcripts/glass_that_throws_a_picture.yaml" screenshot="assets/glass_pictures/lamp.png" wait-output="true" wait-output-kind="all" wait-output-contains="lamp scene:" timeout="400" native-wait-frames="4" embed=true hidden=true name="glass-pictures-lamp" max-width=1120 alt="A dark room. A pane of rippled clear glass, a little taller than it is wide, stands in a black card with a lamp behind it, and on the wall beyond, in light, is Vermeer's Girl with a Pearl Earring. The picture lights the table in front of it"}
// The transcript builds the glass, the lamp and the room. The sentence under the picture says how it is lit.
```

`traceLight` worked out the light on the wall, which is shown here as a glowing patch, and the
[path tracer](path_tracing.md) did the room, the glass and the light on the table.

There is no image in the glass and nothing printed on it. Load
[`glass_that_throws_a_picture`](agent_transcripts.md#glass_that_throws_a_picture) to have this lamp, the painting, the
moving wall, the rays and the drawing in one document.

## Make one

Give it a picture. Everything else has a default: a pane 100 mm wide, sunlight, and a wall 200 mm away. For this
painting the glass comes out 118 mm tall and between 5 and 19 mm thick. That is 14 mm of relief, in broad slopes that are never steeper
than 15.3 degrees.

```diffstatic_runner {data-lang=kotlin screenshot="assets/glass_pictures/make.png" capture="box" open-outputs="true" wait-output="true" embed="true" padding="12" timeout="200" name="glass-pictures-make" alt="Two pictures. The glass, drawn brighter where it is thicker, is a soft grey blur with no face in it. The light it throws is the Girl with a Pearl Earring, sharp enough to see the highlight on the pearl, with thin contour lines running through the dark background"}
import afield.media.image.*
import afield.simulation.optics.*

val painting = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear()
val glass = causticGlass(painting, resolution = 384)
println(glass)

// light from a source a fifth of the sun's size, traced through the finished pane
val light = glass.picture(pixels = 420, beam = glass.shine(rays = 4_000_000, spread = 0.1))
showImgGrid(
    "the glass: brighter is thicker" to glass.thickness.normalized(),
    "the light it throws" to (light * 0.35f).toSrgb(),
    cellSide = 420,
)
```

The light in this picture is a fifth of the sun's size, which keeps the face sharp. [The size of the light](#the-size-of-the-light)
shows what the real sun does.

`toLinear()` matters for a photograph. Its numbers are made for a screen, and this turns them into amounts of
light, which is what the glass has to share out. `picture()` is measured in the light that would have fallen on
the wall with no glass there, so a bright patch is often 3 or 4; the `* 0.35f` brings it down to something a screen can show.

The contour lines in the dark parts come from the mesh. The pane is made of flat triangles, each throwing its own small patch
of light, and where the light is spread thin the patches come apart and leave black between them. A pane that had been milled
and polished would be smooth, and would not have them. A higher `resolution` makes them finer.

## Move the wall

The picture is right at one distance, 200 mm. Up close, the wall shows a nearly even patch of light. As it moves away the
face appears, pale and stretched at first, and gathers until it is right. Past 200 mm it narrows and brightens, and from about 300 mm it
folds over itself into the bright curves you see on the floor of a swimming pool.

```diffstatic_runner {data-lang=kotlin video="assets/glass_pictures/wall.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="14" fps="15" timeout="300" embed=true name="glass-pictures-wall" alt="The light on a wall as it moves away from the glass: an even grey patch becomes a pale, stretched face, which is the undistorted Girl with a Pearl Earring at 200 mm, then narrows and folds into bright overlapping curves, and comes back"}
import afield.media.image.*
import afield.simulation.optics.*

val painting = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear()
val glass = causticGlass(painting, resolution = 384)
val beam = glass.shine(rays = 3_000_000, spread = 0.2)

loop {
    val wall = 250 - 230 * cos(AnimationClock.nowSeconds() * 0.45)
    val light = glass.picture(wall, pixels = 300, margin = 0.12, beam = beam)
    showImg((light * 0.35f).clamp().toSrgb(), caption = "wall at ${wall.f0} mm")
}
```

The rays are traced once, into `beam`, and moving the wall only asks where they land. The version in the
document has a slider too: drag it and the wall stops travelling and stays where you put it.

Here is where the rays go. The two faces of the glass reflect 7.6% of the light, and the other 92.4% reaches the wall. The pane
only decides where:

```diffstatic_runner {data-lang=kotlin screenshot="assets/glass_pictures/rays.png" capture="box" open-outputs="true" wait-output="true" embed="true" padding="12" timeout="200" name="glass-pictures-rays" alt="A 3D view of a clear slab with hundreds of thin golden rays leaving it. They lean towards the bright parts of the picture without crossing, and where sixty thousand of them land on the wall the dots draw the face"}
import afield.media.image.*
import afield.simulation.optics.*

val painting = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear()
val glass = causticGlass(painting)
val beam = glass.shine(rays = 60_000)

// a dot where every ray lands, and the whole path of a few hundred
val landed = FLine()
for (ray in beam.toFLines(glass.distance, 60_000)) landed.moveTo(ray.nodes.last().to)
landed.pointed = true
landed.stroked = false
landed.pointSize = 0.5
landed.color = Vec4(1f, 0.95f, 0.8f, 0.8f)

val paths = beam.toFLines(glass.distance, 400)
paths.forEach { it.color = Vec4(1f, 0.8f, 0.35f, 0.25f) }

three {
    background("#0b0b0e")
    mesh(glass.mesh, wireframe = false, opacity = 0.55)
    lines(landed)
    lines(paths)
    fitTo(Vec3(-55f, -60f, -200f), Vec3(55f, 60f, 0f))
    camera(yaw = 52.0, pitch = 12.0, padding = 0.8)
}
```

## Glass for a drawing

Any `Img` will do, so anything you can draw will too. Draw thick lines: a thin one has to gather its light from
a wide stretch of glass, and that takes steeper ripples.

```diffstatic_runner {data-lang=kotlin screenshot="assets/glass_pictures/drawing.png" capture="box" open-outputs="true" wait-output="true" embed="true" padding="12" timeout="200" name="glass-pictures-drawing" alt="Left, the glass for a line drawing: a soft bright dome. Right, the light it throws: a rose curve with ten petals inside a ring, bright and even along every line, with fine contour-like threads of light in the dark"}
import afield.media.image.*
import afield.simulation.optics.*

fun polar(radius: (Double) -> Double) =
    FLine().also { line ->
        for (i in 0..1440) {
            val a = i * PI / 360
            val x = 256 + radius(a) * cos(a)
            val y = 256 + radius(a) * sin(a)
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
    }
val rose = polar { 190 * cos(2.5 * it) }
val ring = polar { 225.0 }

val drawing = Img.zeros(512, 512).drawFLines([rose, ring], color = Vec4(1f, 1f, 1f, 1f), thickness = 12.0)
val glass = causticGlass(drawing, resolution = 512)

val light = glass.picture(pixels = 420, beam = glass.shine(rays = 4_000_000, spread = 0.1))
showImgGrid(
    "the glass" to glass.thickness.normalized(),
    "the light it throws" to (light * 0.12f).toSrgb(),
    cellSide = 420,
)
```

Even the black parts keep a little light, because the pane has no holes in it. `black` says how much, as a
fraction of the average; less gives more contrast and a harder job for the glass.

## The size of the light

A real light is not a point. The sun is about half a degree across, and every spot in the picture becomes a small image of
it. The blur is as wide as the light looks from the glass times the distance to the wall, so bring the wall nearer
and design the glass for there:

```diffstatic_runner {data-lang=kotlin screenshot="assets/glass_pictures/light_size.png" capture="box" open-outputs="true" wait-output="true" embed="true" padding="12" timeout="200" name="glass-pictures-light-size" alt="The thrown face three times. A point of light gives a sharp picture with contour lines in the dark parts; the sun at 200 mm gives a soft one with few of them; the sun with the glass made for a wall at 120 mm is in between"}
import afield.media.image.*
import afield.simulation.optics.*

val painting = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear()
val far = causticGlass(painting, resolution = 384)
val near = causticGlass(painting, resolution = 384, distance = 120.0)

fun thrown(glass: CausticGlass, spread: Double) =
    (glass.picture(pixels = 300, beam = glass.shine(rays = 3_000_000, spread = spread)) * 0.35f).toSrgb()
showImgGrid(
    "a point of light" to thrown(far, 0.0),
    "the sun, wall at 200 mm" to thrown(far, 0.53),
    "the sun, wall at 120 mm" to thrown(near, 0.53),
    cellSide = 300,
    columns = 3,
)
println("ripples ${far.relief.f1} mm deep for 200 mm, ${near.relief.f1} mm for 120 mm")
```

The price is depth: a nearer wall needs sharper bends, so deeper ripples.

For a lamp instead of the sun, say where it is, and the glass allows for the light spreading out on its way.
For light that comes in at a slant, give the angles:

```diffstatic {data-lang=kotlin}
causticGlass(painting, light = LightSource.Point(400.0)) // a lamp 400 mm behind the pane
causticGlass(painting, light = LightSource.Parallel(right = 12.0, up = -8.0)) // leaning, in degrees
```

## Does the finished pane do it?

`shine` and `picture` know nothing about the design. They send rays at the finished mesh and bend each one by Snell's
law at every flat triangle it meets, losing a little to reflection each time, so what they show is what that shape of
glass would do. This compares the light along one row, through the eyes, with what was asked for:

```diffstatic_runner {data-lang=kotlin screenshot="assets/glass_pictures/row.png" capture="box" open-outputs="true" wait-output="true" embed="true" padding="12" timeout="200" name="glass-pictures-row" alt="A line plot of brightness across the picture through the eyes. The thrown light follows the light asked for closely over the face, except in the dip at the first eye, where it is about a third brighter, and jitters around it in the dark background"}
import afield.media.image.*
import afield.simulation.optics.*

val painting = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear()
val glass = causticGlass(painting, resolution = 384)
val beam = glass.shine(rays = 8_000_000)
val asked = glass.target.resize(128, 151)
val thrown = glass.picture(pixels = 128, beam = beam)

val row = 48
showSignals(
    "asked for" to List(128) { asked.at(it, row) * beam.through },
    "thrown" to List(128) { thrown.at(it, row) },
    title = "light along one row, through the eyes",
    xTitle = "across the picture",
    yTitle = "light, 1 = no glass",
)
println(beam)
```

The thrown light does not get as dark as it should at the first eye. The jitter at the left is the dark background, where the row
crosses the contour lines. A flat pane and a plain lens go through the same tracer in the tests, and come out as the textbook says they should.

## Making one

`saveStl` writes the pane as a closed solid in millimetres, for a mill or a printer:

```diffstatic {data-lang=kotlin}
val glass = causticGlass(painting, width = 100.0, distance = 200.0, index = 1.49) // acrylic
println("${glass.relief.f1} mm of ripple, at most ${glass.steepest.f1} degrees steep")
glass.saveStl(java.io.File("girl.stl"))
```

`thickness` is the thinnest the pane gets, and the ripples stand on top of that. Window glass has an `index` of about 1.52. Paint the edges
black if the light comes from a lamp or at a slant: some of it reaches the narrow sides from inside, bounces, and draws bright
streaks across the picture. `shine(blackEdges = false)` shows you.

!!! warning "Not yet milled"
    Nobody has cut a pane from Field yet. The rippled face has to be polished clear without rounding off its
    shape, and the trace assumes a perfect surface. It can be done: the authors of the paper below milled theirs from acrylic.

For the room at the top of this page, `traceLight` follows the lamp's light through the pane, and a patch of the wall is given a
material that glows where it lands. The [path tracer](path_tracing.md) does everything after that: the glass, the card, and the
light the picture casts on the table. On its own the path tracer works backwards from the camera, and hardly any of its paths would
find a small lamp through a lens.

## How it works

The hard question is which part of the pane should light which part of the wall. Each bright patch must collect light from a
wider piece of glass, without two pieces ever crossing. That is a transport problem, and
[`transportDensity`](optimal_transport.md#reshaping-one-picture-into-another) solves it. Each point of the glass then needs one
particular slope to send its light there, and the slopes are added up into a surface. No surface has exactly those slopes,
so the first try lands slightly wrong. `causticGlass` measures by how much, asks for a picture that is wrong by the same amount the
other way, and repeats.

This is caustic design. Schwartzburg, Testuz, Tagliasacchi and Pauly describe a method that also handles completely black
areas and lines of concentrated light, in
[*High-contrast Computational Caustic Design*](https://doi.org/10.1145/2601097.2601200)
([free copy](https://theialab.ca/pubs/schwartzburg2014caustics.pdf)).

## Where to go next

- [Optimal transport](optimal_transport.md#reshaping-one-picture-into-another) has the map on its own, for morphing one
  picture into another.
- [Progressive path tracing](path_tracing.md#clear-tinted-thin-and-frosted-glass) has the glass materials.
- [Hölder dither](holder_dither.md) turns the same two faces into dots and hatching.
