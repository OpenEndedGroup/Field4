---
id: draw-with-flines
checks: []
see: [show-signals, text-output]
---
# Draw with `FLine`s

An `FLine` is a path Field can display, transform, edit by hand, send to a 3D view or draw on the GPU.
An SVG string can only be displayed. `lines(…)` shows them in the box's output.

```kotlin
val petals = 6 { i ->
    val a = i * 2 * PI / 6
    fline {
        moveTo(100, 100)
        lineTo(100 + 70 * cos(a), 100 + 70 * sin(a))
        color = vec(1.0, 0.6, 0.3, 1.0)
        thickness = 2.0
    }
}
lines(petals)
```
Not:
```kotlin
// avoid
display("main", "<svg>" + points.joinToString("") { "<line …/>" } + "</svg>")
```

**Points are vectors.** `vec(x, y)` has `+`, `-`, `*`, `length()` and `normalized()`. Don't write a
`Point` class.

**In a loop, fix the frame.** `lines` fits the first drawing of a run and keeps that view, so later
movement can leave it. Pass `w`, `h` and `framing = LinesFraming.fixed(0.0, 0.0, w, h)` together; without
`w` and `h` the drawing still shifts.

**Exceptions.** SVG and HTML are right when the DOM is the point: CSS animation, an embed, an existing
SVG file. Plots of values use [show-signals].

**Docs:** [2D output](../../../public/docs/fline_examples.md#2d-output-lines) ·
[styling](../../../public/docs/fline_examples.md#styling-color-stroked-filled-pointed) ·
[3D output](../../../public/docs/fline_examples.md#3d-output-threelines)
