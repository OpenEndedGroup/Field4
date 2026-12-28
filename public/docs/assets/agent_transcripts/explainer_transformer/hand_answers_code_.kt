// The last step of counting: one straight line for each answer. Drag the gold line to change the share.
var share = 1 / 7.0
var touched = false

fun drag(e: LinesDragEvent) {
    touched = true
    share = ((e.x - 60) / 760 * 0.36).coerceIn(0.05, 0.36)
}

val W = 860.0
val H = 440.0
val gold = vec(1.0, 0.80, 0.36, 1.0)
val lines = 2..32

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

fun x(share: Double) = 60 + 760 * share / 0.36
fun y(score: Double) = 392 - 3.0 * score

// The score of answer m when the start's share is a: m² − (2/3) m³ a. In the model both are 12 times larger.
fun score(m: Int, a: Double) = m * m - 2.0 / 3 * m * m * m * a

fun hue(m: Int) = okhsl((0.50 + 0.032 * m) % 1.0, 0.85, 0.64).let { vec(it.x, it.y, it.z, 1.0) }

// The part of line m that is on the page.
fun strand(m: Int): Pair<Vec2, Vec2>? {
    fun at(score: Double) = (m * m - score) / (2.0 / 3 * m * m * m)
    val from = max(0.0, at(121.0))
    val to = min(0.36, at(-8.0))
    return if (from < to) vec(x(from), y(score(m, from))) to vec(x(to), y(score(m, to))) else null
}

fun picture(): List<FLine> {
    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    val best = lines.maxBy { score(it, share) }
    for (m in lines) {
        val (a, b) = strand(m) ?: continue
        val chosen = m == best
        for ((wide, alpha) in if (chosen) [12.0 to 0.16, 5.0 to 0.25, 2.4 to 1.0] else [1.1 to 0.62]) {
            drawn +=
                seg(a, b).apply {
                    color = hue(m).faded(alpha)
                    thickness = wide
                }
        }
    }
    for (m in 2..11) drawn += words("${m - 1}", 44.0, y(score(m, 0.0)) + 4, 12.0, hue(m))
    // The share is a line straight up the page. The highest line it crosses is the answer.
    for ((wide, alpha) in [9.0 to 0.12, 1.6 to 0.95]) {
        drawn +=
            seg(vec(x(share), 24), vec(x(share), 404)).apply {
                color = gold.faded(alpha)
                thickness = wide
            }
    }
    drawn += fline {
        circle(x(share), y(score(best, share)), 6.0)
        filled = true
        stroked = false
        color = vec(1, 1, 1, 1)
    }
    drawn += words("${best - 1}", x(share) + 18, y(score(best, share)) - 14, 44.0, hue(best), "start")
    drawn += words("share of the start ${(100 * share).f1}%", min(x(share), 740.0), 424.0, 13.0, gold)
    return drawn
}

val began = AnimationClock.nowSeconds()
var last = -1.0
loop {
    // Until you take hold of it, the share falls as it does when letters arrive.
    if (!touched) share = 1 / (6.5 + 3.5 * sin((AnimationClock.nowSeconds() - began) * 0.5 - 1.2))
    if (share != last) {
        last = share
        lines(
            picture(),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
            onDrag = ::drag,
        )
    }
}
