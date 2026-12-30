# Field Probes: instrumenting shaders

A compute shader that updates a million particles has no `println` and no stack
trace, so it is hard to tell what its numbers look like. Are the speeds finite?
Is anything NaN? What are the spread, the median and the tail?

Field has two **probes** for this. Each is a line in a shader that records a
value, plus a setup call on the box that reads a summary of those values back.
They differ in where the statistics are computed:

| Property | **`fieldProbe`** — CPU read-back probe | **`fieldStats`** — GPU stats probe |
|---|---|---|
| Where stats are computed | exact aggregates on the GPU; histogram / mean / percentiles on the **CPU** from a sample | **entirely on the GPU** (parallel reduction) |
| What comes back to the CPU | a reservoir sample of raw values + exact min/max/counts | a handful of scalars per channel (optional) |
| Front-end output | a live histogram + summary **card** | numbers (you render them however you like) |
| Best for | *seeing* a distribution while you develop | *feeding stats back into the shader*, or many channels cheaply |
| Cost | a read-back per snapshot (throttled, off-thread) | one extra compute dispatch; read-back optional |

To see which lines of a shader run at all, and how often, you need neither:
[Which lines ran](#which-lines-ran) counts them in the editor.

Both probes are wired the same way. Call one setup function on the box, add
`{% property "…" %}` to the shader, and call the recording function wherever the
value is in scope. Field resolves the include, allocates the buffers and reads
them back, so there are no descriptor sets or SSBOs to set up by hand.

The example throughout is a compute-shader particle system: a swirl of
particles moved by a simple force field, drawn as soft quads. The value
recorded is each particle's speed.

---

## `fieldProbe`, the CPU read-back probe

`fieldProbe` is the one to use while developing. It samples values on the GPU,
pulls a representative sample back to the CPU, and shows a live card: a
histogram with summary figures above it, coloured by whether each rose or fell
since the last snapshot, as in the video below. First, the particle system it
instruments.

### The particle system we instrument

The compute shader reads each particle from one `buffer_reference` buffer,
rotates and mixes its position by a slowly-advancing angle (`something`, driven
from Kotlin), and writes the result (keeping its size in `.w`) into a
second buffer. The vertex shader expands six vertices per particle into a
camera-facing quad; the fragment shader draws a soft dot. This is the ordinary
two-module (compute + draw) pattern from
[Field 4 Graphics](afield_four_graphics.md). The only probe-specific lines
are the include and the single `fieldProbe(length(delta))` call, which records
how far each particle moved this step. [GPU State](gpu_state.md#watching-it-without-reading-it-back)
puts the same probe on a simulation whose particles keep their velocity on the card.

```diffstatic {data-lang=glsl}
#version 450
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 64) in;

layout(std430, buffer_reference) buffer inData {
    vec4 a[];
};
layout(std430, buffer_reference) buffer outData {
    vec4 a[];
};

layout(push_constant) uniform dat {
    inData inData;
    outData outData;
    float something; // a slowly-advancing angle, set from Kotlin
    uint particleCount; // valid entries; the final workgroup can include padding
} pc;

{% property "fieldProbe" %}

void main() {
    uint idx = gl_GlobalInvocationID.x;
    if (idx >= pc.particleCount) return;

    vec4 seed = pc.inData.a[idx];
    float phaseZ = pc.something * seed.z;
    float phaseW = pc.something * seed.w;
    // Only the y cosine uses the slow phase; the other three trigonometric terms do not.
    float slowPhaseZ = phaseZ * 0.03;
    vec2 moved = vec2(
    seed.x * cos(phaseZ) + seed.y * sin(phaseW),
    -seed.x * sin(phaseW) + seed.y * cos(slowPhaseZ)
    );
    pc.outData.a[idx] = vec4(moved, seed.zw); // Carry seed and size unchanged.

    // Distance moved this step, rather than distance per second.
    vec2 delta = moved - seed.xy;
    fieldProbe(length(delta)); // <-- the only instrumentation
}
```

The Kotlin that drives it lives in two boxes, a compute box and a draw
box, both children of a renderer box that owns the `Window`. The compute box
allocates the two GPU buffers, seeds one with random particles, publishes the
output buffer as `outputPositions`, and turns the probe on with
`fieldProbeHere(...)` and `.display("probe")`:

```diffstatic {data-lang=kotlin}
// --- compute box -------------------------------------------------
var module = computeModuleHere {}
var m = ComputeMesh()
module += "step" to m
renderer += "compute" to module

val N = 100000
var inData = defaultBuffer { size = N.vec4s }.buffer
var outData = defaultBuffer { size = N.vec4s }.buffer
m.inData = { inData }
m.outData = { outData }
var x = 0.0
m.particleCount = { N }
m.something = {
    x += 0.01
    x.f
} // the advancing angle

// Turn the CPU probe on: keep 4096 live samples and show the card.
fieldProbeHere(samples = 4096).display("probe")
displayOpen("probe") // start the card expanded, not collapsed

prop<FrameBufferGroup>(outputPositions) = outData // publish for the draw box
m.x = (N + 63) / 64
m.y = 1
m.z = 1
inData.write { for (i in 0 until N) put(vec(Math.random(), Math.random(), Math.random(), Math.random())) }
```

```diffstatic {data-lang=kotlin}
// --- draw box (child of the compute box) -------------------------
var module = moduleHere { primitiveType = triangles }
var m = Mesh()
module += "mesh" to m
renderer += "draw" to module

val N = 100000
m.inData = {
    outputPositions
} // read the published buffer
m.aspectRatio = { window.width / window.height.toFloat() }
m.set(N * 2 * 3, 0) {}
```

Launched together, the three boxes draw a slowly-turning galaxy of 100 000 soft
quads:

```diffstatic_runner {data-lang=kotlin screenshot="assets/field_probes/particles-galaxy.png" capture="native-window" native-wait-frames="150" embed=true hidden=true force=true timeout="120" duration="0" name="field-probes-galaxy" alt="100k soft-quad particles drawn as a glowing galaxy" macro-file="../../dev_docs/agents/transcripts/threebox.yaml" capture-box="tb_renderer"}
// Built and launched from dev_docs/agents/transcripts/threebox.yaml
// (renderer + compute + draw). See the code blocks above.
```

The picture does not show what the particle speeds are. The probe's card, on
the compute box's `probe` channel, does. `ShaderFieldProbe.maxDisplayHz` limits
it to 5 updates a second by default, rather than one per rendered frame:

```diffstatic_runner {data-lang=kotlin video="assets/field_probes/fieldprobe-card.mp4" capture="box" open-outputs=true wait-output=true wait-output-kind=display wait-output-channel=probe embed=true hidden=true force=true timeout="180" duration="6" fps="10" restart-target=false name="field-probes-card" alt="live fieldProbe histogram and summary card" macro-file="../../dev_docs/agents/transcripts/threebox.yaml" capture-box="tb_compute"}
// The "probe" display channel on the compute box, recorded live while the
// galaxy above animates. Same transcript: threebox.yaml.
```

### GLSL side

Add the include once, then call `fieldProbe(...)` wherever the value is in scope.
The include defines overloads for scalars, vectors, and their integer forms:

```diffstatic {data-lang=glsl}
{% property "fieldProbe" %}

void fieldProbe(float value);
void fieldProbe(int value);
void fieldProbe(uint value);
void fieldProbe(vec2 value);
void fieldProbe(vec3 value);
void fieldProbe(vec4 value);
void fieldProbe(ivec2 value);
void fieldProbe(ivec3 value);
void fieldProbe(ivec4 value);
void fieldProbe(uvec2 value);
void fieldProbe(uvec3 value);
void fieldProbe(uvec4 value);
```

Each call keeps exact, lock-free counts in one std430
buffer: it increments an invocation counter, tracks accepted / finite / NaN / Inf /
non-zero counts, and folds per-component min and max with `atomicMin` / `atomicMax`
over an order-preserving `uint` encoding of the float. Raw values are captured by
**reservoir sampling** (a hash of the invocation ordinal decides which slot to
overwrite once the reservoir is full), so the CPU receives an unbiased sample of
the whole population rather than just the first *N* invocations. The first probed
type wins for the frame; mixing `fieldProbe(float)` and `fieldProbe(vec3)` in the
same pass is counted as a type mismatch rather than silently averaged.

### Kotlin side

`Box.fieldProbeHere(...)` creates (or reuses) the probe on the box and returns it
for further configuration:

```diffstatic {data-lang=kotlin}
fun Box.fieldProbeHere(
    samples: Int = 1024, // reservoir size pulled back to the CPU
    binding: Int = 63, // SSBO binding for FieldProbeBuffer
    descriptorSet: Int = 0,
    enabled: Boolean = true,
    ordinalRange: UIntRange? = null, // probe only a slice of invocations
): ShaderFieldProbe
```

The returned `ShaderFieldProbe` has chained setters and a few controls:

```diffstatic {data-lang=kotlin}
val probe = fieldProbeHere(samples = 4096).display("probe")

// tuning knobs
probe.maxDisplayHz = 12.0 // throttle card refreshes (default 5 Hz)
probe.ordinalRange(0u until 1000u) // restrict which invocations are sampled
probe.configure(samples = 256) // reconfigure live

// When finished: probe.deregister()    // stop and close the display channel

// pull the latest result without a display channel
val snap: FieldProbeSnapshot? = probe.readLatest()

// Optional alternative to polling: receive each snapshot on the read-back thread.
// probe.onSnapshot { snapshot -> println(snapshot.scalarSummary()) }
```

`display(channel)` pushes the rendered HTML card to that output channel on the
box; `onSnapshot { }` hands you the raw `FieldProbeSnapshot` on the read-back
thread if you would rather build your own UI or drive control logic. Read-back
always happens off the render thread, so a slow front end never stalls the GPU.
`maxDisplayHz` limits how often the card is sent. `maxReadHz` limits the
GPU-to-CPU read for every kind of probe; left unset, a display-only probe reads at
`maxDisplayHz` and one with `onSnapshot` or `readLatest()` reads every frame.

### The snapshot

Every read-back produces an immutable `FieldProbeSnapshot`. The counts and
`exactMin` / `exactMax` are exact GPU aggregates over *all* invocations; the
percentiles, histogram, and summary are computed on the CPU from the reservoir
sample:

```diffstatic {data-lang=kotlin}
data class FieldProbeSnapshot(
    val dimensions: Int, // 1=scalar, 2=vec2, 3=vec3, 4=vec4
    val invocationCount: Long, // total fieldProbe(...) calls
    val acceptedCount: Long, // within ordinalRange and matching type
    val finiteCount: Long, // non-NaN, non-Inf
    val sampleCount: Int, // reservoir samples actually returned
    val nanCount: Long,
    val infCount: Long,
    val nonZeroCount: Long,
    val typeMismatchCount: Long,
    val exactMin: DoubleArray, // per component, exact over all invocations
    val exactMax: DoubleArray,
    val samples: List<Vec4>,
)

// derived, on demand:
snap.anyNaN
snap.anyInf
snap.anyNonZero
snap.percentile(0.95) // from the sample
snap.scalarValues()
snap.scalarSummary()
snap.vec3Summary()
snap.summaryHtml(previous = last) // the card (histogram + chips)
```

`summaryHtml(previous)` is what `display(...)` calls internally; passing the
previous snapshot is what colours each figure by whether it rose or fell.

---

## `fieldStats`, the GPU stats probe

`fieldStats` computes the statistics on the GPU and never brings raw samples
back. Each recording call combines values across its subgroup, and a follow-up
compute pass combines those partial results into exact per-channel statistics
(count, mean, variance, min, max, sum) plus a quantile sketch. To build the sketch, Field takes
about `8 × sketchSize` values, sorts them, and takes `sketchSize` evenly spaced values as centroids.
It chooses which invocations to sample by hashing their IDs, so a steady set of values gives you
a steady sketch. At the default size of 256, the quartiles are about a percentile point out.
The results stay in a buffer that other shaders can read, which the CPU probe
cannot offer: a shader can react to the statistics without a trip through the
CPU.

### Kotlin side

[`fieldStatsHere`](reference/graphics.md#shaders-kt--fieldstatshere) returns a
[`ShaderFieldStats`](reference/graphics.md#fieldstats-kt-shaderfieldstats).

```diffstatic {data-lang=kotlin}
fun Box.fieldStatsHere(
    channels: Int = 1, // independent distributions (1..64)
    sketchSize: Int = 256, // quantile-sketch resolution (pow2, 16..256)
    maxPartials: Int = 65_536,
    descriptorSet: Int = 0,
    partialBinding: Int = 61,
    resultBinding: Int = 62,
    stateSlots: Int = 8, // GPU-side smoothed/EMA slots
    maxGraphicsValues: Int = 1 shl 20, // values a channel may take from vertex/fragment/mesh/task shaders a frame
): ShaderFieldStats
```

Read results back on the CPU per channel, or don't, if only the shader consumes
them (set `stats.cpuSnapshotsEnabled = false` to skip the read-back entirely):

```diffstatic {data-lang=kotlin}
val stats = fieldStatsHere(channels = 1)
// ... run the dispatch ...

val s = stats.read(0) // blocking exact read of channel 0

s.mean
s.standardDeviation
s.min
s.max
s.finiteCount
s.quantile(0.5) // median from the GPU sketch
s.cdf(1.0) // fraction of samples <= 1.0

// Alternative: use the most recent asynchronous snapshot when one is available.
stats.latest(0)?.let { recent ->
    println("Latest async mean: ${recent.mean}")
}
```

```diffstatic {data-lang=kotlin}
data class FieldScalarStatsSnapshot(
    val calls: Long,
    val finiteCount: Long,
    val invalidCount: Long,
    val nonZeroCount: Long,
    val min: Double,
    val max: Double,
    val mean: Double,
    val variance: Double,
    val sum: Double,
    val sumSquares: Double,
    val standardDeviation: Double,
    val droppedPartials: Long, // >0 means raise maxPartials
    val centroids: List<Pair<Double, Double>>, // (value, weight) sketch
) {
    fun quantile(q: Double): Double

    fun cdf(value: Double): Double
}
```

### GLSL side: recording

The include adds the recorder. One shader invocation per particle calls it; the
helper combines values across the subgroup and writes one partial record per
subgroup, which keeps atomic operations few:

```diffstatic {data-lang=glsl}
{% property "fieldStats" %}

void fieldStatsRecord(uint channel, float value);
void fieldStatsRecord(int channel, float value);
void fieldStatsRecordVec4(uint firstChannel, vec4 value); // 4 consecutive channels
```

```diffstatic {data-lang=glsl}
// in main(), after computing the new velocity:
fieldStatsRecord(0u, length(vel));
```

A vertex, fragment, mesh or task shader can record too, with the same calls. Those stages cannot
rely on subgroup operations, so there the recorder appends each value to a buffer with one atomic,
and Field resets the block before the render pass and, after it, runs a compute pass that folds the
values in. A channel takes up to `maxGraphicsValues` values a frame that way; the smoothing slots
(`fieldStatsSmoothedMean`, `fieldStatsSmoothedQuantile`) are configured only from a compute shader.

### GLSL side: reading on the GPU

The same include, in any shader, also has query helpers that read the results
of the previous frame. This is how a statistic feeds back into rendering: for
example, colouring each particle by its speed relative to the live median, with
no trip through the CPU:

```diffstatic {data-lang=glsl}
FieldScalarStats fieldStatsRead(uint channel); // .mean .min .max .finiteCount ...
float fieldStatsQuantile(uint channel, float q); // e.g. median = q 0.5
float fieldStatsCdf(uint channel, float value);
float fieldStatsSmoothedMean(uint slot, uint channel, float halfLife);
float fieldStatsSmoothedQuantile(uint slot, uint channel, float q, float halfLife);
float fieldStatsRank(uint channel, float value); // 0..1, a binary search: cheap per invocation
float fieldStatsQuantileFast(uint channel, float q); // interpolate neighbouring centroids
float fieldStatsZScore(uint channel, float value); // (value - mean) / standard deviation
```

`fieldStatsQuantile` and `fieldStatsCdf` walk the whole sketch, which is fine once per frame and
expensive once per particle. For a query on every particle, `fieldStatsRank` estimates the fraction
of values below a given value, and `fieldStatsQuantileFast` finds the value at a given quantile.
Both find how many centroids are filled and treat them as equally weighted, which they nearly are.
Rank then uses a binary search through their sorted values, while the fast quantile interpolates
between two neighbours. In StackSL you can do this with single words such as `rank` and `.>p75`: see
[Population statistics](stacksl_examples.md#population-statistics).

`fieldStatsSmoothedMean` and `fieldStatsSmoothedQuantile` use the GPU-side
state slots (`stateSlots`) to keep an exponentially-smoothed value across frames (a
`halfLife` in frames), so a statistic that feeds back into the sim does not
flicker frame to frame.

A shader in a different box from the one recording, which only reads the stats, binds them as a consumer with `useFieldStats`:

```diffstatic {data-lang=kotlin}
val stats = producerBox.fieldStatsHere(channels = 1)
consumerBox.useFieldStats(stats) // include "fieldStats" now resolves as a reader
```

### Reading it back on the CPU

If you do want the numbers in Kotlin (for logging, tests, or a custom readout),
the read-back is a few numbers per channel, not an array of samples.
The box below runs a compute step under `fieldStats` and shows channel 0 as a table.
Put this shader in the box's **compute** property before running its Kotlin. It uses its
own position and velocity buffers, and records each particle's speed in world units per second:

```diffstatic {data-lang=glsl}
#version 450
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 64) in;
layout(std430, buffer_reference) buffer Positions {
    vec4 a[];
};
layout(std430, buffer_reference) buffer Velocities {
    vec4 a[];
};
layout(push_constant) uniform Step {
    Positions positions;
    Velocities velocities;
    float dt; // seconds per step
    uint particleCount;
} pc;
{% property "fieldStats" %}

void main() {
    uint i = gl_GlobalInvocationID.x;
    if (i >= pc.particleCount) return;
    vec4 p = pc.positions.a[i];
    vec3 acceleration = vec3(-p.y, p.x, 0.0) * 0.15 - p.xyz * 0.03;
    vec3 velocity = (pc.velocities.a[i].xyz + acceleration * pc.dt) * 0.995;
    pc.positions.a[i] = vec4(p.xyz + velocity * pc.dt, p.w);
    pc.velocities.a[i] = vec4(velocity, 0.0);
    fieldStatsRecord(0u, length(velocity));
}
```

```diffstatic {data-lang=kotlin}
// Requires the matching compute property above and an inherited renderer.
val N = 16384

val stats = fieldStatsHere(channels = 1)

val positions = defaultBuffer { size = N.vec4s }.buffer
val velocities = defaultBuffer { size = N.vec4s }.buffer
positions.write {
    for (i in 0 until N) {
        val a = Math.random() * Math.PI * 2.0
        val r = 0.15 + 0.75 * Math.random()
        put(vec(Math.cos(a) * r, Math.sin(a) * r, 0.0, 1.0))
    }
}
velocities.write { for (i in 0 until N) put(vec(0.0, 0.0, 0.0, 0.0)) }

val compute = computeModuleHere {}
val step = ComputeMesh()
compute += "step" to step
renderer += "compute" to compute
// Reflected push-constant members resolve once the mesh is attached to its module.
step.positions = { positions }
step.velocities = { velocities }
step.dt = { 0.016f }
step.particleCount = { N }
step.x = (N + 63) / 64
step.y = 1
step.z = 1

// show the GPU-computed aggregates as a small table
frames {
    while (true) {
        stats.latest(0)?.let { s ->
            :::fold render the aggregates as a small table
            markdown(
                "stats",
                """
                #### speed — channel 0 (GPU)

                | n | mean | σ | min | median | max |
                |---|------|---|-----|--------|-----|
                | ${s.finiteCount} | ${s.mean.f4} | ${s.standardDeviation.f4} | ${s.min.f4} | ${s.quantile(0.5).f4} | ${s.max.f4} |
            """,
            )
            :::endfold
        }
        frame()
    }
}
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/field_probes/stats_readback.png" capture="box" open-outputs=true wait="2" timeout="240" padding="12" embed=true hidden=true name="field-probes-stats-readback" alt="The box's stats output: speed, channel 0, computed on the GPU, as one table row of n, mean, sigma, min, median and max over 16384 particles" macro-file="../../dev_docs/agents/transcripts/docs_capture/field_stats_readback.yaml" capture-box="fs_readback"}
// The transcript launches a renderer and this box beneath it, with the compute shader above in its compute property.
```

---

## Choosing between them

- Use `fieldProbe` to see what a shader is producing. The histogram shows an
  unfamiliar distribution at a glance, and because it is drawn from a sample you
  see its shape (skew, modes, outliers), not only its mean and spread.
- Use `fieldStats` when the statistic has a job to do: feeding back into a
  shader, driving adaptive control, or watching many channels where pulling
  samples back for each would be wasteful. Its read-back is cheap enough to
  leave on, and can be turned off entirely.

They work together. A common pattern is to keep `fieldStats` on permanently for the
control loop and switch on `fieldProbe` only while you are looking.

## Which lines ran

Field can count how often each line of a shader runs and print the count beside the line. Open the box's
`fragment`, `vertex`, `compute`, `task` or `mesh` property in the editor, press ++f1++ and choose
**Toggle Live Line Heat**. Nothing in the shader changes, and the same command turns it off.

This shader draws a ring of stones standing in water, by walking a ray from each pixel until it meets something:

```diffstatic_runner {data-lang=glsl screenshot="assets/field_probes/line-counts.png" capture="editor" property="fragment" execution="launch" outputs="none" line-heat=true wait="3" timeout="240" clip="0,528,842,556" embed=true hidden=true name="shader-line-counts" alt="A GLSL distance function in the editor. A grey number after each line says how often one frame reached it: tens of millions for most of the function, and fewer for the lines inside the first two ifs. The line inside the third if has no number and its code is grey" macro-file="../../dev_docs/agents/transcripts/shader_line_counts.yaml" run-box="slc_stones" capture-box="slc_stones"}
// The transcript launches a renderer and the box whose fragment property is shown.
```

The number after a line is how many times the last frame reached it, across every pixel. The colours behind the line
numbers compare lines with each other: red is the busiest, and blue is ten thousand times quieter or more. Hover over a
line to read the count as a share of the pixels, or as so many times for each.

The counts stay as you edit. A line you have changed has none until you run the shader again with ++alt+enter++.

A line that has not been reached is grey. Two lintels are meant to be missing from this ring and only one is, and the
grey line is why: `atan` runs from −π to π, so the gaps are numbered from −5 to 4, and `gap == FALLEN` asks for the
sixth. Lines with nothing to run, such as declarations and closing braces, are left as they are.

### Which pixels reached a line

Put the cursor on a line of a fragment shader, press ++f1++ and choose **Light Pixels Reaching This Line**. The
picture dims, and the pixels that ran the line glow. Choose it again on the same line to put the picture back.

Here are the rays that used up their 45 steps and gave up. They are the ones that pass close to an edge, where the
distance to the stone is small and so is every step:

```diffstatic_runner {data-lang=kotlin screenshot="assets/field_probes/line-pixels.png" capture="native-window" wait="3" timeout="240" embed=true hidden=true execution="launch" max-width="1200" name="shader-line-pixels" alt="The ring of stones, dimmed. A thin bright orange outline runs round every stone and lintel and round their reflections in the water, and fills the narrow gaps between them" macro-file="../../dev_docs/agents/transcripts/shader_line_counts.yaml" run-box="slc_pixels" capture-box="slc_renderer"}
// The transcript's "which pixels, from code" box lights the line `return GAVE_UP`.
```

A box can light a line too. This one made the picture. `named("the stones")` is the box that draws the ring, and
`reloadShader` makes its shader again, this time with counting on:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/shader_line_counts.yaml" box="slc_pixels"}
// The code of the transcript's "which pixels, from code" box.
```

[Open the stones](agent_transcripts.md#shader_line_counts) to try both. The line `return t; // inside a stone` should
never run. Light the hundred or so pixels that do reach it.

### Counting from a box

Take any whole number. Halve it if it is even; triple it and add one if it is odd; repeat until it reaches 1. Over every
number up to 65,536, how many times does each of the two happen? This compute shader works through all of them, one number
to an invocation. It is the box's `compute` property:

```diffstatic {data-lang=glsl transcript-text="../../dev_docs/agents/transcripts/shader_line_counts.yaml" box="slc_sum" property="compute"}
// The compute property of the transcript's "a sum you can check" box.
```

The box's `code` works out the same answer in Kotlin, where `numbers` is 65,536. `halved` goes up where the shader runs
`n = n / 2u`, and `tripled` where it runs `n = 3u * n + 1u`:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/shader_line_counts.yaml" box="slc_sum" from="var halved" until="fun reached"}
// The loop in the same box's code.
```

The shader has no counters of its own. Earlier in `code`, before the box makes its module, [`shaderLineCountsHere()`](reference/graphics.md#shaderlinecounts-kt--shaderlinecountshere)
returns a [`ShaderLineCounts`](reference/graphics.md#shaderlinecounts-kt-shaderlinecounts) for that box. Each frame then runs 1,024 groups of 64 invocations, one for each number:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/shader_line_counts.yaml" box="slc_sum" until="// the same, one"}
// The start of the same box's code.
```

[`counts.count(line, "compute")`](reference/graphics.md#shaderlinecounts-kt--shaderlinecounts--count) is how many times the last frame reached a line. The end of `code` finds each line by its
text and puts both answers in a table:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/shader_line_counts.yaml" box="slc_sum" from="fun reached"}
// The end of the same box's code.
```

The first row is the halving line beside `halved`, and the second is the tripling line beside `tripled`:

```diffstatic_runner {data-lang=kotlin screenshot="assets/field_probes/line-sum.png" capture="box" open-outputs=true wait="3" wait-output=true wait-output-kind=display wait-output-channel=counts timeout="240" padding="12" embed=true hidden=true execution="launch" name="shader-line-sum" alt="A table with a row for each arm of the shader's if. The shader reached the halving line 4521797 times each frame and the tripling line 2241899 times, and Kotlin counted the same" macro-file="../../dev_docs/agents/transcripts/shader_line_counts.yaml" run-box="slc_sum" capture-box="slc_sum"}
// The transcript's "a sum you can check" box.
```

[`counts.lines("fragment")`](reference/graphics.md#shaderlinecounts-kt--shaderlinecounts--lines) has every line of a stage with its count, [`counts.runs("fragment")`](reference/graphics.md#shaderlinecounts-kt--shaderlinecounts--runs) is how many pixels ran it,
and `shaderLineCountsHere(highlights = true)` with [`counts.highlight(line)`](reference/graphics.md#shaderlinecounts-kt--shaderlinecounts--highlight) lights pixels.
`shaderLineCountsHere(LineCounting.HIT_OR_MISS)` records only whether a line was reached, and
`shaderLineCountsHere(LineCounting.OFF)` stops counting the next time the box makes its module.

### What a count means

- **Pixels, not quads.** A GPU shades pixels in two-by-two blocks, and runs the shader for a block's missing corners to work
  out derivatives. Those extra runs are not counted.
- **Hidden surfaces.** A pixel that something nearer has already covered is not counted. If the shader discards, writes
  depth or writes to a buffer or image, the depth test comes after it, so covered pixels do run and are counted. Hover over
  line 1 to see whether this shader is one of those.
- **Partly run lines.** In `a > b ? x : y`, or a condition with `&&`, only some of the line may run. The number is for the
  part that ran most, and the hover says when a part never did. A `for` line is counted once more than its body for each
  time the loop finishes by its own test.
- **Included text.** Counts for a shader you include with `{% property "…" %}` appear when you open that box's property, summed
  over the boxes that use it.
- **What is not counted.** Slang shaders and ray tracing pipelines are not, nor is a shader that uses `__LINE__`.

Counting takes time only while it is on: with it off, the GPU runs exactly the code it did before. A ray march at
1024 × 1024 that took 1.9 ms on an Apple laptop took 2.8 ms counted, and 2.6 ms when it recorded only hit or miss. Turn
it off before you time a shader.

For the lines of a box's Kotlin, the same command works on the `code` property:
[Which lines ran](visualizers.md#which-lines-ran). The idea of counting shader lines this way came from
[a talk on shader code coverage in Slang](https://www.youtube.com/watch?v=EKS-P41mt-k).

## Close the loop on a distribution

Suppose you're thresholding a signal and the whole input gets brighter. You could move the
threshold, but what if the range of values has narrowed too? Measure several quantiles at once
and let the controller learn how its offset and span controls move them.

[Open the feedback starting point](agent_transcripts.md#adaptive_distribution_feedback).
Run **Calibrate a distribution with feedback**. The box uses a deterministic
stream of 128 samples so you can see what the controller does without a renderer.
At observation 180, the input shifts and its span narrows. **Fixed**
and **Loop** receive the same input. The error plot shows the RMS distance of
the measured 10th, 30th, 50th, 70th and 90th percentiles from a uniform
distribution on `[0, 1]`. Lower values mean a closer match. With the default
input shift, the feedback trace overshoots before recovering. Over the final
60 observations, its mean error is 0.0193, compared with 0.1845 for fixed controls.

```diffstatic_runner {data-lang=kotlin screenshot="assets/field_probes/adaptive-feedback.png" capture="box" open-outputs=true wait-output=true wait-output-kind=display wait-output-channel=error embed=true hidden=true timeout="90" name="adaptive-feedback" clip="4,98,647,310" scale="2" alt="The measured quantile error with fixed controls and with feedback, before and after a shift in the input at observation 180" macro-file="../../dev_docs/agents/transcripts/adaptive_distribution_feedback.yaml" capture-box="feedback"}
// The feedback starting point runs the controller against both copies of the same input.
```

Move **Input offset after change** to rerun both traces. Open **correction** to
see the offset and span that actually produced each observation. The loop adds
a small dither to each control to learn which features respond. **Fixed** holds
offset and span correction at zero, giving you a baseline for judging the
feedback loop.

The box queues each command for three observations before it affects the stream.
The controller needs the same count in `observationDelayFrames`. It pairs the
measurement with the command that actually produced it.

```diffstatic {data-lang=kotlin}
val applied = inFlight.removeFirst()
val raw = stream(applied[0], applied[1])
val clipped = raw.count { it < 0.0 || it > 1.0 }.toDouble() / raw.size
val observed = raw.map { it.coerceIn(0.0, 1.0) }.toDoubleArray()
val next = controller.pushSamples(observed, clipRate = clipped)
inFlight.addLast(next.appliedParams)
```

For the same pattern on a shader, record the scalar with `fieldProbe(...)` and
use [`fieldProbeAutoControl`](reference/graphics.md#shaders-kt--fieldprobeautocontrol) to feed
the read-back samples to the controller. In its `apply` callback, write the
next controls into the values your shader reads. Set the delay for the command
and observation cadence in your pipeline. For a feedback rule that can be
written directly in GLSL, [read a quantile on the GPU](#glsl-side-reading-on-the-gpu).

## Performance notes

- **Read-back memory.** Both probes' read-back buffers are allocated as
  **host-cached** (`streamReads()`), which is the memory type CPU reads want on a
  discrete GPU. A host-visible-but-uncached (write-combined) buffer maps fine but
  its CPU reads are very slow. If you build your own read-back buffer, ask for the same: `storage(); streamReads()`.
- **Throttling.** `fieldProbe` reads back off the render thread, at most
  `maxReadHz` times a second when that is set, else `maxDisplayHz` when it only has a `display(...)` channel;
  raising it updates the card more often at the cost of more read-backs. `fieldStats` reads back once per frame
  when `cpuSnapshotsEnabled` is true; set it to `false` when only the GPU consumes
  the results.
- **Reservoir size.** `fieldProbe`'s `samples` is the number of `vec4`s copied
  back per snapshot. A few thousand is plenty for a histogram; there is no benefit
  to sampling the whole population.
- **Dropped partials.** If `fieldStats` reports `droppedPartials > 0`, its partial
  buffer overflowed; raise `maxPartials`.
- **Strobing.** `stats.strobeFrames = 4` records one workgroup in four each frame and publishes
  a new result every four frames, after all four slices are in. That costs about a quarter as much
  to record. `stats.sketchHalfLife` smooths the sketch from one update to the next, and
  `stats.sketchDeadband` lets you ignore changes about the size of sampling noise. You can change
  all three while the box runs. [Settling](stacksl_examples.md#settling-the-sample-the-half-life-and-the-deadband)
  shows what each does to a percentile.
