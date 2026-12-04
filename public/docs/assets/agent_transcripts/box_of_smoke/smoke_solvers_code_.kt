/*
Compares the two pressure solvers at a cold start, where Jacobi is weakest: its sweeps
only pass information one cell per sweep, so the large-scale part of the divergence
lingers. A multigrid V-cycle smooths, hands the leftover error to a grid half the size,
and so on down to a few cells, then interpolates the corrections back up. For each
setting this measures the divergence left after one frame's projection, and the GPU time
of the pressure passes (sampled every 60 frames; the median of three), and plots one
against the other. Then, warm-started, it quadruples the buoyancy for one frame and
measures that frame, the case where last frame's pressure is the least help.
*/
val jacobi = [10, 20, 40, 80, 160]
val cycles = [1, 2, 3, 4]
val s = smoke.settings
val running = s.pressureSolver to s.pressureIterations

frames {
    suspend fun measure(solver: SmokePressureSolver, n: Int): Pair<SmokeDivergenceReport, Double> {
        s.warmStart = false
        s.pressureSolver = solver
        if (solver == SmokePressureSolver.MULTIGRID) s.multigridCycles = n else s.pressureIterations = n
        repeat(65) { frame() }
        val ms = (1..3).map {
            repeat(61) { frame() }
            smoke.pressureMilliseconds ?: Double.NaN
        }
        return smoke.measureDivergence().await() to ms.sorted()[1]
    }
    val j = jacobi.map { measure(SmokePressureSolver.JACOBI, it) }
    val m = cycles.map { measure(SmokePressureSolver.MULTIGRID, it) }
    (j + m).forEach { (r, ms) -> println("$r; GPU %.2f ms".format(ms)) }

    s.warmStart = true
    for ((solver, n) in [SmokePressureSolver.JACOBI to 40, SmokePressureSolver.MULTIGRID to 2]) {
        s.pressureSolver = solver
        if (solver == SmokePressureSolver.MULTIGRID) s.multigridCycles = n else s.pressureIterations = n
        repeat(120) { frame() }
        val steady = smoke.measureDivergence().await()
        val buoyancy = s.buoyancy
        s.buoyancy = buoyancy * 4
        val jump = smoke.measureDivergence().await()
        s.buoyancy = buoyancy
        println(
            "warm ${solver.name.lowercase()} $n: steady ${"%.2e".format(steady.rmsAfter)}, buoyancy x4 ${"%.2e".format(jump.rmsAfter)}",
        )
    }
    s.pressureSolver = running.first
    s.pressureIterations = running.second

    val chart = Chart(
        title = "divergence left for the GPU time spent",
        xLabel = "pressure passes, GPU ms",
        yLabel = "rms divergence after",
        note = "cold start, 256 × 384",
    ).also { it.yKind = ScaleKind.LOG }
        .line("Jacobi, 10 to 160 sweeps", j.map { it.second }, j.map { it.first.rmsAfter.toDouble() })
        .points("Jacobi, 10 to 160 sweeps", j.map { it.second }, j.map { it.first.rmsAfter.toDouble() })
        .line("multigrid, 1 to 4 V-cycles", m.map { it.second }, m.map { it.first.rmsAfter.toDouble() })
        .points("multigrid, 1 to 4 V-cycles", m.map { it.second }, m.map { it.first.rmsAfter.toDouble() })
    display("solvers", chart)
    displayOpen("solvers")
}
