# Paper Surfaces: Strips That Unfold

A sheet of card, paper or thin plywood can bend in one direction at a time, but it cannot stretch.
The shapes it can make are the *developable* surfaces: cylinders, cones, and twisted ribbons swept
by straight lines. Each of them unrolls onto a flat sheet with every length kept, so you can cut it
from flat stock and bend it back into shape. Field builds these as strips stretched between two
rails: you draw two curves, Field joins them with straight rulings, and it lays the result out
flat as a cutting pattern, with the outline to cut and the rulings to score.

The idea of a geometry kernel restricted to what sheet material can make comes from Commonplace
Technologies' [paper surfaces kernel](https://commonplace-technologies.github.io/kernel/testbed/)
(Apache-2.0). Field's version is its own Kotlin code: [`PaperStrip`](reference/graphics.md#paperstrip-kt-paperstrip).

## A cone, rolled out

Start with a lampshade, a slice of a cone. `PaperStrip.coneRails` gives its two circular rails,
sampled at the same angles. `PaperStrip.between` joins them with rulings and `unfold()` lays the
strip flat. The box draws both: the shade in 3D, and its cutting pattern, an arc of a ring:

```diffstatic_runner {data-lang=kotlin screenshot="assets/paper_surfaces/cone.png" wait="1.5" capture="box" embed=true open-outputs="true" w="1000" alt="Above, a three-quarter cone frustum in pale grey-blue panels, open at the seam. Below, its flat pattern: a blue arc of a ring with red rulings radiating towards a common centre, and a caption reporting the same paper area in 3D and flat."}
import afield.geometry.paper.PaperStrip

// a lampshade: radius 60 at the bottom, 25 at the top, 50 tall, three quarters of the way round
val (bottom, top) = PaperStrip.coneRails(60.0, 25.0, 50.0, 1.5 * PI, 37)
val shade = PaperStrip.between(bottom, top)
val pattern = shade.unfold()

threeLines(shade.surfaceLines(), channel = "shade", height = 320)
lines(*pattern.patternLines().toTypedArray(), channel = "pattern", w = 520.0, h = 300.0, fitToSize = true)
markdown("area", "paper: %.1f in 3D, %.1f flat".format(shade.area(), pattern.area()))
```

The rulings meet at the cone's apex, and the pattern's two arcs are circles about that point, as
the cone's own geometry says they must be. The two areas agree because unfolding moves each flat
panel without changing it.

## Two rails, any shape

Between two arbitrary curves there are many ways to place the rulings, and they are not equally
good. Every choice gives flat triangular panels, so every choice unfolds; what differs is how the
paper has to bend. A good choice bends it smoothly, as a sheet of card would go by itself. A poor
one creases it along some rulings.

`PaperStrip.between` tries every way of walking along the two rails together and keeps the one
whose panels meet at the smallest angles, summed over the rulings and weighted by their lengths.
That is the strip's bending energy, and the search is the dynamic program of
[Rose, Sheffer, Wither, Cani and Thibert (2007)](https://doi.org/10.2312/SGP/SGP07/163-172).
`surfaceLines()` and `patternLines()` colour each panel by the sharpest fold beside it, blue for a
smooth bend and orange for a crease. In the pattern, red rulings fold one way and blue rulings the
other.

This box builds the rails as cubic FLines and puts their control points on sliders. Drag `twist`
and the two ends of the upper rail turn in opposite directions about the strip's length:

```diffstatic_runner {data-lang=kotlin screenshot="assets/paper_surfaces/twisted_strip.png" wait="1.5" capture="box" embed=true open-outputs="true" w="1000" alt="Three sliders, lift, twist and sway. Below them a twisted ribbon in 3D between a wavy lower rail and a raised, turned upper rail, in smooth grey-blue panels. Below that its flat pattern: a long curved band crossed by fans of red and blue rulings that meet at points on the rails, and a caption with the panel count, equal 3D and flat areas, and the bending energy."}
import afield.geometry.paper.PaperStrip

var lift = 40.0
var twist = 0.5
var sway = 40.0

fun redraw() {
    // the lower rail sways in the plane; the upper one rises by lift and its ends turn by ±twist
    val railA = fline {
        moveTo(vec(0, 0, 0))
        cubicTo(vec(70, sway, 0), vec(150, -sway, 0), vec(220, 0, 0))
    }
    val railB = fline {
        moveTo(vec(0, 60 * cos(twist), 60 * sin(twist)))
        cubicTo(
            vec(70, 60 + sway * 0.3, lift),
            vec(150, 60 - sway * 0.3, lift),
            vec(220, 60 * cos(twist), -60 * sin(twist)),
        )
    }

    val strip = PaperStrip.between(railA, railB, samples = 30)
    val pattern = strip.unfold()

    threeLines(strip.surfaceLines(), channel = "surface", height = 340)
    lines(*pattern.patternLines().toTypedArray(), channel = "pattern", w = 520.0, h = 260.0, fitToSize = true)
    markdown(
        "facts",
        "%d panels · paper %.0f in 3D, %.0f flat · bending %.3f"
            .format(strip.panels.size, strip.area(), pattern.area(), strip.bendingEnergy()),
    )
}

slider("lift", 0.0, 120.0, 1.0, lift, channel = "lift") {
    lift = it
    redraw()
}
slider("twist", -1.5, 1.5, 0.01, twist, channel = "twist") {
    twist = it
    redraw()
}
slider("sway", 0.0, 120.0, 1.0, sway, channel = "sway") {
    sway = it
    redraw()
}
redraw()
```

Wherever the rulings fan out from one rail point, the strip is turning like a cone about that
point. Push `twist` far enough and no smooth bend fits between the rails: orange panels appear,
and a card model of that strip would need a crease there.

## Cutting it out

`toSvg()` writes the pattern for a laser cutter or plotter: the outline in red to cut, the rulings
in blue to score, solid for one fold direction and dashed for the other. Lengths are in the
strip's own units, so build the rails in millimetres, or pass how many units make a millimetre:

```diffstatic {data-lang=kotlin}
:::static
pattern.writeSvg(File(System.getProperty("user.home"), "lampshade.svg"), unitsPerMm = 1.0)
```

Leave a glue tab along one end when you cut it: the pattern is the paper surface itself, with
nothing added.

## What it does not do yet

A strip has two rails and one row of panels. A model with several strips, such as a lamp of
petals, is several `PaperStrip`s, unfolded one by one, with their shared edges matched by hand.
Curved folds, where the crease itself is a curve, are not modelled.

## Where to go next

* [Kirigami: a Sheet That Opens Into a Shape](chain_kirigami_solid.md) for flat sheets cut so that
  they open into a shape, rather than bend into one.
* [Folding Hinged Cubes](hinged_cubes.md) for rigid panels turning about hinges.
* [Drawing with FLines](fline_examples.md) for building rails, and for `lines` and `threeLines`.
* Commonplace's [paper surfaces testbed](https://commonplace-technologies.github.io/kernel/testbed/),
  which inspired this page.
