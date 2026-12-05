# Field Document: polytope_manifold_path_trace

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. path tracing renderer

<!-- field-box id="chain_renderer" index="0" -->

```edn [field-box id="chain_renderer" role="properties"]
{"id" "chain_renderer" "index" 0 "name" "path tracing renderer" "parents" ["root"] "children" ["polytope_manifold_trace"] "properties" {"children" #{#afield/box "polytope_manifold_trace"} "parents" #{#afield/box "root"} "name" "path tracing renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 220.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "chain_renderer_code_.kt" "lines" 10 "characters" 233 "sha256" "3d30b4aaa2a68c976d08d4a335fabaff6a0dca2e09a68985a0a19b361d8f710b"}]}
```

```kotlin [field-property box="chain_renderer" name="code" path="chain_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
once.renderer {
    window = Window("Field · Polytope through Manifold")
    Renderer(window)
}
start(renderer::run)
```

## 2. polytope, eroded into a shell, cut open, traced

<!-- field-box id="polytope_manifold_trace" index="1" -->

```edn [field-box id="polytope_manifold_trace" role="properties"]
{"id" "polytope_manifold_trace" "index" 1 "name" "polytope, eroded into a shell, cut open, traced" "parents" ["root" "chain_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "chain_renderer"} "name" "polytope, eroded into a shell, cut open, traced" "_tombstone" false "frame" #afield/rect [320.0 140.0 300.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "polytope_manifold_trace_code_.kt" "lines" 125 "characters" 5316 "sha256" "31a7d9797da983d00b1aafca06a17bb6b19925215e925a3c8eb731ddba9cfd46"}]}
```

```kotlin [field-property box="polytope_manifold_trace" name="code" path="polytope_manifold_trace_code_.kt"]
import afield.geometry.solid.manifold.ManifoldLibrary
import afield.geometry.solid.manifold.Solid
import afield.geometry.solid.manifold.toSolid
import afield.graphics.scene.fabricated.PathTraceEnvironment
import afield.graphics.scene.fabricated.PathTraceMaterial
import afield.graphics.scene.fabricated.PathTraceScene
import afield.graphics.scene.fabricated.PathTracingRenderer
import afield.graphics.scene.fabricated.importTriMesh
import afield.graphics.vulkan.util.Camera
import java.io.File

prop<PathTracingRenderer>(tracer)

// The Boolean stage is the middle of this chain rather than an extra, so this refuses
// rather than falling back to something that looks similar.
require(ManifoldLibrary.isAvailable) {
    ManifoldLibrary.describe() + "\nOn macOS: brew install manifold, then run this box again."
}

// ---- one parameter -------------------------------------------------------------
val thickness = 0.09 // wall thickness, in the polytope's own units (it spans about 2)
// --------------------------------------------------------------------------------

// ---- stage one: topology to a mesh ---------------------------------------------
val chain = canonicalConway("bD")
val geometry = chain.polyhedron.triangulate(normals = NormalPolicy.Flat)
/*
The triangulator cuts each polygon on its own, so a corner shared by three faces comes
out as three vertices. Weld before handing it over: a manifold is an index property, and
360 unwelded vertices describe the same surface without sharing an edge anywhere.
*/
val plain = geometry.mesh.weld(1e-6)
println(
    "bD: ${geometry.triangleCount} triangles, " +
        "${geometry.mesh.vertexCount} vertices unwelded, ${plain.vertexCount} welded",
)
println("   watertight ${plain.isWatertight()}, genus ${plain.genus()}")

// ---- stage two: the Booleans ---------------------------------------------------
// The native shell stays scoped; only its copied triangle mesh escapes.
val shaded = Solid.scope {
    val solid = plain.toSolid()
    println(
        "Manifold: status ${solid.status}, genus ${solid.genus}, " +
            "volume ${solid.volume.f4}, area ${solid.surfaceArea.f4}",
    )
    println(
        "   Field says volume ${plain.signedVolume().f4}, " +
            "differing by ${"%.2e".format(kotlin.math.abs(plain.signedVolume() - solid.volume))}",
    )

    /*
    Erode by a ball, then subtract: the wall left behind is the set of points within
    `thickness` of the surface, so its thickness is the same everywhere. Scaling the
    solid down instead would give a wall that is thicker at the vertices than at the
    face centres, which looks similar and is not the same shape.
    */
    val ball = Solid.sphere(thickness, segments = 24)
    val inner = solid.minkowskiDifference(ball)
    val wall = solid - inner
    println(
        "shell: volume ${wall.volume.f4}, genus ${wall.genus}, " + "${wall.triangleCount} triangles",
    )
    // A constant-thickness wall over a convex body has volume area*t minus a curvature
    // term, so the ratio lands a little under one and says how much the corners take back.
    println(
        "   area * thickness = ${(solid.surfaceArea * thickness).f4}, " +
            "ratio ${(wall.volume / (solid.surfaceArea * thickness)).f3}",
    )

    /*
    Open it up. trimByPlane keeps the side the normal points toward, so this keeps the
    lower half and the camera looks down into it. A rim seen across rather than
    end-on is what makes the wall's thickness a thing you can see.
    */
    val cut = wall.trimByPlane(0.0, -1.0, 0.0, 0.0).checked("cut shell")
    // A 20-degree crease rather than the default 60: this surface is all facets, and at 60 the
    // shallow ones average together and the polytope stops reading as one.
    val shaded = cut.toTriMesh(normals = true, minSharpAngle = 20.0)
    println(
        "cut: genus ${cut.genus}, volume ${cut.volume.f4}, " + "${shaded.triangleCount} triangles for the render",
    )

    shaded
}

// ---- stage three: the render ---------------------------------------------------
val scene = PathTraceScene()
val body = scene.material(PathTraceMaterial.plastic(0.52f, 0.17f, 0.09f, 0.24f))
val floor = scene.material(PathTraceMaterial.plastic(0.55f, 0.56f, 0.58f, 0.55f))
val added = scene.importTriMesh(shaded, body)
println("scene: ${added.triangleCount} triangles appended, ${added.degenerateCount} dropped")

val low = added.boundsMin.y - 0.02f
val reach = 6f
scene.quad(
    Vector3f(-reach, low, -reach),
    Vector3f(reach, low, -reach),
    Vector3f(reach, low, reach),
    Vector3f(-reach, low, reach),
    floor,
)

val environment = PathTraceEnvironment.fromFile(
    File("public/docs/assets/fabricate_demo/venice_sunset_1k.exr").absolutePath,
)
val camera = Camera(renderer).also {
    it.at.set(1.75f, 2.35f, 2.85f)
    it.target.set(0f, -0.3f, 0f)
    it.p.fov = 0.52
}
tracer = PathTracingRenderer(renderer, scene, environment, 1000, 614, camera).install()
tracer.samplesPerFrame = 2
tracer.maxBounces = 8
tracer.exposure = 1.35f
tracer.environmentRotation = 2.1f
tracer.indirectClamp = 10f
tracer.blitToScreen()
println("${tracer.backend}: ${tracer.triangleCount} triangles")
frames {
    while (tracer.samples < 900) {
        frame()
    }
    println("shell study converged: ${tracer.samples} samples")
}
```

