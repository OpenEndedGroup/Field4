# Engraved maps from heightmaps

A sixteenth-century atlas plate shows its mountains with short strokes cut into copper. Each
stroke runs down the slope, the strokes crowd together on the side away from the light, and lines
parallel to the coast ripple out across the sea. Colour was brushed on by hand afterwards. This
page builds such a plate from a heightmap, using real elevation data or noise, as ordinary FLines,
so you can draw it, colour it, or send it to a pen plotter.

The idea comes from Hugo Duprez's
[Making a fantasy map like a 16th century atlas](https://www.spritefusion.com/blog/making-a-fantasy-map-like-a-16th-century-atlas)
on the Sprite Fusion blog. The post shows the look and its six colouring styles. The algorithms
below are Field's own.

## Heights and their contours

`Heightmap.terrarium(...)` downloads the public
[Terrain Tiles on AWS](https://registry.opendata.aws/terrain-tiles/) (Mapzen's "terrarium" PNGs,
elevation in metres) and caches them under `~/.afield/cache/terrarium/`, so after the first run it
works offline. Two zoom-8 tiles cover Corsica. `floored(-60.0)` makes the sea shallow so the land
gets the whole height range, `normalized()` puts the heights in `0..1`, and `resized(270)` keeps
270 samples across. `smoothed(2)` blurs the heights twice: without it the contours step along the
grid and the slope jumps from cell to cell, and every stroke that follows the slope zig-zags.

Everything on the plate starts from level sets. `map.levels(h)` gives the closed lines where the
ground is exactly at height `h`, by the marching squares on
[Voronoi, Contours & Clusters](spatial_geometry_examples.md#contours-of-a-field). At the sea level
that line is the coast; every `interval` above it is a contour:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/contours.png" alt="Corsica on cream paper drawn only with lines: a heavy dark coastline and faint brown contour lines every 0.06 of height, crowding together on the steep mountains down the middle of the island" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" embed=true name="engraved-atlas-contours"}
import afield.geometry.terrain.*

// Corsica from the public Terrain Tiles: two zoom-8 tiles, the sea made shallow, cropped to the
// island, resampled to 270 samples across and smoothed
val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)
val ink = vec(0.16, 0.12, 0.09, 1.0)

// the coast is the level set at sea level, drawn heavy
val coast = map.levels(map.seaLevel).map {
    polylineFrom(it, closed = true).also { c ->
        c.color = ink
        c.thickness = 1.6
    }
}

// a faint contour every 0.06 of height above it
val interval = 0.06
val contours = ArrayList<FLine>()
var level = map.seaLevel + interval
while (level < 1.0) {
    for (ring in map.levels(level)) contours +=
        polylineFrom(ring, closed = true).also {
            it.color = vec(0.16, 0.12, 0.09, 0.5)
            it.thickness = 0.45
        }
    level += interval
}

showPlaneGrid(
    "${coast.size} coast lines, ${contours.size} contours" to paper(map) + contours + coast,
    columns = 1,
    cellWidth = 560,
)
```

## Hachures, row by row

An engraver shades a slope with **hachures**: short strokes cut straight down the slope, laid in
rows. Each row fills the band between two contours. The strokes stand close together at an even
spacing along the upper contour and each runs down until it nearly reaches the contour below, so
the contours themselves are not drawn: they show as the thin gaps between one row and the next.

To lay out each row, start with these three functions. `everyAlong(contour, spacing)` gives evenly spaced points along a
contour, where a row's strokes start. `map.downhill(start, stopBelow, maxLength)` follows the
gradient down from a point, the way water would run, and stops when the ground falls below
`stopBelow`. `map.darkness(x, y, style)` says how much the ground there faces away from the light
(from the top left), from 0 for lit or flat to 1. Lit ground gets no stroke, and the darker the
ground the heavier the stroke, so the shadowed side of every ridge reads as dark:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/rows.png" alt="Two zoomed panels of the Corsican mountains on cream paper. Left: only the contour lines. Right: the same ground drawn only with rows of short dark strokes, closely and evenly spaced, each running straight downhill from one contour almost to the next, the rows following the contours with thin gaps between them, heavier on the slopes facing away from the top-left light and absent on the lit slopes" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" embed=true name="engraved-atlas-rows"}
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)
val style = EngravingStyle(contourInterval = 0.05, hatchSpacing = 1.2)
val interval = style.contourInterval

val contours = ArrayList<FLine>()
val hachures = ArrayList<FLine>()
var level = map.seaLevel + interval
while (level < 1.0) {
    for (contour in map.levels(level)) {
        contours +=
            polylineFrom(contour, closed = true).also {
                it.color = vec(0.16, 0.12, 0.09, 0.5)
                it.thickness = 0.45
            }
        // one row: a stroke every hatchSpacing along the contour
        for (start in everyAlong(contour, style.hatchSpacing)) {
            val dark = map.darkness(start.x.toDouble(), start.y.toDouble(), style)
            // ground that faces the light stays white
            if (dark < style.minDarkness) continue
            // run downhill, stopping a little short of the next contour down
            val path = map.downhill(start, level - interval * 0.85, maxLength = 24.0)
            hachures +=
                polylineFrom(path).also {
                    it.color = style.ink
                    it.thickness = 0.3 + 0.9 * dark
                }
        }
    }
    level += interval
}

// the high ground in the middle of the island, close up: draw only what starts in the window
val window = Rect(105.0, 225.0, 90.0, 90.0)
fun inWindow(l: FLine) =
    l.nodes.first().to.let { it.x in window.x..(window.x + window.w) && it.y in window.y..(window.y + window.h) }
val near = hachures.filter { inWindow(it) }
showPlaneGrid(
    "the contours" to
        paper(map) +
            contours.filter { c ->
                c.nodes.any {
                    it.toOrNull?.let { p ->
                        p.x in window.x..(window.x + window.w) && p.y in window.y..(window.y + window.h)
                    } == true
                }
            },
    "${near.size} hachures in rows between them" to paper(map) + near,
    columns = 2,
    cellWidth = 420,
    window = window,
)
```

## Cross-hatching the steepest faces

On the steepest faces an engraver cuts a second set of lines *across* the hachures, along the
slope rather than down it, to darken them further. Follow extra contours at a third and two-thirds of the distance between successive levels.
Keep only the parts on steep ground in shadow. `map.gradient(x, y)` is the slope at a point; multiplied
by `style.relief` (how much the heights are exaggerated) it is compared with `crossHatchSlope`.
The red lines here are the cross-hatching:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/cross.png" alt="A zoomed panel of the Corsican mountains: rows of dark hachures between contours, and on the steepest shadowed faces short red lines running along the contours across the hachures" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" embed=true name="engraved-atlas-cross"}
import afield.geometry.terrain.*
import kotlin.math.hypot

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)
val style = EngravingStyle(crossHatchSlope = 1.2)
val (hachures, _) = hatch(map, style)
val red = vec(0.7, 0.15, 0.1, 1.0)

// is the ground at p steep enough, and in shadow?
fun steep(p: Vec2): Boolean {
    val g = map.gradient(p.x.toDouble(), p.y.toDouble())
    val shadow = map.darkness(p.x.toDouble(), p.y.toDouble(), style) >= style.minDarkness
    return shadow && hypot(g.x.toDouble(), g.y.toDouble()) * style.relief > style.crossHatchSlope
}

// contours at the thirds between the real ones, cut into the runs that lie on steep ground
val cross = ArrayList<FLine>()
var level = map.seaLevel + style.contourInterval
while (level < 1.0) {
    for (third in [1.0, 2.0]) for (ring in map.levels(level - style.contourInterval * third / 3)) {
        var run = ArrayList<Vec2>()
        for (p in ring + ring.first()) {
            if (steep(p)) run += p
            else {
                if (run.size >= 3)
                    cross +=
                        polylineFrom(run).also {
                            it.color = red
                            it.thickness = 0.6
                        }
                run = ArrayList()
            }
        }
    }
    level += style.contourInterval
}

showPlaneGrid(
    "${cross.size} cross-hatches across ${hachures.size} hachures" to paper(map) + hachures + cross,
    columns = 1,
    cellWidth = 560,
    window = Rect(105.0, 225.0, 90.0, 90.0),
)
```

`hatch(map, style)` returns both sets, `(hachures, crossHatches)`, made as the last two boxes made
them.

[Hölder dither](holder_dither.md#crosshatching-with-two-and-three-pencils) cross-hatches a photograph
rather than a heightmap: two or three pencils of straight lines, combined by a power mean, darken
wherever the picture is dark, with no slope or contours involved.

## Ripples on the sea

Around the coast an engraved sea has lines that follow the shore outwards, each fainter and more
broken than the one inside it. They are level sets too, of a different field: `seaDistance(map)`
is a heightmap whose value is the distance to the nearest land, so its level sets run parallel to
the coast. `generateIsoContours` draws them, and the outer ones are cut into dashes, as a burin
lifts off the copper:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/ripples.png" alt="Corsica's heavy coastline on cream paper with seven lines around it following the shore out to sea, the inner two continuous and dark, the outer ones fainter and broken into dashes" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" embed=true name="engraved-atlas-ripples"}
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)
val ink = vec(0.16, 0.12, 0.09, 1.0)
val coast = map.levels(map.seaLevel).map {
    polylineFrom(it, closed = true).also { c ->
        c.color = ink
        c.thickness = 1.6
    }
}

// distance from land, 0 on land; its level sets follow the coast
val distance = seaDistance(map)
val w = map.width - 1.0
val h = map.height - 1.0

val ripples = ArrayList<FLine>()
for (k in 1..7) {
    val fade = 1.0 - (k - 1) / 7.0
    for (line in generateIsoContours(distance.field(), 0.0, w, 0.0, h, map.width - 1, map.height - 1, k * 3.6)) {
        // the first two ripples are whole; further out every third piece is left out
        val pieces = if (k <= 2) [line] else line.chunked(10).filterIndexed { i, _ -> i % 3 != 2 }
        for (piece in pieces) if (piece.size >= 2) {
            ripples +=
                polylineFrom(piece).also {
                    it.color = vec(0.16, 0.12, 0.09, 0.3 + 0.6 * fade)
                    it.thickness = 0.3 + 0.4 * fade
                }
        }
    }
}

showPlaneGrid("${ripples.size} ripple strokes" to paper(map) + ripples + coast, columns = 1, cellWidth = 560)
```

## Colouring by hand

Colour was brushed onto a printed plate afterwards, in a few recognisable manners. These fills go
*under* the strokes. **Limned** puts colour only along the coast, as a broad soft band. **Full
wash** floods the sea in blue and the land in pale bands by height. Each band is the filled level
set at its height, painted from low to high so the higher bands cover the lower ones.
**Heightened** is the same with opaque, saturated body colour:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/colour.png" alt="Three copies of the engraved Corsica side by side: limned, with blue and green only along the coast on cream paper; full wash, with pale green and ochre land on a pale blue-grey sea; heightened, with saturated greens and browns on a deep blue sea" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" embed=true name="engraved-atlas-colour"}
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(160).smoothed(1)
val plate = engrave(map, EngravingStyle(ripples = 5)).all()
val coast = map.levels(map.seaLevel)

fun fill(ring: List<Vec2>, colour: Vector4f) = polylineFrom(ring, closed = true).also {
    it.filled = true
    it.stroked = false
    it.color = colour
}
fun band(ring: List<Vec2>, colour: Vector4f, width: Double) = polylineFrom(ring, closed = true).also {
    it.color = colour
    it.thickness = width
}
val sheet =
    [vec(-2.0, -2.0), vec(map.width + 1.0, -2.0), vec(map.width + 1.0, map.height + 1.0), vec(-2.0, map.height + 1.0)]

// limned: a broad blue band along the coast, a narrower green one over it
val limned =
    coast.map { band(it, vec(0.38, 0.62, 0.72, 0.55), 7.0) } + coast.map { band(it, vec(0.52, 0.66, 0.33, 0.6), 3.0) }

// a wash: the sea, then one band of land per colour, by height, low to high
fun wash(sea: Vector4f, land: List<Vector4f>): List<FLine> {
    val out = ArrayList<FLine>()
    out += fill(sheet, sea)
    for ((b, colour) in land.withIndex()) {
        val level = map.seaLevel + (1.0 - map.seaLevel) * b / land.size
        out += map.levels(level).map { fill(it, colour) }
    }
    return out
}
val pale = [
    vec(0.80, 0.80, 0.55, 0.55),
    vec(0.70, 0.78, 0.48, 0.5),
    vec(0.62, 0.72, 0.44, 0.5),
    vec(0.76, 0.66, 0.44, 0.5),
    vec(0.70, 0.55, 0.40, 0.5),
    vec(0.88, 0.84, 0.76, 0.6),
]
val rich = [
    vec(0.62, 0.70, 0.30, 0.95),
    vec(0.42, 0.58, 0.24, 0.95),
    vec(0.32, 0.48, 0.22, 0.95),
    vec(0.62, 0.46, 0.22, 0.95),
    vec(0.72, 0.56, 0.24, 0.95),
    vec(0.86, 0.70, 0.30, 0.95),
]

showPlaneGrid(
    "limned" to paper(map) + limned + plate,
    "full wash" to paper(map) + wash(vec(0.56, 0.72, 0.76, 0.55), pale) + plate,
    "heightened" to paper(map) + wash(vec(0.20, 0.42, 0.55, 0.9), rich) + plate,
    columns = 3,
    cellWidth = 300,
)
```

## All of it in one call

Now put the whole plate together with a few calls to `afield.geometry.terrain`.
`engrave(map, style)` makes the coast, the contours, the hachures and cross-hatching and the
ripples, and returns them by kind (`plate.coast`, `plate.hachures`, and so on; `plate.all()` in
drawing order). `wash(map, WashStyle.HEIGHTENED)` lays the paper and the colour, with every edge
wobbled and every fill's colour shifted a little so it looks brushed rather than printed
(`unevenness = 0.0` turns that off). `atlasLabel` sets a name in a Hershey font with each letter
slightly off its line, like hand lettering. `EngravingStyle` holds every number the steps used:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/plate.png" alt="Two engraved maps of Corsica side by side, labelled Corsica in italic lettering: on the left dark brown ink on cream paper, with a heavy coast, rows of hachures down the shadowed slopes, cross-hatching on the steepest faces and broken ripple lines around the coast; on the right the same plate over heightened colour, green lowlands, ochre highlands and a deep blue sea" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" embed=true name="engraved-atlas-plate"}
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)

val style = EngravingStyle(crossHatchSlope = 1.2)
val plate = engrave(map, style)
val title = atlasLabel("Corsica", 4.0, 40.0, size = 14.0)

showPlaneGrid(
    "${plate.summary()}" to paper(map) + plate.all() + title,
    "heightened" to wash(map, WashStyle.HEIGHTENED) + plate.all() + title,
    columns = 2,
    cellWidth = 420,
)
```

## An island from noise

`Heightmap.procedural(...)` makes an island from ridged Perlin noise. A falloff pulls the
border under the sea, and a few passes of slope-limited smoothing round off the valleys the way
erosion does. Change `seed`, `ridged` or `sea` and run the box again. `atlasLabel` sets a name in a
Hershey font with each letter slightly off its line and turned a little, like hand lettering.

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/island.png" alt="Two copies of a made-up island side by side, labelled Insula Incognita: on the left engraved in brown ink on cream paper, with dense hachures on the south-east-facing slopes and ripple lines around the coast; on the right the same plate over heightened colour, with green lowlands, ochre and gold highlands and a deep blue sea" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" name="engraved-atlas-island" embed=true}
import afield.geometry.terrain.*

// a made-up island: ridged noise, an edge falloff to drown the border, and a few passes of slope-limited
// smoothing; change the seed, the ridging or the sea level and run again
val island = Heightmap.procedural(seed = 11, size = 220, ridged = 0.6)
val plate = engrave(island, EngravingStyle(hatchSpacing = 2.6, relief = 30.0, ripples = 9, rippleSpacing = 2.0))
val name = [atlasLabel("Insula", 4.0, 12.0, size = 9.0), atlasLabel("Incognita", 4.0, 25.0, size = 9.0, seed = 6)]

showPlaneGrid(
    "engraved" to paper(island) + plate.all() + name,
    "heightened" to wash(island, WashStyle.HEIGHTENED) + plate.all() + name,
    columns = 2,
    cellWidth = 440,
)
```

## Sliders for the strokes

Put sliders on the values in `EngravingStyle` and draw a fresh plate as you change them. This
box lets you adjust
the hatch spacing, the relief (how much the heights are exaggerated before they are lit) and the
direction the light comes from:

```diffstatic {data-lang=kotlin}
import afield.geometry.terrain.*

val island = Heightmap.procedural(seed = 11, size = 160, ridged = 0.6)
var style = EngravingStyle(ripples = 6, rippleSpacing = 2.0)

// redraw the plate whenever a slider moves
fun draw() {
    val plate = engrave(island, style)
    lines(paper(island) + plate.all(), channel = "plate", w = 520.0, h = 520.0, fitToSize = true)
}

controlGroup("Engraving") {
    slider("hatch spacing", min = 0.8, max = 4.0, initialValue = style.hatchSpacing) {
        style = style.copy(hatchSpacing = it)
        draw()
    }
    slider("relief", min = 5.0, max = 60.0, initialValue = style.relief) {
        style = style.copy(relief = it)
        draw()
    }
    slider("light angle (degrees)", min = 0.0, max = 360.0, initialValue = 225.0) {
        val a = Math.toRadians(it)
        style = style.copy(light = vec(Math.cos(a), Math.sin(a)))
        draw()
    }
}
draw()
```

## From engraving to colour

`faded(lines, amount)` scales the opacity of a list of FLines. Fade a wash in over the paper and
let the engraving print a little lighter as it does, and one number runs from the bare plate to a
fully coloured map:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/blend.png" alt="Three copies of engraved Corsica side by side: at colour 0 dark brown ink on cream paper; at colour 0.4 the land a muted green and the sea a grey blue under slightly lighter ink; at colour 1 saturated green and ochre land on a deep blue sea" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" name="engraved-atlas-blend" embed=true}
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(200).smoothed(2)
val plate = engrave(map, EngravingStyle(ripples = 5)).all()
val colours = wash(map, WashStyle.HEIGHTENED)

// the colour fades in over the paper while the engraving prints a little lighter
fun blend(colour: Double) = paper(map) + faded(colours, colour) + faded(plate, 1.0 - 0.45 * colour)

showPlaneGrid(
    "colour 0" to blend(0.0),
    "colour 0.4" to blend(0.4),
    "colour 1" to blend(1.0),
    columns = 3,
    cellWidth = 300,
)
```

The same blend on a slider:

```diffstatic {data-lang=kotlin}
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(200).smoothed(2)
val plate = engrave(map, EngravingStyle(ripples = 5)).all()
val colours = wash(map, WashStyle.HEIGHTENED)

// 0 is the bare engraving, 1 the full colour with the engraving printed lighter over it
fun draw(colour: Double) {
    val picture = paper(map) + faded(colours, colour) + faded(plate, 1.0 - 0.45 * colour)
    lines(picture, channel = "plate", w = 360.0, h = 700.0, fitToSize = true)
}

slider("engraved ↔ coloured", min = 0.0, max = 1.0, initialValue = 0.5) { draw(it) }
draw(0.5)
```

## Light and shadow

An engraver shades with strokes; a relief map shades with light. `Relief(map, style)` lights the
heightmap the way Tyler Morgan-Wall's [Rayshader](https://www.tylermw.com/posts/rayverse/rayshader-1-0-exit-the-matrix.html)
does, in three passes, each a number from 0 to 1 per sample:

- **slope light** (`relief.lambert`): how squarely the ground faces the sun;
- **cast shadows** (`relief.shadows`): from every sample, a march toward the sun that keeps the
  steepest skyline it passes. A skyline above the sun is shadow, and because the sun has a size
  (`sunSize`, in degrees) a skyline that cuts across its disc gives a soft edge;
- **ambient occlusion** (`relief.ambientOcclusion`): how much sky a sample sees, from the skyline
  in `aoDirections` directions (16 by default) out to `aoRadius` grid units, so valleys darken and ridges stay bright whatever the sun does.

Light picks out every wrinkle of the ground, so for shaded relief use far more samples than
for the engraving’s strokes.
`Heightmap.terrariumArea(zoom, west, south, east, north)` fetches every tile over a box of
longitude and latitude and crops to it. At zoom 11 Corsica is 1601 × 3381 samples, about 57 m
apart, and zoom 12 halves that again (the 30 m elevation models Rayshader's maps are made from are
close to zoom 12). `zScale` says how many grid units one unit of height is. The map knows where it is on the
Earth and how many metres its heights are, so `map.trueZScale(3.0)` is Corsica at three times its
true steepness. Here are the three passes and their product over the mountains round Monte Cinto
at zoom 12, with the sun low in the north-west:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/relief_layers.png" alt="Four grey views of the mountains of north-west Corsica side by side: slope light, bright on north-west faces; cast shadows, white with long black shadows falling south-east of the ridges; ambient occlusion, pale with fine dark threads along every valley; and the product of the three, a detailed hillshade" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" embed=true name="engraved-atlas-relief-layers"}
import afield.geometry.terrain.*

// the mountains round Monte Cinto at zoom 12, about 28 m a sample
val hills =
    Heightmap.terrariumArea(zoom = 12, west = 8.70, south = 42.25, east = 9.05, north = 42.55)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
// three times as steep as they are, a sun 25 degrees up in the north-west
val relief =
    Relief(hills, ReliefStyle(sunAzimuth = 315.0, sunAltitude = 25.0, zScale = hills.trueZScale(3.0), aoRadius = 80.0))

val picture = besides(
    relief.image(ReliefLayer.LAMBERT),
    relief.image(ReliefLayer.SHADOWS),
    relief.image(ReliefLayer.AMBIENT_OCCLUSION),
    relief.image(ReliefLayer.LIGHT),
)
// about twice the panel's width: the full picture is thousands of pixels across
val shown = picture.scaledTo(1824)
showImage(shown.pixels, shown.width, shown.height, "relief")
```

Each pass runs on the CPU, distributing rows of samples among its cores. Measured in a box on a 10-core Apple
silicon laptop, on the whole island at 802 × 1691 samples with the JIT warm: slope light 2 ms,
the shadows about 200 ms, ambient occlusion about 1.6 s (16 directions). The 28
tiles take about 9 s to download the first time. Ambient occlusion does not depend on the sun, so
`relief.withSun(azimuth)` keeps it, but a new sun on the whole island still takes about a second.

## Shaded relief in colour

`ReliefLayer.SHADED` colours the land by height, from lowland green through tan to pale rock, and
lights it in the Swiss manner: lit slopes warm towards yellow and shade cools towards blue-grey
instead of only darkening. Each pixel is worked out where it falls. The light is interpolated
between samples and the colour comes from the interpolated height. The coast is drawn where the
interpolated height crosses the sea level, blended over one pixel, so it is a smooth line rather
than a staircase of samples. `overlay(image, lines, scale)` draws FLines over the picture with
Field's own line renderer. On the right below, the engraving from the sections above, made on a
270-sample copy of the map, is scaled up and printed onto the relief. The tiles store the sea as
0 m, so the coast is put at 0.5 m with `withSeaLevel`; at the coast itself the sea would
otherwise be drawn half land:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/relief_engraved.png" alt="Two copies of Corsica at full resolution: on the left a colour shaded relief, green lowlands and tan mountains crossed by fine sunlit ridges and cool blue-grey shadowed valleys on a light blue sea, with a smooth coastline; on the right the same relief with dark brown engraved contours, hachures and sea ripples printed over it" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" scale="1" embed=true name="engraved-atlas-relief-engraved"}
import afield.geometry.terrain.*

/*
Corsica at zoom 11: every terrain tile over the island (98 of them, cached after the first run),
cropped to it, about 57 m a sample. The tiles store the sea as 0 m, so the coast is put just
above it; then the sea is made shallow and the heights put in 0..1
*/
val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.50, south = 41.33, east = 9.60, north = 43.05)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
val relief = Relief(map, ReliefStyle(sunAltitude = 30.0, zScale = map.trueZScale(3.0), aoRadius = 60.0))
val shaded = relief.image(ReliefLayer.SHADED)

// the engraving wants a coarse map for its strokes; its lines are scaled up onto the fine one
val coarse = map.resized(270).smoothed(2)
val plate = faded(engrave(coarse, EngravingStyle(ripples = 4)).all(), 0.6)
val engraved = overlay(shaded, plate, scale = (map.width - 1.0) / (coarse.width - 1.0))

val picture = besides(shaded, engraved)
// about twice the panel's width: the full picture is thousands of pixels across
val shown = picture.scaledTo(1200)
showImage(shown.pixels, shown.width, shown.height, "relief")
```

## Where the resolution went

When you use the engraving’s coarse map for shaded relief, you lose much of the detail in the
landscape. At zoom 8 the samples are 453 m apart, so the whole island is about 200 × 420
samples. `resized(270)` stretches that to 270 across by interpolation, and `smoothed(...)`
blurs it further. Below is the coast around Calvi drawn at the same scale from two maps. On the
left, the engraving’s map coloured sample by sample (`perCell = true`). On the right, zoom 12
rendered pixel by pixel. Zoom 10 is not
enough here: its tiles carry a smooth shelf of land out past the real coast.

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/relief_before_after.png" alt="Two crops of the coast around Calvi in north-west Corsica at the same scale: on the left blurry blocks of colour with a stair-stepped coastline; on the right sharp ridges, valleys and a smooth, detailed coastline" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" embed=true name="engraved-atlas-relief-before-after"}
import afield.geometry.terrain.*

// the old map: zoom 8, stretched to 270 across and blurred, as the engraving uses it
val old =
    Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
        .floored(-60.0)
        .cropped(8, 0, 210, 440)
        .normalized()
        .resized(270)
        .smoothed(1)

// the same box of ground from each, drawn 600 pixels across: the old map sample by sample, the
// new one (zoom 12 here, about 28 m a sample) pixel by pixel
val box = [8.55, 42.42, 8.95, 42.68]
fun calvi(m: Heightmap, perCell: Boolean): afield.ui.visualization.RasterImage {
    val crop = m.croppedTo(west = box[0], south = box[1], east = box[2], north = box[3])
    val relief = Relief(crop, ReliefStyle(zScale = crop.trueZScale(3.0), aoRadius = 40.0 * crop.width / 300.0))
    return relief.image(ReliefLayer.SHADED, pixelsPerSample = 600.0 / crop.width, perCell = perCell)
}
val fine =
    Heightmap.terrariumArea(zoom = 12, west = box[0], south = box[1], east = box[2], north = box[3])
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()

val picture = besides(calvi(old, true), calvi(fine, false))
showImage(picture.pixels, picture.width, picture.height, "relief")
```

## Geography on the map

Because the map holds its own extent, a line drawn in longitude and latitude goes onto it with
`map.projected(lines)`, and a single place with `map.project(lon, lat)`. Below, the towns of
Corsica and straight segments between the stations of its railway (Ajaccio, Corte, Ponte-Leccia,
then Bastia and Calvi; the real track winds more) are drawn in degrees and projected. The triangle
is Monte Cinto, the island's summit:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/relief_geography.png" alt="Colour shaded relief of Corsica with a dark red line joining Ajaccio, Corte, Ponte-Leccia, Bastia and Calvi, round markers at six towns with upright names beside them, and a small triangle on Monte Cinto among the highest peaks in the north-west of the island" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" scale="1" embed=true name="engraved-atlas-relief-geography"}
import afield.geometry.terrain.*

/*
Corsica at zoom 11: every terrain tile over the island (98 of them, cached after the first run),
cropped to it, about 57 m a sample. The tiles store the sea as 0 m, so the coast is put just
above it; then the sea is made shallow and the heights put in 0..1
*/
val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.50, south = 41.33, east = 9.60, north = 43.05)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
val relief = Relief(map, ReliefStyle(sunAltitude = 30.0, zScale = map.trueZScale(3.0), aoRadius = 60.0))
val ink = vec(0.45, 0.08, 0.06, 1.0)

// longitude, latitude in degrees
val towns = mapOf(
    "Ajaccio" to vec(8.737, 41.919),
    "Corte" to vec(9.149, 42.306),
    "Bastia" to vec(9.451, 42.698),
    "Calvi" to vec(8.757, 42.568),
    "Porto-Vecchio" to vec(9.280, 41.591),
    "Bonifacio" to vec(9.159, 41.387),
)
val ponteLeccia = vec(9.205, 42.461)

// the railway as straight segments between stations, drawn in degrees and then projected
val rail = [
    polylineFrom([towns["Ajaccio"]!!, towns["Corte"]!!, ponteLeccia, towns["Bastia"]!!]),
    polylineFrom([ponteLeccia, towns["Calvi"]!!]),
].onEach {
    it.color = ink
    it.thickness = 6.0
}
val marks = ArrayList<FLine>()
for ((name, lonLat) in towns) {
    val p = map.project(lonLat.x.toDouble(), lonLat.y.toDouble())
    marks +=
        FLine().circle(p.x, p.y, 12.0).also {
            it.filled = true
            it.color = ink
        }
    marks +=
        atlasLabel(name, p.x + 20.0, p.y + 12.0, size = 40.0, font = "timesr", ink = ink).also { it.thickness = 3.0 }
}
val cinto = map.project(8.946, 42.379)
marks +=
    FLine()
        .moveTo(cinto.x, cinto.y - 22)
        .lineTo(cinto.x + 20, cinto.y + 14)
        .lineTo(cinto.x - 20, cinto.y + 14)
        .lineTo(cinto.x, cinto.y - 22)
        .also {
            it.color = vec(0.1, 0.1, 0.1, 1.0)
            it.thickness = 5.0
        }

val picture = relief.image(ReliefLayer.SHADED, lines = map.projected(rail) + marks)
// about twice the panel's width: the full picture is thousands of pixels across
val shown = picture.scaledTo(1000)
showImage(shown.pixels, shown.width, shown.height, "relief")
```

`map.project(8.946, 42.379)`, Monte Cinto's longitude and latitude, comes out at (650.1, 1330.2) on the zoom 11 map, and the highest sample is (651, 1329), a sample away. The same projected lines go into 3D with `drape(map.projected(lines), map, zScale)`.

## A slider for the sun

Move the sun round the compass and up and down the sky. A new sun on the whole island at zoom 11
takes several seconds, too long to follow a slider, so this box lights a window of it, the
mountains of the north-west, at full resolution. The ambient occlusion is worked out once and
kept by `withSun`, so each move recomputes only the shadows and the slope light:

```diffstatic {data-lang=kotlin}
import afield.geometry.terrain.*

// the mountains of the north-west at zoom 11, about 57 m a sample: a window of the island small
// enough to light again as fast as a slider moves
val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.55, south = 42.15, east = 9.10, north = 42.62)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
var relief = Relief(map, ReliefStyle(zScale = map.trueZScale(3.0), aoRadius = 60.0))
var azimuth = 315.0
var altitude = 30.0

// recompute the sun-dependent passes and show the result
fun draw() {
    relief = relief.withSun(azimuth, altitude)
    val picture = relief.image(ReliefLayer.SHADED, pixelsPerSample = 1.0)
    showImage(picture.pixels, picture.width, picture.height, "relief")
}

controlGroup("Sun") {
    slider("azimuth (degrees from north)", min = 0.0, max = 360.0, initialValue = azimuth) {
        azimuth = it
        draw()
    }
    slider("altitude (degrees)", min = 3.0, max = 80.0, initialValue = altitude) {
        altitude = it
        draw()
    }
}
draw()
```

## In three dimensions

Rayshader's best-known picture is the map lifted into a solid block. `map.reliefBlock(zScale, base, step)`
builds one with `reliefMesh`: the surface, walls dropped `base` grid units below the sea, and a
floor, centred on the origin with height up and north away along −z. The
[shaded relief starting point](agent_transcripts.md#shaded_relief_3d) puts it on the Vulkan
renderer. **relief block** builds the block from every second sample of the zoom 10 map (about
680,000 triangles), at five times the island's true steepness. Its top is textured with the shaded
relief at full resolution, one texel a sample, uploaded through a `StreamingTexture`. The
fragment shader works out each fragment's texture coordinate from its position and paints the
walls with wavy strata of earth. Drag in the window to orbit, scroll to zoom. The **turn** slider
spins the block, and the **sun** sliders light it again. That takes about a second on the whole
island, so it runs on its own thread and the texture is uploaded when it is done.

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/relief_block.png" alt="Corsica as a solid block on the Vulkan renderer, seen low from the south: the mountain spine in profile running away to Cap Corse at the far end, green lowlands and brown ridges on a pale blue sea, and a strip of striped tan wall along the near edge" timeout="300" capture="native-window" native-wait-frames="60" trim-native=true max-width="1600" embed=true name="engraved-atlas-relief-block" macro-file="../../dev_docs/agents/transcripts/shaded_relief_3d.yaml" capture-box="srb_renderer"}
// dev_docs/agents/transcripts/shaded_relief_3d.yaml: the starting point, as it opens
```

The shadow pass still runs on the CPU. A compute-shader version, which would let the sun move
the shadows every frame, is not written yet.

## The same terrain in 3D

You can also drape the engraved strokes over a 3D surface, and follow the sides of the mountain
as you orbit it. The
[engraved terrain starting point](agent_transcripts.md#engraved_terrain_3d) draws it on the Vulkan
renderer. **terrain** builds a `Mesh` with one vertex per sample and two triangles per cell,
coloured by `terrainColour(map, x, y, style)`, which is the wash style shaded by the same
north-west light the hachures use. **draped plate** lifts the engraving onto the surface with
`drape(lines, map, zScale)` (a plate point (x, y) goes to (x, height above sea level × zScale + lift, y)) and hands the
strokes to an [`FLineLayers`](afield_four_graphics.md#fline-layers), so every hachure lies on the
slope it shades. The shading already shows where the light falls, so this plate hachures every
slope that is not flat (`minDarkness = 0.06`), with the shadowed side still heavier. Lines drawn exactly on a surface lose the depth test to it about half the time, so
the strokes box's vertex shader does what a polygon offset would: it slides each end of a stroke
a little along its line of sight towards the eye (`depthBias`, 0.4% of its distance). The stroke
lands on the same pixel, but in front of the terrain. That only works if the depth buffer is finer than the bias: the camera's default near plane of 0.001 leaves it about two units coarse out at the island, which hid most of the strokes, so **atlas layers** sets `p.zNear = 1.0`. `drape` also cuts each stroke into pieces a quarter of a sample long and lifts them onto the mesh's own flat triangles (`meshHeight`), not the smoother bilinear surface, so no stretch of stroke runs inside a slope. The terrain box's **colour** slider runs from bare paper to the full style.

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/terrain3d.png" alt="Corsica in 3D seen from the south on the Vulkan renderer: a green and ochre relief of ridges and valleys rising out of a flat blue sea, dark hachure strokes lying on the slopes and faint ripple lines on the water around the coast" timeout="300" capture="native-window" native-wait-frames="120" trim-native=true max-width="1600" embed=true name="engraved-atlas-terrain3d" macro-file="../../dev_docs/agents/transcripts/engraved_terrain_3d.yaml" capture-box="eat_renderer"}
// dev_docs/agents/transcripts/engraved_terrain_3d.yaml: the starting point, as it opens
```

Open the **terrain** box to see how each grid cell becomes two triangles, and how the same
mesh takes colour from the slider. Its parent publishes the camera:

```diffstatic {data-lang=kotlin}
/*
terrain: the heightmap as a triangle mesh under the shared camera, every vertex coloured by
terrainColour (the wash style, lit from the north-west). The "colour" slider runs from bare paper
to the full style. Needs "atlas layers" as its parent.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)
val zScale = 40.0
var style = WashStyle.HEIGHTENED
var colour = 1.0

var m = Mesh()
var module = moduleHere()
module += "terrain" to m
renderer += "atlas terrain" to module

m.p = flineCamera.p
m.m = flineCamera.m

// One vertex per sample, two triangles per grid cell; the sea is held flat at sea level.
fun build() {
    val w = map.width
    val h = map.height
    m.set(w * h, 2 * (w - 1) * (h - 1)) {
        for (j in 0 until h) for (i in 0 until w) {
            val height = maxOf(map[i, j], map.seaLevel) - map.seaLevel
            pos.add(i, height * zScale, j)
            val c = terrainColour(map, i.toDouble(), j.toDouble(), style, colour)
            col.add(c.x, c.y, c.z, 1.0)
        }
        for (j in 0 until h - 1) for (i in 0 until w - 1) {
            val k = j * w + i
            tri.add(k, k + 1, k + w)
            tri.add(k + 1, k + w + 1, k + w)
        }
    }
}

slider("colour", min = 0.0, max = 1.0, initialValue = colour) {
    colour = it
    build()
}
build()
```

## For a pen plotter

The plate is stroke-only geometry, so `plotterSvg` from
[Knight tours and uncrossed paths](knight_tour_workshop.md) writes it as an SVG with one `<path>`
per stroke, fitted to an A4 sheet. Send the bare engraved plate and the lettering to the pen plotter.

```diffstatic {data-lang=kotlin}
import afield.geometry.leaper.plotterSvg
import afield.geometry.terrain.*

val island = Heightmap.procedural(seed = 11, size = 220, ridged = 0.6)
val plate = engrave(island, EngravingStyle(hatchSpacing = 2.6, relief = 30.0, ripples = 9, rippleSpacing = 2.0))

// strokes only, fitted to an A4 sheet: one <path> per stroke for a pen plotter
val name = [atlasLabel("Insula", 4.0, 12.0, size = 9.0), atlasLabel("Incognita", 4.0, 25.0, size = 9.0, seed = 6)]
val svg = plotterSvg(plate.all() + name)
val file = java.io.File(System.getProperty("java.io.tmpdir"), "insula_incognita.svg")
file.writeText(svg)
print("${svg.lines().count { it.startsWith("<path") }} pen paths, ${svg.length / 1024} KiB -> $file")
```

The same `plotterSvg` takes the strokes of [Hölder dither](holder_dither.md#lines-that-bend-for-a-plotter),
where the tone of a photograph, not a heightmap, sets how close the engraved lines run.

## Where to go next

- Tyler Morgan-Wall's [Rayshader 1.0](https://www.tylermw.com/posts/rayverse/rayshader-1-0-exit-the-matrix.html)
  is the R package whose shadows, ambient occlusion and map-held extent the relief sections follow.
- [Voronoi, Contours & Clusters](spatial_geometry_examples.md#contours-of-a-field) explains the
  marching-squares contouring that draws the coast, the contours and the ripples.
- [A pen that sees](a_pen_that_sees.md) hatches around a drawing with a learned pen, a different
  kind of hatching that follows strokes, not slopes.
- [Marbling with lines](marbling.md#for-a-pen-plotter) makes a very different sheet for the same plotter.
- [Hölder dither](holder_dither.md) engraves photographs instead of terrain, with lines that
  follow the picture's edges and swell in its shadows.
- [A changing list of FLines](afield_four_graphics.md#fline-layers) is the GPU layer the draped
  plate is drawn with.
- [Field 4 Graphics](afield_four_graphics.md) is the renderer contract the relief block and the
  draped terrain are boxes beneath.
- [Merge Trees & Contour Trees](contour_trees.md) describes how the level sets of a height field
  split and merge as the level rises.
- [Shaded relief, checked by a path tracer](chain_relief_light.md) measures the shadows and occlusion against ray casting.
- The source is
  [`Engraving.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/terrain/Engraving.kt).

Elevation data: Terrain Tiles, from Mapzen and AWS Open Data; the
[sources and their attribution](https://github.com/tilezen/joerd/blob/master/docs/attribution.md)
are listed by the Tilezen project.
