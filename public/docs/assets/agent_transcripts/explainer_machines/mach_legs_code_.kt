import afield.geometry.kinematics.*

// Two of Jansen's legs on one crank pin, three times his lengths. The second is the first one's mirror image.
val s = 3.0
val legs = linkage {
    ground("O", 400, 130)
    crank("Z", about = "O", length = 15 * s)
    for ((n, way) in ["" to 1, "'" to -1]) {
        val left = if (way == 1) Side.LEFT else Side.RIGHT
        val right = left.other
        ground("Y$n", 400 - way * 38 * s, 130 + 7.8 * s)
        joint("X$n", "Z" to 50 * s, "Y$n" to 41.5 * s, side = right)
        joint("W$n", "Z" to 61.9 * s, "Y$n" to 39.3 * s, side = left)
        joint("V$n", "Y$n" to 40.1 * s, "X$n" to 55.8 * s, side = left)
        joint("U$n", "V$n" to 39.4 * s, "W$n" to 36.7 * s, side = right)
        joint("foot$n", "U$n" to 65.7 * s, "W$n" to 49 * s, side = right)
    }
}
val built = legs.assemble(width = 13, thickness = 5)
println(built)

var apart = 0.0
controlGroup { slider("pull the layers apart", 0.0, 40.0, initialValue = apart) { apart = it } }

val start = AnimationClock.nowSeconds()
loop {
    val pose = legs.at(legs.angleAt((AnimationClock.nowSeconds() - start) / 6))
    three(name = "legs", width = 640, height = 440) {
        for (p in built.pieces) {
            // The pins stay where they are, and each plate slides forward along them.
            val placed = p.at(pose).also { it[14] += (p.layer * apart).toFloat() }
            mesh(p.mesh, id = p.name, wireframe = false, style = ThreePartStyle.of(p.color), transform = placed)
        }
        fitTo(vec(150, -400, 0), vec(650, -30, 40))
        camera(yaw = 24.0, pitch = 14.0)
        studio(ground = false, grid = false)
    }
}
