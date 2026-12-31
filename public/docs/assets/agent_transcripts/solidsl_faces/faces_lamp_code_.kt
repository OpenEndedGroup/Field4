import afield.lang.solidsl.*

/*
A lamp put together by its faces. Drag the yellow handle: only the shade is told where to go, and the
joints work out what every other part has to do. Take a mate out and the lamp comes apart there.
*/
val bolt = cylinder(0.5, 0.075).turned(90, 0, 0)
fun hole(z: Double) = cylinder(1, 0.08).turned(90, 0, 0).at(0, 0, z)

// a bar with a bolt at its low end and a hole at its high end
fun arm(length: Double) = cuboid(0.3, 0.16, length + 0.3).at(0, 0, length / 2) - hole(length) + bolt

val plug = cylinder(0.16, 0.42).at(0, 0, 0.08)
val stand = cuboid(0.4, 0.16, 0.8).at(0, 0, 0.4) + plug - hole(0.62)
val pivot = bolt.at(0, 0, 1)
val inside = cylinder(0.9, 0.82, 0.24).at(0, 0, -0.05)
val shade = cylinder(0.9, 0.86, 0.3) - inside + cuboid(0.3, 0.16, 0.8).at(0, 0, 0.75) + pivot

lateinit var held: SolidPart
val lamp = solidAssembly {
    val foot = part("foot", cylinder(0.2, 1.1), fixed = true)
    val turret = part("turret", stand, at = vec(0, 0, 0.1))
    val lower = part("lower arm", arm(2.2), at = vec(0, 0.16, 0.7), turned = vec(0, -25, 0))
    val upper = part("upper arm", arm(1.8), at = vec(-0.9, 0, 2.7), turned = vec(0, 60, 0))
    held = part("shade", shade, at = vec(0.9, 0.16, 2.6))

    turret[plug, "bottom"] touches foot["top"]
    turret[plug, "wall"] concentricWith foot["wall"]

    // a hinge is a bolt in a hole, and two sides that touch
    lower[bolt, "wall"] concentricWith turret[hole(0.62), "wall"]
    lower["-y"] touches turret["+y"]
    upper[bolt, "wall"] concentricWith lower[hole(2.2), "wall"]
    upper["+y"] touches lower["-y"]
    held[pivot, "wall"] concentricWith upper[hole(1.8), "wall"]
    held["-y"] touches upper["+y"]
}

val brass = vec(1.0, 0.55, 0.12)
val paint = mapOf(
    "foot" to vec(0.9, 0.85, 0.72),
    "turret" to brass,
    "lower arm" to vec(0.95, 0.22, 0.08),
    "upper arm" to brass,
    "shade" to vec(0.04, 0.42, 0.36),
)
val meshes = lamp.parts.associate { it.name to it.shape.faceMesh().pieces() }
val lit = shade.faces()[inside, "wall"]
val beam = cylinder(2.4, 1.9, 0.82).at(0, 0, -1.65).let { it.faceMesh().pieces().getValue(it.faces()["wall"]) }

// the point of the shade that the handle holds
val grip = vec(0, 0, -0.45)
var pose = lamp.solve()

fun draw() {
    three(name = "lamp", width = 760, height = 560) {
        for ((part, faces) in meshes) for ((face, piece) in faces) {
            val glows = part == "shade" && face == lit
            val c = if (glows) vec(1.0, 0.85, 0.5) else paint.getValue(part)
            mesh(
                piece,
                id = "$part ${face.address}",
                wireframe = false,
                transform = pose.transform(part),
                // a little light of its own keeps the colours up
                material = ThreeSurfaceMaterial(
                    [c.x, c.y, c.z],
                    emissive = [c.x, c.y, c.z],
                    emissiveIntensity = if (glows) 1f else 0.25f,
                ),
            )
        }
        mesh(
            beam,
            id = "light",
            wireframe = false,
            opacity = 0.12,
            material = ThreeSurfaceMaterial([1f, 0.8f, 0.4f], emissive = [1f, 0.8f, 0.4f], emissiveIntensity = 1f),
            transform = pose.transform("shade"),
            cullBackFaces = false,
        )
        handle("shade", at = pose.point("shade", grip)) { drag ->
            pose = lamp.solve(from = pose, pull = SolidPull(held, grip, drag.position))
            draw()
        }
        camera(yaw = -20.0, pitch = 14.0, upAxis = ThreeUpAxis.Z)
        fitTo(vec(-1.8, -1.1, -0.1), vec(2.4, 1.1, 3.6))
        background("#1b1e24")
    }
}
draw()
