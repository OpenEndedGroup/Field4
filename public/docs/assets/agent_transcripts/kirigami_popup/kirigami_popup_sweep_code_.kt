import afield.examples.chain.KirigamiPopUp

// Three sheets, each stretched through the same strains, every step relaxed from the last.
// Fine steps through the thresholds, then coarser ones out to 15%, where tiles would start to touch.
val strains = (0..40).map { it * 0.001 } + (1..22).map { 0.04 + it * 0.005 }
val thicknesses = [0.06, 0.08, 0.12]
val runs = thicknesses.map { t -> t to KirigamiPopUp.sheet(thickness = t).sweep(strains) }

val percent = strains.map { it * 100 }
val tilt =
    Chart(title = "tiles tilt once the sheet buckles", xLabel = "strain (%)", yLabel = "mean tile tilt (degrees)")
val stress = Chart(title = "and the sheet softens", xLabel = "strain (%)", yLabel = "stress / E (x 1000)")
val rows = StringBuilder()
for ((t, states) in runs) {
    val critical = KirigamiPopUp.threshold(states)
    val at4 = states.first { it.strain >= 0.04 - 1e-9 }
    val last = states.last()
    val flatTilt = states.filter { it.strain < critical / 2 }.maxOf { it.maxTilt }
    rows.append(
        "| t = $t | %.2f%% | %.4f | %.2f° | %.1f° | %.1f° | %.1f° |\n"
            .format(
                100 * critical,
                critical / ((t / 0.12) * (t / 0.12)),
                flatTilt,
                at4.meanTilt,
                last.meanTilt,
                last.maxTilt,
            ),
    )
    tilt.line("t = $t", percent, states.map { it.meanTilt })
    tilt.vrule(100 * critical, "%.2f%%".format(100 * critical))
    stress.line("t = $t", percent, states.map { 1000 * it.stress })
}
markdown(
    "thresholds",
    "| Sheet | Flat until strain | Threshold / (t / bridge)² | Largest tilt below half the threshold | Mean tilt at 4% | Mean tilt at 15% | Largest tilt at 15% |\n" +
        "| --- | --- | --- | --- | --- | --- | --- |\n" +
        rows,
)
display("tilt", tilt)
display("stress", stress)
