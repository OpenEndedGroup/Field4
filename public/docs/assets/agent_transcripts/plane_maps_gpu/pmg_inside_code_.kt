import afield.graphics.closures.*

var turns = 1.0
var size = 0.45
controlGroup("spiral") {
    slider("turns", min = -2.0, max = 2.0, step = 1.0, initialValue = turns) { turns = it }
    slider("size", min = 0.1, max = 0.7, initialValue = size) { size = it }
}

prop<ShaderMap>(spiral)
spiral = mapHere("spiral") {
    val step = ln(size)
    val lean = Complexd(1.0, turns * step / (2 * PI))
    val zoom = size.pow((renderer.frameCounter / 400.0) % 1.0)
    // where on the screen each place in the window comes from
    val back = gpuComplexMap { z ->
        val p = (z.ln() * lean).exp() * zoom
        // each screen is `size` times the last, so step out to the one that covers this place
        val reach = max(abs(p.re) * 0.75, abs(p.im))
        p / exp(floor(ln(reach) / step) * step)
    }
    back.reversed()
}

loop {
    if (renderer.frameCounter % 30 == 0L) markdown("spiral", "$spiral")
}
