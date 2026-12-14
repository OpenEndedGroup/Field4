# The Enigma machine

The Enigma I is a battery, a keyboard, a row of lamps and a handful of wires that change places
every time a key goes down. Press a key and current runs through a plugboard, three rotors and a
reflector, then back through the rotors and the plugboard to light a different letter. The rotors
turn before every press, so the same key lights a different lamp each time. This page builds the
machine up one part at a time in Field. Each figure is drawn from the machine's own state, so the
lit wire is the path the current actually takes.

[`Enigma`](reference/index.md) in `afield.lang.emu` is the Wehrmacht Enigma I with the published
wiring of rotors I to V and reflector B. `Machine(order, positions, rings, plugboard)` sets it up,
`press(key)` steps the rotors and traces one key press contact by contact, and `encipher(text)`
runs a whole message. The figures read that trace. The idea of building the machine up from a
single circuit comes from Raemond's
[German Enigma Machine Walkthrough](https://raemond.com/enigma/), which is worth reading alongside
this page. The code and drawings here are Field's own.

## One key press, all the way through

Here is the machine set to rotors I, II and III with the windows at `AAA`, and one press of `A`.
Read the figure from the right. The key sends current (amber) into the plugboard, then through the
right, middle and left rotors to the reflector on the far left, which turns it round. The current
comes back (cyan) through the rotors along different wires and lights lamp `B`. The faint wires are
every other path through the machine at this position:

```diffstatic_runner {data-lang=kotlin screenshot="assets/enigma/path.png" capture="box" open-outputs="true" wait="4.0" padding="20" embed=true alt="Five columns of 26 contacts on a dark background, labelled reflector B, rotors I, II and III and plugboard, each rotor filled with faint crossing wires. An amber path runs from key A on the right through the plugboard and the three rotors to the reflector, which loops it back, and a cyan path returns through the rotors to lamp B"}
:::static
import afield.lang.emu.*

val machine = Enigma.Machine(["I", "II", "III"], positions = "AAA")
val press = machine.press('A')

println("windows " + press.before + " -> " + press.after + ", key " + press.key + " lights " + press.lamp)
for (hop in press.hops) println(hop.stage.padEnd(10) + " " + ('A' + hop.input) + " -> " + ('A' + hop.output))

lines(Enigma.pathFigure(press), w = 720.0, h = 520.0)
```

The windows show `AAB`, not `AAA`: the right rotor turned before the current flowed. Pressing `A`
five times from `AAA` gives `BDZGO`, which is the standard check for an Enigma I simulator.

Pressing keys one after another is where the machine comes alive. Here it types `WETTERBERICHT`
from `ADU`, a little more than one key a second, with the current running out from the key to
the reflector and back before the lamp lights. Watch the windows above the rotors: the third press takes them from
`AEW` to `BFX`, the double step described further down, and every press reroutes the whole tangle,
so the two `T`s of `WETTER` take entirely different paths:

```diffstatic_runner {data-lang=kotlin capture="box" execution="launch" video="assets/enigma/typing.mp4" duration="16" fps="10" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="typing" wait="0.5" timeout="300" w="760" h="640" embed=true name="enigma-typing" alt="The five-column machine drawing animating once a second as WETTERBERICHT is typed from ADU: the window letters above the rotors step, through AEW to BFX on the third press, the faint wiring of each rotor shifts, and an amber path from each key runs to the reflector and back as a cyan path to a different lamp, while the ciphertext grows in the printed output below"}
import afield.lang.emu.*

val message = "WETTERBERICHT"
var machine = Enigma.Machine(["I", "II", "III"], positions = "ADU")
var press = machine.press(message[0])
var typed = 1
var cipher = "" + press.lamp
var start = System.nanoTime()
var drawn = -1

// Each key takes 1.4 s: the current travels one hop every 0.08 s, then the lamp stays lit.
// After the last letter the machine is reset to ADU and starts again.
loop {
    val t = (System.nanoTime() - start) / 1.0e9
    if (t > 1.4) {
        if (typed == message.length) {
            machine = Enigma.Machine(["I", "II", "III"], positions = "ADU")
            typed = 0
            cipher = ""
        }
        press = machine.press(message[typed])
        typed++
        cipher += press.lamp
        start = System.nanoTime()
        drawn = -1
    }
    val shown = minOf(9, (t / 0.08).toInt() + 1)
    if (shown != drawn) {
        drawn = shown
        if (shown == 9) println(press.before + " -> " + press.after + "   " + message.take(typed) + " -> " + cipher)
        lines(Enigma.pathFigure(press, shown = shown), channel = "typing", w = 720.0, h = 520.0)
    }
}
```

## One rotor

A rotor is a disc with 26 contacts on each face and a fixed tangle of wires between them. Drawn
flat, it is two rows of contacts with the wiring between them. When the rotor turns by one letter,
every wire moves one contact along, so the key that entered on one wire now enters on its
neighbour. Drag `position` to turn rotor I and watch the lit wire for key `A` jump:

```diffstatic_runner {data-lang=kotlin screenshot="assets/enigma/rotor.png" capture="box" open-outputs="true" wait="4.0" padding="20" embed=true alt="Rotor I drawn flat on a dark background: a row of 26 lettered contacts along the bottom and another along the top, joined by 26 faint curved wires, one of them lit amber from contact A at the bottom to the contact it leads to at the top, with a slider labelled position"}
:::static
import afield.lang.emu.*

fun draw(position: Int) = lines(Enigma.rotorFigure("I", position = 'A' + position, key = 'A'), w = 720.0, h = 250.0)

controlGroup("Rotor I") {
    slider("position", min = 0.0, max = 25.0, step = 1.0, initialValue = 1.0, significantDigits = 0) { draw(it.toInt()) }
}
displayOpen("Rotor I")
draw(1)
```

A single rotor that steps once per letter is a cipher that runs through 26 alphabets and then
repeats, and a fast operator would type 26 letters in a few seconds. That is why the machine has
three rotors.

## The reflector: encrypt is decrypt

The reflector at the left-hand end has contacts on one side only, wired in 13 pairs. It sends the
current back the way it came, through different wires. That has two consequences. If key `A`
lights `B` at some position, key `B` lights `A` at the same position, because the current runs the
same wires the other way round. So an operator deciphers by setting the same start position and
typing the ciphertext. And no letter can ever light its own lamp, because the reflector never
connects a contact to itself:

```diffstatic_runner {data-lang=kotlin screenshot="assets/enigma/reflector.png" capture="box" open-outputs="true" wait="3.0" padding="20" embed=true alt="A text panel: a German weather message, the ciphertext from the same machine, the ciphertext typed back into a machine at the same start giving the original message, and a count of zero letters that came out as themselves in 16,900 positions"}
:::static
import afield.lang.emu.*

fun machine() = Enigma.Machine(["II", "IV", "V"], positions = "BLA", rings = "BUL", plugboard = "AV BS CG DL FU HZ IN KM OW RX")

val plain = "WETTERVORHERSAGEBISKAYA"
val cipher = machine().encipher(plain)
val back = machine().encipher(cipher)

val m = machine()
var selfLetters = 0
repeat(16900) {
    m.step()
    for (c in 0 until 26) if (m.scramble(c) == c) selfLetters++
}

markdown(
    "reflector",
    "Plain: `$plain`\n\n" +
        "Cipher: `$cipher`\n\n" +
        "Cipher typed back in: `$back`\n\n" +
        "Letters that lit their own lamp, over 16,900 positions: **$selfLetters**",
)
```

The second property was a weakness. A codebreaker who guessed a word in the message could rule out
every place where a letter of the guess sat over the same letter of the ciphertext. That is the
basis of the crib search at the end of this page.

## Three rotors and the double step

The rotors step like an odometer, with one difference. The right rotor turns on every press. Each
rotor has a notch, and when the right rotor's notch is in the window, a pawl catches it and kicks
the middle rotor along as well. The middle rotor's notch works the same way on the left rotor. But
the pawl that pushes the left rotor rests on the middle rotor's notch, so when it engages it
pushes the middle rotor too. The middle rotor therefore steps on two presses in a row. Starting
from `ADU` with rotors I, II and III (notches at Q, E and V):

```diffstatic_runner {data-lang=kotlin screenshot="assets/enigma/stepping.png" capture="box" open-outputs="true" wait="3.0" padding="20" embed=true alt="A table of rotor windows on a dark background, one row per key press: ADU, ADV, AEW, BFX, BFY, BFZ, BFA. Letters that moved on each press are lit, with the move from ADV to AEW marked as the right notch kicking the middle rotor and the move from AEW to BFX marked as the double step"}
:::static
import afield.lang.emu.*

lines(Enigma.steppingFigure("ADU", presses = 6), w = 420.0, h = 260.0)
println("rotor positions before they repeat: " + Enigma.period(["I", "II", "III"]))
```

`ADV` to `AEW` is the right rotor's notch kicking the middle one. `AEW` to `BFX` is the double
step: the middle rotor's notch is now in its window, so it and the left rotor both move. Because
of the double step, the middle rotor spends only one press at its notch position instead of 26.
So the cycle is 26 · 25 · 26 = 16,900 presses rather than 26³ = 17,576. `period()` counts them.

## Ring settings and the plugboard

Two more settings change the wiring without changing the rotors. The ring setting (Ringstellung)
turns a rotor's wiring relative to the letters printed on it and to its notch. The plugboard
(Steckerbrett) swaps pairs of letters before and after the rotors. Ten cables were standard,
which multiplies the key space by about 150 million million. Here is the same key press as in the
first figure, with rings `BUL` and ten plugboard cables. The violet wires in the plugboard column
are the cables:

```diffstatic_runner {data-lang=kotlin screenshot="assets/enigma/plugboard.png" capture="box" open-outputs="true" wait="4.0" padding="20" embed=true alt="The same five-column machine drawing as the first figure with ring settings and a plugboard: ten violet cables cross the plugboard column, and the amber and cyan current paths run through different wires from before"}
:::static
import afield.lang.emu.*

val machine = Enigma.Machine(["I", "II", "III"], positions = "AAA", rings = "BUL", plugboard = "AV BS CG DL FU HZ IN KM OW RX")
val press = machine.press('A')
println("key " + press.key + " lights " + press.lamp + " with plugboard " + machine.plugboardPairs())
lines(Enigma.pathFigure(press), w = 720.0, h = 520.0)
```

## Sliding a crib

A crib is a guess at some plaintext. Weather reports, for example, often contained `WETTERBERICHT`
("weather report"). Slide the crib along the ciphertext. Any position where one of its letters sits
over the same letter of the ciphertext is impossible, because the Enigma never enciphers a letter
to itself. The red crossed letters are those clashes, and the green rows are the positions that
survive. Here the message was enciphered from `QEV`:

```diffstatic_runner {data-lang=kotlin screenshot="assets/enigma/crib.png" capture="box" open-outputs="true" wait="4.0" padding="20" embed=true alt="A ciphertext along the top of a dark panel and below it the crib WETTERBERICHT repeated once per offset, sliding one letter right each row; letters that coincide with the ciphertext letter above them are red and struck through, and rows without any clash are highlighted green"}
:::static
import afield.lang.emu.*

val plain = "KEINEBESONDERENEREIGNISSEWETTERBERICHT"
val cipher = Enigma.Machine(["I", "II", "III"], positions = "QEV").encipher(plain)
val crib = "WETTERBERICHT"

lines(Enigma.cribFigure(cipher, crib), w = 720.0, h = 500.0)

val survivors = Enigma.cribAlignments(cipher, crib).filter { it.possible }.map { it.offset }
println("cipher " + cipher)
println("offsets that survive: " + survivors)
for (offset in survivors) println("offset " + offset + ": start positions " + Enigma.searchStart(cipher, crib, offset))
```

For each surviving offset, `searchStart` tries all 17,576 start positions with the rotor order
known and no plugboard, and keeps those under which the crib enciphers to the ciphertext. Here it finds two, `QDV` and `QEV`. They differ only in the middle rotor, which does not move during these 13 letters, so the crib cannot tell them apart. A longer crib, or the rest of the message, settles which one it is. The
British bombes did a version of this electromechanically. They also had to defeat the plugboard,
which they did by following loops of letters in the crib that the plugboard could not hide. That
part is not modelled here.

## Where to go next

* Open the [enigma_machine](agent_transcripts.md#enigma_machine) starting point for the machine
  drawing with a key-press slider, the rotor and the crib search in one document.
* Raemond's [German Enigma Machine Walkthrough](https://raemond.com/enigma/) builds the machine
  up from a bulb with interactive diagrams.
* [The Manchester Baby](manchester_baby.md) for the other machines in `afield.lang.emu`: the
  Baby, an [8080 in an Altair](manchester_baby.md#an-8080-and-the-altair-terminal) and the
  [8087's logarithm](manchester_baby.md#the-8087-takes-a-logarithm). They keep a record the way
  `press` does: the Baby and the 8080 log every memory write in `writes`, and `Briggs8087.trace`
  keeps every stage, so their figures are drawn from what the machine did.
