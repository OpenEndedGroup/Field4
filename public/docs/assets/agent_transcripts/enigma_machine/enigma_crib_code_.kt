import afield.lang.emu.*

val plain = "KEINEBESONDERENEREIGNISSEWETTERBERICHT"
val cipher = Enigma.Machine(["I", "II", "III"], positions = "QEV").encipher(plain)
val crib = "WETTERBERICHT"

lines(Enigma.cribFigure(cipher, crib), w = 720.0, h = 500.0)

val survivors = Enigma.cribAlignments(cipher, crib).filter { it.possible }.map { it.offset }
println("offsets that survive: " + survivors)
for (offset in survivors) println("offset " + offset + ": start positions " + Enigma.searchStart(cipher, crib, offset))
