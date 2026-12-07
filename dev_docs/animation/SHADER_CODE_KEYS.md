# Shader code keys (GLSL in the keyframer's code blend)

GLSL is the fourth `CodeBlendLanguage` beside StackSL and Kotlin (`keyframeCodeBlend.kt`,
`planGlslCodeBlend`). A key holds a `GlslString` (persisted as KValue `glsl`), captured with
`KeyframeScope.shader(box, property)`. Applying one goes through `Box.updateShaderSource`
(`shaders.kt`), which queues the ABI-preserving update `stack.auto` uses: assigning `Box.fragment`
alone reloads nothing.

- STATIC: float and int literals written in per `t`.
- RUNTIME: each float literal becomes `mix(L, R, pc.keyframeBlend.x)`; a moving integer
  (`CodeBlendSiteKind.INTEGER`) is literal-only, so RUNTIME falls back to STATIC.
- Structural differences have no fork: GLSL text gives no types to prove a span is mixable. They
  step, and the reason points at MIX.
- MIX: `main` bodies become `kfMainLeft`/`kfMainRight`; the generated `main` mixes every declared
  `float`/`vecN` out (and `gl_Position` when a body writes it). It is refused if the shaders differ
  outside `main`, have a non-float output, have no output, or never declare `keyframeBlend`.

Writing the lane: `moduleHere` adds the shader's push constants to the box's preamble as properties of the mesh, so the lane writes `quad.keyframeBlend = { v }`. The earlier docs line `module.current.liveUniformStructures["pc"]` never reached the mesh's push constant on the GPU (t stayed 0); all three places that taught it (keyframer_examples.md, keyframeCodeBlend.kt and keyframer.kt KDoc) now use the mesh binding.

Not done: RectSL source keys; forks for GLSL STATIC/RUNTIME.
Demo: `dev_docs/agents/transcripts/keyframe_shader_mix.yaml`. Tests: `KeyframeCodeBlendTest` (`aGlsl*`).
