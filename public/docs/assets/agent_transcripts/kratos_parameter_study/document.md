# Field Document: kratos_parameter_study

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Kratos parameter study

<!-- field-box id="kratos_study" index="0" -->

```edn [field-box id="kratos_study" role="properties"]
{"id" "kratos_study" "index" 0 "name" "Kratos parameter study" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Kratos parameter study" "_tombstone" false "frame" #afield/rect [60.0 60.0 400.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "kratos_study_code_.kt" "lines" 303 "characters" 13669 "sha256" "f8c995c61cd0497c9c065f2590ebdfd30c329c0b2d5948e97d45261cab522dd5"}]}
```

```kotlin [field-property box="kratos_study" name="code" path="kratos_study_code_.kt"]
import afield.geometry.solid.manifold.ManifoldLibrary
import afield.simulation.kratos.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

val probePoint = SimulationProbe("arm", 0.30, 0.0, 0.0)
val sourcePower = 100.0 // W/m³
val boundaryTemperature = 293.15 // K
val bounds = SimulationBounds(-1.0, -1.0, -1.0, 1.0, 1.0, 1.0)
val resolution = 12
val targetTemperature = 294.15 // K: one kelvin above the skin

fun makeBody(armEnd: Double): SimulationCSG = SimulationCSG(
    "body",
    SimulationBox("base", SimulationBounds(-0.73, -0.63, -0.52, 0.23, 0.53, 0.62)),
    SimulationBox("arm", SimulationBounds(-0.13, -0.32, -0.42, armEnd, 0.33, 0.42)),
)

fun makeStudy(
    worker: KratosSession,
    target: Double,
    onSample: (StudySample) -> Unit,
): KratosStudy<KratosStudyDemo.Design> {
    val space = StudySpace(
        KratosStudyDemo.Design(),
        StudyVariable("arm end", 0.35..0.85, "m") { design, value -> design.copy(armEnd = value) },
        StudyVariable("conductivity", 0.8..6.0, "w per m k") { design, value -> design.copy(conductivity = value) },
    )
    return KratosStudy(
        session = worker,
        space = space,
        objectiveName = "miss from ${target.f2} k",
        goal = StudyGoal.MINIMISE,
        plan = { design ->
            StudyCase(
                parameters = ThermalParameters(
                    conductivity = design.conductivity,
                    source = sourcePower,
                    boundaryTemperature = boundaryTemperature,
                ),
                geometry = makeBody(design.armEnd),
            )
        },
        // An unsupported probe is infeasible, rather than an apparently perfect zero.
        measure = { _, result -> result.sample(probePoint).value?.let { abs(it - target) } },
        metrics = mapOf(
            "probe" to { _, result -> result.sample(probePoint).value ?: Double.NaN },
            "peak" to { _, result -> result.range("temperature").second },
        ),
        onSample = onSample,
    )
}

/*
Launch (Alt-R), then press "Sweep the grid".
Install once: uv sync --project optional/kratos --frozen
  (or, where Kratos has no wheels: podman build --platform linux/amd64
   -t field-kratos:10.4.0 optional/kratos)

The question: WHICH ARM LENGTH AND WHICH CONDUCTIVITY PUT THE TARGET
TEMPERATURE AT ONE POINT INSIDE THE PART?

Stationary conduction gives T = Tb + (q/k)*phi(shape), so the answer is a
curve k* = q*phi(arm)/(T-Tb) through the design plane — the dark valley in
the heat map. Nothing here knows that; the sweep measures it.
*/

val settings = AtomicReference([7.0, targetTemperature])
val action = AtomicReference("")
val done = AtomicInteger(0)
val cancelling = AtomicReference(false)
fun change(index: Int, value: Double) {
    settings.updateAndGet { old -> old.mapIndexed { i, v -> if (i == index) value else v } }
}
controlGroup("controls") {
    slider("Grid points per axis", min = 3.0, max = 13.0, step = 2.0, initialValue = 7.0) { change(0, it) }
    slider(
        "Target temperature (K)",
        min = 293.7,
        max = 294.6,
        step = 0.05,
        initialValue = targetTemperature,
    ) {
        change(1, it)
    }
    button("Sweep the grid") { if (it) action.set("grid") }
    button("Search instead") { if (it) action.set("search") }
    button("Cancel") { if (it) action.set("cancel") }
}
displayOpen("controls")

/*
Status text uses a Markdown card so headings, emphasis and colours follow the current theme.
*/
fun status(text: String) {
    markdown("status", text.trimIndent(), width = 800)
}
// One of the two shapes a press can return. A named holder rather than a Pair of two
// nullables, so the branch that consumes it reads as what it is.
class StudyOutcome(
    val landscape: StudyLandscape?,
    val optimisation: StudyOptimisation<KratosStudyDemo.Design>?,
    val winningField: SimulationResult?,
)

status("Starting the optional worker…")

frames {
    if (!ManifoldLibrary.isAvailable) {
        status("Manifold unavailable: ${mdEscape(ManifoldLibrary.describe())}")
        return@frames
    }
    val probing = Kratos.probeAny()
    while (!probing.isDone) frame()
    val availability = probing.get()
    if (!availability.available) {
        status(
            "Worker unavailable: ${mdEscape(availability.capability)}\n\n${mdEscape(Kratos.howToInstall(availability.config))}",
        )
        return@frames
    }
    val config = availability.config
    val opening = KratosSession.openAsync(
        bounds,
        resolution,
        config,
    )
    var session: KratosSession? = null
    var progress: ProgressReporter? = null
    try {
        while (!opening.isDone) frame()
        val worker = opening.get()
        session = worker

        // One study object for the whole session, so its cache survives every press:
        // re-running an overlapping grid re-solves only the points it has not seen.
        var target = settings.get()[1]
        var study = makeStudy(worker, target) {
            done.incrementAndGet()
            // Throwing from the progress callback aborts the sweep — that is what
            // Cancel does, rather than poisoning one point with a null result.
            if (cancelling.get()) throw java.util.concurrent.CancellationException("cancelled")
        }
        var running: CompletableFuture<StudyOutcome>? = null
        var expected = 0
        var resultText = "Press **Sweep the grid**. Each point is one Kratos solve."
        var previous = ""

        while (true) {
            val values = settings.get()
            val command = action.getAndSet("")

            // Changing the target creates a fresh study cache; the worker and
            // background domain are reused.
            if (values[1] != target && running == null) {
                target = values[1]
                study = makeStudy(worker, target) {
                    done.incrementAndGet()
                    if (cancelling.get()) throw java.util.concurrent.CancellationException("cancelled")
                }
            }

            if (command == "cancel" && running != null) {
                cancelling.set(true)
                resultText = "Cancelling after the solve in flight…"
            } else if ((command == "grid" || command == "search") && running == null) {
                val n = values[0].toInt()
                cancelling.set(false)
                done.set(0)
                expected = if (command == "grid") n * n else 2 * (n * n / 2).coerceAtLeast(4)

                progress = progressReporter(if (command == "grid") "Kratos grid" else "Kratos search")
                progress?.update(0L, expected.toLong())
                val active = study
                running = CompletableFuture.supplyAsync<StudyOutcome> {
                    val landscape = if (command == "grid") active.grid(n, n) else null
                    val optimisation =
                        if (command == "search") active.optimise((n * n / 2).coerceAtLeast(4), seed = 7L) else null
                    if (cancelling.get()) throw java.util.concurrent.CancellationException("cancelled")
                    val winner = landscape?.best ?: optimisation?.best
                    // Re-solving the winner also belongs on this worker, never on the Runloop.
                    val field = winner?.let { active.resultAt(it.coordinates) }
                    if (cancelling.get()) throw java.util.concurrent.CancellationException("cancelled")
                    StudyOutcome(landscape, optimisation, field)
                }
                resultText = "Solving $expected designs on one background grid…"
            }

            if (running != null) progress?.update(done.get().toLong(), expected.toLong())
            val pending = running
            if (pending != null && pending.isDone) {
                running = null
                try {
                    val outcome = pending.get()
                    val landscape = outcome.landscape
                    val optimisation = outcome.optimisation
                    val figure =
                        if (landscape != null)
                            KratosStudyFigure.landscape(
                                landscape,
                                optimisation,
                                width = 860,
                                height = 540,
                                scale = ColourScale.STRETCHED,
                            )
                        else KratosStudyFigure.convergence(optimisation!!, null, 860, 420)
                    display("landscape", figure)
                    displayOpen("landscape")

                    val winner = landscape?.best ?: optimisation?.best
                    if (winner == null) {
                        resultText = "Every design was infeasible."
                    } else {
                        val design = study.designAt(winner.coordinates)
                        // The other half of what a study owes: not only "this design is
                        // best" but here it is, and here is what it does.
                        val field = requireNotNull(outcome.winningField)
                        showMeshGrid(
                            "Winning body · drag to orbit" to makeBody(design.armEnd).surface(),
                            channel = "geometry",
                            cellWidth = 380,
                            view = MeshView(yawDegrees = -28.0, pitchDegrees = 18.0, wireframe = false),
                        )
                        showMeshGrid(
                            "Its temperature, mid-plane" to field.sliceMesh(samples = 110),
                            channel = "slice",
                            cellWidth = 380,
                            renderer = MeshRenderer.CPU,
                            view = MeshView(yawDegrees = 0.0, pitchDegrees = 0.0, wireframe = false),
                        )
                        displayOpen("geometry")
                        displayOpen("slice")
                        val probe = winner.metrics["probe"] ?: Double.NaN
                        // Recover phi(shape) from the measured sample, then solve T = Tb + q*phi/k for k.
                        val response = (probe - boundaryTemperature) * design.conductivity / sourcePower
                        val predicted =
                            if (probe.isFinite()) sourcePower * response / (target - boundaryTemperature) else null
                        val peak = winner.metrics["peak"] ?: Double.NaN
                        resultText =
                            """
                            ### Best design

                            - Arm ${design.armEnd.f3} m · conductivity ${design.conductivity.f3} W/(m K)
                            - Probe ${probe.f4} K · asked for ${target.f2} K · miss ${(winner.objective ?: Double.NaN).f4} K
                            - Peak in the part ${peak.f4} K
                            - Closed form says this arm wants k = ${if (predicted == null) "?" else predicted.f3} W/(m K)
                            - ${study.solveCount} solves · ${study.cacheHits} served from cache · mean ${study.meanSolveMs.f0} ms""".trimIndent() +
                                (landscape?.let { "\n- ${it.feasible.size}/${it.samples.size} feasible" } ?: "") +
                                (optimisation?.let {
                                    "\n\n${mdEscape(it.run.summary())}" +
                                        (it.control?.let { c -> "\n\n${mdEscape(c.summary())}" } ?: "")
                                } ?: "")
                    }
                } catch (failure: Exception) {
                    val why = failure.cause?.message ?: failure.message
                    resultText =
                        if (why != null && why.contains("cancelled"))
                            "Cancelled after ${done.get()} solves. Nothing solved was lost — " +
                                "press Sweep again and the cache serves it."
                        else "Sweep failed: ${mdEscape(why)}"
                } finally {
                    progress?.finish()
                    progress = null
                }
                cancelling.set(false)
            }

            val text =
                """
                **${mdEscape(worker.state)}** · ${mdEscape(worker.formulation)}

                Background ${mdEscape(worker.domain.id)} · builds ${worker.domain.buildCount} · ${worker.domain.nodeCount} nodes · ${worker.domain.cellCount} tetrahedra

                Asking for ${values[1].f2} K at (${probePoint.x}, ${probePoint.y}, ${probePoint.z}) m

                $resultText

                *Dark is close. Every arm length is a reclassification of the same grid — builds stays 1 however many designs you solve.*
            """
            if (text != previous) {
                status(text)
                previous = text
            }
            frame()
        }
    } catch (cancelled: java.util.concurrent.CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        status(
            """
            Worker unavailable: ${mdEscape(failure.cause?.message ?: failure.message)}

            Install with `uv sync --project optional/kratos --frozen`, or build
            the container image where Kratos publishes no wheel, then launch again.
        """,
        )
    } finally {
        cancelling.set(true)
        progress?.finish()
        if (session != null) session!!.close() else opening.thenAccept { it.close() }
    }
}
```

