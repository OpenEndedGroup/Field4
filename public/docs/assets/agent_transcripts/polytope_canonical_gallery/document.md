# Field Document: polytope_canonical_gallery

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 1 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Polytope — Conway expression gallery, canonicalized

<!-- field-box id="polytope_canonical_gallery" index="0" -->

### Narrative

From `code`

---- the one parameter to change -------------------------------------------------
Conway prefix notation, read right to left, over the seeds T C O I D and the
operators d a k t g j n z o e s m b. Try "gD", "ktC", "bD", "sD", "dkD", "tI", "eC".

```edn [field-box id="polytope_canonical_gallery" role="properties"]
{"id" "polytope_canonical_gallery" "index" 0 "name" "Polytope — Conway expression gallery, canonicalized" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Polytope — Conway expression gallery, canonicalized" "_tombstone" false "frame" #afield/rect [80.0 80.0 450.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "polytope_canonical_gallery_code_.kt" "lines" 86 "characters" 3630 "sha256" "b9bd010fb31a18dc26a369528da7d555cf87566a33b516aac7b93b8ce23dd106"}]}
```

```kotlin [field-property box="polytope_canonical_gallery" name="code" path="polytope_canonical_gallery_code_.kt"]
/*
---- the one parameter to change -------------------------------------------------
Conway prefix notation, read right to left, over the seeds T C O I D and the
operators d a k t g j n z o e s m b. Try "gD", "ktC", "bD", "sD", "dkD", "tI", "eC".
*/
val expression = "gD"
// ----------------------------------------------------------------------------------

val plain = conway(expression)
val raw = plain.polyhedron
val run = raw.canonicalize()
val solid = run.polyhedron
val orbits = solid.combinatorialOrbits()

println(
    """
    $expression = ${plain.summary().primitiveOperations.joinToString(" ")}
    ${solid.topology.elements(0).size} vertices, ${solid.topology.elements(1).size} edges, ${solid.topology.elements(2).size} faces
    before: spread ${"%.3e".format(raw.canonicalDiagnostics().tangencyRadiusSpread)}  planarity ${"%.3e".format(raw.canonicalDiagnostics().maxFacePlanarityError)}
    after:  spread ${"%.3e".format(run.finalDiagnostics.tangencyRadiusSpread)}  planarity ${"%.3e".format(run.finalDiagnostics.maxFacePlanarityError)}  centre ${"%.3e".format(run.finalDiagnostics.tangencyCentroidOffset)}
    ${run.reason} after ${run.iterations} iterations (reciprocal ${run.reciprocalIterations}, relaxation ${run.relaxationIterations}, reseeded ${run.reseeded})
    orbits: ${orbits.summary()}""".trimIndent(),
)

val status: (String) -> Unit = { message -> markdown("canonical face", message) }

// Face colour by polygon degree, so the Archimedean/Catalan structure reads at a glance.
val hues = mapOf(
    3 to vec(1.00, 0.60, 0.30),
    4 to vec(0.35, 0.77, 1.00),
    5 to vec(0.62, 0.91, 0.42),
    6 to vec(1.00, 0.44, 0.60),
    8 to vec(1.00, 0.88, 0.40),
    10 to vec(0.72, 0.78, 0.86),
)

fun PolyhedralObject.shiftedBy(dx: Float): PolyhedralObject {
    val coordinates = realization!!.vertexCoordinates.map { Vec3(it).add(dx, 0f, 0f) }
    return copy(realization = Realization3(coordinates))
}

fun PolyhedralObject.panel(label: String, dx: Float, alpha: Double) =
    shiftedBy(dx).toFaceFLines { face, line ->
        val degree = topology.faceCycle(face.id).size
        val hue = hues[degree] ?: vec(0.70, 0.74, 0.80)
        val orbit = orbits.faceClasses.indexOfFirst { face.id in it }
        val normal = faceNormal(face.id)
        val centre = faceCentroids[topology.elements(2).indexOfFirst { it.id == face.id }]
        val depth = (centre.x * normal.x + centre.y * normal.y + centre.z * normal.z).toDouble()

        line.filled = true
        line.stroked = true
        line.thickness = 1.2
        line.color = vec(hue.x, hue.y, hue.z, alpha)
        line.hoverColor = vec(0.98, 0.99, 1.00, 0.98)
        line.onClick = {
            status(
                """
                **$label — face ${face.id.value}**

                - degree: `$degree`
                - combinatorial orbit: `$orbit of ${orbits.faceClassCount}`
                - face-plane distance from centre: `${depth.f5}`""".trimIndent(),
            )
        }
    }

/*
Left: the per-operator realization the Conway transform produced. Right: its canonical
representative. Both are centred and scaled by the same rigid gauge, so the difference
on screen is shape and nothing else.
*/
val before = raw.normalize(RigidGauge.CANONICAL, reference = raw.realization)
val faceLines = before.panel("realized", -1.4f, 0.34) + solid.panel("canonical", 1.4f, 0.86)

threeLines(
    faceLines,
    channel = "polytope",
    name = "canonical-gallery",
    height = 560,
    autoFrame = true,
    editable = false,
)
displayOpen("polytope")

viz("diagnostics", [run.initialDiagnostics, run.finalDiagnostics, orbits])
```

