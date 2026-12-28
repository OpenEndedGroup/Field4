---
id: white-box
checks: []
see: [lay-out-code, share-a-value, let-it-fail]
---
# Write white boxes, not black boxes

A box is a starting point for someone else's idea. The best one shows where to put your hands: which
numbers to try, which line to replace, where to cut in with something new. The fewest lines is not the goal.

```kotlin
val petals = 7
val depth = 0.4 // 0 is a circle; past 1 the petals cross the middle

// The shape is this one line. Swap `cos` for anything that repeats every 2π.
val radius = { a: Double -> 80 * (1 + depth * cos(petals * a)) }

lines(fline {
    for (i in 0..720) {
        val a = i * PI / 360
        lineTo(radius(a) * cos(a), radius(a) * sin(a))
    }
})
```
Not:
```kotlin
// avoid
lines(FlowerDemo(7, 0.4).render())
```

- **Values to play with come first**, with names and a note on the interesting range.
- **Name the steps in between.** Someone can plot them, publish them with `prop` or replace them.
- **Keep the idea in the box.** If a box exists to show an algorithm, the algorithm is in it.
- **Split at useful joints.** Two boxes joined by a `prop` let someone swap either half.

**Exceptions.** Use the library for what the box is not about: file loading, meshing, a solver, a
plot. Hiding those is what makes the idea visible.
