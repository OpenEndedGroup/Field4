prop(ink) = vec(1.0, 0.4, 0.2, 1.0)
prop(pace) = 200.0

loop {
    val t = AnimationClock.nowSeconds()
    ink = vec(0.6 + 0.4 * sin(t * 2), 0.6 + 0.4 * sin(t * 2 + 2), 0.6 + 0.4 * sin(t * 2 + 4), 1.0)
    pace = 220.0 + 180.0 * sin(t * 1.3)
    delay(16)
}
