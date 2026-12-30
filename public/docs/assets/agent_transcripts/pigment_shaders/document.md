# Field Document: pigment_shaders

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 7 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. press

<!-- field-box id="pigment_press" index="0" -->

```edn [field-box id="pigment_press" role="properties"]
{"id" "pigment_press" "index" 0 "name" "press" "parents" ["root"] "children" ["pigment_palette"] "properties" {"children" #{#afield/box "pigment_palette"} "parents" #{#afield/box "root"} "name" "press" "_tombstone" false "frame" #afield/rect [40.0 40.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_press_code_.kt" "lines" 8 "characters" 178 "sha256" "16281e2b046e842f037e861f11a4bf89fd6720af6af1a947d5078dd24441db3f"}]}
```

```kotlin [field-property box="pigment_press" name="code" path="pigment_press_code_.kt"]
prop<Window>(window)
prop<Renderer>(renderer)

once.renderer {
    window = Window("Pigments", false, Rect(60.0, 80.0, 900.0, 600.0))
    Renderer(window)
}
start(renderer::run)
```

## 2. palette

<!-- field-box id="pigment_palette" index="1" -->

### Narrative

From `code`

The shaders beneath this box paint with these three. Change them while a sheet is running.

```edn [field-box id="pigment_palette" role="properties"]
{"id" "pigment_palette" "index" 1 "name" "palette" "parents" ["root" "pigment_press"] "children" ["pigment_paper"] "properties" {"children" #{#afield/box "pigment_paper"} "parents" #{#afield/box "root" #afield/box "pigment_press"} "name" "palette" "_tombstone" false "frame" #afield/rect [40.0 150.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_palette_code_.kt" "lines" 48 "characters" 2074 "sha256" "5961fb982b258205be120206a111a4b21a11be85bae2372c44f6e286be3cd761"}]}
```

```kotlin [field-property box="pigment_palette" name="code" path="pigment_palette_code_.kt"]
// The shaders beneath this box paint with these three. Change them while a sheet is running.
prop(palette) = [Watercolors.ultramarine, Watercolors.cadmiumYellow, Watercolors.quinacridoneRose]
prop<ShaderPigments>(paint) = pigmentsHere("paint") { palette }

// How much paint there is, in µg/mm², where a simulation says 1, and how much of it gathers in the paper's hollows.
prop(strength) = 1.0
prop(grain) = 0.25

// The same calculation in Kotlin. Each pigment gets stronger from left to right, then glazes over the next one.
fun swatches() {
    val paper = Vec4(0.97f, 0.95f, 0.91f, 1f)
    val drawn = mutableListOf<FLine>()
    for (row in 0..2) for (column in 0..5) {
        val amounts = DoubleArray(3) { if (it == row) 0.06 * 2.2.pow(column) else 0.0 }
        val under =
            if (column < 3) paper else paint.over(paper, *DoubleArray(3) { if (it == (row + 1) % 3) 0.6 else 0.0 })
        drawn += fline {
            rect(column * 44, row * 30, 42, 28)
            filled = true
            stroked = false
            color = paint.over(under, *amounts)
        }
    }
    lines(drawn, channel = "swatches")
}

fun paintWith(vararg pigments: WaterPigment) {
    palette = pigments.toList()
    swatches()
}

controlGroup("pigments") {
    slider("strength", 0.0, 4.0, step = 0.01, initialValue = strength) { strength = it }
    slider("grain", 0.0, 0.6, step = 0.01, initialValue = grain) { grain = it }
    button("ultramarine, cadmium, rose") { down ->
        if (down) paintWith(Watercolors.ultramarine, Watercolors.cadmiumYellow, Watercolors.quinacridoneRose)
    }
    button("viridian, sienna, ultramarine") { down ->
        if (down) paintWith(Watercolors.viridian, Watercolors.burntSienna, Watercolors.ultramarine)
    }
    button("sumi, sienna, rose") { down ->
        if (down) paintWith(Watercolors.sumi, Watercolors.burntSienna, Watercolors.quinacridoneRose)
    }
    colorPicker("my own first pigment", Vector4f(0.1f, 0.45f, 0.5f, 1f)) {
        paintWith(WaterPigment.of("mine", Vec4(it)), palette[1], palette[2])
    }
}
swatches()
```

## 3. paper

<!-- field-box id="pigment_paper" index="2" -->

### Narrative

From `code`

The tooth of a sheet of cold-pressed paper 500 mm wide, from the paint engine. Try Paper.Rough.

```edn [field-box id="pigment_paper" role="properties"]
{"id" "pigment_paper" "index" 2 "name" "paper" "parents" ["root" "pigment_palette"] "children" ["pigment_ink" "pigment_slime"] "properties" {"children" #{#afield/box "pigment_ink" #afield/box "pigment_slime"} "parents" #{#afield/box "root" #afield/box "pigment_palette"} "name" "paper" "_tombstone" false "frame" #afield/rect [40.0 900.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_paper_code_.kt" "lines" 13 "characters" 710 "sha256" "159cea5c1207bbd7ed1366a5b7d273a89e6ed31c8f909ccd2c91bf40087c5d39"}]}
```

```kotlin [field-property box="pigment_paper" name="code" path="pigment_paper_code_.kt"]
// The tooth of a sheet of cold-pressed paper 500 mm wide, from the paint engine. Try Paper.Rough.
val pixels = 1800 * 1200
val relief =
    PaintCanvas.paper(1800, aspect = 1.5, paper = Paper.ColdPress, sizeMm = 500.0, seed = 4).use { sheet ->
        sheet.drop(500.0, 330.0, WaterPaint.Clear, volumeMm3 = 1.0)
        sheet.waterMap(WaterMap.Relief)!!
    }
val mean = relief.average()
val deviation = sqrt(relief.sumOf { (it - mean).pow(2) } / pixels)

// How many standard deviations each pixel stands above the middle of the sheet.
prop<FrameBufferGroup>(tooth) = defaultBuffer { size = pixels.floats }.buffer
tooth.mapAndWrite { put(FloatArray(pixels) { ((relief[it] - mean) / deviation).toFloat() }) }
```

## 4. ink

<!-- field-box id="pigment_ink" index="3" -->

### Narrative

From `code`

Launch this and then ink on paper, or slime and then slime on paper. Two baths of moving water, one ink in each.

```edn [field-box id="pigment_ink" role="properties"]
{"id" "pigment_ink" "index" 3 "name" "ink" "parents" ["root" "pigment_paper"] "children" ["pigment_ink_sheet"] "properties" {"children" #{#afield/box "pigment_ink_sheet"} "parents" #{#afield/box "root" #afield/box "pigment_paper"} "name" "ink" "_tombstone" false "frame" #afield/rect [760.0 150.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_ink_code_.kt" "lines" 26 "characters" 833 "sha256" "118ca72d1a3929352a92ef80563b0108cda1a44a4a76c46ef9d89457f2d36047"}]}
```

```kotlin [field-property box="pigment_ink" name="code" path="pigment_ink_code_.kt"]
// Launch this and then ink on paper, or slime and then slime on paper. Two baths of moving water, one ink in each.
fun bath(named: String, configure: ShaderSmokeSettings.() -> Unit) = ShaderSmokeSystem {
    name = named
    width = 450
    height = 300
    emitterRadius = 13f
    emitterDensity = 0.12f
    densityDecay = 0.0015f
    emitterVelocity = 2f
    buoyancy = 0.03f
    vorticity = 0.35f
    configure()
}.also { renderer.renderList.preTargets[named] = it }

// How much ink there is, in the red channel. The first rises and the second falls.
prop<HasImageView>(rising) = bath("pigment-rising") {
    emitterX = 0.42f
}
prop<HasImageView>(falling) = bath("pigment-falling") {
    emitterX = 0.58f
    emitterY = 0.92f
    emitterVelocity = -2f
    buoyancy = -0.03f
    weight = -0.002f
    emitterSwaySpeed = 0.0085f
}
```

## 5. ink on paper

<!-- field-box id="pigment_ink_sheet" index="4" -->

```edn [field-box id="pigment_ink_sheet" role="properties"]
{"id" "pigment_ink_sheet" "index" 4 "name" "ink on paper" "parents" ["root" "pigment_ink"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pigment_ink"} "name" "ink on paper" "_tombstone" false "frame" #afield/rect [760.0 280.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_ink_sheet_code_.kt" "lines" 11 "characters" 235 "sha256" "7373b54b6c4f5183487fb227a12b6b2c47409dc31d2e6223033f2dc40cf0c320"} {"name" "vertex" "language" "glsl" "path" "pigment_ink_sheet_vertex_.glsl" "lines" 6 "characters" 171 "sha256" "f39c5701c666bbed29df2953c4339e598ae2adcc7ce0a5af2bc0ada47a8ba7e5"} {"name" "fragment" "language" "glsl" "path" "pigment_ink_sheet_fragment_.glsl" "lines" 28 "characters" 1028 "sha256" "01c6b0eb16a986a15d8461d87481613a8097398fd3564b8830b4a7df70bcfe20"}]}
```

```kotlin [field-property box="pigment_ink_sheet" name="code" path="pigment_ink_sheet_code_.kt"]
val sheet = moduleHere {
    depthTest = false
    blend = false
}
val quad = Mesh()
sheet += "quad" to quad
renderer += "sheet" to sheet
quad.tooth = { tooth }
quad.strength = { strength.f }
quad.grain = { grain.f }
quad.set(3, 0) {}
```

```glsl [field-property box="pigment_ink_sheet" name="vertex" path="pigment_ink_sheet_vertex_.glsl"]
#version 450
layout(location = 0) out vec2 uv;
void main() {
    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0, 1);
}
```

```glsl [field-property box="pigment_ink_sheet" name="fragment" path="pigment_ink_sheet_fragment_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;
layout(set = 0, binding = 0) uniform sampler2D rising;
layout(set = 0, binding = 1) uniform sampler2D falling;
layout(std430, buffer_reference) readonly buffer Tooth {
    float v[];
};
layout(push_constant) uniform Push {
    Tooth tooth;
    float strength;
    float grain;
} pc;

#include "pigments/paint"

void main() {
    // Water stands deeper over the paper's hollows, and leaves more paint there.
    ivec2 at = min(ivec2(uv * vec2(1800, 1200)), ivec2(1799, 1199));
    float settled = pc.strength * exp(-pc.grain * pc.tooth.v[at.y * 1800 + at.x]);

    // How much of each ink the water has carried here. One sheet dries before the next is laid over it.
    vec3 light = vec3(0.93, 0.89, 0.8);
    light = paint_over(vec3(0, 0, textureLod(rising, uv, 0).r) * settled, light);
    light = paint_over(vec3(textureLod(falling, uv, 0).r, 0, 0) * settled, light);
    color = vec4(light, 1);
}
```

## 6. slime

<!-- field-box id="pigment_slime" index="5" -->

### Narrative

From `code`

Launch this and then slime on paper. Three kinds of slime mould, each with a pigment of its own.

```edn [field-box id="pigment_slime" role="properties"]
{"id" "pigment_slime" "index" 5 "name" "slime" "parents" ["root" "pigment_paper"] "children" ["pigment_slime_sheet"] "properties" {"children" #{#afield/box "pigment_slime_sheet"} "parents" #{#afield/box "root" #afield/box "pigment_paper"} "name" "slime" "_tombstone" false "frame" #afield/rect [760.0 620.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_slime_code_.kt" "lines" 20 "characters" 766 "sha256" "cd905ab9372879c69bddaeeeb97acb7b8bda873e360783bccd006c349e80aee5"}]}
```

```kotlin [field-property box="pigment_slime" name="code" path="pigment_slime_code_.kt"]
// Launch this and then slime on paper. Three kinds of slime mould, each with a pigment of its own.
val slime = ShaderPhysarumSystem {
    name = "pigment-slime"
    width = 1800
    height = 1200
    agentCount = 900_000
    speciesCount = 3
    repulsion = 0.15f
    sensorDistance = 16f
    jitter = 0.1f
}
slime.trail.settings.halfLifeFrames = vec(14, 14, 14, 14)
slime.installInto(withPreview = false)
prop<HasImageView>(trails) = slime

controlGroup("slime") {
    slider("keep apart", -0.5, 1.0, step = 0.01, initialValue = 0.15) { slime.settings.repulsion = it.f }
    slider("look ahead", 2.0, 40.0, step = 0.5, initialValue = 16.0) { slime.settings.sensorDistance = it.f }
    button("scatter") { down -> if (down) slime.resetAgents(System.nanoTime()) }
}
```

## 7. slime on paper

<!-- field-box id="pigment_slime_sheet" index="6" -->

```edn [field-box id="pigment_slime_sheet" role="properties"]
{"id" "pigment_slime_sheet" "index" 6 "name" "slime on paper" "parents" ["root" "pigment_slime"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pigment_slime"} "name" "slime on paper" "_tombstone" false "frame" #afield/rect [760.0 900.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_slime_sheet_code_.kt" "lines" 11 "characters" 235 "sha256" "7373b54b6c4f5183487fb227a12b6b2c47409dc31d2e6223033f2dc40cf0c320"} {"name" "vertex" "language" "glsl" "path" "pigment_slime_sheet_vertex_.glsl" "lines" 6 "characters" 171 "sha256" "f39c5701c666bbed29df2953c4339e598ae2adcc7ce0a5af2bc0ada47a8ba7e5"} {"name" "fragment" "language" "glsl" "path" "pigment_slime_sheet_fragment_.glsl" "lines" 25 "characters" 839 "sha256" "6f25603d155454b60e9e76513943bee20175bd123330f8848d6581d3478fd4e3"}]}
```

```kotlin [field-property box="pigment_slime_sheet" name="code" path="pigment_slime_sheet_code_.kt"]
val sheet = moduleHere {
    depthTest = false
    blend = false
}
val quad = Mesh()
sheet += "quad" to quad
renderer += "sheet" to sheet
quad.tooth = { tooth }
quad.strength = { strength.f }
quad.grain = { grain.f }
quad.set(3, 0) {}
```

```glsl [field-property box="pigment_slime_sheet" name="vertex" path="pigment_slime_sheet_vertex_.glsl"]
#version 450
layout(location = 0) out vec2 uv;
void main() {
    uv = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(uv * 2.0 - 1.0, 0, 1);
}
```

```glsl [field-property box="pigment_slime_sheet" name="fragment" path="pigment_slime_sheet_fragment_.glsl"]
#version 450
#extension GL_EXT_buffer_reference : require
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;
layout(set = 0, binding = 0) uniform sampler2D trails;
layout(std430, buffer_reference) readonly buffer Tooth {
    float v[];
};
layout(push_constant) uniform Push {
    Tooth tooth;
    float strength;
    float grain;
} pc;

#include "pigments/paint"

void main() {
    // Water stands deeper over the paper's hollows, and leaves more paint there.
    ivec2 at = min(ivec2(uv * vec2(1800, 1200)), ivec2(1799, 1199));
    float settled = pc.strength * exp(-pc.grain * pc.tooth.v[at.y * 1800 + at.x]);

    // One pigment in each channel. Where trails cross, the paint mixes.
    vec3 amounts = 0.05 * textureLod(trails, uv, 0).rgb;
    color = vec4(paint_over(amounts * settled, vec3(0.93, 0.89, 0.8)), 1);
}
```

