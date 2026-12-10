import afield.lang.emu.*

val source =
    """
    01 LDN 20   ; A = -count
    02 STO 21
    03 LDN 21   ; A = count
    04 SUB 22   ; A = count - 1
    05 STO 20
    06 CMP      ; skip the jump once A < 0
    07 JMP 23   ; store[23] = 0, and CI is incremented first: back to line 1
    08 STP
    20 NUM 5
    22 NUM 1
    23 NUM 0
"""
val baby = SsemMachine(Ssem.assemble(source))
println("stopped after " + baby.run() + " steps; count = " + baby.store[20])
lines(baby.crt(), w = 340.0, h = 360.0)
