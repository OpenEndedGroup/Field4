# Field Document: optimal_transport_exact

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. exact vs BSP-OT, frames

<!-- field-box id="0e0a0000-0000-0000-0000-000000000001" index="0" -->

### Narrative

From `code`

A lit sphere and a five-petalled flower, each stippled into 6000 dots, then flown from one to the
other: on the top row by the exact matching, on the bottom row by BSP-OT.

```edn [field-box id="0e0a0000-0000-0000-0000-000000000001" role="properties"]
{"id" "0e0a0000-0000-0000-0000-000000000001" "index" 0 "name" "exact vs BSP-OT, frames" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "exact vs BSP-OT, frames" "_tombstone" false "frame" #afield/rect [0.0 0.0 220.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "0e0a0000-0000-0000-0000-000000000001_code_.kt" "lines" 67 "characters" 2946 "sha256" "3f6df6670fa4f6bee4e4db199f9c0be29362e172f4483b56889cc9325f172ad3"}]}
```

```kotlin [field-property box="0e0a0000-0000-0000-0000-000000000001" name="code" path="0e0a0000-0000-0000-0000-000000000001_code_.kt"]
// A lit sphere and a five-petalled flower, each stippled into 6000 dots, then flown from one to the
// other: on the top row by the exact matching, on the bottom row by BSP-OT.
val size = 360
fun picture(tone: (Double, Double) -> Double) =
    Img.generate(size, size) { x, y -> tone(x / (size / 2.0) - 1, y / (size / 2.0) - 1).toFloat() }

val sphere = picture { x, y ->
    val r2 = (x * x + y * y) / 0.8
    if (r2 < 1) 0.05 + 0.95 * max(0.0, -0.5 * x - 0.6 * y + 0.6 * sqrt(1 - r2)) else 1.0
}
val flower = picture { x, y ->
    val r = sqrt(x * x + y * y)
    val edge = 0.5 + 0.38 * cos(5 * atan2(y, x))
    if (r < edge) 0.1 + 0.8 * r / edge else 1.0
}
val from = sphere.stipple(6000, iterations = 12, invert = true)
val to = flower.stipple(6000, iterations = 12, invert = true)

val exact = matchPointsExact(from, to)
val bsp = matchPoints(from, to)
println("BSP-OT: ${(bsp.squaredCost / 6000).f2} mean squared travel")
println(
    "exact:  ${exact.meanSquaredDistance.f2}, at most ${exact.gap.f6} above the best possible, in ${exact.millis.f0} ms",
)

// Each dot is coloured by where it starts, by angle around the sphere's centre, so a dot that
// crosses its neighbours' paths shows up as a fleck of the wrong colour.
fun hue(p: Vec2) = okhsl(atan2(p.y - size / 2.0, p.x - size / 2.0) * 180 / PI + 360, 0.9, 0.68)
val times = [0.0, 0.2, 0.4, 0.6, 0.8, 1.0]
val width = times.size * size
val pixels = IntArray(width * 2 * size) { 0xff14161c.toInt() }
fun draw(partner: IntArray, left: Int, top: Int, t: Double) {
    for (i in from.indices) {
        val a = from[i]
        val b = to[partner[i]]
        val x = (a.x + (b.x - a.x) * t).toInt()
        val y = (a.y + (b.y - a.y) * t).toInt()
        val c = hue(a)
        val argb =
            (0xff shl 24) or
                ((c.x * 255).toInt().coerceIn(0, 255) shl 16) or
                ((c.y * 255).toInt().coerceIn(0, 255) shl 8) or
                (c.z * 255).toInt().coerceIn(0, 255)
        for (dy in 0..2) for (dx in 0..2) {
            val px = x + dx
            val py = y + dy
            if (px in 0 until size && py in 0 until size) pixels[(top + py) * width + left + px] = argb
        }
    }
}
// the morph left to right, exact matching on the top row, BSP-OT on the bottom
times.forEachIndexed { k, t ->
    draw(exact.targetOfSource, k * size, 0, t)
    draw(bsp.targetOfSource, k * size, size, t)
}
showImage(pixels, width, 2 * size, channel = "morph")

// The certificate as the repair goes: the most each phase's assignment can exceed the optimum,
// relative to its cost. Phase 0 is the BSP-OT start, measured against the final dual bound.
val gaps = listOf((exact.startCost - exact.dualBound) / exact.dualBound) + exact.phases.map { it.gap / it.primal }
showSignals(
    "log₁₀ relative gap" to gaps.map { log10(max(it, 1e-16)) },
    x = gaps.indices.toList(),
    channel = "gap",
    xTitle = "ε phase (0 is the BSP-OT start)",
    height = 220,
)
```

## 2. flight, launch me

<!-- field-box id="0e0a0000-0000-0000-0000-000000000002" index="1" -->

### Narrative

From `code`

Launch it (Alt-R). The same sphere and flower as the first box, flown back and forth for ever:
exact matching on the left, BSP-OT on the right. Watch the left stay evenly spaced all the way.

```edn [field-box id="0e0a0000-0000-0000-0000-000000000002" role="properties"]
{"id" "0e0a0000-0000-0000-0000-000000000002" "index" 1 "name" "flight, launch me" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "flight, launch me" "_tombstone" false "frame" #afield/rect [0.0 100.0 220.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "0e0a0000-0000-0000-0000-000000000002_code_.kt" "lines" 56 "characters" 2323 "sha256" "33c9f0369e420418b4f892a7a908fb8af25d6fdbf49265e06179b26a349e5fb9"}]}
```

```kotlin [field-property box="0e0a0000-0000-0000-0000-000000000002" name="code" path="0e0a0000-0000-0000-0000-000000000002_code_.kt"]
// Launch it (Alt-R). The same sphere and flower as the first box, flown back and forth for ever:
// exact matching on the left, BSP-OT on the right. Watch the left stay evenly spaced all the way.
val size = 360
fun picture(tone: (Double, Double) -> Double) =
    Img.generate(size, size) { x, y -> tone(x / (size / 2.0) - 1, y / (size / 2.0) - 1).toFloat() }

val sphere = picture { x, y ->
    val r2 = (x * x + y * y) / 0.8
    if (r2 < 1) 0.05 + 0.95 * max(0.0, -0.5 * x - 0.6 * y + 0.6 * sqrt(1 - r2)) else 1.0
}
val flower = picture { x, y ->
    val r = sqrt(x * x + y * y)
    val edge = 0.5 + 0.38 * cos(5 * atan2(y, x))
    if (r < edge) 0.1 + 0.8 * r / edge else 1.0
}
val from = sphere.stipple(6000, iterations = 12, invert = true)
val to = flower.stipple(6000, iterations = 12, invert = true)

val exact = matchPointsExact(from, to)
val bsp = matchPoints(from, to)
println("BSP-OT: ${(bsp.squaredCost / 6000).f2} mean squared travel")
println(
    "exact:  ${exact.meanSquaredDistance.f2}, at most ${exact.gap.f6} above the best possible, in ${exact.millis.f0} ms",
)

// Each dot is coloured by where it starts, by angle around the sphere's centre, so a dot that
// crosses its neighbours' paths shows up as a fleck of the wrong colour.
fun hue(p: Vec2) = okhsl(atan2(p.y - size / 2.0, p.x - size / 2.0) * 180 / PI + 360, 0.9, 0.68)
val pixels = IntArray(2 * size * size)
fun draw(partner: IntArray, left: Int, t: Double) {
    for (i in from.indices) {
        val a = from[i]
        val b = to[partner[i]]
        val x = (a.x + (b.x - a.x) * t).toInt()
        val y = (a.y + (b.y - a.y) * t).toInt()
        val c = hue(a)
        val argb =
            (0xff shl 24) or
                ((c.x * 255).toInt().coerceIn(0, 255) shl 16) or
                ((c.y * 255).toInt().coerceIn(0, 255) shl 8) or
                (c.z * 255).toInt().coerceIn(0, 255)
        for (dy in 0..1) for (dx in 0..1) {
            val px = x + dx
            val py = y + dy
            if (px in 0 until size && py in 0 until size) pixels[py * 2 * size + left + px] = argb
        }
    }
}
var frame = 0
loop {
    val t = (1 - cos(frame++ * 0.02)) / 2
    pixels.fill(0xff14161c.toInt())
    draw(exact.targetOfSource, 0, t)
    draw(bsp.targetOfSource, size, t)
    showImage(pixels, 2 * size, size, channel = "flight")
}
```

