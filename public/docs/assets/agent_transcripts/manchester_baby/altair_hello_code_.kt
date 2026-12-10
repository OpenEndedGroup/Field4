import afield.lang.emu.*

val source =
    """
            LXI H, msg
    next:   MOV A, M
            ORA A
            JZ done
    wait:   IN 0          ; 88-SIO status: bit 7 low when the terminal can take a byte
            ANI 80h
            JNZ wait
            MOV A, M
            OUT 1         ; 88-SIO data: one character to the terminal
            INX H
            JMP next
    done:   HLT
    msg:    DB "HELLO, WORLD", 13, 10, "THIS IS AN 8080 IN A FIELD BOX", 13, 10, 0
"""
val altair = I8080Machine(I8080.assemble(source))
println("halted after " + altair.run() + " instructions")
markdown("terminal", "~~~text\n" + altair.terminal.toString().replace("\r", "") + "~~~")
println(altair.dump(0, 64))
