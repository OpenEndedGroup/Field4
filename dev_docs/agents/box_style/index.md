# Box style

Box code is edited live and read by people learning Field. Write the shortest thing that works, put
the values someone will want to change at the top, then run it and look at the output.
Each `[name]` opens a topic: the reason, an example and the exceptions.

**Values and boxes**
- Share a value with `prop<Int>(count) = 5`; boxes beneath read `count`. [share-a-value]
- The box is already the receiver: write `display(…)`, not `box.display(…)`. [implicit-box]
- Plain `var`s for state and controls; no atomics or locks. [plain-vars]

**Drawing and output**
- Draw with `fline { }` and `lines(…)`, not SVG strings. Points are `vec(x, y)`. [draw-with-flines]
- Plot values over time with `showSignals("name" to values)`. [show-signals]
- Captions, tables and code go in `markdown("""…""")`, not HTML. [text-output]

**Graphics**
- `renderer` and `window` are in scope beneath a renderer box; never look them up. [renderer-in-scope]
- GLSL lives in the box's shader properties, and `moduleHere()` builds from them. [shaders-in-properties]

**Animation**
- End the box with `loop { }`: it must be the last expression, and the box must be launched.
- Move by `AnimationClock.nowSeconds()`, not by counting frames.
- Don't name a helper `frame`, `delay`, `wait` or `end`; inside a loop those are Field's.

**Kotlin**
- Lists are `[1, 2, 3]`, or `16 { i -> … }` to build one. For an array, declare the type:
  `val xs: DoubleArray = [0.5, 0.3]`.
- `sin`, `cos` and `PI` are in scope unqualified. Don't name a local after one you call.
