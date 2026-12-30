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
{"id" "pigment_palette" "index" 1 "name" "palette" "parents" ["root" "pigment_press"] "children" ["pigment_paper"] "properties" {"children" #{#afield/box "pigment_paper"} "parents" #{#afield/box "root" #afield/box "pigment_press"} "name" "palette" "_tombstone" false "frame" #afield/rect [40.0 150.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_palette_code_.kt" "lines" 71 "characters" 2866 "sha256" "2cb2918bd2397ce6998de06648175d49617e6776d9d092b897ed7ebbe7602ad1"}]}
```

```kotlin [field-property box="pigment_palette" name="code" path="pigment_palette_code_.kt"]
// The shaders beneath this box paint with these three. Change them while a sheet is running.
prop(palette) = [Gouaches.turquoise, Gouaches.naplesYellow, Gouaches.coral]
prop<ShaderPigments>(paint) = pigmentsHere("paint") { palette }

// What they paint on. Gouache is opaque and shows on either; watercolour needs the paper's light behind it.
val black = Vec4(0f, 0f, 0f, 1f)
val paper = Vec4(0.97f, 0.95f, 0.91f, 1f)
prop(ground) = black

// How much paint there is, in µg/mm², where a simulation says 1, and how much of it gathers in the paper's hollows.
prop(strength) = 1.0
prop(grain) = 0.25

// The same calculation in Kotlin. Each pigment gets stronger from left to right, then glazes over the next one.
fun swatches() {
    val drawn = mutableListOf(
        fline {
            rect(-8, -8, 278, 104)
            filled = true
            stroked = false
            color = ground
        },
    )
    for (row in 0..2) for (column in 0..5) {
        val amounts = DoubleArray(3) { if (it == row) 0.06 * 2.2.pow(column) else 0.0 }
        val under =
            if (column < 3) ground else paint.over(ground, *DoubleArray(3) { if (it == (row + 1) % 3) 0.6 else 0.0 })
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

fun paintOn(sheet: Vec4) {
    ground = sheet
    swatches()
}

controlGroup("pigments") {
    button("on black") { down -> if (down) paintOn(black) }
    button("on paper") { down -> if (down) paintOn(paper) }
    slider("strength", 0.0, 4.0, step = 0.01, initialValue = strength) { strength = it }
    slider("grain", 0.0, 0.6, step = 0.01, initialValue = grain) { grain = it }
    button("gouache: turquoise, yellow, coral") { down ->
        if (down) paintWith(Gouaches.turquoise, Gouaches.naplesYellow, Gouaches.coral)
    }
    button("gouache: cerulean, white, orange") { down ->
        if (down) paintWith(Gouaches.cerulean, Gouaches.titaniumWhite, Gouaches.cadmiumOrange)
    }
    button("watercolour: ultramarine, cadmium, rose") { down ->
        if (down) paintWith(Watercolors.ultramarine, Watercolors.cadmiumYellow, Watercolors.quinacridoneRose)
    }
    button("watercolour: viridian, sienna, ultramarine") { down ->
        if (down) paintWith(Watercolors.viridian, Watercolors.burntSienna, Watercolors.ultramarine)
    }
    val offered = Vector4f(0.66f, 0.42f, 0.95f, 1f)
    colorPicker("my own first pigment", offered) {
        // The picker reports the colour it opens with too, and that isn't a choice.
        if (it.distance(offered) > 0.01f) paintWith(Gouaches.of("mine", Vec4(it)), palette[1], palette[2])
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

Launch this and then ink sheet, or slime and then slime sheet. Two baths of moving water, one ink in each.

```edn [field-box id="pigment_ink" role="properties"]
{"id" "pigment_ink" "index" 3 "name" "ink" "parents" ["root" "pigment_paper"] "children" ["pigment_ink_sheet"] "properties" {"children" #{#afield/box "pigment_ink_sheet"} "parents" #{#afield/box "root" #afield/box "pigment_paper"} "name" "ink" "_tombstone" false "frame" #afield/rect [760.0 150.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_ink_code_.kt" "lines" 26 "characters" 820 "sha256" "f7bdd6cca77ed54cf6a9e41b0bfdf64a8aa0184ee11f0b42464dac52e163f01e"}]}
```

```kotlin [field-property box="pigment_ink" name="code" path="pigment_ink_code_.kt"]
// Launch this and then ink sheet, or slime and then slime sheet. Two baths of moving water, one ink in each.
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
}.also { it.installInto(withPreview = false) }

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

## 5. ink sheet

<!-- field-box id="pigment_ink_sheet" index="4" -->

```edn [field-box id="pigment_ink_sheet" role="properties"]
{"id" "pigment_ink_sheet" "index" 4 "name" "ink sheet" "parents" ["root" "pigment_ink"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pigment_ink"} "name" "ink sheet" "_tombstone" false "frame" #afield/rect [760.0 280.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_ink_sheet_code_.kt" "lines" 12 "characters" 260 "sha256" "83a2f6b216a81b9dbae565ae0b5ef7842fe165f4bcf629dd3882b624b770837b"} {"name" "vertex" "language" "glsl" "path" "pigment_ink_sheet_vertex_.glsl" "lines" 6 "characters" 171 "sha256" "f39c5701c666bbed29df2953c4339e598ae2adcc7ce0a5af2bc0ada47a8ba7e5"} {"name" "fragment" "language" "glsl" "path" "pigment_ink_sheet_fragment_.glsl" "lines" 29 "characters" 1053 "sha256" "eca7e94fa27710633b33408955569978d01257112f3a3a2050193b17cc1355dc"}]}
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
quad.ground = { ground }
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
    vec4 ground;
} pc;

#include "pigments/paint"

void main() {
    // Water stands deeper over the paper's hollows, and leaves more paint there.
    ivec2 at = min(ivec2(uv * vec2(1800, 1200)), ivec2(1799, 1199));
    float settled = pc.strength * exp(-pc.grain * pc.tooth.v[at.y * 1800 + at.x]);

    // How much of each ink the water has carried here. One sheet dries before the next is laid over it.
    vec3 light = pow(pc.ground.rgb, vec3(2.2));
    light = paint_over(vec3(0, 0, textureLod(rising, uv, 0).r) * settled, light);
    light = paint_over(vec3(textureLod(falling, uv, 0).r, 0, 0) * settled, light);
    color = vec4(light, 1);
}
```

## 6. slime

<!-- field-box id="pigment_slime" index="5" -->

### Narrative

From `code`

Launch this and then slime sheet. Three kinds of slime mould, each with a pigment of its own.

```edn [field-box id="pigment_slime" role="properties"]
{"id" "pigment_slime" "index" 5 "name" "slime" "parents" ["root" "pigment_paper"] "children" ["pigment_slime_sheet"] "properties" {"children" #{#afield/box "pigment_slime_sheet"} "parents" #{#afield/box "root" #afield/box "pigment_paper"} "name" "slime" "_tombstone" false "frame" #afield/rect [760.0 620.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_slime_code_.kt" "lines" 20 "characters" 763 "sha256" "3f9ea5ba11f8b3cc4ea784bc1a649cc09fe7593c288c3f7de9ea051ba8a12ef6"}]}
```

```kotlin [field-property box="pigment_slime" name="code" path="pigment_slime_code_.kt"]
// Launch this and then slime sheet. Three kinds of slime mould, each with a pigment of its own.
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

## 7. slime sheet

<!-- field-box id="pigment_slime_sheet" index="6" -->

```edn [field-box id="pigment_slime_sheet" role="properties"]
{"id" "pigment_slime_sheet" "index" 6 "name" "slime sheet" "parents" ["root" "pigment_slime"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pigment_slime"} "name" "slime sheet" "_tombstone" false "frame" #afield/rect [760.0 900.0 210.0 68.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pigment_slime_sheet_code_.kt" "lines" 12 "characters" 260 "sha256" "83a2f6b216a81b9dbae565ae0b5ef7842fe165f4bcf629dd3882b624b770837b"} {"name" "vertex" "language" "glsl" "path" "pigment_slime_sheet_vertex_.glsl" "lines" 6 "characters" 171 "sha256" "f39c5701c666bbed29df2953c4339e598ae2adcc7ce0a5af2bc0ada47a8ba7e5"} {"name" "fragment" "language" "glsl" "path" "pigment_slime_sheet_fragment_.glsl" "lines" 26 "characters" 864 "sha256" "0cc25d866f3261e7fd021c3cffcff542f41d851ffe0d05340d5fc4b6246f8a59"}]}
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
quad.ground = { ground }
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
    vec4 ground;
} pc;

#include "pigments/paint"

void main() {
    // Water stands deeper over the paper's hollows, and leaves more paint there.
    ivec2 at = min(ivec2(uv * vec2(1800, 1200)), ivec2(1799, 1199));
    float settled = pc.strength * exp(-pc.grain * pc.tooth.v[at.y * 1800 + at.x]);

    // One pigment in each channel. Where trails cross, the paint mixes.
    vec3 amounts = 0.05 * textureLod(trails, uv, 0).rgb;
    color = vec4(paint_over(amounts * settled, pow(pc.ground.rgb, vec3(2.2))), 1);
}
```

