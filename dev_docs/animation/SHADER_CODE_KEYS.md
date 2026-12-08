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

## RectSL scenes (2026-12-08)

`planRectSLCodeBlend` makes RectSL the fifth code-blend language, in the same planner as GLSL: sites are
the scene's knobs (`rectSLKnobs`, the RectSL tokenizer's numbers and hex colours, material-quote numbers
included, `{{ }}` escapes opaque), text between knobs compared word for word.

- STATIC is the only mode that moves anything. Counts (the number read by `repeat`, `grid`, `array`, …,
  and `->fps`) round to integers, since the compiler truncates with `toInt()`; hex colours blend per
  channel as typed and stay hex.
- RUNTIME downgrades to STATIC, with a reason. The seam is wrong for a run-time blend: the scene compiler
  evaluates every number on the CPU into tracks, and the only GPU code (material quotes) is a StackSL
  program inside the scene, whose generated fragment has no `keyframeBlend` push constant. A RUNTIME
  path would have to blend inside material quotes and add that push constant to `rectMaterialShaderCode`.
- MIX is refused: a scene is a set of rects, and mixing two would mean compositing two pictures.
- Structural differences step (no fork).

Evidence: seven `KeyframeCodeBlendTest` cases (compile the baked scenes and check sampled rect centre,
width, count, hex colour); transcript `keyframe_rectsl_scene` replayed into a scratch document on a
fresh Field (macro applied=9, errors=0), native capture at t = 0.5 in
`public/docs/assets/keyframer_examples/rectsl_scene_keys.png`. Trap: a draw box with `loop {}` must be
`launch`ed, not `execute`d, or the window stays black.
