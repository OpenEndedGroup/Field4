import afield.lang.rectsl.RECT_ANIMATION_VERTEX_SHADER
import afield.lang.rectsl.RectAnimationOracle
import afield.lang.rectsl.rectMaterialShaderCode
import afield.lang.rectsl.worldToClip
import afield.lang.rectsl.writeFrameToMesh

// Two looks for one scene: the same rects, different numbers and colours.
fun scene(x: Double, w: Double, colour: String, count: Int) =
    "#rectsl\n->wall 16 9 meters\n\"bar\" rect\n  $x 0 ->xy\n  $w 4 ->wh\n  $colour solid ->fill\n;\n" +
        "$count '(\n  \"bar\" ->select clone\n    i 1.5 * $x + 0 ->xy\n) repeat\n"
val narrow = scene(-7.0, 0.4, "0xff3010", 3)
val wide = scene(-6.0, 1.2, "0x1060ff", 7)

// The scene this box draws, as a keyframe slot holding RectSL code.
var program = RectAnimationOracle.compile(narrow).program!!
val scope = KeyframeScope()
scope.target(
    "scene",
    get = { null },
    set = { v -> program = RectAnimationOracle.compile((v as RectSLString).value).program!! },
)
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.STATIC)
val a = scope.Key("scene" to RectSLString(narrow))
val b = scope.Key("scene" to RectSLString(wide))
println(scope.codeBlendPlans(a, b).getValue("scene").describe())

// Neither scene has a material, so one fragment serves every t.
once.vertex { RECT_ANIMATION_VERTEX_SHADER }
fragment = rectMaterialShaderCode(program).exampleFragmentShader!!

//%-

val module = moduleHere {
    blend = true
    depthTest = false
    primitiveType = triangles
}
val m = Mesh()
module += "scene" to m
renderer += "rectsl_keys_" + id.take(8) to module
m.push["worldToClip"] = program.wall.worldToClip()
m.push["wallWidth"] = program.wall.width.toFloat()
m.push["wallHeight"] = program.wall.height.toFloat()

var t = 0.5
var sweep = false
var shown = -1.0
controlGroup("blend") {
    slider("t", min = 0.0, max = 1.0, step = 0.01, initialValue = t) { t = it }
    checkbox("sweep", initialValue = sweep) { sweep = it }
}

var clock = 0.0
loop {
    clock += 1.0 / 60.0
    if (sweep) t = 0.5 - 0.5 * cos(clock)
    // STATIC is a new scene per t, so compile only when t moves.
    if (t != shown) {
        scope.interpolate(a, b, t)()
        shown = t
    }
    m.push["time"] = 0f
    program.writeFrameToMesh(0.0, m)
    true
}
