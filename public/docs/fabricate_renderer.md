# Fabricate Renderer

[`StandardRenderer`](reference/renderers.md#standardrenderer-kt-standardrenderer) is the quick path into the fabricated renderer: a scene you have only registered geometry into comes back lit, shadowed and ambient-occluded by the stock setup. Metalness changes the material, shadows land where objects touch the ground, and ambient occlusion darkens contacts. Tone mapping is the one thing you have to ask for (see [Tone mapping and bloom](#tone-mapping-and-bloom)).

This page shows the renderer in use. For experimental area lights, Vulkan ray-query shadows and optional RTXDI resampling, see [Direct lighting](direct_lighting.md). The [Renderers](reference/renderers.md) reference page lists every public declaration in the fabricated package with its KDoc, including the scene graph and pass classes the examples below use, and the two renderers this page does not cover: the progressive path tracer and the Gaussian splat renderer.

The most demanding scene on the page is `assets/fabricate_demo/ToyCar.glb`, paired with the `venice_sunset_1k.exr` environment. ToyCar carries transmission, clearcoat, sheen, tangent-space normal maps, texture transforms, and multiple texture semantics. Venice Sunset drives the image-based-lighting path through `LoadedTexture.fromExrFile(...)`, which decodes EXR channels into RGBA32F, can build GGX-prefiltered radiance mips, and samples that mip chain by roughness.

??? aside "How the captures on this page are made"
    The docs runner drives `StandardRendererDocsHarness`: it builds `FabricateNode` and `FabricateMaterial`
    state, binds renderer meshes to node world transforms, asks [`FabricateScenePlanner`](reference/renderers.md#fabricaterenderplan-kt-fabricatesceneplanner) for the draw and
    material queues, then attaches the `FabricateFrameGraph` for capture.

The common pattern is:

```diffstatic {data-lang=kotlin}
val bundle = StandardRenderer.build(renderer)

val material = FabricateMaterial(
    baseColor = Vector4f(0.83f, 0.58f, 0.28f, 1f),
    metallic = 0.18f,
    roughness = 0.36f,
)

val node = bundle.sceneGraph.mesh(name = "torus", material = material) {
    transform.set(Matrix4f().translate(0f, -0.18f, 0f))
    renderable?.userData = "torus"
}

val mesh = bundle.registerTestTorus(name = "torus", slices = 64, stacks = 64, renderer = renderer)
mesh.bindNode(node)
mesh.applyFabricateMaterial(material)

val plan = bundle.applyScenePlan()
println(plan.opaque.map { it.node.name })
println(plan.materials.first())

bundle.attachTo(renderer)
bundle.present(renderer = renderer)
```

`StandardRenderer.Bundle` is the object to keep around. It owns the off-screen render targets, the modules that draw into them, the scene defaults, the scene graph, and the post stack. Most sketches should build one bundle, register geometry into it, attach its frame graph to a window, then present the post-stack output.

Use the high-level layer for:

- `bundle.sceneGraph`: hierarchy, transforms, animation samples, visibility, material intent, and glTF import.
- `bundle.registerCube(...)`, `registerSphere(...)`, `registerPullingMesh(...)`: geometry that should render through both the g-buffer and shadow pass.
- `bundle.registerTransparentPullingMesh(...)`: blended geometry that should draw after deferred lighting.
- `bundle.addLight(...)` + `bundle.syncLights()`: directional/point/spot lights; `bundle.showEnvironmentBackground()` draws the environment map as the backdrop.
- `bundle.postStack`, `bundle.addShaderEffect(...)`, `bundle.setToneMapping(...)`, `bundle.addBloom(...)`: fullscreen image effects, tone mapping, and bloom after opaque and transparent composition.

Drop down to raw `Module`, `Mesh`, `RenderToTexture`, or push constants when you need a shader or
buffer layout that the bundle does not know about yet. A [GPU schema](gpu_schema.md) can describe
that layout once for both Kotlin and GLSL. Keep the transformations and materials in the scene
graph even then, and let the planner classify them before the module maps are committed.

The current built-in frame graph is:

```diffstatic {data-lang=kotlin}
std - gbuffer
std - shadow
std - ao
std - lighting
std - transparency
std - motion - blur
std - aa
```

Inspect or edit that order before attaching it:

```diffstatic {data-lang=kotlin}
val graph = bundle.frameGraph()
println(graph.passNames())

// Insert custom utility passes around the named built-ins.
graph.insertBefore("my-pre-light-pass", FabricateFrameGraph.PASS_LIGHTING, myTarget)
graph.attachTo(renderer)
```

`bundle.attachTo(renderer)` is the convenience form for `bundle.frameGraph().attachTo(renderer)`. `bundle.present(...)` presents `bundle.postStack.output()`, so any effect you append after the stock stack becomes the final image automatically.

## Editing the built-in shaders

Fabricate's own passes are ordinary `Module`s carrying GLSL source, so they can be bound to boxes and edited/hot-reloaded exactly like a shader you write yourself. `bundle.bindShadersToBoxes()` creates one box per pass — g-buffer, shadow, AO, lighting, transparency, motion blur, FXAA, plus any post effects (tone map, bloom, your own) and textured g-buffer variants from glTF import. Each box shows the pass's `vertex`/`fragment` GLSL in editable tabs; `alt r` reloads it, `alt shift enter` does an ABI-preserving live pipeline swap.

```diffstatic {data-lang=kotlin}
val bundle = StandardRenderer.build(renderer)
bundle.setToneMapping(FabricateToneMap.ACES)
bundle.addBloom()

// Bind every built-in pass (and the post effects above) to editable boxes.
val boxes = bundle.bindShadersToBoxes()
println(
    boxes.keys,
) // std-gbuffer, std-shadow, std-ao, std-lighting, std-transparency, std-motion-blur, std-aa, std-post/bloom-composite,

// std-post/tonemap, ...

// Or hack on a single pass:
bundle.bindShaderToBox("std-lighting", bundle.lightingModule)
```

Reloads reuse the pass's existing `Parameters`, so the renderer's texture bindings, attachment formats, and push-constant seeding are preserved — only the GLSL changes. Edit the lighting fragment to try a different BRDF, or the FXAA pass to swap in a different AA, and the change is live on the next frame. `bundle.shaderModules()` returns the same `name → ModulePointer` map for programmatic access, and `bundle.shaderSources()` returns the raw `vertex`/`fragment` text for inspection without a session.

## Scene graph and transforms

Fabricate has a small scene layer on top of Field 4: nodes, local transforms, world transforms, render intent, animation samples, and draw-list ordering. The scene graph is pure Kotlin; renderer modules consume it through bound model matrices.

```diffstatic {data-lang=kotlin}
val bundle = StandardRenderer.build(renderer)
bundle.attachTo(renderer)

val parent = bundle.sceneGraph.node("pivot") {
    transform.position.set(0f, -0.2f, 0f)
}

val glass = bundle.sceneGraph.mesh(
    name = "glass",
    parent = parent,
    material = FabricateMaterial(Vector4f(0.45f, 0.70f, 1.0f, 0.35f)).transparent(0.35f),
) {
        transform.position.set(0.4f, 0f, -0.45f)
        transform.scale.set(0.7f, 0.7f, 0.7f)
    }

bundle.sceneGraph.updateWorldTransforms()
val worldMatrix = Matrix4f(glass.worldMatrix)
```

Draw lists are computed from the same tree. Opaque items are sorted front-to-back, transparent items back-to-front, and shadow casters are separated:

```diffstatic {data-lang=kotlin}
val lists = bundle.sceneDrawLists()
println(lists.opaque.map { it.node.name })
println(lists.transparent.map { it.node.name })
println(lists.shadowCasters.map { it.node.name })
```

Once the bundle is attached, it re-sorts transparent meshes for the camera every frame, so moving
transparent objects stay in order without a call.

## Render planning

The scene graph answers "what exists?" and the render plan answers "what order should it draw in?" `FabricateScenePlanner` walks the current scene, resolves material records into a compact table, and splits draw items into opaque, alpha-mask, transparent, and shadow-caster queues.

```diffstatic {data-lang=kotlin}
val planner = FabricateScenePlanner()
val plan = planner.plan(bundle.sceneGraph, cameraPosition = Vector3f(bundle.scene.camera.at))

println(plan.opaque.map { it.node.name })
println(plan.alphaMask.map { it.node.name })
println(plan.transparent.map { it.node.name }) // back-to-front
println(plan.materials.size)
```

The planner is pure Kotlin. Because it allocates no Vulkan objects, you can run it in tests and harnesses. A `FabricateRenderItem` carries the node, renderable, material id, queue, current world matrix, previous world matrix, and camera distance. A `FabricateMaterialRecord` is the CPU-side handoff shape for material buffers: base color, metalness, roughness, alpha mode, cutoff, double-sided state, and a texture mask placeholder.

Style rule: keep user intent on `FabricateMaterial` and `FabricateRenderable`; let the planner classify it. Prefer `FabricateAlphaMode.OPAQUE`, `.MASK`, and `.BLEND` over ad hoc booleans, and use `material.sortOrder` only when a stable override matters.

## Default scene

The default scene is a plain one: three colored torii, the standard camera, and the stock lighting setup. It is what [`StandardRenderer.build(...)`](reference/renderers.md#standardrenderer-kt--standardrenderer--build) gives you before you have chosen anything, so it is also the shortest route to a picture.

The scene is node/material creation plus mesh binding, and nothing else:

```diffstatic {data-lang=kotlin}
fun torusNode(name: String, x: Float, color: Vector4f) {
    val material = FabricateMaterial(baseColor = color)
    val node = bundle.sceneGraph.mesh(name = name, material = material) {
        transform.set(Matrix4f().translate(x, 0f, 0f))
        renderable?.userData = name
    }
    val mesh = bundle.registerTestTorus(name = name, slices = 48, stacks = 48, renderer = renderer)
    mesh.bindNode(node)
    mesh.applyFabricateMaterial(material)
}

torusNode("left", -0.95f, Vector4f(0.17f, 0.98f, 0.24f, 1f))
torusNode("middle", 0f, Vector4f(0.98f, 0.92f, 0.22f, 1f))
torusNode("right", 0.95f, Vector4f(0.98f, 0.30f, 0.32f, 1f))
```

<!--
FIELD_TEST
id: docs.fabricate.default-scene
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, default]
timeoutSec: 120
execution: launch
waitSec: 15.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-default-native.png
    lumaComparisons:
      - darker: [0.02, 0.02, 0.12, 0.12]
        lighter: [0.28, 0.28, 0.44, 0.34]
        marginGt: 10
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-default-scene.png" alt="three torii seen face-on against black, lit from above so each carries a soft sheen along its upper edge: green on the left, yellow in the middle, dusty red on the right. All three lie in one plane and overlap, and the renderer resolves the interpenetration rather than blending it, so the middle ring is cut into curved patches of green and red wherever the outer two pass through it" source-image="/tmp/docs-fabricate-default-native.png" wait="15.0" timeout="120" execution="launch" embed=true graphics-context=true name="fabricate-default-scene" hidden=true fabricate-scene="default-scene"}
```

## Shiny torii on checkerboard planes

Reflective torii over a checkerboard floor: specular highlights, contact shadows where an object meets the ground, and shading that stays stable as the geometry gets denser.

The checkerboard here is mesh-side: alternating tile geometry receives alternating `FabricateMaterial` values. The harness packs the two parities into pulling meshes for fewer draw items; conceptually, the scene logic is this:

```diffstatic {data-lang=kotlin}
bundle.scene.camera.at.set(0f, 0.78f, -3.75f)
bundle.scene.camera.target.set(0f, -0.25f, 0f)
bundle.scene.lightDirection.set(Vector3f(-0.55f, -1.0f, -0.20f).normalize())
bundle.scene.lightIntensity = 1.55f
bundle.scene.shadowStrength = 1f
bundle.scene.aoStrength = 1f

for (row in 0 until 10) {
    for (col in 0 until 10) {
        val light = (row + col) % 2 == 0
        val material = FabricateMaterial(
            baseColor = if (light) Vector4f(0.57f, 0.57f, 0.61f, 1f) else Vector4f(0.22f, 0.22f, 0.24f, 1f),
            roughness = 0.9f,
        )
        val node = bundle.sceneGraph.mesh(name = "tile-$row-$col", material = material) {
            transform.set(
                Matrix4f().translate((col - 4.5f) * 0.52f, -1.0f, (row - 4.5f) * 0.52f).scale(0.26f, 0.02f, 0.26f),
            )
            renderable?.userData = "tile-$row-$col"
        }
        val tile = bundle.registerCube(name = "tile-$row-$col", size = 1f, renderer = renderer)
        tile.bindNode(node)
        tile.applyFabricateMaterial(material)
    }
}

val torusMaterial = FabricateMaterial(Vector4f(0.28f, 0.86f, 0.96f, 1f), metallic = 1.0f, roughness = 0.07f)
val torusNode = bundle.sceneGraph.mesh(name = "torus", material = torusMaterial) {
    transform.set(Matrix4f().translate(0f, -0.16f, 0f).rotateX(0.24f).rotateY(-0.25f))
    renderable?.userData = "torus"
}
val torus = bundle.registerTestTorus(name = "torus", slices = 72, stacks = 72, renderer = renderer)
torus.bindNode(torusNode)
torus.applyFabricateMaterial(torusMaterial)
```

<!--
FIELD_TEST
id: docs.fabricate.shiny-torii-checkerboard
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, checkerboard, torus]
timeoutSec: 180
execution: launch
waitSec: 20.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-shiny-checkerboard-native.png
    lumaComparisons:
      - darker: [0.02, 0.72, 0.12, 0.10]
        lighter: [0.50, 0.30, 0.16, 0.16]
        marginGt: 8
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-shiny-checkerboard.png" alt="a floor of separate square tiles receding to a horizon, each tile catching its own small specular highlight, with black above. Three glossy torii stand on it and overlap left to right: a dull red one furthest back, a teal one in the middle, and an olive-yellow one nearest and largest. Each meets the tiles in a dark contact shadow" source-image="/tmp/docs-fabricate-shiny-checkerboard-native.png" wait="20.0" timeout="180" execution="launch" embed=true graphics-context=true name="fabricate-shiny-torii-checkerboard" hidden=true fabricate-scene="shiny-torii-checkerboard"}
```

## Two camera framings over one scene

The same checkerboard setup, geometry unchanged, seen from two cameras: a near framing and a far one, so the depth layering reads off one image.

Nothing changes between the two halves except `camera.at` and `camera.target`:

```diffstatic {data-lang=kotlin}
bundle.scene.camera.at.set(-1.55f, 0.72f, -1.75f)
bundle.scene.camera.target.set(-0.95f, -0.2f, 0.95f)

// capture the near framing

bundle.scene.camera.at.set(1.45f, 0.78f, -3.35f)
bundle.scene.camera.target.set(0.95f, -0.15f, -1.35f)

// capture the far framing
```

<!--
FIELD_TEST
id: docs.fabricate.camera-depth-study
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, camera, depth]
timeoutSec: 180
execution: launch
waitSec: 25.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-camera-depth-study-native.png
    regionsDifferent:
      - a: [0.20, 0.28, 0.24, 0.40]
        b: [0.70, 0.28, 0.24, 0.40]
        meanAbsDiffGt: 8
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-camera-depth-study.png" alt="two framings of one checkerboard-and-torii scene, side by side. In the near framing the floor fills the lower half, a brown torus stands behind a teal one, and the olive torus is so close to the camera that only a crescent of it fits against the edge of the panel. In the far framing the same three rings sit smaller and higher with more floor visible, the olive one in front, the teal behind it, and the brown showing through both openings" source-image="/tmp/docs-fabricate-camera-depth-study-native.png" wait="25.0" timeout="180" execution="launch" embed=true graphics-context=true name="fabricate-camera-depth-study" hidden=true fabricate-scene="camera-depth-study"}
```

## Shader-generated checkerboard

This variant keeps floor geometry to a single scaled cube and generates the checker tiles procedurally in the g-buffer fragment shader.
Use shader-generated tiles when you want lower mesh/buffer overhead; use mesh-split tiles when you need per-tile transforms or per-tile material control.
The checker pattern is evaluated in world space, so model scaling directly affects tile density.

Limitations:

- No per-tile transforms or per-tile material edits (all tiles share one mesh/material state)
- World-space scale dependency for checker density
- Shader-only pattern can alias at grazing angles compared with textured/filtered approaches

The mesh is one scaled cube. Fabricate owns the transform/material intent; the checker controls are extra shader parameters on the g-buffer mesh:

```diffstatic {data-lang=kotlin}
val material = FabricateMaterial(
    baseColor = Vector4f(0.58f, 0.58f, 0.62f, 1f),
    roughness = 0.9f,
)
val node = bundle.sceneGraph.mesh(name = "shader-floor", material = material) {
    transform.set(
        Matrix4f().translate(0f, -1.0f, 0f).scale(3.2f, 0.02f, 3.2f),
    )
    renderable?.userData = "shader-floor"
}
val floor = bundle.registerCube(name = "shader-floor", size = 1f, renderer = renderer)
floor.bindNode(node)
floor.applyFabricateMaterial(material)

floor.gBuffer.mesh.push["checkerScale"] = 3.0f
floor.gBuffer.mesh.push["checkerColor"] = Vector4f(0.20f, 0.20f, 0.22f, 1f)
floor.gBuffer.mesh.push["checkerMix"] = 1f

bundle.applyScenePlan()
```

<!--
FIELD_TEST
id: docs.fabricate.shader-generated-checkerboard
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, checkerboard, shader]
timeoutSec: 180
execution: launch
waitSec: 20.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-shader-checkerboard-native.png
    regionsDifferent:
      - a: [0.54, 0.60, 0.025, 0.025]
        b: [0.60, 0.60, 0.025, 0.025]
        # These regions cover neighboring tiles. Which one is brighter can
        # change with checker phase and lighting, so assert contrast without
        # assigning a fixed light/dark direction.
        meanAbsDiffGt: 8
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-shader-generated-checkerboard.png" alt="a brown torus and a larger teal one against black. The floor is a single scaled cube rather than a grid of tiles, and the checker is a fine procedural pattern on its surface: a narrow band of it shows through the teal ring and tapers away to a point beyond the ring, with the tiles far smaller and denser than the mesh-split floor renders them" source-image="/tmp/docs-fabricate-shader-checkerboard-native.png" wait="20.0" timeout="180" execution="launch" embed=true graphics-context=true name="fabricate-shader-generated-checkerboard" hidden=true fabricate-scene="shader-generated-checkerboard"}
```

## Blended transparency

Transparent meshes render after the deferred lighting pass. Fabricate copies the lit opaque scene into `transparentComposite`, then draws transparent pulling meshes with alpha blending while sampling opaque g-buffer depth to discard hidden fragments.

The scene graph supplies the ordering; the transparency pass supplies the blending:

```diffstatic {data-lang=kotlin}
val node = bundle.sceneGraph.mesh(
    name = "near-glass",
    material = FabricateMaterial(Vector4f(1.0f, 0.78f, 0.38f, 0.38f)).transparent(0.38f),
) {
        transform.set(Matrix4f().translate(0.42f, -0.28f, -0.38f).scale(0.66f))
        renderable?.userData = "near-glass"
    }

val glass = bundle.registerTransparentPullingMesh(
    name = "near-glass",
    maxVertices = 32 * 32 * 6,
    renderer = renderer,
)

StandardShapes.sphere(
        positions = glass.position,
        normals = glass.normal,
        radius = 1f,
        slices = 32,
        stacks = 32,
        config = StandardShapes.WriteConfig(append = false),
    )
    .also { glass.setVertexCount(it.writtenVertices) }

glass.bindModel { Matrix4f(node.worldMatrix) }
glass.applyFabricateMaterial(node.renderable!!.material)

bundle.sceneGraph.updateWorldTransforms()
bundle.sortTransparentMeshes()
bundle.present(renderer = renderer)
```

<!--
FIELD_TEST
id: docs.fabricate.blended-transparency
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, transparency]
timeoutSec: 180
execution: launch
waitSec: 25.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-blended-transparency-native.png
    regionsDifferent:
      - a: [0.26, 0.28, 0.22, 0.32]
        b: [0.58, 0.28, 0.22, 0.32]
        meanAbsDiffGt: 5
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-blended-transparency.png" alt="a tiled floor with an opaque brown torus on the left and a large translucent teal one on the right, the floor tiles clearly visible through the teal ring's lower band. Two translucent spheres sit between them, a blue-grey one behind and a warm tan one in front, overlapping: the tan reads through the blue-grey, and both read through the teal ring in front of them, so three layers of blending are legible at once" source-image="/tmp/docs-fabricate-blended-transparency-native.png" wait="25.0" timeout="180" execution="launch" embed=true graphics-context=true name="fabricate-blended-transparency" hidden=true fabricate-scene="blended-transparency"}
```

## Lights and skybox

The scene graph carries a Three.js-style light list: one shadow-casting directional key light, plus point and spot lights up to `bundle.maxLights`, which is 64, all evaluated in the deferred lighting pass. It can also draw the loaded environment map as the scene background instead of a flat colour.

Lights are pure scene state; an attached bundle uploads them to the lighting pass on the next frame after any change (`bundle.syncLights()` does it at once). The first shadow-casting directional light becomes the key light that drives the shadow map, or the first directional light of any kind if none of them cast shadows; every other light is shaded without shadows, and `syncLights()` takes only the first `maxLights` of them. `bundle.showEnvironmentBackground()` turns the equirect environment into the backdrop.

```diffstatic {data-lang=kotlin}
val bundle = StandardRenderer.build(
    renderer,
    StandardRenderer.Config(environmentTexture = environment, environmentStrength = 0.85f),
)

// Environment as backdrop (Three.js scene.background = envMap).
bundle.showEnvironmentBackground(true)

// One shadowed key light + coloured point lights that pool on the floor.
bundle.addLight(FabricateLight.directional(Vector3f(-0.4f, -1f, -0.3f), intensity = 1.7f, castShadow = true))
bundle.addLight(
    FabricateLight.point(
        Vector3f(-1.7f, 0.15f, -1.2f),
        color = Vector3f(1f, 0.22f, 0.25f),
        intensity = 10f,
        range = 5.5f,
    ),
)
bundle.addLight(
    FabricateLight.point(Vector3f(1.7f, 0.1f, -1.0f), color = Vector3f(0.25f, 0.5f, 1f), intensity = 10f, range = 5.5f),
)
bundle.addLight(FabricateLight.spot(Vector3f(0f, 2f, 0f), Vector3f(0f, -1f, 0f), intensity = 12f, range = 8f))
bundle.syncLights()
```

Point lights use inverse-square falloff clamped by `range`; spot lights add an inner/outer cone. Metals show these as sharp coloured highlights (they have no diffuse term); dielectrics such as the checkerboard floor catch the coloured pools.

<!--
FIELD_TEST
id: docs.fabricate.multi-light-skybox
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, lights, skybox]
timeoutSec: 240
execution: launch
waitSec: 30.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-multi-light-native.png
    regionsDifferent:
      - a: [0.14, 0.60, 0.20, 0.30]
        b: [0.66, 0.60, 0.20, 0.30]
        meanAbsDiffGt: 6
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-multi-light-skybox.png" alt="the Venice Sunset environment map drawn as the scene backdrop, not a flat colour: a blurred paved square with an ochre palazzo, a stone pine and an arcaded building under a pale evening sky. Three chrome torii stand on a checkerboard of translucent tiles laid over the paving. Their mirror surfaces carry the buildings and the sky, the middle ring takes the brightest highlight, and the tiles pick up pink and blue from the point and spot lights" source-image="/tmp/docs-fabricate-multi-light-native.png" wait="30.0" timeout="240" execution="launch" embed=true graphics-context=true name="fabricate-multi-light-skybox" hidden=true fabricate-scene="multi-light-skybox"}
```

## A sky that lights the scene

[`SkyEnvironment`](reference/graphics.md#skyenvironment-kt-skyenvironment) (in `afield.graphics.sky`) bakes [the atmospheric sky](afield_four_graphics.md#atmospheric-sky) into an equirect texture you pass as `environmentTexture`, and keeps the bundle's directional key light on the sun. The light's colour is the sunlight that gets through the atmosphere, so it is near white overhead, orange at the horizon and off once the sun sets. Moving the sun re-bakes the sky on a worker thread, and the reflections, the image-based light and the backdrop all follow it.

```diffstatic {data-lang=kotlin}
import afield.graphics.sky.SkyEnvironment

val sky = SkyEnvironment(renderer)
val bundle = StandardRenderer.build(
    renderer,
    StandardRenderer.Config(environmentTexture = sky.texture, environmentStrength = 1f),
)
bundle.showEnvironmentBackground(true)
sky.drive(bundle) // uses the first directional light, or adds a shadowed one
sky.setSun(elevation = 4.0, azimuth = 140.0) // degrees
```

Here is one scene with the sun at 45°, 4° and −3°:

```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-sky-environment-high.png" alt="a blue daytime sky over a grey floor of tiles; a chrome sphere reflects the blue sky and grey ground, a white sphere and a red torus are lit by near-white sunlight" source-image="/tmp/docs-fabricate-sky-environment-high.png" wait="30.0" timeout="240" execution="launch" embed=true graphics-context=true name="fabricate-sky-environment-high" hidden=true fabricate-scene="sky-environment-high"}
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-sky-environment-sunset.png" alt="the same scene at sunset: an orange glow on the horizon fading to dark blue above, the chrome spheres reflect the glow and the tiles catch warm light" source-image="/tmp/docs-fabricate-sky-environment-sunset.png" wait="30.0" timeout="240" execution="launch" embed=true graphics-context=true name="fabricate-sky-environment-sunset" hidden=true fabricate-scene="sky-environment-sunset"}
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-sky-environment-twilight.png" alt="the same scene after sunset: a dim red band along the horizon under a near-black sky, the objects are just visible against it" source-image="/tmp/docs-fabricate-sky-environment-twilight.png" wait="30.0" timeout="240" execution="launch" embed=true graphics-context=true name="fabricate-sky-environment-twilight" hidden=true fabricate-scene="sky-environment-twilight"}
```

The texture is 128 × 64 RGBA32F with a single mip level. The fabricate renderer reads rougher surfaces from lower mips, and this texture has none, so a rough surface still reflects the sky sharply. You can see it on the white sphere. The sun disc is not part of the bake, because the key light already supplies it. `sky.texels` holds the last bake, and each texel equals `Atmosphere.radiance` along `Atmosphere.equirectDirection(i, j, w, h)`; `AtmosphereTest` checks both.

??? aside "How the sky captures are made"
    The three figures come from `StandardRendererDocsHarness.renderSkyEnvironment*`. Each one calls [`setSun(..., wait = true)`](reference/graphics.md#skyenvironment-kt--skyenvironment--setsun) before it builds the scene, so the capture always shows the finished bake. The demo is `dev_docs/agents/transcripts/sky_environment.yaml`, which has a sun slider.

## Post stack

The post stack is Fabricate's small EffectComposer equivalent. It starts with the transparent composite and, by default, runs motion blur then FXAA:

```diffstatic {data-lang=kotlin}
println(bundle.postStack.names()) // [motion-blur, aa]
println(bundle.postStack.output()) // the texture bundle.present(...) will use
```

Append a fullscreen shader effect with `addShaderEffect`. The fragment shader receives the previous stack output as `sourceTex`; the new pass becomes the stack output.

```diffstatic {data-lang=kotlin}
bundle.addShaderEffect(
    "vignette-warmth",
    """
    #version 450
    layout(location = 0) in vec2 vUv;
    layout(set = 0, binding = 0) uniform sampler2D sourceTex;
    layout(location = 0) out vec4 outColor;

    void main() {
        vec4 c = texture(sourceTex, vUv);
        vec2 p = vUv * 2.0 - 1.0;
        float vignette = 1.0 - smoothstep(0.18, 1.05, dot(p, p));
        vec3 warm = c.rgb * vec3(1.18, 1.04, 0.84);
        vec3 lifted = pow(max(warm, vec3(0.0)), vec3(0.88));
        vec3 graded = mix(c.rgb, lifted, 0.72) * mix(0.38, 1.22, vignette);
        outColor = vec4(graded, c.a);
    }""".trimIndent(),
    renderer = renderer,
)

bundle.present(renderer = renderer)
```

<!--
FIELD_TEST
id: docs.fabricate.post-stack-vignette
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, post, effects]
timeoutSec: 180
execution: launch
waitSec: 25.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-post-stack-native.png
    lumaComparisons:
      - darker: [0.02, 0.02, 0.10, 0.10]
        lighter: [0.42, 0.28, 0.18, 0.18]
        marginGt: 6
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-post-stack-vignette.png" alt="a magenta torus and a teal one in front of it, with a floor of grey tiles. The vignette pass darkens the frame towards its corners and warms what it leaves, so the tiles nearest the middle stay bright and the rest of the image falls away to black." source-image="/tmp/docs-fabricate-post-stack-native.png" wait="25.0" timeout="180" execution="launch" embed=true graphics-context=true name="fabricate-post-stack-vignette" hidden=true fabricate-scene="post-stack-vignette"}
```

## Tone mapping and bloom

Deferred lighting runs in HDR, so raw output clips bright highlights to white. Tone mapping compresses HDR into a displayable range, and bloom bleeds the brightest regions into a soft glow.

`bundle.setToneMapping(...)` appends a tone-map pass that always runs last (options: `NONE`, `REINHARD`, `FILMIC`, `ACES`, `AGX`, plus an `exposure` multiplier). `bundle.addBloom(...)` inserts a bright-pass, separable blur, and additive composite ahead of the tone-map pass, so bloom accumulates on HDR values before they are compressed. Both modify the post stack, and a bundle already attached to a renderer picks the change up itself.

```diffstatic {data-lang=kotlin}
bundle.addBloom(threshold = 1.0f, intensity = 0.85f, radius = 3.2f)
bundle.setToneMapping(FabricateToneMap.ACES, exposure = 1.0f)
bundle.attachTo(renderer)
bundle.present(renderer = renderer)
```

The comparison below is the same strongly lit scene captured twice. On the left is the raw HDR output with no tone mapping: every floor tile clips to flat white, and the brightest parts of the rings go white too. On the right, with bloom and ACES, the tiles keep a little shading, each one carries a soft halo, and the rings hold more of their colour.

<!--
FIELD_TEST
id: docs.fabricate.tonemap-bloom
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, post, tonemap, bloom]
timeoutSec: 240
execution: launch
waitSec: 30.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-tonemap-bloom-native.png
    regionsDifferent:
      - a: [0.05, 0.20, 0.40, 0.55]
        b: [0.55, 0.20, 0.40, 0.55]
        meanAbsDiffGt: 5
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-tonemap-bloom.png" alt="the same pink and blue metal torii over a floor of white tiles, rendered twice side by side. Left, raw HDR: the tiles are flat white with hard edges and the rings are bright and pale. Right, bloom with ACES tone mapping: the tiles are slightly shaded and each has a soft glow around its edges, and the rings are a little deeper in colour on a darker background" source-image="/tmp/docs-fabricate-tonemap-bloom-native.png" wait="30.0" timeout="240" execution="launch" embed=true graphics-context=true name="fabricate-tonemap-bloom" hidden=true fabricate-scene="tonemap-bloom"}
```

## glTF loading and animation

The GLTF path uses the existing Assimp-backed loader, then imports mesh instances into the Fabricate scene graph. Opaque meshes go to the g-buffer/shadow pair. Alpha materials go to the blended transparency pass.

The example below loads the Khronos ToyCar sample: three mesh/material buckets, 77k vertices, 326k indices, and texture slots for base/diffuse, normal, emissive, packed occlusion/roughness/metalness, and clearcoat inputs. The `StandardRenderer` material bridge consumes base-color textures, UVs, glTF tangent frames, alpha/transmission classification, metalness, roughness, tangent-space normal maps, packed metal/roughness maps, occlusion, emissive maps, clearcoat factors/maps, shadows, AO, and equirectangular image-based lighting from float EXR environments with GGX-prefiltered radiance mips. The headlamp lens ridges depend on the normal map being sampled in the model's tangent basis. Texture transforms (`KHR_texture_transform`) are applied as one offset and scale per material: the cloth's base colour and normal map repeat three times while its occlusion map does not, as the file specifies. A rotated transform, or two different ones in one material, is logged and sampled with the first. It does not yet handle physical transmission/refraction, sheen, BRDF LUT integration, cubemap PMREM, or clearcoat roughness/normal texture variants. `registerGltf` logs which of a file's glTF extensions it did not evaluate; for ToyCar that is transmission and sheen.

??? aside "Comparing the ToyCar capture with three.js"
    The reference for this capture is Don McCurdy's glTF Viewer with the same ToyCar model and Venice Sunset environment, used for exposure, contrast, fabric detail, and material readability. Its baseline settings are:

    - Environment: Venice Sunset EXR
    - Environment processing: Three.js `PMREMGenerator.fromEquirectangular(...)`
    - Tone mapping: Linear
    - Exposure: `0`
    - Punctual lights: on
    - Ambient intensity: `0.3`
    - Direct intensity: `0.8 * PI`
    - Background: `#191919`

    ![ToyCar in Don McCurdy's glTF Viewer, close comparison framing](assets/fabricate-toy-car-donmccurdy-reference-close.png)

    The grime and surface variation are in the GLB's own texture maps; neither viewer adds procedural dirt. `StandardRendererDocsHarness` renders the ToyCar capture at the reference's 50-degree field of view, from the same flatter near-roofline vantage, so the two framings match.

    ![ToyCar comparison between the throwaway Three.js probe and Field StandardRenderer](assets/fabricate-toy-car-three-throwaway-comparison.png)

Loading it into a bundle:

```diffstatic {data-lang=kotlin}
/*
A repository-relative path, because this page's asset ships with the docs and the capture runs
from the repository root. In a document of your own, name the asset and let Field resolve it:
    val toyCarPath = "ToyCar.glb".absolutePath
which looks inside the document folder first and the workspace project second. See
"Where Field looks for a file" under Working in a Document.
*/
val toyCarPath = File("public/docs/assets/fabricate_demo/ToyCar.glb").absolutePath
val loaded = bundle.registerGltf(
    path = toyCarPath,
    namePrefix = "robot",
    renderer = renderer,
)

// The imported nodes carry bind-pose transforms and any sampled TRS animation.
bundle.sceneGraph.updateWorldTransforms(time = 0f)

// Advance sampled node animation and keep transparent draw order current.
loaded.animate(time = 1.25f)
bundle.sortTransparentMeshes()

println("opaque meshes: ${loaded.opaqueMeshes.size}")
println("transparent meshes: ${loaded.transparentMeshes.size}")
```

<!--
FIELD_TEST
id: docs.fabricate.toy-car-gltf
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, gltf, pbr]
timeoutSec: 240
execution: launch
waitSec: 30.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-toy-car-native.png
    lumaComparisons:
      - darker: [0.03, 0.03, 0.12, 0.12]
        lighter: [0.36, 0.34, 0.28, 0.24]
        marginGt: 6
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-toy-car-gltf.png" alt="the Khronos ToyCar sample, a dark green 1950s two-door coupe seen from the front three-quarter against black. An orange flame decal runs back from the headlights and a black-and-white chequer stripe follows it along the hood. The bumper, grille surround and side spears are chrome, the tyres are whitewall over mirrored hubcaps, and the tinted glass shows a red interior. It stands on a crumpled dark red cloth" source-image="/tmp/docs-fabricate-toy-car-native.png" wait="30.0" timeout="240" execution="launch" embed=true graphics-context=true name="fabricate-toy-car-gltf" hidden=true fabricate-scene="toy-car-gltf"}
// Scene + camera live in StandardRendererDocsHarness.renderToyCarGltf.
// Camera lowered to a flatter, near-roofline vantage to match the three.js reference.
```

You can override material classification on import:

```diffstatic {data-lang=kotlin}
val model = GltfSupport.loadGltfBasic(toyCarPath)
bundle.sceneGraph.importGltf(model, namePrefix = "ghost") { mesh ->
    FabricateMaterial.fromGltf(mesh.material).transparent(0.42f)
}
```

For tooling that wants only the pure scene representation, `FabricateGltfBridge.fromModel(model)` returns a `FabricateScene` without registering renderer meshes. Use `bundle.registerGltf(...)` when you want GPU draw resources and `FabricateGltfBridge` when you want to inspect or plan imported nodes first.

The environment asset is already local. Load the EXR directly when the environment should participate in roughness-aware IBL. Ask the texture loader for prefiltered radiance mips so glossy materials can sample lower LODs as roughness rises. The PNG companion is a debug/preview fallback.

```diffstatic {data-lang=kotlin}
// Again a docs-repository path. In a document of your own, drop the EXR into the document folder
// and ask for it by name: "venice_sunset_1k.exr".absolutePath.
val veniceExr = File("public/docs/assets/fabricate_demo/venice_sunset_1k.exr").absolutePath

val environment =
    LoadedTexture.fromExrFile(
            veniceExr,
            renderer,
            requestedMipLevels = 0,
            prefilterEnvironment = true,
        )
        .also {
            it.setDefaultSampler()
            it.transferNow()
        }

val bundle = StandardRenderer.build(
    renderer,
    StandardRenderer.Config(
        environmentTexture = environment,
        environmentStrength = 1.35f,
        environmentRotation = 0.42f,
        // Linear renderer input for a #191919-style sRGB background.
        backgroundColor = Vector3f(0.0093f, 0.0093f, 0.0093f),
    ),
)
```

## Metalness

The two torii use the same base color and roughness. The left one is dielectric; the right one is metallic. Keeping the geometry fixed makes the material response visible.

`baseColor` and `roughness` stay fixed; only `metallic` changes:

```diffstatic {data-lang=kotlin}
left.gBuffer.mesh.push["baseColor"] = Vector4f(0.78f, 0.80f, 0.84f, 1f)
left.gBuffer.mesh.push["metallic"] = 0.0f
left.gBuffer.mesh.push["roughness"] = 0.16f

right.gBuffer.mesh.push["baseColor"] = Vector4f(0.78f, 0.80f, 0.84f, 1f)
right.gBuffer.mesh.push["metallic"] = 1.0f
right.gBuffer.mesh.push["roughness"] = 0.16f
```

<!--
FIELD_TEST
id: docs.fabricate.metalness
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, metalness]
timeoutSec: 120
execution: launch
waitSec: 15.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-metalness-native.png
    regionsDifferent:
      - a: [0.16, 0.22, 0.24, 0.46]
        b: [0.60, 0.22, 0.24, 0.46]
        meanAbsDiffGt: 10
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-metalness.png" alt="two torii of the same pale blue-grey base colour and the same roughness, side by side against black. The dielectric one takes a broad soft highlight across its upper right and a wide bright crescent along the inside of its lower left. The metallic one, under the same light, keeps only two small hard glints, at the top and inside the lower edge, and the rest of the ring stays dark" source-image="/tmp/docs-fabricate-metalness-native.png" wait="15.0" timeout="120" execution="launch" embed=true graphics-context=true name="fabricate-metalness" hidden=true fabricate-scene="metalness"}
```

## Shadows

The left side disables shadowing. The right side uses the default shadowed scene. Look for the contact shadow under the object, not for a dramatic lighting change.

The comparison is a single scene captured twice:

```diffstatic {data-lang=kotlin}
bundle.scene.aoStrength = 0f
bundle.scene.ambientColor.set(0.015f, 0.015f, 0.018f)
bundle.scene.lightIntensity = 1.35f

bundle.scene.shadowStrength = 0f

// capture the unshadowed scene

bundle.scene.shadowStrength = 1f

// capture the shadowed scene
```

<!--
FIELD_TEST
id: docs.fabricate.shadows
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, shadows]
timeoutSec: 180
execution: launch
waitSec: 30.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-shadow-native.png
    lumaComparisons:
      - darker: [0.74, 0.48, 0.12, 0.12]
        lighter: [0.75, 0.63, 0.12, 0.10]
        marginGt: 18
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-shadows.png" alt="one dark olive torus standing on a large pale grey sphere used as the ground, rendered twice side by side. Unshadowed, the ring meets the ground with nothing beneath it and the two shapes read as separate. Shadowed, a soft dark ellipse lies on the ground offset from where the ring touches down, and that contact is the whole of the difference: the lighting on the ring itself is unchanged" source-image="/tmp/docs-fabricate-shadow-native.png" wait="30.0" timeout="180" execution="launch" embed=true graphics-context=true name="fabricate-shadows" hidden=true fabricate-scene="shadows"}
```

## Virtual shadow maps

Put the camera near the point where a shadow meets an object and you can see it turn into stair
steps. A fixed shadow map spreads its 1024 × 1024 texels evenly over the light's whole box, from
the floor just in front of the camera to its far edge. A virtual shadow map treats the light's view
as a stack of much larger maps, cut into 128-texel pages. The finest is 65536 × 65536. It renders
only the pages that visible pixels need, at the resolution they need.

Turn it on when you build the renderer:

```diffstatic {data-lang=kotlin}
val bundle = StandardRenderer.build(renderer, StandardRenderer.Config(virtualShadows = true))

// after a few frames
println(bundle.virtualShadows!!.describe())

// tint every pixel by where its shadow came from
bundle.virtualShadows!!.debugView = 1
```

The map has five levels. The coarsest covers the light's whole box in 32 × 32 pages (4096 texels across), and each finer level doubles the resolution. A level only reaches a window of 32 × 32 pages centred on the camera, so the finest level covers a small square around the viewer, the next one twice as wide, and so on out to the whole box. Because a pixel's footprint grows with its distance from the camera, the level a pixel wants and the window that holds it grow together.

Each frame:

1. While the lighting pass shades a pixel, it works out how many texels of the finest level one screen pixel covers and picks a level from that: one texel per pixel is level 0, two is level 1, and so on. It writes a mark for the page it is about to read, at the finest level whose window holds it.
2. On the CPU, just before that frame slot records again, its marks are read back and cleared. Each newly marked page gets a free physical page in a 4096 × 4096 pool texture (32 × 32 pages). When the pool is full, the page that has gone unmarked longest is given up.
3. The shadow pass clears the newly allocated tiles and draws every shadow caster once per new page, instanced, each copy squeezed into its page's tile of the pool.
4. The lighting pass reads depth through the page table. Where a fine page is not ready yet, or lies outside its level's window, it falls back to the next coarser level.

Pages in the pool are kept from frame to frame. Once the camera settles in a static scene, a
frame renders no shadow pages at all. A page the camera's window moves off stays in the pool,
and is used again if the camera comes back before the pool needs the room. The whole cache is
cleared when the light's direction or box changes.

You can move a shadow caster about without explicitly marking its pages for redraw. Each frame the
map compares every caster's model matrix and position buffer with the previous frame's. For one
that moved, changed, appeared or disappeared, it redraws only the pages under its old and new
bounds. `describe()` counts those as `redrawn`. Geometry written by the GPU, such as a compute
shader filling a position buffer, needs an explicit redraw. Call
`bundle.virtualShadows!!.invalidateWorldBox(min, max)` for the region it changed, or `invalidate()`
to redraw everything. Set `caching = false` to re-render every needed page every frame.

Below, left to right: the fixed 1024² map, the virtual shadow map, and the virtual map's debug view. In the debug view green is the finest level, then blue, orange, magenta and cyan, and the brightness changes from one physical page to the next, so you can see the page grid and the levels getting coarser with distance.

<!--
FIELD_TEST
id: docs.fabricate.virtual-shadows
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, shadows]
timeoutSec: 240
execution: launch
waitSec: 45.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-vsm-native.png
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-virtual-shadows.png" alt="three close-ups of the foot of a dark ring standing on a pale floor, side by side. In the fixed shadow map the edge of the ring's shadow on the floor is a ragged staircase. In the virtual shadow map the same edge is a clean smooth curve. In the debug view the floor is cut into bands of colour, green nearest the camera, then blue, orange, magenta and cyan toward the horizon, each band a patchwork of slightly different shades, one per 128-texel page, the patches growing with distance" source-image="/tmp/docs-fabricate-vsm-native.png" wait="45.0" timeout="240" execution="launch" embed=true graphics-context=true name="fabricate-virtual-shadows" hidden=true fabricate-scene="virtual-shadows"}
```

Below, from standing height. On the left, the debug view shows the clipmap windows: each colour is one level, and each level's square is twice as wide as the one inside it. The squares are centred under the camera, which is off the bottom of the picture, so only the far corners of the coarser ones show: orange inside magenta, inside cyan, the coarsest, which covers the whole floor. On the right the torus has been slid sideways after the cache settled. Its shadow went with it, nothing was left behind on the floor, and only the pages under its old and new positions were drawn again, about half of the pages in the pool for a caster this size.

<!--
FIELD_TEST
id: docs.fabricate.virtual-shadow-levels
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, shadows]
timeoutSec: 240
execution: launch
waitSec: 45.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-vsm-levels-native.png
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-virtual-shadow-levels.png" alt="two views of a bronze ring standing on a pale disk, seen from above and in front. Left, the debug view: the floor is cut into small square patches, cyan across the far side of the disk, a broad magenta band through the middle under the ring, and an orange square corner at the bottom edge, the bands meeting at right angles. Right, the shaded scene with the ring moved to the right of where it stood, casting one clean dark shadow behind it and no trace of a shadow where it was" source-image="/tmp/docs-fabricate-vsm-levels-native.png" wait="45.0" timeout="240" execution="launch" embed=true graphics-context=true name="fabricate-virtual-shadow-levels" hidden=true fabricate-scene="virtual-shadow-levels"}
```

The marking, allocation and page rendering are those described in [Virtual Shadow Maps](https://graphics-programming.org/blog/virtual-shadow-maps), Timberdoodle's GPU Zen 3 chapter. That design moves its clipmaps' light space with the camera and allocates pages on the GPU. Here the windows move inside the light's fixed box, and allocation runs on the CPU from marks read back a few frames late. The class is [`FabricateVirtualShadowMap`](reference/renderers.md).

## Crosslight Hull shadows

A fixed shadow map spreads its texels over a box around the whole scene, so on a large scene each
texel is big. Cascaded shadow maps fix that with several boxes of growing size along the view, and
leave a seam wherever one box hands over to the next. The Crosslight Hull wraps the camera's view in
a single five-sided hull and renders the sun's depth onto the faces of that hull, so the map follows
the camera and nothing hands over.

Turn it on when you build the renderer:

```diffstatic {data-lang=kotlin}
val bundle = StandardRenderer.build(renderer, StandardRenderer.Config(crosslightShadows = true))

bundle.scene.lightDirection.set(Vector3f(-0.55f, -0.2f, -0.8f).normalize())
bundle.scene.crosslightKnee = 12f // metres the hull's apex sits behind the eye
bundle.scene.crosslightDistance = 30f // how far along the view it reaches

// switch to the plain shadow map, same atlas
bundle.scene.crosslight = false

// tint by face, or show the atlas in the corner
bundle.crosslightShadows!!.debugView = 2
println(bundle.crosslightShadows!!.describe())
```

The hull is a pyramid. Its base is the camera's far rectangle and its apex sits `crosslightKnee`
behind the eye. With a knee of 0 it is the view frustum itself; as the knee grows its sides turn
towards parallel, like an orthographic box. At any depth along the view the hull is at least as wide
as the frustum, so it always holds everything the camera sees. Each frame:

1. Of the hull's five faces (four sides and the far end), keep the ones the sunlight leaves the
   hull through: those whose outward normal points along the light. There are usually two or three.
2. Render the scene's depth onto each of those faces, projected along the light onto the face's
   plane. A caster and every point it shades lie on one ray of sunlight, so they land on the same
   spot of the same face, wherever the caster is.
3. Pack the faces side by side into one 2048 × 1024 atlas, widths in proportion to each face's shape.
4. While lighting a pixel, follow the sunlight from it to the first face it leaves through, and
   look its shadow up in that face's tile. Points beyond the hull are lit.

Neighbouring faces meet along an edge of the hull, and both projections agree on it, so there is no
seam to blend. Below, the debug view (`debugView = 1`) over a field of pillars as the sun swings
around: each colour is a face, red the top, blue the left, yellow the bottom, green the right and
violet the far end.

<!--
FIELD_TEST
id: docs.fabricate.crosslight-faces
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, shadows]
timeoutSec: 300
execution: launch
waitSec: 60.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-crosslight-faces-native.png
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-crosslight-faces.png" alt="three views over a large pale floor set with grey pillars and bronze rings, with the floor and pillars tinted in two or three flat colours, each colour the hull face that pixel's shadow was looked up through. The colours divide the ground along straight lines that run away from the camera, and the regions move and change as the sun moves from frame to frame" source-image="/tmp/docs-fabricate-crosslight-faces-native.png" wait="60.0" timeout="300" execution="launch" embed=true graphics-context=true name="fabricate-crosslight-faces" hidden=true fabricate-scene="crosslight-faces"}
```

The same field with the atlas in the corner (`debugView = 2`): each lit face's tile is edged in that
face's colour, and the pillars' shadows are drawn bright on dark, nearest the sun brightest.

<!--
FIELD_TEST
id: docs.fabricate.crosslight-atlas
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, shadows]
timeoutSec: 300
execution: launch
waitSec: 60.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-crosslight-atlas-native.png
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-crosslight-atlas.png" alt="the field of pillars lit by the sun, with the packed shadow atlas inset at the bottom right: two or three coloured rectangles side by side, each holding the stretched silhouettes of the pillars and rings seen along the sunlight" source-image="/tmp/docs-fabricate-crosslight-atlas-native.png" wait="60.0" timeout="300" execution="launch" embed=true graphics-context=true name="fabricate-crosslight-atlas" hidden=true fabricate-scene="crosslight-atlas"}
```

The side faces are not rendered evenly. Along each one the hull's distance from its apex runs
from near the camera to the far end, and `crosslightWarp` (on by default) spreads the face's texels
by that distance the way a perspective camera does, `crosslightKnee` setting how hard. The warp only
spreads the stretch of the face that some visible point's sunlight actually reaches, so a face that
light reaches only near its far end is left even. Because a caster and the points it shades meet a
face at one spot, any remapping of that face keeps them on the same texel.

Below, from a level camera with the sun high behind it, over the same 2048 × 1024 texels: the plain
shadow map spread over the whole 60 m floor, the hull with even faces, and the hull warped. Three
metres in front of the camera one texel covers 8 cm of ground with even faces and 2 cm warped,
against the plain map's 3 by 6 cm. Further out, the warped face's extra texels come from the far
end, where a texel grows from 8 to 13 cm.

<!--
FIELD_TEST
id: docs.fabricate.crosslight-comparison
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, shadows]
timeoutSec: 300
execution: launch
waitSec: 60.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-crosslight-comparison-native.png
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-crosslight-comparison.png" alt="three views from just above the floor across the field of pillars, the sun high behind the camera. The two nearest pillar shadows on the floor in the foreground are blurred in the plain shadow map, visibly stepped along their edges with the even-faced hull, and clean-edged with the warped hull" source-image="/tmp/docs-fabricate-crosslight-comparison-native.png" wait="60.0" timeout="300" execution="launch" embed=true graphics-context=true name="fabricate-crosslight-comparison" hidden=true fabricate-scene="crosslight-comparison"}
```

And the reason to want it: the sun low over the field, every pillar and ring throwing a shadow
tens of metres long, all from one map. Light this low grazes the floor, so this shot raises
`crosslightBias` to 0.1 m; at the default 0.02 m the floor shadows itself in bands.

<!--
FIELD_TEST
id: docs.fabricate.crosslight-sunset
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, shadows]
timeoutSec: 300
execution: launch
waitSec: 60.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-crosslight-sunset-native.png
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-crosslight-sunset.png" alt="the field of pillars at sunset from a low camera inside it: a pale orange sky, the pillars' sunlit sides glowing orange, bronze rings standing on the floor, and their shadows stretched into long dark loops and bars that stream sideways across the floor" source-image="/tmp/docs-fabricate-crosslight-sunset-native.png" wait="60.0" timeout="300" execution="launch" embed=true graphics-context=true name="fabricate-crosslight-sunset" hidden=true fabricate-scene="crosslight-sunset"}
```

The method is FirstFinal Studio's
[Crosslight Hull](https://firstfinal.studio/media/demos/crosslight-hull/index.html) explainer. That
design warps the whole hull into a cube where the sun becomes a point light, so even receivers that
share a ray of sunlight get their own texels. Here the projection runs along the light in world
space and only the side faces are remapped, so the gain is confined to ground that a side face
carries. With the sun ahead of the camera, light near the camera often leaves through the far end
and gets no help. No code or figures were taken from the explainer. The classes are
[`FabricateCrosslightShadows`](reference/renderers.md) and `CrosslightHull`, whose geometry has a
CPU test (`CrosslightHullTest`).

## Ambient occlusion

The left side disables ambient occlusion; the right side turns it on. Both show the same cluster of matte spheres resting together on the floor. AO only modulates the ambient term here (direct light is never occluded), so its effect is clearest in the contact valleys between touching spheres, where the surfaces are starved of direct light and lit mostly by ambient. Turning AO on darkens those valleys from a soft grey to a firm crease.

AO is also just a scene parameter in this harness:

```diffstatic {data-lang=kotlin}
val originalAoStrength = bundle.scene.aoStrength

bundle.scene.aoStrength = 0f

// capture the AO-off scene

bundle.scene.aoStrength = originalAoStrength

// capture the AO-on scene
```

<!--
FIELD_TEST
id: docs.fabricate.ambient-occlusion
runner: backdoor-box
graphicsContext: true
tags: [docs, fabricate, renderer, graphics, ao]
timeoutSec: 180
execution: launch
waitSec: 30.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-fabricate-ao-native.png
    lumaComparisons:
      # Same contact valley between two front spheres, sampled in each half: the
      # right/AO-on copy (x=0.70) sits ~12 luma below the left/AO-off copy (x=0.20).
      - darker: [0.70, 0.62, 0.03, 0.05]
        lighter: [0.20, 0.62, 0.03, 0.05]
        marginGt: 7
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/fabricate-ao.png" alt="six matte grey spheres resting together in two rows on a large pale dome, rendered twice side by side. Without ambient occlusion the spheres cast soft drop shadows onto the dome but the seams where they touch each other stay the same grey as the rest of them. With it, those contact valleys darken to firm creases while the lit tops of the spheres are unchanged" source-image="/tmp/docs-fabricate-ao-native.png" wait="30.0" timeout="180" execution="launch" embed=true graphics-context=true name="fabricate-ao" hidden=true fabricate-scene="ambient-occlusion"}
```

## API reference

Implementation and parameter details for the helpers used above:

- [`StandardRenderer.Config`](reference/renderers.md#standardrenderer-kt--standardrenderer--config)
- [`SkyEnvironment.drive`](reference/graphics.md#skyenvironment-kt--skyenvironment--drive)

- Planning the render passes:
  [`FabricateScenePlanner`](reference/renderers.md#fabricaterenderplan-kt-fabricatesceneplanner) —
  [`plan`](reference/renderers.md#fabricaterenderplan-kt--fabricatesceneplanner--plan).
