---
checks: [frames-name-shadow, math-name-shadow, qualified-math, list-literal, array-literal]
---
# Box style

Someone will open this box, change it and run it again. Show how it works, and make it easy to turn into
something else: small, but never a black box. Then run it and look at the output.
Each `[name]` opens a topic: the reason, an example and the exceptions.

**Open code**
- Put the workings in the box: values to play with at the top, named steps, no demo helper that hides
  the idea. [white-box]
- Let code fail. No `?: throw`, no guards: Field shows the error on its line. [let-it-fail]
- In longer code, start a section with a blank line and a one-line comment, then run **Format**.
  [lay-out-code]

**Values and boxes**
- Share a value with `prop<Int>(count) = 5`; boxes beneath read `count`. [share-a-value]
- When several values travel together, share a small `data class`. [share-a-class]
- The box is already the receiver: write `display(…)`, not `box.display(…)`. [implicit-box]
- Plain `var`s for state and controls; no atomics or locks. [plain-vars]

**Drawing and output**
- Draw with `fline { }` and `lines(…)`, not SVG strings. Points are `vec(x, y)`. [draw-with-flines]
- Plot values over time with `showSignals("name" to values)`. [show-signals]
- Captions, tables and code go in `markdown("""…""")`, not HTML. [text-output]

**Graphics**
- `renderer` and `window` are in scope beneath a renderer box; never look them up. [renderer-in-scope]
- GLSL lives in the box's shader properties, and `moduleHere()` builds from them.
  Give every push constant an end-of-line `//` comment. [shaders-in-properties]

**Animation**
- End the box with `loop { }`: it must be the last expression, and the box must be launched.
- Move by `AnimationClock.nowSeconds()`, not by counting frames.
- Don't name a helper `frame`, `delay`, `wait` or `end`; inside a loop those are Field's.

**Kotlin**
- Lists are `[1, 2, 3]`, or `16 { i -> … }` to build one; join them as `[a] + others`. For an array or a
  list you add to, declare the type: `val xs: DoubleArray = [0.5, 0.3]`, `val path: MutableList<Double> = [x]`.
- `sin`, `cos` and `PI` are in scope unqualified. Don't name a local after one you call.
