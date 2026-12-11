// A quad over the whole window, drawn by this box's vertex and fragment.
val module = moduleHere { primitiveType = triangles }
val quad = Mesh()
module += "quad" to quad
renderer += module
quad.set(4, 6) {
    pos.add(-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, 1, 0)
    tri.add(0, 1, 2, 0, 2, 3)
}

// The two looks share everything outside main(): the same in, out and push constant.
val head =
    "#version 450\nlayout(location = 0) in vec2 uv;\nlayout(location = 0) out vec4 uFragColor;\n" +
        "layout(push_constant) uniform Controls { vec4 keyframeBlend; } pc;\n"
val stripes =
    head +
        "void main() {\n    float s = step(0.5, fract(uv.x * 6.0));\n" +
        "    uFragColor = vec4(mix(vec3(0.1, 0.04, 0.0), vec3(1.0, 0.55, 0.1), s), 1.0);\n}\n"
val disc =
    head +
        "void main() {\n    float d = length(uv - vec2(0.5));\n" +
        "    float inside = 1.0 - smoothstep(0.28, 0.3, d);\n" +
        "    uFragColor = vec4(mix(vec3(0.0, 0.03, 0.12), vec3(0.2, 0.6, 1.0), inside), 1.0);\n}\n"

// Key this box's fragment, and the push constant a MIX reads t from.
val scope = KeyframeScope()
scope.shader(thisBox, "fragment")
// The push constant is bound per mesh, so the blend lane writes the quad's binding.
scope.target("keyframeBlend", get = { null }, set = { v -> quad.keyframeBlend = { v as Vector4f } })
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.MIX)

val a = scope.Key("fragment" to GlslString(stripes))
val b = scope.Key("fragment" to GlslString(disc))
val half = scope.interpolate(a, b, 0.5)
half()
println(scope.codeBlendPlans(a, b).getValue("fragment").describe())
println("keyframeBlend = " + half["keyframeBlend"])
