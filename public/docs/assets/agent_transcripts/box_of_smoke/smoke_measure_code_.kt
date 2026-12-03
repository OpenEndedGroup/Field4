/*
Measures the projection. For each sweep count, the solve starts from zero pressure
(no warm start), runs a few frames, and then one frame's velocity is read back
before and after the projection; the divergence of both is recomputed on the CPU.
The last row is the running setting, 40 sweeps starting from the previous frame's
pressure, which is what the picture uses.
*/
val sweeps = [0, 1, 4, 16, 40, 160]
val running = smoke.settings.pressureIterations

frames {
    val rows = mutableListOf<SmokeDivergenceReport>()
    for (n in sweeps) {
        smoke.settings.warmStart = false
        smoke.settings.pressureIterations = n
        repeat(3) { frame() }
        rows += smoke.measureDivergence().await()
    }
    smoke.settings.warmStart = true
    smoke.settings.pressureIterations = running
    repeat(60) { frame() }
    rows += smoke.measureDivergence().await()

    rows.forEach { println("$it") }
    val table =
        rows.joinToString("\n") { r ->
            "| ${r.iterations}${if (r.warmStart) " warm" else ""} | %.2e | %.2e | %.0f× |"
                .format(r.rmsBefore, r.rmsAfter, r.reduction)
        }
    markdown(
        "divergence",
        "| sweeps | rms div before | rms div after | reduction |\n| --- | --- | --- | --- |\n$table",
    )
    displayOpen("divergence")
}
