import afield.lang.emu.*

val source =
    """
    01 LDN 27   ; r = N
    02 STO 31
    03 LDN 31
    04 STO 29
    05 LDN 29   ; r = r - b, until r < 0
    06 STO 31
    07 LDN 31
    08 SUB 28
    09 STO 29
    10 CMP
    11 JMP 23
    12 LDN 29   ; A = -(r + b), the remainder negated
    13 SUB 28
    14 CMP
    15 STP      ; remainder 0: b divides N
    16 LDN 28   ; b = b - 1, start again
    17 STO 31
    18 LDN 31
    19 SUB 30
    20 STO 28
    21 JMP 22
    22 NUM 0
    23 NUM 4
    27 NUM 36
    28 NUM 35
    30 NUM 1
"""
val baby = SsemMachine(Ssem.assemble(source))
println("running the highest-factor search for 36")
frames {
    while (!baby.stopped) {
        repeat(4) { baby.step() }
        lines(baby.crt(), w = 340.0, h = 360.0)
        delay(50)
    }
}
