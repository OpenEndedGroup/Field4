---
id: renderer-in-scope
checks: [redundant-renderer]
see: [share-a-value, shaders-in-properties]
---
# `renderer` is already in scope

The renderer box publishes `renderer` and `window` as properties, so every box beneath it can use them
by name.

```kotlin
val module = moduleHere()
renderer += module
```
Not:
```kotlin
// avoid
val renderer: Renderer = fromContext()
```

**If `renderer` is unresolved, the graph is wrong, not the code.** Check that the box is connected
beneath the renderer box, and that the renderer box was launched and is still running. A lookup or a
sleep will not fix either.

**Exceptions.** Work started with `start(…)` or `launch { }` runs after the box's own code has finished.
Capture the renderer first with `val r = renderer`, and use `r` inside.

**Docs:** [a renderer, and a box beneath it](../../../public/docs/tour_gpu_graphics.md#a-renderer-and-a-box-beneath-it)
