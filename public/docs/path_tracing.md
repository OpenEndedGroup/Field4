# Progressive path tracing

Field's progressive path tracer lets you light a scene with materials, reflections and environment
maps, then watch the image settle as samples accumulate. The examples below build scenes you can
change and render yourself.

[`PathTracingRenderer`](reference/renderers.md#pathtracingrenderer-kt-pathtracingrenderer) runs on
Vulkan compute devices, including MoltenVK on macOS. When Field has enabled `VK_KHR_ray_query`,
`AUTO` selects hardware triangle traversal. Both backends share lighting, material evaluation and
accumulation code. The [Renderers](reference/renderers.md) reference covers the types used here.

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/materials.png" capture="native-window" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="materials study converged" embed=true hidden=true timeout="150" name="path-tracing-materials" alt="Plastic, polished gold and rough metal spheres lit by a Venice sunset environment, rendered by Field’s progressive path tracer" macro-file="../../dev_docs/agents/transcripts/path_tracing_materials.yaml" capture-box="path_trace_materials"}
// Built and launched from dev_docs/agents/transcripts/path_tracing_materials.yaml.
```

Environment: Venice Sunset by Greg Zaal / Poly Haven (CC0), from the existing
[Fabricate demo assets](assets/fabricate_demo/ATTRIBUTION.md).

## Start with the material study

Create a child box beneath an existing renderer box, then run the code below.
It traces three spheres over a floor using the bundled Venice sunset OpenEXR
map. Rerunning the box automatically replaces its previous tracer; no cleanup
coroutine is needed. The environment path is relative to the Field checkout.
See the [graphics guide](afield_four_graphics.md) for setting up renderer boxes.
The two opaque material studies opt into `indirectClamp = 10f`; the glass study leaves
clamping disabled so its transmitted lighting and caustics are preserved.

```diffstatic {data-lang=kotlin}
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera

val scene = PathTraceScene()

// Colours are linear RGB; the sphere materials end with roughness.
val floor = scene.material(PathTraceMaterial.diffuse(0.48f, 0.48f, 0.48f))
val red = scene.material(PathTraceMaterial.plastic(0.65f, 0.055f, 0.025f, 0.22f))
val gold = scene.material(PathTraceMaterial.metal(0.95f, 0.7f, 0.3f, 0.12f))
val rough = scene.material(PathTraceMaterial.metal(0.55f, 0.65f, 0.8f, 0.55f))

// A floor and three independently editable spheres.
scene.quad(Vector3f(-15f, 0f, -15f), Vector3f(-15f, 0f, 15f), Vector3f(15f, 0f, 15f), Vector3f(15f, 0f, -15f), floor)
scene.sphere(Vector3f(-1.7f, 0.8f, 0f), 0.8f, red, 48, 24)
scene.sphere(Vector3f(0f, 0.8f, 0f), 0.8f, gold, 48, 24)
scene.sphere(Vector3f(1.7f, 0.8f, 0f), 0.8f, rough, 48, 24)
val camera = Camera(renderer).also {
    it.at.set(3.5f, 2.4f, 7.5f)
    it.target.set(0f, 0.65f, 0f)
    it.p.fov = 0.62
}

val environment = PathTraceEnvironment.fromFile("public/docs/assets/fabricate_demo/venice_sunset_1k.exr")
var tracer = PathTracingRenderer(
    renderer,
    scene,
    environment,
    width = 640,
    height = 360,
    camera = camera,
).install()
tracer.samplesPerFrame = 1
tracer.maxBounces = 5
tracer.indirectClamp = 10f // optional: reduces indirect fireflies, with some bias
tracer.blitToScreen() // separate pass sampling tracer.output
```

The checkout also includes a complete renderer-and-scene example in
`dev_docs/agents/transcripts/path_tracing_materials.yaml`, which can be run as an
OperationTranscript.

Reuse the scene and camera above, choosing the traversal backend explicitly:

```diffstatic {data-lang=kotlin}
tracer = PathTracingRenderer(
    renderer,
    scene,
    environment,
    width = 1280,
    height = 720,
    camera = camera,
    requestedBackend = PathTracingRenderer.Backend.RAY_QUERY,
).install()
tracer.blitToScreen()
println(tracer.backend)
```

`RAY_QUERY` fails with a capability error when unavailable; `AUTO` falls back to `COMPUTE_BVH`.
Re-running the installer replaces the named tracer and retires its previous GPU resources.


## Supply your own scene

Build geometry in world coordinates. Colours are linear RGB. For opaque materials,
metallic controls the dielectric/metal mixture, and roughness controls isotropic GGX.
Opaque roughness zero uses a small finite roughness floor. Glass has a true specular
reflection/refraction mode at zero roughness.

```diffstatic {data-lang=kotlin}
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera

val scene = PathTraceScene()
val paint = scene.material(PathTraceMaterial.plastic(0.7f, 0.08f, 0.02f))
val gold = scene.material(PathTraceMaterial.metal(0.95f, 0.7f, 0.3f, 0.15f))
scene.sphere(Vector3f(-1f, 1f, 0f), 1f, paint)
scene.sphere(Vector3f(1f, 1f, 0f), 1f, gold)

/*
scene.mesh(positions, triangleIndices, paint, optionalVertexNormals)
scene.triangle(a, b, c, paint)
scene.quad(a, b, c, d, paint)
*/

val env = PathTraceEnvironment.fromFile("/absolute/path/studio.exr")
val camera = Camera(renderer).also {
    it.at.set(0f, 2f, 7f)
    it.target.set(0f, 1f, 0f)
}
val tracer = PathTracingRenderer(
    renderer,
    scene,
    env,
    width = 1280,
    height = 720,
    camera = camera,
).install()
```

`PathTraceEnvironment` accepts OpenEXR, Radiance HDR, STB-supported ordinary image
files, or a linear RGBA `FloatArray`. LDR files are converted to linear floats by
STB. Maps are equirectangular: north at the top; longitude is `atan2(z, x)`.
`environmentRotation` rotates the map around Y in radians, and
`environmentIntensity` scales its radiance. Construction copies scene and map data.
Recreate the tracer after geometry, CPU material or map changes. Shader material
functions can instead be edited and reloaded in place, as below.

## Camera, jitter and depth of field

The tracer uses an ordinary Field `Camera`: `at`, `target`, `up` and `p.fov` control
the view. You can share it with rasterized geometry, animate it, or attach the usual
keyboard controls. The tracer uses perspective projection and its own output aspect
ratio; `SuperProjection` orthographic blending and principal-point offsets are not used.

```diffstatic {data-lang=kotlin}
val camera = tracer.camera
camera.at.set(0f, 2.6f, 8f)
camera.target.set(0f, 0.65f, 0f)
camera.p.fov = 0.62 // vertical field of view, in radians
var cameraKeys by keyCamera(renderer = renderer, camera = camera)

tracer.pixelJitter = 1f
tracer.apertureRadius = 0.25f
tracer.focusDistance = null // follow the target
```

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/camera.png" capture="native-window" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="camera study converged" embed=true hidden=true timeout="180" name="path-tracing-camera" alt="A sharp gold sphere at the focus plane between a blurred near red sphere and distant blue sphere, over a checkerboard" macro-file="../../dev_docs/agents/transcripts/path_tracing_camera.yaml" capture-box="path_trace_camera"}
// Camera, antialiasing and depth of field in a live Field scene.
```

<div data-code-lang="kotlin" markdown>

| Control | Default | Meaning |
| --- | --- | --- |
| `pixelJitter` | `1f` | Samples the full pixel footprint for antialiasing. `0f` samples its centre; values between zero and one narrow the footprint. |
| `apertureRadius` | `0f` | Circular lens radius in world units. Zero disables depth of field; larger values increase defocus blur. |
| `focusDistance` | `null` | Tracks the camera target. Set a positive distance in world units to hold focus independently of the target. |

</div>

```diffstatic {data-lang=kotlin}
tracer.focusDistance = 5f // focus plane five world units along camera.forward
tracer.apertureRadius = 0.08f // a smaller opening gives subtler blur

// tracer.apertureRadius = 0f // pinhole view again
```

Focus is a plane perpendicular to the viewing direction, so off-axis objects at the
same depth remain sharp. This uses a [thin-lens camera model](https://www.pbr-book.org/4ed/Cameras_and_Film/Projective_Camera_Models):
each path starts at a sampled point on the circular lens and aims at that plane.
Aperture changes blur without changing exposure. Lens samples use their own two
Sobol dimensions, independently of pixel and lighting samples; depth of field still
converges when `pixelJitter` is zero.

By default, pose, FOV, jitter, aperture and focus changes reset accumulation before
the next sample. Enable [temporal reuse](#keeping-convergence-during-camera-motion)
to retain compatible surface history on camera movement. With automatic focus,
moving only the target nearer or farther still resets accumulation, even if the
viewing direction is unchanged. If sampling is paused, the new view
appears when you resume. Scaling a scene calls for scaling its aperture and explicit
focus distance too. This models a circular aperture; it does not simulate shutter
motion blur, diffraction or a multi-element photographic lens.

You can also make defocused images in a raster renderer. [Aperture playground](aperture_playground.md)
spreads light over aperture-shaped footprints in a chain of render passes you can edit.

## Loading glTF and GLB models

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/gltf.png" capture="native-window" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="glTF study converged" embed=true hidden=true timeout="240" name="path-tracing-gltf" alt="Textured Toy Car imported from GLB and path traced on a grey floor with hidden sunset environment lighting" macro-file="../../dev_docs/agents/transcripts/path_tracing_gltf.yaml" capture-box="path_trace_gltf"}
// Imported and rendered by dev_docs/agents/transcripts/path_tracing_gltf.yaml.
```

Load a static glTF 2.0 scene before creating the tracer:

```diffstatic {data-lang=kotlin}
import afield.graphics.scene.fabricated.*

val scene = PathTraceScene.fromGltf("/absolute/path/model.glb")
val tracer = pathTracingHere(scene, env, camera = camera)
tracer.indirectClamp = 10f
tracer.blitToScreen()
```

Both `.gltf` with external buffers/images and `.glb` with embedded images work.
The import copies the default scene's node hierarchy into world-space triangles,
including repeated mesh instances, mirrored transforms and inverse-transpose
normals. It needs no live renderer. Geometry is a static snapshot; recreate the
tracer after importing another model or changing its geometry.

To add a model alongside other geometry, use `scene.importGltf`. Its result
provides world-space bounds, a name-to-material-ID map and import warnings:

```diffstatic {data-lang=kotlin}
val scene = PathTraceScene()
val model = scene.importGltf(
    "/absolute/path/model.gltf",
    transform = Matrix4f().translate(0f, 1f, 0f).scale(2f),
)
val center = Vector3f(model.boundsMin).add(model.boundsMax).mul(0.5f)
val radius = model.boundsMin.distance(model.boundsMax) * 0.5f
camera.target.set(center)
camera.at.set(center).add(radius * 2.3f, radius * 1.4f, radius * 2.7f)
```

Model units are preserved. Choose a scale and `rayEpsilon` appropriate to the
model: the default epsilon is 0.0001 world units. The bundled Toy Car example
scales the small source model by 20 and fits the camera to its imported bounds.

| Imported feature | Path-tracer behavior |
| --- | --- |
| Base colour, metallic and roughness | Factors multiply their textures; metallic uses blue and roughness uses green. |
| Base-colour and emissive images | sRGB RGB is decoded to linear light; alpha remains linear. |
| Vertex colours | Multiply base colour and coverage. |
| Normal maps | Tangent frames are reconstructed from each triangle's transformed UVs; normal scale is applied. |
| Texture coordinates and samplers | Per-texture UV channels, baked `KHR_texture_transform`, repeat/clamp/mirrored repeat, nearest or bilinear magnification. |
| `OPAQUE`, `MASK`, `BLEND` | Opaque coverage, cutoff-tested holes, or stochastic alpha coverage, including shadow rays. Alpha blend does not refract light. |
| Emission | Emissive factors, textures and `KHR_materials_emissive_strength`. |
| Transmission, IOR and volume | Mapped approximately to the tracer's glass models; see the limits below. |

You can amend materials during import, and then edit them through the same
`shadeMaterial` hook as a hand-built scene:

```diffstatic {data-lang=kotlin}
val model = scene.importGltf(
    "/absolute/path/model.glb",
    material = { name, imported ->
        if (name == "Glass")
            imported.copy(
                transmission = true,
                metallic = 0f,
                thinWalled = false,
                roughness = 0.08f,
                ior = 1.5f,
            )
        else imported
    },
)

// model.materialIds["Glass"] selects that material in surface.materialId.
```

Textures and vertex colour are applied before `shadeMaterial`; `surface.uv`
contains the base-colour texture's UV, and `surface.color` contains interpolated
vertex colour. Material reload and named replacement work as for other scenes.

This first importer supports static meshes. Skins and morph targets are rejected;
node animations are reported and the default pose is imported. Clearcoat, sheen,
specular extensions, texture compression and unlit shading are not evaluated.
Unsupported **required** extensions fail the import; unsupported optional
extensions produce warnings. Toy Car uses optional clearcoat and sheen, so this
example shows their base-material fallback. Its model and attribution are in the
[Fabricate demo assets](assets/fabricate_demo/ATTRIBUTION.md).

There are no texture mipmaps or anisotropic filtering yet, and reconstructed
normal-map tangents may differ from an asset's authored tangent frames. Baked
ambient-occlusion maps are not applied. Partial transmission is approximated as
full dielectric transmission, and transmission textures are not evaluated.
Smooth zero-volume materials become thin panes; rough transmission uses solid
glass and needs closed geometry. Volume absorption uses actual mesh thickness
and world-space attenuation distance; nested media remain unsupported.

Colour, texture-channel and coverage conventions follow the
[glTF 2.0 specification](https://registry.khronos.org/glTF/specs/2.0/glTF-2.0.html).

## Scene ownership and render-to-texture

[`install()`](reference/renderers.md#pathtracegpusmoke-kt--pathtracedemo--install) registers under `name = "path-tracer"` by default. Installing another
tracer with that name detaches and retires the old one, including its presentation
pass. An old handle's `close()` cannot remove its replacement. Use distinct names
for independent tracers. A setup box can finish immediately; the scene keeps
rendering until replacement or explicit `tracer.close()`.

The renderer schedules compute, then resolves into `tracer.output` before the
screen passes. The output is an ordinary `RenderToTexture` with linear,
premultiplied HDR RGBA. Sample it in your own Field module, post-process it, or
call `tracer.blitToScreen()` for aspect-preserving exposure/Reinhard presentation.
`tracer.output.blitToScreen()` is also available when Field's ordinary blit/color
grade is desired; it does not apply the tracer's Reinhard curve. When registering
that helper directly, give it a stable name so subsequent helper calls replace it.

To render into an existing RTT, pass `target = rtt` and matching `width` and
`height` to the constructor or `pathTracingHere`. It needs one floating-point color
attachment and must belong to the same renderer. The tracer schedules this RTT;
do not schedule it a second time. `close()` removes the tracer's resolve module
without disposing a caller-owned RTT.

## Environment lighting without a visible sky

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/hidden_environment.png" capture="native-window" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="hidden environment study converged" embed=true hidden=true timeout="150" name="path-tracing-hidden-environment" alt="The sunset environment illuminates and reflects in three PBR spheres while camera-visible sky pixels are black" macro-file="../../dev_docs/agents/transcripts/path_tracing_hidden_environment.yaml" capture-box="path_trace_hidden_environment"}
// Built and launched from dev_docs/agents/transcripts/path_tracing_hidden_environment.yaml.
```

```diffstatic {data-lang=kotlin}
tracer.showEnvironment = false
// Default background is opaque black. Choose any linear RGBA color:
tracer.background = Vector4f(0.02f, 0.02f, 0.02f, 1f)
// Or make empty pixels transparent for compositing:
tracer.background = Vector4f(0f, 0f, 0f, 0f)
tracer.blitToScreen(blend = true)
```

Only camera rays that miss their first surface see this background. The environment
still illuminates objects and remains visible in reflections and through refracting
surfaces. Changing either background control resets accumulation. This is a useful
art-direction/compositing control; it does not change the environment's radiance.

### A sky from the sun's position

`PathTraceEnvironment.fromAtmosphere` bakes [the atmospheric sky](afield_four_graphics.md#atmospheric-sky)
for the sun you give it and returns an environment the tracer can use. That gives you a blue noon, an
orange sunset or a dim twilight without loading a photograph.

```diffstatic {data-lang=kotlin}
val sky = PathTraceEnvironment.fromAtmosphere(sunElevation = 4.0, sunAzimuth = -150.0)
tracer = PathTracingRenderer(
    renderer,
    scene,
    sky,
    width = 1280,
    height = 720,
    camera = camera,
).install()
tracer.indirectClamp = 10f // the sun seen in a mirror is a caustic: clamp it
```

The sun disc is part of the environment. Its power goes into the one texel it falls in, so the
tracer's environment sampling aims at the sun the way it aims at a bright window in a photograph, and
shadows come out sharp and clean. Light that reaches the sun only by way of a mirror can't be aimed at
like that. Without `indirectClamp` (see [Reducing bright specks](#reducing-bright-specks)), the floor beside the gold sphere fills with bright speckles. The
environment is a snapshot like any other, so moving the sun means building a new environment and
installing a new tracer.

The three spheres from [the material study](#start-with-the-material-study), traced at 1024 samples
with the sun at 45°, 4° and −3°:

![The red, gold and blue spheres on a grey floor under a pale blue sky, each with a sharp shadow cast away from the camera](assets/path_tracing/atmosphere_high.png)

![The same spheres at sunset: an orange band along the horizon, the gold sphere reflects a small bright sun, the red sphere is lit warm along one side, the floor is dim](assets/path_tracing/atmosphere_sunset.png)

![The same spheres after sunset, shown at exposure 8: a faint red glow on the horizon and on the upper side of each sphere, no shadows](assets/path_tracing/atmosphere_twilight.png)

The twilight picture uses exposure 8 instead of 1.5. At the same exposure it is nearly black.

??? aside "How these captures were made"
    They are native-window screenshots of the tracer on an Apple M-series Mac (`COMPUTE_BVH` backend). Each was taken once its box printed `atmosphere path trace converged`. The box is `sky_path_trace` in `dev_docs/agents/transcripts/sky_environment.yaml`. These figures are not runner fences, so the docs build will not re-make them. Before `indirectClamp`, the 45° and 4° frames showed speckles beside the gold sphere. That is the caustic case described above.

The fabricate renderer can use the same sky, see
[A sky that lights the scene](fabricate_renderer.md#a-sky-that-lights-the-scene).

## Depth fog

Blend distant surfaces toward a colour, with a clear region around the camera. This is a
curve applied to a finished sample, not a medium light travels through — if you want shafts,
a lamp that glows, or shadows cast into the air, you want [a participating
medium](#a-participating-medium) below, and the table there compares the two directly.
`fogDensity` remains the cheaper choice when you only need distance haze.

```diffstatic {data-lang=kotlin}
tracer.fogColor = Vector3f(0.25f, 0.35f, 0.5f)
tracer.fogDensity = 0.1f
tracer.fogStartDistance = 5f
tracer.fogBackground = true
```

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/fog.png" capture="native-window" graphics-context=true execution="launch" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="fog study converged" embed=true hidden=true timeout="180" name="path-tracing-fog" alt="A row of PBR spheres and a checkerboard floor fading into blue-grey depth fog with increasing distance"}
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera

val scene = PathTraceScene()
val grey = scene.material(PathTraceMaterial.diffuse(0.3f, 0.3f, 0.3f))
val light = scene.material(PathTraceMaterial.diffuse(0.65f, 0.65f, 0.65f))
for (z in -20..8) for (x in -6..6) {
    scene.quad(
        Vector3f(x.toFloat(), 0f, z.toFloat()),
        Vector3f(x.toFloat(), 0f, z + 1f),
        Vector3f(x + 1f, 0f, z + 1f),
        Vector3f(x + 1f, 0f, z.toFloat()),
        if ((x + z) and 1 == 0) grey else light,
    )
}
val red = scene.material(PathTraceMaterial.plastic(0.65f, 0.035f, 0.015f, 0.25f))
val gold = scene.material(PathTraceMaterial.metal(0.95f, 0.7f, 0.3f, 0.18f))
for (i in 0..5) scene.sphere(
    Vector3f(if (i % 2 == 0) -1.2f else 1.2f, 0.8f, 4f - i * 3.5f),
    0.8f,
    if (i % 2 == 0) red else gold,
    32,
    16,
)
val camera = Camera(renderer).also {
    it.at.set(6f, 3.5f, 10f)
    it.target.set(0f, 0.65f, -3f)
    it.p.fov = 0.65
}
val env = PathTraceEnvironment.fromFile("public/docs/assets/fabricate_demo/venice_sunset_1k.exr")
val tracer = PathTracingRenderer(renderer, scene, env, 1280, 720, camera).install()
tracer.samplesPerFrame = 8
tracer.indirectClamp = 10f
tracer.fogColor = Vector3f(0.25f, 0.35f, 0.5f)
tracer.fogDensity = 0.1f
tracer.fogStartDistance = 5f
tracer.blitToScreen()
frames {
    while (tracer.samples < 512) {
        frame()
    }
    tracer.paused = true
    println("fog study converged")
}
```

<div data-code-lang="kotlin" markdown>

| Control | Default | Meaning |
| --- | --- | --- |
| `fogDensity` | `0f` | Nonnegative density per world unit. Zero disables fog. |
| `fogStartDistance` | `0f` | Nonnegative clear distance before fog begins. |
| `fogColor` | `Vector3f(0.5f, 0.5f, 0.5f)` | Linear HDR colour, before exposure and display tone mapping. Assign a new vector to change it; the getter returns a copy. |
| `fogBackground` | `true` | Treat primary-ray misses as infinitely distant. Set false to preserve the camera-visible environment or background colour. |

</div>

At distance `d`, the surface contribution is multiplied by
`exp(-fogDensity * max(d - fogStartDistance, 0))`; the remaining weight comes from
`fogColor`. Distance is measured from the camera centre to the first visible hit,
in world units. Fog is applied per path sample, so jitter and depth-of-field
coverage still accumulate normally. Changing any fog control resets accumulation.

Fog preserves premultiplied alpha. A transparent hidden background remains
transparent; an opaque background or visible environment fades fully to the fog
colour when `fogBackground` is enabled. Environment lighting remains unchanged.

This is an artistic depth effect, not volumetric scattering: it does not create
light shafts or march through a medium. A mirror or glass surface uses its first-hit
distance, rather than distances along subsequent reflected or refracted rays.
Temporal history stores unfogged colour, then applies the current camera distance
when reprojecting it; moving out of dense fog can reveal retained surface detail.

For light shafts, and for haze that dims the light arriving at a surface as well as
the light leaving it, use the medium in the next section. The two controls are
independent; enabling both attenuates whatever the camera sees first twice over.

## A participating medium

`mediumDensity` fills the scene, or a box within it, with uniform haze that light
scatters through. It works differently from `fogDensity` above:

| Property | `fogDensity` | `mediumDensity` |
| --- | --- | --- |
| what it does | blends the finished radiance of a sample toward `fogColor` | samples a collision distance along every ray segment |
| what it knows | the primary hit distance | the whole path, and every light connection along it |
| light *reaching* a surface | unchanged | attenuated over its own length |
| a lamp inside it | unchanged | glows |
| a slat between a lamp and the haze | nothing | casts a shadow *into the haze* |
| cost | a multiply | one distance sample per segment, two shadow rays per collision |

![A slatted strip light over a hazed room: shafts of lit haze fan out between four dark wedges where the slats block the lamp, the lamp carries a halo, and the sphere on the floor casts a shadow into the air as well as onto the floor](assets/path_tracing/medium_shafts.png)

![The same room with fogDensity instead: the air is a flat, featureless grey everywhere, the slats' shadows appear only on the wall and floor, and there are no shafts](assets/path_tracing/medium_depthfog.png)

The same geometry twice: `mediumDensity = 0.16` above, `fogDensity = 0.16` with a grey
`fogColor` below, both at 1536 samples per pixel. The slats' shadows reach the wall and the
floor in both; the difference is in the air, which the medium lights unevenly and
`fogDensity` paints one flat grey.

??? aside "How the two images were compared"
    Over the 100920 pixels of that frame whose primary ray hits no geometry at all,
    the medium gives a mean radiance of 0.91481 with a spatial standard deviation of
    2.02372; `fogDensity` gives 0.34068 with a deviation that prints as 0.00000, because a
    background miss has no depth for a depth curve to act on. With neither, both figures
    are exactly zero. Both images come from `PathTraceMediumGpuSmoke.godRays`, which
    asserts the medium's deviation against a floor (`mediumSpread > 0.5`) and
    `fogDensity`'s variation relative to its own mean (`fogSpread / fogMean < 1e-4`); the
    relative test allows for float32 accumulation over 100 000 pixels.

```diffstatic {data-lang=kotlin}
/*
The room is the medium's extent. Bounds are not decoration: an unbounded medium has
zero transmittance to infinity, so an environment map becomes unreachable and an
environment-lit scene renders black.
*/
tracer.mediumBounds = Vector3f(-6f, 0f, -3.9f) to Vector3f(6f, 5.2f, 3.9f)
tracer.mediumDensity = 0.16f // extinction per world unit
tracer.mediumAlbedo = Vector3f(0.96f, 0.95f, 0.93f) // how much of that scatters
tracer.mediumAnisotropy = 0.4f // forward-scattering, in (-1, 1)
tracer.maxBounces = 8 // a collision spends one of these
```

<div data-code-lang="kotlin" markdown>

| Control | Default | Meaning |
| --- | --- | --- |
| `mediumDensity` | `0f` | Extinction — scattering plus absorption — per world unit. Zero disables the medium. Achromatic, so a distance sample stays one decision; colour comes from the albedo. |
| `mediumAlbedo` | `Vector3f(1f, 1f, 1f)` | The fraction of extinction that scatters rather than absorbs, per channel. One conserves energy exactly; zero is pure Beer–Lambert absorption with no glow at all. The getter returns a copy. |
| `mediumAnisotropy` | `0f` | Henyey–Greenstein `g`, in (-1, 1). Zero is isotropic, positive forward-scatters into a halo, negative throws light back toward the camera. |
| `mediumBounds` | `null` | The axis-aligned box the medium fills, as `low to high`. `null` fills all space, with the consequence above. |

</div>

Changing any of them resets accumulation.

**A medium uses up bounces.** A collision in the medium is
an interaction like a surface hit, and it spends one of `maxBounces`. A medium dense
enough to scatter a path three or four times therefore has that many fewer bounces
left for surfaces, and a dense enough medium makes the image *darken* rather than
brighten, because the bounce cap is discarding energy. Raise `maxBounces` (the maximum
is twelve) or lower the density.

As a guide to how much is lost: in a box 2.4 optical depths across, a medium with
albedo 1 keeps 0.46337 of its true brightness at one bounce, 0.64054 at two, 0.85178
at four, 0.97776 at eight and 0.99680 at twelve (`PathTraceMediumGpuSmoke` runs this
sweep). The point at which darkening becomes visible depends on the scene, so raise
`maxBounces` along with the density and check your own scene; the demo below cycles
four densities.

The medium works with `emitterSampling`: a lamp seen through haze is dimmed on the way to the eye *and* on the way to every surface it lights. Both
estimators — the phase function's own sampling, and the connection to a light — are
combined with the same power heuristic the surface arms use, so they do not
double-count.

### Writing your own phase function

The four properties above tune a medium; they do not let you change what scattering *is*.
For that, reload the integrator (see [Replacing the integrator on a running
tracer](#replacing-the-integrator-on-a-running-tracer)) and replace the phase function
itself. This stays unbiased because the distance sample and the transmittance depend
only on extinction, so changing the directional distribution leaves them untouched.

Two functions have to change together. `phase(mu, g)` is the density, used both to weight a
scattering event and as the pdf in the MIS weight; `samplePhase(rd, g, xi)` draws from it.
**Keep them matched; nothing in the shader checks that they agree.** This example is a
two-term Henyey–Greenstein: a forward lobe plus a weaker backward one, as in atmospheric
and cloud media, which single-term HG cannot express at any `g`:

```diffstatic {data-lang=kotlin}
val twoLobe =
    tracer
        .integratorSource()
        .replace(
            """
            float phase(float mu,float g) {
                if (abs(g)<1e-4) return 1.0/(4.0*PI);
                float d=1.0+g*g-2.0*g*clamp(mu,-1.0,1.0);
                return (1.0-g*g)/(4.0*PI*max(d,1e-12)*sqrt(max(d,1e-12)));
            }""".trimIndent(),
            """
            const float BACK_G=-0.55;   // the backward lobe
            const float BACK_W=0.3;     // its share of the mixture
            float hg(float mu,float g) {
                if (abs(g)<1e-4) return 1.0/(4.0*PI);
                float d=1.0+g*g-2.0*g*clamp(mu,-1.0,1.0);
                return (1.0-g*g)/(4.0*PI*max(d,1e-12)*sqrt(max(d,1e-12)));
            }
            // The MIXTURE is the density. Evaluating one lobe while sampling two is the
            // classic way to bias this, and it looks plausible on screen.
            float phase(float mu,float g) {
                return (1.0-BACK_W)*hg(mu,g)+BACK_W*hg(mu,BACK_G);
            }""".trimIndent(),
        )
        .replace(
            "float mu;\n    if (abs(g)<1e-4) mu=1.0-2.0*xi.y;",
            """
            float mu;
            // Pick a lobe with xi.x, then remap it back to uniform for phi — conditional on
            // each branch the remapped value is exactly uniform, the same argument
            // sampleMediumDistance uses to share its dimension.
            float g2=g;
            if (xi.x<BACK_W) { g2=BACK_G; xi.x=xi.x/BACK_W; }
            else             { xi.x=(xi.x-BACK_W)/(1.0-BACK_W); }
            g=g2;
            if (abs(g)<1e-4) mu=1.0-2.0*xi.y;""".trimIndent(),
        )

println(tracer.reloadIntegrator(twoLobe)) // RELOADED; accumulation restarts
```

After editing a phase function, run the white-furnace arm of `PathTraceMediumGpuSmoke`,
the cheapest arm in the harness. It puts an albedo-one medium in a uniform unit radiance
field with no geometry, where the answer is exactly 1.0 for any correctly normalised
phase function. It runs at six anisotropies, so it catches `phase` and `samplePhase`
drifting apart as well as a phase function that is not normalised, which would otherwise
break energy conservation silently. The packaged pair holds it to within 0.00001.

A medium whose density varies through space is not a phase-function change:
`sampleMediumDistance` inverts the closed-form CDF for a constant extinction and
`mediumTransmittance` is \( \exp(-\sigma_t \cdot \mathrm{span}) \), so substituting a `density(p)` lookup into the
shader makes both wrong without any visible sign. Varying density needs delta or ratio
tracking in place of both, which Field does not provide; see
`dev_docs/PARTICIPATING_MEDIA.md`.

### The medium demo

The [path_tracing_medium](agent_transcripts.md#path_tracing_medium) starting point is a
slatted strip light over a hazed room, cycling `mediumDensity` so you can watch the
shafts appear. How the medium is tested is in `dev_docs/PARTICIPATING_MEDIA.md`.

## Subsurface scattering from a colour and a radius

Skin, wax, marble and milk look soft because light goes in at one point, scatters about under
the surface and comes out somewhere else. [`PathTraceMaterial.subsurface`](reference/renderers.md#pathtracescene-kt--pathtracematerial-companion--subsurface) gives a solid that
behaves like this. It is solid glass whose inside scatters light as well as absorbing it, and a
path that refracts in takes a random walk through it until it reaches the surface again and
refracts out. You describe it the way an artist would, by the colour the surface should end up
and how far each channel travels under it:

```diffstatic {data-lang=kotlin}
import afield.graphics.scene.fabricated.*

val skin = Vector3f(0.75f, 0.45f, 0.33f) // linear colour the surface should look
val radius = Vector3f(0.36f, 0.14f, 0.08f) // world units; red travels furthest
val m = scene.material(PathTraceMaterial.subsurface(skin, radius, AlbedoRemap.VAN_DE_HULST))
scene.sphere(Vector3f(0f, 0.95f, 0f), 0.95f, m, 64, 32)
```

At each collision the walk keeps a fraction of the light, the *single-scattering* albedo. Light
that comes back out has usually collided many times, so if every collision keeps 75% of the
light, the surface looks much darker than you might expect. The `remap`
argument decides how the colour you asked for becomes the single-scattering albedo. Here is one
skin colour and one radius through every remap, with a plain diffuse ball of the same colour on
the left for comparison. Left to right after it: `NONE`, `VAN_DE_HULST`, `EXP_CUBIC`, `REFERENCE`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/path_tracing/subsurface_remaps.png" capture="native-window" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="subsurface study converged" embed=true hidden=true timeout="900" name="path-tracing-subsurface" max-width=1600 alt="Five spheres on a grey floor under a Venice sunset: a diffuse pink reference ball, then four subsurface spheres of the same requested skin colour. The NONE sphere is a dark brownish red; the other three are pale, translucent and close to the reference colour" macro-file="../../dev_docs/agents/transcripts/path_tracing_subsurface.yaml" capture-box="pt_sss_row"}
// Built and launched from dev_docs/agents/transcripts/path_tracing_subsurface.yaml.
```

`NONE` uses the colour as the single-scattering albedo, and the sphere comes out a dark, saturated
brown. The other three each bring the colour back up. To see how closely each one matches the colour you asked for, try a simpler shape.
`HalfSpaceAlbedo` runs random walks into a flat, infinitely deep slab
of the material under even light from the sky. It counts how many collisions each walk had
before it got out, which gives the reflected colour for every single-scattering albedo from one
set of walks. `AlbedoRemap.REFERENCE` inverts that table, and the second chart plots what each
fit actually reflects minus what it was asked for. The reference describes [`PathTraceMaterial`](reference/renderers.md#pathtracescene-kt-pathtracematerial), [`AlbedoRemap`](reference/renderers.md#subsurfaceremap-kt-albedoremap), [`singleScatterAlbedo`](reference/renderers.md#subsurfaceremap-kt--albedoremap--singlescatteralbedo), [`HalfSpaceAlbedo`](reference/renderers.md#subsurfaceremap-kt-halfspacealbedo), [`reflectance`](reference/renderers.md#subsurfaceremap-kt--halfspacealbedo--reflectance).

```diffstatic_runner {data-lang=kotlin screenshot="assets/path_tracing/subsurface_remap_curves.png" capture="box" open-outputs="true" embed=true timeout="300" padding="12" name="path-tracing-subsurface-curves" alt="Two line charts. The first shows the single-scattering albedo each remap asks for against the requested colour: NONE is the diagonal, and the other three rise steeply towards one. The second shows reflected minus requested: VAN_DE_HULST and REFERENCE stay on zero, and EXP_CUBIC falls away below zero above about 0.78"}
import afield.graphics.scene.fabricated.*

// The colour asked for, A, from dark to pale.
val asked = (1..99).map { it / 100.0 }
val fits = AlbedoRemap.entries

// What each fit hands the random walk as its single-scattering albedo.
val remapChart = Chart(
    title = "single-scattering albedo each fit asks for",
    xLabel = "requested colour A",
    yLabel = "single-scattering albedo",
)
fits.forEach { fit -> remapChart.line(fit.name, asked, asked.map { fit.singleScatterAlbedo(it) }) }

// What a half-space with that albedo really reflects, minus what was asked for.
val reference = HalfSpaceAlbedo.standard
val errorChart =
    Chart(title = "reflected minus requested, half-space Monte Carlo", xLabel = "requested colour A", yLabel = "error")
fits
    .filter { it != AlbedoRemap.NONE }
    .forEach { fit ->
        errorChart.line(fit.name, asked, asked.map { reference.reflectance(fit.singleScatterAlbedo(it)) - it })
    }
errorChart.rule(0.0)

display("remap", remapChart)
display("error", errorChart)
```

| Remap | Single-scattering albedo from colour A |
| --- | --- |
| `NONE` | A itself. |
| `VAN_DE_HULST` | The closed-form inversion of van de Hulst's slab albedo from Chiang, Kutz and Burley, *Practical and Controllable Subsurface Scattering for Production Path Tracing* (SIGGRAPH 2016 talk), which Blender's Cycles also uses. In the slab test it lands within 0.006 of the colour at every A from 0.05 to 0.9. |
| `EXP_CUBIC` | `1 - exp(-5.09406 A + 2.61188 A² - 4.31805 A³)`, an exponential–cubic fit that circulates with Disney's normalized-diffusion work. It agrees within 0.005 up to A ≈ 0.78. Above that it asks for too little scattering, so a pale colour renders darker than asked: 0.874 at A = 0.905. |
| `REFERENCE` | Field's own numerical inverse of the slab table. It is exact for that setup, and it takes about a second to build on first use. |

The radius sets the extinction. `NONE` reads it as the mean free path, \( \sigma_t = 1/d \).
The others divide by Chiang et al.'s scale, \( \sigma_t = 1/(d\,(1.9 - A + 3.5(A-0.8)^2)) \),
so that the radius is roughly how far the colour visibly spreads, whatever the colour is. If you
already have coefficients, `PathTraceMaterial.subsurface(SubsurfaceCoefficients(absorption, scattering))`
takes them directly, and `subsurfaceCoefficients(color, radius, remap)` shows what a colour turns into.

These measurements are for a flat slab, lit from the whole sky, with no refraction at its
surface. On a curved surface that refracts light (such as the spheres above, whose index is 1.4), expect
a colour close to the one you asked for.

??? aside "Where this comes from"
    The comparison follows Maximilian Tarpini's article [SSS and The Tricky Play of Albedo
    Remapping](https://www.linkedin.com/pulse/sss-tricky-play-albedo-remapping-maximilian-tarpini-avhff/).
    Field uses only the published formulas and makes its own figures. `SubsurfaceRemapTest`
    (`./gradlew fastTest`) checks the Monte Carlo against the exact single-scattering term,
    \( \tfrac12 - \int_0^1 \mu^2 \ln(1 + 1/\mu)\,d\mu \approx 0.2046 \), and each fit against an
    independent table. Other fits the article discusses, such as PxrSurface's and per-channel
    tweaks, are not here, because their formulas could not be checked against a published source.

How the walk behaves in the tracer:

- **The walk is one bounce.** All the collisions inside the solid, however many, spend one of
  `maxBounces`; crossing the surface in and out spends one each, as with glass. A walk is cut
  off after 1024 collisions.
- **Extinction is per channel.** Each step samples its distance from one colour channel and
  weights the result by all three, so red can travel further than blue without bias. The cost
  is the occasional bright red speck from a long red walk; `indirectClamp = 1f` (see
  [Reducing bright specks](#reducing-bright-specks)) removes them, as the demo does.
- **Light is not sampled from inside.** A walk gathers light only after it comes out, so a small
  lamp lights a subsurface object more noisily than an environment does.
- **It is solid glass in every other way.** The mesh must be closed and outward-wound, `ior`
  and `roughness` describe the surface, and `anisotropy` is the Henyey–Greenstein `g` of the
  walk, as in [Writing your own phase function](#writing-your-own-phase-function).

`tracer.setMaterial(index, material)` swaps one material on a running tracer and restarts
accumulation, without rebuilding the scene. It can change anything except emission,
transmission and alpha mode. The
[path_tracing_subsurface](agent_transcripts.md#path_tracing_subsurface) starting point is the
row above with a `radius` slider and a `remap` slider that re-renders the right-hand sphere
through any fit.

## Neural multiple scattering in a raymarched cloud

A raymarched cloud is cheap to light with *single* scattering: at each step, add the sun dimmed by
the optical depth toward it, times the phase function. That leaves the cloud dark grey. What makes
a real cloud white is light that has bounced many times inside it, plus skylight, and that part is
expensive. The usual stand-in is an ambient term. Following Charles Grassi's
[neural volumetric clouds](https://charlesgrassi.dev/blog/neural-volumetric-clouds), Field can
replace that term with a small [`NeuralCloud`](reference/graphics.md#neuralclouds-kt-neuralcloud) network: 10 inputs, two hidden layers of 16, and 3 outputs for the
RGB in-scattered light, about 500 multiply-adds per evaluation.

The network's inputs are values a raymarcher can afford at each step: the height in the cloud,
the density, the transmittance toward the sun over three distances, toward the sky, toward the eye
and toward the ground, and the scattering angle with its phase value. Its training targets come
from a Monte Carlo volumetric path tracer in [`afield.graphics.volume.CloudScene`](reference/graphics.md#neuralclouds-kt-cloudscene), which follows
paths through the varying density, adds the sun at every bounce and the sky when a path escapes.
The tracer above, with `mediumDensity`, fills its box with uniform haze, so it cannot supply
these targets.

The [neural_clouds](agent_transcripts.md#neural_clouds) starting point has three boxes under a
renderer. The first labels 12,000 points, drawn where three cameras see the cloud, and trains the
network with [`NeuralCloud.samples`](reference/graphics.md#neuralclouds-kt--neuralcloud-companion--samples) and [`NeuralCloud.train`](reference/graphics.md#neuralclouds-kt--neuralcloud-companion--train):

```diffstatic_runner {data-lang=kotlin screenshot="assets/path_tracing/neural_clouds_train.png" capture="box" open-outputs="true" embed=true timeout="300" padding="12" name="neural-clouds-train" alt="The training box's output: the sample count, the network shape with 499 parameters, and the final loss" macro-file="../../dev_docs/agents/transcripts/neural_clouds.yaml" capture-box="cloud_train"}
:::static
import afield.graphics.volume.*

// Published for the boxes below.
prop<CloudScene>(cloudScene)
prop<NeuralCloud>(cloudNet)
prop<AmbientFit>(cloudAmbient)

cloudScene = CloudScene()

// Training points are drawn where these cameras see cloud. cloud_compare's view is not one of them.
val cameras = [
    CloudScene.Camera(doubleArrayOf(0.0, 2.2, 7.5), doubleArrayOf(0.0, 1.95, 0.0)),
    CloudScene.Camera(doubleArrayOf(-5.5, 3.4, 4.5), doubleArrayOf(0.0, 1.9, 0.0)),
    CloudScene.Camera(doubleArrayOf(4.0, 1.6, -6.0), doubleArrayOf(0.0, 2.0, 0.0)),
]

// Each label is the mean of 8 path-traced estimates: noisy, and the network averages the noise out.
val samples = NeuralCloud.samples(cloudScene, cameras, count = 12000, pathsPerSample = 8)
cloudNet = NeuralCloud.train(samples, hidden = intArrayOf(16, 16), steps = 8000)
cloudAmbient = NeuralCloud.ambient(samples)

// #include "cloud/network" and "cloud/scene" in this box's descendants now mean these.
cloudHere(cloudNet, cloudAmbient, cloudScene)

display(
    "training",
    "${samples.size} samples, ${cloudNet.weights}, loss ${cloudNet.trainingLoss.takeLast(200).average().f4}",
)
```

[`NeuralCloud.ambient`](reference/graphics.md#neuralclouds-kt--neuralcloud-companion--ambient) is the baseline: an ambient colour times the sky visibility plus a colour
times the sun transmittance, fitted to the same samples by least squares, so it is the best that
form can do. The second box renders a fourth camera, one the training never saw, four ways on the
CPU with one raymarcher. Only the in-scatter term differs between them. In the figure, the
reference comes first, then single scattering only, the fitted ambient baseline and the network,
and the row below shows each one's error against the reference, multiplied by four.
[`writeCloudComparison`](reference/graphics.md#neuralclouds-kt--writecloudcomparison) arranges those panels;
[`cloudError`](reference/graphics.md#neuralclouds-kt--clouderror) measures the differences:

```diffstatic_runner {data-lang=kotlin screenshot="assets/path_tracing/neural_clouds_cpu.png" capture="box" open-outputs="true" embed=true timeout="300" padding="12" name="neural-clouds-compare" alt="Four renders of the same cloud from a held-out camera: path-traced reference, single scattering only (dark grey), fitted ambient, and the network (close to the reference); below, error images; and a table of the three errors" macro-file="../../dev_docs/agents/transcripts/neural_clouds.yaml" capture-box="cloud_compare"}
:::static
import afield.graphics.volume.*
import java.io.File
import java.util.Base64

val view = CloudScene.Camera(doubleArrayOf(4.6, 0.9, 3.6), doubleArrayOf(0.0, 2.05, 0.0), 40.0)
val w = 200
val h = 125
val none = CloudScene.InScatter { _, _, _, _, into -> into.fill(0.0) }

val reference = cloudScene.render(view, w, h, cloudScene.reference(48))
val single = cloudScene.render(view, w, h, none)
val ambient = cloudScene.render(view, w, h, cloudAmbient)
val neural = cloudScene.render(view, w, h, cloudNet.inScatter)

// Pixels the cloud touches: where an absurd in-scatter changes the picture.
val mask = cloudScene.render(view, w, h, CloudScene.InScatter { _, _, _, _, into -> into.fill(1e3) })

val file = File.createTempFile("neural_clouds", ".png")
writeCloudComparison(file, reference, [single, ambient, neural])
val png = Base64.getEncoder().encodeToString(file.readBytes())
val comparisons = ["single scatter" to single, "fitted ambient" to ambient, "network" to neural]
val errors =
    comparisons.joinToString("\n") { (name, image) ->
        val e = cloudError(image, reference, mask)
        "| $name | ${e.relativeMeanAbs.f3} | ${e.rmse.f3} |"
    }
// Keep the computed image as an embed; the caption and measured table are Markdown.
display("compare", "<img style='width:${w * 4}px' src='data:image/png;base64,$png'>")
markdown(
    "errors",
    """
Top: reference · single scatter · fitted ambient · network. Bottom: absolute error ×4.

| Model | Relative MAE | RMSE |
| --- | --- | --- |
$errors""".trimIndent(),
)
```

Over the 4,089 pixels the cloud covers:

| In-scatter term | Relative mean absolute error | RMSE |
| --- | --- | --- |
| Single scattering only | 0.65 | 0.42 |
| Fitted ambient | 0.32 | 0.23 |
| Network | 0.065 | 0.051 |

The reference averages 48 paths per step, so part of the network's 0.065 is noise in the
reference itself. `NeuralCloudsTest` trains and renders the same comparison, and fails if the
network stops beating the ambient fit.

Every march, toward the eye and toward the sun and sky, starts at an offset that changes from pixel
to pixel (interleaved gradient noise), and the view march takes a step every 0.04 world units. A
fixed offset gives every pixel the same sample positions, and the cloud shows arcs centred on the
camera; the offset trades those bands for fine grain. The network trains on features measured
with random offsets, so it has already seen that grain.

The third box runs the same raymarcher in a fragment shader. `#include "cloud/network"` writes the
weights as a `const float[]`, so the shader needs no buffer, and `cloudRender(eye, target, fovY,
ndc, aspect, mode, pixel)` picks the in-scatter term or a debug view:

```diffstatic_runner {data-lang=kotlin screenshot="assets/path_tracing/neural_clouds_gpu.png" capture="native-window" native-wait-frames="6" embed=true hidden=true timeout="300" name="neural-clouds-gpu" max-width=1600 alt="The cloud on the GPU as six panels: across the top, fitted ambient, network and single scattering; across the bottom, the network's predicted in-scatter, the sun transmittance and the sky visibility" macro-file="../../dev_docs/agents/transcripts/neural_clouds.yaml" capture-box="cloud_view"}
// Built and launched from dev_docs/agents/transcripts/neural_clouds.yaml.
```

The bottom row is what the network sees and says: its predicted in-scatter, bluish where skylight
dominates, then two of its inputs, the sun transmittance and the sky visibility. Train again in the
first box and run the shader box to watch the GPU cloud change. Until a box calls [`cloudHere`](reference/graphics.md#neuralclouds-kt--cloudhere),
`cloud/network` returns zero, so the shader still compiles and draws single scattering.

The shader evaluates the network at every step of every ray. It gives you a way to see what the
network has learned, rather than a production cloud renderer. Below, we'll look at how often you
need to evaluate it.

### Does the GPU draw the same cloud?

The fragment shader and [`CloudScene.render`](reference/graphics.md#neuralclouds-kt--cloudscene--render) are meant to be the same raymarcher, and the smoke
test `four.neural-cloud-parity.smoke` checks that they are. It runs `cloudRenderEvery` in a compute
shader, one invocation per pixel, with the CPU's pixel centres and jitter seeds. It reads the image
back and compares it with the CPU network render of the held-out view, over the same 4,089 cloud
pixels as the table above:

| Comparison | Relative mean absolute error |
| --- | --- |
| GPU network against CPU network | 8.4e-7 |
| GPU with the network's outputs scaled by 1.5, against CPU network | 0.32 |

The GPU and the CPU agree to fp32 rounding. The second row is there so the first means something:
a network that is wrong by half misses by more than five orders of magnitude, and the test fails if
that gap shrinks below ten times. Run it with
`tools/run_field_tests.py --id four.neural-cloud-parity.smoke`. Measured on an M1 Max with
KosmicKrisp.

### Evaluating the network every Nth step

`render(..., networkEvery = n)` and `cloudRenderEvery(..., pixel, n)` compute the ten features and
the in-scatter term only on every nth step that has cloud in it, and hold the last value in
between. The steps in between march only the sun transmittance, one optical depth instead of six.
The same smoke test measures both what this costs in quality and what it saves in time, with the
cloud dispatched at 1280 × 800:

| n | Relative MAE against the 48-path reference | Frame time | Over an empty frame |
| --- | --- | --- | --- |
| 1 | 0.0652 | 21.4 ms | 12.3 ms |
| 2 | 0.0656 | 23.9 ms | 14.8 ms |
| 4 | 0.0658 | 21.7 ms | 12.6 ms |
| 8 | 0.0640 | 17.1 ms | 8.1 ms |

In this view, holding the in-scatter for eight steps makes little difference to the error: it
changes slowly along a ray compared with the sun term, which is still computed every step. The
timings are wall-clock frame times, and an empty frame already takes 9 ms. Only the drop at
n = 8 stands clear of the noise; these are upper bounds, not GPU timer readings.

## Material shaders in a Field box

Use `pathTracingHere` instead of the plain constructor to put material evaluation
in the current box's editable **compute** property:

```diffstatic {data-lang=kotlin}
import afield.graphics.scene.fabricated.*

val tracer = pathTracingHere(scene, env, camera = camera, name = "study")
tracer.blitToScreen()
```

The first run seeds this shader, preserving any existing or linked compute source:

```diffstatic {data-lang=glsl}
{{ pathTracing.preamble }}

Material shadeMaterial(Material material, PathTraceSurface surface) {
    return material;
}

{{ pathTracing.integrator }}
```

The templates supply types, buffer declarations and the integrator. The middle is
ordinary Field shader source: edit it, link the compute property, include shared
box properties with `{% property "paint.compute" %}` (box name plus property), and use the normal **Reload Compute
Shader** / **Update Compute Shader** actions. Failed compilation keeps the last
working pipeline. Successful shader replacement resets accumulation automatically.

`Material` is declared by `pathTracing.preamble`. Here is its complete GLSL
definition, expanded and annotated for reference; you do not need to paste it into
the box again:

```diffstatic {data-lang=glsl}
struct Material {
    vec4 base; // rgb: linear base colour; w: metallic
    vec4 emission; // rgb: linear emitted radiance; w: roughness
    vec4 optical; // x: transmission (0/1); y: IOR; z: thin sheet (0/1); w: reserved
    vec4 absorption; // rgb: solid absorption coefficient OR thin-sheet tint; w: reserved
    ivec4 maps; // texture offsets: base colour, metallic/roughness, emission, normal
    vec4 coverage; // x: alpha; y: cutoff; z: mode (0 opaque, 1 mask, 2 blend); w: double-sided (0/1)
    vec4 textureParams; // x: normal-map scale; yzw: reserved
    vec4 scattering; // rgb: interior scattering coefficient (subsurface); w: its anisotropy g
};
```

The fourth components are easy to confuse: **`base.w` is metallic, not alpha**,
and **`emission.w` is roughness**. Keep base RGB, metallic and roughness in `[0, 1]`;
emitted RGB is nonnegative HDR radiance and may exceed one. The incoming base colour
already includes its texture and vertex colour, and metallic, roughness and emission
already include their textures. Assigning `material.base.rgb` replaces that result;
multiplying it applies a tint while retaining those details.

For glass, `optical.x = 1.0` enables transmission and `optical.y` is an IOR of at
least one. Solid glass stores nonnegative absorption coefficients per world unit
in `absorption.rgb`: transmission over distance `d` is `exp(-absorption.rgb * d)`.
Thin glass (`optical.z = 1.0`) instead stores a `[0, 1]` RGB tint applied per crossing.
Glass requires zero metallic; thin glass also requires zero roughness. Leave reserved
components unchanged.

Leave `maps`, `coverage` and `textureParams` as supplied. Texture lookup, normal
mapping, alpha rejection and sidedness have already been evaluated before this hook,
so editing those fields here will not change them for this hit. Configure them through
the CPU material or glTF import instead. The hook edits the returned PBR parameters;
the integrator owns BSDF sampling and its matching PDFs.

`surface.materialId` is the integer returned by `scene.material(...)`. The other
fields are world-space `position`, oriented `normal` and `geometricNormal`,
`outgoing` (toward the preceding path vertex), triangle `barycentric` coordinates,
base-colour `uv`, and interpolated vertex `color`. For example, select material
zero and give it a procedural stripe with an explicit metallic value and roughness:

```diffstatic {data-lang=glsl}
{{ pathTracing.preamble }}
layout(push_constant) uniform Paint {
    float stripeScale;
} paint;

Material shadeMaterial(Material material, PathTraceSurface surface) {
    if (surface.materialId == 0) {
        float stripe = step(0.5, fract(surface.position.x * paint.stripeScale));
        material.base.rgb = mix(vec3(0.08), vec3(0.8, 0.12, 0.03), stripe);
        material.base.w = 0.0; // dielectric, rather than metal
        material.emission.w = 0.3; // moderately smooth
    }
    return material;
}
{{ pathTracing.integrator }}
```

The usual reflection generates `ComputeMesh.stripeScale`; use it on
`tracer.materialMesh`, or use `tracer.materialMesh.push["stripeScale"] = 4f`.
After changing parameter values or a sampled texture, call `tracer.reset()` to
start a new accumulation. For continuously animated material parameters, reset
once per frame. Reload/update actions themselves reset automatically.

All materials share one compiled compute pipeline. Individual material functions
can live in included box properties and be selected by `materialId`. Internal
buffer pointers live in a separate UBO, leaving the push-constant block available
to your shader. Set 0 bindings 0–3 are reserved for Frame, environment, optional
ray-query acceleration structure, and SceneBuffers; use binding 4 onward or
another descriptor set for additional uniforms/textures. Imported textures use a
separate buffer pointer in SceneBuffers, so no descriptor-indexing extension is needed.

## Clear, tinted, thin and frosted glass

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/glass.png" capture="native-window" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="glass study converged" embed=true hidden=true timeout="180" name="path-tracing-glass" alt="Clear, green absorbing and frosted glass spheres beside a thin blue pane, over a checkerboard and striped background" macro-file="../../dev_docs/agents/transcripts/path_tracing_glass.yaml" capture-box="path_trace_glass"}
// Built and launched from dev_docs/agents/transcripts/path_tracing_glass.yaml.
```

From left to right: clear glass, green absorbing glass, frosted glass and a thin
blue pane. Launch `dev_docs/agents/transcripts/path_tracing_glass.yaml` to edit the
checkerboard, background stripes, materials and camera directly. The scene uses ten bounces so rays can enter and leave the solids
and still illuminate another surface.

```diffstatic {data-lang=kotlin}
val clear = scene.material(PathTraceMaterial.glass(ior = 1.5f))
val green = scene.material(
    PathTraceMaterial.glass(
        attenuationColor = Vector3f(0.45f, 0.9f, 0.65f),
        attenuationDistance = 1f,
    ),
)
val frosted = scene.material(PathTraceMaterial.glass(roughness = 0.32f))
val pane = scene.material(
    PathTraceMaterial.thinGlass(
        ior = 1.5f,
        tint = Vector3f(0.65f, 0.85f, 1f),
    ),
)
```

Solid glass uses exact dielectric Fresnel reflection, Snell refraction and total
internal reflection. `attenuationColor` is the linear RGB fraction remaining after
`attenuationDistance` world units inside the solid: a red value of 0.5 becomes 0.25
after twice that distance. Components must be greater than zero and at most one;
one means no absorption. IOR must be at least one. These values are copied into
immutable material scalars when the factory is called.

Solid meshes must be closed and consistently wound outward. The built-in spheres
already satisfy this. The integrator tracks one homogeneous absorbing medium;
separate solids in air are supported. A camera inside one solid is inferred when
its first hit is that solid’s back face. Nested or
intersecting dielectric boundaries, such as water inside a glass vessel, need a
medium stack and are not supported yet.

`thinGlass` represents an unresolved parallel pane. It transmits straight through,
combines the two interfaces' Fresnel reflections, and multiplies transmitted light
by `tint` once per crossing. Both faces work, and the pane does not change the
current medium. This mode is smooth only; use an actual closed slab for frosted
window glass or thickness-dependent absorption.

For solid glass, roughness above 0.001 enables single-scattering GGX reflection and
transmission with matching direction PDFs and environment MIS. Very rough glass
loses energy through the microfacet model's omitted multiple scattering, and how much
is worth checking before you reach for a high value: a frosted slab under a unit white
environment holds about 0.98 of it at roughness 0.35 and about 0.82 at 0.6. Ideal
glass paths use delta-event MIS handling, and roulette accounts for refraction's
radiance scaling. Each bounce still follows one stochastic ray, on either backend.

Glass requires more bounces and often more samples than opaque paint. Shadows and
caustics come from traced paths; shadow rays do not shortcut solids with alpha
blending. Small bright caustics therefore remain noisy, particularly under a sharp
sun in an HDR map. When the caustic is the subject, trace it forwards with `traceLight` and let the wall glow where it
lands, as [glass that throws a picture](glass_pictures.md#making-one) does. This is optical transmission; it does not add texture alpha
cutouts or transparent output-background compositing.

## Accumulation and interaction

Each frame traces `samplesPerFrame` new paths per pixel. A 100-dimensional scrambled Sobol sequence gives
each pixel a low-discrepancy temporal sequence, with distinct Joe–Kuo direction
numbers for every sampling decision and a separate scramble per pixel/dimension. This is **not a spatial blue-noise mask**.
The GPU accumulates a linear HDR mean. Exposure and Reinhard tone mapping are
applied only in the display pass.

- Start with 640 × 360, one sample per frame, five bounces. Reduce resolution first
  when camera movement is too slow. Optional temporal reprojection helps retain convergence; there is no spatial denoiser.
- Move the supplied Field `Camera` with your usual controls. Pose and FOV changes
  clear history by default; with `temporalReuse`, compatible pixels retain a bounded amount.
  Jitter and explicit lens-control edits still clear history.
- Lighting, bounce count and ray epsilon changes reset history too. `reset()` is an
  explicit reset; `paused` stops sampling while leaving the current image visible.
- `samples` reports new samples recorded since the last camera change or reset;
  it excludes reprojected history, whose effective weight varies per pixel. `exposure`
  changes presentation without restarting convergence.
- Size is fixed for each tracer. The fullscreen pass preserves its aspect ratio with black
  letterboxing when needed. Recreate the tracer to change resolution.
- Use `Backend.COMPUTE_BVH` to force the portable path. `Backend.RAY_QUERY` requires
  enabled device support and fails clearly when it is unavailable.

The integrator combines cosine-weighted diffuse and GGX reflection, environment
next-event estimation, power-heuristic multiple importance sampling, and Russian
roulette after the first few bounces. The environment distribution weights linear
luminance by texel solid angle, accounting for the bilinear texture footprint across
texel boundaries. A separately sampled 5% uniform-sphere component preserves
support even for very dim texels. GGX reflection and rough transmission sample
visible microfacet normals with matching PDFs.
The software backend traverses a CPU-built, median-split, stackless triangle BVH.

## Keeping convergence during camera motion

Enable reprojection on the existing tracer:

```diffstatic {data-lang=kotlin}
tracer.temporalReuse = true
tracer.temporalMaxSamples = 16 // maximum old sample weight carried across a camera move
```

Both pictures below converge the material study to 256 samples, orbit the camera for 24 frames, and hold the last moving frame. Without reuse, every move restarts the image:

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/motion_no_reuse.png" capture="native-window" graphics-context=true execution="launch" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="motion_no_reuse done" embed=true hidden=true timeout="180" name="path-tracing-motion-no-reuse" alt="The material study mid-orbit with temporalReuse off: one sample per pixel, heavy noise everywhere"}
import afield.graphics.scene.fabricated.*

val tracer = PathTraceDemo.install(
    renderer,
    width = 1280,
    height = 720,
    environmentPath = "public/docs/assets/fabricate_demo/venice_sunset_1k.exr",
)
tracer.samplesPerFrame = 1
tracer.maxBounces = 5
tracer.exposure = 1.5f
tracer.temporalReuse = false
tracer.indirectClamp = 10f
tracer.blitToScreen()
frames {
    while (tracer.samples < 256) frame()
    // Orbit the camera about its target for 24 frames, then hold the last moving frame.
    val c = tracer.camera
    repeat(24) {
        val dx = c.at.x - c.target.x
        val dz = c.at.z - c.target.z
        val a = 0.01f
        c.at.x = c.target.x + dx * cos(a) - dz * sin(a)
        c.at.z = c.target.z + dx * sin(a) + dz * cos(a)
        frame()
    }
    tracer.paused = true
    println("motion_no_reuse done")
}
```

With `temporalReuse = true`, the rough floor and rough metal keep their history; the glossy red and gold spheres fall below the default roughness cutoff and restart:

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/motion_reuse.png" capture="native-window" graphics-context=true execution="launch" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="motion_reuse done" embed=true hidden=true timeout="180" name="path-tracing-motion-reuse" alt="The same orbit with temporalReuse on: the floor and rough metal sphere stay smooth while the red and gold spheres are noisy"}
import afield.graphics.scene.fabricated.*

val tracer = PathTraceDemo.install(
    renderer,
    width = 1280,
    height = 720,
    environmentPath = "public/docs/assets/fabricate_demo/venice_sunset_1k.exr",
)
tracer.samplesPerFrame = 1
tracer.maxBounces = 5
tracer.exposure = 1.5f
tracer.temporalReuse = true
tracer.temporalMaxSamples = 16
tracer.indirectClamp = 10f
tracer.blitToScreen()
frames {
    while (tracer.samples < 256) frame()
    // Orbit the camera about its target for 24 frames, then hold the last moving frame.
    val c = tracer.camera
    repeat(24) {
        val dx = c.at.x - c.target.x
        val dz = c.at.z - c.target.z
        val a = 0.01f
        c.at.x = c.target.x + dx * cos(a) - dz * sin(a)
        c.at.z = c.target.z + dx * sin(a) + dz * cos(a)
        frame()
    }
    tracer.paused = true
    println("motion_reuse done")
}
```

The [keyboard camera example](#camera-jitter-and-depth-of-field) enables this already.
Each pixel stores its first hit's world position, triangle identity, normal, base
colour and effective sample weight beside its linear HDR colour. On the next camera
move, the tracer projects the new hit into the previous camera, gathers matching
history, and combines it with fresh paths. Separate read/write history buffers avoid
races between pixels. The Sobol sequence keeps advancing while you move.

History must match a nearby surface with the same material, a similar normal and
a similar base colour. It can cross triangle edges within that surface; position
checks account for the stretched pixel footprint at grazing angles while rejecting
separate layers in depth. Newly revealed surfaces and pixels outside the old view start
fresh. Alpha-tested/blended surfaces, glass and background misses start fresh on
motion too. By default, very smooth materials (roughness below `0.25`) do as well.
Strong defocus has no unique
world-space correspondence: reuse is limited to surfaces whose estimated defocus
radius is at most half a pixel in both views. In-focus surfaces can therefore retain
history even with depth of field enabled.

`temporalMaxSamples` defaults to `16` and accepts `1..256`. The actual cap is reduced
by roughness and changes in viewing direction; a large viewpoint change rejects
history altogether. Lower the cap if you see lag or smearing. Set `temporalReuse = false`
to return to fresh accumulation after each camera change. It is off by default because
reprojected, interpolated samples are correlated and their radiance can change with
the view: this is an approximate interactive preview, with some bias and possible blur.

With the default sensitivities, the demo's red plastic (`0.22` roughness) and polished gold (`0.12`) fall below the
reuse cutoff, so they still restart on motion. Its rough metal (`0.55`) can retain
history, but with a cap of `32` its roughness-scaled maximum is about `9.7` old samples.
Increasing the cap does not override the material or visibility rejection checks;
the sensitivity controls below let you change the motion and roughness policies.

### More persistence, including artifacts

For a more persistent, lower-accuracy moving image:

```diffstatic {data-lang=kotlin}
tracer.temporalReuse = true
tracer.temporalMaxSamples = 128
tracer.temporalMotionSensitivity = 0f
tracer.temporalRoughnessSensitivity = 0f
// Optional: permit more defocus in the history match.
tracer.temporalMaxBlurRadius = 2f
```

The same orbit as above with these settings. The red and gold spheres now keep history too, and their reflections are carried with the surface rather than re-traced:

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/motion_persistent.png" capture="native-window" graphics-context=true execution="launch" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="motion_persistent done" embed=true hidden=true timeout="180" name="path-tracing-motion-persistent" alt="The orbit with high-persistence reuse: all spheres look smooth mid-motion, with reflections that lag the camera"}
import afield.graphics.scene.fabricated.*

val tracer = PathTraceDemo.install(
    renderer,
    width = 1280,
    height = 720,
    environmentPath = "public/docs/assets/fabricate_demo/venice_sunset_1k.exr",
)
tracer.samplesPerFrame = 1
tracer.maxBounces = 5
tracer.exposure = 1.5f
tracer.temporalReuse = true
tracer.temporalMaxSamples = 128
tracer.temporalMotionSensitivity = 0f
tracer.temporalRoughnessSensitivity = 0f
tracer.temporalMaxBlurRadius = 2f
tracer.indirectClamp = 10f
tracer.blitToScreen()
frames {
    while (tracer.samples < 256) frame()
    // Orbit the camera about its target for 24 frames, then hold the last moving frame.
    val c = tracer.camera
    repeat(24) {
        val dx = c.at.x - c.target.x
        val dz = c.at.z - c.target.z
        val a = 0.01f
        c.at.x = c.target.x + dx * cos(a) - dz * sin(a)
        c.at.z = c.target.z + dx * sin(a) + dz * cos(a)
        frame()
    }
    tracer.paused = true
    println("motion_persistent done")
}
```

<div data-code-lang="kotlin" markdown>

| Control | Default | Effect |
| --- | --- | --- |
| `temporalMotionSensitivity` | `1f` | Range `0..1`. Zero removes the camera-angle penalty; one applies the original conservative penalty and rejection. Intermediate values blend the two weights. |
| `temporalRoughnessSensitivity` | `1f` | Range `0..1`. Zero permits glossy surfaces and mirrors at full history weight. One applies the `0.25` roughness cutoff and roughness-squared weight. Intermediate values lower the cutoff and soften the weight reduction. |
| `temporalMaxBlurRadius` | `0.5f` | Nonnegative defocus radius in pixels. Raise it to permit more out-of-focus surface history. |

</div>

With both sensitivities at zero, matching pixels can carry the full
`temporalMaxSamples` weight while moving, including on the demo's red and gold
spheres. Reflections can lag or appear attached to the surface; interpolated
history can soften or smear. Larger caps make those effects persist longer.
Restoring both sensitivities to `1f` and the blur radius to `0.5f` restores the
default policy.

These controls still require matching geometry, normals and material colour.
Glass, alpha-tested/blended hits, background misses and newly revealed surfaces
continue to start fresh. A larger blur allowance permits a match but does not
guarantee one when lens samples land on different surfaces. Changing a policy
control resets history once; it can then be adjusted again while the tracer runs.

When keyboard motion settles, the controller leaves the camera unchanged, including
near-vertical views. Pixels then accumulate fresh paths normally; the motion cap no
longer applies, and the retained history's influence diminishes as new samples arrive.
Lighting, shader reloads, explicit focus/aperture/jitter edits, reuse-setting changes
and `tracer.reset()` discard history. Animated material parameters still need an
explicit reset. Scene geometry remains a static snapshot; object motion vectors and
a spatial denoiser are not part of this implementation.

The two history buffers are allocated on first use and retained until the tracer
closes. They add 128 bytes per pixel: about 28<!--derive: 640*360*128/1048576--> MiB at 640 × 360, or 253<!--derive: 1920*1080*128/1048576--> MiB at
1920 × 1080. `samples` continues to count fresh samples for the current view, so it
may stay at `samplesPerFrame` while moving even though valid pixels carry history.

A GPU regression covers this: retained weights and noise reduction under a small
translation, then continuous translation, rotation, FOV changes, disocclusion, camera
cuts, transparent backgrounds, lens invalidation, and jitter crossing triangle seams
on a densely tessellated plane. What it measures and at what size is in
`dev_docs/PATH_TRACING_MEASUREMENTS.md`. Note that the noise reduction it reports
includes interpolated history, so it is not a count of independent samples and not a
general speedup.

## Reducing bright specks

Small bright sources in an HDR map can produce occasional bright pixels, often
called *fireflies*. They can take many samples to fade, especially in reflections
and caustics. More samples reduce ordinary noise; they do not guarantee a clean
preview at an interactive sample budget.

For stubborn specks, an optional filter limits the indirect luminance of each path
sample before accumulation:

```diffstatic {data-lang=kotlin}
tracer.indirectClamp = 10f // linear HDR luminance; 0f disables (the default)
```

The clamp scales RGB together to preserve hue. It leaves the camera background,
visible emission, first reflections and first-surface environment lighting untouched.
It limits the summed contribution from subsequent surface interactions, including
light transmitted through multiple glass interfaces. **This is a biased filter:**
lower limits suppress specks more strongly but can dim indirect lighting and caustics.
The threshold is in scene units, before exposure; changing it resets accumulation.
The sampling improvements work with the clamp disabled.

Start at `10f` for the bundled sunset scene. Lower the limit if specks are still
obtrusive; raise it if reflected or transmitted light becomes too dim. Set it to
`0f` when preserving the unclamped lighting matters more than fast convergence.
With temporal reuse disabled, use `tracer.samples` to compare views at the same sample count, and adjust
`tracer.exposure` separately for display brightness.

The clamp is easiest to see on light that paths find only by chance after a bounce. Here
the material study has a ceiling just out of frame and, under it, a lamp the size of a coin
that shines only upward, with `emitterSampling` off. The floor and spheres are lit by the
patch of ceiling the lamp brightens, and a path finds that light only when its second bounce
happens to hit the lamp. After 16 samples per pixel with the clamp off, those rare hits are
the specks:

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/clamp_off.png" capture="native-window" graphics-context=true execution="launch" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="clamp_off done" embed=true hidden=true timeout="180" name="path-tracing-clamp-off" alt="The material study after 16 samples with indirectClamp off: thousands of bright white specks over the floor and all three spheres"}
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera

val scene = PathTraceScene()
val floor = scene.material(PathTraceMaterial.diffuse(0.48f, 0.48f, 0.48f))
val red = scene.material(PathTraceMaterial.plastic(0.65f, 0.055f, 0.025f, 0.22f))
val gold = scene.material(PathTraceMaterial.metal(0.95f, 0.7f, 0.3f, 0.12f))
val rough = scene.material(PathTraceMaterial.metal(0.55f, 0.65f, 0.8f, 0.55f))
val ceiling = scene.material(PathTraceMaterial.diffuse(0.7f, 0.7f, 0.7f))
// One-sided, facing up: the lamp lights only the ceiling above it.
val lamp = scene.material(PathTraceMaterial.emissive(2000f, 1800f, 1500f).copy(doubleSided = false))
scene.quad(Vector3f(-15f, 0f, -15f), Vector3f(-15f, 0f, 15f), Vector3f(15f, 0f, 15f), Vector3f(15f, 0f, -15f), floor)
scene.sphere(Vector3f(-1.7f, 0.8f, 0f), 0.8f, red, 48, 24)
scene.sphere(Vector3f(0f, 0.8f, 0f), 0.8f, gold, 48, 24)
scene.sphere(Vector3f(1.7f, 0.8f, 0f), 0.8f, rough, 48, 24)
// A ceiling out of frame, and a lamp the size of a coin just under it
scene.quad(Vector3f(-4f, 4f, -4f), Vector3f(4f, 4f, -4f), Vector3f(4f, 4f, 4f), Vector3f(-4f, 4f, 4f), ceiling)
scene.quad(
    Vector3f(-0.1f, 3.8f, -0.1f),
    Vector3f(-0.1f, 3.8f, 0.1f),
    Vector3f(0.1f, 3.8f, 0.1f),
    Vector3f(0.1f, 3.8f, -0.1f),
    lamp,
)
val camera = Camera(renderer).also {
    it.at.set(3.5f, 2.4f, 7.5f)
    it.target.set(0f, 0.65f, 0f)
    it.p.fov = 0.62
}
val env = PathTraceEnvironment.fromFile("public/docs/assets/fabricate_demo/venice_sunset_1k.exr")
val tracer = PathTracingRenderer(renderer, scene, env, 1280, 720, camera).install()
tracer.samplesPerFrame = 1
tracer.maxBounces = 5
tracer.exposure = 1.5f
tracer.emitterSampling = false
tracer.indirectClamp = 0f
tracer.blitToScreen()
frames {
    while (tracer.samples < 16) frame()
    tracer.paused = true
    println("clamp_off done")
}
```

With `indirectClamp = 1f`, each of those samples is capped at a luminance of 1 before it
is averaged in. The specks go, and with them most of the light the lamp sends by way of
the ceiling: that light is carried by exactly those rare samples, which is the bias the
clamp trades for a clean image.

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/clamp_on.png" capture="native-window" graphics-context=true execution="launch" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="clamp_on done" embed=true hidden=true timeout="180" name="path-tracing-clamp-on" alt="The same view after 16 samples with indirectClamp = 1f: the specks are gone, leaving fine grain on the floor and spheres"}
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera

val scene = PathTraceScene()
val floor = scene.material(PathTraceMaterial.diffuse(0.48f, 0.48f, 0.48f))
val red = scene.material(PathTraceMaterial.plastic(0.65f, 0.055f, 0.025f, 0.22f))
val gold = scene.material(PathTraceMaterial.metal(0.95f, 0.7f, 0.3f, 0.12f))
val rough = scene.material(PathTraceMaterial.metal(0.55f, 0.65f, 0.8f, 0.55f))
val ceiling = scene.material(PathTraceMaterial.diffuse(0.7f, 0.7f, 0.7f))
// One-sided, facing up: the lamp lights only the ceiling above it.
val lamp = scene.material(PathTraceMaterial.emissive(2000f, 1800f, 1500f).copy(doubleSided = false))
scene.quad(Vector3f(-15f, 0f, -15f), Vector3f(-15f, 0f, 15f), Vector3f(15f, 0f, 15f), Vector3f(15f, 0f, -15f), floor)
scene.sphere(Vector3f(-1.7f, 0.8f, 0f), 0.8f, red, 48, 24)
scene.sphere(Vector3f(0f, 0.8f, 0f), 0.8f, gold, 48, 24)
scene.sphere(Vector3f(1.7f, 0.8f, 0f), 0.8f, rough, 48, 24)
// A ceiling out of frame, and a lamp the size of a coin just under it
scene.quad(Vector3f(-4f, 4f, -4f), Vector3f(4f, 4f, -4f), Vector3f(4f, 4f, 4f), Vector3f(-4f, 4f, 4f), ceiling)
scene.quad(
    Vector3f(-0.1f, 3.8f, -0.1f),
    Vector3f(-0.1f, 3.8f, 0.1f),
    Vector3f(0.1f, 3.8f, 0.1f),
    Vector3f(0.1f, 3.8f, -0.1f),
    lamp,
)
val camera = Camera(renderer).also {
    it.at.set(3.5f, 2.4f, 7.5f)
    it.target.set(0f, 0.65f, 0f)
    it.p.fov = 0.62
}
val env = PathTraceEnvironment.fromFile("public/docs/assets/fabricate_demo/venice_sunset_1k.exr")
val tracer = PathTracingRenderer(renderer, scene, env, 1280, 720, camera).install()
tracer.samplesPerFrame = 1
tracer.maxBounces = 5
tracer.exposure = 1.5f
tracer.emitterSampling = false
tracer.indirectClamp = 1f
tracer.blitToScreen()
frames {
    while (tracer.samples < 16) frame()
    tracer.paused = true
    println("clamp_on done")
}
```

## Sampling the lamps directly

The clamp above gives a clean preview at the cost of some bias. Sampling small, bright emissive triangles directly can reduce those specks without adding bias.
Without it, a path finds a lamp only by scattering into it by chance; the smaller and
brighter the lamp, the rarer and spikier those hits. With it, emissive triangles are
importance-sampled from a cumulative table and connected with a shadow ray, as the
environment map is. It is on by default:

```diffstatic {data-lang=kotlin}
tracer.emitterSampling = true // the default; false finds lamps by BSDF sampling only
println("${tracer.emitterCount} emissive triangles are sampled directly")
```

A table over the scene's emissive triangles is built on the CPU and uploaded beside
the environment's, weighted by emitted power: triangle area times emitted luminance,
doubled when both faces radiate. At every non-delta surface interaction the
integrator sends a second shadow ray, toward a point sampled uniformly over a
triangle drawn from that table, and weights the result against what a BSDF sample
would have been worth in the same direction. The emission a BSDF sample *does* find
carries the reciprocal weight. The two strategies therefore compose instead of
double-counting, and the result is the same image, reached sooner.

Both of these are 256 samples per pixel at 480 × 360, three bounces, two lamps of
0.64 and 0.12 square units in a black environment. They are one flag apart:

![Two small lamps over a sphere on a floor, rendered without emitter sampling: a dense blizzard of black and white speckle over every lit surface, with the sphere and its shadow barely legible](assets/path_tracing/emitter_off.png)

![The same scene and sample count with emitter sampling on: clean diffuse surfaces, a soft shadow under the sphere, a cool tint on its right side from the smaller lamp](assets/path_tracing/emitter_on.png)

??? aside "How much emitter sampling helps on this scene"
    `PathTraceEmitterGpuSmoke` measures the difference on real GPU readback. Over
    the 6,746 lit pixels of a 96 × 72 render of the same scene — luminance between 0.004
    and 6, which excludes the black background and the directly visible lamps — at an
    equal 257 samples per pixel:

    | Emitter sampling | RMSE against a 65,536-sample reference | Ratio |
    | --- | ---: | ---: |
    | off | 0.13534 | |
    | on | 0.00389 | **34.8×** |

    The ratio depends on the scene: a larger lamp, or any environment light, lowers it.
    The check asserts a floor of 28×.

    Both converge to the same image. That is checked against the environment path: a sphere inside a
    uniformly emissive cube, at one bounce, is the identical integral as the same sphere
    under a constant unit environment map, and the two agree to within a pixel-level
    residual that shrinks as the reference budget grows. The agreement figures are in
    `dev_docs/PATH_TRACING_MEASUREMENTS.md`.

The extra shadow ray costs one traversal per surface interaction. A scene with no
emissive triangle is bit-for-bit identical with the control on or off.

Each emissive triangle is weighted by its area times its emitted brightness: the emission factor, times the mean of its emission texture when it has one. A glowing picture on a flat panel is [sampled by what it shows](#light-a-scene-with-a-film). Three things are excluded from the table, and in each case the consequence is
that emission from them is found by BSDF sampling alone, exactly as before:

- **Emitters behind stochastic alpha coverage** (`AlphaMode.MASK` or `BLEND`). The
  two strategies would otherwise disagree about whether the emitter is there at all.
- **Emissive glass.** Transmissive materials are shaded on the dielectric path.
- **Zero-area triangles**, which cannot be sampled by area at all.

`maxBounces` is a path length limit, and a shadow ray reaches one segment past it: the connection from the
last path vertex to a light is a scattering event that a BSDF hit would have needed
another bounce to make. So `emitterSampling = true` at three bounces transports what
`false` transports at four. That is more light for the same budget, not a brightness
bug — but a strict A/B of the two flags at equal `maxBounces` shows the deeper
setting slightly brighter, and on this scene that difference is 1.9% of the image.

## Light a scene with a film

A screen in the scene can be its only lamp, and what it shows can change on every frame.
Here five rabbits watch Annabelle Whitford's serpentine dance, and the room takes its colour from
her dress:

<video controls loop muted playsinline preload="metadata" aria-label="A dark room with five rabbit figures on a glossy floor, facing a large screen. A dancer in a billowing dress moves on the screen, and her changing colours light the wall, floor and figures. Fine lines divide the screen into rectangles, smallest over the dancer.">
  <source src="assets/path_tracing/film_room.mp4" type="video/mp4">
</video>

`scene.screen` adds the screen and returns something you can show pictures on. Name its corners as
a viewer in front of it sees them, and give the size in pixels of the pictures it will show:

```diffstatic {data-lang=kotlin}
val screen = scene.screen(
    bottomLeft = Vector3f(-3.2f, 0.6f, -2.9f),
    bottomRight = Vector3f(3.2f, 0.6f, -2.9f),
    topRight = Vector3f(3.2f, 5.4f, -2.9f),
    topLeft = Vector3f(-3.2f, 5.4f, -2.9f),
    width = 480,
    height = 360,
    brightness = 6f, // radiance of a white pixel
)
```

Then show it pictures, before or after the tracer is built. `videoFrames` reads them from a file:

```diffstatic {data-lang=kotlin}
import afield.media.video.videoFrames

for (picture in videoFrames("python/fieldcv/samples/annabelle_serpentine_dance.mp4", width = 480, fps = 10.0)) {
    screen.show(picture)
    delay(100)
}
```

`show` takes any `Img` of the right size, from any thread, and the tracer uses the newest one on its next
frame. The camera, the geometry and the other materials stay as they were. Only the front of a screen
glows, and from behind it is not there at all.

Load the starting point
[`path_tracing_film`](agent_transcripts.md#path_tracing_film) for the whole room. It traces 640 × 400
at one sample per pixel per frame, so it is grainier live than in the clip above:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="film_room" transcript="dev_docs/agents/transcripts/path_tracing_film.yaml" screenshot="assets/path_tracing/film_live.png" wait="4" timeout="300" native-wait-frames="4" embed=true hidden=true name="path-tracing-film-live" max-width=1120 alt="One live frame of the same room: the dancer on the screen divided by fine lines, the rabbits and wall lit by her, with a light grain over the wall and floor"}
// The transcript builds the renderer, the room, the projector and the leaves box, and launches each in turn.
```

### Keep the light steady between pictures

Each new picture changes the light everywhere, so by default the tracer throws away its samples and starts
again. At one sample per frame that is noisy. `lightHistory` keeps some of them:

```diffstatic {data-lang=kotlin}
tracer.lightHistory = 16 // blend the light over about this many samples; 0 starts again
```

The room then trails the film by about that many samples, which reads as a soft fade. The screen
itself never blends, so the film stays sharp. Reflections of it on glossy surfaces do blend. Showing the same picture again changes
nothing, so a paused film carries on converging.

### Where the light samples go

Most of a film frame is dark, so a light sample sent to a random point on the screen is usually
wasted. The tracer cuts each picture into at most 4,000 rectangles, large where it is even and small
where it is busy, and sends light samples to each in proportion to how much it glows. Draw them over the picture
with `leafOverlay`:

```diffstatic {data-lang=kotlin}
tracer.leafOverlay = 0.6f // brightness of the lines; 0 hides them
println("${screen.leaves.count} pieces, ready in ${screen.prepareMillis} ms")
```

The method is LeafAlias, by Jose Aguerre:
[*LeafAlias*, arXiv 2612.25379](https://arxiv.org/abs/2612.25379). It works on any glowing material with an
`emissionTexture`, including one from a glTF file. It is on by default, and `tracer.textureEmitterSampling = false` goes back to
choosing a random point on each triangle.

It helps most when the light in a picture is in a small part of it. These two rooms are lit by a title card, thin white
handwriting on black. Both have had 16 samples per pixel. The first aims at the screen's triangles:

```diffstatic_runner {data-lang=kotlin screenshot="assets/path_tracing/film_by_triangle.png" capture="native-window" graphics-context=true execution="launch" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="film_by_triangle done" embed=true hidden=true timeout="180" name="path-tracing-film-by-triangle" max-width=1200 alt="A white ball and a gold ball beside a screen of white handwriting, after 16 samples aimed at random points on the screen: heavy grain over the floor, wall and balls"}
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera
import afield.media.video.videoFrames

val scene = PathTraceScene()
val ground = scene.material(PathTraceMaterial.plastic(0.6f, 0.6f, 0.6f, 0.4f))
val white = scene.material(PathTraceMaterial.diffuse(0.75f, 0.75f, 0.75f))
val gold = scene.material(PathTraceMaterial.metal(0.95f, 0.70f, 0.32f, 0.35f))
scene.quad(Vector3f(-6f, 0f, -3f), Vector3f(-6f, 0f, 6f), Vector3f(6f, 0f, 6f), Vector3f(6f, 0f, -3f), ground)
scene.quad(Vector3f(-3.6f, 0f, 6f), Vector3f(-3.6f, 0f, -3f), Vector3f(-3.6f, 5f, -3f), Vector3f(-3.6f, 5f, 6f), white)
scene.sphere(Vector3f(-1.7f, 0.8f, -0.8f), 0.8f, white, 64, 32)
scene.sphere(Vector3f(1.5f, 0.7f, -0.6f), 0.7f, gold, 64, 32)
val screen = scene.screen(
    Vector3f(-2.4f, 0.5f, -2.9f),
    Vector3f(2.4f, 0.5f, -2.9f),
    Vector3f(2.4f, 4.1f, -2.9f),
    Vector3f(-2.4f, 4.1f, -2.9f),
    width = 480,
    height = 360,
    brightness = 40f,
)

// The opening title of Ballet mécanique: thin white handwriting on black.
val title = "python/fieldcv/samples/ballet_mecanique_swing.mp4"
screen.show(videoFrames(title, width = 480, start = 1.0).first())

val camera = Camera(renderer).also {
    it.at.set(1.6f, 1.7f, 5.4f)
    it.target.set(-0.3f, 1.5f, -1f)
    it.p.fov = 0.85
}
val tracer =
    PathTracingRenderer(renderer, scene, PathTraceEnvironment.constant(0f), 960, 600, camera, name = "film-compare")
tracer.maxBounces = 3
tracer.showEnvironment = false
tracer.background = Vector4f(0f, 0f, 0f, 1f)
tracer.textureEmitterSampling = false
tracer.install()
tracer.blitToScreen()
frames {
    while (tracer.samples < 16) frame()
    tracer.paused = true
    println("film_by_triangle done at ${tracer.samples} samples")
}
```

The second aims at the handwriting:

```diffstatic_runner {data-lang=kotlin screenshot="assets/path_tracing/film_by_leaf.png" capture="native-window" graphics-context=true execution="launch" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="film_by_leaf done" embed=true hidden=true timeout="180" name="path-tracing-film-by-leaf" max-width=1200 alt="The same scene and sample count with samples aimed at the bright pieces of the picture: the floor, wall and balls are much smoother"}
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera
import afield.media.video.videoFrames

val scene = PathTraceScene()
val ground = scene.material(PathTraceMaterial.plastic(0.6f, 0.6f, 0.6f, 0.4f))
val white = scene.material(PathTraceMaterial.diffuse(0.75f, 0.75f, 0.75f))
val gold = scene.material(PathTraceMaterial.metal(0.95f, 0.70f, 0.32f, 0.35f))
scene.quad(Vector3f(-6f, 0f, -3f), Vector3f(-6f, 0f, 6f), Vector3f(6f, 0f, 6f), Vector3f(6f, 0f, -3f), ground)
scene.quad(Vector3f(-3.6f, 0f, 6f), Vector3f(-3.6f, 0f, -3f), Vector3f(-3.6f, 5f, -3f), Vector3f(-3.6f, 5f, 6f), white)
scene.sphere(Vector3f(-1.7f, 0.8f, -0.8f), 0.8f, white, 64, 32)
scene.sphere(Vector3f(1.5f, 0.7f, -0.6f), 0.7f, gold, 64, 32)
val screen = scene.screen(
    Vector3f(-2.4f, 0.5f, -2.9f),
    Vector3f(2.4f, 0.5f, -2.9f),
    Vector3f(2.4f, 4.1f, -2.9f),
    Vector3f(-2.4f, 4.1f, -2.9f),
    width = 480,
    height = 360,
    brightness = 40f,
)

// The opening title of Ballet mécanique: thin white handwriting on black.
val title = "python/fieldcv/samples/ballet_mecanique_swing.mp4"
screen.show(videoFrames(title, width = 480, start = 1.0).first())

val camera = Camera(renderer).also {
    it.at.set(1.6f, 1.7f, 5.4f)
    it.target.set(-0.3f, 1.5f, -1f)
    it.p.fov = 0.85
}
val tracer =
    PathTracingRenderer(renderer, scene, PathTraceEnvironment.constant(0f), 960, 600, camera, name = "film-compare")
tracer.maxBounces = 3
tracer.showEnvironment = false
tracer.background = Vector4f(0f, 0f, 0f, 1f)
tracer.textureEmitterSampling = true
tracer.install()
tracer.blitToScreen()
frames {
    while (tracer.samples < 16) frame()
    tracer.paused = true
    println("film_by_leaf done at ${tracer.samples} samples")
}
```

How much it helps depends on the picture. This is the error left at 64 samples per pixel, in one small room lit by
each picture in turn:

| Picture | Aimed at triangles | Aimed at the picture | Error divided by |
| --- | ---: | ---: | ---: |
| Serpentine dance, one frame | 0.0160 | 0.0085 | 1.9 |
| Handwritten title card | 0.0063 | 0.0027 | 2.3 |
| One small bright spot | 0.0411 | 0.0029 | 14 |
| Even white | 0.0365 | 0.0373 | 1.0 |

An evenly lit picture gains nothing. A film frame gets roughly half the error, which would otherwise take between
two and three times the samples.

On an Apple M1 Max at 640 × 360 and three bounces, a sample takes 17.1 ms aimed at the picture and 16.6 ms aimed
at triangles. Cutting up a 480 × 360 picture takes about 6 ms, on the thread that calls `show`.

Some panels cannot be cut up this way: a triangle that shows more than one copy of the picture, a panel
built from more than 64 triangles, and one that shows less than half of its picture. Those are sampled by
triangle, as before, and the image converges to the same result.

??? aside "How the clip and the numbers were made"
    The clip is `dev_docs/agents/transcripts/docs_capture/path_tracing_film_save.yaml`. It holds each
    picture until the tracer has 96 samples per pixel, with `lightHistory = 0`, saves the
    presented window, and plays the results back at the film's own speed, 12 pictures a second. The
    live picture under it is a single frame of the starting point as it runs.

    The errors are RMSE against a 32,768-sample render, over the lit pixels of a 96 × 72 image (3,493
    to 4,332 of them), three bounces, on an Apple M1 Max. The times are medians of
    five runs, and of 90 film frames, on a machine with other work on it. `RayTracingGpuAudit --stage=picture-sweep` prints them all.
    `EmissionLeavesTest` checks that every point brighter than a billionth of the picture's mean can be
    chosen. It first asked for every point brighter than zero, and rounding in the tables loses points
    around 1e-21; those are still found by chance bounces, at full weight.

    The film is *Annabelle Serpentine Dance*, by W. K. L. Dickson and William Heise for Edison, 1895, tinted by
    hand, from [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Serpentine_Dance_(1895)_-_yt.webm).
    The title card is from *Ballet mécanique*, by Fernand Léger and Dudley Murphy, 1924. The method and the
    full measurements are in `dev_docs/emitter_sampling.md`.

## Denoising a still

A few dozen samples per pixel give the right picture with grain on top. `OidnComputeDenoiser`
removes the grain once, when the tracer reaches a sample count you choose. It runs Intel's
[Open Image Denoise](https://www.openimagedenoise.org) network as Field compute shaders on any
Vulkan GPU. No native library is involved, and the weights ship with Field.

Add it after installing the tracer from the material study above:

```diffstatic {data-lang=kotlin}
import afield.media.reconstruction.OidnComputeDenoiser

val denoiser = OidnComputeDenoiser(tracer).install()
denoiser.denoiseAt = 32 // samples per pixel; 0 waits for denoiser.request()
```

When the tracer reaches 32 samples, the denoiser runs once. From then on, `tracer.output` and
`blitToScreen()` show the denoised image. Tracing carries on underneath. Moving the camera, or
anything else that resets accumulation, brings back the live progressive image. The next time the
count reaches 32, the denoiser runs again. Set `denoiser.show = false` to keep the progressive
image on screen. `denoiser.denoisedSamples` and `denoiser.current` say what the snapshot holds.
Rerunning the box replaces the previous denoiser.

The network sees more than the noisy colour. It also reads each pixel's albedo and normal at the
first hit, averaged over the same jittered samples. That is how it keeps texture, edges and
reflections while it smooths the noise.

![Crops at 8, 32 and 128 samples per pixel (rows). Columns: the tracer's accumulated image, Field's denoised image, native Open Image Denoise on the same inputs, and a 1024-sample reference](assets/path_tracing/denoise/crops.jpg)

At 8 samples the denoised image is already free of grain. It is also free of the bright specks on
the red sphere that 1024 samples still show. The denoiser only ever sees the samples it is given,
though. At very low counts it smooths a glossy coat's fine detail along with the noise.

| Samples | Accumulated | Denoised | Native Open Image Denoise |
| ---: | ---: | ---: | ---: |
| 8 | 29.5 dB | 38.1 dB | 38.1 dB |
| 32 | 30.8 dB | 38.5 dB | 38.5 dB |
| 128 | 33.3 dB | 38.7 dB | 38.7 dB |

PSNR is against a 1024-sample reference, on display values. Field's output and native Open Image
Denoise differ by about 1/40 of one 8-bit level.

| GPU, 1920 × 1080 | One denoise | Scratch memory |
| --- | ---: | ---: |
| NVIDIA RTX 4090, cooperative matrices (tensor cores) | 5.3 ms | 1.1 GB |
| NVIDIA RTX 4090, portable kernels | 16 ms | 870 MB |
| Apple M1 Max, KosmicKrisp | 0.7 s | 870 MB |

On Linux with an NVIDIA GPU, Intel's native Open Image Denoise can also denoise the tracer's
buffers in place on CUDA, in 7 ms at this size: see
[CUDA Beside the Renderer](cuda.md#native-open-image-denoise-on-cuda).

The denoiser uses `VK_KHR_cooperative_matrix` when the device has it. `denoiser.cooperativeMatrix`
says which path it took. Tracing slows only on the frame that runs the denoise, plus a small pass
each frame that averages the albedo and normal.

!!! note "Opaque scenes"
    The denoiser reads the same per-pixel guides as [Ray Reconstruction](path_traced_reconstruction.md),
    so it shares that adapter's limits: opaque materials and a pinhole camera, without fog or a
    medium. Constructing it on a scene with glass fails with a message saying so.

??? aside "How the figure and numbers were made"

    `OidnComputeSpike` traces this scene at 1920 × 1080, denoises it on the GPU at each sample
    count, and runs native Open Image Denoise 2.5.1 on the CPU over the identical colour, albedo and
    normal. The figure is that harness's output, not a runner capture. On the RTX 4090 native
    Open Image Denoise on CUDA takes 6.5 ms at its default quality, so Field's path is slightly faster there. The network topology, weight
    format and transfer curve follow Open Image Denoise and
    [oidn-webgpu](https://github.com/pissang/oidn-webgpu). The kernels, the timing method and what
    is left are in
    [OIDN_COMPUTE_PORT.md](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/lighting/OIDN_COMPUTE_PORT.md).

### Denoising any image

We can use the same denoiser on a raster render. Stochastic transparency, dithered fades and
jittered samples can all leave grain behind. The denoiser takes a linear-colour image, plus albedo
and normal guides when you have them.
`OidnImageSource` holds such an image. Fill it from a render target, an 8-bit `BufferedImage` or
your own linear pixels with `upload`, and hand it to `OidnComputeDenoiser`.

The [oidn_raster_particles](agent_transcripts.md#oidn_raster_particles) starting point draws 3,000
soft particles into a 640 × 360 float render target, `particleImage`, with stochastic
transparency: each fragment is kept with probability equal to the particle's opacity there and
drawn opaque. The box below it copies that target into an image source and denoises it once:

```diffstatic_runner {data-lang=kotlin screenshot="assets/path_tracing/denoise/raster_particles.png" capture="box" open-outputs="true" embed=true timeout="300" padding="12" name="oidn-raster-particles" alt="A spiral of particles drawn with stochastic transparency: grainy on the left, and smooth after Open Image Denoise on the right" macro-file="../../dev_docs/agents/transcripts/oidn_raster_particles.yaml" capture-box="oidn_raster_denoise"}
:::static
import afield.media.image.util.PngEncoder
import afield.media.reconstruction.OidnComputeDenoiser
import afield.media.reconstruction.OidnImageSource

// Copy the particle render into an image source and denoise it once, with flat guides.
val image = OidnImageSource(renderer, 640, 360).upload(particleImage)
val denoiser = OidnComputeDenoiser(image)
val denoised = denoiser.denoiseImage()
val noisy = denoiser.read(image.radiance)

// The middle 400 columns of each, noisy on the left and denoised on the right, as sRGB.
fun srgb(x: Float) =
    (255 * (if (x <= 0.0031308f) 12.92f * x else 1.055f * x.pow(1 / 2.4f) - 0.055f)).toInt().coerceIn(0, 255)
val pixels =
    IntArray(800 * 360) { k ->
        val x = k % 800
        val y = k / 800
        val src = if (x < 400) noisy else denoised
        val i = (y * 640 + 120 + x % 400) * 4
        (255 shl 24) or (srgb(src[i]) shl 16) or (srgb(src[i + 1]) shl 8) or srgb(src[i + 2])
    }
display("main", PngEncoder.encode(pixels, 800, 360))
println("denoised ${image.width} x ${image.height} in ${denoiser.lastDenoiseMs.f0} ms")
denoiser.close()
image.close()
```

`denoiseImage()` runs the network now, blocking, and returns the denoised pixels; it is meant for a
box or a script, not for code inside a frame. Each pass is its own submit, so a 4K image does not
trip the macOS GPU watchdog. To keep up with a live render instead, `install()` the denoiser and
upload each new frame: it then runs once after every upload and leaves the result in
`denoiser.output`, a render target you can sample or draw.

An image source has no guides of its own. They start flat, albedo 1 and normal facing the camera,
which tells the network nothing about what is texture, so it smooths everything that looks like
noise. `denoiser.setGuides(albedo, normal)` takes real ones if your renderer can write them; pass
the image itself as albedo, though, and fine strokes are smoothed more, not less. On a clean raster
image without grain the denoiser changes almost nothing apart from the finest pixel-wide lines.

## Current limits

This is a basic static-scene renderer: only a [picture on a screen](#light-a-scene-with-a-film) can change while it
runs. It does not yet include heterogeneous scattering volumes,
nested dielectric media, deformation/refitting, motion blur, per-frame spatial denoising (the
denoiser above cleans a still) or an OpenXR stereo pass. Emissive triangles are importance-sampled by area and power (see
above), but there is no spatial or directional light hierarchy, so a scene with
thousands of small lamps still spends most of its shadow rays on lamps that cannot
reach the shading point.
The intended interactive resolution is a workload choice, not a frame-rate guarantee.

## Getting pixels back out

You can run the GPU checks against your own machine — they cover readback colours, material
placement, image orientation, accumulation resets, white-furnace energy, glTF textures and
transforms, the glass models, and the clamp. `dev_docs/PATH_TRACING_MEASUREMENTS.md` says what each
one covers. The standalone `RayTracingGpuAudit` also runs camera, temporal, fog and ray-pipeline
checks; `--all` adds the statistical emitter/medium suites and a GPU timing sweep. Its report
records the actual device and enabled backends. From a launched renderer child:

```diffstatic {data-lang=kotlin}
val r = renderer
val verify: suspend () -> Unit = { PathTraceGpuSmoke.run(r) }
start(verify)
```

`tracer.readLinear()` returns the actual GPU RGBA accumulation buffer as floats;
alpha holds primary visibility coverage. RGB is premultiplied by alpha; `samples`
reports the sample count. Glass hits have coverage one, including their traced
refraction; this alpha is not a transmission matte. Call it outside frame recording on Field's render thread.
It waits for GPU readback and is intended for export and checks, not the frame loop.
Create/install/close on that same thread, as with other Field 4 resources.
`close()` detaches the passes immediately and defers destruction until in-flight
frames have retired.

The reflection model follows the standard
[GGX microfacet formulation](https://www.pbr-book.org/4ed/Reflection_Models/Roughness_Using_Microfacet_Theory).
The glass model follows the
[dielectric BSDF formulation](https://pbr-book.org/4ed/Reflection_Models/Dielectric_BSDF).
The optional traversal uses the
[Khronos ray-query interface](https://github.com/KhronosGroup/GLSL/blob/main/extensions/ext/GLSL_EXT_ray_query.txt).

## What a frame costs

On an **RTX 4090 with Vulkan ray queries**, the three-sphere scene takes **1.44 ms at
1280 × 720**, one sample per frame and five bounces. On the same GPU, the software BVH
path takes 14.09 ms. These are GPU tracing times; scene construction, readback and
presentation are outside the interval.

| Resolution | Samples/frame | Ray query median / p95 | Software BVH median / p95 |
| --- | ---: | ---: | ---: |
| 640 × 360 | 1 | 0.344 / 0.368 ms | 6.253 / 6.620 ms |
| 640 × 360 | 4 | 1.584 / 1.637 ms | 18.029 / 20.957 ms |
| 1280 × 720 | 1 | 1.444 / 1.499 ms | 14.094 / 14.508 ms |
| 1280 × 720 | 4 | 4.979 / 5.159 ms | 19.342 / 19.881 ms |

Measured on Linux, NVIDIA 610.43.02, 24 September 2026: 6,626 triangles, a unit environment,
32 warm-up frames and 256 measured dispatches per setting, without denoising. `AUTO`
selects `RAY_QUERY` when its required features are enabled; the tracer's live summary
reports which backend it actually selected. More geometry, glass and longer paths change
the cost, so measure your own scene before choosing its sample budget.

For comparison, earlier Apple M1 Max / MoltenVK measurements at 640 × 360 and one sample
per frame were about 4.3 ms for the opaque scene and 10 ms for the ten-bounce glass study.
Those are different hardware and traversal paths, not a like-for-like GPU comparison.

`indirectClamp = 10f` is the cheapest thing you can do about caustic specks. On the sunset material
study it took a patch from twenty strong specks to none, for about 0.14% off the patch's mean
radiance — bias you can measure but not see. Sampling improvements alone do not remove those
outliers, which is why the clamp exists.

`dev_docs/PATH_TRACING_MEASUREMENTS.md` has the per-setting speck counts, the white-furnace and
slab-transmission agreement, and the sample counts and warmup behind the two timings.

## Reading a running tracer

`print(tracer.h)`, or letting a box's output be the tracer itself, gives a nine-row
summary of what it is doing:

```diffstatic {data-lang=text}
PathTracingRenderer 'path-tracer'  COMPUTE_BVH · software BVH traversal

image        640×360 · 6626 triangles
samples      950 spp in generation 2 · 112.4 spp/s
last reset   integrator reloaded
camera       (3.5, 2.4, 7.5) → (0, 0.65, 0) d=8.459
up           declared (0, 1, 0) ≠ effective (-0.087, 0.978, -0.187) (11.94° apart)
paths        5 bounces · 1 spp/frame · jitter 1
recorded     950 points over 8.5 s · 0 resets

21 tuning properties, the camera basis and the convergence log are in .h2
```

Rows at their default are dropped rather than shown as zeros, so a plain tracer is five
rows and each of the five optional groups — a non-agreeing up, a lens, temporal reuse,
fog, an attached convergence log — adds one. Ten is the ceiling.

**`up` is the part of `camera.up` perpendicular to the view direction**, normalised: the
same up the raster camera's `lookAt` builds its image with. A camera that looks up or down
with the default up of (0, 1, 0), as the material study's does, has an effective up that
differs from the declared one, here by 11.94°, and the row says by how much. Both renderers
use the effective up, so their images agree. The row appears only when the two differ.

`samples` counts within a **generation**, and `resetGeneration` counts the generations.
Two sample counts are comparable only if the generation between them has not advanced;
`lastResetReason` says what ended the previous one — `property edit`, `camera motion`,
`focus or lens edit`, `Sobol sequence exhausted`, `shader reloaded`, `integrator
reloaded` or `first frame`.

`tracer.h2` is the drill-down: the same values grouped into `image`, `convergence`,
`camera`, `tuning` and `objects` rather than flat, with the derived camera basis beside
them and the `renderer`, `camera`, `output` and `materialModule` sub-objects still
expandable onto their own renderings.

### Recording convergence

```diffstatic {data-lang=kotlin}
val log = tracer.recordConvergence()
// … later, from any box that can see the tracer
showConvergence(log)
```

The tracer appends `(wall time, samples)` to an attached log from inside its own `render`,
so recording costs no frames and sees resets that sampling `samples` at frame boundaries
would miss — a camera being dragged resets accumulation on *every* frame it moves.

`showConvergence` is one call to `showSignals`, so it is the ordinary dark-mode Plotly line
plot: samples against wall seconds, with a full-height dashed rule at each reset carrying
its reason into the legend. Consecutive resets with the same reason collapse to the first
of the run, or a ten-second camera drag would contribute six hundred identical rules.

Memory is bounded. At `maxPoints` the log drops every other point and doubles its sampling
stride, so a run of any length keeps the shape of its curve in fixed memory at halving
resolution. `points` is what is retained, `framesPerPoint` is the current stride.

## Replacing the integrator on a running tracer

`pathTracingHere` above puts the **material function** in a box's editable `compute`
property. To replace the **integrator** — `trace.comp` itself — on a tracer that is
already rendering:

```diffstatic {data-lang=kotlin}
// The packaged integrator, with this device's HARDWARE_QUERY define already applied.
val directOnly = tracer.integratorSource().replace("return vec4(radiance+indirect,1);", "return vec4(radiance,1);")

println(tracer.reloadIntegrator(directOnly))

// integrator reloaded (30326 chars); accumulation restarts, camera and scene preserved
```

The material study at the top of this page, after the swap:

```diffstatic_runner {capture-profile="linux-nvidia" data-lang=kotlin screenshot="assets/path_tracing/direct_only.png" capture="native-window" graphics-context=true execution="launch" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="direct_only done" embed=true hidden=true timeout="180" name="path-tracing-direct-only" alt="The material study after swapping in the direct-only integrator: spheres and floor lit only by the first environment bounce, with darker shadows and no inter-reflection"}
import afield.graphics.scene.fabricated.*

val tracer = PathTraceDemo.install(
    renderer,
    width = 1280,
    height = 720,
    environmentPath = "public/docs/assets/fabricate_demo/venice_sunset_1k.exr",
)
tracer.samplesPerFrame = 1
tracer.maxBounces = 5
tracer.exposure = 1.5f
tracer.indirectClamp = 10f
tracer.blitToScreen()
val directOnly = tracer.integratorSource().replace("return vec4(radiance+indirect,1);", "return vec4(radiance,1);")
println(tracer.reloadIntegrator(directOnly))
frames {
    while (tracer.samples < 1024) frame()
    tracer.paused = true
    println("direct_only done")
}
```

The scene, the environment, the accumulation buffers, the camera pose and every tuning
property survive; only the compute pipeline is rebuilt. Swapping the material study to
direct-light-only changes most of its pixels and leaves `camera.at`, `camera.target` and
`camera.up` **bitwise** identical — the measured version of that swap is in
`dev_docs/PATH_TRACING_MEASUREMENTS.md`.

`integratorSource(file)` takes the source from disk instead, which is what you want while
editing `src/jvmMain/resources/afield/four/pathtracing/trace.comp` — the packaged resource
will not reflect your edit until the next build. Either way the backend's `#define
HARDWARE_QUERY` is applied for you, and applied idempotently: source that already carries
one, or lacks one, both come out right for this device.

`reloadIntegrator` reports one of three outcomes, as `ComputeModulePointer.reloadOutcome` does for
any compute module.

| `IntegratorReload.status` | meaning | `ok` | `reloaded` |
| --- | --- | --- | --- |
| `UNCHANGED` | byte-identical to the live pipeline. Nothing rebuilt, nothing reset | `true` | `false` |
| `RELOADED` | a new pipeline is live, the superseded one is queued for release, accumulation restarts | `true` | `true` |
| `FAILED` | it did not compile. **The last working pipeline is still rendering**; `errors` carries the compiler's messages | `false` | `false` |

A failed reload is invisible in the window — the image carries on from where it was — which
is the same guarantee the material-shader path gives.

A successful reload sets `samples` back to 0 at once, so waiting on a sample count afterwards waits
for the new integrator's samples.

The opaque path tracer can also feed [Ray Reconstruction](path_traced_reconstruction.md), with raw and progressive views retained,
or be [denoised once](#denoising-a-still) when it reaches a sample count.

## API reference

Implementation and parameter details for the helpers used above:

- [`PathTraceScene`](reference/renderers.md#pathtracescene-kt-pathtracescene)
- [`PathTraceScene.material`](reference/renderers.md#pathtracescene-kt--pathtracescene--material)
- [`PathTraceScene.sphere`](reference/renderers.md#pathtracescene-kt--pathtracescene--sphere)

- [`PathTraceScene.screen`](reference/renderers.md#pathtracescreen-kt--screen) and
  [`PathTraceScene.liveImage`](reference/renderers.md#pathtracescreen-kt--liveimage)
- [`PathTraceScreen.show`](reference/renderers.md#pathtracescreen-kt--pathtracescreen--show)

- [`PathTraceDemo`](reference/renderers.md#pathtracegpusmoke-kt-pathtracedemo)

- Installing the glass-study scene:
  [`PathTraceGlassDemo`](reference/renderers.md#pathtraceglassdemo-kt-pathtraceglassdemo) —
  [`install`](reference/renderers.md#pathtraceglassdemo-kt--pathtraceglassdemo--install).

## Where to go next

- [Neural particles](neural_particles.md) trains a velocity field with the same `VectorMLP` and runs it in a compute shader.
- [A learned shader function](learned_shader.md) fits a network to a shader's output on the GPU.
- [A Rhino file, path traced](chain_rhino_render.md) loads a `.3dm` model and traces it here, each
  object in its display colour.
- [Path-traced reconstruction](path_traced_reconstruction.md) cleans up a noisy path-traced frame.
- [Denoising a still](#denoising-a-still) cleans up an accumulated image once, on any Vulkan GPU.

- Installing and requesting compute denoising: [`OidnComputeDenoiser`](reference/internal.md#oidncompute-kt-oidncomputedenoiser), [`OidnComputeDenoiser.install`](reference/internal.md#oidncompute-kt--oidncomputedenoiser--install), [`OidnComputeDenoiser.request`](reference/internal.md#oidncompute-kt--oidncomputedenoiser--request).

- Denoising an existing image: [`OidnImageSource`](reference/internal.md#oidncompute-kt-oidnimagesource), [`OidnComputeDenoiser.denoiseImage`](reference/internal.md#oidncompute-kt--oidncomputedenoiser--denoiseimage), [`OidnComputeDenoiser.read`](reference/internal.md#oidncompute-kt--oidncomputedenoiser--read).
