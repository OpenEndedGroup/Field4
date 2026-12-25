package afield.tools.docs

import afield.examples.DemoTranscriptExecSmokeTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **Compiled is not run.** Which documented APIs does CI actually *evaluate*, and which does it only
 * type-check?
 *
 * ## The gap
 *
 * [DemoTranscriptExecSmokeTest] partitions the transcript corpus into three verification levels, and
 * `AgentTranscriptIndexGuard` publishes the middle one on `public/docs/agent_transcripts.md` in as
 * many words: `COMPILE_ONLY("compile", "compiled, not run")`. That is an honest label on an honest
 * mechanism — a transcript that opens a GLFW window has no business spinning a render loop headless
 * at 2am, and compiling its boxes through the real K2 path still catches the unresolved-reference
 * class of defect the harness was built for.
 *
 * What is *not* stated anywhere is the consequence: an API taught on a published page can be "covered"
 * by a green gate that never calls it. A signature change keeps compiling; a behaviour change is
 * invisible. The page keeps teaching it and the build keeps agreeing.
 *
 * ## Why measuring it is the hard part, and why it keeps being got wrong
 *
 * The obvious measurement — *"which documented APIs appear only in `COMPILE_ONLY` transcripts"* —
 * **over-reports by roughly 3×**, and every previous pass at this question that measured one
 * population got a number it could not act on. Measured 2026-08-27 over camelCase call sites
 * ([CALL], see there for why the population is camelCase):
 *
 * ```text
 * camelCase APIs called by the transcript corpus            506
 *   … also named as a call on a published page              421   <- the denominator
 *   … reached by an EXECUTE or KOTLINJS transcript          407
 *   … reached only by a COMPILE_ONLY transcript              14   <- the tempting number
 *   … of those 14, evaluated by a smoke or a jvmTest          9
 *   … evaluated by something, anything, in CI                416   <- what is floored
 *   … evaluated by nothing at all                             5   <- what is ledgered
 * ```
 *
 * The brief that dispatched this work carried the same error in miniature. Its flagship example was
 * `fromContext`: three transcripts demonstrate it, all three are `COMPILE_ONLY`, five published pages
 * teach it, and — the part a transcripts-only scan cannot see —
 * `ContextSearchOrderLedgerSmokeTest.kt:84` evaluates `fromContext<AtomicInteger>()` in live box
 * Kotlin as the FIELD_TEST `examples.context.search-order-ledger`. The example was a false alarm. The
 * *class* of defect it described was real, and it is the remaining entries in [COMPILE_ONLY_REMAINDER].
 *
 * So the union of three exercise populations is the only honest denominator, and this class computes
 * it: `EXECUTE`/`KOTLINJS` transcripts, jvm-main FIELD_TEST smokes, and `jvmTest` sources.
 *
 * ## The shape of the guard
 *
 * A **ledger read in both directions**, in the manner of `ServerSurfaceLedgerTest` and
 * [ImpossibilityClaimContractTest.theAnnotatedPageLedgerIsNeitherShortNorStale], rather than a
 * ceiling on a count:
 *
 * - **Forward.** Everything the scan finds compile-only-and-nothing-else must be declared in
 *   [COMPILE_ONLY_REMAINDER] with a reason. A newly documented API that lands with no evaluator is
 *   therefore red until somebody either evaluates it, writes down why they cannot, or stops
 *   documenting it. That is the default this flips.
 * - **Backward.** Every declared row must still be compile-only. A row that quietly acquired an
 *   evaluator is a *stale ledger entry* and fails here, which is what stops this file becoming a list
 *   of problems that used to exist — the exact degradation `DerivedCountGuard.Derivation.candidates`
 *   argues the backward direction is the only cure for.
 *
 * A ceiling on the remainder was the other option and is worse: 5 is small enough that a ceiling of,
 * say, 8 would let three regressions land silently, and a ceiling of 5 would be a ledger with the
 * names left out.
 *
 * ## What this does not claim
 *
 * That the 407 are *well* exercised. A call site in an EXECUTE transcript proves the call happens, not
 * that anything downstream of it is asserted. This measures reachability of evaluation, which is the
 * property `COMPILE_ONLY` does not have, and nothing stronger. The floors below are on the population
 * so that the measurement cannot collapse to a green tick over nothing — the failure this whole class
 * of guard exists against, and the one it is easiest to commit while building one.
 */
class DocumentedApiEvaluationTest {


    /**
     * `by lazy`, but computed once per test CLASS rather than once per test method: JUnit makes a
     * fresh instance for every @Test, so an instance `lazy` over a whole-tree scan reran that scan for
     * each test. Measured in a landing at load 40: DocumentedApiEvaluationTest 940 s and
     * ServerSurfaceLedgerTest 122 s. Everything cached here is read-only.
     */
    private fun <T> perClass(key: String, compute: () -> T): Lazy<T> = lazy {
        @Suppress("UNCHECKED_CAST")
        PER_CLASS.getOrPut(key) { compute() as Any } as T
    }

    private companion object {
        private val PER_CLASS = java.util.concurrent.ConcurrentHashMap<String, Any>()

        /** A whole identifier: the class the published-page match delimits by. */
        private val IDENTIFIER = Regex("""[\p{L}\p{N}_$]+""")

        /** A name written as a call, as [callersUnder] has always defined one. */
        private val CALLED = Regex("""\b([A-Za-z_][A-Za-z0-9_]*)\s*(?:<[^<>\n]{0,60}>)?\s*[({]""")

        fun identifiers(text: String): Set<String> = IDENTIFIER.findAll(text).mapTo(HashSet()) { it.value }


        /**
         * Floor on the documented APIs the transcript corpus reaches at all. Measured 2026-08-27:
         * **421**.
         *
         * The denominator, floored for the reason [CitationContractTest.MIN_UNIQUE_ANCHORS] is: if
         * the corpus stopped resolving — a moved transcripts directory, a changed yaml shape — every
         * other assertion here would pass over an empty set and read as evidence. 400 rather than 420
         * because retiring one large transcript legitimately moves this by tens; the floor is against
         * collapse, not against drift.
         */
        const val MIN_DOCUMENTED_APIS = 400

        /**
         * Floor on the documented APIs that anything in CI evaluates — the **union** of the three
         * populations, which is what this class prints beside it. Measured 2026-08-27: **416**.
         *
         * Not to be confused with the 407 in the table above, which is the transcript half alone. The
         * nine between them are APIs no EXECUTE transcript reaches and a `FIELD_TEST` smoke or a
         * `jvmTest` does, and they are exactly the population a transcripts-only scan misreports. A
         * floor written against 407 would have been a floor on the wrong number by nine, in the file
         * whose whole subject is floors written against the wrong population.
         *
         * This is the number the class is named after, and the one worth watching: reclassifying a
         * large EXECUTE transcript down to COMPILE_ONLY is a one-line edit in
         * [DemoTranscriptExecSmokeTest] that costs no test its green anywhere else in the tree. Same
         * margin argument as [MIN_DOCUMENTED_APIS].
         */
        const val MIN_EVALUATED_APIS = 380

        /**
         * A call site, restricted to **camelCase** identifiers of five characters or more.
         *
         * The restriction is what makes the census exact rather than indicative, and it is chosen
         * against the obvious alternative. With a plain `\b[a-z]\w+\s*\(` the same scan reports 39
         * compile-only entries, of which `name`, `data`, `list`, `float`, `hash`, `command`,
         * `domain`, `pointer` and `controls` are English words on a documentation page that happen to
         * be followed by a bracket. A census nobody can act on gets ignored, and an ignored census is
         * indistinguishable from no census.
         *
         * camelCase is the right cut because it is Field's own naming convention for the surface
         * these pages teach — `showMesh`, `fromContext`, `renderDirtWav`, `clipEncode`. Single-word
         * APIs (`display`, `prop`, `vec2`) are therefore outside this population and this class does
         * not claim to cover them; that is stated rather than hidden, and it is why the numbers above
         * are labelled *camelCase APIs* and not *APIs*.
         *
         * The optional `<…>` swallows a type argument so `fromContext<Renderer>()` is one call site
         * and not a miss.
         */
        val CALL = Regex("""\b([a-z][a-z0-9]*[A-Z][A-Za-z0-9]{3,})\s*(?:<[^<>\n]{0,60}>)?\s*\(""")

        /** A jvm-main smoke's own registration block — how [evaluatingSmokes] tells a smoke from a file. */
        val FIELD_TEST_ID = Regex("""FIELD_TEST\s*\n\s*id:\s*(\S+)""")

        /**
         * The package this guard and its siblings live in, excluded from every evaluator population.
         *
         * Found the hard way, on the first run: this file's own KDoc contains the phrase
         * `` `clipEncode(` `` — in the sentence *explaining* that `clipEncode` has no evaluator — and
         * that scored as an evaluating jvmTest, so the ledger row reported itself stale. A guard that
         * a documentation guard *mentions* an API is not evidence the API runs, and a guard which
         * counts its own prose as evidence is the failure mode this whole class is named after,
         * reproduced inside the fix for it.
         */
        const val GUARD_PACKAGE_DIR = "/afield/tools/docs/"
    }

    private val root = CitationGuard.repoRoot()

    /**
     * The documented APIs that CI compiles and never runs, each with the reason it is that way.
     *
     * Every row was checked by hand against all three exercise populations before being written here.
     * The reasons are not excuses, and the point of writing them down is that "this needs hardware CI
     * does not have" and "nobody got round to it" look identical in a build log and want completely
     * different responses.
     *
     * It was five on the day the class landed. `clipEncode` came off the same day and is the example
     * worth keeping in mind: `public/docs/onnx.md` teaches it six times, `ClipSmokeTest` already had
     * the text encoder resident and asserted against `ClipText.encodeAll` underneath it, and closing
     * the gap was one line. The lesson is not that the ledger was wrong — it was right — but that a
     * row's reason is worth re-reading, because "the transcript that demonstrates it is COMPILE_ONLY"
     * and "no cheap evaluator exists" are different sentences.
     */
    private val COMPILE_ONLY_REMAINDER: Map<String, String> = mapOf(
        // Both implicit painting starters seed their shader includes with RectSL's generated GLSL.
        // The docs runner dispatches the compute shader for the movie and stills on chain_implicit_painting.md.
        "rectslRect" to "implicit_trails and implicit_painting: signed distance to a rotated bar, evaluated on the Vulkan device",
        "rectslShape0" to "implicit_trails and implicit_painting: the first bar in the generated compute shader, evaluated on the Vulkan device",
        "rectslTrack0" to "implicit_trails and implicit_painting: rotation of the middle bar, evaluated on the Vulkan device",
        // alife_examples.md "Many rules on the GPU" (2026-12-14): both need a running Field, which the
        // jvm-main smoke alife.reaction-diffusion-gpu.smoke does not have; the demo transcript is COMPILE_ONLY
        // because it opens a Window. Both were run by hand in the gpu_reaction_diffusion document.
        "rdControls" to "alife_examples.md; a Box control group (sliders, buttons) that needs a live box output area; run in the gpu_reaction_diffusion document",
        "rdSearch" to "alife_examples.md; a suspend Frames extension that waits on the Runloop's frames, which a jvm-main smoke has no Runloop for; run in the gpu_reaction_diffusion document",
        // multi_gpu.md (2026-12-10): wall_test_card and stereo_particle_wall drive the residency stereo
        // wall, two NVIDIA cards chosen by UUID under X, so both transcripts are COMPILE_ONLY in CI; they
        // were run on that machine, whose docs captures use the residency-wall profile.
        "useX11Display" to "multi_gpu.md wall transcripts; moves Field's native windows to the wall's X screen, which only exists on the residency rig (Linux, X); run there",
        "bypassWindowManager" to "multi_gpu.md wall transcripts; takes an X window out of the window manager, X only; run on the residency rig, where the window covers the wall",
        "glfwHideWindow" to "multi_gpu.md stereo_particle_wall; hides card B's handle window, which the transcript makes on a GPU chosen by UUID; run on the residency rig",
        "pixelBuffer" to "multi_gpu.md stereo_particle_wall; card A's ring of packed eyes, allocated on the wall's card; run on the residency rig",
        "pixelBytes" to "multi_gpu.md stereo_particle_wall; sizes the B-to-A eye mirror of a GpuLink, which needs CUDA and two NVIDIA cards; run on the residency rig",
        "zeroInitialized" to "multi_gpu.md stereo_particle_wall; the history rings on both cards, made by toBuffer(cardA/cardB) on GPUs chosen by UUID; run on the residency rig",
        "readStats" to "nanite_cluster_lod_field transcript; reads counters the task shader writes, so it needs a live Renderer and a GPU with VK_EXT_mesh_shader; the transcript is COMPILE_ONLY and was run on a Linux/NVIDIA host",
        "drawnTriangles" to "nanite_cluster_lod_mesh transcript; ClusterLodView needs a live Renderer for its buffers and window height, so the transcript is COMPILE_ONLY; the cut it counts is ClusterGpu.selected, graded against cutView by ClusterLodTest",
        "meshModuleHere" to "nanite_cluster_lod_mesh transcript; a task/mesh-shader module needs a GPU with VK_EXT_mesh_shader, so the transcript is COMPILE_ONLY in CI; it was run on a Linux/NVIDIA host with the docs runner's linux-nvidia profile",
        "onDown" to "python_cv.md click-to-track (fieldcv_segment_tracking); MouseEvents.onDown registers in CI but its callback needs a physical press on a native render window, which headless CI cannot make; the path after the press (NumpyShared.lines -> field.clicks -> Segment.add) was run in Field",
        "readFlow" to "smoke_flow_topology transcript; reads back a ShaderSmokeSystem frame from a live Renderer, so the transcript is COMPILE_ONLY in CI; its topology box runs in the docs runner, which captures vector-field-smoke on vector_field_topology.md#flow-from-a-simulation",
        "setMaterial" to "path_tracing_subsurface transcript; needs a live PathTracingRenderer on a Vulkan device, so the transcript is COMPILE_ONLY in CI; its slider callbacks call it in a running Field",
        "htmlForImage" to "virtual_shadow_maps transcript; wraps a GPU capture that needs a Vulkan window; the docs.fabricate.virtual-shadows smoke runs the capture it wraps",
        // The editable stereo panel needs an active ImGui context and Vulkan targets. Its canonical
        // transcript is COMPILE_ONLY in CI; verify_vr.py runs the actual controls, ray mapping and
        // texture replacement on the native docs host (vr-native-verification.json).
        "injectPointer" to "imgui_vr_panel.md; pointer injection needs a live ImGui context and texture; native stereo/ray checks exercise the actual callback",
        "sameLine" to "imgui_vr_panel.md; immediate-mode layout runs inside the live texture's ImGui frame, unavailable in headless CI; inspected native panel capture",
        "setNextWindowPos" to "imgui_vr_panel.md; native ImGui window layout requires an active frame; verify_vr.py renders the canonical UI",
        "setNextWindowSize" to "imgui_vr_panel.md; native ImGui window layout requires an active frame; verify_vr.py renders the canonical UI",
        "sliderFloat" to "imgui_vr_panel.md; native ImGui control needs a live frame; default and edited gain values checked in the rendered canonical panel",
        "updateRayHit" to "imgui_vr_panel.md; document-local callback reads stereo controller state and injects its panel hit into live ImGui; native renderer and centre-ray checks run outside headless CI",
        // The explainer talks (2026-11-10): explainer_sound, explainer_cameras and explainer_lights are
        // COMPILE_ONLY because their deck boxes open Electron audience windows and play sound. Their
        // figure boxes are published on explainer_*.md, where the docs runner runs and captures each one.
        "echoGain" to "explainer_sound.md; a helper the echo figure box defines for itself; the deck is COMPILE_ONLY, the docs runner runs the figure",
        "sensorMesh" to "explainer_cameras.md; afield.simulation.optics, drawn by the pinhole_box figure; the deck is COMPILE_ONLY, the docs runner runs the figure",
        "wavelengthColor" to "explainer_cameras.md; afield.simulation.optics, used by the dispersion figure; the deck is COMPILE_ONLY, the docs runner runs the figure",
        "triangleArea" to "explainer_lights.md; used by a Lights figure box; the deck is COMPILE_ONLY, the docs runner runs the figure",
        // presentation_studio.md teaches these for decks, which need the Electron app and an open canvas.
        "arrangeBoxes" to "presentation_studio.md; arranging needs a canvas that has drawn the figures' panels, so only Electron or a browser runs it; PresentationArrangement tests cover the layout",
        "onDrag" to "presentation_studio.md; drag events come from a person dragging a lines figure in a browser or Electron, which CI has no one to do",
        // body_one requires an active Vulkan/OpenXR session and real tracking. Its live
        // linux-wivrn-live captures exercise these paths; BodyGeometryTest covers pure queries.
        "bodyGeometry" to "body_tracking.md; snapshots body/head state from a live OpenXRHmdTarget, unavailable in headless CI; the resulting geometry queries have JVM tests",
        "bodyState" to "body_tracking.md; reads named body estimates from a connected OpenXR runtime; body_one is COMPILE_ONLY and the live headset capture exercises tracking",
        "bodyTrackerCount" to "body_tracking.md; runtime-dependent raw tracker count needs a connected OpenXR session; checked in the live body_one status panel",
        "bodyTrackerPose" to "body_tracking.md; reads a raw tracker pose from the live OpenXR session; exercised by the real headset inspector capture",
        "controllerState" to "body_tracking.md; runtime controller pose/input snapshot needs a connected OpenXR session; body_one compiles in CI and runs in the live capture profile",
        "handState" to "body_tracking.md; hand joint observations require runtime tracking in an active OpenXR session; exercised by body_one on the connected Quest",
        "recenterInspection" to "body_tracking.md; document-local helper reads the live headset heading and updates its inspection offset; body_one is COMPILE_ONLY, live tracking controls exercise it",
        "reportSection" to "body_tracking.md; document-local status formatter closes over live tracking observations; body_one is COMPILE_ONLY and live inspector panels exercise its output",
        "updateBodyQueries" to "body_tracking.md; document-local overlay update reads current head/hand/controller tracking and publishes Vulkan marker uniforms; live query capture exercises it, pure geometry has JVM tests",
        // fabricate_renderer.md "A sky that lights the scene" (2026-11-10): the sky_environment boxes
        // draw through StandardRenderer into a native window, so the transcript is COMPILE_ONLY.
        // The CPU bake they consume has tests (AtmosphereTest, PathTraceEnvironmentAtmosphereTest).
        "applyFabricateMaterial" to "fabricate_renderer.md; sets a material on a bundle bound to a live Vulkan renderer; sky_environment is COMPILE_ONLY, its scene capture exercises it",
        "bindNode" to "fabricate_renderer.md; binds a scene node into the renderer's GPU mesh pairs, needing a live Renderer; sky_environment is COMPILE_ONLY, real captures exercise it",
        "registerTestTorus" to "fabricate_renderer.md; uploads a torus mesh to a live StandardRenderer bundle; sky_environment is COMPILE_ONLY, its scene capture exercises it",
        "showEnvironmentBackground" to "fabricate_renderer.md; switches the deferred pass's backdrop on a live bundle; needs a Vulkan renderer, exercised by the sky_environment and skybox captures",
        "torusNode" to "fabricate_renderer.md; a helper the sky_environment box defines for itself over a live bundle; COMPILE_ONLY transcript, real scene capture",
        // growing_nca.md (2026-11-08): stepMesh is not a library API but a helper the page's GPU box
        // defines for itself, building one fixed-parity ComputeMesh; growing_nca is COMPILE_ONLY because
        // that box needs a renderer. GrowingNcaTest runs the same rule on the CPU.
        "stepMesh" to "growing_nca.md; a helper the page's renderer-only GPU box defines for itself; GrowingNcaTest runs the rule on the CPU",
        // stereo_video.md prints the actual video_one box sources. The lexical census also
        // sees these document-local helper names as APIs; the native document is COMPILE_ONLY
        // in CI. Real control and playback captures run through the docs runner on Linux/NVIDIA.
        "eyeFormatName" to "stereo_video.md; local box helper for the setup report, not a library API; video_one_vr compiles in CI, native captures exercise the setup box outside CI",
        "openMovie" to "stereo_video.md; local transport helper opens the live Vulkan movie and controls; video_one_vr is COMPILE_ONLY, docs captures open the bundled movie",
        "poseSlider" to "stereo_video.md; local UI builder connected to a live movie placement; video_one_vr compiles in CI, screen-controls capture runs the builder on the GPU docs host",
        "recenterScreen" to "stereo_video.md; local placement helper reads a runtime head pose or the desktop fallback; the native starting place is COMPILE_ONLY, real docs captures exercise the fallback",
        "showTransport" to "stereo_video.md; local transport/output builder over a loaded native movie; COMPILE_ONLY transcript, real transport-controls capture outside CI",
        "clearEyeSource" to "stereo_video.md; cleanup of a connected OpenXR session's submitted eye source requires a headset runtime, absent in CI; live precision work recorded in dev_docs/vr/STEREO_VIDEO_PRECISION.md",
        "sideBySideRTTParameters" to "stereo_video.md; reads connected OpenXR eye swapchain dimensions and format; CI compiles the headset branch but has no connected runtime",
        "prepareSampledImagesFor" to "stereo_video.md; Field browser's external Vulkan image synchronization requires the native browser producer and graphics context; video_one_vr is COMPILE_ONLY, checked live with FieldVrWorkspace",
        // webrtc.md (2026-10-21): the sink publishes from an ElectronRTTView in the Field Electron
        // app's output area, and the source is a hidden Electron page sampled as a Vulkan texture;
        // CI has neither. WebRTCSignalingTest runs the relay, the aaaframe bridge and webrtcPublishers
        // underneath; the live runs are recorded in dev_docs/WEBRTC_SOURCES_SINKS.md.
        "webrtcSink" to "webrtc.md; needs the Field Electron app (an ElectronRTTView canvas) and a renderer; verified live, dev_docs/WEBRTC_SOURCES_SINKS.md",
        "webrtcSource" to "webrtc.md; needs Electron's offscreen page and a Vulkan renderer; verified live, dev_docs/WEBRTC_SOURCES_SINKS.md",
        // The stacktrinket_feedback starting point (2026-10-20) is COMPILE_ONLY: stackFeedback draws
        // into a native window's ping-pong target, which needs a live Renderer. StackSLFeedbackTest
        // compiles every preset and the fragment shader it builds to SPIR-V; the captures in
        // dev_docs/madp/stacktrinket.md run it on a GPU.
        "stackFeedback" to "stacktrinket_feedback draws into a native Vulkan window; StackSLFeedbackTest compiles its shader and presets to SPIR-V",
        // temporal_memory.md (2026-10-20): the temporal_memory transcript is COMPILE_ONLY because its
        // dance boxes start a Timestral worker that needs a downloaded checkpoint; they run only as
        // docs captures. This row is a TODO: trimStill is cheap to cover in a jvmTest.
        "trimStill" to "temporal_memory.md; temporal_memory is COMPILE_ONLY (Timestral checkpoint); the dance captures run it outside CI",
        "medianFLine" to "temporal_memory.md; temporal_memory is COMPILE_ONLY — needs a Timestral forecast, which needs a downloaded checkpoint",
        "bandFLine" to "temporal_memory.md; temporal_memory is COMPILE_ONLY — needs a Timestral forecast, which needs a downloaded checkpoint",
        // The oscquery_demo starting point (2026-10-09) is COMPILE_ONLY: its boxes publish a service on
        // fixed ports and loop until stopped. OscQueryRoundTripTest runs the server, client, mirror and
        // DNS-SD discovery these Box wrappers call.
        "rtpMidi" to "rtp_midi_demo opens real RTP-MIDI sessions on UDP 5004-5007 and Bonjour, which CI does not own; RtpMidiLoopbackTest runs a session pair underneath",
        "oscQuery" to "oscquery_demo publishes on fixed ports; OscQueryRoundTripTest runs the server underneath",
        "oscQueryRemote" to "oscquery_demo; OscQueryRoundTripTest runs the client underneath",
        "oscQueryMirror" to "oscquery_demo; OscQueryRoundTripTest mirrors a Field server's tree",
        "oscQueryDiscover" to "oscquery_demo; OscQueryRoundTripTest discovers an advertised server over DNS-SD",
        // afield.io.syphon (2026-10-03): needs macOS, a Vulkan renderer with VK_EXT_external_memory_host
        // and the optional native/field-syphon library. Verified live against an external Syphon
        // client (dev_docs/SYPHON_BRIDGE.md); SyphonTest covers the CPU paths.
        // The fieldml_frames/mesh/macro_module_demo starting points (2026-10-10) are COMPILE_ONLY: they
        // draw into a native window. Box.launchFrames hands its Frames to Field's Runloop, which no
        // jvmTest or jvm-main smoke runs; FieldMLSuspendCallbackTest runs the same Frames bodies
        // directly, and FieldMLSmokeExamplesTest checks the demos still call it.
        "launchFrames" to "fieldml GPU demos; dispatches onto the Runloop, which no jvmTest or smoke runs; FieldMLSuspendCallbackTest runs the Frames bodies",
        "followOnGpu" to "macOS + Vulkan renderer + optional Syphon library; verified live, see dev_docs/SYPHON_BRIDGE.md",
        // Visible since the page census includes bare API names, not only call syntax (W1).
        // The 2026-09-24 NVIDIA/RTXDI landing. Every one of these needs hardware this repository's
        // CI does not have — an NVIDIA device with the RTXDI and DLSS paths — so the pages teach
        // them and nothing headless can run them. Recorded here rather than left to fail, and
        // recorded as six rows rather than a raised ceiling so that each says what it is waiting
        // for and a reader can tell when one becomes reachable.
        // The 2026-09-27 origin landing (computed Mega Geometry, GPU shader learning), merged into a
        // main that already had this guard. Both pages need an NVIDIA device: cooperative-vector
        // training for the first, Mega Geometry cluster acceleration structures for the second.
        // The 2026-10-02 origin landing (OpenDLSS-NR). Both transcripts are in the compile set: the
        // study needs a live renderer and its GPU frame targets.
        // The 2026-10-03 origin landing (StreamDiffusion render-to-texture). Its transcript is in the
        // compile set: the worker is an optional Linux/NVIDIA Python process beside a Vulkan renderer.
        "configuredRoot" to
            "streaming_diffusion.md; StreamDiffusionSupport.configuredRoot reads where the optional worker " +
                "is installed, and the page only calls it on the way to a Linux/NVIDIA backend; the " +
                "streaming_diffusion transcript compiles the Kotlin only.",
        "saveFrame" to
            "open_dlss_nr.md; the study's saveFrame writes a frame read back from live GPU targets, " +
                "so it needs a renderer; the page's transcripts compile the call.",
        "sourceDigest" to
            "gpu_shader_learning.md; ShaderTraining.sourceDigest names the source a saved fit came from. " +
                "It is taught beside GPU training, which needs NVIDIA cooperative vectors; the page's " +
                "transcript compiles the Kotlin only.",
        "enableRtxdi" to
            "direct_lighting.md; DirectLighting.enableRtxdi installs NVIDIA's RTXDI resampling. " +
                "It needs an NVIDIA device exposing that path; MoltenVK does not, and the page's " +
                "transcript compiles the Kotlin only.",
        "rtxdiSettings" to
            "direct_lighting.md; the Bundle extension that builds the settings enableRtxdi takes. " +
                "Same gate as enableRtxdi — reachable only where the RTXDI path exists.",
        "trainAsync" to
            "learned_shader.md; ShaderTraining.trainAsync starts a 12000-step training run against " +
                "a GPU and returns a handle. Minutes of device work, so no headless evaluator " +
                "invokes it; the page's transcript compiles the call.",
        "evaluateUniform" to
            "keyframe_autosweep.md, reconstruction_plumbing.md, ray_reconstruction.md; an " +
                "Interpolant override sampled by the reconstruction jitter path. The documents that " +
                "teach it are reconstruction documents, and those transcripts need a supporting " +
                "device.",
        "computeBarrier" to
            "agent_transcripts.md; a Vulkan compute barrier task. Its compiled graphics " +
                "transcripts need a live device to submit and observe the dependency.",
        "takeFocus" to
            "puppet_browser.md; PuppetBrowserKeyboard needs a native Window and browser producer. " +
                "youtube_vr_browser compiles this focus handoff but does not execute it in CI.",
        "mirrorToScreen" to
            "field_vr_ide.md; samples live multiview Vulkan eye layers into a native window. " +
                "The VR IDE transcript compiles in CI; rendering and close/reopen need a live device " +
                "and were checked locally, as described in dev_docs/vr_field_ide.md.",
        "cvtColor" to
            "imaging_examples.md names OpenCV's conversion as a comparison. onnx_webcam_live " +
                "calls it but is COMPILE_ONLY because it needs a camera. A synthetic Mat test " +
                "could cover the conversion independently; this row records that remaining gap.",
        "modelWorld" to
            "openxr_eye_intersection.md; this is the scene-local matrix callback parameter of " +
                "lineMesh, not a global Field API. The lexical census includes its invocation; " +
                "the containing OpenXR transcript is COMPILE_ONLY and needs a live headset.",
        // Eleven rows were GLSL functions read out of shader tabs (initParticle, objectPoint, flowMask,
        // the probe write `fieldProbe(...)`, ...) until 2026-10-21, when [withoutForeignSource] stopped
        // the census reading those tabs as Kotlin. The Kotlin side of the probe, fieldProbeHere, is
        // evaluated; src/jvmMain/kotlin/afield/examples/four/FieldProbeSmokeTest.kt still has no
        // FIELD_TEST block or Gradle task, so the GPU path it exercises runs nowhere in CI.
        // The five the path-tracer instrument teaches. They became visible to this guard when
        // `path_tracer_instrument` was promoted out of `dev_docs/agents/demos/` into the corpus:
        // the scene was always documented, and until then nothing in CI compiled it either.
        "integratorSource" to
            "path_tracing.md; path_tracer_instrument is COMPILE_ONLY. Handing back the packaged " +
                "integrator with this device's HARDWARE_QUERY define applied needs the device.",
        "reloadIntegrator" to
            "path_tracing.md; path_tracer_instrument is COMPILE_ONLY. A hot-swap recompiles ~30 KB " +
                "of GLSL against a live pipeline, and its three outcomes are outcomes of a GPU.",
        "recordConvergence" to
            "path_tracing.md; path_tracer_instrument is COMPILE_ONLY. There is no convergence to " +
                "record without a tracer accumulating samples on a device.",
        "showConvergence" to
            "path_tracing.md; path_tracer_instrument is COMPILE_ONLY. It plots what " +
                "recordConvergence collected, so it cannot be evaluated where that cannot.",
        "getName" to
            "path_tracing.md; path_tracer_instrument is COMPILE_ONLY. The name is the live " +
                "integrator's, read off the pipeline currently installed on the device.",
        "pathTracingHere" to
            "path_tracing.md; creating the tracer needs a live renderer in Field graph context. " +
                "Live material-box checks exercise installation and shader reload outside headless CI.",
        "shadeMaterial" to
            "path_tracing.md; this is a GLSL material hook in the editable compute shader. " +
                "Live material-box checks exercise it on a GPU; headless CI compiles the transcript.",
        "eyeGazeState" to
            "vision.md; openxr_eye_intersection is COMPILE_ONLY. The target requires a live " +
                "Vulkan/OpenXR session. Native binding calls and state validity are tested separately.",
        "htcEyeState" to
            "vision.md; openxr_eye_intersection is COMPILE_ONLY. The target requires a live " +
                "Vulkan/OpenXR session and HTC eye tracker. Native calls and triangulation have JVM tests.",
        "enableDesktopInteraction" to
            "puppet_browser.md; youtube_vr_browser is COMPILE_ONLY because it creates a native " +
                "Vulkan/OpenXR window and routes its live controller stand-in into Chromium.",
        // `flushInput` and `onPageRequest` were rows here until 2026-08-29, both justified by "CI has
        // no native producer process". HeadlessPuppetBrowserTest now spawns one — no GPU, no network,
        // a committed file:// fixture — and asserts on both. The backward direction of this ledger is
        // what noticed; the rows are deleted rather than reworded.
        // The audio_render_analysis family. Its transcript is COMPILE_ONLY because four of its boxes
        // reach an external analysis worker or a real-time Sonic Pi recorder, which is a sound reason
        // and also means the *rendering* entry points on the page have no CI evaluation at all. The
        // page's analysis half does: analyzeRenderedAudio and standardAudioAnalyses are evaluated by
        // RenderedAudioSeamTest and RenderedAudioAnalysisTest, which is why they are absent here and
        // is a good illustration of why the union denominator matters.
        "recordSonicPiWav" to
            "audio_render_analysis.md; audio_render_analysis is COMPILE_ONLY — this one drives a " +
                "real-time Sonic Pi recording, which CI has no daemon for.",
        "renderDirtWav" to
            "audio_render_analysis.md; audio_render_analysis is COMPILE_ONLY. Offline and in " +
                "principle runnable, but it needs the SuperCollider Dirt-Samples quark on disk.",
        "renderFaustWavAsync" to
            "audio_render_analysis.md; audio_render_analysis is COMPILE_ONLY. Suspend + GraalWasm " +
                "Faust compile; the 22s cold compiler is the reason, not an inability.",
        // Added 2026-08-29 with gpu_state.md, which exists to document buffer residency and is the
        // first page in the repo to teach either of these. Both are one-line members of the buffer
        // block and both are exercised by `gpu_state`, whose transcript is classified COMPILE_ONLY
        // because it opens a GLFW window and a Vulkan renderer the lightweight build does not own —
        // the same reason `threebox` is. Evaluating them needs a GPU in CI, not a new test.
        "writeOnce" to
            "gpu_state.md; gpu_state is COMPILE_ONLY — a device-local buffer uploaded once needs a " +
                "real Vulkan device, which the lightweight build has no renderer for.",
        "zeroInit" to
            "gpu_state.md; gpu_state is COMPILE_ONLY. Zero-initialised device-local storage is a " +
                "residency choice made at allocation, so there is nothing to assert without a device.",
        // Added when skinned_characters entered the transcript corpus on 2026-09-21.
        // Its device requirement remains real. The accompanying displayClearAll debt was removed
        // when marf_field_clocks entered EXECUTE: that scene needs no audio device or renderer.
        "gltfModelHere" to
            "afield_four_graphics.md, geometry_from_disk.md; skinned_characters is COMPILE_ONLY " +
                "because it opens a GLFW window and a Vulkan renderer. The call installs a loaded " +
                "glTF into a live renderer's scene graph, so there is no device-free thing to assert.",
    )

    // -----------------------------------------------------------------------------------------------
    // The three exercise populations
    // -----------------------------------------------------------------------------------------------

    private fun transcriptsDir() = File(root, "dev_docs/agents/transcripts")

    /** `name -> the camelCase calls its yaml makes`, for the top-level corpus only. */
    private fun transcriptCalls(): Map<String, Set<String>> =
        (transcriptsDir().listFiles { f -> f.isFile && f.extension == "yaml" } ?: emptyArray())
            .associate { f ->
                f.nameWithoutExtension to CALL.findAll(withoutForeignSource(f.readText())).map { it.groupValues[1] }.toSet()
            }

    /**
     * [yaml] with the block scalars of non-Kotlin properties blanked: a box's `compute:`, `fragment:`,
     * `msl:`, `stackSL:` tab is shader or language source that no Kotlin evaluator can ever call.
     *
     * Before this the census read a GLSL `State initParticle(uint index, uint count) {` as a Kotlin
     * call, and a branch that taught a compute-tab contract on a published page bounced until it
     * ledgered three GLSL functions as "compiled, never run" (madp Fern, 2026-10-20). Eleven rows
     * had gone into [COMPILE_ONLY_REMAINDER] that way. Which properties are not Kotlin is read from
     * [afield.document.graph.Box.ioSeparateProperties], the map that gives each its sidecar extension,
     * so a new shader stage is excluded here the day it gets a file type.
     */
    private fun withoutForeignSource(yaml: String): String {
        val out = StringBuilder()
        var blockKeyColumn = -1
        for (line in yaml.lines()) {
            if (blockKeyColumn >= 0) {
                if (line.isBlank() || line.length - line.trimStart().length > blockKeyColumn) {
                    out.append('\n')
                    continue
                }
                blockKeyColumn = -1
            }
            BLOCK_KEY.matchEntire(line)?.let { m ->
                if (m.groupValues[2] in FOREIGN_SOURCE_PROPERTIES) blockKeyColumn = m.groups[2]!!.range.first
            }
            out.append(line).append('\n')
        }
        return out.toString()
    }

    private val FOREIGN_SOURCE_PROPERTIES: Set<String> =
        afield.document.graph.Box.ioSeparateProperties.filterValues { it != "kt" }.keys

    private val BLOCK_KEY = Regex("""^(\s*(?:-\s+)?)([A-Za-z_][A-Za-z0-9_]*):\s*[|>][-+0-9]*\s*$""")

    @Test
    fun shaderTabsInTranscriptsAreNotKotlinCalls() {
        val yaml = """
            operations:
              - op: new-box
                properties:
                  code: |
                    val system = iteratedSystem()
                  compute: |
                    State initParticle(uint index) {

                      return State(0);
                    }
                  vertex: >-
                    vec4 cameraPosition() { }
              - op: run
                value: kotlinAfter()
        """.trimIndent()
        val calls = CALL.findAll(withoutForeignSource(yaml)).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("iteratedSystem", "kotlinAfter"), calls)
        assertEquals(yaml.lines().size, withoutForeignSource(yaml).lines().size - 1, "line count changed")
        assertTrue("compute" in FOREIGN_SOURCE_PROPERTIES && "code" !in FOREIGN_SOURCE_PROPERTIES)
    }

    /**
     * Published pages that name [api] as a call.
     *
     * `public/docs` only, deliberately: `dev_docs` is a developer's notebook and is allowed to discuss
     * an API nobody runs. A *published* page is a promise.
     */
    private val publishedPages by perClass("publishedPages") {
        (File(root, "public/docs").listFiles { f -> f.isFile && f.extension == "md" } ?: emptyArray())
            .sortedBy { it.name }
            .map { it.name to it.readText() }
    }

    private fun pagesNaming(api: String, pages: List<Pair<String, String>> = publishedPages): List<String> {
        // Prose and inline code name APIs without calling them. Match whole identifiers so
        // marksOf is visible but marksOfTree and _marksOf are not mistaken for that API.
        val tokens = if (pages === publishedPages) publishedPageTokens else pages.map { (name, text) -> name to identifiers(text) }
        return tokens.filter { (_, ids) -> api in ids }.map { it.first }
    }

    /**
     * Each published page's whole identifiers, computed once. "Is [api] a whole identifier on this
     * page" is exactly "is it in this set": an identifier here is a maximal run of `[\p{L}\p{N}_$]`,
     * the class the old per-API lookaround regex delimited by. The old form ran one regex per API
     * over every page, 960 APIs x 4.6 MB, and was most of this guard's time.
     */
    private val publishedPageTokens by perClass("publishedPageTokens") {
        publishedPages.map { (name, text) -> name to identifiers(text) }
    }

    @Test
    fun documentationNamesNeedNotBeCalls() {
        val pages = listOf(
            "prose.md" to "Use marksOf to inspect the result.",
            "code.md" to "The `marksOf` API.",
            "call.md" to "marksOf(term)",
            "qualified.md" to "Lambda.marksOf",
            "other.md" to "marksOfTree _marksOf marksOf_ remarksOf λmarksOf marksOfλ",
        )
        assertEquals(listOf("prose.md", "code.md", "call.md", "qualified.md"), pagesNaming("marksOf", pages))
        assertEquals(emptyList(), pagesNaming("missingApi", pages))
        assertTrue("interaction_nets_examples.md" in pagesNaming("marksOf"))
    }

    /**
     * Comment-stripped Kotlin sources that call [api].
     *
     * Three exclusions get applied upstream in [sources], and `clipEncode` needed all three, which is
     * why they are worth naming together. Its call sites in this tree are: its own declaration and
     * three KDoc examples in `afield/onnx/Clip.kt` (excluded by [stripComments]); a comment in
     * `DemoTranscriptExecSmokeTest.kt` saying it is deliberately *not* evaluated (excluded by file
     * name); and — on this guard's own first run — a sentence in this very file explaining the
     * preceding two (excluded by [GUARD_PACKAGE_DIR]). Every one of them would have scored the API as
     * exercised. None of them runs it.
     */
    private fun callersUnder(sources: List<Pair<String, String>>, api: String): List<String> {
        val index = if (sources === smokeSources) smokeCallIndex else if (sources === testSources) testCallIndex else callIndex(sources)
        return index.filter { (_, called) -> api in called }.map { it.first }
    }

    /** Per file, every name written as a call (`name(`, `name {`, `name<T>(`), found in one pass. */
    private fun callIndex(sources: List<Pair<String, String>>): List<Pair<String, Set<String>>> =
        sources.map { (name, text) -> name to CALLED.findAll(text).map { it.groupValues[1] }.toSet() }

    /**
     * `file name -> text`, read once. Fourteen APIs against fourteen hundred files is twenty thousand
     * reads if the walk is inside the loop, and this runs inside a docs gate that is supposed to be
     * the cheap one.
     */
    private fun sources(rel: String, requireFieldTest: Boolean): List<Pair<String, String>> =
        DerivedCountGuard.kotlinSourcesUnder(root, rel)
            .filter { it.name != "DemoTranscriptExecSmokeTest.kt" }
            .filterNot { it.path.replace(File.separatorChar, '/').contains(GUARD_PACKAGE_DIR) }
            // The FIELD_TEST block is itself a comment, so this test runs on the raw text and the
            // call search runs on the stripped text. Reading them off the same string would need the
            // registration block to survive comment stripping, which is the wrong trade.
            .map { it.name to it.readText() }
            .filter { (_, raw) -> !requireFieldTest || FIELD_TEST_ID.containsMatchIn(raw) }
            .map { (name, raw) -> name to KotlinSourceText.stripComments(raw) }

    private val smokeSources by perClass("smokeSources") { sources("src/jvmMain/kotlin", requireFieldTest = true) }
    private val testSources by perClass("testSources") { sources("src/jvmTest/kotlin", requireFieldTest = false) }
    private val smokeCallIndex by perClass("smokeCallIndex") { callIndex(smokeSources) }
    private val testCallIndex by perClass("testCallIndex") { callIndex(testSources) }

    private fun evaluatingSmokes(api: String) = callersUnder(smokeSources, api)

    private fun evaluatingTests(api: String) = callersUnder(testSources, api)

    // -----------------------------------------------------------------------------------------------
    // The census
    // -----------------------------------------------------------------------------------------------

    /** One documented API and how CI reaches it. */
    private data class Reach(
        val api: String,
        val pages: List<String>,
        val evaluatedByTranscript: Boolean,
        val smokes: List<String>,
        val tests: List<String>,
    ) {
        val evaluated get() = evaluatedByTranscript || smokes.isNotEmpty() || tests.isNotEmpty()
    }

    private fun census(): List<Reach> {
        val calls = transcriptCalls()
        val evaluatingTranscripts =
            DemoTranscriptExecSmokeTest.EXECUTE + DemoTranscriptExecSmokeTest.KOTLINJS
        val byApi = mutableMapOf<String, MutableSet<String>>()
        calls.forEach { (name, ids) -> ids.forEach { byApi.getOrPut(it) { mutableSetOf() } += name } }
        return byApi.mapNotNull { (api, transcripts) ->
            val pages = pagesNaming(api)
            if (pages.isEmpty()) return@mapNotNull null
            val evaluatedByTranscript = transcripts.any { it in evaluatingTranscripts }
            Reach(
                api = api,
                pages = pages,
                evaluatedByTranscript = evaluatedByTranscript,
                // Only worth the file walk for the ones the transcript corpus does not already settle.
                smokes = if (evaluatedByTranscript) emptyList() else evaluatingSmokes(api),
                tests = if (evaluatedByTranscript) emptyList() else evaluatingTests(api),
            )
        }.sortedBy { it.api }
    }

    /**
     * The population, printed and floored; the compile-only remainder, held to the ledger both ways.
     *
     * One test rather than three, because the three numbers are one measurement and splitting them
     * would let a reader see a green tick on the ledger while the denominator underneath it had
     * collapsed.
     */
    @Test
    fun everyDocumentedApiIsEvaluatedSomewhereOrDeclaredAsCompileOnly() {
        val all = census()
        val evaluated = all.filter { it.evaluated }
        val remainder = all.filterNot { it.evaluated }

        println("--- documented camelCase APIs, by how CI reaches them ---")
        println("  named on a published page and called by a transcript : ${all.size} (floor $MIN_DOCUMENTED_APIS)")
        println("  evaluated (EXECUTE/KOTLINJS transcript, FIELD_TEST smoke, or jvmTest) : " +
            "${evaluated.size} (floor $MIN_EVALUATED_APIS)")
        println("  compiled but never run, anywhere : ${remainder.size} (ledger: ${COMPILE_ONLY_REMAINDER.size})")
        remainder.forEach { println("    %-24s %s".format(it.api, it.pages.joinToString(", "))) }

        val undeclared = remainder.map { it.api }.filterNot { it in COMPILE_ONLY_REMAINDER }.sorted()
        // Two ways a row stops being true, and they want opposite repairs — so they are separated
        // rather than lumped into one "stale" list. Measured while demonstrating this test's own red:
        // with the transcript corpus removed, every row reported as "now evaluated somewhere", which
        // is the one thing that had not happened. A diagnostic that misnames the cause of a red build
        // is how a person learns to stop reading them.
        val promoted = COMPILE_ONLY_REMAINDER.keys.filter { k -> all.any { it.api == k && it.evaluated } }.sorted()
        val vanished = COMPILE_ONLY_REMAINDER.keys.filterNot { k -> all.any { it.api == k } }.sorted()

        val problems = listOfNotNull(
            if (all.size >= MIN_DOCUMENTED_APIS) null else
                "the transcript corpus now reaches only ${all.size} documented API(s), below the " +
                    "floor of $MIN_DOCUMENTED_APIS. Every other assertion here is then a tick over " +
                    "an almost-empty set — suspect the scan before believing the number.",
            if (evaluated.size >= MIN_EVALUATED_APIS) null else
                "only ${evaluated.size} documented API(s) are evaluated anywhere in CI, below the " +
                    "floor of $MIN_EVALUATED_APIS. Reclassifying a transcript EXECUTE -> COMPILE_ONLY " +
                    "is a one-line edit that costs no other test its green; this is the line that " +
                    "notices.",
            if (undeclared.isEmpty()) null else
                "${undeclared.size} documented API(s) are compiled by CI and never run by it, and " +
                    "are not declared in COMPILE_ONLY_REMAINDER: $undeclared. Three ways to green, in " +
                    "order of preference: evaluate it (an EXECUTE transcript, a FIELD_TEST jvm-main " +
                    "smoke, or a jvmTest); declare it here with the reason it cannot be evaluated; or " +
                    "stop teaching it on a published page.",
            if (promoted.isEmpty()) null else
                "${promoted.size} row(s) in COMPILE_ONLY_REMAINDER are stale — the API is now " +
                    "evaluated somewhere: $promoted. Good news; delete the row. Left in place the " +
                    "ledger degrades into a list of problems that used to exist, which is the failure " +
                    "the backward direction of every ledger in this package exists to refuse.",
            if (vanished.isEmpty()) null else
                "${vanished.size} row(s) in COMPILE_ONLY_REMAINDER name an API the census cannot see " +
                    "at all: $vanished. It is no longer called by any transcript, or no longer named " +
                    "on a published page, or the scan has broken. Check the population " +
                    "figures above before deleting the row — a collapsed denominator presents exactly " +
                    "like a tidy-up.",
        )
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    /**
     * The three non-evaluator exclusions, each asserted against the mechanism rather than an API.
     *
     * An earlier version pinned all three through `clipEncode`, which was the only API in the tree
     * whose every mention outside its own declaration was prose about it not being run. That stopped
     * being true the moment `ClipSmokeTest` was given the documented one-liner, and a fixture that
     * dissolves the first time somebody fixes the underlying problem is the wrong fixture. So each
     * exclusion is now pinned twice: the mechanism still applies, and the thing it excludes is still
     * there to be excluded. Same shape as
     * `CitationContractTest.theInputThatRulesOutTheGradleMarkerIsReallyInThisRepo`.
     */
    @Test
    fun theThreeNonEvaluatorExclusionsAreStillNeededAndStillWork() {
        // 1. Comments are not evaluations. `afield/onnx/Clip.kt` documents its own entry point in its
        //    own KDoc, which scored the declaration site as its own evaluator before stripping.
        val declaration = File(root, "src/jvmMain/kotlin/afield/ai/inference/onnx/Clip.kt")
        assertTrue(declaration.isFile, "afield/onnx/Clip.kt moved; the comment-stripping witness is gone")
        val rx = Regex("""\bclipEncode\s*\(""")
        val raw = rx.findAll(declaration.readText()).count()
        val kept = rx.findAll(KotlinSourceText.stripComments(declaration.readText())).count()
        assertTrue(
            raw > kept,
            "afield/onnx/Clip.kt carries $raw clipEncode( call site(s) and stripComments keeps $kept " +
                "of them. With nothing dropped, nothing here demonstrates that a call written in a " +
                "KDoc example is not an evaluation."
        )

        // 2. The compile-only harness is not an evaluator. It is excluded by file name, before its
        //    text is even read, because it names APIs precisely in order to say it does not run them.
        val harness = File(root, "src/jvmMain/kotlin/afield/examples/DemoTranscriptExecSmokeTest.kt")
        assertTrue(harness.isFile, "the compile-only harness moved; ${harness.path} no longer exists")
        assertTrue(
            "DemoTranscriptExecSmokeTest.kt" !in smokeSources.map { it.first },
            "the compile-only harness is being scanned as a smoke. Whatever it mentions would score " +
                "as evaluated, and what it mentions is exactly the set of things it does not run."
        )

        // 3. This package's own prose is not evidence. Found on run one: the sentence in this file
        //    explaining exclusion 2 scored as an evaluating jvmTest.
        assertTrue(
            testSources.none { it.first == "DocumentedApiEvaluationTest.kt" || it.first == "GateInputDeclarationTest.kt" },
            "the afield.tools.docs guard package is being scanned as evidence of evaluation. A guard that " +
                "counts its own documentation as proof is the failure this class is named after."
        )
        assertTrue(
            COMPILE_ONLY_REMAINDER.keys.any { api ->
                api in File(root, "src/jvmTest/kotlin/afield/tools/docs/DocumentedApiEvaluationTest.kt").readText()
            },
            "no COMPILE_ONLY_REMAINDER key is named in this file's own text any more, so exclusion 3 " +
                "is no longer demonstrated by anything. Re-read the argument for it before trusting it."
        )
    }

    /**
     * [stripComments] on a fixture with every shape that matters, so the scan's precision is not taken
     * on trust.
     *
     * The last two cases are the pair that decides whether this mechanism means anything: a call in a
     * KDoc must vanish, and a call inside a raw string must survive. Get the second wrong and every
     * live-box smoke in the tree stops counting as evidence, which would silently move dozens of APIs
     * into the compile-only remainder and make the ledger unmaintainable.
     */
    @Test
    fun theCommentStripperKeepsBoxCodeAndDropsDocumentation() {
        val src = """
            /** KDoc: call docOnly() here. */
            // line comment: call lineOnly()
            /* outer /* nested */ still a comment: call nestedOnly() */
            val boxCode = ""${'"'}
                stringOnly()
                // this looks like a comment but is box Kotlin: keptAnyway()
            ""${'"'}
            val quoted = "not/*a*/comment"
            val quoteChar = '"' // and a trailing comment: hiddenByChar()
            fun real() = realCall()
        """.trimIndent()
        val stripped = KotlinSourceText.stripComments(src)
        listOf("docOnly", "lineOnly", "nestedOnly", "hiddenByChar").forEach {
            assertTrue("$it(" !in stripped, "$it( survived comment stripping: $stripped")
        }
        listOf("stringOnly", "keptAnyway", "realCall").forEach {
            assertTrue("$it(" in stripped, "$it( was lost, so evaluated code stopped counting: $stripped")
        }
        assertTrue("not/*a*/comment" in stripped, "a `/*` inside a string literal opened a comment")
        assertEquals(
            src.count { it == '\n' }, stripped.count { it == '\n' },
            "stripComments changed the line count, so a future line-reporting caller would be wrong"
        )
    }

    /**
     * The three verification levels still partition the corpus, so the census's denominator is whole.
     *
     * [DemoTranscriptExecSmokeTest] fails on an unclassified transcript at *run* time, which is a
     * three-minute jvm-main smoke. This is the same completeness claim for a tenth of a second, and it
     * is what stops a transcript added tonight from being silently absent from the population above —
     * a missing transcript lowers every number here and raises no alarm on its own.
     */
    @Test
    fun everyTranscriptCarriesAVerificationLevel() {
        val classified = DemoTranscriptExecSmokeTest.EXECUTE +
            DemoTranscriptExecSmokeTest.COMPILE_ONLY +
            DemoTranscriptExecSmokeTest.KOTLINJS
        val corpus = transcriptCalls().keys
        val unclassified = (corpus - classified).sorted()
        val ghosts = (classified - corpus).sorted()
        assertTrue(
            unclassified.isEmpty() && ghosts.isEmpty(),
            "the transcript corpus and its verification levels have come apart. Unclassified " +
                "(present as yaml, in no set): $unclassified. Ghosts (in a set, no yaml): $ghosts."
        )
    }
}
