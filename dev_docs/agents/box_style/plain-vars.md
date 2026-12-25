---
id: plain-vars
checks: [frames-name-shadow]
see: [share-a-value, show-signals]
---
# Hold state in plain `var`s

A slider sets a `var`; the loop reads it on its next pass. `AtomicReference`, `@Volatile` and locks
around control values add noise and change nothing you can see.

```kotlin
var reach = 60.0

controlGroup {
    slider("reach", min = 5.0, max = 90.0, initialValue = reach) { reach = it }
}

loop {
    val a = AnimationClock.nowSeconds()
    val hand = fline { moveTo(100, 100); lineTo(100 + reach * cos(a), 100 + reach * sin(a)) }
    lines(hand, w = 200.0, h = 200.0, framing = LinesFraming.fixed(0.0, 0.0, 200.0, 200.0))
}
```

Loops run one at a time on the Runloop thread. Control callbacks run on another thread, so a callback
should **assign** a value and leave the work to the loop. A pass that reads the old value is one frame
late, which is harmless.

**Exceptions.** Don't add to or clear a list in a callback while the loop iterates it: assign a new
list instead. Code that starts its own `Thread`, `go { }` or executor, or shares state with audio, needs
ordinary thread safety.

A `var` starts again on every rerun. To keep a value, declare it as a property: [share-a-value].

**Docs:** [the Runloop](../../../public/docs/animation_time_model.md#the-runloop) ·
[when a callback is slower than the drag](../../../public/docs/visualizers.md#when-a-callback-is-slower-than-the-drag)
