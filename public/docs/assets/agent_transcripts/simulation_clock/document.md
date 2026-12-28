# Field Document: simulation_clock

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 1. Simulation — launch / stop

<!-- field-box id="simulation_owner" index="0" -->

```edn [field-box id="simulation_owner" role="properties"]
{"id" "simulation_owner" "index" 0 "name" "1. Simulation — launch / stop" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1. Simulation — launch / stop" "_tombstone" false "frame" #afield/rect [80.0 100.0 360.0 115.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "simulation_owner_code_.kt" "lines" 90 "characters" 3691 "sha256" "053fdfaabe5f16ce710a315946b0478a7ad5cc14ab2e746fd09316bff0f2f532"}]}
```

```kotlin [field-property box="simulation_owner" name="code" path="simulation_owner_code_.kt"]
import kotlinx.coroutines.*

// Use the ordinary box launch/stop controls. No simulation service is left running.
// Exported for the replay assertion after Stop has cleaned up both children.
prop<Int>(simulationCleanup)
val runId = System.nanoTime()
var phase = 0.0
var pulse = 0.0
var checksum = 0.0
var childrenStopped = 0
val reuse = true
var points = Array(2048) { vec(0f, 0f, 0f) }
frames {
    val budget = frameProfile("Playground", targetFps = 60.0, allocationKiB = 128.0)
    try {
        withSimulationClock {
            // Both waits use simulation time: sleep takes seconds, delay takes milliseconds.
            launch(CoroutineName("Orbit")) {
                try {
                    while (isActive) {
                        phase += 0.045
                        sleep(stepSeconds)
                    }
                } finally {
                    childrenStopped++
                }
            }
            launch(CoroutineName("Pulse")) {
                try {
                    while (isActive) {
                        pulse = 1.0
                        delay(120)
                        pulse = 0.0
                        delay(350)
                    }
                } finally {
                    childrenStopped++
                }
            }
            runCurrent()
            var last = AnimationClock.nowSeconds()
            while (frame()) {
                budget.beginFrame()
                val now = AnimationClock.nowSeconds()
                budget.measure("Simulation") { advance((now - last).coerceAtLeast(0.0)) }
                last = now
                // Profiling workload: compare updating existing vectors with allocating new ones.
                // The sine loop adds deliberate CPU work so the budget is easy to inspect.
                budget.measure("Vectors") {
                    if (reuse) for (i in points.indices) points[i].set(i.toFloat(), phase.toFloat(), 0f)
                    else points = Array(points.size) { vec(it.toFloat(), phase.toFloat(), 0f) }
                    repeat(12000) { checksum += sin(it.toDouble()) }
                }
                // Orbit moves the blue dot round the ellipse; Pulse swells the centre.
                val status = LineCaption(
                    "simulation ${time.f2} s · $pendingTimers timers",
                    20.0,
                    236.0,
                    size = 14.0,
                    color = vec(0.67, 0.67, 0.67, 1.0),
                )
                val ring = fline { circle(200.0, 125.0, 110.0) }
                val orbit = ring.scale(vec(1.0, 70 / 110.0), vec(200.0, 125.0))
                orbit.color = vec(0.27, 0.27, 0.27, 1.0)
                orbit.caption = status
                val dot = fline {
                    circle(200 + 110 * cos(phase), 125 + 70 * sin(phase), 12.0)
                    filled = true
                    stroked = false
                    color = vec(0.28, 0.79, 1.0, 1.0)
                }
                val centre = fline {
                    circle(200.0, 125.0, 8 + 18 * pulse)
                    filled = true
                    stroked = false
                    color = vec(0.87, 0.87, 0.87, 1.0)
                }
                lines(orbit, dot, centre, channel = "main", framing = LinesFraming.fixed(0.0, 0.0, 420.0, 270.0))
            }
        }
    } finally {
        budget.close()
        display(
            "status",
            """<div id="simulation-clock-status" data-run="$runId">$childrenStopped children cleaned up</div>""",
        )
        simulationCleanup = childrenStopped
        println("SIMULATION_STOPPED: $childrenStopped children cleaned up")
    }
}
```

## 2. 2. Record and explore

<!-- field-box id="simulation_capture" index="1" -->

```edn [field-box id="simulation_capture" role="properties"]
{"id" "simulation_capture" "index" 1 "name" "2. Record and explore" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2. Record and explore" "_tombstone" false "frame" #afield/rect [550.0 100.0 360.0 115.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "simulation_capture_code_.kt" "lines" 3 "characters" 280 "sha256" "cd09ee4e36f84408134ebf5043a37f66a80653af6e505d8dea18186a16a63643"}]}
```

```kotlin [field-property box="simulation_capture" name="code" path="simulation_capture_code_.kt"]
CoroutineProfiles.request(thisBox.inside.filename, CoroutineProfileRequest("start", 3.0, stacks = true))
thisBox.inBrowser("window.showProfilingTimeline(); document.getElementById('profile-tab-frames').click()")
println("Recording frames, scopes and named simulation coroutines")
```

