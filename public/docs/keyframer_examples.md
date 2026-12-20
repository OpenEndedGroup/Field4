# Keyframes: capturing, persisting and replaying live state

You push sliders around for twenty minutes and arrive somewhere good. The keyframer lets you keep
that look: save it, recall it tomorrow, compare it with another one, and blend smoothly from one look
to the next. A look you saved can also be turned back into Kotlin source and pasted into a box.

## The words on this page

- A **scope** ([`KeyframeScope`](reference/graphics.md#keyframer-kt-keyframescope)) is the list of things you want a look to remember. You tell it which
  live values to watch, and it reads and writes them for you.
- A **target** is one of those things: a uniform on a shader `Structure`, a Kotlin local, a slider,
  a camera.
- A **key** ([`Key`](reference/graphics.md#keyframer-kt--keyframescope--key)) is one saved look: a snapshot of every target in the scope, by name.
  `scope.capture()` makes one. Calling the key, `key()`, writes every value back.
- A **slot** is one named value inside a key, such as `glow@radius`. Some APIs call a slot a
  **lane**, for example a class that adds several slots at once.
- To **interpolate** is to make a key part of the way between two others: `scope.interpolate(a, b, t)`
  with `t` from 0 to 1. Numbers and vectors ease smoothly.
- Code cannot ease that way, so a slot that holds code **steps**: it keeps the first key's code until
  `t` reaches 1, then switches to the second.
- A **code blend** is the exception. When two pieces of code differ only in their numbers, the
  keyframer can blend those numbers and build the code in between. It is off until you turn it on.

[Values over time](interpolants_examples.md#keyframes-morphing-a-whole-parameter-state-including-code)
has a worked example of blending a whole look. The [keyframer reference](reference/graphics.md#keyframer-kt)
lists every declaration with its KDoc.

## What a scope watches

Start by telling a scope what to remember, capturing a key, and writing it back. The simplest
target is a uniform on a `Structure`. Give each target a name. Everything after the last `@` in the
name is the property on the structure. The part before it keeps two passes apart, so a glow pass
and a blur pass can both have a `radius`.

The example below captures three values, edits two of them and writes them back. It then restores
the original key. Read the four panels in order: the captured key, the edit, the live values, and
the check that the restore put everything back.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/capture_apply.png" wait="2.0" capture="box" open-outputs="true" w="900" h="620" padding="16"}
:::static
// Two independent uniform structures, as a glow pass and a blur pass would each have.
val glow = Structure()
val blur = Structure()
glow.bind("radius") { 4.0f }
glow.bind("intensity") { 0.35f }
blur.bind("radius") { 12.0f }

val scope = KeyframeScope()
// The part after the last '@' is the property driven on the structure. Both passes have a
// `radius`; the qualifier is what keeps them apart in the key.
scope.target("glow@radius", glow)
scope.target("glow@intensity", glow)
scope.target("blur@radius", blur)

// The snapshot. Reading only — nothing is written anywhere.
val captured = scope.capture()

// Now fiddle, the way you would with the sketch running, and make it so.
val edited = captured.copy().update {
    this["glow@radius"] = 9.0f
    this["glow@intensity"] = 0.80f
}
edited()

// Read the live structures back to prove the write actually landed — and that it landed on the
// bare property name, not on the qualified key name.
fun live(s: Structure, p: String) = s.bindings[p]?.invoke()?.toString() ?: "{dim:unbound}"
// Read now, while the edit is still applied — the next line puts the old values back.
val liveRows = [
    "glow.radius" to live(glow, "radius"),
    "glow.intensity" to live(glow, "intensity"),
    "blur.radius" to live(blur, "radius"),
    "glow.*glow@radius*" to live(glow, "glow@radius"),
].joinToString("\n") { (k, v) -> "| $k | $v |" }

// Put the original back, and diff to show the scope is exactly where it started.
captured()
val restored = scope.capture()

:::fold render the four panels
markdown(
    "keys",
    """
    #### 1 — capture()
    ${captured.h}

    #### 2 — edited, then applied
    ${captured.diffHtml(edited, "captured", "edited")}

    #### 3 — the live structures, read back

    | binding | value |
    |---------|-------|
    $liveRows

    #### 4 — captured() again, then re-captured
    ~~~
${captured.diffText(restored, "captured", "restored")}
    ~~~
""",
    width = 820,
)
:::endfold
```

![Four stacked panels: the captured key of three values, a diff showing glow@radius and glow@intensity changed, a read-back of the live structures showing radius 9.0 and intensity 0.8 on the unqualified property names with glow@radius itself unbound, and the text "No key differences." after restoring](assets/keyframer_examples/capture_apply.png)

Panel 3 is the one to read carefully. The edited key wrote `9.0` to `glow`'s **`radius`**, not to
anything called `glow@radius`. That name is unbound on the structure, and applying the key does not
create it, because the write goes through the target's bind function, which was built with the
`@`-stripped property name. The qualifier exists purely so one key can address two structures that
use the same uniform name.

In panel 4, re-applying the original snapshot and re-capturing gives
`No key differences.` A `Key` is a complete description of what the scope watches.

Objects that are not shader `Structure`s can join the same system through an explicit getter and
setter. The low-level form remains `target(name, get, set)`, but ordinary locals should use the typed
forms: `floatTarget`, `doubleTarget`, `booleanTarget`, `intTarget`, `vector2Target`,
`vector3Target`, `vector4Target`, or `stringTarget`. Their setters validate the loaded value at the
scope boundary, and the vector forms copy mutable vectors in both directions. A saved key never ends
up aliasing a live local.

Boolean and integer locals become float lanes, which is what gives them meaningful interpolation:
a Boolean crosses at `0.5`, while an integer rounds and optionally clamps on apply. That suits
controls such as an instance count, which changes CPU-authored geometry but should still travel
smoothly between two looks.

```diffstatic {data-lang=kotlin}
var opacity = 0.25f
var layers = 3

val scope = KeyframeScope().apply {
    floatTarget("outlines.opacity", { opacity }) { opacity = it }
    intTarget("outlines.layers", { layers }, 0..64) { layers = it }
}
```

### One value shared by a local, a control and a key

A normal `controlGroup` control caches its own visible value, while a keyframe normally drives a
Kotlin local. Registering those independently creates two authorities: recalling a key moves the
picture but leaves the slider behind, and rerunning the box can then restore that stale slider over
the recalled value.

Declaring the local as a delegate of the scope makes the local authoritative and the UI its
writable mirror. The local's name is the key name and the control's label. A hand moving the
control writes the local. A key applying a value writes the same local and moves both the desktop
control and the [phone controller](mobile_controllers.md#the-controller-tabs). `onChange` hears both, and assigning the local in code moves
the control without calling it. The programmatic UI update refreshes the box's live rerun cache but
does not emit one document operation per animation frame, and when the box runs again each local
holds the value the control last held from its declaration onward, without calling `onChange`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/shared_value_before.png" capture="box" open-outputs="true" wait="1.0" wait-output="true" wait-output-kind="display" w="760" timeout="120" embed=true name="keyframer-shared-value-before" alt="a control group titled projected light: a GAIN slider at 0.35 near the left end, and an unticked PROJECTED ONLY checkbox"}
val keys = KeyframeScope()
var gain by keys.slider(0.35f, 0.0..4.0)
var projectedOnly by keys.checkbox(false, label = "projected only")
keys.onChange { name -> println("$name moved: gain $gain, projected only $projectedOnly") }

controlGroup("projected light") { keys.controls() }
```

Recalling a saved key moves both controls. This box saves a key at a brighter look, puts the locals
back to their defaults, and applies the key:

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/shared_value_after.png" capture="box" open-outputs="true" wait="1.0" wait-output="true" wait-output-kind="display" w="760" timeout="120" embed=true name="keyframer-shared-value-after" alt="the same projected light control group after the key is applied: the GAIN slider at 2.50, well past the middle, and PROJECTED ONLY ticked"}
val keys = KeyframeScope()
var gain by keys.slider(0.35f, 0.0..4.0)
var projectedOnly by keys.checkbox(false, label = "projected only")
keys.onChange { name -> println("$name moved: gain $gain, projected only $projectedOnly") }

controlGroup("projected light") { keys.controls() }

:::fold save a key at a brighter look, then go back to the defaults
gain = 2.5f
projectedOnly = true
val saved = keys.capture()
gain = 0.35f
projectedOnly = false

:::endfold
// Recall the saved key: the slider, the checkbox and both locals follow it.
saved.applyKey()
```

Applying the key calls `onChange` once per lane, so the box prints `gain moved: gain 2.5, projected
only false` and then `projectedOnly moved: gain 2.5, projected only true`. Assigning the locals in
the fold moved the controls without printing anything.

`keys.slider(0.4, ...)` with a `Double` gives a `Double` local; there are also `keys.vec2`,
`keys.color` and `keys.text`. Each is built by an explicit helper — `keyframeSlider`,
`keyframeFloatSlider`, `keyframeCheckbox`, `keyframeVec2Control`, `keyframeColorPicker`,
`keyframeText` — that takes a key name, a label and a `get`/`set` pair, for a value that lives in an
object rather than a local. Numeric helpers and delegated sliders accept `unit`, for example
`keys.slider(1.25, 0.0..10.0, unit = "s")`. The unit appears beside the value;
key capture and recall keep the numeric value in that unit.
The underlying grouped controls also hand back a `ControlValueHandle<T>`;
`handle.set(value)` is the UI-only half of that, for a custom integration that needs it. It never
invokes the control callback, so it cannot start a feedback loop.

### A custom class contributes lanes instead of inventing a file format

A score, instrument or simulation can implement `KeyframeContributor`. Its job is only to register
stable names and live getters/setters. `include` adds those lanes to an existing scope, alongside
shader structures, locals and controls; the ordinary `Key` JSON remains the sole persistence format.

```diffstatic {data-lang=kotlin}
class Look : KeyframeContributor {
    var opacity = 1f
    var position = vec(0, 0, 0)

    override fun registerKeyframes(scope: KeyframeScope, prefix: String) = with(scope) {
        floatTarget("$prefix.opacity", { opacity }) { opacity = it }
        vector3Target("$prefix.position", { position }) { position = it }
    }
}

val keys = KeyframeScope(schemaVersion = 2).include(Look(), prefix = "foreground")
```

Composition-specific choices stay in the contributor: what a lane means, when its setter is queued,
whether a zero retires a resource, and how the names are versioned. Field only supplies composition,
typed boundaries, interpolation and persistence.

A scope can also drive a running shader's uniforms. `scope.target("tint", module.look)` targets
the uniform block of a graphics module directly, because that block is a `Structure` too. To name
one member of a module's block, use `target(module, "key@block.member")`; there are forms for
compute and mesh modules as well. [The same thing, driving a live GPU uniform](#the-same-thing-driving-a-live-gpu-uniform)
shows a key writing a shader's uniform.

??? aside "[`capture()`](reference/graphics.md#keyframer-kt--keyframescope--capture) reads and writes back either kind of property"

    A `Structure` can hold a property two ways: `structure.bind("radius") { 4f }` installs a
    binding, and `structure["radius"] = 4f` stores a value (and removes any binding). `capture()`
    reads binding-first-then-value (`keyframer.kt:572#private fun readProperty(structure: Structure?, property: String): Any? {`), the same precedence `Structure.get`
    (`Structure.kt:188#operator fun <T> get(property: String) =`) and the buffer writer (`Structure.kt:360`) use. Either kind snapshots,
    including a child `Structure`, whose bindings live in the *root's* map under a dotted path.

    Applying a key writes each property back the kind it was: a value as a value, a binding as a
    binding.

## The same thing, driving a live GPU uniform

A key can drive a running shader the same way. Below, a native Vulkan window draws a fan of
**white** triangles. The shader multiplies them by a `vec4 tint` uniform. A key blended halfway
between a cool look and a warm one is the only thing that writes that uniform, so the colour you see
comes from the key.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/gpu_tint.png" wait="0.25" timeout="20" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true name="keyframer-gpu-tint" source-box="assets/canonical_graphics/keyframer-look" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var m = Mesh()
var module = moduleHere()

module += "mainMesh" to m
renderer += module

/*
Fully qualified, and it has to be: a uniform block makes moduleHere() generate a Kotlin class of the
same (capitalised) name straight into this box's preamble, and a declaration in the box beats
any import. The block here is `look`, so the trap would bite anything called `Look`.
*/
val camera = afield.graphics.vulkan.util.Camera()
camera.at = vec(0, 0, 7)
camera.target = vec(0, 0, 0)

module.look.p = camera.p()
module.look.m = camera.m()

// A fan of WHITE triangles. Every colour in the picture comes from the tint, and nothing else.
val N = 48
m.set(3 * N, 1 * N) {
    N {
        val a0 = it / N.toDouble() * Math.PI * 2.0
        val a1 = (it + 0.62) / N.toDouble() * Math.PI * 2.0
        pos.add(
            0.0,
            0.0,
            0.0,
            2.4 * cos(a0),
            2.4 * sin(a0),
            0.0,
            2.4 * cos(a1),
            2.4 * sin(a1),
            0.0,
        )
        3 { col.add(1, 1, 1, 1) }
        tri.add(0 + 3 * it, 1 + 3 * it, 2 + 3 * it)
    }
}

/*
---- the keyframe part -------------------------------------------------------------------
`module.look` resolves to the block's live uniform Structure (Module.kt:217), so the ordinary
Structure target drives it. This is the overload to use for a module uniform.
*/
val scope = KeyframeScope()
scope.target("tint", module.look)

val cool = scope.Key("tint" to vec(0.20, 0.65, 1.00, 1.0))
val warm = scope.Key("tint" to vec(1.00, 0.50, 0.12, 1.0))

/*
A quarter of the way from cool to warm — NOT the midpoint. These two are nearly
complementary, so t = 0.5 blends to (0.60, 0.575, 0.56): a grey indistinguishable from an
untinted fan, which would make the picture prove nothing. t = 0.25 is (0.40, 0.6125, 0.78).
*/
scope.interpolate(cool, warm, 0.25)()
```

![A radial fan of forty-eight wedges on black, every wedge the same light blue, rendered in a native Vulkan window](assets/keyframer_examples/gpu_tint.png)

The fan is blue. The mesh colours are all `(1, 1, 1, 1)`; a fan that
is *any* colour other than white can only have got it from the uniform, and an unwritten uniform
would have left it black.

??? aside "Checking the capture pixel by pixel"
    The capture contains precisely two colours: black background, and `rgb(170, 205, 229)` across all
    497,142 fan pixels. The keyframed value is the linear `(0.40, 0.6125, 0.78)`, and sRGB-encoding that
    gives `(170, 205, 229)`, to the byte, on all three channels. So the pixels on screen are the
    interpolated keyframe and nothing else: not the `cool` endpoint, not the `warm` one, not white.
    This is the one path no unit test can take: `Key.invoke()` writing through `Structure.bind`
    into a uniform that a live Vulkan pipeline then reads.

### The interpolation, rendered at four values of `t`

A single still shows the uniform moving, but not the *interpolation*. Below is the same scene at four
values of `t`, with **two** things keyframed at once: the `vec4 tint`, and the camera as a
`CameraPose`, sclerped, which is the subject of the next section.

Each frame is a separate native Vulkan window capture. `t` is the only difference between the four
runs, and everything that moves is a uniform a keyframe wrote.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/strip_t00.png" wait="0.25" timeout="25" capture="native-window" native-wait-frames="4" graphics-context=true name="keyframer-strip-t00" source-box="assets/canonical_graphics/keyframer-look" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var m = Mesh()
var module = moduleHere()
module += "mainMesh" to m
renderer += module

val camera = afield.graphics.vulkan.util.Camera()

// The same white fan as above — every colour on screen still comes from the tint alone.
val N = 48
m.set(3 * N, 1 * N) {
    N {
        val a0 = it / N.toDouble() * Math.PI * 2.0
        val a1 = (it + 0.62) / N.toDouble() * Math.PI * 2.0
        pos.add(
            0.0,
            0.0,
            0.0,
            2.4 * cos(a0),
            2.4 * sin(a0),
            0.0,
            2.4 * cos(a1),
            2.4 * sin(a1),
            0.0,
        )
        3 { col.add(1, 1, 1, 1) }
        tri.add(0 + 3 * it, 1 + 3 * it, 2 + 3 * it)
    }
}

val scope = KeyframeScope()
scope.camera(camera) // a CameraPose target — sclerped, not lerped
scope.target("tint", module.look) // the uniform block's live Structure

/*
Two endpoints. The camera swings about 60 degrees around the fan and lifts, while the tint goes cool to
warm. Poses are read off the camera rather than constructed, so this is exactly what capture()
would have stored. Tint is a literal here rather than a captured value, since there is nothing
to capture from yet — the uniform is untouched until the first key lands on it.
*/
camera.at = vec(0, 0, 3.5)
camera.target = vec(0, 0, 0)
val poseCool = camera.pose()
camera.at = vec(-3.03, 1.0, 1.75)
camera.target = vec(0, 0, 0)
val poseWarm = camera.pose()

val cool = scope.Key("camera" to poseCool, "tint" to vec(0.20, 0.65, 1.00, 1.0))
val warm = scope.Key("camera" to poseWarm, "tint" to vec(1.00, 0.50, 0.12, 1.0))

val t = 0.0
scope.interpolate(cool, warm, t)()

// Applying the key moved the Camera object; the projection uniforms are read off it afterwards.
module.look.p = camera.p()
module.look.m = camera.m()
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/strip_t33.png" wait="0.25" timeout="25" capture="native-window" native-wait-frames="4" graphics-context=true hidden=true name="keyframer-strip-t33" source-box="assets/canonical_graphics/keyframer-look" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var m = Mesh()
var module = moduleHere()
module += "mainMesh" to m
renderer += module
val camera = afield.graphics.vulkan.util.Camera()
val N = 48
m.set(3 * N, 1 * N) {
    N {
        val a0 = it / N.toDouble() * Math.PI * 2.0
        val a1 = (it + 0.62) / N.toDouble() * Math.PI * 2.0
        pos.add(
            0.0,
            0.0,
            0.0,
            2.4 * cos(a0),
            2.4 * sin(a0),
            0.0,
            2.4 * cos(a1),
            2.4 * sin(a1),
            0.0,
        )
        3 { col.add(1, 1, 1, 1) }
        tri.add(0 + 3 * it, 1 + 3 * it, 2 + 3 * it)
    }
}
val scope = KeyframeScope()
scope.camera(camera)
scope.target("tint", module.look)
camera.at = vec(0, 0, 3.5)
camera.target = vec(0, 0, 0)
val poseCool = camera.pose()
camera.at = vec(-3.03, 1.0, 1.75)
camera.target = vec(0, 0, 0)
val poseWarm = camera.pose()
val cool = scope.Key("camera" to poseCool, "tint" to vec(0.20, 0.65, 1.00, 1.0))
val warm = scope.Key("camera" to poseWarm, "tint" to vec(1.00, 0.50, 0.12, 1.0))
scope.interpolate(cool, warm, 0.333)()
module.look.p = camera.p()
module.look.m = camera.m()
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/strip_t66.png" wait="0.25" timeout="25" capture="native-window" native-wait-frames="4" graphics-context=true hidden=true name="keyframer-strip-t66" source-box="assets/canonical_graphics/keyframer-look" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var m = Mesh()
var module = moduleHere()
module += "mainMesh" to m
renderer += module
val camera = afield.graphics.vulkan.util.Camera()
val N = 48
m.set(3 * N, 1 * N) {
    N {
        val a0 = it / N.toDouble() * Math.PI * 2.0
        val a1 = (it + 0.62) / N.toDouble() * Math.PI * 2.0
        pos.add(
            0.0,
            0.0,
            0.0,
            2.4 * cos(a0),
            2.4 * sin(a0),
            0.0,
            2.4 * cos(a1),
            2.4 * sin(a1),
            0.0,
        )
        3 { col.add(1, 1, 1, 1) }
        tri.add(0 + 3 * it, 1 + 3 * it, 2 + 3 * it)
    }
}
val scope = KeyframeScope()
scope.camera(camera)
scope.target("tint", module.look)
camera.at = vec(0, 0, 3.5)
camera.target = vec(0, 0, 0)
val poseCool = camera.pose()
camera.at = vec(-3.03, 1.0, 1.75)
camera.target = vec(0, 0, 0)
val poseWarm = camera.pose()
val cool = scope.Key("camera" to poseCool, "tint" to vec(0.20, 0.65, 1.00, 1.0))
val warm = scope.Key("camera" to poseWarm, "tint" to vec(1.00, 0.50, 0.12, 1.0))
scope.interpolate(cool, warm, 0.666)()
module.look.p = camera.p()
module.look.m = camera.m()
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/strip_t10.png" wait="0.25" timeout="25" capture="native-window" native-wait-frames="4" graphics-context=true hidden=true name="keyframer-strip-t10" source-box="assets/canonical_graphics/keyframer-look" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var m = Mesh()
var module = moduleHere()
module += "mainMesh" to m
renderer += module
val camera = afield.graphics.vulkan.util.Camera()
val N = 48
m.set(3 * N, 1 * N) {
    N {
        val a0 = it / N.toDouble() * Math.PI * 2.0
        val a1 = (it + 0.62) / N.toDouble() * Math.PI * 2.0
        pos.add(
            0.0,
            0.0,
            0.0,
            2.4 * cos(a0),
            2.4 * sin(a0),
            0.0,
            2.4 * cos(a1),
            2.4 * sin(a1),
            0.0,
        )
        3 { col.add(1, 1, 1, 1) }
        tri.add(0 + 3 * it, 1 + 3 * it, 2 + 3 * it)
    }
}
val scope = KeyframeScope()
scope.camera(camera)
scope.target("tint", module.look)
camera.at = vec(0, 0, 3.5)
camera.target = vec(0, 0, 0)
val poseCool = camera.pose()
camera.at = vec(-3.03, 1.0, 1.75)
camera.target = vec(0, 0, 0)
val poseWarm = camera.pose()
val cool = scope.Key("camera" to poseCool, "tint" to vec(0.20, 0.65, 1.00, 1.0))
val warm = scope.Key("camera" to poseWarm, "tint" to vec(1.00, 0.50, 0.12, 1.0))
scope.interpolate(cool, warm, 1.0)()
module.look.p = camera.p()
module.look.m = camera.m()
```

`t = 0` — the cool endpoint, the fan face-on:

![The fan seen face-on, filling the native Vulkan window, every wedge tinted cool blue](assets/keyframer_examples/strip_t00.png)

`t = 0.333` — the camera has begun to swing and lift, and the tint has warmed:

![The same fan a third of the way through the move, foreshortened into an ellipse and tinted pale blue-grey](assets/keyframer_examples/strip_t33.png)

`t = 0.666` — further round, and warmer again:

![Two thirds through, the fan foreshortened further and tinted warm sand](assets/keyframer_examples/strip_t66.png)

`t = 1` — the warm endpoint, the fan nearly edge-on:

![The end pose, the fan compressed into a narrow ellipse and tinted warm orange](assets/keyframer_examples/strip_t10.png)

## A camera move is a screw motion, not a straight line

You can save camera positions as keys and blend between them. The camera keeps looking at the
subject and keeps its distance, with no look-at code. `KeyframeScope.camera` adds a `Camera` as a
target. It stores a `CameraPose`: the camera's position and rotation as one dual quaternion, plus
the focus distance. The picture below shows why that matters.

Interpolating a dual quaternion is a *screw motion* (`CameraPose.sclerp`, `CameraPose.kt:45#fun sclerp(other: CameraPose, t: Float): CameraPose =`, over
`DualQuaternionf.sclerp`, `DualQuaternionf.kt:158#fun sclerp(other: DualQuaternionf, t: Float, dest:`): a rotation and a translation about one axis,
performed together. Interpolating a position is a straight line. Between two cameras that both look
at the same subject, those are very different moves:

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/camera_screw.png" wait="2.5" capture="box" open-outputs="true" w="1000" h="520" padding="16"}
:::static
val scope = KeyframeScope()
// Two cameras, both two units up, both looking at the origin, a quarter turn apart.
val a = scope.Key("camera" to CameraPose.lookAt(Vector3f(8f, 2f, 0f), Vector3f(0f, 0f, 0f)))
val b = scope.Key("camera" to CameraPose.lookAt(Vector3f(0f, 2f, 8f), Vector3f(0f, 0f, 0f)))
val pa = (a["camera"] as CameraPose).position
val pb = (b["camera"] as CameraPose).position

val n = 60
fun sclerpAt(t: Double) = (scope.interpolate(a, b, t)["camera"] as CameraPose)
fun lerpAt(t: Double) = Vector3f(pa).lerp(pb, t.toFloat())

// ---- panel 1: plan view, looking down the y axis. World units scaled up to figure units.
val S = 40.0
val screw = fline {
    for (i in 0..n) {
        val p = sclerpAt(i.toDouble() / n).position
        if (i == 0) moveTo(p.x * S, p.z * S) else lineTo(p.x * S, p.z * S)
    }
    color = vec(0.36, 0.84, 1.0, 1.0)
    thickness = 3.0
}
val chord = fline {
    moveTo(pa.x * S, pa.z * S)
    lineTo(pb.x * S, pb.z * S)
    color = vec(1.0, 0.62, 0.26, 1.0)
    thickness = 3.0
}
// Sight lines from the sclerp path to the subject: every one is the same length.
val sight = fline {
    for (i in 0..10) {
        val p = sclerpAt(i / 10.0).position
        moveTo(p.x * S, p.z * S)
        lineTo(0.0, 0.0)
    }
    color = vec(0.36, 0.84, 1.0, 0.22)
    thickness = 1.0
}
// …and from the lerped positions, which are visibly shorter in the middle.
val sightLerp = fline {
    for (i in 0..10) {
        val p = lerpAt(i / 10.0)
        moveTo(p.x * S, p.z * S)
        lineTo(0.0, 0.0)
    }
    color = vec(1.0, 0.62, 0.26, 0.22)
    thickness = 1.0
}
val subject = fline {
    val r = 14.0
    for (i in 0..48) {
        val ang = i / 48.0 * Math.PI * 2.0
        if (i == 0) moveTo(r * cos(ang), r * sin(ang))
        else lineTo(r * cos(ang), r * sin(ang))
    }
    color = vec(0.95, 0.95, 0.95, 0.9)
    thickness = 2.0
}

// ---- panel 2: distance from the camera to the subject, against t.
fun plotY(d: Double) = 330.0 - (d - 5.5) * 120.0
val dScrew = fline {
    for (i in 0..n) {
        val t = i.toDouble() / n
        if (i == 0) moveTo(0.0, plotY(sclerpAt(t).position.length().toDouble()))
        else lineTo(t * 400.0, plotY(sclerpAt(t).position.length().toDouble()))
    }
    color = vec(0.36, 0.84, 1.0, 1.0)
    thickness = 3.0
}
val dChord = fline {
    for (i in 0..n) {
        val t = i.toDouble() / n
        if (i == 0) moveTo(0.0, plotY(lerpAt(t).length().toDouble()))
        else lineTo(t * 400.0, plotY(lerpAt(t).length().toDouble()))
    }
    color = vec(1.0, 0.62, 0.26, 1.0)
    thickness = 3.0
}

// Every number in the captions is measured here, not asserted from memory.
val rMin = (0..n).minOf { sclerpAt(it.toDouble() / n).position.length() }
val rMax = (0..n).maxOf { sclerpAt(it.toDouble() / n).position.length() }
val worstAim = (0..n).maxOf { sclerpAt(it.toDouble() / n).target.length() }
val lerpMid = lerpAt(0.5).length()
val closer = (1.0 - lerpMid / rMax) * 100.0

showPlaneGrid(
    ("plan view, looking down y\n" +
        "blue: sclerp, a quarter circle. orange: the straight line between the same two positions") to
        [sight, sightLerp, subject, chord, screw],
    ("distance to the subject, over the move\n" +
        "sclerp holds %.4f..%.4f; the straight line dips to %.4f — %.1f%% nearer"
            .format(
                rMin,
                rMax,
                lerpMid,
                closer,
            )) to [dScrew, dChord],
    columns = 2,
    cellWidth = 440,
    cellHeight = 380,
)
:::fold render the aiming-error note
markdown(
    "aim",
    """
    worst-case aiming error along the sclerp path: **%.6f** world units —
    {muted:the subject never leaves the centre of frame.}
""".format(worstAim),
)
:::endfold
```

![Two panels. Left, a plan view: a blue quarter-circle arc from one camera position to the other with faint equal-length sight lines to a circle at the origin, and an orange straight chord cutting across it whose sight lines are visibly shorter in the middle. Right, distance against time: a flat blue line at 8.2462 and an orange curve dipping to 6.0 at the midpoint](assets/keyframer_examples/camera_screw.png)

The blue path is a circle, and not approximately: the distance from the camera to the subject is
constant at **8.2462** for the entire move, and the height stays at exactly 2.0. Between two poses
like that the screw degenerates to a pure rotation about the vertical axis through the subject. The
orange path is what you get by lerping the two positions. It cuts the corner, and at the midpoint the
camera is **6.0000** away instead of 8.2462, **27.2% nearer**. On screen that reads as the subject lunging
toward the viewer and retreating again, which is not a move anyone asked for.

The right panel is the same fact plotted, with the aiming error printed underneath it: over the
whole move, the furthest the sclerp path's aim ever strays from the origin is **0.000003 world
units**, three millionths, which is `Float` rounding rather than a wobble. The subject stays framed
for free, with no look-at constraint anywhere in the loop.

??? aside "Agents: what the test checks"
    All of this is asserted in `aCameraPoseSclerpsItsTransformAndLerpsItsFocusDistance`: the constant
    distance, the constant height and the aim are each checked at eleven sample points across the
    move, and the midpoint figures (8/√2 on each axis for the sclerp, 6.0000 and 27.24% for the
    straight line) once each, where they are defined.

??? aside "The camera target itself needs a renderer"

    `KeyframeScope.camera(camera)` takes a live `Camera`, and `Camera`'s constructor is
    `Camera(val renderer: Renderer = fromContext())` (`Camera.kt:16#class Camera(val renderer: Renderer = fromContext()) {`), which resolves a renderer from
    the box context. So the *registration* is one of the twelve declarations no unit test reaches
    (the full list is in [`dev_docs/KEYFRAMER_COVERAGE.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/KEYFRAMER_COVERAGE.md)); the pose arithmetic
    above, which is all of the behaviour, is tested.

## Saving: every save is history

Save a key to a file, and you can load it again in another session. Every save is also kept as
history, so an earlier look is never lost. `saveKey` writes the key as readable JSON. It also adds a
numbered copy to a `<file>.versions` folder beside it, with a manifest of notes and times. Nothing
ever deletes those copies.

What survives the trip is a closed set. `KValue.fromAny` recognises numbers, Booleans,
`vec2`/`3`/`4`, quaternion, dual quaternion, camera pose, string, StackSL source and source-backed
block. Anything else (a list, a null) is left out, and each one is reported on the
`error,keyframer` log channel.

When you recall a key with saved Kotlin callbacks, Field prepares their lambdas before it switches
the look. The old look keeps rendering during preparation and stays active if preparation fails.
A newer recall that touches the same lanes supersedes a pending recall. Keys with numeric values,
StackSL, or already prepared Kotlin callbacks still apply immediately.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/persistence.png" wait="3.0" capture="box" open-outputs="true" w="960" h="760" padding="16"}
:::static
import java.nio.file.Files

val dir = Files.createTempDirectory("keyframer-docs")
val path = dir.resolve("look.json")

val scope = KeyframeScope(schemaVersion = 1)
scope.saveKey(
    path,
    scope.Key(
        "gain" to 0.20f,
        "pos" to Vector3f(1f, 2f, 3f),
        "voice" to stackSLString("saw 110 *"),
    ),
    note = "first pass",
)

scope.saveKey(
    path,
    scope.Key(
        "gain" to 0.65f,
        "pos" to Vector3f(4f, 5f, 6f),
        "voice" to stackSLString("sin 220 * fold"),
    ),
    note = "brighter",
)

// A third save that also carries values the union cannot represent.
val lossy = scope.Key(
    "gain" to 0.90f,
    "enabled" to true, // a Boolean is kept
    "taps" to [1, 2, 3], // a list is not
    "absent" to null, // and neither is a null
)
scope.saveKey(path, lossy, note = "with unsupported values")

val versions = scope.keyVersions(path)
val versionRows =
    versions.joinToString("\n") { v ->
        "| ${v.index} | ${v.file.md} | ${v.note?.md ?: "—"} |"
    }

val reloaded = scope.loadKey(path)
val kept = reloaded.values.keys.sorted().joinToString(", ")
val droppedNames = lossy.values.keys.sorted().filter { it !in reloaded.values.keys }

// An older snapshot loaded into a scope that has since grown a parameter.
val newer = KeyframeScope(schemaVersion = 1)
newer.missingKey("wet", 0.5f) // applies to every file this scope loads
newer.missingKey(1, "mode", "legacy-v1") // only to files stamped schemaVersion = 1
val migrated = newer.loadKey(path, version = 0)

:::fold render the persistence card
/*
Rendered as flat text rather than through `migrated.h`. The Key's own HTML gives a Vector3f the
interactive 3D axis widget, which is lovely in a box and wrong here: it loads asynchronously and
reflowed the card mid-screenshot, so the first capture of this figure came out clipped.
*/
val migratedRows =
    migrated.values.entries
        .sortedBy { it.key }
        .joinToString("\n") { (k, v) ->
            "| ${k.md} | ${v.md} |"
        }

// The width is pinned. A `capture="box"` screenshot clips to the output card, and an
// unpinned card sized by its widest unbreakable line loses everything past the clip.
markdown(
    "persist",
    """
    #### version history after three saves

    | # | file | note |
    |---|------|------|
    $versionRows

    #### third save: what survived

    kept: **$kept**

    left out, and logged: {bad:**${droppedNames.joinToString(", ")}**}

    #### version 0, reloaded into a scope that has since grown a 'wet' parameter (${migrated.values.size} values)

    | name | value |
    |------|-------|
    $migratedRows

    #### version 0 on disk, as written
    ~~~json
${java.nio.file.Files.readString(dir.resolve("look.json.versions").resolve("000000.json"))}
    ~~~
""",
    width = 820,
)
:::endfold
```

![Four panels: a three-row version history numbered 0 to 2 with notes; a line reading kept enabled and gain, and left out absent and taps; a reloaded key showing gain, pos, voice plus the filled-in wet and mode defaults; and the pretty-printed JSON of version zero](assets/keyframer_examples/persistence.png)

**`missingKey` is how a scope outgrows its own files.** Version 0 was written before `wet` existed;
loading it into a scope that declares `missingKey("wet", 0.5f)` fills the gap. The schema-qualified
form, `missingKey(1, "mode", …)`, applies only to files stamped with that `schemaVersion`, and it
is applied *after* the version-agnostic defaults, so for a matching file it wins. Nothing ever
*rejects* a file for having a different schema version; the stamp only selects defaults.

**A name present in the file always beats a default**, even when its value is null.

`gain` was saved as the `Float` `0.20f` and appears on disk as `0.20000000298023224`, because every
number goes over the wire as a `Double`. The round trip is still exact: `"kind": "FLOAT"` is carried
alongside, and `KValue.toAny` uses it to narrow the value back to a `Float`, recovering `0.2f`
precisely.

A `Long` is stored exactly, as its own `"type": "long"`. A `Number` that is none of the six kinds,
such as a `BigDecimal`, is stored as a `DOUBLE` and comes back a `Double`.

### Version history on disk

`<file>.versions` holds one numbered JSON file per save, plus a `manifest.json` carrying the two
things a file name cannot: each version's note and its timestamp. The two can disagree. A manifest
can be truncated by a crash mid-write, hand-edited, cut short by a full disk, or half-synced, and
`saveKey` writes the numbered file *before* the manifest row, leaving a window in which a file
exists that no row mentions.

The numbered files win. Because `keyVersions` returns the union of the two, neither alone can lose a
version:

- A **file no row mentions** is listed anyway, with the file's own modification time and a note
  reading `(recovered from disk; the manifest row for this version was lost)`. That marker shows up
  in the history table, saying that the snapshot survived and its note did not.
- A **row whose file is gone** is still listed, because the row is the only surviving evidence that
  the version existed. Loading it throws rather than returning something else.
- `saveKey` takes its next number from that union, so it never reuses an index and never overwrites
  an existing snapshot. That is the same way `nextSafeSaveBackup`
  (`saving.kt:1906#private fun File.nextSafeSaveBackup(backupDir: File): File {`) numbers a document backup: off the directory listing rather than off a
  side file.

An unreadable manifest is reported on the `error,keyframer` log channel rather than swallowed, and
the next `saveKey` moves it aside to `manifest.json.corrupt` instead of overwriting it. The notes in
a half-written file are still there for you to read.

??? aside "Agents: tests"
    One test covers each way the manifest can go
    wrong: `aCorruptManifestNeitherLosesHistoryNorReusesAVersionIndex`,
    `aCorruptManifestIsRecoveredFromTheFilesAndQuarantinedRatherThanOverwritten`,
    `aVersionFileTheManifestNeverRecordedIsNotOverwritten` and
    `aDeletedManifestStillLeavesTheFilesAsTheHistory`, and
    `theFloatOnDiskNarrowsBackToExactlyTheFloatThatWasSaved` pins the `Float` round trip against the
    exact on-disk string. `theMarksOfAPre2026_08RenumberingAreNamed` pins the `error,keyframer`
    report for a `.versions` directory damaged by a save from before 2026-08.

### Browsing saved keys

Use `keyframeBrowser(dir, scope = …)` to show a folder of looks in a box's output. **Find a
keyframe** searches by name, and the recent looks are one click away. Numeric lanes show a
histogram of the saved values with the selected looks in amber. Hover a bar for its range and
counts, or drag across a lane to select looks in that range.

The example saves eight looks for a glow pass. Run it in a box, then connect a new box beneath it
to use the exported `keyframeScope` in the [recall example](#recall-a-saved-look-or-edit-it-over-a-base).

```diffstatic {data-lang=kotlin}
val dir = "glow-looks".path
val glow = Structure()
@exported
val keyframeScope = KeyframeScope(schemaVersion = 1)

["radius", "intensity", "falloff", "tint"].forEach { name ->
    keyframeScope.target("glow@$name", glow)
}
keyframeScope.documentLanes(
    "Glow",
    ["glow@tint"],
    mapOf("glow@tint" to "Linear red, green, blue and opacity."),
)

val samples = linkedMapOf(
    "soft" to listOf(3f, 0.20f, 1.5f),
    "hot" to listOf(3f, 0.80f, 1.5f),
    "warm-low" to listOf(5f, 0.35f, 1.2f),
    "warm-mid" to listOf(6f, 0.52f, 1.1f),
    "warm-high" to listOf(7f, 0.68f, 0.8f),
    "wide" to listOf(12f, 0.30f, 2.2f),
    "pin" to listOf(1f, 0.54f, 0.6f),
    "halo" to listOf(9f, 0.61f, 1.7f),
)
samples.forEach { (name, v) ->
    glow.bind("radius") { v[0] }
    glow.bind("intensity") { v[1] }
    glow.bind("falloff") { v[2] }
    glow.bind("tint") { vec(0.9, 0.5, 0.2, 1.0) }
    keyframeScope.capture().save(dir.resolve("$name.json"), name)
}
keyframeBrowser(dir, scope = keyframeScope, width = 820, height = 560)
```

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1120x780" clip-selector="iframe.field-keyframe-browser" screenshot="assets/keyframer_examples/browser.png" transcript="../../dev_docs/agents/transcripts/docs_capture/keyframe_look_explorer.yaml" document="docs-keyframe-look-search" fresh-document=true hide-toasts=true padding="6" wait="0" timeout="150" embed=true hidden=true name="keyframe-look-search" alt="The keyframe browser with Find a keyframe, eight recent looks, and amber bars for the three selected looks in the lane histograms."}
ui.waitForSelector("iframe.field-keyframe-browser", 15000.0)
repeat(30) {
    if (
        ui.eval(
                """return !!document.querySelector('iframe.field-keyframe-browser').contentDocument?.querySelector("#kb-key-query")""",
            )
            ?.toString() != "true"
    )
        ui.pause(150)
}
ui.eval(
    """
    const frame = document.querySelector("iframe.field-keyframe-browser");
    const d = frame.contentDocument;
    const button = name => [...d.querySelectorAll(".kb-recent .kb-chip")].find(el => el.textContent.trim() === name);
    button("soft").click();
    button("warm-low").dispatchEvent(new frame.contentWindow.MouseEvent("click", {bubbles:true, shiftKey:true}));
    button("warm-high").dispatchEvent(new frame.contentWindow.MouseEvent("click", {bubbles:true, shiftKey:true}));
    return true;""".trimIndent(),
)
check(
    ui.eval(
            """return document.querySelector('iframe.field-keyframe-browser').contentDocument.querySelectorAll(".kb-bin-selected").length > 0""",
        )
        ?.toString() == "true",
)
```

Click a key to read its contents or hold `Shift` while choosing a second for a diff. **Apply**
writes the selected key back into the live scope. The browser labels lanes without a saved value
and strikes through saved lanes the scope no longer watches. A browser opened without a scope
reads the folder in read-only mode.

## A captured look becomes source

`Key.recallCode()` produces the same self-contained box as the inspector. It uses
`keyframeScope` by default. If your scope has a different name, set `scope.codeExportScopeName` to
that identifier. Use `scope.documentLanes("Motion", listOf("glow@radius"), mapOf("glow@radius" to
"Radius in pixels."))` to add headings and comments shared by every key in the scope. The inspector
includes the same missing-lane defaults as normal recall. Exported source blocks retain the box
where they execute.

For a readout to paste into code that already has a key variable, `Key.updateCode()`
writes the key as Kotlin: an `update { … }` or `updateAndApply { … }` block, one assignment per
slot, sorted by name. A look you found by moving sliders becomes a change you can commit.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/update_code.png" wait="2.0" capture="box" open-outputs="true" w="900" h="560" padding="16"}
:::static
val scope = KeyframeScope()
val key = scope.Key(
    "gain" to 0.65f, // a Float, and the 'f' suffix matters
    "steps" to 12,
    "seed" to 99L,
    "pos" to Vector3f(1.5f, 0f, -2.25f),
    "spin" to Quaternionf().setAngleAxis(0.7f, 0f, 1f, 0f),
    "voice" to stackSLString("sin 220 * fold"),
    // A source block whose body mentions a '$'. Emitting this as a Kotlin *raw* string would
    // have let the '$' interpolate at paste time; it now falls back to an escaped literal.
    "block" to SourceBackedBlock<Any?>("box-1", "val total = 2\nprintln(\"sum: \$total\")"),
    "notes" to listOf<String>("unsupported", "on purpose"), // typed: a bare [..] has no element type here
)

:::fold render the generated update code
// A multi-line value goes into a fence at column zero, so it arrives byte for byte.
markdown(
    "code",
    """
    ~~~kotlin
${key.updateCode("look")}
    ~~~
""",
)
:::endfold
```

![The emitted Kotlin: look.updateAndApply with assignments sorted by name, showing an escaped source-block string with a backslash before its dollar, gain as 0.65f, a fully-qualified Quaternionf constructor, seed as 99L, and the unsupported list emitted as null behind a block comment](assets/keyframer_examples/update_code.png)

Every literal is chosen so the paste round-trips as the same *type*, not merely the same number.
`0.65f` keeps its `f`, because without it a captured `Float` comes back as a `Double` literal and
`Key.set` does not re-coerce numbers. `99L` keeps its `L`; bytes and shorts get
`.toByte()` / `.toShort()`. Vectors come out as `vec(…)`, quaternions and poses as fully-qualified
constructor calls, and StackSL as `stackSLString(…)` so it stays *code* rather than decaying to a
string. A value outside that set (the list here) becomes `null` behind an `/* unsupported */`
comment: the emitted code still compiles, and nulls that one value.

The escaped `\$` in the source block is `kotlinRawStringLiteral` declining a raw string.
It reaches for one unless the body contains `"""`, ends in a quote, or contains a `$`. That last
case matters: a raw string still interpolates `$name` and `${…}`, and a block mentioning either
would paste as code that failed to compile or that silently substituted something else,
defeating the exact round trip `updateCode` exists for. Those bodies get the escaped literal
instead.

`copyUpdateCodeToClipboard()` is the same string, put on the system clipboard. That one goes
through AWT and replaces whatever the user had copied; on a headless JVM it logs a warning and
only returns the string.

## Recall a saved look or edit it over a base

Type part of a name in **Find a keyframe**, or choose one of the ten recent looks. The picker
keeps track of the looks you open in this browser and the save dates recorded by the collection.
Use the arrow keys to move through matches and press `Enter` to select one. Hold `Shift` while
clicking a result or pressing `Enter` to add it to the selection.

Select one key and click **Copy recall line** to copy a call you can paste into a box beneath
your keyframe scope.

```diffstatic {data-lang=kotlin}
keyframeScope.loadKey("glow-looks/soft.json".path)()
```

Select the base first, then hold `Shift` and click the target. The inspector names the **Base** and
**Target**. Click **Copy code over base** to copy an editable box with one assignment per changed
or added lane. If a lane occurs only in the base, the box removes it from the pending recall.

```diffstatic {data-lang=kotlin}
val look = keyframeScope.loadKey("glow-looks/soft.json".path)
look.updateAndApply {
    // RGB intensity of the glow.
    values["glow@intensity"] = 0.8f
}
```

Running the box reads the base file, folds in your edits, and recalls the result once.
Unedited lanes follow the base file on each run. Keep the base file with the work, or use
**As code to clipboard** for a snapshot that carries every lane in the source.

To fade smoothly into a look over 100 frames, replace `updateAndApply` with
`updateAndAnimateTo(100)`. Start with an empty key to animate just the lanes you name:

```diffstatic {data-lang=kotlin}
val look = keyframeScope.Key()
look.updateAndAnimateTo(100) {
    this["glow@intensity"] = 0.8f
}
```

Run the box again halfway through with a different intensity. The next move starts from the
intensity you see now. Other lanes keep moving. The call returns the destination immediately,
and the animation takes 100 ticks of Field’s runloop (which can differ from the number of rendered
frames). Pass zero to apply the values immediately. Each lane moves the way
[`interpolate`](#the-words-on-this-page) blends it: numbers, vectors, rotations and
camera poses glide, plain text switches on the last tick, and a GLSL, StackSL or RectSL program
blends as in [Blending two programs](#blending-two-programs-not-just-two-numbers).

While editing a look box, bring up completion inside `this["…"]` or `values["…"]`. Suggestions
include the scope's lanes and their notes. The details pane shows the stored value when the key
is already in memory or the box loads a saved file by a literal path. Field reads that file for
the preview without running the update block or evaluating defaults for missing lanes.

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1120x780" clip-selector=".afield-suggest" screenshot="assets/keyframer_examples/lane-completion.png" transcript="../../dev_docs/agents/transcripts/docs_capture/keyframe_look_explorer.yaml" document="docs-keyframe-look-completion" fresh-document=true hide-toasts=true padding="6" wait="0" timeout="150" embed=true hidden=true name="keyframe-look-completion" alt="The glow@tint completion with its lane note and a four-component preview read from the saved soft look."}
ui.openEditor("glow_edit")
ui.waitForSelector(".monaco-editor", 15000.0)
ui.eval(
    """
    const editor = monaco.editor.getEditors().find(e => e.getModel()?.getValue().includes('this["glow@ti"]'));
    const text = editor.getModel().getValue();
    const offset = text.indexOf('glow@ti') + 'glow@ti'.length;
    editor.setPosition(editor.getModel().getPositionAt(offset));
    editor.focus();
    return true;""".trimIndent(),
)
ui.press("Control+Space")
ui.waitForSelector(".afield-suggest-runtime-doc", 20000.0)
check(
    ui.eval(
            """return document.querySelector(".afield-suggest-doc").textContent.includes("Linear red, green, blue and opacity.")""",
        )
        ?.toString() == "true",
)
```

## Explore the distance between looks

Select a look and open **Look distances**. The selected look stays at the center of
**Neighbours**. Click a plotted look or a row in the ranked list to see what contributes to
its distance from the reference. Double-click a point or choose **Use as reference** to re-center.
Right-drag to pan, scroll to zoom, and use **Frame all** to restore the full view.
The graph uses the minimum spanning tree that connects every look, plus reciprocal nearest
shortcuts within the same cutoff. The ranked list still compares the reference with every look.

Open **Filters and weights** to change how the looks are compared.

- **Raw units** sums absolute differences in numeric lanes, including each component of a vector.
  **Z-score** divides each component's difference by its standard deviation across the filtered
  looks. Choose raw units when the sizes of changes in the original units matter.
- **Source** measures token edit distance in StackSL and source-backed Kotlin. **Fraction of
  tokens** divides the edit count by the longer token count, giving a score from zero to one per
  lane. **Edit count** keeps the full count. Whitespace between tokens costs nothing.
- **Other** counts missing lanes and differing discrete values or incompatible types. The explorer
  compares saved values, including the presence of a lane. Recall can fill defaults later. Set any
  weight to zero to leave those differences out of the score.

Filter by saved schema, a filename regex, or a changed-lane regex. To find changes to one lane,
select a reference and enter a pattern such as `^glow@intensity$`, then click **Measure**. The
reference stays in the plot if it passes the schema and filename filters. Selecting another key
changes the reference.

For the glow collection, select **soft**, set **Schema** to `1`, **Name regex** to
`^(soft|hot|warm)` and **Changed lane regex** to `^glow@intensity$`. The filename pattern
sees the saved filename, including its extension. The lane pattern matches a lane whose saved
value differs from the reference. The filters carry across all three views.

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1120x780" clip-selector="iframe.field-keyframe-browser" screenshot="assets/keyframer_examples/look-distances.png" transcript="../../dev_docs/agents/transcripts/docs_capture/keyframe_look_explorer.yaml" document="docs-keyframe-look-filters" fresh-document=true hide-toasts=true padding="6" wait="0" timeout="150" embed=true hidden=true name="keyframe-look-filters" alt="The Neighbours view centered on soft, with schema, filename and changed-lane filters active and the ranked lane comparison open."}
ui.waitForSelector("iframe.field-keyframe-browser", 15000.0)
repeat(30) {
    if (
        ui.eval(
                """return !!document.querySelector('iframe.field-keyframe-browser').contentDocument?.querySelector("#kb-key-query")""",
            )
            ?.toString() != "true"
    )
        ui.pause(150)
}
ui.eval(
    """
    const frame = document.querySelector("iframe.field-keyframe-browser");
    const d = frame.contentDocument;
    frame.style.height = "640px";
    const button = name => [...d.querySelectorAll(".kb-recent .kb-chip")].find(el => el.textContent.trim() === name);
    button("soft").click();
    d.querySelector("#kb-distance").click();
    const controls = d.querySelector(".kb-distance-controls");
    controls.open = true;
    const form = controls.querySelector("form");
    form.elements.schema.value = "1";
    form.elements.namePattern.value = "^(soft|hot|warm)";
    form.elements.changedLanePattern.value = "^glow@intensity$";
    form.requestSubmit();
    return true;""".trimIndent(),
)
repeat(30) {
    if (
        ui.eval(
                """return document.querySelector('iframe.field-keyframe-browser').contentDocument.querySelector(".kb-distance-status").textContent.startsWith("5 looks")""",
            )
            ?.toString() != "true"
    )
        ui.pause(150)
}
check(
    ui.eval(
            """return document.querySelector('iframe.field-keyframe-browser').contentDocument.querySelector(".kb-distance-status").textContent.startsWith("5 looks")""",
        )
        ?.toString() == "true",
)
```

**Families** merges groups by average pairwise distance. It starts with a separate tree for each
schema. Turn off **Separate trees by schema** to see cross-schema joins. Use the **Families** slider
to split the largest remaining joins, then open a family to inspect its members. **3D map** uses
t-SNE to lay out local neighbourhoods from the same distances. Drag to orbit. Use the neighbour
scores to compare absolute distances.

### Look families from a box

Call `keyframeScope.savedLooks(dir)` in a box to compare a folder of looks with the panel's
default settings. Use `distance(a, b)` to compare two looks by name or `nearest(name, count)` to
rank the other looks by distance from one. `families(count)` splits the average-linkage tree into
that many families, just as the **Families** slider does with **Separate trees by schema** off.
`familyHeights(count)` gives the distance at which the looks in each family join.
`neighbourLinks()` gives you the pairs joined by the **Neighbours** graph.

The box below saves eight glow looks that vary in radius, intensity and falloff, then prints the
two looks nearest to `soft` and shows the looks split into three families.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/look_families_box.png" wait="2.0" capture="box" open-outputs="true" w="640" h="300" padding="16"}
val glow = Structure()
val keyframeScope = KeyframeScope(schemaVersion = 1)
listOf("radius", "intensity", "falloff").forEach { keyframeScope.target("glow@$it", glow) }

val dir = "glow-family-looks".path
val samples = linkedMapOf(
    "soft" to listOf(3f, 0.20f, 1.5f),
    "hot" to listOf(3f, 0.80f, 1.5f),
    "warm-low" to listOf(5f, 0.35f, 1.2f),
    "warm-mid" to listOf(6f, 0.52f, 1.1f),
    "warm-high" to listOf(7f, 0.68f, 0.8f),
    "wide" to listOf(12f, 0.30f, 2.2f),
    "pin" to listOf(1f, 0.54f, 0.6f),
    "halo" to listOf(9f, 0.61f, 1.7f),
)
samples.forEach { (name, v) ->
    glow.bind("radius") { v[0] }
    glow.bind("intensity") { v[1] }
    glow.bind("falloff") { v[2] }
    keyframeScope.capture().save(dir.resolve("$name.json"), name)
}

val looks = keyframeScope.savedLooks(dir)
val families = looks.families(3)
val heights = looks.familyHeights(3)
println("nearest to soft: " + looks.nearest("soft", 2).joinToString { (name, d) -> "$name ${d.f2}" })
markdown(
    "families",
    "| family | looks | joins at |\n|---|---|---|\n" +
        families.indices.joinToString("\n") { i ->
            "| ${i + 1} | ${families[i].joinToString()} | ${heights[i].f2} |"
        },
)
```

![A table of three families. Family 1 is halo, pin, warm-high, warm-low and warm-mid, joining at 3.53. Family 2 is hot and soft, joining at 3.16. Family 3 is wide on its own](assets/keyframer_examples/look_families_box.png)

The families are the ones the **Families** view shows for these looks with its slider at 3. The
editor also prints `nearest to soft: warm-low 2.01, hot 3.16`.

The distances are z-scored by default, so a change of one standard deviation in radius counts as
much as one in intensity. Pass `standardize = false` to compare raw units, or set
`numericWeight`, `sourceWeight` and `otherWeight` as in **Filters and weights**. The
[`look_families`](agent_transcripts.md#look_families) demo splits this into a box that saves the
looks and a box beneath it that reads them.

The tree is `distanceMatrixAgglomerative` from `clustering.kt` with `AVERAGE` linkage, the
hierarchical clustering on
[Points into structure](spatial_geometry_examples.md#partitioning-the-cloud-instead-of-the-plane)
built from distances instead of coordinates. The k-means, k-medoids and v-Means functions on that
page take coordinates, which looks do not have.

## Blending two programs, not just two numbers

A slot can hold code as well as numbers. Two kinds of code can go in a key:

- a StackSL program for a `stack.auto` slot. `stack.auto` is a part of a shader written in StackSL,
  Field's small stack language. [StackSL examples](stacksl_examples.md) introduces it.
- a Kotlin `sourceBlock { … }`. A `sourceBlock` is a block of Kotlin that keeps its own source
  text, so a key can save it and compile it again later.
  [Running code](running_code.md#sourceblock-and-interpolant-code-that-keeps-its-own-source)
  describes it.

By default [`interpolate`](reference/graphics.md#keyframer-kt--keyframescope--interpolate) **steps** code: it keeps the first key's code until `t` reaches 1, then
switches to the second. There is no halfway point between two unrelated programs.

Often the two programs are two looks for one patch, and they differ mostly in their numbers. Then
the keyframer can do better. Set `scope.codeBlend` to `CodeBlendMode.STATIC` or
`CodeBlendMode.RUNTIME`, and it blends those numbers and builds the program in between. Where two
Kotlin blocks differ in more than numbers, it runs both versions of just that piece of code and
mixes the results; everything around it is still blended number by number. Two StackSL programs
fork the same way, unless the difference is inside a `: definition ;`.

`CodeBlendMode.MIX` does not look at the code at all: it runs both programs and mixes what they
return. [When the two programs differ: forks](#when-the-two-programs-differ-forks) draws it beside
the other two modes.

If you only want to animate a StackSL slot's numbers, you do not need code keys at all.
`stackAutoNumbers(module, name)` adds one slot per number in the program. A key then changes those
numbers on the GPU without recompiling the shader. [Its numbers, live](stacksl_examples.md#its-numbers-live)
shows this.

### Two `sourceBlock` keys

Here two keys each hold a `sourceBlock`. The two blocks differ in two numbers. The output shows the
key halfway between them twice: first with `codeBlend` off, then on. Off, it is still the first
block. On, it is a new block whose numbers are halfway, and calling it gives the halfway result.
Below that is the plan, which lists each number that moves. Last is a third key whose block also
turns a `+` into a `-`. That operator is a **divergence**: a difference that is not a number. There
is no smaller expression around it than the whole block, so the blend runs both blocks and mixes
their values. The output shows that block and the plan, which lists it as a **fork**.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/source_block_blend.png" wait="2.0" capture="box" open-outputs="true" w="760" h="420" padding="16"}
val scope = KeyframeScope()
val quiet = scope.Key("level" to sourceBlock { 2.0f * 3.0f + 1.0f })
val loud = scope.Key("level" to sourceBlock { 8.0f * 3.0f + 5.0f })

// codeBlend is off by default: halfway, the key still holds the first block.
val stepped = scope.interpolate(quiet, loud, 0.5).values["level"] as SourceBackedBlock<*>

// With codeBlend on, the numbers that differ are blended into a new block.
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.STATIC)
val blended = scope.interpolate(quiet, loud, 0.5).values["level"] as SourceBackedBlock<*>
val plan = scope.codeBlendPlans(quiet, loud).getValue("level")

// A key whose block also changes an operator: `+` becomes `-`. That is not a number, so the
// blend runs both blocks and mixes what they return.
val other = scope.Key("level" to sourceBlock { 8.0f * 3.0f - 5.0f })
val forked = scope.interpolate(quiet, other, 0.5).values["level"] as SourceBackedBlock<*>
val forkPlan = scope.codeBlendPlans(quiet, other).getValue("level")

markdown(
    "blend",
    """
    | codeBlend | block at t = 0.5 | value |
    |---|---|---|
    | off | `${stepped.source}` | ${stepped()} |
    | on | `${blended.source}` | ${blended()} |

    ~~~
${plan.describe()}
    ~~~

    against `8.0f * 3.0f - 5.0f`, at t = 0.5: `${forked.source}` = ${forked()}

    ~~~
${forkPlan.describe()}
    ~~~
""",
)
```

![A table with two rows. With codeBlend off, the block at t = 0.5 is 2.0f * 3.0f + 1.0f, value 7.0. With codeBlend on, it is 5.0f * 3.0f + 3.0f, value 18.0. Below, the plan: 2 moving sites of 3, 0 divergences, STATIC, with 2.0f moving to 8.0f and 1.0f to 5.0f. Last, the block against one with a minus: a kfFork call holding both whole blocks, value 13.0, and its plan with one fork](assets/keyframer_examples/source_block_blend.png)

Two `sourceBlock` keys blend only when both of these hold:

- `scope.codeBlend` is `STATIC`, `RUNTIME` or `MIX`. With the default, `STEP`, code always steps.
- Both blocks were written in the same box. Blocks from two different boxes always step, because the
  blended block has to be compiled in one box, and neither is the right one.

Otherwise you get the first block until `t` reaches 1, then the second. The two sources do not have
to differ only in number literals: where they differ in more, that piece is forked, as the third key
above shows and [When the two programs differ: forks](#when-the-two-programs-differ-forks)
explains.

### A family of curves between two looks

The same works for longer code. Below are two looks for a wave, `calm` and `restless`. Each block
builds the wave from a carrier, a ripple, an envelope and an offset. The structure is the same in
both; only the numbers differ. The figure draws the blended wave at five values of `t`: blue is
`calm` (t = 0), orange is `restless` (t = 1), and the three curves between are the blends. Look at how
each curve sits between its neighbours: the frequencies, the decay and the offset all move together.

Under the plan, look at the block for `t = 0.5`. It keeps `calm`'s comments and layout, with every
moving number halfway to its value in `restless`. Calling the block runs that new code once.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/source_block_curves.png" wait="3.0" capture="box" open-outputs="true" w="820" h="900" padding="16"}
// Two looks for one wave, each sampled across one turn: the same terms, different numbers.
val scope = KeyframeScope()
val calm = scope.Key(
    "wave" to
        sourceBlock {
            (0..300).map { i ->
                val x = i * 2 * PI / 300
                val carrier = 0.6 * sin(2.0 * x)
                val ripple = 0.15 * sin(7.0 * x + 0.3)
                val envelope = exp(-0.1 * x)
                (carrier + ripple) * envelope + 0.1
            }
        },
)
val restless = scope.Key(
    "wave" to
        sourceBlock {
            (0..300).map { i ->
                val x = i * 2 * PI / 300
                val carrier = 0.9 * sin(3.0 * x)
                val ripple = 0.4 * sin(11.0 * x + 1.2)
                val envelope = exp(-0.35 * x)
                (carrier + ripple) * envelope + 0.3
            }
        },
)

// Blend with codeBlend on at five values of t, call each blended block, and draw its wave.
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.STATIC)
val ts = [0.0, 0.25, 0.5, 0.75, 1.0]
val curves = ts.map { t ->
    val wave = scope.interpolate(calm, restless, t).values["wave"] as SourceBackedBlock<*>
    val ys = wave() as List<*>
    FLine().apply {
        ys.forEachIndexed { i, y ->
            val p = vec(i * 2.5, -(y as Double) * 120)
            if (i == 0) moveTo(p) else lineTo(p)
        }
        thickness = 2.0
        color = vec(0.3 + 0.7 * t, 0.6, 1.0 - 0.7 * t, 1.0)
    }
}
lines(curves, w = 760.0, h = 300.0, fitToSize = true)

// The block at t = 0.5 is ordinary Kotlin source, written by the blend from the two keys' source.
val plan = scope.codeBlendPlans(calm, restless).getValue("wave")
val half = scope.interpolate(calm, restless, 0.5).values["wave"] as SourceBackedBlock<*>
markdown(
    "plan",
    "blue: calm (t = 0) · orange: restless (t = 1)\n\n~~~\n${plan.describe()}\n~~~\n\n" +
        "the block at t = 0.5:\n\n~~~kotlin\n${half.source}\n~~~",
)
```

![Five waves drawn over one turn, from blue through purple to orange. The blue wave, calm, is slow and gentle; the orange one, restless, is faster, rippled and decays quickly; each wave between sits between its neighbours. Below, the plan: 7 moving sites of 11, 0 divergences, STATIC, listing each number that moves. Last, the block at t = 0.5: the calm code with 0.75 * sin(2.5 * x), 0.275 * sin(9.0 * x + 0.75), exp(-0.225 * x) and an offset of 0.2](assets/keyframer_examples/source_block_curves.png)

### When the two programs differ: forks

Two looks are not always the same code with different numbers. Below, `calm` and `restless` differ in
one leg of an `if`: where the envelope has decayed below 0.7, `calm` multiplies by it twice and
`restless` once. They also take a different number of samples, 301 against 201, which is just another
number.

The blend looks for the smallest complete expression around that difference in both blocks. Here
it finds `(carrier + ripple) * envelope * envelope` and `(carrier + ripple) * envelope`. It makes a
**fork** that runs both expressions and mixes their results. The rest of the block still blends
number by number, so the two expressions share the same `carrier`, `ripple` and `envelope`, computed
once from the blended numbers. Look under `forks` in the plan, or find `kfFork(t, { … }, { … })` in
the generated block. Each look's version of the expression goes in its own braces.

The example draws the key at t = 0, 0.25, 0.5, 0.75 and 1 in three modes, on the same x and y
scale, so a wave's length shows how many samples it took:

- **`STEP`**, the default. The top four rows are all `calm` and the last jumps to `restless`: the slot
  holds the first program until `t` reaches 1.
- **`MIX`** runs both whole programs and mixes what they return, the cross-fade of two curves. The
  two lists are mixed element by element, and their length is mixed too: half way, the 301 and 201
  samples become 251, the first 201 of them both curves mixed and the last 50 `calm`'s own. The
  peaks stay where each look puts them while `restless`'s ripple fades in over `calm`'s. The jump
  where `restless`'s `if` switches legs stays at one place and grows row by row, and there is a
  smaller step at sample 201, where the mixed samples end and `calm`'s tail begins.
- **`STATIC`** blends the program instead. The wave shortens row by row as the sample count moves
  from 301 to 201, and its frequencies, ripple and decay move from `calm`'s towards `restless`'s.
  Each row is one run of a program the blend wrote, so instead of one wave fading into another, the
  peaks slide as the frequencies change. The jump slides too: each row's envelope decays at its own
  rate and crosses 0.7 at its own sample, and inside the fork the two legs are mixed by `t`.

The checks above the plots confirm that all three agree at both ends, and that `MIX` and `STATIC`
both move in between.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/source_block_fork.png" wait="3.0" capture="box" open-outputs="true" w="760" h="1060" padding="16"}
// Two wave recipes, preserving their different extents on a shared x scale.
val scope = KeyframeScope()
val calm = scope.Key(
    "wave" to
        sourceBlock {
            (0..300).map { i ->
                val x = i * 2 * PI / 300
                val carrier = 0.6 * sin(2.0 * x)
                val ripple = 0.15 * sin(7.0 * x + 0.3)
                val envelope = exp(-0.1 * x)
                if (envelope < 0.7) (carrier + ripple) * envelope * envelope + 0.1
                else (carrier + ripple) * envelope * envelope + 0.1
            }
        },
)
val restless = scope.Key(
    "wave" to
        sourceBlock {
            (0..200).map { i ->
                val x = i * 2 * PI / 300
                val carrier = 0.9 * sin(3.0 * x)
                val ripple = 0.4 * sin(11.0 * x + 1.2)
                val envelope = exp(-0.135 * x)
                if (envelope < 0.7) (carrier + ripple) * envelope + 0.6
                else (carrier + ripple) * envelope * envelope + 0.2
            }
        },
)

// Compare whole-slot STEP with numeric blending plus a local structural fork.
val blendTimes = [0.0, 0.25, 0.5, 0.75, 1.0]
fun sampleWaves(mode: CodeBlendMode): List<List<Double>> {
    scope.codeBlend = CodeBlendOptions(mode = mode)
    val plan = scope.codeBlendPlans(calm, restless).getValue("wave")
    if (mode == CodeBlendMode.STATIC) {
        check(plan.effectiveMode == CodeBlendMode.STATIC) { plan.downgradeReason }
        check(plan.forks.isNotEmpty()) { "Expected a local fork" }
    }
    return blendTimes.map { t ->
        val block = scope.interpolate(calm, restless, t).values.getValue("wave") as SourceBackedBlock<*>
        val samples = (block() as List<*>).map { (it as Number).toDouble() }
        samples
    }
}
val steppedWaves = sampleWaves(CodeBlendMode.STEP)
val mixedWaves = sampleWaves(CodeBlendMode.MIX)
val forkedWaves = sampleWaves(CodeBlendMode.STATIC)
check(steppedWaves.take(4).all { it == steppedWaves.first() })
check(forkedWaves.first() == steppedWaves.first())
check(forkedWaves.last() == steppedWaves.last())
check(forkedWaves[2] != steppedWaves[2])
check(mixedWaves.first() == steppedWaves.first() && mixedWaves.last() == steppedWaves.last())
check(mixedWaves[2].size == 251 && mixedWaves[2] != forkedWaves[2])
println("Verified: STEP holds until t=1; local blend changes midpoints; endpoints match.")

displayClearAll()
fun drawComparison(title: String, waves: List<List<Double>>) {
    val marks = waves.flatMapIndexed { row, samples ->
        val t = blendTimes[row]
        val y0 = 40.0 + row * 54.0
        val baseline = fline {
            moveTo(20.0, y0)
            lineTo(660.0, y0)
            color = vec(0.4, 0.45, 0.5, 0.35)
            thickness = 1.0
        }
        val wave = fline {
            samples.forEachIndexed { i, y ->
                val px = 20.0 + 640.0 * i / 300.0
                val py = y0 - 30.0 * y
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            color = vec(0.25 + 0.65 * t, 0.8 - 0.35 * t, 0.95 - 0.35 * t, 1.0)
            thickness = 2.0
        }
        listOf(baseline, wave)
    }
    lines(marks, channel = title, w = 680.0, h = 290.0, fitToSize = false)
}
// All plots: rows top to bottom t = 0, 0.25, 0.5, 0.75, 1; identical x/y scales.
drawComparison("STEP whole block | rows t=0, .25, .5, .75, 1", steppedWaves)
drawComparison("MIX whole outputs | rows t=0, .25, .5, .75, 1", mixedWaves)
drawComparison("STATIC + local fork | rows t=0, .25, .5, .75, 1", forkedWaves)
```

![Three panels of five waves each, rows from t = 0 at the top to t = 1 at the bottom, on the same scale. In the STEP panel the top four rows are the same long, gentle calm wave and the bottom row is the shorter, faster restless wave. In the MIX panel each row shortens and carries more of the restless ripple laid over the calm wave. In the STATIC panel the waves shorten row by row and grow more rippled, moving steadily from calm to restless; its top and bottom rows match the other panels'](assets/keyframer_examples/source_block_fork.png)

A value that cannot be mixed, such as a `String` or a `Boolean`, holds the left look's value until
`t` reaches 1, and only at that fork. A changed condition is never forked on its own, because a
`Boolean` cannot be mixed. The fork grows to the whole `if`, so the two branches cross-fade instead
of switching at `t = 1`. A fork does not extrapolate: below `t = 0` it is the left code, above `t = 1`
the right. Under `CodeBlendMode.RUNTIME` a fork reads `t` from outside like every moving number, so
the block still compiles once.

!!! note "What counts as differing only in numbers"
    The Kotlin blend compares the two sources token by token. Comments and whitespace are ignored.
    A `+` or `-` directly in front of a number belongs to the number, so `-0.1` against `-0.35` is a
    number that moves. A `+` or `-` *between* two terms is an operator: an offset written `+ 0.1` in
    one look and `- 0.2` in the other is a structural difference, and the expression around it is
    forked. Write both as `+`, with a negative number where needed, and the offset blends as a
    number instead. A vector, quaternion or dual-quaternion
    constructor whose arguments are all literals blends as one value, so a rotation turns along the
    shorter arc. Hexadecimal, binary and unsigned literals never move.

### How the two programs are compared

Here is the plan for two StackSL looks that differ in three numbers. `planStackSLCodeBlend` makes
the plan without a scope, and `describe()` lists each number that moves:

```diffstatic {data-lang=kotlin}
val warm = "uv 3.0 * fbm 0.15 + [1.0,0.55,0.2] *"
val cool = "uv 8.0 * fbm 0.45 + [0.2,0.5,1.0] *"

val plan = planStackSLCodeBlend(warm, cool, CodeBlendOptions(mode = CodeBlendMode.RUNTIME))
println(
    plan.describe(),
)

/*
 stacksl blend: 3 moving site(s) of 3, 0 divergence(s) — RUNTIME -> RUNTIME
   number: 3.0 -> 8.0
   number: 0.15 -> 0.45
   vector: [1.0,0.55,0.2] -> [0.2,0.5,1.0]
 */
```

Both sources are lexed with the language's own tokeniser, the two token streams are aligned on a
longest common subsequence, and a position where the alignment pairs a number with a number becomes
a **site**. A position it cannot pair is a **divergence**. `fbm` against `noise` is a divergence;
`3.0` against `8.0` is a site. A divergence becomes a fork, in either language; only a StackSL
divergence inside a `: definition ;` still puts the whole slot back on the stepping path.

Everything outside a site is copied through byte for byte, so a blended program keeps the left one's
comments and layout.

### STATIC and RUNTIME

`CodeBlendMode.STATIC` writes the interpolated numbers into the source: `uv 3.0 * fbm` and
`uv 8.0 * fbm` become `uv 5.5 * fbm` at `t = 0.5`. It reaches every numeric position, and it costs a
compile for every value of `t`. Use it to scrub or to step between looks.

`CodeBlendMode.RUNTIME` emits one program that reads the blend from outside, so it compiles once and
animates for nothing. Each moving literal becomes a push of both endpoints and the builtin `mix`:

```diffstatic {data-lang=text}
uv 3.0 8.0 ?pc.keyframeBlend .x mix * fbm 0.15 0.45 ?pc.keyframeBlend .x mix + …
```

`mix` leaves one value on the stack exactly as the literal it replaced did, so the surrounding stack
arithmetic is untouched. Two StackSL forms cannot be rewritten this way, because their grammar wants
a literal in that position: a modifier chain (`0.35s3`) and a random range (`0.2_0.5`). A plan
containing one reports `runtimeCapable = false`, and a RUNTIME request comes back as
`effectiveMode == STATIC` with `downgradeReason` saying why.

### A StackSL fork

Two StackSL looks that differ in a word are forked too. StackSL has no brackets to say where an
expression ends, so the blend looks for the smallest piece of program around the difference that, in
both looks, takes the same number of values off the stack (none, one or two) and leaves one. Below,
`warm` uses `fbm` and `cool` uses `noise`, and the piece is just that word: each takes the scaled
`uv`. The fork copies that input with `dup`, runs `fbm`, brings the copy back with `swap`, runs
`noise`, and mixes the two. The numbers around the fork are blended as before.

The compiler checks every candidate. A piece is accepted only if each look, compiled with the other
look's value dropped again, produces exactly the code it produced before. A word that reads below the
values it takes, or a piece that leaves a second value behind, makes the fork grow instead of giving
a wrong program. Code inside a `: definition ;` is never forked.

The output shows the plan, the one program a RUNTIME blend runs, and that program drawn at five
values of `t` by Field's CPU StackSL interpreter, with only the push constant changing.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/stacksl_fork.png" wait="3.0" capture="box" open-outputs="true" w="820" h="560" padding="16"}
import afield.lang.stacksl.cpu.GlslValue
import afield.lang.stacksl.cpu.StackSLCpu

// Two looks that differ in one word, with different numbers around it.
val warm = "uv 3.0 * fbm 0.15 + [1.0,0.55,0.2] *"
val cool = "uv 8.0 * noise 0.45 + [0.2,0.5,1.0] *"
val plan = planStackSLCodeBlend(warm, cool, CodeBlendOptions(mode = CodeBlendMode.RUNTIME))

// A fragment shader with the blend push constant, and a stack.auto slot for the program.
val template =
    """
    #version 450
    layout(location = 0) in vec2 fragUV;
    layout(location = 0) out vec4 outColor;

    layout(push_constant) uniform Controls {
        vec4 keyframeBlend;
    } pc;

    {{ stack.auto.program }}

    void main() {
        vec4 stackInput = vec4(fragUV, 0.0, 0.0);
        outColor = vec4(clamp(program(stackInput).rgb, 0.0, 1.0), 1.0);
    }""".trimIndent()

// One program, drawn at five values of t.
val shader = StackSLCpu.expandStackAuto(template, plan.runtimeSource)
val tiles =
    [0.0, 0.25, 0.5, 0.75, 1.0].map { t ->
        val v = keyframeBlendVector(t)
        val raster = StackSLCpu.renderFragment(
            shader,
            96,
            96,
            uniforms = mapOf("pc.keyframeBlend" to GlslValue.vec4(v.x, v.y, v.z, v.w)),
        )
        val png = java.util.Base64.getEncoder().encodeToString(raster.toPngBytes())
        "<div style='text-align:center;font-size:11px;color:#999'>" +
            "<img src='data:image/png;base64,$png' width='128' height='128' style='display:block'/>t = $t</div>"
    }
display("blend", "<div style='display:flex;gap:10px'>${tiles.joinToString("")}</div>")
markdown("plan", "~~~\n${plan.describe()}\n~~~\n\nthe one program:\n\n~~~\n${plan.runtimeSource}\n~~~")
```

![Five square tiles from t = 0 to t = 1: a warm orange fbm pattern at a coarse scale turning into a blockier blue noise pattern. Below, the plan: 3 moving sites, 1 divergence, 1 fork, fbm against noise. Last, the one program: uv 3.0 8.0 ?pc.keyframeBlend .x mix * dup fbm swap noise ?pc.keyframeBlend .x mix, then the offset and the tint as mixes](assets/keyframer_examples/stacksl_fork.png)

### The push-constant convention

A `stack.auto` slot cannot declare a uniform of its own, so the blend parameter arrives by
agreement: a `vec4` called `keyframeBlend` in the shader's push-constant block, and a keyframe lane
of the same name for the scope to write. `moduleHere` adds the shader's push constants to the box
as properties of the mesh, so the lane writes `quad.keyframeBlend` like any other uniform:

```diffstatic {data-lang=glsl}
layout(push_constant) uniform Controls {
    vec4 keyframeBlend;
} pc;
```

```diffstatic {data-lang=kotlin}
scope.target("keyframeBlend", get = { null }, set = { v -> quad.keyframeBlend = { v as Vector4f } })
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.RUNTIME)
```

`interpolate` fills that lane with `keyframeBlendVector(t)` on every blend, and only when a target of
that name is registered. The four components are the same `t` in four shapes (`x` raw and
unclamped, `y` clamped, `z` smoothstepped, `w` the complement of `y`), so a program can read a
different one per number by setting `CodeBlendOptions.lane`. A block instance called something other
than `pc` is handled by `stackSLRead`.

Kotlin has the same two modes and a different transport. Generated source cannot close over a Kotlin
value, so a moving literal becomes a call that reads the parameter out of a registry slot addressed
by an integer written into the text:

```diffstatic {data-lang=text}
gain * afield.animation.keyframes.kfMix(0.5f, 1.5f, afield.animation.keyframes.keyframeBlendAmount(7, 0))
```

Fully qualified, so it resolves inside a `sourceBlock` body in a box that imported nothing. The whole call is handed the endpoints
rather than their components, which is what lets a `Quaternionf`
site slerp and a `DualQuaternionf` site sclerp instead of drifting through the inside of the sphere
component by component. A literal keeps its type: `0.5f` and `1.5f` blend to a `Float`, `1` and `3`
to an `Int`, and a hexadecimal or unsigned literal is left alone.

### One mode, every kind of code

You can choose the same four `codeBlend` modes for a StackSL program, a `sourceBlock { … }`, a
`sourceBlock { x: Double -> … }` function, or a box's [GLSL shader](#a-shaders-glsl-as-a-code-key).
Here's what each mode runs:

| mode | StackSL program | `sourceBlock` | `sourceBlock` function | GLSL shader |
|---|---|---|---|---|
| `STEP` | first program until `t` = 1 | first block until `t` = 1 | first function until `t` = 1 | first shader until `t` = 1 |
| `STATIC` | numbers written in, one compile per `t` | the same | the same | the same |
| `RUNTIME` | one program reading `?pc.keyframeBlend` | one block reading the live `t` | one function reading the live `t` on every call | one shader reading `pc.keyframeBlend` |
| `MIX` | both programs run, results mixed | the same | both functions called, results mixed | both `main` bodies run, every output mixed |
| a difference that is not a number | forked, except inside `: definition ;` | forked | forked | steps (use `MIX`) |

When a blend falls back to another mode, look for `downgradeReason` in the plan:

- A modifier chain (`0.35s3`) or random range (`0.2_0.5`) in StackSL turns `RUNTIME` into `STATIC`.
- A StackSL program that the compiler will not fork, or a difference inside a definition, steps.
- Two Kotlin keys written in different boxes step in every mode, because the blend has to be
  compiled in one box. `codeBlendPlans` still lists the pair, with the reason as its `refusal`.

- A GLSL integer literal (a loop count, a `layout` location) turns `RUNTIME` into `STATIC`:
  GLSL's `mix` has no integer form.
- A GLSL `MIX` is refused when the two shaders differ outside `main()`, have an output that is not
  a `float` or `vecN`, or never declare `keyframeBlend`.
- A RectSL scene ([below](#a-rectsl-scene-as-a-code-key)) blends only under `STATIC`: `RUNTIME`
  is delivered as `STATIC`, `MIX` is refused, and a structural difference steps.

Plain strings are not code to the keyframer: they step.

Below, two functions differ in their numbers and in a decay that only `restless` has. Each row shows the
key at t = 0.5 in one mode, drawn over the two looks it came from. `STEP` is still `calm`. `STATIC`
and `RUNTIME` are the same blended function, built two ways: the numbers are halfway, and the decay
is a fork. `MIX` calls both whole functions and averages their results.

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/code_blend_modes.png" wait="3.0" capture="box" open-outputs="true" w="760" h="900" padding="16"}
// Two looks for one shape, each a function of x. restless's offset also decays, which is not a number.
val scope = KeyframeScope()
val calm = scope.Key("shape" to sourceBlock { x: Double -> 0.6 * sin(2.0 * x) + 0.1 })
val restless = scope.Key("shape" to sourceBlock { x: Double -> 0.9 * sin(3.0 * x) + 0.3 * exp(-0.4 * x) })

// Draw a function of x across one turn, shifted down by row.
fun curve(f: (Double) -> Any?, row: Int, shade: List<Double>, width: Double) = FLine().apply {
    (0..200).forEach { i ->
        val x = i * 2 * PI / 200
        val p = vec(i * 3.0, row * 220.0 - (f(x) as Number).toDouble() * 90)
        if (i == 0) moveTo(p) else lineTo(p)
    }
    thickness = width
    color = vec(shade[0], shade[1], shade[2], shade[3])
}

val modes = [CodeBlendMode.STEP, CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val drawn = mutableListOf<FLine>()
val rows = modes.mapIndexed { row, mode ->
    scope.codeBlend = CodeBlendOptions(mode = mode)
    // The key half way between the two, in this mode: a function either way.
    val half = scope.interpolate(calm, restless, 0.5).values["shape"] as SourceBackedFunction<Double, Any?>
    drawn += curve(calm.values["shape"] as SourceBackedFunction<Double, Any?>, row, [0.3, 0.6, 1.0, 0.6], 1.5)
    drawn += curve(restless.values["shape"] as SourceBackedFunction<Double, Any?>, row, [1.0, 0.6, 0.3, 0.6], 1.5)
    drawn += curve(half, row, [0.85, 0.85, 0.85, 1.0], 2.5)
    val plan = scope.codeBlendPlans(calm, restless).getValue("shape")
    "| ${row + 1} | `$mode` | ${plan.effectiveMode} | ${plan.forks.size} | ${(half(1.0) as Number).f3} |"
}
lines(drawn, w = 640.0, h = 620.0, fitToSize = true)
markdown(
    "modes",
    "faint blue: calm · faint orange: restless · grey: the key at t = 0.5\n\n" +
        "| row | asked | delivered | forks | value at x = 1 |\n|---|---|---|---|---|\n" +
        rows.joinToString("\n"),
)
```

![Four rows of curves. In each row a faint blue curve (calm) and a faint orange curve (restless) are drawn with a grey curve, the key at t = 0.5. Row 1, STEP: the grey curve lies on calm. Rows 2 and 3, STATIC and RUNTIME: the same grey curve between the two. Row 4, MIX: the average of the two curves. A table below gives, for each row, the mode asked for, the mode delivered, the number of forks and the value at x = 1.](assets/keyframer_examples/code_blend_modes.png)

### A shader's GLSL as a code key

`scope.shader(thisBox)` keys a box's own `fragment` (pass another property name for `vertex`,
`compute` and the rest). A key captures the shader as a `GlslString`, and applying one writes it
back and queues the same interface-keeping pipeline update a `stack.auto` slot uses, so the module
is not rebuilt.

Under `MIX` the two shaders must share everything outside `main()`: the same inputs, outputs, push
constants and helper functions. Each `main` body becomes a function of its own, and a generated
`main` runs the left one, keeps every output, runs the right one, and mixes each output by
`pc.keyframeBlend.x`. That text is the same for every `t`, so the shader compiles once and `t`
reaches it through the push constant. Register a `keyframeBlend` lane that writes it; on a `moduleHere`
mesh the push constant is a binding on the mesh (`quad.keyframeBlend`).

Below, the two keys are orange stripes and a blue disc, and the key at `t` = 0.5 is applied to the
box drawing the window:

```diffstatic {data-lang=kotlin}
val scope = KeyframeScope()
scope.shader(thisBox, "fragment")
// The push constant is bound per mesh, so the blend lane writes the quad's binding.
scope.target("keyframeBlend", get = { null }, set = { v -> quad.keyframeBlend = { v as Vector4f } })
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.MIX)

val a = scope.Key("fragment" to GlslString(stripes))
val b = scope.Key("fragment" to GlslString(disc))
scope.interpolate(a, b, 0.5)()
```

![A native Vulkan window: vertical stripes of dim orange and dark purple, with a large pale disc over the middle in which the stripes alternate light grey and blue, both looks at half strength](assets/keyframer_examples/shader_mix.png)

At `t = 0.5`, the stripes mix with the disc's dark background outside the circle and with its
blue inside. At `t = 0` you see the stripes alone. At `t = 1` you see the disc alone.

A structural difference between two shaders does not fork the way Kotlin and StackSL do. GLSL text
carries no types, so nothing says a span is a value `mix` accepts, and a wrong guess gives a shader
that does not compile. Under `STATIC` or `RUNTIME` such a pair steps, and `downgradeReason` points
at `MIX`. The whole demo, with the plans for every mode, is the
[`keyframe_shader_mix`](agent_transcripts.md#keyframe_shader_mix) transcript.

### A RectSL scene as a code key

A RectSL scene is code too. Hold it as a `RectSLString`, or key a scene box's `rectSL` with
`scope.rectSL(box)`, and two scenes with the same rects blend their numbers and hex colours. A
colour blends channel by channel in the values as typed. A count, such as the number before
`repeat` or `grid`, is written back as a whole number.

RectSL blends with `STATIC`. The compiler reads every number as it builds the rects on the CPU,
so the plan turns a `RUNTIME` request into `STATIC`. `MIX` is refused because there is no single
return value to mix. If one scene has a rect, word or `{{ … }}` escape that the other lacks,
the blend keeps the first scene until `t = 1`.

Below, two keys hold three narrow red bars and seven wide blue bars, and the window draws the key
at `t` = 0.5. The setter compiles whatever scene it is handed:

```diffstatic {data-lang=kotlin}
var program = RectAnimationOracle.compile(narrow).program!!
val scope = KeyframeScope()
scope.target(
    "scene",
    get = { null },
    set = { v -> program = RectAnimationOracle.compile((v as RectSLString).value).program!! },
)
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.STATIC)

val a = scope.Key("scene" to RectSLString(narrow))
val b = scope.Key("scene" to RectSLString(wide))
scope.interpolate(a, b, 0.5)()
```

![A native Vulkan window showing five lilac bars side by side on the left half of a black wall, each half way between the narrow red bars and the wide blue bars in width, spacing and colour](assets/keyframer_examples/rectsl_scene_keys.png)

At `t` = 0.5 there are five bars, half way between three and seven, and they are purple, half way
between red and blue. The whole demo, with a `t` slider and the plans for every mode, is the
[`keyframe_rectsl_scene`](agent_transcripts.md#keyframe_rectsl_scene) transcript.

### Seeing what it decided

A blend that stepped looks exactly like a blend that is not working, so the plan is the thing to
read. `plan.describe()` is the text above; `display(plan)` renders the same breakdown as a table of
sites with each one's midpoint:

```diffstatic_runner {data-lang=kotlin screenshot="assets/keyframer_examples/code_blend_plan.png" capture="box" open-outputs="true" wait="1.0" wait-output="true" wait-output-kind="display" w="760" timeout="120" embed=true name="keyframer-code-blend-plan" alt="a table headed stacksl, RUNTIME to RUNTIME, 3 moving of 3 paired sites, with columns site, left, right and at t=0.5: number 3.0 to 8.0 at 5.5, number 0.15 to 0.45 at 0.3, vector [1.0,0.55,0.2] to [0.2,0.5,1.0] at [0.6,0.525,0.6], and a collapsed runtime program row"}
val warm = "uv 3.0 * fbm 0.15 + [1.0,0.55,0.2] *"
val cool = "uv 8.0 * fbm 0.45 + [0.2,0.5,1.0] *"

val plan = planStackSLCodeBlend(warm, cool, CodeBlendOptions(mode = CodeBlendMode.RUNTIME))
display(plan)
```

`scope.codeBlendPlans(a, b)` returns a plan per code slot for a pair
of keys, and the [keyframe collection browser](#browsing-saved-keys)'s **Code blend** button does that for the
two keys you have selected there.

The whole feature is a runnable starting point:
[`keyframe_code_blend`](agent_transcripts.md#keyframe_code_blend) blends two looks, renders the
runtime program at five values of the push constant, and compares both ends against the keyframe they are supposed to be.

## Where to go next

- [Values over time](interpolants_examples.md#keyframes-morphing-a-whole-parameter-state-including-code)
  — blending two keys, including code values that step rather than smear.
- [Sweeping saved keyframes overnight](keyframe_autosweep.md) — treat a directory of saved keys
  as a space and let `KeyframeSweep` render blends of them you never tried, each beside the key
  that produced it.

??? aside "Agents: test coverage"
    [`dev_docs/KEYFRAMER_COVERAGE.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/KEYFRAMER_COVERAGE.md) has the public surface of `keyframer.kt` against its ledger, and
    the calls a headless test cannot reach.

## Ordered groups: one rule for a whole look

An [`OrderedKeyframeGroup`](reference/graphics.md#orderedkeyframegroup-kt-orderedkeyframegroup) makes one key describe a whole ordered collection. A lane can be a
constant, such as `0.2`, or a source-backed function of the member's zero-based index:

```diffstatic {data-lang=kotlin}
val cooling = sourceBlock { screenNo: Int ->
    0.1 + 0.04 * screenNo
}
```

Use the flat lambda form, with its parameter type. Field retains both the callable and its source.
A saved key stores the expression and its owning box, so reopening it does not turn the rule into
eight unrelated sliders. Constants remain ordinary numbers.

```diffstatic {data-lang=kotlin}
val group = OrderedKeyframeGroup(
    count = { 8 },
    sourceBoxId = thisBox.id,
) { resolved ->
    // This callback receives every validated value together.
    println(resolved.values("cooling"))
}.lane("cooling", initial = 0.0) { it in 0.0..1.0 }

val quiet = group.capture()
group["cooling"] = cooling
val wave = group.capture()
val saved = FileManager.current().path("%document/keys/cooling-wave")
wave.save(saved)

group.apply(group.scope.loadKey(saved))
group.apply(group.blend(quiet, wave) { index -> index / 7.0 })
```

The group uses the ordinary `KeyframeScope` store, versions and keyframe browser. Apply evaluates
all lanes at all member indices, checks finite values and lane domains, then invokes the one commit
callback. A rule that fails at index 7 leaves the previous working rules untouched. Put coupled
checks in `group.validate { resolved -> ... }`. The commit callback should only install already
validated data; it must not throw after partially writing the sketch.

Blending mixes the **outputs** of two rules at each member. The programs can be completely
different. `group.scope.interpolate(a, b, t)` uses this pointwise interpretation for registered
group lanes, while ordinary code lanes retain their existing code-blend semantics.

For a travelling transition, call [`OrderedKeyframeGroup.transition`](reference/graphics.md#orderedkeyframegroup-kt--orderedkeyframegroup--transition) from a control loop with elapsed seconds:

```diffstatic {data-lang=kotlin}
val key = group.transition(
    quiet,
    wave,
    seconds = elapsed,
    durationSeconds = 1.5,
    staggerSeconds = 0.12,
)
group.apply(key)
```

Each member starts `index * staggerSeconds` later. Zero duration gives staggered cuts. Intermediate
rules remain saveable, including a transition held halfway through. Their progress samples retain
the group size at capture; adding members to a sampled rule requires rebuilding that rule.

Hydrate saved expressions during setup or on a control thread. A restored function compiles once;
subsequent calls reuse it. Inherited `prop` and `@exported` accessors stay dynamic. Unexported local
variables are not durable captures: put those values in the expression or an inherited property.
Rules evaluate when applied, rather than running an implicit animation loop of their own.

Open the [ordered-group starting point](agent_transcripts.md#ordered_group_keyframes) to try saving
and restoring rules, changing inherited properties and saving a midpoint. It also shows what happens
when a value is invalid. `video_three` uses the same API for whole-carousel looks; its single
decoder's speed remains a separate global lane.

## API reference

Implementation and parameter details for the helpers used above:

- [`CodeBlendOptions`](reference/graphics.md#keyframecodeblend-kt-codeblendoptions)
- [`KeyframeScope.codeBlendPlans`](reference/graphics.md#keyframer-kt--keyframescope--codeblendplans)
- [`FileManager.current`](reference/data.md#filemanager-kt--filemanager--current)
- [`OrderedKeyframeGroup.apply`](reference/graphics.md#orderedkeyframegroup-kt--orderedkeyframegroup--apply)
- [`OrderedKeyframeGroup.blend`](reference/graphics.md#orderedkeyframegroup-kt--orderedkeyframegroup--blend)
