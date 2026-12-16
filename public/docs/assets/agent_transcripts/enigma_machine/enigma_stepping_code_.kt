import afield.lang.emu.*

lines(Enigma.steppingFigure("ADU", presses = 6), w = 420.0, h = 260.0)
println("rotor positions before they repeat: " + Enigma.period(["I", "II", "III"]))
