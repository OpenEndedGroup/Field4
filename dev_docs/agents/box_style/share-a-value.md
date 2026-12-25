---
id: share-a-value
checks: []
see: [renderer-in-scope, plain-vars, shaders-in-properties]
---
# Share a value between boxes with `prop`

`prop<T>(name)` declares a typed property. Boxes connected beneath this one read it by its bare name,
with completion and a compile error if they are not connected. `getPropertyRaw` and
`setPropertyRaw` take a string and lose the type, so a misspelt name reads as missing.

Parent:
```kotlin
prop<Int>(petals) = 5
```
Child:
```kotlin
markdown("A flower with $petals petals")
```
Not:
```kotlin
// avoid
setPropertyRaw("petals", 5)
val petals = (getPropertyRaw("petals") as? Int) ?: 0
```

- **A default** goes in the declaration: `prop<Int>(runs, 0)`, then `runs += 1`. A property also
  outlives a rerun, which a plain `var` does not.
- **`propDown<Int>(petals) = 5`** reruns every box that read the value when it changes. Don't use it
  for a value that changes every frame.
- **Build an expensive object once** with `once.name { … }` after declaring `prop<T>(name)`.
- **Your own classes** go in a shared Kotlin declarations box, so every box sees the same type.

**Exceptions.** `fromContext<T>()` is for library code, which has no declared name to read.

**Docs:** [a parent publishes, a child reads](../../../public/docs/tour_connecting_boxes.md#a-parent-publishes-a-child-reads) ·
[share a type](../../../public/docs/tour_connecting_boxes.md#share-a-type-between-boxes) ·
[properties that rerun boxes](../../../public/docs/reactive_properties.md#a-change-reruns-the-boxes-that-read-it)
