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

## A plate from real elevation

`Heightmap.terrarium(...)` downloads the public
[Terrain Tiles on AWS](https://registry.opendata.aws/terrain-tiles/) (Mapzen's "terrarium" PNGs,
elevation in metres) and caches them under `~/.afield/cache/terrarium/`, so after the first run it
works offline. Two zoom-8 tiles cover Corsica. `floored(-60.0)` makes the sea shallow so the land
gets the whole height range, and `engrave(...)` turns the heights into strokes:

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/plate.png" alt="An engraved map of Corsica in dark brown ink on cream paper: a heavy coastline, faint contour lines, dense short strokes running down the mountain slopes and darkest on the south-east faces, rings of broken lines following the coast out to sea, and the word Corsica in italic Hershey lettering at the top left" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" name="engraved-atlas-plate" embed=true}
import afield.geometry.terrain.*

// Corsica from the public Terrain Tiles: two zoom-8 tiles, the sea made shallow so the land gets the
// whole height range, cropped to the island and resampled to 180 samples across
val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(180)

val style = EngravingStyle(contourInterval = 0.12, crossHatchSlope = 1.2)
val plate = engrave(map, style)
val title = atlasLabel("Corsica", 4.0, 40.0, size = 14.0)

showPlaneGrid("${plate.summary()}" to paper(map) + plate.all() + title, columns = 1, cellWidth = 560)
```

The plate is made of five kinds of stroke, which `engrave` returns separately:

- the **coast**, the level set at the map's sea level, drawn heavy;
- **contours** every `contourInterval` of height, drawn faint;
- **hachures**, short strokes that start on a jittered grid and walk downhill along the gradient.
  How dark the ground is under the light sets whether a stroke starts at all, how long it runs and
  how heavy it is, so a half-tone forms from strokes that all follow the slope;
- **cross-hatches** across the fall line, only where the slope is steeper than `crossHatchSlope`;
- **ripples**, level sets of the distance from land, broken into dashes as they get further out.

Contours and ripples both come from the marching-squares contouring on
[Voronoi, Contours & Clusters](spatial_geometry_examples.md#contours-of-a-field)
(`generateIsoContours`). The ripples contour a distance field instead of the heights.

## Colouring the plate

`wash(map, style)` returns filled FLines to draw *under* the strokes: a paper sheet with flecks
of tooth, then the colour. Each style follows one way a plate was coloured by hand. **Limned**
colours only a band along the coast. **Full wash** floods the land in pale bands by height and the
sea in blue. **Heightened** uses opaque, saturated body colour. Every edge wobbles and every fill's
colour shifts a little, so it looks brushed rather than printed. `unevenness = 0.0` turns that off.

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/colour.png" alt="Three copies of the engraved Corsica side by side: limned, with blue and green only along the coast on cream paper; full wash, with pale green and ochre land on a pale blue-grey sea; heightened, with saturated greens and browns on a deep blue sea" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" name="engraved-atlas-colour" embed=true}
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(120)
val plate = engrave(map, EngravingStyle(contourInterval = 0.12, ripples = 5)).all()

// the same plate over three washes, each with the paper's tooth showing through
val styles = [WashStyle.LIMNED, WashStyle.FULL_WASH, WashStyle.HEIGHTENED]
showPlaneGrid(
    *styles.map { s -> s.name.lowercase().replace('_', ' ') to wash(map, s, unevenness = 1.0) + plate }.toTypedArray(),
    columns = 3,
    cellWidth = 300,
)
```

## The hatching up close

`showPlaneGrid(..., window = ...)` zooms in on the mountains in the middle of the island. On the
left, hachures over the contours: each stroke runs from a ridge down into its valley, and the
strokes branch where neighbouring slopes meet. On the right, the cross-hatching drawn in red so you
can find it. It appears only on the steepest faces.

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/closeup.png" alt="Two zoomed panels of the Corsican mountains on cream paper. Left: dark hachures running down from the ridges, branching into the valleys, over faint contour lines. Right: the same hachures with red cross-strokes laid across them on the steepest slopes" wait="3.0" capture="box" open-outputs="true" timeout="300" padding="14" name="engraved-atlas-closeup" embed=true}
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(180)
val plate = engrave(map, EngravingStyle(contourInterval = 0.12, crossHatchSlope = 1.2))

// the high ground in the middle of the island: hachures in ink, cross-hatching in red so it can be
// told apart; the light comes from the top left
val window = Rect(70.0, 150.0, 60.0, 60.0)
val red = vec(0.7, 0.15, 0.1, 1.0)

// only the strokes that start inside the window, so the drawing stays small
fun FLine.starts(r: Rect) = nodes.first().to.let { it.x in r.x..(r.x + r.w) && it.y in r.y..(r.y + r.h) }
val hachures = plate.hachures.filter { it.starts(window) }
showPlaneGrid(
    "${hachures.size} hachures down the fall line" to paper(map) + plate.contours + hachures,
    "${plate.crossHatches.count { it.starts(window) }} cross-hatches on the steepest slopes" to
        paper(map) +
            hachures +
            plate.crossHatches.filter { it.starts(window) }.map { it.copy().also { c -> c.color = red } },
    columns = 2,
    cellWidth = 420,
    window = window,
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

Every field of `EngravingStyle` is a number you can drive. This box redraws the plate as you move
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
    slider("hatch spacing", min = 1.5, max = 6.0, initialValue = style.hatchSpacing) {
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
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(150)
val plate = engrave(map, EngravingStyle(contourInterval = 0.12, ripples = 5)).all()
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
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(150)
val plate = engrave(map, EngravingStyle(contourInterval = 0.12, ripples = 5)).all()
val colours = wash(map, WashStyle.HEIGHTENED)

// 0 is the bare engraving, 1 the full colour with the engraving printed lighter over it
fun draw(colour: Double) {
    val picture = paper(map) + faded(colours, colour) + faded(plate, 1.0 - 0.45 * colour)
    lines(picture, channel = "plate", w = 360.0, h = 700.0, fitToSize = true)
}

slider("engraved ↔ coloured", min = 0.0, max = 1.0, initialValue = 0.5) { draw(it) }
draw(0.5)
```

## The same terrain in 3D

The heightmap is also a surface. The
[engraved terrain starting point](agent_transcripts.md#engraved_terrain_3d) draws it on the Vulkan
renderer. **terrain** builds a `Mesh` with one vertex per sample and two triangles per cell,
coloured by `terrainColour(map, x, y, style)`, which is the wash style shaded by the same
north-west light the hachures use. **draped plate** lifts the engraving onto the surface with
`drape(lines, map, zScale)` (a plate point (x, y) goes to (x, height × zScale, y)) and hands the
strokes to an [`FLineLayers`](afield_four_graphics.md#fline-layers), so every hachure lies on the
slope it shades. The terrain box's **colour** slider runs from bare paper to the full style.

```diffstatic_runner {data-lang=kotlin screenshot="assets/engraved_atlas/terrain3d.png" alt="Corsica in 3D seen from the south on the Vulkan renderer: a green and ochre relief of ridges and valleys rising out of a flat blue sea, dark hachure strokes lying on the slopes and faint ripple lines on the water around the coast" timeout="300" capture="native-window" native-wait-frames="120" trim-native=true max-width="1600" embed=true name="engraved-atlas-terrain3d" macro-file="../../dev_docs/agents/transcripts/engraved_terrain_3d.yaml" capture-box="eat_renderer"}
// dev_docs/agents/transcripts/engraved_terrain_3d.yaml: the starting point, as it opens
```

The mesh box is short, because a box beneath the renderer already has `renderer`, and its parent
publishes the camera:

```diffstatic {data-lang=kotlin}
/*
terrain: the heightmap as a triangle mesh under the shared camera, every vertex coloured by
terrainColour (the wash style, lit from the north-west). The "colour" slider runs from bare paper
to the full style. Needs "atlas layers" as its parent.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(180)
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
per stroke, fitted to an A4 sheet. Leave the wash out; a plotter cannot fill.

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

## Where to go next

- [Voronoi, Contours & Clusters](spatial_geometry_examples.md#contours-of-a-field) explains the
  marching-squares contouring that draws the coast, the contours and the ripples.
- [A pen that sees](a_pen_that_sees.md) hatches around a drawing with a learned pen, a different
  kind of hatching that follows strokes, not slopes.
- [A changing list of FLines](afield_four_graphics.md#fline-layers) is the GPU layer the draped
  plate is drawn with.
- [Merge Trees & Contour Trees](contour_trees.md) describes how the level sets of a height field
  split and merge as the level rises.
- The source is
  [`Engraving.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/terrain/Engraving.kt).

Elevation data: Terrain Tiles, from Mapzen and AWS Open Data; the
[sources and their attribution](https://github.com/tilezen/joerd/blob/master/docs/attribution.md)
are listed by the Tilezen project.
