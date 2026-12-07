// Two looks that differ only in numbers, a third that differs in structure.
fun look(body: String, extra: String = "") =
    "#version 450\nlayout(location = 0) in vec2 uv;\nlayout(location = 0) out vec4 uFragColor;\n" +
        "layout(push_constant) uniform Controls { vec4 keyframeBlend; } pc;\n$extra\nvoid main() {\n$body\n}"
val narrow = look("    float s = step(0.5, fract(uv.x * 6.0));\n    uFragColor = vec4(s, s * 0.55, 0.1, 1.0);")
val wide = look("    float s = step(0.5, fract(uv.x * 2.0));\n    uFragColor = vec4(s * 0.2, s * 0.6, 1.0, 1.0);")
val disc = look("    float d = length(uv - vec2(0.5));\n    uFragColor = vec4(vec3(1.0 - step(0.3, d)), 1.0);")
val elsewhere = look("    uFragColor = vec4(normal, 1.0);", extra = "layout(location = 1) in vec3 normal;")

val rows = [
    Triple("narrow / wide", narrow, wide),
    Triple("narrow / disc", narrow, disc),
    Triple("narrow / elsewhere", narrow, elsewhere),
]
val modes = [CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val text =
    rows.joinToString("\n") { (label, a, b) ->
        label +
            "\n" +
            modes.joinToString("") { mode ->
                val plan = planGlslCodeBlend(a, b, CodeBlendOptions(mode = mode))
                "  " +
                    plan.describe().lines().first() +
                    "\n" +
                    (if (plan.downgraded) "    " + plan.downgradeReason + "\n" else "")
            }
    }
val runtime = planGlslCodeBlend(narrow, wide, CodeBlendOptions(mode = CodeBlendMode.RUNTIME)).runtimeSource
markdown("plans", "~~~\n$text~~~\n\nthe RUNTIME shader for narrow / wide:\n\n~~~\n$runtime\n~~~")
