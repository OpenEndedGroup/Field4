---
id: lay-out-code
checks: []
see: [white-box, shaders-in-properties]
---
# Break long code into sections, then format it

When a box has distinct stages, start each with a blank line and one comment that says something the code
does not: why, what units, what to try. Code that fits in a glance needs none.

```kotlin
val turns = 5
val growth = 2.5

// An Archimedean spiral: the radius grows evenly with angle, so the arms stay the same distance apart.
val spiral = 200 { i ->
    val a = i / 200.0 * turns * 2 * PI
    vec(growth * a * cos(a), growth * a * sin(a))
}

// Dots, not a line, so you can see the points spread out as the arm lengthens.
lines(fline {
    spiral.forEach { lineTo(it.x, it.y) }
    stroked = false
    pointed = true
    pointSize = 0.4
})
```
Not:
```kotlin
// avoid
// ---------- SETUP ----------
val turns = 5 // set turns to 5
// ---------- DRAWING ----------
```

**Format before you finish**, so your edit reads like the code around it:
- In the editor, **Format** in the command palette formats the open property, Kotlin or GLSL.
  **Format Kotlin** also drops unused imports.
- From the backdoor: `action --property fragment -- <uid> -format-property`.
- For transcripts, sidecars and docs pages: `./gradlew formatBoxCode --args="<files>"`.
