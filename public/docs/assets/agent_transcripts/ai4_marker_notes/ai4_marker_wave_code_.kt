var t = 0.0
var step = 0
val steps = __m("steps").bop("x . x x . x . .")
loop {
    __m("lfo").sparkline(sin(t) + 0.3 * sin(3.1 * t))
    __m("spread").histogram(sin(t) * sin(t))
    if (step % 10 == 0) {
        steps.clear()
        steps.bop((step / 10) % steps.s.length)
    }
    t += 0.1
    step++
    frame()
}
