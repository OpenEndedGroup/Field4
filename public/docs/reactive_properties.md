# Properties that re-run boxes

A parent box can publish a value for the boxes beneath it. With an ordinary `prop`, a child reads
the latest value when you run it. But what if you want the child to update as soon as the value
changes, or want a missing value to run the box that supplies it?

The reactive properties do that for you. Each declares an inherited property, just as
`prop<Int>(bpm)` does; the difference is when Field runs the boxes:

| Declare | What it adds |
| --- | --- |
| `propDown<T>(name)` | Changing the value reruns every box that read it. |
| `propUp<T>(name)` | Reading a value nobody has set yet runs the box that sets it first. |
| `propUpDown<T>(name)` | Both. |

You read and write these just like `prop`. For how Field finds an inherited value, see
[property inheritance](running_code.md#property-inheritance-how-children-see-a-parents-values).

Any of them can be assigned where it is declared, `propDown<Int>(bpm) = 120`. Then you can leave the
type out, `propDown(bpm) = 120`, and Kotlin
[takes it from the value](running_code.md#prop-a-typed-slot-that-children-inherit). Boxes beneath
learn that type when this box first runs, so for `propUp` to run a box that has never run, give it
the type. Any of them also takes
a default for when no box up the graph has a value yet: with `prop<Int>(runs, 0)`, a first
`runs += 1` reads 0 rather than failing. `propUp` runs the supplier first and falls back to the
default only if that still finds nothing.

## A change reruns the boxes that read it

**Tempo** declares `bpm` with `propDown` and sets it:

```diffstatic {data-lang=kotlin}
propDown<Int>(bpm) = 120
```

**Beat** is connected beneath Tempo (select Tempo, then Beat, and press `g`). It reads `bpm` like any
inherited property, and counts its own runs in a box property so we can see them:

```diffstatic_runner {data-lang=kotlin screenshot="assets/reactive_properties/beat.png" capture="box" open-outputs="true" wait="1.5" timeout="180" embed=true name="reactive-props-beat" macro-file="../../dev_docs/agents/transcripts/docs_capture/reactive_props_down.yaml" capture-box="rp_beat" w="560" h="80" alt="Beat's main output, one line: bpm 90: a beat every 666 ms (run 2)"}
prop<Int>(runs, 0)
runs += 1
display("main", "<p>bpm $bpm: a beat every ${60000 / bpm} ms (run $runs)</p>")
```

Both boxes ran once. Then Tempo's code was changed to `propDown<Int>(bpm) = 90` and **only Tempo** was run. Beat
says 90 and "run 2": the change reran it.

What decides who reruns:

- **Only boxes that read the value.** Field records which box read which property from whom (the
  record is kept with the document, in `dependencies.edn`, so it survives a restart). A box beneath
  Tempo that never reads `bpm` is left alone.
- **Only a change.** Assigning the value it already has (by `equals`) reruns nothing.
- **After the writing run.** A change made while Tempo runs waits until that run finishes, and is
  dropped if the run fails. A change made outside a run (a slider, a `frames {}` loop) goes at
  once.
- **In dependency order, once each.** If Beat and a second box both read `bpm`, and a third reads
  from both of them, the third reruns once, after the other two.
- **The writer's declaration decides.** Put `propDown` in the box that sets the value. A child that
  merely reads `bpm` gets the declaration from its parent and needs none of its own.

A value changed every frame reruns its readers every frame. That is what `propDown` promises, but it
is rarely what you want from a `frames {}` loop; keep such values in plain `prop`.

## A control reruns the boxes that read it

A control bound with [`syncToProperty`](visualizers.md) writes into a box property. When that
property is declared with `propDown`, moving the control reruns its readers, the same as an
assignment in code. **Gain** declares `gain` and binds a slider to it:

```diffstatic_runner {data-lang=kotlin screenshot="assets/reactive_properties/gain.png" capture="box" open-outputs="true" wait="1.5" timeout="180" embed=true name="reactive-props-gain" macro-file="../../dev_docs/agents/transcripts/docs_capture/reactive_props_slider.yaml" capture-box="rp_gain" w="560" h="80" alt="The Gain box with its controls panel open: one slider labelled GAIN, at 0.50 on a 0 to 1 track"}
propDown<Double>(gain)
syncToProperty("gain", 0.5, min = 0.0, max = 1.0)
```

**Meter**, beneath it, draws a bar `gain` long:

```diffstatic_runner {data-lang=kotlin screenshot="assets/reactive_properties/meter.png" capture="box" open-outputs="true" wait="1.5" timeout="180" embed=true name="reactive-props-meter" macro-file="../../dev_docs/agents/transcripts/docs_capture/reactive_props_slider_drag.yaml" capture-box="rp_meter" w="560" h="80" alt="Meter's main output after Gain's slider is dragged to the top: a blue bar 300 pixels long, and below it the text gain 1.00"}
val width = (gain * 300).toInt()
display("main", "<div style='width:${width}px;height:14px;background:#4a90d9'></div><p>gain ${gain.f2}</p>")
```

Drag Gain's slider and Meter redraws as you go; there is no need to run Meter yourself.

??? aside "Agents: the slider capture"
    Meter's capture is taken after a real pointer drag of Gain's slider
    (`reactive_props_slider_drag.yaml`), which fails if the slider does not move.
    `ReactivePropsTest.aRawWriteToADeclaredDownPropertyIsAChange` pins the
    control's write as a change.

## Run a rule in FieldML

[Open the mixed-language starting point](agent_transcripts.md#fieldml_reactive_bridge).
Run **Light level**, **Map light to opacity**, then **Compare the values**. After
that, drag **Light level**. The two bars show the Kotlin slider's input and the
opacity that FieldML derived from it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/reactive_properties/fieldml-bridge.png" capture="box" open-outputs=true wait-output=true wait-output-kind=all wait-output-contains="Light 0.500" embed=true hidden=true timeout="90" name="fieldml-reactive-bridge" scale="2" alt="Two bars in the Kotlin display: light level 0.500 from the slider, and mapped opacity 0.325 from FieldML" macro-file="../../dev_docs/agents/transcripts/fieldml_reactive_bridge.yaml" capture-box="exposure_meters"}
// The Kotlin reader after the FieldML rule has published its first result.
```

Kotlin declares a reactive input and binds the control to its property.

```diffstatic {data-lang=kotlin}
propDown<Double>(lightLevel)
syncToProperty("lightLevel", 0.5, min = 0.0, max = 1.0)
```

The FieldML box reads `lightLevel` and publishes `mappedOpacity` as another reactive property.
Try replacing the quadratic rule with a linear one, then drag the slider again.

```diffstatic {data-lang=text}
let measured = propDown "lightLevel" |> hostAsFloat
let mapped = 0.1 + 0.9 * measured * measured
setPropDown "mappedOpacity" mapped
```

**Map light to opacity** has two parents. **Light level** supplies the data.
The **FieldML** parent selects the language for its immediate child. The
Kotlin display is a child of the rule and inherits both properties. Its
`prop<Double>(mappedOpacity)` gives the FieldML result a Kotlin name and type.
See [FieldML source macros](fieldml_host_bridge.md#source-macros) for the
other spellings of inherited and reactive properties.

## A missing value runs its supplier

Suppose you open a document and run a box near the bottom of a chain before the boxes above it.
[`propUp`](reference/workspace.md#reactiveprops-kt--propup) lets that box ask for a value that
has yet to be set. Here **Scale** sets `scale` and counts its runs:

```diffstatic {data-lang=kotlin}
propUp<Double>(scale)
scale = 2.5
prop<Int>(runs, 0)
runs += 1
```

**Plot**, beneath it, also declares `propUp<Double>(scale)`, and only Plot is run:

```diffstatic_runner {data-lang=kotlin screenshot="assets/reactive_properties/plot.png" capture="box" open-outputs="true" wait="1.5" timeout="180" embed=true name="reactive-props-plot" macro-file="../../dev_docs/agents/transcripts/docs_capture/reactive_props_up.yaml" capture-box="rp_plot" w="560" h="80" alt="Plot's output: scale = 2.5 (Scale runs: 1)"}
propUp<Double>(scale)
prop<Int>(runs, 0)
val currentScale = scale
val supplierRuns = named("Scale").runs
markdown("scale = $currentScale (Scale runs: $supplierRuns)")
```

Plot's read of `scale` found nothing, ran Scale *inside the read*, waited for it, and carried on with
2.5. [`named`](reference/workspace.md#stdlib-graph-kt--named) then finds Scale so Plot can report
its run count. In a fresh pair of boxes, try changing `2.5` in Scale to `4.0` before running Plot:
the value changes, but Scale still runs once. A chain unwinds the same way: a leaf that reads from B,
which reads from A, runs B, which runs A, in that order, each once.

- **The reader declares it.** Up is decided by the reading box's declaration. A box that only reads a
  parent's `propUp` value compiles against the parent's declaration even before the parent has run.
- **Which box supplies it.** The box asked, then the box whose declaration the reader inherited,
  then boxes that supplied the name before, then any ancestor whose code declares it, nearest first.
- **A value that is present is just read.** Nothing runs when the walk finds a value.
- **Cycles fail.** If A's read pulls B and B's read needs A, the read fails and the message names
  the cycle.

While a pull runs, other boxes' `frames {}` loops and a native graphics window keep advancing.
A supplier that blocks the thread (`Thread.sleep`, a busy loop) blocks everything for as long as it
blocks.

`propUpDown` is both: a missing value runs its supplier, and a changed one reruns its readers.
`rootPropUp`, `rootPropDown` and `rootPropUpDown` do the same for a document-wide `rootProp` slot,
read and written as `root.name`; the box whose code declares it is the supplier.

## Seeing who reads what

The palette's **Toggle Dependency Layer** draws, over the canvas, one arrow from each box that
supplied a value to each box that read it, labelled with the names that flowed. Here Tempo supplies
`bpm` and `key`; Beat and Harmony, beneath it, read one each; Accent, beneath Beat, reads both:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="720x480" screenshot="assets/reactive_properties/layer.png" macro-file="../../dev_docs/agents/transcripts/docs_capture/reactive_props_layer.yaml" padding="0" wait="0" timeout="180" embed=true hidden=true name="reactive-props-layer" alt="Four boxes on the canvas: Tempo at the top, Beat and Harmony beneath it, Accent beneath Beat. The dependency layer draws an arrow from Tempo to Beat labelled bpm, one from Tempo to Harmony labelled key, and one from Tempo past Beat to Accent labelled with both names; the recent reads are amber, the older blue. The grey connection lines of the box graph run beneath them."}
ui.eval("window.toggleDependencyLayer(); localStorage.setItem('afield.dependencyLayer', '0'); return true")
for (i in 0 until 40) {
    ui.pause(250)
    if ((ui.eval("return window.dependencyLayerState().drawnPaths").toString().toDoubleOrNull() ?: 0.0) >= 3.0) break
}
ui.pause(500)
```

Accent's arrow starts at Tempo, the box that holds the inherited value. An arrow is bright (amber)
for a couple of seconds after a read, solid for a read seen since Field started, and faint and
dashed for one only remembered from an earlier session. A
read that found nothing puts a red `? name` tag on the reader. **Clear Dependency Record** forgets
what the document has recorded.

## Seeing what ran

`ReactiveRuns.recentEvents()` lists every start, end, pull and cascade, in order. Print it from any
box: after the Tempo example it shows Tempo's run, `changed Tempo.bpm by Tempo`, `cascade Beat`, and
Beat's second run; after the Plot example, `pull Scale for Plot.scale` with Scale's whole run
inside Plot's.

To ask *where* a value came from rather than what ran, use [`why`](why.md).

## See also

- [Running code in a box](running_code.md#property-inheritance-how-children-see-a-parents-values):
  `prop`, `rootProp`, and how a child's preamble gathers its parents' declarations.
- [Why does this value resolve here?](why.md): which box supplied a value, and which it shadowed.
- [Controls and `syncToProperty`](visualizers.md).
- [Box output](box_output.md): `display` and output channels.
- The design notes, with every guard and known limit:
  [PROPERTY_DEPENDENCIES.md](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/PROPERTY_DEPENDENCIES.md).

For FieldML boxes, see [the FieldML cheatsheet](fieldml_cheatsheet.md) for the expression
syntax and [the JVM bridge](fieldml_host_bridge.md) for inherited properties and host calls.
