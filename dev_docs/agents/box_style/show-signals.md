---
id: show-signals
checks: [svg-markup]
see: [draw-with-flines, plain-vars]
---
# Plot values with `showSignals`

`showSignals` makes a line plot with axes and a legend, and displays it. Don't build a plot out of
`FLine`s or repeat the Plotly set-up.

```kotlin
val t = 200 { it / 20.0 }
showSignals("sine" to t.map { sin(it) }, "decay" to t.map { exp(-it / 4) }, x = t, xTitle = "seconds")
```

For a running value, keep a list and show its tail:
```kotlin
val history = mutableListOf<Double>()

loop {
    history += sin(AnimationClock.nowSeconds())
    showSignals("level" to history.takeLast(300))
    delay(50)
}
```

Useful arguments: `marks` for labelled vertical lines, `regions` for shaded spans, `normalize = true`
for series on different scales, `channel` to choose the panel. It has already displayed the plot, so
don't pass the result to `display`.

Don't build a figure as SVG strings either, and don't splice `<text>` labels into another figure's
SVG: Plotly sets the titles, ticks and legend (`checkBoxIdioms` fails on it, `svg-markup`).

**Exceptions.** A path or shape is geometry, so use [draw-with-flines]. For bars, bands and points made
of `FLine`s, use `showChart`.

**Docs:** [plots and charts](../../../public/docs/visualizers.md#plots-and-charts) ·
[charts as FLines](../../../public/docs/chart.md)
