import afield.simulation.optics.*

// 60,000 rays leave the glass; draw where they all land, and the whole path of a few hundred
val beam = glass.shine(rays = 60_000)
val landed = FLine()
for (ray in beam.toFLines(glass.distance, 60_000)) landed.moveTo(ray.nodes.last().to)
landed.pointed = true
landed.stroked = false
landed.pointSize = 0.5
landed.color = Vec4(1f, 0.95f, 0.8f, 0.8f)

val paths = beam.toFLines(glass.distance, 400)
paths.forEach { it.color = Vec4(1f, 0.8f, 0.35f, 0.25f) }

three {
    background("#0b0b0e")
    mesh(glass.mesh, wireframe = false, opacity = 0.55)
    lines(landed)
    lines(paths)
    fitTo(Vec3(-55f, -60f, -200f), Vec3(55f, 60f, 0f))
    camera(yaw = 52.0, pitch = 12.0, padding = 0.8)
}
