import afield.graphics.render.color
import afield.simulation.physics.*

// a sheet lying flat, pinned at its two far corners, so it falls and swings
fun sheet(): ImplicitCloth {
    val cloth = ImplicitCloth.grid(14, 14, spacing = 0.08, stiffness = 800.0)
    for (i in 0 until cloth.n) {
        cloth.x[3 * i + 2] = -cloth.x[3 * i + 1]
        cloth.x[3 * i + 1] = 0.0
    }
    return cloth
}

val names = ["VBD", "Newton-CG"]
val tints = [vec(0.35, 0.75, 1.0, 1.0), vec(1.0, 0.6, 0.25, 1.0)]
var cloths = names.map { sheet() }
var budget = 4
var frame = 0

slider("iterations per step", min = 1.0, max = 30.0, step = 1.0, initialValue = 4.0) { budget = it.toInt() }

loop {
    // start again every 240 steps so the fall is seen again
    if (frame % 240 == 0) cloths = names.map { sheet() }
    frame++
    val picture = ArrayList<FLine>()
    val stats = ArrayList<String>()
    for ((k, cloth) in cloths.withIndex()) {
        val t0 = System.nanoTime()
        cloth.beginStep()
        repeat(budget) { if (k == 0) cloth.vbdIteration() else cloth.newtonIteration() }
        val residual = cloth.residual()
        cloth.endStep()
        val ms = (System.nanoTime() - t0) * 1e-6
        // seen from the front and a little from the side, the sheets side by side
        val f = FLine()
        for (s in 0 until cloth.springs.size / 2) {
            if (cloth.stiffness[s] < 100.0) continue
            val a = cloth.springs[2 * s]
            val b = cloth.springs[2 * s + 1]
            f.moveTo(k * 280 + 120 * (cloth.x[3 * a] + 0.5 * cloth.x[3 * a + 2]), -120 * cloth.x[3 * a + 1])
            f.lineTo(k * 280 + 120 * (cloth.x[3 * b] + 0.5 * cloth.x[3 * b + 2]), -120 * cloth.x[3 * b + 1])
        }
        f.color = tints[k]
        picture += f
        stats += "${names[k]}: |grad E| ${"%.1e".format(residual)}, ${ms.f1} ms"
    }
    lines(picture, channel = "drape", w = 560.0, h = 420.0)
    display(
        "stats",
        "<div style='font:13px monospace'>$budget iterations per step &nbsp; " +
            stats.joinToString(" &nbsp; ") +
            "</div>",
    )
}
