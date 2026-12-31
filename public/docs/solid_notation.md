# A solid, written down: `afield.lang.solidsl`

SolidSL is a way to write down a 3D part (a bracket, a knob, a bored block) once, and then turn
that description into whatever you need next: a triangle mesh to look at or print, an exact
solid that is safe to cut holes from, or a shader that draws it live on the GPU.
[Talking a solid into existence](solid_conversation.md) builds one in AI4 chat, from a sphere to a
glowing bronze lamp.

Because the description is kept, every face of the solid has a name. You can click a face to find out which piece
made it, draw on it, or say which faces of two parts have to touch. This desk lamp is held together by nothing else:

<video controls playsinline preload="metadata" style="max-width:100%;height:auto" aria-label="A desk lamp whose shade is dragged by a yellow handle; the arms fold and the lamp turns on its foot to follow." src="assets/solid_notation/lamp_drag.mp4"></video>

[Every face has a name](#every-face-has-a-name) and [Parts that fit together](#parts-that-fit-together) show how.

You write the part as ordinary Kotlin: `cuboid(4, 2.6, 0.7) - cylinder(3.0, 0.42)` is a block
with a hole through it. That expression does not compute any geometry yet. It builds a small tree
that records "a cuboid, minus a cylinder", and the tree is the shape. Each output is a
separate reading of the same tree. A document you can open and run is
[at the bottom of the page](#open-this); the reference for
[`SolidExpr`](reference/graphics.md#solidexpr-kt-solidexpr),
[`Profile`](reference/graphics.md#solidexpr-kt-profile),
[`SolidLowering`](reference/graphics.md#solidexact-kt) and
[`SolidTemplate`](reference/graphics.md#solidgradient-kt-solidtemplate) covers every
declaration used here.

Field already has a way to build shapes from signed distance functions (SDFs): functions that
take a point and return how far it is from the surface, negative inside. `mesh_sdf.kt` holds them,
and marching cubes turns one into a mesh. SolidSL keeps that as one of its outputs, but turns the
order around: in `mesh_sdf.kt` the function is the shape, while in SolidSL the tree is the shape
and the distance function is computed from it. `mesh_sdf.kt` declares

```diffstatic {data-lang=kotlin}
typealias ScalarField3D = (Vec3) -> Float
```

and builds its primitives and combinators on top of it: `sdfSphere`, `sdfBox`, `sdfTorus`,
`sdfUnion`, `sdfSmoothUnion`, `twisted`, `repeated`. Every one of them returns a Kotlin lambda, and a
lambda cannot be printed, compared, serialized, rewritten, or emitted as GLSL.
[RectSL](rectsl_examples.md)'s 2D tracks are expression trees for that reason, and SolidSL does the
same in three dimensions. Here is one part, and the four things you can ask of it:

```diffstatic {data-lang=kotlin}
val part =
    (cuboid(4, 2.6, 0.7) + cylinder(1.4, 0.8)) -
        cylinder(3.0, 0.42) -
        Profile.rect(2.9, 0.85).offset(0.22).extruded(3.0).at(0, 1.05, -1.5)

part.toScalarField() // (Vec3) -> Float — marchable, and everything mesh_sdf.kt does
part.exactSolid() // Manifold's exact CSG — a guaranteed-closed Solid, or a stated refusal
part.toGlsl() // float sdSolid(vec3 p) — a real-time raymarch of the same source
part.simplified() // a smaller expression that means the same thing
println(part) // Difference(children=[Union(children=[Cuboid(x=4.0, …
```

## The vocabulary

Solids, booleans, transforms, and a 2D `Profile` you sweep into the third dimension. Everything else
in the package reads a tree built from these.

<div class="field-data-table" markdown>

<div class="field-reference" data-code-lang="kotlin" markdown>

| Example | Behavior |
| --- | --- |
| `sphere(1.0)` | Constructs a sphere centred on the origin. Its radius uses the same coordinate units as the rest of the expression. |
| `cuboid(2.0, 1.0, 0.5)` / `cuboid(1.0)` | Constructs an origin-centred box from full extents, or a cube from one side length. Dimensions are not half-extents. |
| `cylinder(2.0, 0.5, 0.25)` / `cone(2.0, 0.5)` | Builds a cylinder or frustum along z, centred on the origin. The cone is the zero-top-radius case, with its tip at positive half-height. |
| `torus(1.0, 0.2)` | Revolves a circular tube around the z axis, with the ring in the XY plane. The major radius is the ring radius and the minor radius is the tube radius. |
| `gyroid(3.0, 0.2)` | Defines an unbounded gyroid sheet field. Intersect it with a finite shape before expecting a bounded object. |
| `Profile.circle(0.5)` / `Profile.rect(1.0, 0.5)` | Builds a two-dimensional circular or rectangular profile. Extrude or revolve it to create a solid. |
| `Profile.star(5, 1.0, 0.4)` / `Profile.polygon(points)` | Builds a star from alternating radii or a polygon from supplied points. The profile can then enter the same sweep and Boolean operations. |
| `profile.offset(0.1)` | Offsets the profile boundary before a sweep. Use a profile offset when the two-dimensional cross-section is what should grow. |
| `profile.folded(60.0)` / `profile.hexFolded()` | Folds the plane across a line through the origin at the given angle, so the profile's right half and its mirror image cost one evaluation; `hexFolded` is four folds giving the six-fold symmetry of a hexagon. See [folds](#folds-the-koch-snowflake-in-on). |
| `solid.folded(1, 0, 0)` / `octantFolded()` / `tetraFolded()` / `solid.repeated(1, 1, 1, count = 2)` | Folds space across a plane, or repeats a solid on a grid, for one evaluation of the child; see [folds and repeats in 3D](#folds-and-repeats-in-3d). |
| `profile.translated(1.0, 0.0).turned(30.0)` | Moves and rotates the profile in its plane. Rotation is in degrees. |
| `profile.sized(2.0)` | Scales a profile before extrusion or revolution. This changes the cross-section rather than the later solid’s height. |
| `profile.extruded(2.0, twistDegrees = 45.0)` | Sweeps the profile through the given height with optional twist in degrees. The result is a three-dimensional expression. |
| `profile.revolved(360.0)` | Revolves a profile through the supplied angle in degrees. A full turn closes the revolution around its axis. |
| `shape.at(1.0, 0.0, 0.0)` | Translates a solid expression by the given displacement. The source expression is retained as a child of the transform. |
| `shape.turned(0.0, 0.0, 45.0)` | Rotates about the origin using Euler angles in degrees, applied x then y then z. Translation order therefore matters. |
| `shape.sized(2.0)` / `shape.sized(2.0, 1.0, 0.5)` | Scales uniformly or separately along each axis. Use the uniform form when proportions should remain unchanged. |
| `shape.mirrored(1.0, 0.0, 0.0)` | Reflects across the plane specified by its normal. This reverses the side of the shape along that normal. |
| `shape.rounded(0.1)` / `shape.shelled(0.1)` | Rounds the field boundary outward by `0.1`, or creates a shell with wall thickness `0.2` (twice the argument). These field operations require sampled lowering when the exact backend cannot represent them. |
| `a + b` / `a - b` / `a and b` | Forms union, ordered subtraction or intersection. The same Boolean spellings apply to profiles; subtraction removes b from a. |
| `unionOf(listOf(a, b, c))` / `differenceOf(listOf(a, b, c))` / `intersectionOf(listOf(a, b, c))` | Combines more than two solids in one expression. Difference preserves the first shape and removes the later shapes. |
| `smoothUnion(a, b, 0.2)` / `smoothDifference(a, b, 0.2)` | Blends field boundaries with the supplied smoothing scale. Use sampled lowering for these smooth combinations. |

</div>

</div>

One knob controls resolution for the whole tree. `SolidQuality(segments = 64, edgeLengthFraction =
1.0 / 55.0)` sets how many sides a circle gets on the exact path and how fine the march is where one
is needed; `segments = 0` lets the backend choose per radius.

Each primitive built through `buildSolid` and drawn in its own panel, with a swept star profile for
the sixth. `gyroid` is missing because this picture goes through the exact path and the gyroid is the
one primitive with no exact form — see [refusals](#refusals-are-in-the-type).

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/vocabulary.png" wait="8.0" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

// Every panel frames its own bounds, so the small shapes are not lost beside the large ones.
val q = SolidQuality(segments = 64, edgeLengthFraction = 1.0 / 55.0)
// toTriMesh copies the geometry before the native build closes.
fun mesh(e: SolidExpr) =
    e.buildSolid(q).use { build ->
        build.solid.toTriMesh(normals = true)
    }

threeGrid(
    "sphere(1.0)" to mesh(sphere(1.0)),
    "cuboid(1.6, 1.2, 0.8)" to mesh(cuboid(1.6, 1.2, 0.8)),
    "cylinder(1.6, 0.7)" to mesh(cylinder(1.6, 0.7)),
    "cone(1.6, 0.8)" to mesh(cone(1.6, 0.8)),
    "torus(1.0, 0.32)" to mesh(torus(1.0, 0.32)),
    "star(6).extruded(twist 90)" to mesh(Profile.star(6, 0.9, 0.45).extruded(1.2, twistDegrees = 90.0)),
    channel = "vocab",
    columns = 3,
    height = 470,
    view = MeshView(width = 300, height = 210, yawDegrees = 32.0, pitchDegrees = 16.0, wireframe = true),
)
```

![Six panels in two rows of three: a sphere; a rectangular block drawn with only a few large triangles per face; a cylinder lying at an angle with its flat end visibly faceted into straight segments; a cone seen close to base-on with its apex to the lower left; a torus; and a six-pointed star column seen nearly end-on, its points sweeping round as the extrusion twists. All are flat grey with the triangle wireframe drawn, each framed to its own bounds so the small shapes are not lost beside the large ones](assets/solid_notation/vocabulary.png)

In the cylinder and the cone panels, `cylinder(1.6, 0.7)` with `segments = 64` comes out of the
exact path as a 64-gon prism, and the straight segments are visible around the flat end. Raise `segments`
and the silhouette tightens. The field lowering of the same expression has a true circular
cross-section at every resolution, and is wrong in a different way instead.

## Two lowerings of one source

There are two ways to turn a `SolidExpr` into geometry. Use `toScalarField()` to get a distance
field for marching cubes, or `exactSolid()` to hand the tree to [Manifold](manifold.md) for exact
CSG. Pick the one that gives you the geometry you need next.

<div class="field-data-table" markdown>

| Property | `toScalarField()` | `exactSolid()` |
|---|---|---|
| what the shape becomes | a distance field, sampled on a grid | a CSG tree, evaluated exactly |
| how a surface appears | marching cubes, `O(h²)` | it **is** the surface |
| a cylinder is | a true cylinder | an inscribed *n*-gon prism |
| a smooth blend is | native | **refused**, with a reason |
| a gyroid is | native | **refused** |
| runs on a GPU | yes, via `toGlsl()` | no |
| safe to subtract from | not reliably | always |

</div>

The practical consequence is a rule about which knob to turn. On the exact path the mesh is as coarse
as the shape allows — a flat face is two triangles, an L-bracket cut from a plate is **20 triangles**
where the marched version of the same expression is 71,288 — and refining the march does nothing at
all, because there is no march. What you turn there is `segments`. On the field path, refining the
march improves a polyhedral shape and bottoms out on a curved one at Manifold's faceting floor, so
past a certain point you are paying for triangles that buy nothing.

`crossCheck` builds a shape both ways and compares volume, area, genus and a symmetric Hausdorff
distance, which is how the two are held to each other; [`dev_docs/SOLIDSL_AGREEMENT.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/SOLIDSL_AGREEMENT.md) records what
that costs and where the floors are.

## Refusals are in the type

`exactSolid()` does not return a `Solid`. It returns a `SolidLowering`, which is either the solid or
a refusal carrying a sentence about why, following `RectSLFnLowering`'s convention: a `null` invites
a caller to substitute something plausible, and an exception loses the reason at the first
`runCatching`.

```diffstatic {data-lang=kotlin}
when (val l = shape.exactSolid()) {
    is SolidLowering.Lowered -> println("volume ${l.value.volume}, genus ${l.value.genus}")
    is SolidLowering.Refused -> println("no exact form: ${l.why}")
}
```

There are two flavours:

| node | why | flavour |
|---|---|---|
| `SmoothUnion`, `SmoothDifference` | the fillet surface lies on **neither** operand, so no union, intersection or difference of the two can produce it | permanent |
| `Gyroid` | a trigonometric field on all of space, not a bounded volume | permanent |
| `Round` | `minkowskiSum` with a sphere *exists* — but that sphere is an inscribed polyhedron, so the result is strictly inside the true offset by up to its sagitta, and **refining the march does not close a gap that is not the march's** | would not converge |
| `Shell` | a grow minus an erode: `Round`'s error twice over, with a concave decomposition between them | would not converge |

The difference between the flavours is whether an exact-looking answer exists. A permanent refusal
has none. A would-not-converge refusal has one available and it is wrong by up to the sagitta of a
polyhedral ball, in a direction refining the march cannot close.

Every node in that table still draws: the field lowering takes all of them, so a refusal costs you
the exact backend, not the shape. `allRefusals()` lists every refusal in a
tree, and `exactRefusal()` answers the yes-or-no.

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/refusals.png" wait="8.0" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

val q = SolidQuality(segments = 64, edgeLengthFraction = 1.0 / 70.0)

val blend = smoothUnion(sphere(0.5).at(0.0, 0.0, 1.0), cylinder(1.9, 0.26), k = 0.28)
val rounded = cuboid(1.2, 1.2, 1.2).rounded(0.18)
// A shelled sphere is a sphere from the outside, so cut it open — otherwise the picture
// shows nothing the plain sphere does not.
val shellCut = sphere(0.9).shelled(0.08) - cuboid(1.2, 1.2, 1.2).at(0.9, 0.0, 0.9)
// The gyroid has no window of its own and borrows the cuboid's, which is the bounds story below.
val gyr = gyroid(6.0, 0.30) and cuboid(2.6, 2.6, 2.6)

["blend" to blend, "rounded" to rounded, "shell" to shellCut, "gyroid" to gyr].forEach { (n, e) ->
    println("%-8s refuses=%s".format(n, e.exactRefusal() != null))
}

threeGrid(
    "smoothUnion(k = 0.28)" to blend.marchedMesh(q),
    "cuboid.rounded(0.18)" to rounded.marchedMesh(q),
    "sphere.shelled(0.08), cut open" to shellCut.marchedMesh(q),
    "gyroid(6.0) and cuboid(2.6)" to gyr.marchedMesh(q),
    channel = "refusals",
    columns = 2,
    height = 540,
    view = MeshView(width = 330, height = 250, yawDegrees = 24.0, pitchDegrees = 8.0, wireframe = true),
)
```

![Four panels. Top left, a ball with a cylindrical post emerging from it, the two merging into each other without a crease at the join. Top right, a cube whose edges and corners are all rounded, drawn in a dense uniform mesh. Bottom left, a sphere with a rectangular notch cut out of its side, the opening revealing a hollow interior and a wall of visible, even thickness. Bottom right, a triply periodic lattice of smooth interlocking surfaces filling a cube and cut off flat at the cube's six faces](assets/solid_notation/refusals.png)

Every `Profile` node lowers exactly, `Profile.offset` included, because
`Section.offset(d, JoinType.ROUND)` is the Minkowski sum with a disc, which is what `sdf − d` means.
So a rounded *slot* has an exact form where a rounded *solid* does not: Clipper offsets a 2D region
as a region, and the 3D case has to go through a polyhedral ball.

## The hybrid: march the smallest subtree that needs it

A naive fallback asks "does the whole tree lower exactly?" and marches everything if the answer is
no. One smooth blend anywhere then buys a hundred-thousand-triangle approximation of a plate that
was perfectly exact. `buildSolid` walks down instead.

```diffstatic {data-lang=kotlin}
(plate + smoothUnion(ball, post, k = 0.28)).buildSolid().use { build ->
    println(build.report())
}

// hybrid: 1 subtree(s) marched, the rest exact (39552 triangles, genus 4)
//   marched SmoothUnion at edgeLength 0.0416 — a smooth blend's fillet surface lies on neither operand…
```

Measured on that part: **39,552 triangles against 110,168** for the naive whole-tree march at the
same edge length, a factor of 2.79. The plate's six faces stay six faces, and the result is still
one guaranteed-closed Manifold solid, because the exact operand and the marched one meet in a real
batch boolean.

How much the hybrid saves depends on the part. The plate below is smaller relative to its boss, so
the marched subtree's bounds cover most of the shape and the triangle counts come out close:
**29,632 against 31,240**. The difference is in where the triangles go, which the
*tessellation* in the two panels shows. On the left the plate is a handful of large triangles
with long diagonals across each face, and each bore is a clean swept strip: those are exact planes
and exact cylinders, and they are coarse because a plane needs two triangles and no more. Only the
blended boss carries a fine mesh, because only the boss was sampled. On the right the same part is
uniformly dense: the flat faces are diced into thousands of triangles that buy nothing, because
marching cubes has no way to know a plane is a plane. The code builds the part both ways and draws
them side by side:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/hybrid.png" wait="8.0" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

val q = SolidQuality(segments = 96, edgeLengthFraction = 1.0 / 80.0)

val plate = cuboid(3.2, 2.2, 0.42)
val bores = unionOf(
    [-1.1 to -0.7, 1.1 to -0.7, -1.1 to 0.7, 1.1 to 0.7].map { (x, y) ->
        cylinder(2.0, 0.30, segments = 96).at(x, y, 0.0)
    },
)
val boss = smoothUnion(
    sphere(0.42, segments = 96).at(0.0, 0.0, 0.62),
    cylinder(1.1, 0.26, segments = 96).at(0.0, 0.0, 0.30),
    k = 0.22,
)
val part = (plate - bores) + boss

part.buildSolid(q).use { build ->
    println(build.report())
    val naive = part.marchedMesh(q)
    println("hybrid ${build.solid.triangleCount} triangles, naive ${naive.triangleCount}")

    threeGrid(
        "buildSolid — exact plate, marched boss" to build.solid.toTriMesh(normals = true),
        "marchedMesh — everything approximated" to naive,
        channel = "hybrid",
        columns = 2,
        height = 360,
        view = MeshView(width = 360, height = 300, yawDegrees = 34.0, pitchDegrees = 24.0, wireframe = true),
    )
}
```

![Two panels of the same part: a rectangular plate with four corner holes and a domed boss blended into its centre. The left panel, the hybrid build, draws the plate as a handful of large flat triangles with long diagonals and the bores as clean swept strips, while only the central boss carries a fine mesh. The right panel, fully marched, is uniformly finely triangulated everywhere including the flat faces](assets/solid_notation/hybrid.png)

The hybrid build needs the expression to know its own extent, which a closure cannot tell you:
`SolidExpr.bounds()` is computed **symbolically**, with nothing sampled and nothing
built. It is also what lets `gyroid() and cuboid(2, 2, 2)` work at all: the gyroid child has no
window of its own and borrows its parent's.

## The same source as a shader

Two calls turn an expression into GLSL:

```diffstatic {data-lang=kotlin}
val emitted = scene.toGlsl() // GlslSolid(sdSolid, 174 statements, stepScale 0.756, 2 note(s))
println(scene.toRaymarchFragment()) // sphere tracing, a normal, two lights, ready to paste
```

`toRaymarchFragment()` hands back a whole fragment shader, with the normal taken from the field's
gradient. `toGlsl()` is the function alone, if you have a pipeline of
your own to put it in.

Both write the solid's numbers into the shader, so changing one means compiling it again. To move and resize
solids while a shader runs, draw them into [a scene of closures](closures_on_the_gpu.md#solids), which
keeps the numbers in a buffer.

The fragment shader reads three push constants: the target's size in pixels, a time that turns the
camera about the part, and a camera distance in multiples of the part's radius. A box beneath a
renderer draws it on a fullscreen triangle with `SOLID_RAYMARCH_VERTEX`, the vertex shader that goes
with it, and binds the three on the triangle. This is the plate and boss from the hybrid section,
sphere-traced on the GPU instead of meshed:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/raymarched.png" alt="the hybrid section's part sphere-traced in a native render window: a pale blue-grey rectangular plate seen from above at an angle, four round bores through its corners showing the dark background through the nearest one, and the smooth domed boss rising from its centre, lit by a key light from the upper left" wait="4" timeout="120" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="solid-raymarched"}
import afield.lang.solidsl.*

val plate = cuboid(3.2, 2.2, 0.42)
val bores = unionOf(
    [-1.1 to -0.7, 1.1 to -0.7, -1.1 to 0.7, 1.1 to 0.7].map { (x, y) ->
        cylinder(2.0, 0.30).at(x, y, 0.0)
    },
)
val boss = smoothUnion(sphere(0.42).at(0.0, 0.0, 0.62), cylinder(1.1, 0.26).at(0.0, 0.0, 0.30), k = 0.22)
val part = (plate - bores) + boss

// the generated GLSL is this module's fragment shader
val shader = Module(
    parameters(renderer) {
        vertex = SOLID_RAYMARCH_VERTEX
        fragment = part.toRaymarchFragment()
        depthTest = false
    },
).pointer()

val quad = fullscreenTriangle(shader)
shader += "quad" to quad
quad.push.bind("uResolution") { vec(window.width.toFloat(), window.height.toFloat()) }
quad.push.bind("uTime") { 1.2f }
quad.push.bind("uCameraDistance") { 1.6f }
renderer += "solid" to shader
```

The emitted code is straight-line, single-assignment and entirely scalar — no `vec3` locals, no
swizzles, no loops. GPU drivers re-vectorise it anyway, and code that plain is easy to parse back,
which is how the emitter is tested.

### How far a ray may step {#how-far-a-ray-may-step}

Sphere tracing moves a ray forward by the field's value, over and over, until the value is near zero. That
is safe as long as the value is never more than the distance to the surface. The field does not have to be an
exact distance for that. It only has to climb no faster than 1, because a field that reads
0.5 then cannot reach zero in less than 0.5.

Every primitive has a slope of at most 1, and booleans keep it: `min` and `max` take their slope from
whichever child they pick. Outside the rim of a cut the field reads less than the distance, so a ray
takes an extra step or two there and passes nothing. Smooth blends, `rounded`, `shelled`, folds and
scales keep it too. Three things do not:

- A twisted or tapered `Extrude` is steeper than 1 by an amount that depends on the twist per unit of height
  and on how far the profile reaches from the axis.
- A `Gyroid` has a slope of up to √3 times its `scale`.
- A `Repeat` jumps at its cell walls unless its child is symmetric about the middle of the cell. Then
  the copy next door can be nearer than the field says.

`slope()` reads a bound off the expression and says which nodes are to blame, and `toGlsl()` carries it.
Multiply the field by `stepScale` when you march it in a shader of your own:

```diffstatic {data-lang=kotlin}
val post = Profile.rect(2.0, 0.6).extruded(2.0, twistDegrees = 90.0)
println(post.slope().bound) // 1.272
println(post.toGlsl().stepScale) // 0.786, which is 1 / 1.272
println(post.slope().reasons) // Extrude(twistDegrees=90.0, scaleTop=1.0): slope at most 1.27, ...
```

One number has to suit the steepest part of the whole solid, so a small twisted part would slow every
ray. `toGlslStep()` emits a second function that uses each part's own slope instead, and
`toStepField()` is the same function on the CPU. `toRaymarchFragment()` marches by it already. If you use it yourself, let
the field decide what is a hit and the step function decide how far to move, since the step can be
small beside a repeat's cell wall as well as at the surface.

A ray also gives up after `maxSteps`, 128 unless you say otherwise. A hard twist or a fine gyroid needs short steps, so a
few rays that graze it can run out before they arrive. If you see pinholes along its edges, raise `maxSteps`.

Here is a drilled plate with a ribbon twisted one and a half turns, one ray per pixel, coloured by the number of steps
from purple (few) to yellow (80 or more). A ray takes 9.4 steps on average. The menu switches to one scale for the
whole solid (25.4 steps), to 0.4 of the field (19.7) and to the whole field (7.3), which is too far: white marks the
6,622 rays that go straight through the ribbon.

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/march_steps.png" wait="8.0" capture="box" open-outputs="true" padding="20" embed=true hidden=true name="solidsl-gallery-march-steps" macro-file="../../dev_docs/agents/transcripts/solidsl_gallery.yaml" capture-box="step_counts" alt="A map of steps per ray for a plate with a round hole and a tall ribbon twisted one and a half turns. Most of it is dark purple. The ribbon and the rim of the plate have a blue-green glow, and the ribbon's left edges are thin yellow lines. Above it are a menu for the step rule and a slider for the twist"}
// dev_docs/agents/transcripts/solidsl_gallery.yaml, box "how far a ray may step"
```

## Every face has a name {#every-face-has-a-name}

Ask a solid about a point on its surface and it can tell you which piece of the expression made that point, and which
side of that piece. `faces()` gives the [`SolidFaces`](reference/graphics.md#solidfaces-kt-solidfaces) of a solid, and
`nameAt` names a point:

```diffstatic {data-lang=kotlin}
val hole = cylinder(2, 0.4).at(1, 0, 0)
val plate = cuboid(4, 2, 0.5) - hole
val faces = plate.faces()

faces.nameAt(1.4, 0.0, 0.0).orThrow().face // Difference/1/Translate/Cylinder#wall
faces[hole, "wall"] // the same face, asked for by the piece it came from
```

The name is an address in the tree, the same one [`numericSlots()`](#naming-the-numbers) uses, then the side: a cuboid's
are `+x -x +y -y +z -z`, a cylinder's `wall`, `top` and `bottom`, an extrusion's its two ends and one for each edge of its
profile. It depends on the tree and not on the numbers in it. Make the plate wider or the hole smaller and every face
keeps its name.

That makes a face something you can click. This box meshes the solid with `faceMesh()`, whose triangles know their faces,
and gives `three { }` one mesh for each face, with the name as its id. A click then arrives with the name:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/solidsl_faces.yaml" box="faces_click" property="code" from="val part =" until="val face = faces[chosen]"}
```

Below, the wall of the post is chosen. The panel shows the numbers that shape it, which are the slots whose address
starts with the face's:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/faces_click.png" wait="8.0" capture="box" open-outputs="true" padding="20" embed=true hidden=true name="solidsl-faces-click" macro-file="../../dev_docs/agents/transcripts/solidsl_faces.yaml" capture-box="faces_click" alt="A plate with a round post at one end and a round hole at the other, each face a different muted colour. The post's wall is yellow with a white six-petalled flower drawn round it. A panel at the top left reads: wall of Union/1/Translate/Cylinder, height 1.20, radiusLow 0.50, radiusHigh 0.50. Below are sliders for the width, the hole radius and the post height"}
// dev_docs/agents/transcripts/solidsl_faces.yaml, box "click a face"
```

### Draw on a face

The flower in that picture is an ordinary flat `FLine`. `frameOf` says where a face is, as a
[`SolidFaceFrame`](reference/graphics.md#solidfaceframes-kt-solidfaceframe): the plane, cylinder, cone, sphere or torus it lies on, its
middle and its directions. `draw` puts a drawing there, wrapped round if the face is a cylinder:

```diffstatic {data-lang=kotlin}
val wall = faces.frameOf(faces[hole, "wall"]).orThrow()
lines(wall.draw(flower, lift = 0.01)) // 0.01 off the surface, so that the surface does not hide it
```

`frame.locate(point)` goes the other way, from a point on the face to how far along and up it is. The box above keeps the
spot you clicked in those terms, so the flower stays at its place on the face while the sliders move the face.

A gyroid, a twisted or tapered side and an unevenly scaled round face have no such place, and `frameOf` refuses them with
the reason.

### Paint a shader by face {#paint-a-shader-by-face}

`toGlslFaces()` is [`toGlsl()`](#the-same-source-as-a-shader) with a second result: a `vec4` that names the face.

| | |
| --- | --- |
| `face.x` | the face's number, its place in `faces.all` |
| `face.y` | the face it is blended with, or the one past the nearest edge |
| `face.z` | how much of this point belongs to `face.x`: 1 except on a blend |
| `face.w` | how far ahead it was of any other face: 0 on an edge |

`toRaymarchFragment` calls it for you when you give it a `surface` function. This one looks a colour up by the face,
mixes two along the blend, and draws ink where `face.w` is small, which outlines every edge:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/faces_painted.png" alt="A block with a hollow round post rising out of it, a slot cut across it at an angle and a large round hole at the far end, drawn like a comic: the top is blue, the side green, the slot's floor yellow, the post cream with a red rim, and thin black lines along every edge. Where the post flows into the block the cream fades into the blue with no line" wait="4" timeout="120" capture="native-window" native-wait-frames="4" trim-native=true max-width=1600 graphics-context=true embed=true name="solid-faces-painted"}
import afield.lang.solidsl.*

val slot = cuboid(0.5, 3, 0.5).turned(0, 0, 20).at(0.1, 0, 0.4)
val part =
    smoothUnion(cuboid(3.4, 2, 0.6), cylinder(1.6, 0.45).at(-0.95, 0, 0.6), 0.5) -
        cylinder(3, 0.45).at(1, 0, 0) -
        cylinder(3, 0.2).at(-0.95, 0, 0) -
        slot

val faces = part.faces()
val inks = ["#f4ecd8", "#e4572e", "#f2c14e", "#4d9078", "#2e86ab", "#f2a7a0"]
val colours =
    faces.all.indices.joinToString { i -> hexColor(inks[i % inks.size]).let { "vec3(${it.x}, ${it.y}, ${it.z})" } }

val shader = Module(
    parameters(renderer) {
        vertex = SOLID_RAYMARCH_VERTEX
        fragment =
            part.toRaymarchFragment(
                surface =
                    """
            const vec3 COLOURS[${faces.all.size}] = vec3[](${colours});

            // face is (which one, the one next to it, how much of this point is its own, how far ahead it is)
            vec3 surface(vec3 p, vec4 face) {
                vec3 c = COLOURS[int(face.x)];
                if (face.z < 1.0) c = mix(COLOURS[int(face.y)], c, face.z);
                float ink = smoothstep(0.012, 0.02, face.w);
                return c * c * mix(0.05, 1.0, ink);
            }
            """,
            )
        depthTest = false
    },
).pointer()

val quad = fullscreenTriangle(shader)
shader += "quad" to quad
quad.push.bind("uResolution") { vec(window.width.toFloat(), window.height.toFloat()) }
quad.push.bind("uTime") { 7.6f }
quad.push.bind("uCameraDistance") { 1.5f }
renderer += "painted" to shader
```

Change `0.012` and `0.02` for a heavier line, or return a pattern in `p` for some faces and not others.

### Where one name is not enough

- **On a smooth blend** the surface lies on neither piece. The name's `shares` list every face that made it and how much
  of it is each one's. The shares are the proportions in which the two faces' directions mix to give the surface's own.
- **Rounded edges** are shared too. `cuboid(2, 2, 2).rounded(0.2)` has a strip along each edge that belongs to both
  sides, half and half at its middle.
- **Copies** share one name, because there is one piece in the tree. `copies` says which: a repeat gives its cell, a
  fold which side of the mirror.
- **A shell** has an inside. Its faces are called `inner wall`, `inner top` and so on.
- **Away from the surface** there is no name, and `nameAt` refuses. `nearest` answers anyway, for a point near the
  surface.

### Sharp edges from a marched mesh {#sharp-edges-from-a-marched-mesh}

Marching cubes cuts corners off, because it never puts a vertex on an edge. With names it can. `marchFaces` finds each
mesh edge that runs from one face to another and moves an end of it to the nearest point that is on both faces, and does
the same with three faces for a corner. A mesh edge that still crosses is turned or cut to fit. Here is one drilled
plate, turned so that nothing lines up with the grid, marched both ways at the same resolution:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/faces_sharp.png" wait="6.0" capture="box" open-outputs="true" padding="20" embed=true name="solidsl-faces-sharp" alt="A tilted plate with a round hole, twice, with mesh lines. Marched plainly, every edge is a row of small notches and the hole is ragged. Marched with names, the same plate has straight edges, sharp corners and a clean rim."}
import afield.lang.solidsl.*

val turned = (cuboid(4, 2, 0.8) - cylinder(2, 0.5).at(1, 0, 0)).turned(20, 30, 10)

threeGrid(
    "march(24)" to turned.march(24),
    "marchFaces(24)" to turned.marchFaces(24).coloured { vec(0.85, 0.6, 0.3) },
    columns = 2,
    cellWidth = 430,
    height = 400,
    view = MeshView(yawDegrees = 20.0, pitchDegrees = 40.0),
)
```

`faceMesh()` uses this when a solid has no exact form, and Manifold's exact mesh when it does. An edge finer than the
grid can stay blunt, and a blend is left as it is, since it has no edge.

## Parts that fit together {#parts-that-fit-together}

Once faces have names you can say where a part goes by what it touches. A `solidAssembly` is a list of parts and a list of
mates between their faces:

```diffstatic {data-lang=kotlin}
val stand = solidAssembly {
    val base = part("base", cylinder(0.3, 1.2), fixed = true)
    val post = part("post", cylinder(3, 0.15), at = vec(2, 1, 1), turned = vec(100, 20, 0))
    post["bottom"] touches base["top"]
    post["bottom"] centredOn base["top"]
}
val pose = stand.solve()
pose["post"] // the post, standing on the base: an ordinary solid
pose.report() // each mate, and whether it holds
```

The mates are:

| | |
| --- | --- |
| `a touches b` | the faces meet, looking at each other: two flat ones, a flat and a round one, or two round ones side by side |
| `a.gapTo(b, 0.2)` | the same, 0.2 apart |
| `a flushWith b` | two flat faces lie in one plane and look the same way |
| `a centredOn b` | their middles are straight across from each other |
| `a concentricWith b` | two round faces have one axis: a pin in its hole, a ball on a post |
| `a parallelTo b` | they, or their axes, point along one direction |
| `a.atAngleTo(b, 60.0)` | their directions are 60 degrees apart |

Every mate is a few equations between two frames, and the parts' positions and angles are the unknowns. A frame is
computed with [exact derivatives](#solving-for-the-numbers) in every number of the tree, and `leastSquaresAD` solves for
them, starting from where the parts are. When there is more than one way to meet the mates you get one near where you started.

### Pull on it

Mates usually leave some freedom, and that is what makes an assembly move. Give `solve` a `SolidPull` and it brings a
point of one part as near to somewhere as the mates allow. A [drag handle](three_output.md#drag-handles) supplies the
somewhere. This desk lamp is five parts, and a hinge is two mates, a bolt in a hole and two sides that touch:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/solidsl_faces.yaml" box="faces_lamp" property="code" from="lateinit var held" until="val brass"}
```

Only the shade is told where to go. The handle's callback solves from the last pose and draws again:

```diffstatic {data-lang=kotlin transcript-text="../../dev_docs/agents/transcripts/solidsl_faces.yaml" box="faces_lamp" property="code" from="handle(\"shade\"" until="camera(yaw"}
```

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="faces_lamp" video="assets/solid_notation/lamp_drag.mp4" fps="15" transcript="../../dev_docs/agents/transcripts/solidsl_faces.yaml" hide-toasts=true padding="8" wait="0" timeout="300" embed=true hidden=true name="solidsl-lamp-drag" alt="A desk lamp with a white foot, a red lower arm, a brass upper arm and a green shade that casts a cone of light. A yellow handle on the shade is dragged right, down, round to the front of the foot and back up; the arms fold and the lamp turns on its foot to follow."}
// Drag the shade with the real mouse, round and back to where it started.
// Where the handle is on the page, once the view that has one has drawn it.
fun handle(): Pair<Double, Double> {
    repeat(40) {
        val at =
            ui.eval(
                    """
            for (const f of document.querySelectorAll('iframe')) {
                const h = f.contentWindow?.FieldHandles?.list().find((h) => h.id === 'shade');
                const r = f.getBoundingClientRect();
                if (h) return (r.left + h.client[0]) + ',' + (r.top + h.client[1]);
            }
            return 'missing';
        """,
                )
                .toString()
                .trim('"')
        if (at != "missing") return at.split(',').map { it.toDouble() }.let { (x, y) -> x to y }
        ui.pause(500)
    }
    error("no handle in any three view")
}

// where the pointer goes, in pixels from where it picked the shade up
val stops = [0.0 to 0.0, 130.0 to 40.0, 110.0 to 150.0, -30.0 to 190.0, 70.0 to 130.0, 120.0 to -30.0, 0.0 to 0.0]

ui.pause(500)
val (x, y) = handle()
ui.moveMouse(x, y, 8)
ui.pause(300)
ui.mouseDown()
for ((a, b) in stops.zipWithNext()) for (k in 1..10) {
    val t = k / 10.0
    val s = t * t * (3 - 2 * t)
    ui.moveMouse(x + a.first + (b.first - a.first) * s, y + a.second + (b.second - a.second) * s)
    ui.pause(20)
}
ui.pause(300)
ui.mouseUp()
ui.pause(500)
```

Each part is meshed once. `pose.transform("shade")` is its place as the matrix `mesh(…, transform = …)` takes, so a drag
moves meshes and makes none.

### Numbers that are free, and parts that collide

A mate can change a shape as well as move it. `free` hands the solver a number inside a part, here the height of a leg
that has to reach from the floor to a shelf:

```diffstatic {data-lang=kotlin}
leg.free("height", "Cylinder.height")
leg["bottom"] touches ground["+z"]
leg["top"] touches shelf["-z"]

// after solving: pose.value("leg.height")
```

Mates know nothing about collisions: fold the lamp up tightly and the shade passes through the arm. `keepApart(a, b)`
adds that. When the solved parts overlap it looks for the shortest straight way out that the mates can live with, and
then adds the points that still touch as equations. It samples the surfaces, so it is good to about a ten-thousandth of
the parts' size. It is slow, and each further part that collides makes it several times slower, so use it to settle two or
three parts and not while dragging.

If the mates cannot all be met, `solve` returns the nearest attempt, `holds` is false and `unmet` lists the ones that
failed.

### Where this comes from

Finding a face by which child won at every boolean, and stating how parts fit as constraints between the faces, are from
[TorchCAD](https://arxiv.org/abs/2612.37246). Its solids are built from half-spaces, so a leaf there is already a face.
Here a leaf is a whole primitive, so the sides, the blends, the copies and the round faces are SolidSL's own, and so is
the solver.

## A rough surface {#a-rough-surface}

`rough` adds random noise to a solid's distance field, so that its surface becomes clay, stone or
loose sand. It takes two lengths. `amplitude` is the standard deviation of the noise, which sets
roughly how far the surface moves. `lengthScale` sets the distance over which the noise stays
correlated: a shorter length gives finer detail. The noise approximates a draw from a
[Gaussian process](gaussian_processes.md#a-field-through-space), and a solid with such a surface is
called a Gaussian process implicit surface.

`RoughSolidTracer` draws one on the GPU, lit by a sun and a sky. Here is one surface of a knob:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/rough_stone.png" alt="a squat, dome-topped knob of pale stone standing on grey ground under a grey-blue sky, its whole surface lumpy with rounded pits and ridges, lit from the right with a ragged blue-grey shadow falling to the left" timeout="120" capture="native-window" native-wait-frames="300" max-width="1600" graphics-context=true embed=true name="solid-rough-stone"}
import afield.lang.solidsl.*
import afield.lang.solidsl.study.*

val foot = cylinder(0.7, 0.75, 0.45).at(0.0, 0.0, 0.35)
val knob = smoothUnion(sphere(0.62).at(0.0, 0.0, 0.75), foot, 0.18)

val tracer = RoughSolidTracer(renderer, knob.rough(amplitude = 0.03, lengthScale = 0.06), resolution = 192)
tracer.surfaces = 1 // keep to a single surface
tracer.ground = 0.0
tracer.view = SolidView(yawDegrees = 25.0, pitchDegrees = 16.0, distance = 1.7)
tracer.install()
tracer.display()
```

The picture improves with every frame, and starts again when you change a property. For a slider, assign
a new `rough`: `tracer.rough = tracer.rough.copy(lengthScale = it)`.

### One surface, or the average of all of them

Leave `surfaces` alone and every frame draws a new surface, so the picture converges to the average over
all of them. That is how a material looks when its roughness is too fine to see. The amplitude is
0.03 in all eight pictures below, and only the length scale changes. In the top row, a long one gives a
smooth, slightly wrong knob and a short one gives coral. In the bottom row the silhouettes blur by the
same amount, but as the slopes get steeper the shading flattens, because each pixel now averages over facets
that face every way and shadow one another.

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/rough_sweep.png" capture="box" open-outputs="true" padding="20" embed=true hidden=true timeout="180" wait-output=true wait-output-kind="all" wait-output-contains="sweep finished" name="solid-rough-sweep" macro-file="../../dev_docs/agents/transcripts/rough_solids.yaml" capture-box="rough_sweep" alt="Two rows of four pictures of the same knob at length scales 0.5, 0.2, 0.09 and 0.04. Top row, one surface each: smooth, gently dented, lumpy, and finely pitted like coral. Bottom row, the average of 256 surfaces: the same smooth silhouette with soft edges each time, its shading flatter and more even at the short length scales."}
// dev_docs/agents/transcripts/rough_solids.yaml, box "four length scales"
```

`coherence` covers the range between those two rows. It is the part of the noise that every surface shares, from 0 for a new
surface each frame to 1 for the same one. The lumps that are shared stay where they are, and only the rest
is averaged. The amplitude stays the same at every setting. In the top row below, a coherence of
0.9 gives a stone you would recognise, out of focus, and by 0.99 it is nearly sharp.

The part that is not shared can have a `fineLengthScale` of its own. On a single surface, in the bottom
row, that puts a fine skin on large lumps, and the coherence sets how strong the skin is:

```diffstatic {data-lang=kotlin}
tracer.surfaces = 1
tracer.rough =
    knob.rough(amplitude = 0.03, lengthScale = 0.12).copy(coherence = 0.97, fineLengthScale = 0.025, waves = 256)
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/rough_coherence.png" capture="box" open-outputs="true" padding="20" embed=true hidden=true timeout="240" wait-output=true wait-output-kind="all" wait-output-contains="coherence finished" name="solid-rough-coherence" macro-file="../../dev_docs/agents/transcripts/rough_solids.yaml" capture-box="rough_coherence" alt="Two rows of four pictures of the same knob at coherences 0, 0.9, 0.97 and 0.99. Top row, averages: a featureless knob with soft edges, then one lumpy knob that comes steadily into focus. Bottom row, one surface with a fine skin: loose coral, then the same lumps as above under a crust that gets finer and flatter until it looks like weathered stone."}
// dev_docs/agents/transcripts/rough_solids.yaml, box "four coherences"
```

In an average with a high coherence, a fine length scale makes no visible difference.

### Grains

When the amplitude is well above the length scale, the noise is steep enough to cut pieces off the solid
and to put new ones beside it. A flat cone turns into a heap of grains, on the left as one surface and on
the right as the average. The grains are islands in a random field, so some of them hang in
the air:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/rough_sand.png" alt="two views of a low sandy cone side by side. On the left it is a heap of rounded grains, many of them fused, with a few loose ones around its edge and hanging just above it; on the right it is a faintly mottled sand-coloured cone with a soft, fuzzy outline" wait="15" timeout="150" capture="native-window" native-wait-frames="400" max-width="1600" graphics-context=true embed=true name="solid-rough-sand"}
import afield.lang.solidsl.*
import afield.lang.solidsl.study.*

val heap = cone(0.8, 1.2).at(0.0, 0.0, 0.3).rough(amplitude = 0.08, lengthScale = 0.03)
val half = window.width / 2.0

for ((side, surfaces) in [1, Int.MAX_VALUE].withIndex()) {
    val tracer =
        RoughSolidTracer(renderer, heap, window.width / 2, window.height, resolution = 256, name = "sand $side")
    tracer.surfaces = surfaces
    tracer.albedo = vec(0.66, 0.50, 0.32)
    tracer.ground = 0.0
    tracer.view = SolidView(yawDegrees = 25.0, pitchDegrees = 20.0, distance = 2.2)
    tracer.install()
    tracer.display(Rect(side * half, 0.0, half, window.height.toDouble()))
}
```

### On the CPU

`realization` gives one surface without a renderer. It can be evaluated, traced with rays, or turned into a
mesh, and the same seed always gives the same surface. This one has a loose piece above it, which you would
remove before printing:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/rough_mesh.png" alt="a wireframe-shaded mesh of a lumpy sphere, with one small piece floating free just above it" wait="6" timeout="90" capture="box" open-outputs="true" padding="20" embed=true name="solid-rough-mesh"}
import afield.lang.solidsl.*

val stone = sphere(1.0).rough(amplitude = 0.05, lengthScale = 0.12)
showMesh(stone.realization(seed = 4).march(128), title = "one surface of a rough sphere")
```

### What is exact and what is not

Every ray of a sample, from the camera, after a bounce or towards the sun, meets the same surface. That
matters: drawing the noise afresh along each ray would be a different material, without the shadows
that a bump throws on its neighbour. Sharing the surface between pixels as well is the idea of
[ReCache-GPIS](https://arxiv.org/abs/2612.25430) (Jose Aguerre, 2026), and it leaves every
pixel's average unbiased.

No step goes past a surface. The noise is sampled on a grid and interpolated, so over each block of
8 × 8 × 8 cells its range and its steepest slope are known exactly, and every step is short enough for both.
The other half of that promise is the solid's own slope, from
[`slope()`](#how-far-a-ray-may-step). It has no proof for a `Repeat` of something that is not symmetric about its
cell, or for a twisted profile that was scaled by different amounts in x and y. `RoughSolid.isBounded` is
false for those. They still draw, with a cautious guess in its place, but a thin feature can be missed.

Some things are approximate, or left out:

- One surface is a sum of 128 waves, which is close to a Gaussian process but not one. Its
  variance and correlation are right on average over surfaces. `RoughSolid` takes `waves` if you want more. A fine skin
  that looks combed in one direction is one strong wave showing through: raise `waves`, or change the tracer's `seed`.
- The grid has to resolve the length scale. `tracer.cellsPerLength` says how many cells span it; below
  about 2, raise `resolution`.
- The noise is limited to four standard deviations (`cutoff`).
- The covariance is the squared exponential (RBF), the same everywhere on the solid. Surfaces are diffuse, and
  light bounces `bounces` times, twice by default.

## Folds: the Koch snowflake in O(N) {#folds-the-koch-snowflake-in-on}

A fold reflects one side of a line onto the other before the shape underneath is asked for its
distance: `p - 2 max(p·n, 0) n`. What comes out is that shape's half on the kept side unioned with its
mirror image, for the price of a single evaluation. `profile.folded(degrees)` folds across the line
through the origin at that angle, and `hexFolded()` stacks four folds so that whatever sits in the
wedge around +y repeats six times round a hexagon.

Try a Koch snowflake to see what happens to the size of the program. Every level is the hexagram plus six copies of the level
before, shrunk to a third and put at the hexagon's corners. Write the six copies as a union and the
expression grows six-fold per level. Fold the plane and keep a single copy, and each level adds the same
eight nodes:

```diffstatic {data-lang=kotlin}
var shape: Profile = hexagram()
repeat(level - 1) {
    shape = (hexagram() + shape.sized(1.0 / 3.0).translated(0.0, 2.0 / 3.0)).hexFolded()
}
```

`kochSnowflake(level)` is that loop, and `kochSnowflakeNaive(level)` is the six-copy union, kept so
the two can be compared. The method is Matt Keeter's
[Koch snowflake as a signed distance field](https://mattkeeter.com/blog/2026-11-23-snowflake), and the
fold version of his "hexify" step is Alexa Schor's, from
[Into the Portal](https://alexaschor.com/into-the-portal/).

| level | fold: nodes | fold: GLSL characters | naive: nodes | naive: GLSL characters |
| --- | --- | --- | --- | --- |
| 1 | 1 | 8,110 | 1 | 8,110 |
| 2 | 9 | 17,530 | 20 | 60,246 |
| 3 | 17 | 26,906 | 134 | 389,440 |
| 4 | 25 | 36,282 | 818 | 2,450,600 |
| 5 | 33 | 45,658 | 4,922 | — |

Most of each fold level's 9.4 thousand characters is the hexagram's twelve edges, unrolled.

The two versions describe the same region: at 20,000 random points per level they agree on inside
and outside everywhere, and outside the shape their distances agree to 1e-15. The folded field is a
true Euclidean distance, too. Its gradient has length 1 to within 1e-3 at 99.99% of samples, and the
misses sit on the medial axis and on the fold seams. That is why the isolines below are evenly
spaced, from the hexagram up to level 4, on the CPU through `toField2()` and marching squares:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/koch_isolines.png" wait="4.0" capture="box" open-outputs="true" padding="20" embed=true alt="Four Koch snowflakes in a row, levels 1 to 4, from a six-pointed star to a finely crinkled snowflake. Each outline is drawn in white with two orange isolines inside and three blue isolines outside, evenly spaced, the outer ones rounding off into a smooth hexagon"}
import afield.lang.solidsl.*

// One snowflake per level, its field marched at a few distances inside and out.
fun isolines(level: Int, dx: Double): List<FLine> {
    val d = kochSnowflake(level).toField2()
    return [-0.12, -0.06, 0.0, 0.06, 0.12, 0.18].flatMap { iso ->
        generateIsoContours({ x, y -> d.at(x, y) }, -1.4, 1.4, -1.4, 1.4, 280, 280, iso).map { c ->
            fline {
                moveTo(c[0].x * 100 + dx, -c[0].y * 100)
                c.drop(1).forEach { lineTo(it.x * 100 + dx, -it.y * 100) }
                thickness = if (iso == 0.0) 2.0 else 1.0
                color =
                    if (iso < 0) vec(0.95, 0.55, 0.3, 1.0)
                    else if (iso == 0.0) vec(1, 1, 1, 1) else vec(0.4, 0.7, 1.0, 1.0)
            }
        }
    }
}

lines(*(1..4).flatMap { isolines(it, (it - 1) * 300.0) }.toTypedArray(), w = 1100.0, h = 300.0, fitToSize = true)
```

`profile.toGlsl2("sdKoch")` emits the same expression as a GLSL function `float sdKoch(vec2 p)`.
Read back by the interpreter the GLSL tests use, it returns exactly the numbers `toField2()` does at
every level, and shaderc compiles it. On the GPU it is a fragment shader on a fullscreen triangle,
here at level 5:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/koch_gpu.png" alt="A level-5 Koch snowflake filling a native render window: orange inside, blue outside, the outline in white, and evenly spaced isoline bands following the crinkled edge inside and rounding off outside" wait="4" timeout="120" capture="native-window" native-wait-frames="4" trim-native=true max-width=1600 graphics-context=true embed=true name="koch-gpu"}
import afield.lang.solidsl.*

// The fold stack lowers to one straight-line GLSL function.
val sdKoch = kochSnowflake(5).toGlsl2("sdKoch")

val shader = Module(
    parameters(renderer) {
        vertex = SOLID_RAYMARCH_VERTEX
        fragment =
            """
            #version 450
            layout(location = 0) out vec4 fragColor;
            layout(push_constant) uniform Params { vec2 uResolution; } params;
            $sdKoch
            void main() {
                vec2 p = (gl_FragCoord.xy * 2.0 - params.uResolution) / params.uResolution.y * 1.25;
                p.y = -p.y;
                float d = sdKoch(p);
                vec3 base = d < 0.0 ? vec3(0.95, 0.55, 0.3) : vec3(0.4, 0.7, 1.0);
                // an isoline every 0.04
                float band = abs(fract(d / 0.04 + 0.5) - 0.5) * 0.04;
                float line = 1.0 - smoothstep(0.0, 1.5 * fwidth(d), band);
                vec3 c = base * (0.25 + 0.35 * exp(-3.0 * abs(d))) + line * 0.6 * base;
                c = mix(c, vec3(1.0), 1.0 - smoothstep(0.0, 1.5 * fwidth(d), abs(d)));
                fragColor = vec4(c, 1.0);
            }""".trimIndent()
        depthTest = false
    },
).pointer()

val quad = fullscreenTriangle(shader)
shader += "quad" to quad
quad.push.bind("uResolution") { vec(window.width.toFloat(), window.height.toFloat()) }
renderer += "koch" to shader
```

Keeter's post also builds the snowflake by domain repetition, cutting triangles out of three rotated
families of bars with `mod`. It costs O(1) per level as well, but its gradient wanders away from 1.
`Profile.Repeat` is bounded, so that version is not here, and the fold is the one to use.

## Folds and repeats in 3D {#folds-and-repeats-in-3d}

In three dimensions you can fold across a plane or repeat a solid. `solid.folded(nx, ny, nz, offset)` folds space across the plane
`n·p = offset`, reflecting the side the normal points to onto the other before the child is asked.
`octantFolded()` is three of them, `p → (|x|, |y|, |z|)`, and `tetraFolded()` folds by the three
mirror planes of a tetrahedron.

`solid.repeated(sx, sy, sz, count)` is domain repetition: the child is evaluated once, in the frame
of the nearest cell, `p - s·clamp(floor(p/s + ½), -n, n)`. With a `count` it makes `2·count + 1`
copies on each repeated axis, and leaving `count` out makes it unbounded. A spacing of 0 leaves that
axis alone. `profile.repeated(sx, sy, countX, countY)` does the same in 2D, bounded only, so that every
profile still has an exact form.

| | field | GLSL | exact (Manifold) |
| --- | --- | --- | --- |
| `folded` | one child evaluation | one child evaluation | refused for now: needs a half-space on an arbitrary plane |
| `repeated(..., count)` | one child evaluation | one child evaluation | the union of its copies |
| `repeated(...)`, unbounded | one child evaluation | one child evaluation | refused: not a bounded volume |

The Menger sponge is a cube with one repeated cross of bars cut out per level. The Sierpinski
tetrahedron is a tetrahedron shrunk to half size, moved to a corner and folded so the copy stands at
all four corners:

```diffstatic {data-lang=kotlin}
// Menger, level 2: the level-1 cross, then a cross a third the size repeated over 3 cells per axis.
fun cross(hole: Double) = unionOf([cuboid(3.0, hole, hole), cuboid(hole, 3.0, hole), cuboid(hole, hole, 3.0)])
val menger =
    differenceOf([cuboid(2, 2, 2), cross(2.0 / 3), cross(2.0 / 9).repeated(2.0 / 3, 2.0 / 3, 2.0 / 3, count = 1)])

// Sierpinski: one half-size copy per level, folded to the four corners.
var shape = tetrahedron()
repeat(level) { shape = shape.sized(0.5).at(0.5, 0.5, 0.5).tetraFolded() }
```

`mengerSponge(level)` and `sierpinskiTetrahedron(level)` are those two loops. `mengerSpongeNaive` and
`sierpinskiTetrahedronNaive` write every copy out, so the results can be checked against them. Each
level adds five nodes and a fixed amount of GLSL:

| level | Menger: nodes | naive Menger: nodes | Sierpinski: nodes | naive Sierpinski: nodes |
| --- | --- | --- | --- | --- |
| 1 | 7 | 7 | 18 | 61 |
| 2 | 12 | 142 | 23 | 253 |
| 3 | 17 | 3,787 | 28 | 1,021 |
| 4 | 22 | — | 33 | 4,093 |
| 5 | 27 | — | 38 | 16,381 |

The emitted GLSL is 40, 70, 100, 130 and 160 statements for Menger levels 1 to 5, and 77 to 153 for
Sierpinski levels 1 to 5.

At 20,000 random points per level, the repeat and the fold agree with their naive twins on inside and
outside everywhere. Outside the shape, the two fields agree to within 2e-15 (Menger levels 1–3,
Sierpinski levels 1–4). Read back by the GLSL interpreter, the emitted shaders return the same numbers
as `toField3()` (worst difference 0.0), and shaderc compiles every level.

The distance stays a lower bound. A fold is a 1-Lipschitz map: it never moves two points further
apart. So a child field that never over-estimates gives a folded field that never does either. A
repeat is safe when its child is symmetric about the middle of the cell, as every cross in the sponge
is. `fieldNotes()` reports a child that is not, or that reaches past its cell. This was measured directly too. From about 3,400 points outside Menger level 3, and 4,000
outside Sierpinski level 4, 60 probes each were sent into the ball the field claims is empty. None
found the inside (the naive field decides inside), and the field's slope never exceeded 1. These
are bounds, not exact distances: the cuts are `Difference`s and the tetrahedron is an intersection
of planes. A bound is all a ray needs, so the emitter's step scale is 1.

Raymarch both solids on the GPU through `toRaymarchFragment()`. Here is the Menger sponge
at level 3:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/menger_gpu.png" alt="A level-3 Menger sponge sphere-traced in a native render window: a pale grey cube seen from above and to one side, each face pierced by one large square hole, eight smaller ones around it and a grid of tiny ones, with the tunnels behind them visible through the holes" wait="4" timeout="120" capture="native-window" native-wait-frames="4" trim-native=true max-width=1600 graphics-context=true embed=true name="menger-gpu"}
import afield.lang.solidsl.*

val shader = Module(
    parameters(renderer) {
        vertex = SOLID_RAYMARCH_VERTEX
        fragment = mengerSponge(3).toRaymarchFragment()
        depthTest = false
    },
).pointer()

val quad = fullscreenTriangle(shader)
shader += "quad" to quad
quad.push.bind("uResolution") { vec(window.width.toFloat(), window.height.toFloat()) }
quad.push.bind("uTime") { 0.7f }
quad.push.bind("uCameraDistance") { 1.5f }
renderer += "menger" to shader
```

and the Sierpinski tetrahedron at level 5:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/sierpinski_gpu.png" alt="A level-5 Sierpinski tetrahedron sphere-traced in a native render window: a pale pyramid made of four half-size pyramids, each made of four more, down to small tetrahedra, with triangular gaps between them showing the dark background" wait="4" timeout="120" capture="native-window" native-wait-frames="4" trim-native=true max-width=1600 graphics-context=true embed=true name="sierpinski-gpu"}
import afield.lang.solidsl.*

val shader = Module(
    parameters(renderer) {
        vertex = SOLID_RAYMARCH_VERTEX
        fragment = sierpinskiTetrahedron(5).toRaymarchFragment()
        depthTest = false
    },
).pointer()

val quad = fullscreenTriangle(shader)
shader += "quad" to quad
quad.push.bind("uResolution") { vec(window.width.toFloat(), window.height.toFloat()) }
quad.push.bind("uTime") { 0.4f }
quad.push.bind("uCameraDistance") { 1.5f }
renderer += "sierpinski" to shader
```

On the GPU these are single-precision floats, so these numbers come from the interpreter's
double-precision run, not from a read-back of the GPU's values.

## The simplifier

Most of `simplified()` is housekeeping any algebra accumulates the moment somebody generates code
into it: identity transforms drop, adjacent translations fold, nested booleans of one kind flatten
into a single n-ary node — which matters here because n-ary is what reaches Manifold's *batch*
boolean rather than a fold of *n−1* nested ones.

Two rules go further, and both need a tree rather than a closure. **Duplicate operands collapse**,
because two `SolidExpr.Sphere(1.0)` are `==` where two `sdfSphere(1.0)` closures are different
objects forever. And **an operand that cannot reach the body is dropped**, decided from symbolic
bounds: on a plate with fifty bores of which three actually meet it, the emitted shader goes from
**610 statements to 46**.

One rule can change which backend you get. `SmoothUnion(a, b, k = 0)` *is* a union, and a union has
an exact CSG form where a smooth blend never will, so simplifying can move an expression off the
level-set fallback and onto the exact path:

```diffstatic {data-lang=kotlin}
println(smoothUnion(a, b, k = 0.0).simplificationReport())

// nodes 3 -> 1, GLSL 19 -> 10 statements, path level set -> exact
```

Three rewrites are refused, so do not expect them: composing two general Euler rotations (a matrix
does not always come back out as three angles), reassociating `SmoothUnion`, reordering a
`Difference`. The last two are simply not associative and not commutative.

## Solving for the numbers

A tree you can read is also a tree you can differentiate, and that is the third thing you can do with
one source. Declare which numbers in a shape are free, hand over some samples of the shape you
actually want, and a gradient finds them — the 3D version of what
[RectSL's inverse animation](rectsl_inverse_animation.md) (`RectSLFn.kt` in `afield.lang.rectsl`) does for 2D tracks.

The machinery is `afield.math.autodiff.AD`, reverse-mode [automatic differentiation](autodiff_examples.md) over `Double`:
`SolidGradient.kt` is `SolidField.kt`'s `toField3` transposed line for line into `AD` arithmetic.
Reverse mode because the objective is one scalar loss over many sample points and a handful of
parameters, so one forward pass and one backward sweep give every parameter derivative at once. The
position gradient falls off the same tape for free, which is what makes the fitted result still a
field you can march.

### Naming the numbers

A `SolidExpr` is an anonymous tree of `data class`es with no names anywhere in it. A parameter is
bound instead to a **structural address**:

```diffstatic {data-lang=kotlin}
val part = smoothUnion(sphere(0.45), cylinder(1.90, 0.16), k = 0.18)

part.numericSlots()

/*
SmoothUnion/a/Sphere.radius = 0.45
SmoothUnion/b/Cylinder.height = 1.9
SmoothUnion/b/Cylinder.radiusLow = 0.16
SmoothUnion/b/Cylinder.radiusHigh = 0.16
SmoothUnion.k = 0.18
*/

val template =
    part
        .parameterize {
            param("sphereRadius", "SmoothUnion/a/Sphere.radius")
            param("barHeight", "SmoothUnion/b/Cylinder.height")
            param("barRadius") { it.node == "Cylinder" && it.field.startsWith("radius") } // both, tied
        }
        .orThrow()

template.gradientAt(0.9, 0.0, 0.0, template.seed)

// value 0.450000  dPos 1.000, 0.000, 0.000  dParam -1.000, 0.000, 0.000
```

`barRadius` drives **two** slots, which is how a symmetry constraint is written: "the bar is a
cylinder, not a frustum", in the parameterisation rather than in a comment. A fit over two
independently-varying radii and a fit over one shared radius are different problems and the notation
should be able to say which is meant.

`segments` is missing from that list, and cannot be fitted. `toScalarField()` ignores it entirely — a
`Sphere`'s field is a true sphere whatever its `segments` says — and the exact lowering consumes it
as a count of polygon sides, where its effect is a jump. Neither has a derivative with respect to it.

### What `parameterize` refuses

Differentiating refuses nothing: every node with a field form has a gradient form, because `AD` is
closed over everything `Field3` uses. It is *binding a parameter* that can be refused, and the
refusals fall into three groups you can act on:

- **the address is wrong** — a path that does not resolve, a predicate that matched nothing, or no
  `param(…)` call at all. The message lists the slots that *do* exist, so `numericSlots()` and the
  refusal tell you the same thing from either end.
- **two names, one number** — a name declared twice, two names claiming the same slot, or one name
  tying slots that currently hold different values, which would make the seed ambiguous.
- **the seed is singular before the first step** — a `Scale` factor at zero (the field divides by it
  and the derivative goes as \( 1/s^2 \)) or a blend `k` at zero (its field clamps at `1e-9`, below which
  the blend is a hard boolean with no derivative in `k`, so the parameter would never move).

Which nodes are *good* to fit is the inverse of which nodes lower exactly:

| node | `toScalarField` | `exactSolid` | the gradient |
|---|---|---|---|
| `SmoothUnion` | native | **refused** — the fillet lies on neither operand | native, and **C¹**: no kink at all |
| `SmoothDifference` | native | **refused** | native, C¹ |
| `Gyroid` | native | **refused** — not a bounded volume | native; one `abs` kink on the mid-sheet |
| `Round` | native | **refused** — would not converge | native, exactly `f − r` |
| `Union` | native | native | a subgradient on the seam, split 0.5/0.5 |

The two nodes the exact kernel refuses outright are the two the gradient handles best, so if a shape
is going to be fitted, write it with `smoothUnion` and `smoothDifference`. `gradientNotes()` says
which of these apply to your own expression, beside `fieldNotes()`, `slope()` and `allRefusals()`.

### Where the gradient has a kink

A distance field is full of kinks: `min` and `max` *are* CSG, `abs` is `Shell` and `Gyroid`,
`sqrt` at zero is every radial primitive's own centre. `abs`, `min` and `max` split the derivative
**0.5/0.5 at an exact tie**, so a sample that lands exactly where two CSG children meet gets half the
gradient from each side rather than an arbitrary one of them.

`gradientNotes()` also flags the two places a smaller step cannot help. At a radial primitive's own
centre `√·` has an infinite derivative, so a sample there gives `Infinity` in the *position* gradient
and `NaN` as soon as it meets a zero: sample away from centres, or use the parameter gradient, which
is finite there. And a parameter that only feeds an empty subtree, or a `segments` count, has
derivative exactly zero for every value, so a descent on it reports convergence immediately. That
second one arrives looking like success.

### Inverse design

This fit samples a target shape made from the template itself, starts from wrong values for all
three parameters, and recovers them:

```diffstatic {data-lang=kotlin}
val target = template.withValues([0.45, 1.90, 0.16]).sampleField(count = 2400, seed = 91)
val fit = template.fitParameters(target, start = [0.26, 1.05, 0.34])

fit.report()

/*
fit 3 parameter(s) in 14 iterations (gradient)
  sphereRadius       0.260000  ->      0.450000
  barHeight          1.050000  ->      1.900000
  barRadius          0.340000  ->      0.160000
  loss           2.140904e-02  ->  4.609346e-22
  improvement    4.645e+19x
*/

fit.fitted // an ordinary SolidExpr again: marchable, GLSL-able, printable
```

The parameters come back to about `1e-10`, and `fit.fitted` is an ordinary expression you can use
like any other.

Target, seed and fitted, all three marched in the same run, each panel labelled with the loss
measured for it:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/inverse.png" wait="12.0" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

// The model, and the three numbers to be solved for. `barRadius` drives BOTH of the cylinder's
// radii, which is how "the bar is a cylinder, not a frustum" gets written down.
val template =
    smoothUnion(sphere(0.45), cylinder(1.90, 0.16), k = 0.18)
        .parameterize {
            param("sphereRadius", "SmoothUnion/a/Sphere.radius")
            param("barHeight", "SmoothUnion/b/Cylinder.height")
            param("barRadius") { it.node == "Cylinder" && it.field.startsWith("radius") }
        }
        .orThrow()

val truth: DoubleArray = [0.45, 1.90, 0.16]
val seed: DoubleArray = [0.26, 1.05, 0.34] // wrong by 42%, 45% and 112%

// The target is a bag of points with a signed distance at each. Nothing below sees `truth` again.
val target = template.withValues(truth).sampleField(count = 2400, seed = 91)
val fit = template.fitParameters(target, seed)

println(fit.report())

// Every number in the three labels is measured in THIS run. There is no remembered before-value:
// `initialLoss` is the seed's loss, computed by the same code that computed the fitted one.
fun m(e: SolidExpr) = e.march(resolution = 104)
threeGrid(
    "seed  ·  loss %.3e".format(fit.initialLoss) to m(template.withValues(seed)),
    "fitted  ·  loss %.3e  (%.2gx)".format(fit.loss, fit.improvementFactor) to m(fit.fitted),
    "target  ·  the shape the samples came from" to m(template.withValues(truth)),
    channel = "inverse",
    columns = 3,
    height = 300,
    view = MeshView(width = 320, height = 250, yawDegrees = 32.0, pitchDegrees = 22.0, wireframe = true),
)
```

![Three panels in a row, flat grey with the triangle wireframe drawn on a dark background. Left, labelled "seed, loss 2.141e-02", a short fat rounded capsule lying at an angle. Middle, labelled "fitted, loss 4.609e-22 (4.6e+19x)", a ball with a rod emerging from it, the rod meeting the ball in a smooth fillet. Right, labelled "target, the shape the samples came from", the same ball-and-rod shape at the same size and orientation as the middle panel and indistinguishable from it](assets/solid_notation/inverse.png)

The middle and right panels are the same shape, to about `1e-10`. All three panels share one camera,
because `MeshView.distance` is in bounding-sphere radii and auto-framing would draw a shape and a
1.5× copy of it at the same apparent size.

### When only half the model can fit

The fit above is the easy case: the target was generated from the model, so a correct answer
existed, and the loss reaches `4.6e-22`. A real target is rarely something your model can reproduce
exactly.

Here is the same fit on a problem with no exact answer. The target is a **sphere and a
cylinder**. The model is a **cube and a cylinder**. The cylinder is the same primitive on both sides,
so its numbers are recoverable. The cube is being asked to be a sphere, and no side length achieves
that.

```diffstatic {data-lang=kotlin}
val truth = sphere(0.62) + cylinder(2.20, 0.28)
val target = truth.sampleField(count = 3000, seed = 17)

val model =
    (cuboid(1.0) + cylinder(1.0, 1.0).turned(y = 1.0))
        .parameterize {
            param("cubeSize") { it.node == "Cuboid" } // one number, all three extents
            param("barHeight") { it.node == "Cylinder" && it.field == "height" }
            param("barRadius") { it.node == "Cylinder" && it.field.startsWith("radius") }
            param("barTilt") { it.node == "Rotate" && it.field == "y" } // an ANGLE, in degrees
        }
        .orThrow()

val fit = model.fitParameters(
    target,
    start = [1.35, 1.60, 0.42, 25.0],
    SolidFitOptions(method = OptimizeMethod.ADAM, iterations = 6000, learningRate = 0.015),
)

fit
    .report()

/*
             fit 4 parameter(s) in 4176 iterations (gradient)
               cubeSize           1.350000  ->      0.855279
               barHeight          1.600000  ->      2.197225
               barRadius          0.420000  ->      0.281335
               barTilt           25.000000  ->     -0.009525
               loss           7.044887e-02  ->  3.766267e-03
               rms distance   2.654221e-01  ->  6.136992e-02
               improvement    18.71x
             */
```

Marched, the seed, the fit and the target:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/partial.png" wait="12.0" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

// A sphere and a cylinder. The model below gets a CUBE and a cylinder.
val truth = sphere(0.62) + cylinder(2.20, 0.28)
val target = truth.sampleField(count = 3000, seed = 17)

val model =
    (cuboid(1.0) + cylinder(1.0, 1.0).turned(y = 1.0))
        .parameterize {
            param("cubeSize") { it.node == "Cuboid" }
            param("barHeight") { it.node == "Cylinder" && it.field == "height" }
            param("barRadius") { it.node == "Cylinder" && it.field.startsWith("radius") }
            param("barTilt") { it.node == "Rotate" && it.field == "y" }
        }
        .orThrow()

val seed: DoubleArray = [1.35, 1.60, 0.42, 25.0]
val fit = model.fitParameters(
    target,
    seed,
    SolidFitOptions(method = OptimizeMethod.ADAM, iterations = 6000, learningRate = 0.015),
)
println(fit.report())

/*
`margin` is not decoration here. `march`'s window defaults to the shape's OWN bounding box, and
a cuboid's faces lie exactly ON that boundary — the outermost grid samples sit at the zero
crossing, the side faces never close, and the cube renders as a flat sheet. A sphere only touches
its box tangentially, at six points, which is why the fit above gets away with the default.
*/
fun m(e: SolidExpr) = e.march(resolution = 104, margin = 0.06)
threeGrid(
    "model at the seed  ·  loss %.3e".format(fit.initialLoss) to m(model.withValues(seed)),
    "fitted  ·  loss %.3e  (%.1fx)".format(fit.loss, fit.improvementFactor) to m(fit.fitted),
    "target  ·  a SPHERE and a cylinder" to m(truth),
    channel = "partial",
    columns = 3,
    height = 300,
    view = MeshView(width = 320, height = 250, yawDegrees = 32.0, pitchDegrees = 22.0, wireframe = true),
)
```

![Three panels in a row, flat grey wireframe on a dark background. Left, labelled "model at the seed, loss 7.045e-02", a large cube with its rod almost entirely buried inside it — the rod shows only as a slanted outline on the cube's front face, tilted about 25 degrees off the axis. Middle, labelled "fitted, loss 3.766e-03 (18.7x)", a smaller cube with the rod now square to it, passing right through and protruding well beyond. Right, labelled "target, a SPHERE and a cylinder", a sphere with a rod of visibly the same length, thickness and orientation as the middle panel's, so the two rods match while one body is a cube and the other is a sphere](assets/solid_notation/partial.png)

Compare the rods: same length, same thickness, in the middle and right panels. Then compare the
bodies: a cube and a sphere, and no amount of further descent changes that.

#### The descent, as frames

`fit.run.trajectory` is the parameter vector at every recorded iteration, and `fit.shapeAt(i)`
substitutes one back into the template, so you can march the shapes the optimizer really held. That
shows something the two ends cannot: *when* each parameter stops moving.

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/converging.png" wait="14.0" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

val truth = sphere(0.62) + cylinder(2.20, 0.28)
val target = truth.sampleField(count = 3000, seed = 17)

val model =
    (cuboid(1.0) + cylinder(1.0, 1.0).turned(y = 1.0))
        .parameterize {
            param("cubeSize") { it.node == "Cuboid" }
            param("barHeight") { it.node == "Cylinder" && it.field == "height" }
            param("barRadius") { it.node == "Cylinder" && it.field.startsWith("radius") }
            param("barTilt") { it.node == "Rotate" && it.field == "y" }
        }
        .orThrow()

val fit = model.fitParameters(
    target,
    [1.35, 1.60, 0.42, 25.0],
    SolidFitOptions(method = OptimizeMethod.ADAM, iterations = 6000, learningRate = 0.015),
)

/*
`run.trajectory` is the parameter vector at every recorded iteration, indexed exactly like
`run.losses`. `shapeAt` substitutes one back into the template, so these are the shapes the
optimizer really held -- not six descents truncated at six different caps.
*/
val frames = [0, 150, 500, 1200, 2400, fit.run.trajectory.lastIndex]
val tilt = model.names.indexOf("barTilt")

threeGrid(
    *frames
        .map { i ->
            "iter %d  ·  tilt %.1f deg  ·  loss %.2e".format(i, fit.run.trajectory[i][tilt], fit.run.losses[i]) to
                fit.shapeAt(i).march(resolution = 88, margin = 0.06)
        }
        .toTypedArray(),
    channel = "converging",
    columns = 6,
    height = 210,
    view = MeshView(width = 190, height = 170, yawDegrees = 32.0, pitchDegrees = 22.0, wireframe = true),
)
```

![Six small wireframe panels in a row, a cube with a rod through it, each labelled with its iteration, tilt and loss. In the first the cube is large and the rod is buried inside it, showing only as an outline on the front face. In the second the cube has shrunk to roughly its final size and a short fat rod juts out of it at a steep angle. Across the next three the cube barely changes while the rod thins and lengthens and swings progressively upright. In the last two the rod is square to the cube and the two panels are indistinguishable](assets/solid_notation/converging.png)

The cube settles almost immediately, and the angle takes the whole descent. `cubeSize` goes
`1.350 → 0.847` inside the first 150 iterations and then spends the remaining four thousand between
`0.879` and `0.855`; `barTilt` goes `25.0° → 22.5°` in that same span and needs until iteration 2400
to reach `0.18°`. Both are visible in the strip: the body settles in frame two, the rod is still
turning in frame five.

`barRadius` gets worse before it gets better. It goes `0.420 → 0.464` over the first 150 iterations before coming back down through
`0.356` and `0.290` to `0.281`, which is the fat stub in frame two. While the cube is still far too
big the rod is the only thing that can carry the target's volume, and it is rewarded for thickening
until the cube gets out of the way. The loss falls at every frame, so only a per-parameter trace
shows this.

The cube reaches its compromise early because a compromise is a shallow, wide minimum: it is already
as close to a sphere as a cube gets. The angle has a real minimum at the bottom of a narrow valley,
so it walks all the way down. Stopped at iteration 500, this fit reports a reasonable-looking
`loss 1.38e-02`, five times lower than the seed, and a `barTilt` of `16.3°` that is still far off.

At the end the cylinder is recovered: `2.197225` against a true `2.20`, `0.281335` against a true
`0.28`, and `barTilt`, seeded 25° off, back to `-0.009525°`. The cube settled at `0.855279`. No side
length makes a cube a sphere, but there is a sensible range: a cube that fits a sphere of radius `R` at all has a side between the inscribed
\( 2R/\sqrt{3} = 0.7159 \) and the circumscribed `2R = 1.2400`. `0.855279` sits inside it, nearer the inscribed
end, which is where a least-squares fit on a *field* belongs.

Adding the tilt does not change the final loss: the four-parameter residual and the three-parameter
one agree to six figures. All of the residual comes from the cube.

The report prints all four numbers the same way, and nothing in the loss says which are recovered
values and which is a compromise. Only you know which parts of your model can represent which parts
of the target, so read the report with that in mind.

??? aside "Why this fit needs 6000 iterations when the recovery fit needed 14"

    `barTilt` is measured in **degrees** and everything else is measured in **units of the shape**,
    and `SolidFitOptions` carries one `learningRate` for all of them. ADAM's step is bounded by that
    rate, so a parameter whose natural scale is ~25 moves at the same ~0.015 per iteration as one
    whose natural scale is ~1. At `iterations = 1200` this fit stopped on `max iterations` with
    `barTilt 25.000000 -> 5.752590`. It was still moving: 19.25° in 1200 steps is the step cap times
    the iteration count. At 6000 it converges on the gradient tolerance in 4176.

    So the angle costs about ten times the iterations of the same fit without it (4176 against
    387). If you add an angle to an ADAM fit and it seems to stall, check the arithmetic:
    `iterations x learningRate` against the distance the parameter has to travel. Or leave
    `method` at its LBFGS default, whose line search is indifferent to units: on this problem it
    reaches the same loss in 36 iterations. The figures use ADAM because its small steps make a
    readable filmstrip ([`dev_docs/SOLIDSL_OPTIMIZER_MEASUREMENTS.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/SOLIDSL_OPTIMIZER_MEASUREMENTS.md)).

A cube small enough to sit wholly inside the bar never moves at all: seeded at `0.40` against a bar
of radius `0.55`, `cubeSize` comes back `0.400000` and `fit.deadParameters` names it.

### What makes a parameter refuse to move

This is the failure mode of inverse design, and it presents as a *converged* optimisation. A hard
`Union` is a pointwise `min`, so it hands the **whole** derivative to whichever child is nearest. A
child that is nowhere nearest (a small sphere swallowed inside a large one) receives exactly `0.0`
from every sample, and a descent on its radius stops immediately because the gradient really is
zero.

```diffstatic {data-lang=kotlin}
unionOf([sphere(1.0), sphere(0.25)]).parameterize { … }
    .fitParameters(target, …).deadParameters      // [inner]

smoothUnion(sphere(1.0), sphere(0.25), k = 0.9).parameterize { … }
    .fitParameters(target, …).deadParameters      // []
```

`SolidFit.deadParameters` names the parameters whose gradient was exactly zero at the start, and
those the descent never moved off their seed. It is
reported rather than thrown, because a legitimately dead parameter is a fine thing to have in a
vector — a fit over six holes where one is genuinely irrelevant — and it is the *unexpectedly* dead
one that looks like a success.

When it names a parameter you expected to move, try changing the model or seeding it differently.
The swallowed sphere’s gradient is zero over a whole region, so a random nudge or restart from
nearby is unlikely to help. Give the sphere some points where it is the closest feature. Blend instead of taking a hard `min` (the
`smoothUnion` above, whose blend passes some derivative to both children), or seed the parameter
where its child reaches the surface: the cube above that never moved from `0.40` inside a bar of
radius `0.55` is the same parameter that the fit above, seeded at `1.35`, carried to `0.855279`.

### Fitting to a point cloud

`fitParameters` wants signed distances at its sample points, which is a rich target and a slightly
circular one: the distances come from `toScalarField()`, so the oracle already speaks the model's
language. `fitToPointCloud` takes what you actually have — unoriented points on a surface, no sign,
no normals, no correspondence, some noise:

```diffstatic {data-lang=kotlin}
val cloud = target.samplePointCloud(count = 3000, seed = 4, noise = 0.004)
val fit = template.fitToPointCloud(cloud, start = [0.3, 1.1, 0.4])
```

The loss is \( f(p_i)^2 \) averaged over the cloud, and everything that goes wrong follows from what it
leaves out. Nothing in it wants the interior filled, so a shape that puts *some* surface through the
points scores as well as the one that generated them. A cloud that surrounds a closed surface pins it
from every side and recovers well; crop it to one hemisphere and every parameter that only shows
itself on the missing side wanders freely, with the loss never going up. `Shell` and `Round` are
riskier here than under `fitParameters` for the same reason: `abs(f) − t` is zero on two surfaces, so
a shell can satisfy a cloud with the wrong one. `SolidCloudFit.unconstrainedParameters` is the
point-cloud analogue of `deadParameters` and exists for the same reason — the failure arrives looking
like convergence.

#### A one-sided view

Here the target is three lobes in a row, each with its own radius, and the cloud is cropped to
`x < 0.10`, as a scanner looking from one side would see it. The right-hand lobe is centred at
`x = 0.8`, so no point lands on it. `unconstrainedParameters` is computed from the gradient at the
start, so a fit with `iterations = 0` reports it before the descent takes a single step:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/one_sided.png" wait="12.0" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

// Three lobes on the X axis with independent radii.
val template =
    smoothUnion(
            smoothUnion(sphere(0.50), sphere(0.35).at(-0.80, 0.0, 0.0), 0.25),
            sphere(0.42).at(0.80, 0.0, 0.0),
            0.25,
        )
        .parameterize {
            param("middle", "SmoothUnion/a/SmoothUnion/a/Sphere.radius")
            param("left", "SmoothUnion/a/SmoothUnion/b/Translate/Sphere.radius")
            param("right", "SmoothUnion/b/Translate/Sphere.radius")
        }
        .orThrow()

val truth: DoubleArray = [0.50, 0.35, 0.42]
val seed: DoubleArray = [0.30, 0.56, 0.20]

// The view from one side: everything right of x = 0.10 is never seen.
val cloud = template.withValues(truth).samplePointCloud(count = 4000, seed = 4).filter { x, _, _ -> x < 0.10 }

// Before the descent: zero iterations, so this is only the gradient at the seed.
val before = template.fitToPointCloud(cloud, seed, SolidFitOptions(iterations = 0))
println("before any step, unconstrained: ${before.unconstrainedParameters}")

val fit = template.fitToPointCloud(cloud, seed)
println(fit.report())

// Each cloud point drawn as a tiny octahedron, so the cloud can sit in a mesh panel.
fun dots(c: SolidPointCloud, r: Float = 0.014f): TriMesh {
    val pos = FloatArray(c.size * 18)
    val faces: IntArray = [0, 2, 4, 2, 1, 4, 1, 3, 4, 3, 0, 4, 2, 0, 5, 1, 2, 5, 3, 1, 5, 0, 3, 5]
    val idx = IntArray(c.size * 24)
    for (i in 0 until c.size) {
        val x = c.xs[i].toFloat()
        val y = c.ys[i].toFloat()
        val z = c.zs[i].toFloat()
        val corners: FloatArray = [x + r, y, z, x - r, y, z, x, y + r, z, x, y - r, z, x, y, z + r, x, y, z - r]
        corners.copyInto(pos, i * 18)
        for (k in faces.indices) idx[i * 24 + k] = i * 6 + faces[k]
    }
    return TriMesh(pos, idx)
}

val right = template.names.indexOf("right")
fun m(e: SolidExpr) = e.march(resolution = 96, margin = 0.05)
threeGrid(
    "the cloud  ·  ${cloud.size} points, x < 0.10" to dots(cloud),
    "seed  ·  right = %.2f".format(seed[right]) to m(template.withValues(seed)),
    "fitted  ·  right = %.6f".format(fit.values[right]) to m(fit.fitted),
    "truth  ·  right = %.2f".format(truth[right]) to m(template.withValues(truth)),
    channel = "one_sided",
    columns = 4,
    height = 230,
    view =
        MeshView(width = 250, height = 190, yawDegrees = 0.0, pitchDegrees = 30.0, distance = 3.6, wireframe = false),
    padding = 1.41,
)
```

![Four panels in a row, grey on a dark background, all seen from above with X running left to right. First, labelled "the cloud, 2065 points, x < 0.10", a scatter of small grey dots tracing the left and middle lobes, cut off sharply at its right edge. Second, labelled "seed, right = 0.20", a large left lobe joined to a smaller middle lobe, and a small separate ball far to the right. Third, labelled "fitted, right = 0.200000", a medium left lobe and a large middle lobe joined smoothly, with the same small ball now hanging off the middle by a thin neck. Fourth, labelled "truth, right = 0.42", three well-joined lobes with the right one nearly as large as the left](assets/solid_notation/one_sided.png)

The left and middle lobes come back to within `4e-4` of the truth. `right` is still `0.200000`,
the seed, after a descent that reports convergence, and `unconstrainedParameters` named it before
the first step. The loss cannot see it: there are no points out there to be off the surface. More
iterations, a different optimiser or a restart do not change that; more of the view does.

#### The same view, with noise

A real scanner does not return points on the surface. Here is the same cropped view with
`noise = 0.02` added to every point, five times the jitter of the first example and about a
twentieth of the smallest radius:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/one_sided_noisy.png" wait="12.0" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

val template = smoothUnion(
    smoothUnion(sphere(0.50), sphere(0.35).at(-0.80, 0.0, 0.0), 0.25),
    sphere(0.42).at(0.80, 0.0, 0.0),
    0.25,
).parameterize {
    param("middle", "SmoothUnion/a/SmoothUnion/a/Sphere.radius")
    param("left", "SmoothUnion/a/SmoothUnion/b/Translate/Sphere.radius")
    param("right", "SmoothUnion/b/Translate/Sphere.radius")
}
    .orThrow()

val truth: DoubleArray = [0.50, 0.35, 0.42]
val seed: DoubleArray = [0.30, 0.56, 0.20]

// The same one-sided view, now with Gaussian jitter of 0.02 on every point.
val cloud =
    template.withValues(truth).samplePointCloud(count = 4000, seed = 4, noise = 0.02).filter { x, _, _ -> x < 0.10 }

val fit = template.fitToPointCloud(cloud, seed)
println(fit.report())
for ((i, name) in template.names.withIndex()) {
    println("%-6s fitted %.6f  truth %.2f  error %+.4f".format(name, fit.values[i], truth[i], fit.values[i] - truth[i]))
}

fun dots(c: SolidPointCloud, r: Float = 0.014f): TriMesh {
    val pos = FloatArray(c.size * 18)
    val faces: IntArray = [0, 2, 4, 2, 1, 4, 1, 3, 4, 3, 0, 4, 2, 0, 5, 1, 2, 5, 3, 1, 5, 0, 3, 5]
    val idx = IntArray(c.size * 24)
    for (i in 0 until c.size) {
        val x = c.xs[i].toFloat()
        val y = c.ys[i].toFloat()
        val z = c.zs[i].toFloat()
        val corners: FloatArray = [x + r, y, z, x - r, y, z, x, y + r, z, x, y - r, z, x, y, z + r, x, y, z - r]
        corners.copyInto(pos, i * 18)
        for (k in faces.indices) idx[i * 24 + k] = i * 6 + faces[k]
    }
    return TriMesh(pos, idx)
}

val right = template.names.indexOf("right")
fun m(e: SolidExpr) = e.march(resolution = 96, margin = 0.05)
threeGrid(
    "the cloud  ·  ${cloud.size} points, noise 0.02" to dots(cloud),
    "fitted  ·  right = %.6f".format(fit.values[right]) to m(fit.fitted),
    "truth  ·  right = %.2f".format(truth[right]) to m(template.withValues(truth)),
    channel = "one_sided_noisy",
    columns = 3,
    height = 230,
    view =
        MeshView(width = 250, height = 190, yawDegrees = 0.0, pitchDegrees = 30.0, distance = 3.6, wireframe = false),
    padding = 1.41,
)
```

![Three panels in a row, grey on a dark background, seen from above with X running left to right. First, labelled "the cloud, 2075 points, noise 0.02", a fuzzy scatter of grey dots tracing the left and middle lobes, its right edge ragged. Second, labelled "fitted, right = 0.200000", a left lobe and a larger middle lobe joined smoothly, with a small ball hanging off the middle by a thin neck. Third, labelled "truth, right = 0.42", three well-joined lobes](assets/solid_notation/one_sided_noisy.png)

The printed errors show what the noise costs. `left` comes back at `0.352059` and `middle` at
`0.500569`, errors of `+0.0021` and `+0.0006`: larger than the clean run's `4e-4`, still a
fraction of the `0.02` jitter, because two thousand points average it out. `right` is `0.200000` again. The noise makes the fit a little less certain on the visible lobes. The hidden lobe is still
underdetermined.

### Recovering the program {#recovering-the-program}

`fitParameters` tunes the numbers in a program you wrote. If you want Field to choose the
construction itself, including where to put a hole or whether to add a cylinder or a block,
use `searchProgram`. Give it a `SolidSamples` and it returns a construction program made of blocks, Z cylinders, extruded polygon prisms and revolved polygon
profiles, all joined and then cut. You get the program back as box code.

Here are the four parts this section recovers, and under each one what the search is given: 900
points from `sampleSurfaceField`, each with its signed distance to the part. Only the points inside
the part are drawn here. The search never sees the solid in the top row, only its samples:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/structure_targets.png" wait="60.0" timeout="240" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

val hexagon = Profile.ngon(6, 0.8)
val parts = [
    "L-bracket with a hole" to
        cuboid(2.0, 1.0, 0.3).at(0.0, 0.0, 0.15) + cuboid(0.3, 1.0, 1.2).at(-0.85, 0.0, 0.6) -
        cylinder(0.8, 0.22).at(0.4, 0.0, 0.15),
    "plate with two bosses" to
        cuboid(2.4, 1.4, 0.25).at(0.0, 0.0, 0.125) + cylinder(0.6, 0.25).at(-0.6, 0.0, 0.55) +
        cylinder(0.6, 0.25).at(0.6, 0.0, 0.55),
    "hexagonal nut" to hexagon.extruded(0.5) - cylinder(0.8, 0.35).at(0.0, 0.0, 0.25),
    "flanged turned part" to
        Profile.polygon([P2(0.0, 0.0), P2(1.0, 0.0), P2(1.0, 0.25), P2(0.45, 0.25), P2(0.45, 1.2), P2(0.0, 1.2)])
            .revolved() - cylinder(1.6, 0.2).at(0.0, 0.0, 0.6),
]

// Each inside sample drawn as a tiny octahedron, so the samples can sit in a mesh panel.
fun dots(s: SolidSamples, r: Float = 0.02f): TriMesh {
    val inside = s.distances.indices.filter { s.distances[it] <= 0.0 }
    val pos = FloatArray(inside.size * 18)
    val faces: IntArray = [0, 2, 4, 2, 1, 4, 1, 3, 4, 3, 0, 4, 2, 0, 5, 1, 2, 5, 3, 1, 5, 0, 3, 5]
    val idx = IntArray(inside.size * 24)
    inside.forEachIndexed { n, i ->
        val x = s.xs[i].toFloat()
        val y = s.ys[i].toFloat()
        val z = s.zs[i].toFloat()
        val corners: FloatArray = [x + r, y, z, x - r, y, z, x, y + r, z, x, y - r, z, x, y, z + r, x, y, z - r]
        corners.copyInto(pos, n * 18)
        for (k in faces.indices) idx[n * 24 + k] = n * 6 + faces[k]
    }
    return TriMesh(pos, idx)
}

val samples = parts.map { (_, part) -> part.sampleSurfaceField(count = 900, seed = 3) }
threeGrid(
    *(parts.map { (name, part) -> name to part.march(resolution = 56, margin = 0.05) } +
        parts.zip(samples).map { (p, s) -> "${p.first} · samples" to dots(s) }).toTypedArray(),
    channel = "structure_targets",
    columns = 4,
    height = 460,
    sharedScale = true,
    view = MeshView(width = 210, height = 180, yawDegrees = 32.0, pitchDegrees = 28.0, wireframe = false),
)
```

![Eight small renders in two rows of four, grey on a dark background. Top row, the four target solids: an L-bracket with a round hole through its base, a flat plate with two upright cylindrical bosses, a hexagonal nut with a round bore, and a turned part with a wide flange, a narrower cylinder above it and a bore down the middle. Bottom row, under each solid, a sparse scatter of grey dots: the inside samples of that part, tracing its outline loosely, with the nut's bore and the bracket's L visible as gaps and edges](assets/solid_notation/structure_targets.png)

The method comes from *ICAD* ([arXiv 2611.37246](https://arxiv.org/abs/2611.37246), CC-BY-4.0). The
paper publishes no code, so this implementation follows its description:

1. **Detectors** read the samples and propose whole programs: the bounding block and cylinder of
   the inside points, the best regular 3- to 8-gon prism, a stepped revolution read off the largest
   radius in each z slice, and the bottom and top slab of a plate. Each one is fitted, then offered
   again with a through-bore cut wherever it holds material the target lacks.
2. **A genetic search** changes the structure. It adds a feature where material is missing, cuts
   one (often a through-bore) where there is too much, removes a feature, flips one between join
   and cut, swaps a block for a cylinder, adds or drops a profile vertex, or snaps a prism to a
   regular polygon. Each generation is one `PopulationSearch.evolve` call, and the population is
   cut back one structure at a time, so a freshly added hole is not crowded out by jittered copies
   of the leader.
3. **Gradient descent** refines the top half of every generation through `fitParameters`, and the
   fitted numbers go back into the genome.
4. **A post-pass** removes each feature whose removal costs nothing, tries each feature as a
   cylinder and as a block, and drops profile vertices that do not earn their place. Removing
   features is also how a swallowed child under a hard union goes (see
   [What makes a parameter refuse to move](#what-makes-a-parameter-refuse-to-move)): taking it out
   changes nothing.

Fitness starts with the negative mean squared difference between the two distance fields, with
both fields clamped to a band around the surface. The score divides this by the mean square of
the clamped target distances. Two costs
are subtracted from it: a small one per feature, and one for any feature that reaches outside the
part's bounds. The second is what stops the search from trimming a body with a cut ten times the
size of the part.

Start with `sampleSurfaceField` to give the search more points near the target’s surface.

```diffstatic {data-lang=kotlin}
val target = part.sampleSurfaceField(count = 900, seed = 3) // the search sees only this
val result = target.searchProgram()

println(result.report())
result.best.toExpr() // an ordinary SolidExpr
result.best.toCode() // the same program as box code
```

Uniform sampling gives very few points to small features. A 0.22 radius hole through a 0.3 plate
holds about five of 1200 uniform points, so the true three-feature bracket scores worse than the
same bracket without its hole: -0.0120 against -0.0104. A search on that objective stops at the
second generation, and it is right to stop. `sampleSurfaceField` puts 70% of its points within 6%
of the part's size of the surface. On those samples the true bracket scores -0.0120 and the bracket
without its hole scores -0.0254, so the hole is worth finding.

Compare the programs in the table below. Each part is written as a
`SolidProgram` (the same feature vocabulary the search uses: `SolidFeature.block`, `cylinder`,
`prism` and `revolve`, with `.cut()` for a subtraction), turned into a solid, and sampled.
The search sees only those samples. Both columns are printed by the same `toCode()`, on the left
for the program that made the part and on the right for the program the search returned. Under
the table each target is rendered next to the solid the search's program makes:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/structure_programs.png" wait="90.0" timeout="300" capture="box" open-outputs="true" padding="20" scale="1.5"}
:::static
import afield.lang.solidsl.*
import kotlin.math.*

val hexagon = (0 until 6).map { k -> P2(0.8 * cos(k * PI / 3), 0.8 * sin(k * PI / 3)) }

// The four parts, written in the search's own vocabulary so both columns print the same way.
val parts = [
    "L-bracket with a hole" to SolidProgram([
        SolidFeature.block(2.0, 1.0, 0.3, cz = 0.15),
        SolidFeature.block(0.3, 1.0, 1.2, cx = -0.85, cz = 0.6),
        SolidFeature.cylinder(0.8, 0.22, cx = 0.4, cz = 0.15).cut(),
    ]),
    "plate with two bosses" to SolidProgram([
        SolidFeature.block(2.4, 1.4, 0.25, cz = 0.125),
        SolidFeature.cylinder(0.6, 0.25, cx = -0.6, cz = 0.55),
        SolidFeature.cylinder(0.6, 0.25, cx = 0.6, cz = 0.55),
    ]),
    "hexagonal nut" to SolidProgram([
        SolidFeature.prism(hexagon, h = 0.5),
        SolidFeature.cylinder(0.8, 0.35, cz = 0.25).cut(),
    ]),
    "flanged turned part" to SolidProgram([
        SolidFeature.revolve([P2(0.0, 0.0), P2(1.0, 0.0), P2(1.0, 0.25), P2(0.45, 0.25), P2(0.45, 1.2), P2(0.0, 1.2)]),
        SolidFeature.cylinder(1.6, 0.2, cz = 0.6).cut(),
    ]),
]

val table = StringBuilder()
val renders = mutableListOf<Pair<String, TriMesh>>()
for ((name, generator) in parts) {
    val truth = generator.toExpr()
    val found = truth.sampleSurfaceField(count = 900, seed = 3).searchProgram().best
    val iou = solidIoU(truth, found.toExpr())
    println("$name: IoU %.3f".format(iou))

    // Each program is spliced at column zero inside its fence, so it arrives byte for byte.
    table.append(
        "#### $name · IoU %.3f\n:::row\n**the program that made the part**\n~~~kotlin\n".format(iou) +
            generator.toCode() + "\n~~~\n---\n**the program the search returned**\n~~~kotlin\n" +
            found.toCode() + "\n~~~\n:::end\n\n"
    )
    renders += "$name · target" to truth.march(resolution = 56, margin = 0.05)
    renders += "$name · found" to found.toExpr().march(resolution = 56, margin = 0.05)
}
markdown("structure_programs", table.toString(), width = 900)

// The target and the recovered program, rendered side by side, part by part.
threeGrid(
    *renders.toTypedArray(),
    channel = "structure_program_renders",
    columns = 4,
    height = 460,
    sharedScale = true,
    view = MeshView(width = 210, height = 180, yawDegrees = 32.0, pitchDegrees = 28.0, wireframe = false),
)
```

![SolidSL code for four parts. Each part has a small capitalised heading with its name and IoU, then two code blocks side by side, "the program that made the part" on the left and "the program the search returned" on the right. Each block has one feature per line and declares any polygon profile first as val profile1 = Profile.polygon(...), so the two blocks line up row by row. L-bracket, IoU 1.000: both columns are two cuboids minus a cylinder; the recovered upright is 1.085 tall at z 0.657 instead of 1.2 at 0.6, and the recovered hole cylinder is 1.666 long instead of 0.8. Plate, IoU 1.000: both columns are a 2.4 by 1.4 by 0.25 cuboid and two cylinders of radius 0.25 at x = -0.6 and 0.6, listed in a different order. Hexagonal nut, IoU 1.000: both columns are the same six-point polygon extruded 0.5, minus a cylinder of radius 0.35. Flanged turned part, IoU 0.999: the left column is a revolve whose profile starts on the axis, minus a cylinder of radius 0.2; the right column is a single revolve whose profile starts at x = 0.2. Below the table, eight small renders in two rows of four, labelled with the part name and target or found, in pairs: the target bracket and the found bracket, the target plate and the found plate, then the nut and the turned part, each pair identical to the eye](assets/solid_notation/structure_programs.png)

For the bracket, the plate and the nut, the program on the right **is** the program on the left:
the same features, joined and cut the same way. The nut matches number for number. The plate
matches number for number, listed in a different order. The bracket differs in two numbers, and
neither changes the solid. Its upright starts at z = 0.115 instead of 0, which is inside the plate,
so the missing part was hidden anyway. Its hole is 1.666 long instead of 0.8, because a hole
through a plate has no single right length.

The turned part comes back as one revolve whose profile starts at the bore's radius, 0.2, rather
than a revolve from the axis minus a bore. That is a shorter program, and it is exactly the same
solid, because a revolve of a profile that stays 0.2 away from the axis already has the bore in it.
Each row reports IoU (intersection over union), a sampled estimate of the volume shared by
the two solids divided by the volume occupied by either. The four examples score 0.999 or better.

The JVM test `SolidSLProgramSearchTest` pins each of these four structures exactly. The bracket and the
plate need 14 generations; the nut and the turned part are right at generation zero, because a
detector proposes them whole.

The bracket shows how the search gets there. These are the best programs at generation zero and at
every generation where the program's structure changed, each with its fitness and its solid.
`result.steps` picks them out; a generation that only nudges a number is skipped. Generation zero is a tall block with a large cylinder carving out the L.
Generation 3 adds the hole to that. Generation 6 drops both for two blocks, which fit better even
without the hole. Generation 8 cuts the hole into the two-block version:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/structure_steps.png" wait="60.0" timeout="240" capture="box" open-outputs="true" padding="20" scale="1.5"}
:::static
import afield.lang.solidsl.*

val truth =
    cuboid(2.0, 1.0, 0.3).at(0.0, 0.0, 0.15) + cuboid(0.3, 1.0, 1.2).at(-0.85, 0.0, 0.6) -
        cylinder(0.8, 0.22).at(0.4, 0.0, 0.15)
val result = truth.sampleSurfaceField(count = 900, seed = 3).searchProgram()

// result.steps: generation 0 (the fitted detector seeds), then each generation whose structure changed
markdown(
    "structure_steps_code",
    result.steps.joinToString("") { g ->
        "#### generation ${g.generation} · fitness %.4f\n~~~kotlin\n".format(g.bestFitness) + g.program.toCode() + "\n~~~\n\n"
    },
    width = 900,
)
threeGrid(
    "target" to truth.march(resolution = 56, margin = 0.05),
    *result.steps.map { g ->
        "gen ${g.generation}  ·  %.4f".format(g.bestFitness) to g.program.toExpr().march(resolution = 56, margin = 0.05)
    }.toTypedArray(),
    channel = "structure_steps",
    columns = result.steps.size + 1,
    height = 230,
    sharedScale = true,
    view = MeshView(width = 210, height = 180, yawDegrees = 32.0, pitchDegrees = 28.0, wireframe = false),
)
```

![Code blocks for the bracket's best program at generations 0, 3, 6 and 8, each under a small capitalised heading with its generation and fitness, above a row of five small renders: first the target, labelled "target", an L-bracket with a hole through its base, then one render per generation. Generation 0, fitness -0.0554: a four-point polygon profile extruded 1.196 minus a cylinder of radius 1.0, rendered as an L whose inner corner is a curved scoop. Generation 3, -0.0445: the same with a second cut cylinder of radius 0.221, rendered with a hole. Generation 6, -0.0242: two cuboids, a clean L with no hole. Generation 8, -0.0120: the two cuboids minus a cylinder of radius 0.22, a clean L with its hole](assets/solid_notation/structure_steps.png)

The fitness curves show the discrete search doing the work after the first fit. The bracket climbs
in three steps, the ones shown above: the hole at generation 3, two blocks at 6, and both at 8. The plate sits on
its slab for four generations, jumps at generation 5 when the bosses arrive, and then only refines
its numbers:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/structure_bracket.png" wait="60.0" timeout="240" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

val bracket =
    cuboid(2.0, 1.0, 0.3).at(0.0, 0.0, 0.15) + cuboid(0.3, 1.0, 1.2).at(-0.85, 0.0, 0.6) -
        cylinder(0.8, 0.22).at(0.4, 0.0, 0.15)
val plate =
    cuboid(2.4, 1.4, 0.25).at(0.0, 0.0, 0.125) +
        cylinder(0.6, 0.25).at(-0.6, 0.0, 0.55) +
        cylinder(0.6, 0.25).at(0.6, 0.0, 0.55)

fun curve(part: SolidExpr) = part.sampleSurfaceField(count = 900, seed = 3).searchProgram().history

val b = curve(bracket)
val p = curve(plate)
showChart(
    "L-bracket" to b.map { it.bestFitness },
    "plate with two bosses" to p.map { it.bestFitness },
    x = b.map { it.generation },
    title = "best program per generation (0 = fitted detector seeds)",
    xLabel = "generation",
    yLabel = "fitness",
    channel = "structure_bracket",
)
```

![A line chart titled best program per generation, fitness against generations 0 to 14, with two lines. The L-bracket line starts near -0.055, steps up at generation 3, again at generation 6, and reaches about -0.012 at generation 8, flat after that. The plate line starts much lower, near -0.16, stays flat until generation 4, jumps to about -0.017 at generation 5, and creeps up to about -0.013 by generation 14](assets/solid_notation/structure_bracket.png)

The population shows the same steps. Below are the bracket's four best programs after the first
generation and after the last. After the first generation the two leaders are Ls with no hole,
and the other two are a revolution a cut has pared into something like an L. After 14 generations
the leader is the true program with its hole, and one of the other three also has the hole:

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/structure_population.png" wait="60.0" timeout="240" capture="box" open-outputs="true" padding="20"}
:::static
import afield.lang.solidsl.*

val truth =
    cuboid(2.0, 1.0, 0.3).at(0.0, 0.0, 0.15) + cuboid(0.3, 1.0, 1.2).at(-0.85, 0.0, 0.6) -
        cylinder(0.8, 0.22).at(0.4, 0.0, 0.15)
val result = truth.sampleSurfaceField(count = 900, seed = 3).searchProgram()

fun row(label: String, programs: List<SolidProgram>) =
    programs.take(4).mapIndexed { i, p ->
        "$label #${i + 1}  ·  ${p.features.size} feat." to p.toExpr().march(resolution = 56, margin = 0.05)
    }
threeGrid(
    *(row("gen 1", result.early) + row("gen ${result.history.last().generation}", result.late)).toTypedArray(),
    channel = "structure_population",
    columns = 4,
    height = 440,
    sharedScale = true,
    view = MeshView(width = 200, height = 180, yawDegrees = 32.0, pitchDegrees = 28.0, wireframe = false),
)
```

![Two rows of four grey solids. Top row, generation one: two L-shaped brackets without a hole, then two rounded shapes, a disc pared by a cut, each with a flat wall on one side. Bottom row, generation fourteen: an L-bracket with a round hole through its base, an L without the hole, a second L with the hole, and another L without it](assets/solid_notation/structure_population.png)

When searching for your own parts, three limitations are worth keeping in mind.

- **Fewer generations miss small features.** At 600 samples and 8 generations the bracket comes
  back without its hole on all three seeds tried, and on one seed the plate comes back with a bar
  across both bosses instead of two bosses.
- **Uniform samples miss small features at any budget**, for the reason above.
- **The vocabulary is Z-aligned.** An X-aligned hole, chamfer or fillet cannot be expressed in the current search vocabulary.

The search runs for 5 to 15 seconds per part, and nearly all of that time goes to the gradient
fits. In a box it draws a progress bar that moves with each fit and names the generation, the best
fitness and the feature count; `SolidSearchOptions(showProgress = false)` turns it off. Open the [`solidsl_structure_search`](agent_transcripts.md#solidsl_structure_search)
transcript to run the searches in Field.

## Axis conventions

Primitives are centred on the origin. Everything else follows Manifold's conventions unchanged:

- `cylinder` runs along **Z**.
- `Profile.extruded(h)` runs from `z = 0` to `z = h` — *not* centred, because `Section.extruded` is not.
- `Profile.revolved()` turns about **Z**, profile at \( x \ge 0 \), counter-clockwise from `+X`.
- `turned(x, y, z)` is in **degrees**, applied X then Y then Z.

There is no `Torus` node:
`torus(R, r)` is a function that builds `Profile.circle(r).translated(R, 0).revolved()`, which is
what a torus is.

## Open this {#open-this}

<iframe
  style="width:100%;height:520px;border:1px solid #2a3038;border-radius:8px"
  src="offline.html?file=assets/agent_transcripts/solidsl_gallery/metadata.edn"
  loading="lazy"></iframe>

The [`solidsl_gallery`](agent_transcripts.md#solidsl_gallery) starting point has six boxes. Open it and run them:

**One shape, two evaluations** puts one part through both lowerings and shows the meshes side by side.
Change `boreRadius` or drop `quality` to 24 and watch the agreement degrade to the faceting floor.

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/gallery-cross-check.png" wait="8.0" capture="box" open-outputs="true" padding="20" embed=true hidden=true name="solidsl-gallery-cross-check" macro-file="../../dev_docs/agents/transcripts/solidsl_gallery.yaml" capture-box="cross_check" alt="The one shape, two evaluations box after a run: the same bracket meshed by Manifold exact CSG and by marching its distance field, with triangle counts, volumes and how far apart the two surfaces are."}
// dev_docs/agents/transcripts/solidsl_gallery.yaml creates and runs the three gallery boxes.
```

**The same source as a GLSL raymarcher** shows the emitted shader, the step scale, and the simplifier
dropping 40 extra bores, most of them nowhere near the part.

**Refusals, and the hybrid build** lists the whole refusal catalogue with its reasons, and sets the
smallest-subtree level set beside what the naive one would have cost.

```diffstatic_runner {data-lang=kotlin screenshot="assets/solid_notation/gallery-refusals.png" wait="8.0" capture="box" open-outputs="true" padding="20" embed=true hidden=true name="solidsl-gallery-refusals" macro-file="../../dev_docs/agents/transcripts/solidsl_gallery.yaml" capture-box="refusals" alt="The hybrid build panel of the refusals box: a plate with four exact bores and one marched, blended spherical post, reported as a single watertight solid."}
// dev_docs/agents/transcripts/solidsl_gallery.yaml creates and runs the three gallery boxes.
```

**Folds: the Koch snowflake in O(N)** draws the [fold snowflake](#folds-the-koch-snowflake-in-on)'s
isolines and prints its size beside the naive union's; the slider moves it between levels 1 and 6.

**Folds and repeats in 3D: Menger and Sierpinski** draws a slice through each of the
[two 3D fractals](#folds-and-repeats-in-3d) with its isolines and prints their node counts and GLSL
sizes; the slider moves both between levels 0 and 5.

**How far a ray may step** counts the sphere tracer's steps and marks the rays that pass a surface, with a
menu for the [step rule](#how-far-a-ray-may-step) and a slider for the twist.

All six need nothing but Field; the second needs no Manifold at all. The first and third print a
clear "install Manifold" message and fall back to the field lowering when it is absent.

For fitting there is a second starting point, [`solidsl_inverse`](agent_transcripts.md#solidsl_inverse),
which needs no Manifold at all. Open it and run its three boxes:

- **a solid, and its exact gradient** — the slot census, a template, and `checkGradient` against
  central differences computed in the box. The last probe is the ball's own centre, where the
  *parameter* gradient is exact and the *position* gradient is `NaN` and the check says so.
- **inverse design** — the fit above, with the loss curve, the seed and the fitted solid in one
  output.
- **what refuses, and the one that does not** — every parameterisation refusal with its reason, then
  a swallowed child dying under a hard `Union` and living under a smooth one.

For structure there is a third, [`solidsl_structure_search`](agent_transcripts.md#solidsl_structure_search):
three boxes that each run a [program search](#recovering-the-program) on a part and show what came
back.

[`solidsl_faces`](agent_transcripts.md#solidsl_faces) has the two live boxes from
[Every face has a name](#every-face-has-a-name) and [Parts that fit together](#parts-that-fit-together): the solid you
click, and the lamp you pull about.

The rough solids have their own starting point, [`rough_solids`](agent_transcripts.md#rough_solids), with
sliders for the length scale and the amplitude. It needs a GPU.

## Where to go next

- [Talking a solid into existence](solid_conversation.md): a SolidSL study in AI4 chat, which the
  model edits, turns, cuts open and shades in GLSL of its own.
- [Shapes from constraints](ceres.md): the same kind of dragging for a shape's corners and edges, with Ceres.
- [Drag handles](three_output.md#drag-handles): more of what a handle in a scene can do.
- [Studies](studies.md): the operations a study shares with the function, shader and scene studies.
- [Gaussian processes](gaussian_processes.md): the noise behind a [rough surface](#a-rough-surface),
  and how to condition a field on measurements.

Things to try from here:

- Put a slider on `arm(2.2)` and solve again from the old pose, for a lamp that grows.
- A linkage: a crank, two rods and a foot, with the crank's angle pulled round by `loop { }`.
- Write a word on a face with `frameOf(…).draw(…)`, and cut it in.
