---
id: shaders-in-properties
checks: [raw-shader-property, bind-push-constant, uint-push-lambda, fullscreen-triangle]
see: [renderer-in-scope, share-a-value]
---
# Keep GLSL in the box's shader properties

A box has `vertex`, `fragment`, `compute`, `task` and `mesh` properties, each with its own editor.
`moduleHere()` compiles them, and **Reload Shader** swaps in an edit while the drawing runs. GLSL inside
a Kotlin string loses both the editor and the reload.

```glsl
// the box's `vertex` property
#version 450
layout(location = 0) in vec3 pos;
layout(push_constant) uniform Push {
    float turn; // radians, anticlockwise
} pc;

void main() {
    float c = cos(pc.turn), s = sin(pc.turn);
    gl_Position = vec4(mat2(c, s, -s, c) * pos.xy, 0, 1);
}
```
```glsl
// the box's `fragment` property
#version 450
layout(location = 0) out vec4 color;

void main() { color = vec4(1, 0.6, 0.3, 1); }
```
```kotlin
val module = moduleHere()
val m = Mesh()
module += m named "triangle"
renderer += module

m.turn = { AnimationClock.nowSeconds().toFloat() }

m.set(3, 1) {
    pos.add(-0.5, -0.5, 0, 0.5, -0.5, 0, 0, 0.5, 0)
    tri.add(0, 1, 2)
}
```

**Names come from the shader.** Field reads the GLSL and gives the mesh a member for each vertex input
(`pos`) and push constant (`turn`). Assign a lambda to have it read for every draw; an
`Int` lambda is fine for a `uint`. Don't call `push.bindPushConstant`. For a full-screen pass, use
`fullscreenTriangle(module)`.

Compute shaders use `computeModuleHere()`; task and mesh shaders use `meshModuleHere()`. 

**Comment every push constant** at the end of its line: its units, range or coordinate space. That block
is the shader's control panel, and `float k;` tells the next person nothing about what to try.

Before writing more than this, find the nearest worked lesson and adapt it:
[lesson index](../../../public/docs/assets/canonical_graphics/LESSONS.md).

**Exceptions.** A library that owns its pipeline keeps its GLSL in its own files.

**Docs:** [camera as push constants](../../../public/docs/afield_four_graphics.md#camera-as-push-constants) ·
[compute shader](../../../public/docs/afield_four_graphics.md#compute-shader) ·
[shader includes](../../../public/docs/afield_four_graphics.md#shader-includes)
