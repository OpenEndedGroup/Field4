# Field Document: rbf_sdf_corners

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Sharp corners from a sampled SDF

<!-- field-box id="rbf_sdf_corners" index="0" -->

### Narrative

From `code`

a rectangle's signed distance, negative inside, sampled on a coarse 10 x 10 grid over [-1, 1]²

```edn [field-box id="rbf_sdf_corners" role="properties"]
{"id" "rbf_sdf_corners" "index" 0 "name" "Sharp corners from a sampled SDF" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Sharp corners from a sampled SDF" "_tombstone" false "frame" #afield/rect [40.0 40.0 420.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rbf_sdf_corners_code_.kt" "lines" 54 "characters" 2265 "sha256" "2a21a0b8dfca4c3e7a1f0e82a5079f9e29712415e5fe599d5de6cd629e508583"}]}
```

```kotlin [field-property box="rbf_sdf_corners" name="code" path="rbf_sdf_corners_code_.kt"]
// a rectangle's signed distance, negative inside, sampled on a coarse 10 x 10 grid over [-1, 1]²
fun rectangle(x: Double, y: Double): Double {
    val qx = abs(x - 0.04) - 0.57
    val qy = abs(y - 0.05) - 0.52
    return hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0)
}
val n = 10
val field = rbfSdfReconstruction2D(::rectangle, extent = 1.0, n = n)
val marched = generateIsoContours(::rectangle, -1.0, 1.0, -1.0, 1.0, n, n, 0.0)
val rebuilt = generateIsoContours({ x, y -> field(x, y) }, -1.0, 1.0, -1.0, 1.0, 8 * n, 8 * n, 0.0)

fun outline(contours: List<List<Vec2>>, color: Vec4) =
    contours
        .filter { it.size >= 2 }
        .map { c ->
            polylineFrom(c, 0, closed = true).also {
                it.color = color
                it.thickness = 1.6
            }
        }
fun circle(cx: Double, cy: Double, r: Double) =
    polylineFrom(List(48) { vec(cx + r * cos(it * PI / 24), cy + r * sin(it * PI / 24)) }, 0, closed = true)

val truth = polylineFrom([vec(-0.53, -0.47), vec(0.61, -0.47), vec(0.61, 0.57), vec(-0.53, 0.57)], 0, closed = true).also {
    it.color = vec(1.0, 1.0, 1.0, 0.35)
    it.thickness = 1.0
}
val circles =
    field.bandSamples
        .filter { abs(it[2]) < 0.2 }
        .map { s ->
            circle(s[0], s[1], abs(s[2])).also {
                it.color = if (s[2] > 0) vec(0.98, 0.6, 0.4, 0.35) else vec(0.45, 0.7, 1.0, 0.35)
                it.thickness = 0.8
            }
        }
val implied = pointCloudFLine(field.impliedPoints, color = vec(1.0, 0.85, 0.3, 1.0), pointSize = 1.6)
val grid = pointCloudFLine(
    List((n + 1) * (n + 1)) { vec(-1.0 + 2.0 * (it % (n + 1)) / n, -1.0 + 2.0 * (it / (n + 1)) / n) },
    color = vec(1.0, 1.0, 1.0, 0.25),
    pointSize = 0.8,
)

showPlaneGrid(
    "tangent circles\nsamples within 0.2 of the edge; ${field.impliedPoints.size} implied points (yellow)" to
        (circles + truth + implied + grid),
    "marching squares, 10 x 10\ncorners cut off" to (listOf(truth, grid) + outline(marched, vec(0.62, 0.9, 1.0, 0.95))),
    "RBF through samples + implied points\nsame 10 x 10 samples" to
        (listOf(truth, grid) + outline(rebuilt, vec(1.0, 0.82, 0.42, 0.95))),
    columns = 3,
    cellWidth = 290,
    cellHeight = 290,
    yUp = true,
)
```

## 2. Marching cubes vs RBF, as solids

<!-- field-box id="rbf_sdf_shapes_3d" index="1" -->

### Narrative

From `code`

a cube, a union of two boxes, and a union of two cubes, one turned, each sampled on the same
coarse 10 x 10 x 10 grid

```edn [field-box id="rbf_sdf_shapes_3d" role="properties"]
{"id" "rbf_sdf_shapes_3d" "index" 1 "name" "Marching cubes vs RBF, as solids" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Marching cubes vs RBF, as solids" "_tombstone" false "frame" #afield/rect [40.0 140.0 420.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rbf_sdf_shapes_3d_code_.kt" "lines" 51 "characters" 2301 "sha256" "019e57d84b392a0a0aa8d8b2dc94666978a7f7d373f2170e88365897546ccbe4"}]}
```

```kotlin [field-property box="rbf_sdf_shapes_3d" name="code" path="rbf_sdf_shapes_3d_code_.kt"]
// a cube, a union of two boxes, and a union of two cubes, one turned, each sampled on the same
// coarse 10 x 10 x 10 grid
fun box(x: Double, y: Double, z: Double, c: Vec3, e: Vec3): Double {
    val qx = abs(x - c.x) - e.x
    val qy = abs(y - c.y) - e.y
    val qz = abs(z - c.z) - e.z
    return sqrt(max(qx, 0.0).pow(2) + max(qy, 0.0).pow(2) + max(qz, 0.0).pow(2)) + min(max(qx, max(qy, qz)), 0.0)
}
fun cube(x: Double, y: Double, z: Double) = box(x, y, z, vec(0.03, 0.04, -0.02), vec(0.55, 0.55, 0.55))
fun twoBoxes(x: Double, y: Double, z: Double) = min(
    box(x, y, z, vec(-0.13, -0.21, 0.02), vec(0.62, 0.34, 0.43)),
    box(x, y, z, vec(0.21, 0.17, -0.05), vec(0.31, 0.6, 0.36)),
)
// the turned cube is built with Field's own SDF helpers: a box at the origin, rotated about z, moved
val turn = PI / 7
val turned =
    sdfBox(vec(0.72, 0.72, 0.72))
        .rotated(Quat(0f, 0f, sin(turn / 2).f, cos(turn / 2).f))
        .translated(vec(0.24, 0.2, 0.12))
fun twoCubes(x: Double, y: Double, z: Double) =
    min(box(x, y, z, vec(-0.2, -0.16, -0.08), vec(0.4, 0.4, 0.4)), turned(vec(x, y, z)).toDouble())

val n = 10
val bounds = boundsAround(vec(0, 0, 0), 1.0)
// marching cubes straight on the samples
fun marched(sdf: (Double, Double, Double) -> Double) =
    marchingCubes({ p -> sdf(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }, bounds, n, n, n)
// the RBF reconstruction from the same samples, polygonized on a grid four times finer
fun rebuilt(sdf: (Double, Double, Double) -> Double): TriMesh {
    val field = rbfSdfReconstruction3D(sdf, extent = 1.0, n = n)
    return marchingCubes(
        { p -> field(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() },
        bounds,
        4 * n,
        4 * n,
        4 * n,
    )
}

showMeshGrid(
    "cube: marching cubes, 10³ samples" to marched(::cube),
    "cube: RBF from the same samples" to rebuilt(::cube),
    "two boxes: marching cubes" to marched(::twoBoxes),
    "two boxes: RBF from the same samples" to rebuilt(::twoBoxes),
    "two cubes, one turned: marching cubes" to marched(::twoCubes),
    "two cubes: RBF from the same samples" to rebuilt(::twoCubes),
    columns = 2,
    cellWidth = 340,
    view = MeshView(yawDegrees = 38.0, pitchDegrees = 30.0, wireframe = false),
    facts = false,
)
```

## 3. Two turned squares: convex and concave corners

<!-- field-box id="rbf_sdf_two_squares" index="2" -->

### Narrative

From `code`

two overlapping squares, the second turned by 1/14 of a turn: convex corners on the outside, and
two concave corners where the edges cross

```edn [field-box id="rbf_sdf_two_squares" role="properties"]
{"id" "rbf_sdf_two_squares" "index" 2 "name" "Two turned squares: convex and concave corners" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Two turned squares: convex and concave corners" "_tombstone" false "frame" #afield/rect [40.0 240.0 420.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rbf_sdf_two_squares_code_.kt" "lines" 45 "characters" 2101 "sha256" "c3d420ff90db9da93a6cb3e82ca2b6e8b72f0ddfedf737d663540db09ea65b92"}]}
```

```kotlin [field-property box="rbf_sdf_two_squares" name="code" path="rbf_sdf_two_squares_code_.kt"]
// two overlapping squares, the second turned by 1/14 of a turn: convex corners on the outside, and
// two concave corners where the edges cross
fun square(x: Double, y: Double, cx: Double, cy: Double, half: Double, angle: Double): Double {
    val dx = x - cx
    val dy = y - cy
    val u = abs(cos(angle) * dx + sin(angle) * dy) - half
    val v = abs(-sin(angle) * dx + cos(angle) * dy) - half
    return hypot(max(u, 0.0), max(v, 0.0)) + min(max(u, v), 0.0)
}
fun union(x: Double, y: Double) = min(square(x, y, -0.22, -0.17, 0.42, 0.0), square(x, y, 0.27, 0.21, 0.38, PI / 7))

val n = 12
val field = rbfSdfReconstruction2D(::union, extent = 1.0, n = n)
val marched = generateIsoContours(::union, -1.0, 1.0, -1.0, 1.0, n, n, 0.0)
val rebuilt = generateIsoContours({ x, y -> field(x, y) }, -1.0, 1.0, -1.0, 1.0, 8 * n, 8 * n, 0.0)
// the true outline, traced finely, to draw underneath
val truth = generateIsoContours(::union, -1.0, 1.0, -1.0, 1.0, 400, 400, 0.0)

fun outline(contours: List<List<Vec2>>, color: Vec4, thickness: Double) =
    contours
        .filter { it.size >= 2 }
        .map { c ->
            polylineFrom(c, 0, closed = true).also {
                it.color = color
                it.thickness = thickness
            }
        }
val under = outline(truth, vec(1.0, 1.0, 1.0, 0.4), 1.0)
val grid = pointCloudFLine(
    List((n + 1) * (n + 1)) { vec(-1.0 + 2.0 * (it % (n + 1)) / n, -1.0 + 2.0 * (it / (n + 1)) / n) },
    color = vec(1.0, 1.0, 1.0, 0.25),
    pointSize = 0.8,
)
val implied = pointCloudFLine(field.impliedPoints, color = vec(1.0, 0.85, 0.3, 1.0), pointSize = 1.4)

showPlaneGrid(
    "implied points\n${field.impliedPoints.size} from ${field.bandSamples.size} samples" to (under + grid + implied),
    "marching squares, 12 x 12\nevery corner cut" to (under + grid + outline(marched, vec(0.62, 0.9, 1.0, 0.95), 1.6)),
    "RBF from the same samples\nconvex corners sharp, concave ones still soft" to
        (under + grid + outline(rebuilt, vec(1.0, 0.82, 0.42, 0.95), 1.6)),
    columns = 3,
    cellWidth = 290,
    cellHeight = 290,
    yUp = true,
)
```

## 4. Error against grid resolution, 2D and 3D

<!-- field-box id="rbf_sdf_error" index="3" -->

### Narrative

From `code`

error against grid resolution: marching squares / cubes on the samples, and the RBF
reconstruction from the same samples, for a rectangle, a cube, and the unions of two turned
squares and two turned cubes

```edn [field-box id="rbf_sdf_error" role="properties"]
{"id" "rbf_sdf_error" "index" 3 "name" "Error against grid resolution, 2D and 3D" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Error against grid resolution, 2D and 3D" "_tombstone" false "frame" #afield/rect [40.0 340.0 420.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rbf_sdf_error_code_.kt" "lines" 182 "characters" 7312 "sha256" "321d716e87f82e689154ec178c730a97ee0cd16fedc7b3e38f7199bf77e1128e"}]}
```

```kotlin [field-property box="rbf_sdf_error" name="code" path="rbf_sdf_error_code_.kt"]
/*
error against grid resolution: marching squares / cubes on the samples, and the RBF
reconstruction from the same samples, for a rectangle, a cube, and the unions of two turned
squares and two turned cubes
*/
fun rectangle(x: Double, y: Double): Double {
    val qx = abs(x - 0.04) - 0.57
    val qy = abs(y - 0.05) - 0.52
    return hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0)
}
val outline =
    (0 until 800).map { k ->
        val t = (k % 200) / 200.0
        when (k / 200) {
            0 -> vec(-0.53 + 1.14 * t, -0.47)
            1 -> vec(0.61, -0.47 + 1.04 * t)
            2 -> vec(0.61 - 1.14 * t, 0.57)
            else -> vec(-0.53, 0.57 - 1.04 * t)
        }
    }
val sizes2 = [8, 12, 16, 24, 32]
val squares = sizes2.map { n ->
    SdfReconstructionError.hausdorff2D(
        generateIsoContours(::rectangle, -1.0, 1.0, -1.0, 1.0, n, n, 0.0),
        ::rectangle,
        outline,
    )
}
val rebuilt2 = sizes2.map { n ->
    val field = rbfSdfReconstruction2D(::rectangle, extent = 1.0, n = n)
    val contours = generateIsoContours({ x, y -> field(x, y) }, -1.0, 1.0, -1.0, 1.0, 8 * n, 8 * n, 0.0)
    SdfReconstructionError.hausdorff2D(contours, ::rectangle, outline)
}

fun cube(x: Double, y: Double, z: Double): Double {
    val qx = abs(x - 0.03) - 0.55
    val qy = abs(y - 0.04) - 0.55
    val qz = abs(z + 0.02) - 0.55
    return sqrt(max(qx, 0.0).pow(2) + max(qy, 0.0).pow(2) + max(qz, 0.0).pow(2)) + min(max(qx, max(qy, qz)), 0.0)
}
// points on the cube's six faces, for the distance from the true surface back to each mesh
val surface =
    (0..2).flatMap { axis ->
        listOf(-1.0, 1.0).flatMap { side ->
            (0..30).flatMap { a ->
                (0..30).map { b ->
                    val p = DoubleArray(3)
                    p[axis] = [0.03, 0.04, -0.02][axis] + side * 0.55
                    p[(axis + 1) % 3] = [0.03, 0.04, -0.02][(axis + 1) % 3] - 0.55 + 1.1 * a / 30
                    p[(axis + 2) % 3] = [0.03, 0.04, -0.02][(axis + 2) % 3] - 0.55 + 1.1 * b / 30
                    p
                }
            }
        }
    }
val bounds = boundsAround(vec(0, 0, 0), 1.0)
val sizes3 = [6, 8, 12, 16]
val cubes = sizes3.map { n ->
    val mesh = marchingCubes({ p -> cube(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }, bounds, n, n, n)
    SdfReconstructionError.mesh(mesh, ::cube, surface).first
}
val rebuilt3 = sizes3.map { n ->
    val field = rbfSdfReconstruction3D(::cube, extent = 1.0, n = n)
    val mesh = marchingCubes(
        { p -> field(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() },
        bounds,
        4 * n,
        4 * n,
        4 * n,
    )
    SdfReconstructionError.mesh(mesh, ::cube, surface).first
}

// a square or cube of half-size `half` at `c`, turned `angle` about z: its distance, and its outline
fun turned(p: DoubleArray, c: DoubleArray, half: Double, angle: Double): Double {
    val dx = p[0] - c[0]
    val dy = p[1] - c[1]
    val local = doubleArrayOf(
        cos(angle) * dx + sin(angle) * dy,
        -sin(angle) * dx + cos(angle) * dy,
        if (p.size > 2) p[2] - c[2] else 0.0,
    )
    val q = DoubleArray(p.size) { abs(local[it]) - half }
    return sqrt(q.sumOf { max(it, 0.0).pow(2) }) + min(q.max(), 0.0)
}
fun toWorld(l: DoubleArray, c: DoubleArray, angle: Double): DoubleArray {
    val xy = doubleArrayOf(c[0] + cos(angle) * l[0] - sin(angle) * l[1], c[1] + sin(angle) * l[0] + cos(angle) * l[1])
    return if (l.size > 2) xy + (c[2] + l[2]) else xy
}

val squareA = doubleArrayOf(-0.22, -0.17)
val squareB = doubleArrayOf(0.27, 0.21)
fun twoSquares(x: Double, y: Double) =
    min(turned(doubleArrayOf(x, y), squareA, 0.42, 0.0), turned(doubleArrayOf(x, y), squareB, 0.38, PI / 7))
val unionOutline =
    listOf(squareA to 0.42 to 0.0, squareB to 0.38 to PI / 7)
        .flatMap { (ch, angle) ->
            val (c, half) = ch
            (0 until 1200).map { k ->
                val t = -half + 2 * half * (k % 300) / 300
                val l = when (k / 300) {
                    0 -> doubleArrayOf(t, -half)
                    1 -> doubleArrayOf(half, t)
                    2 -> doubleArrayOf(-t, half)
                    else -> doubleArrayOf(-half, -t)
                }
                toWorld(l, c, angle)
            }
        }
        .filter { abs(twoSquares(it[0], it[1])) < 1e-7 }
        .map { vec(it[0], it[1]) }
val unionSquares = sizes2.map { n ->
    SdfReconstructionError.hausdorff2D(
        generateIsoContours(::twoSquares, -1.0, 1.0, -1.0, 1.0, n, n, 0.0),
        ::twoSquares,
        unionOutline,
    )
}
val unionRebuilt2 = sizes2.map { n ->
    val field = rbfSdfReconstruction2D(::twoSquares, extent = 1.0, n = n)
    SdfReconstructionError.hausdorff2D(
        generateIsoContours({ x, y -> field(x, y) }, -1.0, 1.0, -1.0, 1.0, 8 * n, 8 * n, 0.0),
        ::twoSquares,
        unionOutline,
    )
}

val cubeA = doubleArrayOf(-0.2, -0.16, -0.08)
val cubeB = doubleArrayOf(0.24, 0.2, 0.12)
fun twoCubes(x: Double, y: Double, z: Double) =
    min(turned(doubleArrayOf(x, y, z), cubeA, 0.4, 0.0), turned(doubleArrayOf(x, y, z), cubeB, 0.36, PI / 7))
val unionSurface =
    listOf(cubeA to 0.4 to 0.0, cubeB to 0.36 to PI / 7)
        .flatMap { (ch, angle) ->
            val (c, half) = ch
            (0..2).flatMap { axis ->
                listOf(-1.0, 1.0).flatMap { side ->
                    (0..30).flatMap { a ->
                        (0..30).map { b ->
                            val l = DoubleArray(3)
                            l[axis] = side * half
                            l[(axis + 1) % 3] = -half + 2 * half * a / 30
                            l[(axis + 2) % 3] = -half + 2 * half * b / 30
                            toWorld(l, c, angle)
                        }
                    }
                }
            }
        }
        .filter { abs(twoCubes(it[0], it[1], it[2])) < 1e-7 }
val unionCubes = sizes3.map { n ->
    val mesh =
        marchingCubes({ p -> twoCubes(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }, bounds, n, n, n)
    SdfReconstructionError.mesh(mesh, ::twoCubes, unionSurface).first
}
val unionRebuilt3 = sizes3.map { n ->
    val field = rbfSdfReconstruction3D(::twoCubes, extent = 1.0, n = n)
    val mesh = marchingCubes(
        { p -> field(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() },
        bounds,
        4 * n,
        4 * n,
        4 * n,
    )
    SdfReconstructionError.mesh(mesh, ::twoCubes, unionSurface).first
}

val single = Chart("one rectangle, one cube: Hausdorff distance", "grid cells per side", "error (log)", null)
single.yKind = ScaleKind.LOG
single.line("marching squares, rectangle", sizes2, squares)
single.line("RBF, rectangle", sizes2, rebuilt2)
single.line("marching cubes, cube", sizes3, cubes)
single.line("RBF, cube", sizes3, rebuilt3)
showChart(single, channel = "single")

val unions = Chart("two squares, two cubes: Hausdorff distance", "grid cells per side", "error (log)", null)
unions.yKind = ScaleKind.LOG
unions.line("marching squares, two squares", sizes2, unionSquares)
unions.line("RBF, two squares", sizes2, unionRebuilt2)
unions.line("marching cubes, two cubes", sizes3, unionCubes)
unions.line("RBF, two cubes", sizes3, unionRebuilt3)
showChart(unions, channel = "unions")
```

## 5. Edge wobble by distance from the corner

<!-- field-box id="rbf_sdf_edge" index="4" -->

### Narrative

From `code`

the largest |field| on the rectangle's outline, binned by distance to the nearest corner in cells

```edn [field-box id="rbf_sdf_edge" role="properties"]
{"id" "rbf_sdf_edge" "index" 4 "name" "Edge wobble by distance from the corner" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Edge wobble by distance from the corner" "_tombstone" false "frame" #afield/rect [40.0 440.0 420.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rbf_sdf_edge_code_.kt" "lines" 35 "characters" 1446 "sha256" "e7764c5893ee1aa9dd3b78365c62bdc8e2ce6f3012e2c0e55f0fe2828e7bd708"}]}
```

```kotlin [field-property box="rbf_sdf_edge" name="code" path="rbf_sdf_edge_code_.kt"]
// the largest |field| on the rectangle's outline, binned by distance to the nearest corner in cells
fun rectangle(x: Double, y: Double): Double {
    val qx = abs(x - 0.04) - 0.57
    val qy = abs(y - 0.05) - 0.52
    return hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0)
}
val n = 16
val cell = 2.0 / n
val corners = [vec(-0.53, -0.47), vec(0.61, -0.47), vec(0.61, 0.57), vec(-0.53, 0.57)]
val outline =
    (0 until 1600).map { k ->
        val a = corners[k / 400]
        val b = corners[(k / 400 + 1) % 4]
        val t = (k % 400) / 400.0
        vec(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    }
val snapOff = RbfSdfReconstruction2D(::rectangle, -1.0, 1.0, -1.0, 1.0, n, n, flatTolerance = 0.0)
val snapOn = rbfSdfReconstruction2D(::rectangle, extent = 1.0, n = n)
val bins = (0 until 8).map { it * 0.5 + 0.25 }
fun worst(field: RbfSdfReconstruction2D) = bins.map { mid ->
    outline
        .filter { p ->
            abs(corners.minOf { hypot((p.x - it.x).toDouble(), (p.y - it.y).toDouble()) } / cell - mid) < 0.25
        }
        .maxOf { abs(field(it.x.toDouble(), it.y.toDouble())) }
}
val chart = Chart(
    "rectangle, 16 cells: edge error by distance from the corner",
    "cells from the nearest corner",
    "largest |field|",
    null,
)
chart.line("RBF only (flatTolerance = 0)", bins, worst(snapOff))
chart.line("with tangent-line snap (default)", bins, worst(snapOn))
showChart(chart, channel = "edge")
```

