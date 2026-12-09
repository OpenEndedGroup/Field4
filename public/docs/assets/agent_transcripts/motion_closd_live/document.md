# Field Document: motion_closd_live

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. CLoSD — intention and interference

<!-- field-box id="motion_closd_live" index="0" -->

```edn [field-box id="motion_closd_live" role="properties"]
{"id" "motion_closd_live" "index" 0 "name" "CLoSD — intention and interference" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "CLoSD — intention and interference" "_tombstone" false "frame" #afield/rect [80.0 80.0 600.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "motion_closd_live_code_.kt" "lines" 167 "characters" 8764 "sha256" "5fbbc661181f8b46eb2c5bc88c044194b6a92f49b294ba09ad946ed131a8192a"}]}
```

```kotlin [field-property box="motion_closd_live" name="code" path="motion_closd_live_code_.kt"]
import afield.animation.mocap.*
import java.nio.file.Files
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.milliseconds
import org.json.JSONObject

val actions = ArrayBlockingQueue<String>(8)
val prompt = AtomicReference("A person walks forward.")
val bodyName = AtomicReference("L_Ankle")
val stiffnessValue = AtomicReference(150.0)
val dampingValue = AtomicReference(15.0)
val cap = AtomicReference(150.0)
val breakable = AtomicBoolean(false)
val playing = AtomicBoolean(true)
val follow = AtomicBoolean(true)
val halfLife = AtomicReference(.4)
val anchorSpeed = AtomicReference(0.0)
val notice = AtomicReference("Opening CLoSD…")
lateinit var stiffnessControl: ControlValueHandle<Double>
lateinit var dampingControl: ControlValueHandle<Double>
lateinit var forceControl: ControlValueHandle<Double>
fun action(name: String, down: Boolean) {
    if (down && !actions.offer(name)) notice.set("Controls queue full")
}

controlGroup(columns = 2) {
    stringInput("Intention", initialValue = prompt.get()) { prompt.set(it) }
    button("Apply intention") { action("prompt", it) }
    stringInput("Rigid body", initialValue = "L_Ankle") { bodyName.set(it) }
    button("Attach at current body position") { action("attach", it) }
    stiffnessControl = slider("Stiffness N/m", 0.0, 16000.0, initialValue = 150.0) { stiffnessValue.set(it) }
    dampingControl = slider("Damping N s/m", 0.0, 300.0, initialValue = 15.0) { dampingValue.set(it) }
    forceControl = slider("Force cap N", 1.0, 4000.0, initialValue = 150.0) { cap.set(it) }
    button("Update tether parameters") { action("update", it) }
    button("Drag — gentle tether") { action("drag", it) }
    button("Resist — strong tether") { action("resist", it) }
    checkbox("Break after demanded 1200 N persists for 0.1 s", initialValue = false) { breakable.set(it) }
    button("Release") { action("detach", it) }
    slider("Moving anchor +X m/s", -.5, .5, initialValue = 0.0) { anchorSpeed.set(it) }
    button("Move anchor +X 0.1 m") { action("move", it) }
    button("Torso impulse +X, 10 N s") { action("impulse", it) }
    button("Reset character") { action("reset", it) }
    checkbox("Follow body", initialValue = true) { follow.set(it) }
    slider("Follow half-life seconds", .05, 2.0, initialValue = .4) { halfLife.set(it) }
    checkbox("Advance simulation", initialValue = true) { playing.set(it) }
}

frames {
    // Longer observation window; stock fall/termination logic and executed feedback remain enabled.
    val worker = CLoSD.openAsync(MotionProcessConfig(overrides = ["env.episode_length=1800"])).awaitMotion()
    worker.use { dancer ->
        val root = "motion-recordings".path
        Files.createDirectories(root)
        val recording = root.resolve("closd-${System.currentTimeMillis()}.f4motion")
        dancer.record(recording, JSONObject().put("backend", "closd").put("capabilities", dancer.capabilities.details))
        dancer.prompt(prompt.get())
        dancer.advance(.1).awaitMotion()
        var tether: MotionTether? = null
        var pending: CompletableFuture<MotionUpdate>? = null
        var displayTime = dancer.latest!!.time
        var lastWall = AnimationClock.nowSeconds()
        var lastEvent = dancer.telemetry.lastEvent
        notice.set(
            "Ready · Drag attaches a gentle spring; Resist attaches a strong capped spring. Neither is an exact pin.",
        )
        while (true) {
            val now = AnimationClock.nowSeconds()
            if (playing.get()) displayTime += (now - lastWall).coerceAtMost(.1)
            lastWall = now
            if (pending?.isDone == true) {
                pending.get()
                pending = null
            }
            if (dancer.telemetry.lastEvent != lastEvent) {
                lastEvent = dancer.telemetry.lastEvent
                notice.set(lastEvent)
            }
            var command = actions.poll()
            while (command != null) {
                try {
                    when (command) {
                        "prompt" -> dancer.prompt(prompt.get())
                        "drag",
                        "resist",
                        "attach" -> {
                            if (command != "attach") {
                                val strong = command == "resist"
                                stiffnessValue.set(if (strong) 8000.0 else 150.0)
                                dampingValue.set(if (strong) 120.0 else 15.0)
                                cap.set(if (strong) 2500.0 else 150.0)
                                stiffnessControl.set(stiffnessValue.get())
                                dampingControl.set(dampingValue.get())
                                forceControl.set(cap.get())
                            }
                            tether?.release()
                            tether = dancer.body(bodyName.get()).tether("tether") {
                                this.stiffness = stiffnessValue.get()
                                this.damping = dampingValue.get()
                                maxForce = cap.get()
                                ramp = 200.milliseconds
                                velocity = vec(anchorSpeed.get(), 0, 0)
                                if (breakable.get()) breakAbove(1200.0)
                            }
                        }
                        "update" -> {
                            val t = tether ?: kotlin.error("Attach a body first")
                            check(t.observation?.active != false) { "${t.observation?.reason}: attach again" }
                            t.tune {
                                this.stiffness = stiffnessValue.get()
                                this.damping = dampingValue.get()
                                maxForce = cap.get()
                                velocity = vec(anchorSpeed.get(), 0, 0)
                                if (breakable.get()) breakAbove(1200.0) else unbreakable()
                            }
                        }
                        "move" -> {
                            val t = tether ?: kotlin.error("Attach a body first")
                            val a = t.observation?.anchor ?: t.parameters.anchor
                            t.moveTo(vec(a[0] + .1, a[1], a[2]), vec(anchorSpeed.get(), 0, 0))
                        }
                        "detach" -> tether?.release()
                        "impulse" -> dancer.body("Torso").impulse(vec(10, 0, 0))
                        "reset" -> dancer.reset(dancer.editableTime)
                    }
                    notice.set("$command · next editable time ${dancer.editableTime.f2} s")
                } catch (e: Exception) {
                    notice.set(e.message ?: e.toString())
                }
                command = actions.poll()
            }
            if (playing.get() && pending == null && dancer.editableTime < displayTime + .1) pending = dancer.advance(.1)
            dancer.buffer.sample(displayTime)?.let { sample ->
                val observed = tether?.observation
                showMotion(
                    sample.frame,
                    dancer.skeleton,
                    overlays = observed?.overlays() ?: emptyList(),
                    follow = follow.get(),
                    followHalfLife = halfLife.get(),
                )
                val connection = when {
                    tether == null -> "Detached"
                    observed == null -> "Waiting for physics — enable Advance simulation"
                    !observed.active -> "${observed.reason} — attach again to resume the tether"
                    else ->
                        "${observed.body}: ${(observed.stretchMetres*100).f1} cm stretch · " +
                            "${observed.forceN.f0} / ${observed.maxForce.f0} N" +
                            if (observed.saturated) " · FORCE CAPPED" else ""
                }
                markdown(
                    "status",
                    "${notice.get()}\n\n**$connection**\n\n" +
                        "White: executed body · cyan: reference · red: anchor/spring · amber: submitted force (scaled). " +
                        "${sample.frame.time.f2} s · episode ${sample.frame.episode} · lag ${sample.lagSeconds.f3} s. " +
                        "Resets release attachments. Force and power are mechanical quantities, not muscular effort. Recording $recording",
                )
            }
            dancer.failure?.let { throw it }
            displayOpen("motion")
            displayOpen("status")
            delay(16)
        }
    }
}
```

