---
id: share-a-class
checks: []
see: [share-a-value, white-box]
---
# Share a small `data class` between boxes

When values belong together, give them a type. The reading box gets `ring.radius` with completion, in
place of parallel lists or a map of strings. A class declared in an ordinary box is not visible to other
boxes, so declare it in a **shared Kotlin declarations box**: every box in the document can then use it.

Shared box:
```kotlin
data class Ring(val radius: Double, val color: Vector4f)
```
Parent:
```kotlin
prop<List<Ring>>(rings) = [Ring(30.0, vec(1.0, 0.6, 0.3, 1.0)), Ring(55.0, vec(0.4, 0.8, 1.0, 1.0))]
```
Child:
```kotlin
markdown(rings.joinToString("\n") { "- radius ${it.radius}" })
```
Not:
```kotlin
// avoid
prop<List<Double>>(radii) = [30.0, 55.0]
prop<List<Vector4f>>(colors) = [vec(1.0, 0.6, 0.3, 1.0), vec(0.4, 0.8, 1.0, 1.0)]
```

**To make one:** select the box and choose **Make shared Kotlin declarations box**, or set its `box_kind`
property to `shared-kotlin`. Run it before the boxes that use it, and again after editing the class.

Keep it to the data. Leave the code that draws or steps it in the boxes, where people will change it.

**Exceptions.** One number doesn't need a class. A top-level `fun` or `val` in a shared box stays there:
put a function in an `object`, or make it a member.

**Docs:** [share a type between boxes](../../../public/docs/tour_connecting_boxes.md#share-a-type-between-boxes)
