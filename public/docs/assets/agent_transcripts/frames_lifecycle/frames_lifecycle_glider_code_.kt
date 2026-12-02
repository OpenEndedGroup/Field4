// A handler runs on the frame loop, so it can take as many frames as it likes before it
// replies. This one glides a disc to the point it was sent, over 0.6 seconds by the clock,
// and answers with the number of frames that took.
var x = 300.0
var y = 125.0

val draw: () -> Unit = {
    val border = fline {
        rect(6.0, 6.0, 588.0, 238.0)
        color = vec(0.55, 0.62, 0.72, 0.7)
        thickness = 1.4
    }
    val disc = fline {
        circle(x, y, 14.0)
        color = vec(0.92, 0.59, 0.27, 1.0)
        filled = true
        stroked = false
    }
    lines(border, disc, channel = "main", w = 600.0, h = 250.0, fitToSize = true)
}
draw()

onMessage<Vec2> {
    val x0 = x
    val y0 = y
    val started = AnimationClock.nowSeconds()
    var nextDraw = 0.0
    var frames = 0
    var t = 0.0
    while (t < 1.0) {
        val elapsed = AnimationClock.nowSeconds() - started
        t = (elapsed / 0.6).coerceAtMost(1.0)
        val ease = t * t * (3 - 2 * t)
        x = x0 + (payload.x - x0) * ease
        y = y0 + (payload.y - y0) * ease
        if (elapsed >= nextDraw || t >= 1.0) {
            draw()
            nextDraw = elapsed + 1.0 / 30.0
        }
        frame()
        frames++
    }
    reply(frames)
}
