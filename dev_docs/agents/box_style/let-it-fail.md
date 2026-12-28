---
id: let-it-fail
checks: []
see: [white-box, renderer-in-scope]
---
# Let code fail

Field shows an exception in the editor, on the line that threw it, and a missing `prop` names the
property and where it looked. A guard adds noise around the idea and usually says less.

```kotlin
val radii = mapOf("small" to 20.0, "large" to 60.0)
val r = radii["large"]!!
markdown("radius $r")
```
Not:
```kotlin
// avoid
val r = radii["large"] ?: throw IllegalStateException("radius 'large' is missing")
val texture = try { load(path) } catch (e: Exception) { println("could not load: $e"); null }
```

The second is worse than noise: it hides the failure, and something later breaks for no visible reason.

**Exceptions.**
- A real default is not a guard: `names[id] ?: "untitled"`.
- Use `check(…)` where wrong input would give a wrong picture and no error.
- Code called from elsewhere, such as an AI tool handler, should say what was wrong and what is allowed.
