val size = 256
val count = size * size
val u = mojoBuffer("u", count)
val v = mojoBuffer("v", count)
val u2 = mojoBuffer("u2", count)
val v2 = mojoBuffer("v2", count)

// U everywhere, with a square of V in the middle to start the reaction
fun seed() {
    for (y in 0 until size) for (x in 0 until size) {
        val inside = x in 118..138 && y in 118..138
        u[y * size + x] = if (inside) 0.5f else 1f
        v[y * size + x] = if (inside) 0.25f else 0f
    }
    u2.copyFrom(u.toFloatArray())
    v2.copyFrom(v.toFloatArray())
}

seed()
var feed = 0.055
var kill = 0.062
controlGroup {
    slider("feed", 0.02, 0.07, step = 0.0005, initialValue = feed) { feed = it }
    slider("kill", 0.055, 0.067, step = 0.0005, initialValue = kill) { kill = it }
    button("start again") { if (it) seed() }
}

val kernels = mojo("kernels")

loop {
    kernels["gray_scott"](u, v, u2, v2, size, size, 40, feed, kill)
    showImg(Img(size, size, 1, v.toFloatArray()).colormap("magma", 0f, 0.4f))
}
