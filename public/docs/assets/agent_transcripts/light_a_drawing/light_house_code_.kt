/*
A house with the lights off. Drag the lamp; drag anywhere else to draw.
Moths fly toward the light and beetles away from it, and all they know is what
light.at() says where they are.
*/
fun line(vararg xy: Number) =
    FLine().also { f ->
        xy.toList().chunked(2).forEachIndexed { i, (x, y) -> if (i == 0) f.moveTo(x, y) else f.lineTo(x, y) }
    }

val house = [
    line(40, 40, 860, 40, 860, 560, 40, 560, 40, 40),
    line(330, 40, 330, 215),
    line(330, 330, 330, 560),
    line(330, 330, 500, 330),
    line(610, 330, 860, 330),
    line(600, 430, 600, 560),
    line(120, 420, 220, 420),
    line(700, 120, 700, 125),
    line(760, 220, 760, 225),
]
val moonlit = vec(0.25, 0.42, 1.0)
val red = vec(1.0, 0.12, 0.08)
val amber = vec(1.0, 0.55, 0.06)
val green = vec(0.1, 0.8, 0.25)
val blue = vec(0.1, 0.3, 1.0)
val glass = mutableListOf(
    line(560, 60, 560, 110) to red,
    line(560, 114, 560, 164) to amber,
    line(560, 168, 560, 218) to green,
    line(560, 222, 560, 272) to blue,
)
val drawnWalls = mutableListOf<FLine>()

// no light from outside; the drawing layer's box, if it ran first, left its night sky on
light.scene.ambient = vec(0.0, 0.0, 0.0)

// --- the hand: hold the lamp, or draw
var bulb = vec(180, 160)
var touched = false
var holding = false
var pen: FLine? = null
var drawGlass = false
controlGroup {
    checkbox("draw coloured glass", false) { drawGlass = it }
    button("clear what I drew") {
        drawnWalls.clear()
        while (glass.size > 4) glass.removeLast()
    }
}

var wasDown = false
fun hand(at: Vec2, down: Boolean) {
    if (down && !wasDown) {
        holding = (at - bulb).length() < 40
        touched = touched || holding
        if (!holding) {
            pen = FLine().moveTo(at.x, at.y).lineTo(at.x + 0.1, at.y)
            if (drawGlass) glass += pen!! to [red, amber, green, blue][glass.size % 4] else drawnWalls += pen!!
        }
    } else if (down) {
        if (holding) bulb = at else pen?.lineTo(at.x, at.y)
    }
    wasDown = down
}
light.onPointer(::hand)

// --- until someone takes the lamp, it walks through the house by itself
val walk = [
    vec(180, 160),
    vec(250, 270),
    vec(330, 272),
    vec(440, 180),
    vec(480, 120),
    vec(470, 240),
    vec(555, 330),
    vec(520, 450),
    vec(555, 380),
    vec(740, 385),
    vec(740, 470),
    vec(700, 385),
    vec(555, 340),
    vec(440, 270),
    vec(330, 272),
    vec(210, 280),
]
fun walked(t: Double): Vec2 {
    val i = t.toInt()
    val f = (t - i).let { it * it * (3 - 2 * it) }
    return walk[i % walk.size].lerp(walk[(i + 1) % walk.size], f.toFloat(), Vec2())
}

// --- the insects
val random = kotlin.random.Random(4)
class Insect(val moth: Boolean) {
    var at = vec(random.nextInt(70, 830), random.nextInt(70, 530))
    var heading = random.nextDouble(6.28)
    var speed = 0.0
    val phase = random.nextDouble(6.28)

    fun step(t: Double) {
        val here = light.at(at)
        // moths turn toward the light until it is too bright, beetles away from it
        val pull = if (moth) (if (here.level < 1.2) 1.0 else -1.6) else -1.0
        val wish = atan2(here.toward.y.toDouble() * pull, here.toward.x.toDouble() * pull)
        val sure = (here.toward.length() / (here.level + 0.01)).coerceIn(0.0, 1.0)
        val turn = sin(wish - heading) * sure
        heading += turn * (if (moth) 0.16 else 0.3) + random.nextDouble(-0.25, 0.25)
        val want = if (moth) 1.7 else (here.level * 14.0).coerceIn(0.0, 2.6)
        speed += (want - speed) * 0.1
        val next = vec(at.x + cos(heading) * speed, at.y + sin(heading) * speed)
        if (light.scene.isClear(next.x, next.y)) at = next else heading += 2.2 + random.nextDouble()
    }

    fun draw(t: Double) {
        val c = cos(heading)
        val s = sin(heading)
        fun p(x: Double, y: Double) = vec(at.x + x * c - y * s, at.y + x * s + y * c)
        if (moth) {
            val open = 6.0 + 3.0 * sin(t * 22 + phase)
            for (side in [-1.0, 1.0]) {
                val a = p(5.0, 0.0)
                val b = p(1.5, side * open * 1.4)
                val d = p(-6.0, side * open)
                val wing = line(a.x, a.y, b.x, b.y, d.x, d.y, a.x, a.y)
                wing.filled = true
                wing.stroked = false
                light.scene.filter(wing, vec(0.8, 0.3, 0.1), depth = 10)
            }
        } else {
            val a = p(3.0, 0.0)
            val b = p(-3.0, 0.0)
            light.scene.wall(line(a.x, a.y, b.x, b.y), thickness = 6, color = vec(0.2, 1.0, 0.5), glow = 0.2)
        }
    }
}
val insects = List(34) { Insect(moth = it < 20) }

val began = System.nanoTime()
loop {
    val t = (System.nanoTime() - began) / 1e9
    if (!touched) bulb = walked(t / 1.6)
    light.draw {
        for (w in house + drawnWalls) wall(w, thickness = 7, color = moonlit, glow = 0.08)
        for ((pane, color) in glass) filter(pane, color, thickness = 7)
        for (i in insects) i.step(t)
        for (i in insects) i.draw(t)
        lamp(bulb.x, bulb.y, radius = 9, color = vec(1.0, 0.74, 0.42), brightness = 48 + 4 * sin(t * 9) * sin(t * 5.3))
    }
}
