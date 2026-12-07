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

Gotcha found on the GPU: on a `moduleHere` mesh the push constant is a per-mesh binding
(`quad.keyframeBlend = { v }`). Writing `module.current.liveUniformStructures["pc"]`, as the
StackSL convention text suggests, left `t` at 0 in the live window. That docs line has not been
re-checked for StackSL.

Not done: RectSL source keys; forks for GLSL STATIC/RUNTIME.
Demo: `dev_docs/agents/transcripts/keyframe_shader_mix.yaml`. Tests: `KeyframeCodeBlendTest` (`aGlsl*`).
