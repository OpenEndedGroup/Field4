import afield.examples.audio.WaveformMorphStudies

val recovery = WaveformMorphStudies.syntheticRecovery()
val phase = (0..128).map { it / 128.0 }
val known = recovery.known.phaseMap()
val fitted = recovery.fitted.phaseMap()
showSignals(
    "Known" to phase.map { known.at(it) - it },
    "Fitted" to phase.map { fitted.at(it) - it },
    x = phase,
    xTitle = "Reference phase (cycles)",
    yTitle = "Displacement (cycles)",
)
println("Rotation RMSE: ${recovery.shiftError}, elastic: ${recovery.warpError}")
