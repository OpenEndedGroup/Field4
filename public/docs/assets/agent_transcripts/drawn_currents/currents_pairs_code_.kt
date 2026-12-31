import afield.geometry.marbling.*
import afield.simulation.flow.*

// two opposite pairs, one behind the other: the lower eddy of each turns clockwise and the upper one the other way
val pairs = Current(
    [150.0, 230.0].flatMap { x -> [Eddy(x, 175, radius = 170, speed = -70), Eddy(x, 265, radius = 170, speed = 70)] },
)
val drops = marbling(660, 440, paper = hexColor("#10182a")) {
    rings(190, 145, count = 8, radius = 78, colors = [hexColor("#f2b134"), hexColor("#10182a")])
    rings(190, 295, count = 8, radius = 78, colors = [hexColor("#4fb3bf"), hexColor("#10182a")])
}

val tick = 0.05
var now = pairs
val moves = mutableListOf<MarblingMap>()

loop {
    // carry the ink a little way, and then the eddies
    moves += now.carry(tick)
    now = now.adrift(tick)
    if (moves.size > 150) {
        moves.clear()
        now = pairs
    }
    val ink =
        marbling(660, 440, paper = drops.paper) {
            steps += drops.steps
            steps += moves
        }.lines(tolerance = 0.25)
    val middles = fline {
        now.eddies.forEach { circle(it.x, it.y, 4) }
        color = vec(1, 1, 1, 0.9)
        thickness = 1.5
    }
    showPlane(ink + middles, window = Rect(0.0, 0.0, 660.0, 440.0), width = 660, height = 440, padding = 0.0)
    delay(50)
}
