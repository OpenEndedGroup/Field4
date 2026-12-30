import afield.math.coding.*

// Dasher over drawings. The pen always moves on; you choose how it turns. Steer up to turn left, down to turn right.
val turns = [-144, -120, -90, -60, -45, -30, -15, 0, 15, 30, 45, 60, 90, 120, 144]

// What it has seen: a few habits of the hand, each gone over and over. Write one of your own.
val habits = [
    [15], // a circle
    [-15],
    [0, 0, 0, 0, 0, 0, -30, -30, -30, -30, -30, -30, -30, -30, -30, -30, -30, -30], // joined-up loops
    [15, 15, 15, 15, 15, 15, -15, -15, -15, -15, -15, -15], // a wave
    [0, 0, 90, 0, 0, 90, 0, 0, -90, 0, 0, -90], // battlements
    [0, 0, 0, 0, 0, 0, 0, 144], // a star
    [0, 0, 0, 60], // a hexagon
    [30, 30, 30, 30, 30, -120], // clouds
    [15, 15, 15, 15, 15, 15, 15, 15, 120], // petals
    [-15, -15, -15, -15, -15, -15, -15, -15, -120],
]
val hand = ContextModel(
    turns.map { if (it < 0) "left ${-it}" else if (it > 0) "right $it" else "on" },
    habits.map { habit -> IntArray(240) { turns.indexOf(habit[it % habit.size]) } },
    order = 7,
)

// Blue-green for left, grey for straight on, orange for right; the sharper the turn, the stronger.
fun ink(turn: Int): Vec4 {
    val t = turns[turn] / 144.0
    return if (t == 0.0) okhsl(0.7, 0.15, 0.32)
    else okhsl(if (t < 0) 0.50 else 0.10, 0.55 + 0.4 * abs(t), 0.42 + 0.14 * abs(t))
}

// Where the turn would take a pen that was moving to the right.
fun arrow(turn: String) = when (turn.substringAfter(' ', "0").toInt()) {
    0 -> "→"
    in 1..60 -> if ("left" in turn) "↗" else "↘"
    90 -> if ("left" in turn) "↑" else "↓"
    else -> if ("left" in turn) "↖" else "↙"
}

val page = dasher(hand, noun = "step", colour = ::ink, label = ::arrow, width = 640, height = 460)

fun again(habit: Int, times: Int) =
    List(times * habits[habit].size) { turns.indexOf(habits[habit][it % habits[habit].size]) }
page.follow((again(2, 3) + again(3, 2) + again(5, 5) + again(3, 2) + again(8, 6)).toIntArray())

controlGroup {
    slider("speed", 0.2, 3.0, step = 0.1, initialValue = 1.0) { page.speed = it }
    button("another habit") { page.write(hand.babble(160)) }
}

val W = 640.0
val H = 440.0
val step = 10.0

// The points a pen goes through from `from`, facing `facing` degrees, and the way it faces at the end.
fun walk(from: Vec2, facing: Double, path: IntArray): Pair<List<Vec2>, Double> {
    var at = from
    var angle = facing
    val points: MutableList<Vec2> = [from]
    for (turn in path) {
        angle += turns[turn]
        at = at + vec(cos(angle * PI / 180), sin(angle * PI / 180)) * step
        points += at
    }
    return points to angle
}

var middle = vec(0, 0)
var span = 300.0
fun picture(glide: Double): List<FLine> {
    val (drawn, facing) = walk(vec(0, 0), 0.0, page.written)
    // Keep the whole drawing on the page, and glide when it grows.
    val (x0, x1) = drawn.minOf { it.x } to drawn.maxOf { it.x }
    val (y0, y1) = drawn.minOf { it.y } to drawn.maxOf { it.y }
    middle = middle + (vec((x0 + x1) / 2, (y0 + y1) / 2) - middle) * glide.f
    span += (max(260.0, max((x1 - x0) * H / W, (y1 - y0).d) + 110.0) - span) * glide
    fun place(p: Vec2) = (p - middle) * (H / span) + vec(W / 2, H / 2)
    val out: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            color = vec(0.97, 0.95, 0.90, 1.0)
        },
    ]
    for (future in futures) {
        out +=
            polylineFrom(walk(drawn.last(), facing, future.symbols).first.map(::place)).apply {
                color = vec(0.05, 0.45, 0.60, (0.10 + 0.9 * sqrt(future.chance)).coerceAtMost(0.8))
                thickness = 1.5
            }
    }
    if (drawn.size > 1)
        out +=
            polylineFrom(drawn.map(::place)).apply {
                color = vec(0.09, 0.10, 0.16, 1.0)
                thickness = 3.0
            }
    out += fline {
        val tip = place(drawn.last())
        circle(tip.x, tip.y, 6)
        filled = true
        color = vec(0.98, 0.50, 0.20, 1.0)
    }
    return out
}

// Everywhere the pen is likely to go next. It is worked out again whenever the pen moves.
var futures: List<Future> = []
var known: IntArray? = null
var moved = 0.0
var before = 0.0
loop {
    val now = AnimationClock.nowSeconds()
    if (page.written !== known) {
        known = page.written
        futures = hand.futures(page.written, atLeast = 0.004, longest = 30)
        moved = now
    }
    // The page glides for a second after the pen stops, and then there is nothing to draw.
    if (now - moved < 1.5)
        lines(
            picture(1 - exp(-(now - before) * 5)),
            channel = "drawing",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
    before = now
    delay(16)
}
