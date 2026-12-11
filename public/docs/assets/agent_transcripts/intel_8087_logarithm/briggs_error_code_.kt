import afield.lang.emu.*

lines(Briggs8087.errorCurve(maxStages = 24, samples = 40), w = 620.0, h = 320.0)

for (stages in [4, 8, 16]) {
    val raw = Briggs8087.errorUlps(0.61, stages, correct = false)
    val corrected = Briggs8087.errorUlps(0.61, stages, correct = true)
    println("ln 0.61, $stages stages: sum alone off by $raw, corrected off by $corrected units of 2^-64")
}
