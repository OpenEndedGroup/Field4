# Painting along a contour

Draw three rectangles. Now put the brush down *somewhere else*. Which way should it go?

The nearest edge gives us two good answers. Head straight for it, or turn through a right angle
and go alongside it. A little of the first and a lot of the second gets us this far.

```diffstatic_runner {data-lang=kotlin screenshot="assets/implicit_painting/trails.png" capture="native-window" native-wait-frames="115" max-width="1120" hidden=true embed=false timeout="240" name="implicit-trails" macro-file="../../dev_docs/agents/transcripts/implicit_trails.yaml" capture-box="implicit_trails_press" alt="Short, tapered strokes wind around three bars. Further away a single current wraps around all three."}
// The ink box draws the last 24 steps of each particle.
```

```diffstatic_runner {data-lang=kotlin video="assets/implicit_painting/current.mp4" capture="native-window" duration="6" wait="1" video-width="810" video-crf="27" hidden=true embed=true timeout="240" name="implicit-current" macro-file="../../dev_docs/agents/transcripts/implicit_trails.yaml" capture-box="implicit_trails_press" alt="The centre bar turns. As it approaches either neighbour the streams join, then part again."}
// Let the trails fill in before recording the moving contour.
```

Open [implicit_trails](agent_transcripts.md#implicit_trails) from **Starting places** on the
welcome screen. Launch **press**, **coastlines**, **currents**, then **ink**. You'll need
[Vulkan](afield_four_graphics.md). Leave **press** running while you work.

In **currents**, set **turn** to zero to hold the middle bar still. Set **across** to zero as
well. The strokes go round and round. Pick one a long way from the bars and follow it.
Now raise **across** to 0.5. See where the strokes bunch up? Take **across** below zero
and watch a gap open in exactly the same place. **Along** changes the speed of circulation.
Pass through zero slowly, on your way to running it backwards.

## Which edge?

**Coastlines** contains a [RectSL score](rectsl_examples.md#open-it).
Try changing the width of the middle bar from 0.55 to 1.5. Relaunch **coastlines**,
**currents** and **ink** in that order. The score gets compiled into a GLSL function,
`scene(p, t)`, giving a signed distance at any point on the wall. Negative inside,
positive outside. The zero contour is the edge.

There's a choice to make in the gap between two rectangles. Taking the smaller of the two
distances gives us a sharp change of direction halfway across. Try changing
`RectSLSdfOptions(0.95)` to `RectSLSdfOptions(0.0)` to see it. The 0.95 rounds off that
change and can join two nearby shapes. You can draw a neck between two rectangles without
ever putting a rectangle there.

Look for `velocity` in the **compute** property of **currents**. Two pairs of samples,
one either side of the point in x and in y, give us the gradient. Call its direction
`n`. The two terms in the return value are the whole trick.

```diffstatic {data-lang=glsl}
return -pc.across * tanh(2.0 * scene(p, t)) * n
       + pc.along * vec2(-n.y, n.x);
```

The sign of the distance takes care of which way to go on the inside. The `tanh` lets
the brush slow its approach as it gets close, without slowing its trip around the edge.
In a flat patch we let the length of `n` fall towards zero. There's very little there
to tell us which way to go.

This way of drawing a vector field comes from Ergun Akleman's
[Implicit Painting](https://arxiv.org/abs/2612.39632). We get to use the same field
three times, first to move a point, then to look up a colour, then to move a brush.

## What colour is a path?

Open [implicit_painting](agent_transcripts.md#implicit_painting) for the next two experiments.
This one also needs the native library used by [Watercolour and ink](watercolor.md).
In a source checkout build it with `./gradlew buildPaintNative`. Launch **press**,
**coastlines**, **currents**, **deposits** and **wash**, in order.

```diffstatic_runner {data-lang=kotlin screenshot="assets/implicit_painting/wash.png" capture="native-window" native-wait-frames="115" max-width="1120" hidden=true embed=true timeout="240" requires="paint" name="implicit-wash" macro-file="../../dev_docs/agents/transcripts/implicit_painting.yaml" capture-box="implicit_painting_press" alt="Bands of blue, rose and yellow sweep round the bars. Where they cross, the wash turns green, violet and almost black."}
// The wash reads the three channels drawn by deposits.
```

Launch **compare**. Here is the middle third of the picture three times, all at the same instant.

```diffstatic_runner {data-lang=kotlin screenshot="assets/implicit_painting/compare.png" capture="native-window" native-wait-frames="115" max-width="1120" hidden=true embed=true timeout="240" requires="paint" name="implicit-compare" macro-file="../../dev_docs/agents/transcripts/implicit_painting.yaml" run-box="implicit_painting_compare" execution="launch" capture-box="implicit_painting_press" alt="The same strokes three times. On the left the ends of the ribbons are distinct, in the middle colours mingle softly, on the right their overlap is much darker."}
// Compare toggles the split view in the running wash.
```

* **Left.** Each particle trails a ribbon of phthalo blue, cadmium yellow or quinacridone
  rose. **Deposits** adds up the amounts in three channels of a floating-point image.
  Look at the white paper between the strokes.
* **Middle.** Start at a pixel and walk ten steps each way along the current. At every
  step, ask for the direction again. Average the amounts you find, giving the nearest
  samples most weight. Work out the colour of each paint separately, then average those
  colours in proportion to the amounts.
* **Right.** Same walk, same amounts. This time add up the absorption and scattering of
  the paints first, then work out how much light comes back through the mixture from
  the paper. This is the Kubelka–Munk calculation, `paint_over` in the **fragment**
  property of **wash**. [Paint in a shader](watercolor.md#paint-in-a-shader) shows how to
  use it in your own. Look for a place where yellow crosses blue.

Launch **compare** again. Try **filter** at 1 and vary **reach**, the distance to look
in each direction in wall units. Turn **filter** down to bring the separate marks back.
**Mix** takes you from the middle calculation to the one on the right. **Paint** changes
how much goes down. **Black** turns the paper black; watercolours are nearly invisible there,
so in **deposits** change the three pigments to `Gouaches.turquoise`, `Gouaches.naplesYellow` and
`Gouaches.rose` and launch it again. The image is cleared and painted afresh every frame.

## Take a print

Wait for a turn you like and launch **printmaking**. You can leave the animation running.
The box takes one copy of the 128 × 64 grid of velocities that **wash** uses. It takes a
little longer for the impression to appear in the box's output: about 20 seconds when the machine
is quiet and several times that when it is busy. The box says which stroke it is on, and stops
with a message after five minutes.

```diffstatic_runner {data-lang=kotlin screenshot="assets/implicit_painting/paper.png" capture="box" open-outputs="true" padding="12" hidden=true embed=true timeout="300" requires="paint" name="implicit-paper" macro-file="../../dev_docs/agents/transcripts/implicit_painting.yaml" run-box="implicit_painting_printmaking" execution="launch" capture-box="implicit_painting_printmaking" wait-output="true" wait-output-channel="impression" alt="On cold-pressed paper, narrow sumi lines bend through broader, broken-edged strokes of wet colour."}
// Wait for the native brushes to finish the impression.
```

Here the strokes *do* have an order. We dampen a sheet of cold-pressed paper. A broad
brush goes first. Then a much narrower brush loaded with sumi ink works into the still
wet colour. The water has been moving the whole time.

Each call to `trace` builds an [FLine](fline_examples.md) by following the frozen current from
a new starting point. So we can move a stroke without changing the brush, or change the
brush without moving the stroke. Inside the second loop, try changing just the pressure
profile in this pair of lines.

```diffstatic {data-lang=kotlin}
nib.load(Watercolors.sumi * 8.0, fill = 0.86)
page.wash(trace(x, y, 128), nib, pressure = [0.12, 0.7, 0.18, 0.03], speed = 285.0)
```

Put the 0.7 at the other end of the stroke. Keep **turn** at zero between impressions
and the same paths will come back. For a different experiment, put `page.dry()` in
place of `page.waitSeconds(0.65)` just before the ink goes down. Give it time to dry.
How much of the drawing was the brush doing, and how much was the water?
