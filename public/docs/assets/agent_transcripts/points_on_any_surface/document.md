# Field Document: points_on_any_surface

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 4 - dots inside a drawn shape

<!-- field-box id="ps_shape" index="0" -->

### Narrative

From `code`

Any closed line will do. These two characters have corners, thin parts and four holes.

```edn [field-box id="ps_shape" role="properties"]
{"id" "ps_shape" "index" 0 "name" "4 - dots inside a drawn shape" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 - dots inside a drawn shape" "_tombstone" false "frame" #afield/rect [80.0 2000.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ps_shape_code_.kt" "lines" 18 "characters" 712 "sha256" "162ae1c269b39600b3091a0de1c7329e0b7beccbcb96da59bd3f69b26b8f124b"}]}
```

```kotlin [field-property box="ps_shape" name="code" path="ps_shape_code_.kt"]
// Any closed line will do. These two characters have corners, thin parts and four holes.
val letters = layoutText("&8", typeface("Serif", 320.0))
val shape = letters.toFLine()
val even = PlanePoints(shape, spacing = { 6.0 }).relax()

// The spacing may vary: 4 at the top of the letters, 12 at the bottom.
val box = letters.bounds
val graded = PlanePoints(shape, spacing = { p -> 4.0 + 8.0 * (p.y - box.y) / box.h }).relax()
println(even.summary())
println(graded.summary())

val shift = vec(box.w + 60, 0)
lines(
    stipplesToFLine(even.points(), size = 0.6),
    stipplesToFLine(graded.points().map { it + shift }, size = 0.6),
)

// Try this: other characters, or your own closed FLine in place of `shape`.
```

## 2. 1 - even triangles

<!-- field-box id="ps_even" index="1" -->

```edn [field-box id="ps_even" role="properties"]
{"id" "ps_even" "index" 1 "name" "1 - even triangles" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - even triangles" "_tombstone" false "frame" #afield/rect [80.0 80.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ps_even_code_.kt" "lines" 38 "characters" 1968 "sha256" "609a9a98ca8b27bcf7eece8f73e69adbe7be78d5f8c224350b1617e6b478fc88"}]}
```

```kotlin [field-property box="ps_even" name="code" path="ps_even_code_.kt"]
import afield.geometry.solid.manifold.Solid

// A marched blob: slivers wherever the surface grazes a corner of the grid.
val field = sdfSmoothUnion(sdfSphere(0.6), sdfSphere(0.4, center = vec(0.6, 0.25, 0.0)), 0.25)
val blob = marchingCubes(field, boundsAround(vec(0.2, 0.05, 0.0), radius = 1.0), 28)

// A Boolean: long needles across the flat faces, and a fan of them round every cut.
val drilled = Solid.cube(1.4, 1.0, 0.6, center = true) - Solid.cylinder(2.0, 0.25, segments = 64, center = true)
val part = (drilled + Solid.sphere(0.45, segments = 64).translated(0.7, 0.1, 0.2)).toTriMesh()

val evenBlob = blob.remesh(0.08)
val evenPart = part.remesh(0.08)

for ((name, before, after) in [Triple("blob", blob, evenBlob), Triple("part", part, evenPart)]) {
    println(
        "$name: smallest angle %.2f° -> %.1f°, moved by at most %.4f, watertight ${after.isWatertight()}, χ ${before.topology().eulerCharacteristic} -> ${after.topology().eulerCharacteristic}"
            .format(before.quality().minAngleDegrees, after.quality().minAngleDegrees, maxDeviation(before, after)),
    )
}

// Every edge is drawn, also the flat ones the viewer's own wireframe leaves out.
three(height = 500) {
    columns(2)
    val meshes = [
        "marched — ${blob.triangleCount} triangles" to blob,
        "remesh(0.08) — ${evenBlob.triangleCount} triangles" to evenBlob,
        "Boolean — ${part.triangleCount} triangles" to part,
        "remesh(0.08) — ${evenPart.triangleCount} triangles" to evenPart,
    ]
    for ((i, titled) in meshes.withIndex()) {
        val (title, mesh) = titled
        panel(title = title, camera = ThreeCameraSpec(yawDegrees = -25.0, pitchDegrees = 20.0))
        mesh(mesh, wireframe = false, flatShading = true)
        lines(mesh.toFLines(MeshLines.EDGES).onEach { it.color = vec(0.05, 0.07, 0.1, 1.0) }, id = "edges$i", panel = i)
    }
}

// Try this: a larger spacing, or creaseAngleDegrees = 180.0, which lets every edge round off.
```

## 3. 3 - smaller where it bends

<!-- field-box id="ps_graded" index="2" -->

### Narrative

From `code`

A body with thin limbs: a coarse mesh would do for the middle, but not for the tips.

```edn [field-box id="ps_graded" role="properties"]
{"id" "ps_graded" "index" 2 "name" "3 - smaller where it bends" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - smaller where it bends" "_tombstone" false "frame" #afield/rect [80.0 1380.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ps_graded_code_.kt" "lines" 26 "characters" 1178 "sha256" "4d0df71892f6b1b91fd10f782e320dac3984d5cd71d5bc1788242c0fd405d7ac"}]}
```

```kotlin [field-property box="ps_graded" name="code" path="ps_graded_code_.kt"]
// A body with thin limbs: a coarse mesh would do for the middle, but not for the tips.
var field = sdfSphere(0.55)
for (i in 0 until 6) {
    val a = i * TAU / 6
    val tip = vec(1.1 * cos(a), 0.25 * sin(3 * a), 1.1 * sin(a))
    field = sdfSmoothUnion(field, sdfCapsule(vec(0, 0, 0), tip, 0.09), 0.18)
}
val rough = marchingCubes(field, boundsAround(radius = 1.3), 70)

// The same spacing drives the triangles and, on the mesh itself, a set of points.
val spacing = rough.curvatureSpacing(hMin = 0.03, hMax = 0.11, sharpness = 3.0)
val graded = rough.remesh(spacing)
val points = SurfacePoints(rough, spacing).relax(150)

println("${rough.triangleCount} -> ${graded.triangleCount} triangles; ${graded.quality()}")
println("moved by at most %.4f".format(maxDeviation(rough, graded)))
println(points.summary())

three(height = 360) {
    columns(2)
    val view = ThreeCameraSpec(yawDegrees = 20.0, pitchDegrees = 45.0)
    panel(title = "remesh(curvatureSpacing) — ${graded.triangleCount} triangles", camera = view)
    mesh(graded)
    panel(title = "SurfacePoints(mesh, spacing) — ${points.count} points", camera = view)
    lines(points.dots(size = 0.9), id = "points")
}
```

## 4. 2 - what a solver gains

<!-- field-box id="ps_geodesic" index="3" -->

### Narrative

From `code`

On a unit sphere the distance along the surface from the pole is an angle, so the error can be seen.

```edn [field-box id="ps_geodesic" role="properties"]
{"id" "ps_geodesic" "index" 3 "name" "2 - what a solver gains" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - what a solver gains" "_tombstone" false "frame" #afield/rect [80.0 780.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ps_geodesic_code_.kt" "lines" 28 "characters" 1276 "sha256" "f387e70ff7af945a9eda10ceb558307fd5ad58ef151cc3f92e510697fa2e4eb3"}]}
```

```kotlin [field-property box="ps_geodesic" name="code" path="ps_geodesic_code_.kt"]
// On a unit sphere the distance along the surface from the pole is an angle, so the error can be seen.
val rough = marchingCubes(sdfSphere(1.0), boundsAround(radius = 1.3), 30).weld(1e-6)
val even = rough.remesh(1.2 * rough.meanEdgeLength())

fun errors(mesh: TriMesh): DoubleArray {
    val pole = mesh.nearestVertex(0, 1, 0)
    val top = vec(mesh.position(pole)).normalize()
    val along = mesh.geodesicDistance(pole)
    return DoubleArray(mesh.vertexCount) { v ->
        abs(along[v] - acos(top.dot(vec(mesh.position(v)).normalize()).coerceIn(-1f, 1f)))
    }
}

three(height = 340) {
    columns(2)
    for ((name, mesh) in ["marched" to rough, "remeshed" to even]) {
        val error = errors(mesh)
        val negative = mesh.topology().cotangentWeights().count { it < 0 }
        println(
            "$name: ${mesh.vertexCount} vertices, rms error %.4f, worst %.4f, $negative negative cotangent weights"
                .format(sqrt(error.sumOf { it * it } / error.size), error.max()),
        )
        panel(title = "$name — ${mesh.vertexCount} vertices")
        mesh(mesh.coloredByScalar(error, "magma", low = 0.0, high = 0.05), unlit = true)
    }
}

// Try this: march at 60 instead of 30. The remeshed sphere follows; the stripe on the marched one stays.
```

