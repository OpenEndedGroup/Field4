// Needs the renderer above running. The picture settles over the first minute.
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera
import afield.media.image.*
import afield.simulation.optics.*

prop<PathTracingRenderer>(tracer)

// this pane is for a small lamp 400 mm behind it, not for the sun
val painting = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear()
val pane = causticGlass(painting, resolution = 384, light = LightSource.Point(400.0))

// one unit in the scene is 100 mm
val scene = PathTraceScene()
val plaster = PathTraceMaterial.diffuse(0.8f, 0.78f, 0.74f)
val table = scene.material(PathTraceMaterial.diffuse(0.32f, 0.2f, 0.12f))
val card = scene.material(PathTraceMaterial.diffuse(0.05f, 0.05f, 0.055f))
val filament = scene.material(PathTraceMaterial.emissive(5200f, 4600f, 3600f))
scene.importTriMesh(pane.mesh, scene.material(PathTraceMaterial.glass(1.49f)), Matrix4f().scale(0.01f))

fun at(x: Number, y: Number, z: Number) = Vector3f(x.f, y.f, z.f)
fun upright(x0: Number, y0: Number, x1: Number, y1: Number, z: Number, material: Int) =
    scene.quad(at(x0, y0, z), at(x1, y0, z), at(x1, y1, z), at(x0, y1, z), material)

upright(-30, -1.2, 12, 9, -2, scene.material(plaster))
scene.quad(at(-30, -1.2, -2), at(-30, -1.2, 12), at(12, -1.2, 12), at(12, -1.2, -2), table)

// traceLight follows the lamp's light through the pane, and the wall glows where it lands.
// The lamp is 8 mm across, 1.15 degrees as seen from the pane.
val light = pane.picture(pixels = 400, margin = 0.1, beam = pane.shine(rays = 8_000_000, spread = 1.15))
val lit = scene.liveImage(light.width, light.height)
lit.show(light, linear = true)
val glow = scene.material(
    plaster.copy(emissionRed = 0.42f, emissionGreen = 0.36f, emissionBlue = 0.27f, emissionTexture = lit.index),
)
val pw = pane.pictureWidth * 0.6 / 100
val ph = pw * light.height / light.width
scene.texturedQuad(at(-pw, -ph, -1.9995), at(pw, -ph, -1.9995), at(pw, ph, -1.9995), at(-pw, ph, -1.9995), glow)

// the card the pane is mounted in: four strips around it
val w = pane.width / 200
val h = pane.height / 200
upright(-0.9, -1.2, -w, 0.9, 0, card)
upright(w, -1.2, 0.9, 0.9, 0, card)
upright(-w, h, w, 0.9, 0, card)
upright(-w, -1.2, w, -h, 0, card)

// the lamp: a bright disc 8 mm across, at the back of a dark tube
for (i in 0 until 24) {
    fun rim(k: Int, r: Double, z: Double) = at(r * cos(k * PI / 12), r * sin(k * PI / 12), z)
    scene.triangle(at(0, 0, 4), rim(i, 0.04, 4.0), rim(i + 1, 0.04, 4.0), filament)
    scene.triangle(at(0, 0, 4.1), rim(i, 0.17, 4.1), rim(i + 1, 0.17, 4.1), card)
    scene.quad(rim(i, 0.17, 3.0), rim(i + 1, 0.17, 3.0), rim(i + 1, 0.17, 4.1), rim(i, 0.17, 4.1), card)
}

val camera = Camera(renderer).also {
    it.at.set(4.4f, 0.7f, 2.5f)
    it.target.set(0.1f, -0.15f, -1.1f)
    it.p.fov = 0.52
}
tracer = PathTracingRenderer(
    renderer,
    scene,
    PathTraceEnvironment.constant(0.014f),
    width = 1280,
    height = 720,
    camera = camera,
).install()
tracer.maxBounces = 6
tracer.exposure = 5f
// a path that finds the lamp through the glass by luck repeats what traceLight has already counted
tracer.indirectClamp = 0.3f
tracer.blitToScreen()
println("${tracer.backend}: ${tracer.triangleCount} triangles")
frames {
    while (tracer.samples < 300) frame()
    println("lamp scene: ${tracer.samples} samples")
}
