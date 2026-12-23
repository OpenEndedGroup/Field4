import afield.audio.engine.WavFloatArrayWriter
import afield.audio.modal.*

// Two modes of the same symmetry come within a third of a semitone and part again.
val family = DrumFamily(-0.3..0.3, -0.3..0.3, uSamples = 13, vSamples = 13) { u, v -> PolarShape.of(u, v) }

/*
Ring the lower of the two alone, bend the drum past the place in `sweep` seconds, and let it ring on.
The pickup sits where both modes move about equally. Across is time and up is pitch. Each line is a
mode, thick when it holds the energy.
*/
val out = ArrayList<FLine>()
for ((panel, sweep) in [2.0, 0.02].withIndex()) {
    var pose = family.at(0.15, 0.2)
    val drum = ModalDrum(pose, fundamental = 220.0, alpha = 0.4, beta = 0.02, pickupX = -0.65, pickupY = 0.0)
    drum.ring(5)
    var next = 0.0
    var energy = [0.0]
    val sound =
        drum.record(3.5) { seconds ->
            val u = 0.15 + 0.13 * ((seconds - 0.5) / sweep).coerceIn(0.0, 1.0)
            pose = family.follow(pose, u, 0.2)
            drum.retune(pose)

            val now = drum.ringing
            if (now != null && seconds >= next) {
                next += 0.02
                val order = (now.modes as DrumPose).byPitch()
                energy = order.map { now.levels[it] * now.levels[it] }
                for (rank in 5..6) {
                    val share = energy[rank] / energy.sum()
                    val x = panel * 620 + 160 * seconds
                    val y = -4500 * ln(now.modes.ratios()[order[rank]] / 2.4) / ln(2.0)
                    out +=
                        fline {
                            moveTo(x, y)
                            lineTo(x + 3.2, y)
                        }
                            .apply {
                                color = if (rank == 5) vec(1.0, 0.65, 0.25, 1.0) else vec(0.4, 0.7, 1.0, 1.0)
                                thickness = 1 + 11 * share
                            }
                }
            }
        }
    display("in $sweep s", WavFloatArrayWriter.encodeMono16(sound, 44100))
    println(
        "in $sweep s: ${(100 * energy[5] / energy.sum()).f1}% in the lower mode, ${(100 * energy[6] / energy.sum()).f1}% in the upper",
    )
}
lines(out, w = 600.0, h = 280.0, fitToSize = true)
