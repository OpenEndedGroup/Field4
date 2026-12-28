import afield.geometry.mesh.decimate
import afield.graphics.scene.fabricated.*
import afield.graphics.scene.meshFromAnyFile
import afield.graphics.vulkan.util.Camera
import afield.math.linalg.Matrix4f

prop<PathTracingRenderer>(tracer)
prop<PathTraceScreen>(screen)

val scene = PathTraceScene()

// Colours are linear RGB; plastic ends with roughness.
val ground = scene.material(PathTraceMaterial.plastic(0.10f, 0.10f, 0.11f, 0.18f))
val plaster = scene.material(PathTraceMaterial.diffuse(0.75f, 0.73f, 0.70f))
val porcelain = scene.material(PathTraceMaterial.plastic(0.82f, 0.80f, 0.78f, 0.35f))
val gold = scene.material(PathTraceMaterial.metal(0.95f, 0.70f, 0.32f, 0.30f))

// The room: floor, back wall, left wall. The open sides are black.
scene.quad(Vector3f(-4.2f, 0f, -3f), Vector3f(-4.2f, 0f, 7f), Vector3f(8f, 0f, 7f), Vector3f(8f, 0f, -3f), ground)
scene.quad(Vector3f(-4.2f, 0f, -3f), Vector3f(8f, 0f, -3f), Vector3f(8f, 6f, -3f), Vector3f(-4.2f, 6f, -3f), plaster)
scene.quad(
    Vector3f(-4.2f, 0f, 7f),
    Vector3f(-4.2f, 0f, -3f),
    Vector3f(-4.2f, 6f, -3f),
    Vector3f(-4.2f, 6f, 7f),
    plaster,
)

// The screen is the only light. Every picture shown on it has to be 400 by 252.
screen = scene.screen(
    bottomLeft = Vector3f(-3.2f, 0.6f, -2.9f),
    bottomRight = Vector3f(3.2f, 0.6f, -2.9f),
    topRight = Vector3f(3.2f, 4.632f, -2.9f),
    topLeft = Vector3f(-3.2f, 4.632f, -2.9f),
    width = 400,
    height = 252,
    brightness = 6f,
)

// The audience: one laser scan, cut down to a few thousand triangles, in two rows facing the screen.
val rabbit = meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply").decimate(4000)
fun sit(x: Float, z: Float, size: Float, turn: Float, material: Int) {
    val place = Matrix4f().translate(x, -0.033f * size, z).rotateY(turn - PI.toFloat() / 2).scale(size)
    scene.importTriMesh(rabbit, material, place)
}
sit(-2.3f, -0.6f, 7.5f, 0.10f, porcelain)
sit(-0.4f, -0.9f, 8.5f, -0.05f, porcelain)
sit(1.7f, -0.5f, 7.5f, -0.20f, gold)
sit(-1.3f, 1.3f, 9.0f, 0.12f, porcelain)
sit(1.0f, 1.4f, 7.5f, -0.10f, porcelain)

val camera = Camera(renderer).also {
    it.at.set(4.9f, 1.7f, 3.6f)
    it.target.set(-0.9f, 1.55f, -1.4f)
    it.p.fov = 0.95
}
tracer = PathTracingRenderer(renderer, scene, PathTraceEnvironment.constant(0f), 640, 400, camera, name = "film-room")
tracer.maxBounces = 3
tracer.samplesPerFrame = 1

// Blend the light over this many samples when the picture changes. Zero shows each picture's light alone.
tracer.lightHistory = 16

// Radiance of the lines drawn around the pieces of the picture; zero hides them.
tracer.leafOverlay = 0.6f

tracer.exposure = 1.4f
tracer.showEnvironment = false
tracer.background = Vector4f(0f, 0f, 0f, 1f)
tracer.install()
tracer.blitToScreen()
println("${tracer.triangleCount} triangles, one light")
