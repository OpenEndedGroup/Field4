import afield.lang.rectsl.RectAnimationOracle
import afield.lang.rectsl.RectSLGlsl
import afield.lang.rectsl.RectSLSdfLook
import afield.lang.rectsl.RectSLSdfShader

// Six blades on closed-form tracks: nothing here keeps state.
val rectsl =
    """
#rectsl
->wall 16 9 abstract
->duration 6

"blade" rect  0.5 2.2 ->wh
  '( 0=0  6=6.28318 ) ->rot
  '( 0=-6  3=6  6=-6 ) tcb ->x
  '( 0=-2  1.5=2  3=-2  4.5=2  6=-2 ) tcb ->y
  6 '( ic 0.5 * 0 ->offset ) array
;
"""
val program = RectAnimationOracle.compile(rectsl).program

// The look's memory runs in every pixel every frame: `follow` lights at once where a blade
// covers the pixel and falls 4% of the way a frame after it has gone, so the blades leave trails.
val look = RectSLSdfLook.preset("fill").copy(name = "trail", memory = "input x 1 0.04 follow")

// One register per pixel, 40 bytes each: an 800x450 window at twice the pixel density is
// 1600 x 900 pixels, 55 MiB. Before moduleHere, so its fragment compiles against the block.
stateHere(capacity = 1_440_000, registers = 1)

once.vertex { RectSLSdfShader.VERTEX }
fragment = RectSLSdfShader.fragment(RectSLGlsl.emitSdf(program, "scene", look.emitOptions()), look)

val module = moduleHere {
    blend = false
    depthTest = false
    primitiveType = triangles
}
val mesh = fullscreenTriangle(module)
val startedAt = System.nanoTime()
mesh.push.bind("time") { (((System.nanoTime() - startedAt) / 1e9) % program.duration).toFloat() }
// The wall's height stays fixed and its width follows the window.
mesh.push.bind("wallWidth") { (program.wall.height * window.width / window.height.toDouble()).toFloat() }
mesh.push["wallHeight"] = program.wall.height.toFloat()
mesh.push["probeChannel"] = 0f
mesh.push["probeRange"] = 1f
module.current.meshes["blades"] = mesh
renderer += "rectsl state trails" to module
println("rectsl trails: memory '${look.memory}'")
