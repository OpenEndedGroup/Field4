---
id: implicit-box
checks: [box-context-lookup, box-alias]
see: [share-a-value]
---
# The box is already the receiver

Box code runs with its box as the implicit receiver, so the box's functions and properties need no
prefix. Looking the box up first adds a line and hides that.

```kotlin
display("main", "<h2>hello</h2>")
```
Not:
```kotlin
// avoid
val box = Box.context.get()!!
box.display("main", "<h2>hello</h2>")
```

When you need the box as a value, to pass it as an argument, write `thisBox`. `this` does not work in
box code.

**Exceptions.** `val owner = thisBox` is occasionally right, where a nested receiver has a member of
the same name and would win. The checker notes an alias but does not fail on it.
