# Field Document: solidsl_gallery

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 6 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Solid notation — folds: the Koch snowflake in O(N)

<!-- field-box id="koch_folds" index="0" -->

```edn [field-box id="koch_folds" role="properties"]
{"id" "koch_folds" "index" 0 "name" "Solid notation — folds: the Koch snowflake in O(N)" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Solid notation — folds: the Koch snowflake in O(N)" "_tombstone" false "frame" #afield/rect [2900.0 80.0 380.0 50.0] "autorun" false} "blockProperties" [{"name" "code" "language" "kotlin" "path" "koch_folds_code_.kt" "lines" 38 "characters" 1510 "sha256" "506f95fc011aa18c29a62366f370a2c38bc3638d353f09f4b42cc04fbd26212a"}]}
```

```kotlin [field-property box="koch_folds" name="code" path="koch_folds_code_.kt"]
import afield.lang.solidsl.*

/*
---- the Koch snowflake as a fold stack -----------------------------------------------
After Matt Keeter's snowflake SDF and Alexa Schor's fold version of his hexify step. Each
level is four folds around one third-size copy, so the expression grows by a constant
per level where six explicit copies grow it six-fold.
*/
fun isolines(level: Int): List<FLine> {
    val d = kochSnowflake(level).toField2()
    return [-0.12, -0.06, 0.0, 0.06, 0.12, 0.18].flatMap { iso ->
        generateIsoContours({ x, y -> d.at(x, y) }, -1.4, 1.4, -1.4, 1.4, 280, 280, iso).map { c ->
            fline {
                moveTo(c[0].x * 100, -c[0].y * 100)
                c.drop(1).forEach { lineTo(it.x * 100, -it.y * 100) }
                thickness = if (iso == 0.0) 2.0 else 1.0
                color =
                    if (iso < 0) vec(0.95, 0.55, 0.3, 1.0)
                    else if (iso == 0.0) vec(1, 1, 1, 1) else vec(0.4, 0.7, 1.0, 1.0)
            }
        }
    }
}

fun show(level: Int) {
    val fold = kochSnowflake(level)
    val naive = kochSnowflakeNaive(level)
    println(
        "level $level: fold ${fold.profileNodeCount()} nodes, ${fold.toGlsl2().length} GLSL chars; " +
            "naive ${naive.profileNodeCount()} nodes",
    )
    lines(*isolines(level).toTypedArray(), w = 420.0, h = 420.0, fitToSize = true)
}

show(4)
controlGroup("Koch snowflake") {
    slider("level", min = 1.0, max = 6.0, initialValue = 4.0) { show(it.toInt().coerceIn(1, 6)) }
}
```

## 2. Solid notation — refusals, and the hybrid build

<!-- field-box id="refusals" index="1" -->

```edn [field-box id="refusals" role="properties"]
{"id" "refusals" "index" 1 "name" "Solid notation — refusals, and the hybrid build" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Solid notation — refusals, and the hybrid build" "_tombstone" false "frame" #afield/rect [1960.0 80.0 380.0 50.0] "autorun" false} "blockProperties" [{"name" "code" "language" "kotlin" "path" "refusals_code_.kt" "lines" 103 "characters" 4542 "sha256" "285c4ee14731f6a751581e6303a5ed885d8e5d5761e2c8bea9ffaae009ae9f35"}]}
```

```kotlin [field-property box="refusals" name="code" path="refusals_code_.kt"]
import afield.geometry.solid.manifold.ManifoldLibrary
import afield.lang.solidsl.*

/*
---- a part that is half CSG and half field -------------------------------------------
A plate you could machine, unioned with a blob you could not: the fillet where the ball
meets the post lies on NEITHER of them, so no sequence of unions, intersections and
differences can produce it. The exact lowering says so instead of guessing.
*/
val fillet = 0.28

val machinable =
    cuboid(3.2, 3.2, 0.5) -
        unionOf(
            [-1.1 to -1.1, 1.1 to -1.1, -1.1 to 1.1, 1.1 to 1.1].map { (x, y) ->
                cylinder(2.0, 0.22, segments = 128).at(x, y, 0.0)
            },
        )
val organic = smoothUnion(
    sphere(0.62, segments = 128).at(0.0, 0.0, 0.95),
    cylinder(1.6, 0.28, segments = 128).at(0.0, 0.0, 0.45),
    k = fillet,
)
val part = machinable + organic

// ---------------------------------------------------------------------------------------

run {
    println("---- what this expression refuses, and why ----")
    part.allRefusals().forEach {
        println("  ${it.node}")
        println("    ${it.why}")
        println("    closable: ${it.closable}${if (it.missing.isNotBlank()) " — needs ${it.missing}" else ""}")
    }
    if (part.allRefusals().isEmpty()) println("  (nothing — every node has an exact CSG form)")
    println()

    // The catalogue, and why the last two refusals are a different kind from the first two.
    println("The catalogue, in full — try each of these:")
    listOf<Pair<String, SolidExpr>>(
        "smoothUnion(a, b, k)" to smoothUnion(sphere(1.0), cuboid(1.0, 1.0, 1.0), k = 0.2),
        "gyroid()" to gyroid(),
        "sphere(1).rounded(0.1)" to sphere(1.0).rounded(0.1),
        "sphere(1).shelled(0.05)" to sphere(1.0).shelled(0.05),
    ).forEach { (label, e) ->
        println("  %-24s %s".format(label, e.exactRefusal()!!.why.take(96) + "…"))
    }
    println()
    println("The last two are the interesting ones. They are NOT 'we did not get to it': an")
    println("exact-looking answer is available — Minkowski sum with a sphere — and it is the")
    println("WRONG answer, systematically, by up to that sphere's sagitta, in a direction that")
    println("does not shrink as the march refines. Filing that beside a smooth blend would")
    println("flatten a real distinction, so the reason says which kind it is.")
    println()

    if (!ManifoldLibrary.isAvailable) {
        println(ManifoldLibrary.describe())
        return@run
    }

    /*
    ---- the hybrid: the level set applied at the SMALLEST subtree that needs it -----------
    A naive fallback asks "does the whole tree lower exactly?" and marches everything if the
    answer is no — so one smooth blend anywhere costs a hundred-thousand-triangle
    approximation of a plate that was perfectly exact. This walks down instead.
    */
    val q = SolidQuality(segments = 128, edgeLengthFraction = 1.0 / 90.0)
    val build = part.buildSolid(q)
    println("---- the hybrid build ----")
    println(build.report())
    println()

    // What the naive version would have cost: one level set over the whole part, same edge length.
    val raw = part.bounds()!!
    val edge = maxOf(raw.size.x, raw.size.y, raw.size.z) / 90.0
    val naive =
        afield.geometry.solid.manifold.Solid.levelSet(raw.expandedBy(2.0 * edge), edge) { x, y, z ->
            part.toLevelSetField().at(x, y, z)
        }
    println("hybrid  ${build.solid.triangleCount} triangles")
    println("naive   ${naive.triangleCount} triangles for the same shape at the same edge length")
    println(
        "        — ${"%.2f".format(naive.triangleCount.toDouble() / build.solid.triangleCount)}x, and " +
            "the plate's six faces stay six faces",
    )
    println()

    val mesh = build.solid.toTriMesh()
    println("Field's own topology, sharing nothing with Manifold: watertight ${mesh.isWatertight()}")
    println("status ${build.solid.status} — guaranteed closed however the field behaved")

    showMesh(
        build.solid.toTriMesh(normals = true),
        channel = "hybrid",
        title = "exact where it can be, marched where it cannot",
        caption =
            "${build.solid.triangleCount} triangles · the plate and its four bores are exact CSG; " +
                "only the blended post was marched · the whole thing is still one guaranteed-closed solid",
        view = MeshView(yawDegrees = 36.0, pitchDegrees = 22.0, width = 720, height = 470),
    )
    naive.close()
    build.close()
}
```

## 3. Solid notation — folds and repeats in 3D: Menger and Sierpinski

<!-- field-box id="space_folds" index="2" -->

```edn [field-box id="space_folds" role="properties"]
{"id" "space_folds" "index" 2 "name" "Solid notation — folds and repeats in 3D: Menger and Sierpinski" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Solid notation — folds and repeats in 3D: Menger and Sierpinski" "_tombstone" false "frame" #afield/rect [3380.0 80.0 380.0 50.0] "autorun" false} "blockProperties" [{"name" "code" "language" "kotlin" "path" "space_folds_code_.kt" "lines" 45 "characters" 1844 "sha256" "c7ab94d9dba081fd31e400a84a52c8080b8f9346d4e84e3493034b59164d7728"}]}
```

```kotlin [field-property box="space_folds" name="code" path="space_folds_code_.kt"]
import afield.lang.solidsl.*

/*
---- folds and repeats in 3D --------------------------------------------------------------
The Menger sponge is a cube minus one repeated cross per level; the Sierpinski tetrahedron is
three folds around one half-size copy per level. Both grow by five nodes a level. The picture
is a slice through each (the sponge at z = 0.8, the tetrahedron at z = 0.05), its field marched at a few distances inside and out.
*/
fun slice(shape: SolidExpr, z: Double, dx: Double): List<FLine> {
    val d = shape.toField3()
    return [-0.04, 0.0, 0.06].flatMap { iso ->
        generateIsoContours({ x, y -> d.at(x, y, z) }, -1.2, 1.2, -1.2, 1.2, 170, 170, iso).map { c ->
            fline {
                moveTo(c[0].x * 120 + dx, -c[0].y * 120)
                c.drop(1).forEach { lineTo(it.x * 120 + dx, -it.y * 120) }
                thickness = if (iso == 0.0) 2.0 else 1.0
                color =
                    if (iso < 0) vec(0.95, 0.55, 0.3, 1.0)
                    else if (iso == 0.0) vec(1, 1, 1, 1) else vec(0.4, 0.7, 1.0, 1.0)
            }
        }
    }
}

fun show(level: Int) {
    val menger = mengerSponge(level)
    val sierpinski = sierpinskiTetrahedron(level)
    println(
        "level $level: Menger ${menger.nodeCount()} nodes, Sierpinski ${sierpinski.nodeCount()} nodes " +
            "(as explicit copies: ${sierpinskiTetrahedronNaive(level).nodeCount()})",
    )
    println("  Menger GLSL ${menger.toGlsl()}")
    println("  Sierpinski GLSL ${sierpinski.toGlsl()}")
    lines(
        *(slice(menger, 0.8, 0.0) + slice(sierpinski, 0.05, 330.0)).toTypedArray(),
        w = 700.0,
        h = 330.0,
        fitToSize = true,
    )
}

show(3)
controlGroup("Menger and Sierpinski") {
    slider("level", min = 0.0, max = 5.0, initialValue = 3.0) { show(it.toInt().coerceIn(0, 5)) }
}
```

## 4. Solid notation — one shape, two evaluations

<!-- field-box id="cross_check" index="3" -->

```edn [field-box id="cross_check" role="properties"]
{"id" "cross_check" "index" 3 "name" "Solid notation — one shape, two evaluations" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Solid notation — one shape, two evaluations" "_tombstone" false "frame" #afield/rect [80.0 80.0 380.0 50.0] "autorun" false} "blockProperties" [{"name" "code" "language" "kotlin" "path" "cross_check_code_.kt" "lines" 128 "characters" 6497 "sha256" "8132550ecc3726f62e8e150ed3223cb003acf43a57d9a6649f9346ef5425acce"}]}
```

```kotlin [field-property box="cross_check" name="code" path="cross_check_code_.kt"]
import afield.geometry.solid.manifold.ManifoldLibrary
import afield.lang.solidsl.*

/*
---- the shape, written once -------------------------------------------------------
Everything below reads THIS. Change a number and both evaluations follow, because the
shape is a value rather than a closure — which is the whole of what afield.lang.solidsl is.
*/
val boreRadius = 0.30 // the two side bores. Past ~0.55 they break into the slot;
// watch `genus` and the agreement react rather than the
// picture silently becoming wrong.
val slotWidth = 0.85
val quality = 192 // circular segments. This is the knob that sets the floor the
// two evaluations agree to — see the note further down.

val part =
    (cuboid(4.0, 2.6, 0.7) + cylinder(1.4, 0.8, segments = quality)) -
        cylinder(3.0, 0.42, segments = quality) -
        unionOf(
            [-1.45, 1.45].map { cylinder(3.0, boreRadius, segments = quality).at(it, 0.0, 0.0) },
        ) -
        Profile.rect(2.9, slotWidth).offset(0.22, segments = quality).extruded(3.0).at(0.0, 1.05, -1.5)

// -------------------------------------------------------------------------------------

run {

    // A closure cannot do any of the next four lines. `sdfUnion(sdfSphere(1.0), …)` prints as
    // "Function1<Vector3f, Float>", compares by identity, and cannot be asked how big it is.
    println(part)
    println()
    println("nodes           ${part.nodeCount()}")
    println("bounds          ${part.bounds()}")
    println("GLSL            ${part.toGlsl().statementCount} statements, step scale ${part.toGlsl().stepScale}")
    println("exact CSG path  ${part.exactRefusal()?.why ?: "available for every node"}")
    println("field notes     ${part.fieldNotes().size} place(s) where the distance is only sign-correct")
    part.fieldNotes().forEach { println("                - $it") }
    println()

    if (!ManifoldLibrary.isAvailable) {
        // Half the demonstration still works: the field lowering needs nothing installed.
        println(ManifoldLibrary.describe())
        println("Only one of the two evaluations is available, so there is nothing to cross-check.")
        showMesh(
            part.marchedMesh(SolidQuality(edgeLengthFraction = 1.0 / 110.0)),
            title = "afield.lang.solidsl through marching cubes",
            caption =
                "Install Manifold (brew install manifold) and re-run to get the exact CSG " +
                    "evaluation of the same expression beside it, and the agreement between them.",
            view = MeshView(yawDegrees = 34.0, pitchDegrees = 24.0, width = 720, height = 460),
        )
        return@run
    }

    /*
    ---- and now the same expression, twice -----------------------------------------------
    Side A: the distance field, sampled on a grid by Field's own marching cubes, in Kotlin.
    Side B: Manifold's exact boolean kernel, in C++, through Panama/FFM.
    */
    val q = SolidQuality(segments = quality, edgeLengthFraction = 1.0 / 110.0)
    val agreement = part.crossCheck(q)

    /*
    First: is side B actually independent of side A? If this shape had refused the exact path,
    side B would be a level set over the SAME field side A samples, and the two would agree
    even if the field were wrong. The property the two paths cannot share is edgeLength: the
    exact lowering has no edgeLength input at all, so refine the march and a genuinely exact
    solid CANNOT move.
    */
    println("---- is the comparison independent? ----")
    val coarse = part.buildSolid(SolidQuality(segments = quality, edgeLengthFraction = 1.0 / 40.0))
    val fine = part.buildSolid(SolidQuality(segments = quality, edgeLengthFraction = 1.0 / 110.0))
    val unmoved = coarse.solid.volume == fine.solid.volume && coarse.solid.triangleCount == fine.solid.triangleCount
    println("side B at h/40:  volume ${"%.9f".format(coarse.solid.volume)}, ${coarse.solid.triangleCount} triangles")
    println("side B at h/110: volume ${"%.9f".format(fine.solid.volume)}, ${fine.solid.triangleCount} triangles")
    println(
        if (unmoved) "bit-identical under a 2.75x refinement, so side B is exact CSG and owes side A nothing"
        else
            "MOVED with the march — this shape refused the exact path, so both sides are marching one " +
                "field and their agreement is self-consistency, not cross-validation",
    )
    coarse.close()
    fine.close()
    println()

    println("---- the measurement ----")
    println(agreement.report())

    /*
    The floor is not zero, and pretending otherwise would be the interesting lie. Manifold's
    circle is an inscribed n-gon; the field's is a circle. The deficit between them is
    computable from the segment count alone, and for a cylinder it is exact to every digit.
    */
    println("faceting floor at $quality segments: ${"%.3e".format(facetingDeficit(quality))}")
    println("  (a cylinder is a right prism over that n-gon, so its own volume deficit IS this")
    println("   number. Drop `quality` to 24 and watch the agreement above degrade to match.)")
    println()

    // A third opinion, on the marched surface, from code that shares nothing with either side.
    val marched = part.marchedMesh(q)
    println(
        "Field's own topology on the marched surface: watertight ${marched.isWatertight()}, " +
            "genus ${marched.genus()}, signed volume ${"%.5f".format(marched.signedVolume())}",
    )

    val exact = part.exactSolid(q).orThrow()
    showMesh(
        exact.toTriMesh(normals = true),
        channel = "exact",
        title = "B — Manifold's exact CSG",
        caption =
            "${exact.triangleCount} triangles · volume ${"%.5f".format(exact.volume)} · " +
                "genus ${exact.genus} · every boolean guaranteed to close",
        view = MeshView(yawDegrees = 34.0, pitchDegrees = 24.0, width = 700, height = 440),
    )
    showMesh(
        marched,
        channel = "marched",
        title = "A — the same expression, marched from its distance field",
        caption =
            "${marched.triangleCount} triangles · volume " +
                "${"%.5f".format(marched.signedVolume())} · the two disagree by " +
                "${"%.3e".format(agreement.relativeVolumeError)} relative, and their surfaces are never " +
                "more than ${"%.4f".format(agreement.deviation)} apart",
        view = MeshView(yawDegrees = 34.0, pitchDegrees = 24.0, width = 700, height = 440),
    )
    exact.close()
}
```

## 5. Solid notation — the same source as a GLSL raymarcher

<!-- field-box id="glsl_backend" index="4" -->

```edn [field-box id="glsl_backend" role="properties"]
{"id" "glsl_backend" "index" 4 "name" "Solid notation — the same source as a GLSL raymarcher" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Solid notation — the same source as a GLSL raymarcher" "_tombstone" false "frame" #afield/rect [1020.0 80.0 380.0 50.0] "autorun" false} "blockProperties" [{"name" "code" "language" "kotlin" "path" "glsl_backend_code_.kt" "lines" 62 "characters" 2740 "sha256" "ac7ecb51bbbd016f7bf1d598c1c0b6e15ddbf7d38029e4f6065ad55942daaf96"}]}
```

```kotlin [field-property box="glsl_backend" name="code" path="glsl_backend_code_.kt"]
import afield.lang.solidsl.*

/*
---- a shape that is worth ray-marching ----------------------------------------------
A twisted star column standing in a bored plate, blended where they meet. Change the
twist and re-run: the printed shader changes with it, because the shader is emitted
from the expression rather than written beside it.
*/
val twist = 140.0
val blend = 0.18

val column = Profile.star(6, 0.85, 0.42).extruded(2.4, twistDegrees = twist).at(0.0, 0.0, -1.2)
val plate = cuboid(3.6, 3.6, 0.5).at(0.0, 0.0, -1.35)
val scene = smoothUnion(column, plate, k = blend) - cylinder(4.0, 0.28, segments = 64)
// ---------------------------------------------------------------------------------------

val emitted = scene.toGlsl()

println("$emitted")
println()
println("A `(Vec3) -> Float` runs on the JVM and nowhere else. An expression tree walks")
println("into whatever language you like, and this is the third place this one goes:")
println()
println(emitted.glsl.lines().take(26).joinToString("\n"))
println("    ...  (${emitted.glsl.lines().size} lines in total)")
println()

/*
The emitted code is scalar single-assignment on purpose — no vec3 locals, no swizzles,
no loops. Any driver re-vectorises it in the first pass, and what it buys is a grammar
small enough that `SolidSLGlslTest` can parse the shader BACK and run it against the
Kotlin field. 29 shapes, 58,000 sampled points, worst disagreement 6.3e-15. That is a
measurement of the backend's fidelity, not a hope that two tree walks agree.
*/
println("step scale ${"%.3f".format(emitted.stepScale)}, for a slope of at most ${"%.3f".format(emitted.slope.bound)}")
emitted.slope.reasons.forEach { println("  - $it") }
println("where the field is not an exact distance:")
emitted.notes.forEach { println("  - $it") }
println()

// The simplifier, which only exists because the shape is a value.
println("---- what the simplifier can do ----")
val wasteful = differenceOf(
    [scene] + (0 until 40).map { cylinder(3.0, 0.12, segments = 32).at(-8.0 + it * 0.42, 0.0, 0.0) },
)
println("40 extra bores, most of them nowhere near the part:")
println("  ${wasteful.simplificationReport()}")
println("  Disjointness is decided from symbolic bounds — nothing sampled, nothing built.")
println()

/*
And the rule that is genuinely strange: a blend of radius zero IS a union, and a union
has an exact CSG form where a smooth blend never will. So simplifying can move an
expression off the level-set fallback and onto the exact path.
*/
val noBlend = smoothUnion(column, plate, k = 0.0)
println("a blend with k = 0:")
println("  ${noBlend.simplificationReport()}")
println()

println("---- the whole raymarch fragment, ready to paste ----")
println(scene.toRaymarchFragment())
```

## 6. Solid notation — how far a ray may step

<!-- field-box id="step_counts" index="5" -->

```edn [field-box id="step_counts" role="properties"]
{"id" "step_counts" "index" 5 "name" "Solid notation — how far a ray may step" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Solid notation — how far a ray may step" "_tombstone" false "frame" #afield/rect [3860.0 80.0 380.0 50.0] "autorun" false} "blockProperties" [{"name" "code" "language" "kotlin" "path" "step_counts_code_.kt" "lines" 67 "characters" 2828 "sha256" "c127092215d27952941f55f2dae305fda18072f13a469a67b84dd32ebed1410f"}]}
```

```kotlin [field-property box="step_counts" name="code" path="step_counts_code_.kt"]
import afield.lang.solidsl.*
import afield.lang.solidsl.study.*

/*
---- how far a ray may step -----------------------------------------------------------
One ray per pixel, coloured by how many steps it took: purple for a few, yellow for 80 or
more. White is where the steps were too long and the ray went past the first surface.
*/
val width = 480
val height = 360
val view = SolidView(yawDegrees = 25.0, pitchDegrees = 30.0, distance = 1.25)

// a drilled plate with one twisted ribbon standing on it
fun part(twist: Double): SolidExpr {
    val plate = cuboid(2.6, 1.8, 0.3) - cylinder(1.0, 0.3).at(0.7, 0.3, 0.0)
    val ribbon = Profile.rect(0.9, 0.06).extruded(1.4, twistDegrees = twist).at(-0.6, 0.0, 0.1)
    return plate + ribbon
}

val rules = ["each part's own slope", "one scale, from the steepest part", "0.4 of the field", "the whole field"]
var twist = 540.0
var rule = 0
var ready = false

fun show() {
    if (!ready) return
    val solid = part(twist)
    val field = solid.toField3()
    fun scaled(by: Double) = Field3 { x, y, z -> field.at(x, y, z) * by }
    val step = when (rule) {
        0 -> solid.toStepField()
        1 -> scaled(solid.slope().stepScale)
        2 -> scaled(0.4)
        else -> field
    }
    // the truth to compare with: a twentieth of the field at a time, until the ray is inside
    val careful = SolidCpuTracer.march(solid, width, height, view, scaled(0.05), maxSteps = 20_000, near = 0.0)
    val march = SolidCpuTracer.march(solid, width, height, view, step)

    fun surface(m: SolidCpuTracer.March, i: Int) = if (m.distances[i].isNaN()) 1e9 else m.distances[i]
    val missed = BooleanArray(width * height) { surface(march, it) > surface(careful, it) + 0.02 }
    val tired = BooleanArray(width * height) { missed[it] && march.distances[it].isNaN() && march.steps[it] == 160 }
    val passed = BooleanArray(width * height) { missed[it] && !tired[it] }
    val steps = Array(height) { y -> DoubleArray(width) { x -> march.steps[y * width + x].toDouble() } }
    val image = heatmapImage(steps, width = width, vmin = 0.0, vmax = 80.0, smooth = false, flipY = false)
    passed.forEachIndexed { i, past -> if (past) image.pixels[i] = 0xffffffff.toInt() }
    showImage(image.pixels, width, height, "steps")
    println(
        "${rules[rule]}: ${"%.1f".format(march.steps.average())} steps a ray, " +
            "${passed.count { it }} of ${passed.size} rays past a surface, " +
            "${tired.count { it }} out of steps",
    )
}

// when the box is run again each control hands back the value it was left at, so draw after them
controlGroup("March") {
    menu("step", rules) { index, _ ->
        rule = index
        show()
    }
    slider("twist", min = 0.0, max = 900.0, initialValue = 540.0) {
        twist = it
        show()
    }
}
ready = true
show()
```

