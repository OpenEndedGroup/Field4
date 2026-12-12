@file:afield.runtime.completion.CompletionCategory("Simulation")

package afield.lang.emu

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.graphics.text.layoutText
import afield.graphics.text.toFLines
import afield.graphics.text.typeface
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import java.awt.Font

/**
 * The Wehrmacht Enigma I, from the published wiring of rotors I, II and III and reflector B, with
 * a trace of every contact a key press passes through so a figure can draw the current path.
 *
 * A key press first steps the rotors (the right one always; the middle one when the right one's
 * notch is in the window, and again on the next press together with the left one: the double
 * step), then sends current through the plugboard, the three rotors right to left, the reflector,
 * the rotors back left to right and the plugboard again to a lamp. Because the reflector is an
 * involution with no fixed point, so is the whole machine at any one position: enciphering is
 * deciphering, and no letter ever comes out as itself.
 *
 * Letters are indices 0..25. Rotor order is given left to right, as the operator reads the windows.
 *
 * ```kotlin
 * val m = Enigma.Machine(listOf("I", "II", "III"), positions = "AAA")
 * println(m.encipher("AAAAA"))      // BDZGO
 * val t = m.press('A')              // the path of one key press
 * lines(Enigma.pathFigure(t))
 * ```
 */
object Enigma {
    /** A rotor's wiring (where each entry contact leads, from the right-hand side) and the letter in the window at which it kicks its left neighbour. */
    class Rotor(val name: String, val wiring: String, val notch: Char) {
        val forward = IntArray(26) { wiring[it] - 'A' }
        val backward = IntArray(26).also { b -> for (i in 0 until 26) b[forward[i]] = i }
    }

    /** Rotors I-V of the Enigma I and M3, with their turnover notches. */
    val rotors: Map<String, Rotor> = listOf(
        Rotor("I", "EKMFLGDQVZNTOWYHXUSPAIBRCJ", 'Q'),
        Rotor("II", "AJDKSIRUXBLHWTMCQGZNPYFVOE", 'E'),
        Rotor("III", "BDFHJLCPRTXVZNYEIWGAKMUSQO", 'V'),
        Rotor("IV", "ESOVPZJAYQUIRHXLNFTGKDCMWB", 'J'),
        Rotor("V", "VZBRGITYUPSDNHLXAWMJQOFECK", 'Z'),
    ).associateBy { it.name }

    /** Reflector B (UKW-B), the one in service from 1937. */
    const val REFLECTOR_B = "YRUHQSLDPXNGOKMIEBFZCWVJAT"

    /** One contact the current passes through: the stage, and the letter index entering and leaving it (in the machine's fixed frame). */
    data class Hop(val stage: String, val input: Int, val output: Int)

    /** One key press: the window letters before and after stepping, the path, and the lamp that lit. */
    data class Press(val key: Char, val before: String, val after: String, val hops: List<Hop>, val lamp: Char, val stepped: List<Boolean>, val machine: Machine)

    /** Where a crib may sit under a ciphertext: [offset], and the positions where a letter would encipher to itself, which rule it out. */
    data class Alignment(val offset: Int, val clashes: List<Int>) {
        val possible get() = clashes.isEmpty()
    }

    /**
     * A machine with rotors [order] (left to right), [rings] (Ringstellung, as letters) and window
     * [positions], reflector [reflector] and a plugboard given as space-separated letter pairs,
     * such as `"AB CD EF"`.
     */
    class Machine(
        val order: List<String> = listOf("I", "II", "III"),
        positions: String = "AAA",
        val rings: String = "AAA",
        plugboard: String = "",
        val reflector: String = REFLECTOR_B,
    ) {
        val wheels = order.map { rotors[it] ?: error("unknown rotor $it, have ${rotors.keys}") }
        /** The window letters as indices, left to right. */
        val pos = IntArray(3) { positions.uppercase()[it] - 'A' }
        val plug = IntArray(26) { it }
        private val ring = IntArray(3) { rings.uppercase()[it] - 'A' }
        private val refl = IntArray(26) { reflector[it] - 'A' }

        init {
            require(order.size == 3 && positions.length == 3 && rings.length == 3) { "three rotors, three positions, three rings" }
            for (pair in plugboard.uppercase().split(' ').filter { it.isNotBlank() }) {
                require(pair.length == 2) { "plugboard pairs are two letters: $pair" }
                val a = pair[0] - 'A'; val b = pair[1] - 'A'
                require(plug[a] == a && plug[b] == b && a != b) { "letter used twice in plugboard: $pair" }
                plug[a] = b; plug[b] = a
            }
        }

        /** The window letters, such as `"ADU"`. */
        val windows: String get() = pos.joinToString("") { ('A' + it).toString() }

        /** Advance the rotors as one key press does, before the current flows; returns which of the three moved. */
        fun step(): List<Boolean> {
            val midAtNotch = pos[1] == wheels[1].notch - 'A'
            val rightAtNotch = pos[2] == wheels[2].notch - 'A'
            val moved = listOf(midAtNotch, midAtNotch || rightAtNotch, true)
            for (i in 0 until 3) if (moved[i]) pos[i] = (pos[i] + 1) % 26
            return moved
        }

        private fun through(i: Int, c: Int, back: Boolean): Int {
            val shift = pos[i] - ring[i]
            val inn = Math.floorMod(c + shift, 26)
            val out = if (back) wheels[i].backward[inn] else wheels[i].forward[inn]
            return Math.floorMod(out - shift, 26)
        }

        /** The permutation the machine applies at its current position, without stepping: index in, lamp index out. */
        fun scramble(c: Int): Int = path(c).last().output

        private fun path(c: Int): List<Hop> {
            val hops = ArrayList<Hop>()
            var x = c
            fun hop(stage: String, y: Int) { hops += Hop(stage, x, y); x = y }
            hop("plugboard", plug[x])
            for (i in 2 downTo 0) hop(order[i], through(i, x, back = false))
            hop("reflector", refl[x])
            for (i in 0..2) hop(order[i], through(i, x, back = true))
            hop("plugboard", plug[x])
            return hops
        }

        /** Press [key]: step, then trace the current to its lamp. */
        fun press(key: Char): Press {
            val before = windows
            val moved = step()
            val hops = path(key.uppercaseChar() - 'A')
            return Press(key.uppercaseChar(), before, windows, hops, 'A' + hops.last().output, moved, copy())
        }

        /** Encipher (or decipher, which is the same) the letters of [text]; anything else is dropped. */
        fun encipher(text: String): String = text.uppercase().filter { it in 'A'..'Z' }.map { press(it).lamp }.joinToString("")

        /** An independent machine in the same state. */
        fun copy(): Machine = Machine(order, windows, rings, plugboardPairs(), reflector)

        /** The plugboard as space-separated pairs. */
        fun plugboardPairs(): String = (0 until 26).filter { plug[it] > it }.joinToString(" ") { "${'A' + it}${'A' + plug[it]}" }
    }

    /** Key presses until the rotor positions first repeat, starting from [positions]: 26 · 25 · 26 = 16,900 for any order of I-V. */
    fun period(order: List<String> = listOf("I", "II", "III"), positions: String = "AAA"): Int {
        val m = Machine(order, positions)
        val start = m.windows
        var n = 0
        do { m.step(); n++ } while (m.windows != start && n < 20000)
        return n
    }

    /** The window letters after each of [presses] key presses from [positions], the start included. */
    fun windowsAfter(order: List<String> = listOf("I", "II", "III"), positions: String, presses: Int): List<String> {
        val m = Machine(order, positions)
        return listOf(m.windows) + (1..presses).map { m.step(); m.windows }
    }

    /**
     * Every place [crib] could sit under [cipher], with the letters that would have to encipher to
     * themselves there. An alignment with any clash is impossible, which is the first thing a
     * cryptanalyst at Bletchley Park checked by sliding the crib along the message.
     */
    fun cribAlignments(cipher: String, crib: String): List<Alignment> {
        val c = cipher.uppercase().filter { it in 'A'..'Z' }
        val p = crib.uppercase().filter { it in 'A'..'Z' }
        return (0..c.length - p.length).map { off -> Alignment(off, p.indices.filter { p[it] == c[off + it] }) }
    }

    /**
     * A bombe-like search without a plugboard: every start position of rotors [order] at [rings]
     * under which [crib] at [offset] enciphers to the matching stretch of [cipher]. Returns the
     * window letters of each one (a crib that never moves the middle rotor leaves several).
     */
    fun searchStart(cipher: String, crib: String, offset: Int, order: List<String> = listOf("I", "II", "III"), rings: String = "AAA"): List<String> {
        val c = cipher.uppercase().filter { it in 'A'..'Z' }
        val p = crib.uppercase().filter { it in 'A'..'Z' }
        val hits = ArrayList<String>()
        for (n in 0 until 26 * 26 * 26) {
            val start = "${'A' + n / 676}${'A' + n / 26 % 26}${'A' + n % 26}"
            val m = Machine(order, start, rings)
            repeat(offset) { m.step() }
            if (p.indices.all { m.step(); 'A' + m.scramble(p[it] - 'A') == c[offset + it] }) hits += start
        }
        return hits
    }

    // ---- drawings ----

    private val paper = vec(0.07, 0.07, 0.09, 1.0)
    private val grid = vec(0.24, 0.24, 0.28, 1.0)
    private val faintWire = vec(0.45, 0.45, 0.52, 0.35)
    private val amber = vec(1.0, 0.72, 0.25, 1.0)
    private val cyan = vec(0.35, 0.8, 1.0, 1.0)
    private val dim = vec(0.55, 0.55, 0.6, 1.0)
    private val green = vec(0.45, 1.0, 0.55, 1.0)
    private val red = vec(1.0, 0.35, 0.3, 1.0)
    private val ink = vec(0.9, 0.9, 0.92, 1.0)

    private fun label(text: String, x: Double, y: Double, colour: Vec4, size: Double = 12.0): List<FLine> = runCatching {
        layoutText(text, typeface(Font.MONOSPACED, size))
            .toFLines(color = colour, thickness = 0.0, filled = true, stroked = false)
            .map { line -> line.transform { p -> vec(p.x + x, p.y + y, p.z) } }
    }.getOrElse { emptyList() }

    private fun rect(x: Double, y: Double, w: Double, h: Double, c: Vec4, fill: Boolean = true) = FLine().apply {
        moveTo(x, y).lineTo(x + w, y).lineTo(x + w, y + h).lineTo(x, y + h).close()
        if (fill) { filled = true; stroked = false } else thickness = 1.0
        color = c
    }

    private fun wire(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4, t: Double) = FLine().apply {
        val mx = (x0 + x1) / 2
        moveTo(x0, y0).cubicTo(mx, y0, mx, y1, x1, y1)
        color = c; thickness = t
    }

    /**
     * One key press drawn through the whole machine. Columns left to right: reflector, the left,
     * middle and right rotors, the plugboard, and the keys and lamps. Each rotor is drawn flat
     * with all 26 of its internal wires, at the position it is in after stepping, so the faint
     * wiring is the machine's state; the current from the key is amber on its way in and cyan on
     * its way back to the lamp. [shown] (0..9) draws only the first that many hops of the path, so
     * an animation can let the current travel; the lamp lights only when all nine are shown.
     */
    fun pathFigure(p: Press, w: Double = 720.0, h: Double = 520.0, shown: Int = 9): List<FLine> {
        val m = p.machine
        val out = ArrayList<FLine>()
        out += rect(0.0, 0.0, w, h, paper)
        val top = 46.0; val bottom = h - 20.0
        fun y(i: Int) = top + (bottom - top) * (i + 0.5) / 26
        // column x edges: reflector, L, M, R, plugboard, keys
        val colW = (w - 120.0) / 5
        val x0 = 60.0
        fun left(c: Int) = x0 + c * colW + 14
        fun right(c: Int) = x0 + (c + 1) * colW - 14
        val names = listOf("reflector B") + m.order.mapIndexed { i, n -> "$n  ring ${m.rings[i]}" } + listOf("plugboard")
        names.forEachIndexed { c, n -> out += label(n, left(c), 18.0, dim, 11.0) }
        for (i in 0 until 3) out += label("window ${m.windows[i]}", left(i + 1), 34.0, amber, 11.0)
        // static contacts on every column edge
        for (c in 0..4) for (i in 0 until 26) {
            if (c > 0) out += rect(left(c) - 2, y(i) - 2, 4.0, 4.0, grid)
            out += rect(right(c) - 2, y(i) - 2, 4.0, 4.0, grid)
        }
        // faint internal wiring
        val ref = m.reflector.map { it - 'A' }
        for (i in 0 until 26) if (ref[i] > i) out += FLine().apply {
            val xr = right(0); val r = (y(ref[i]) - y(i)) / 2; val bulge = 8.0 + r * 0.55
            moveTo(xr, y(i)).cubicTo(xr - bulge, y(i), xr - bulge, y(ref[i]), xr, y(ref[i])); color = faintWire; thickness = 0.8
        }
        for (r in 0 until 3) for (i in 0 until 26) out += wire(right(r + 1), y(i), left(r + 1), y(m.scrambleOne(r, i)), faintWire, 0.8)
        for (i in 0 until 26) out += wire(right(4), y(i), left(4), y(m.plug[i]), if (m.plug[i] != i) vec(0.6, 0.5, 0.9, 0.7) else faintWire, if (m.plug[i] != i) 1.4 else 0.8)
        // gaps between columns: straight
        for (c in 0..3) for (i in 0 until 26) out += FLine().apply { moveTo(right(c), y(i)).lineTo(left(c + 1), y(i)); color = grid; thickness = 0.5 }
        // the path
        val hops = p.hops
        fun lit(c: Int, a: Int, b: Int, col: Vec4) {
            if (c == 0) out += FLine().apply {
                val xr = right(0); val r = kotlin.math.abs(y(b) - y(a)) / 2; val bulge = 8.0 + r * 0.55
                moveTo(xr, y(a)).cubicTo(xr - bulge, y(a), xr - bulge, y(b), xr, y(b)); color = vec(1.0, 1.0, 1.0, 1.0); thickness = 2.5
            } else out += wire(right(c), y(a), left(c), y(b), col, 2.5)
        }
        // in: plug (col 4), R (3), M (2), L (1)
        if (shown >= 1) lit(4, hops[0].input, hops[0].output, amber)
        for (k in 1..3) if (shown > k) { out += FLine().apply { moveTo(right(4 - k), y(hops[k].input)).lineTo(left(5 - k), y(hops[k].input)); color = amber; thickness = 2.5 }; lit(4 - k, hops[k].input, hops[k].output, amber) }
        if (shown > 4) {
            out += FLine().apply { moveTo(right(0), y(hops[4].input)).lineTo(left(1), y(hops[4].input)); color = amber; thickness = 2.5 }
            lit(0, hops[4].input, hops[4].output, amber)
        }
        for (k in 5..7) if (shown > k) { out += FLine().apply { moveTo(right(k - 5), y(hops[k].input)).lineTo(left(k - 4), y(hops[k].input)); color = cyan; thickness = 2.5 }; out += wire(left(k - 4), y(hops[k].input), right(k - 4), y(hops[k].output), cyan, 2.5) }
        val lampLit = shown > 8
        if (lampLit) {
            out += FLine().apply { moveTo(right(3), y(hops[8].input)).lineTo(left(4), y(hops[8].input)); color = cyan; thickness = 2.5 }
            out += wire(left(4), y(hops[8].input), right(4), y(hops[8].output), cyan, 2.5)
        }
        // keys and lamps
        val kx = right(4) + 20
        for (i in 0 until 26) {
            val c = when { i == hops[0].input -> amber; lampLit && i == hops[8].output -> cyan; else -> dim }
            out += label("${'A' + i}", kx, y(i) + 4, c, 11.0)
        }
        out += label("key ${p.key}", kx + 16, y(hops[0].input) + 4, amber, 11.0)
        if (lampLit) out += label("lamp ${p.lamp}", kx + 16, y(hops[8].output) + 4, cyan, 11.0)
        return out
    }

    private fun Machine.scrambleOne(r: Int, i: Int): Int {
        // where contact i on the right face of rotor r leads on its left face, at the current position
        val shift = pos[r] - (rings[r] - 'A')
        return Math.floorMod(wheels[r].forward[Math.floorMod(i + shift, 26)] - shift, 26)
    }

    /**
     * One rotor drawn flat: its right face along the bottom, its left face along the top, the 26
     * wires between them, and the alphabet ring above. Moving to the next [position] slides the
     * whole wiring one contact to the side; the wire from [key] is lit.
     */
    fun rotorFigure(name: String = "I", position: Char = 'A', key: Char = 'A', w: Double = 720.0, h: Double = 250.0): List<FLine> {
        val r = rotors[name] ?: error("unknown rotor $name")
        val shift = position.uppercaseChar() - 'A'
        val out = ArrayList<FLine>()
        out += rect(0.0, 0.0, w, h, paper)
        val left = 24.0; val right = w - 24.0
        fun x(i: Int) = left + (right - left) * (i + 0.5) / 26
        val yTop = 70.0; val yBot = h - 50.0
        out += label("rotor $name at $position: contacts entering from the right (bottom) and leaving to the left (top)", left, 20.0, dim, 11.0)
        val k = key.uppercaseChar() - 'A'
        for (i in 0 until 26) {
            val o = Math.floorMod(r.forward[(i + shift) % 26] - shift, 26)
            val on = i == k
            out += FLine().apply {
                moveTo(x(i), yBot).cubicTo(x(i), (yTop + yBot) / 2, x(o), (yTop + yBot) / 2, x(o), yTop)
                color = if (on) amber else faintWire; thickness = if (on) 2.5 else 1.0
            }
            out += rect(x(i) - 3, yBot - 3, 6.0, 6.0, if (on) amber else grid)
            out += rect(x(o) - 3, yTop - 3, 6.0, 6.0, if (on) amber else grid)
            out += label("${'A' + i}", x(i) - 4, yBot + 22, if (on) amber else dim, 11.0)
            out += label("${'A' + o}", x(o) - 4, yTop - 12, if (on) amber else dim, 11.0)
        }
        out += label("ring letters on the wheel: " + (0 until 26).joinToString("") { "${'A' + (it + shift) % 26}" } + "   notch ${r.notch}", left, h - 8.0, dim, 10.0)
        return out
    }

    /**
     * The odometer: the three windows after each key press from [positions], one row per press,
     * with every letter that moved on that press lit, and the presses on which the middle rotor
     * steps twice in a row marked.
     */
    fun steppingFigure(positions: String = "ADU", presses: Int = 6, order: List<String> = listOf("I", "II", "III"), w: Double = 420.0): List<FLine> {
        val rows = windowsAfter(order, positions, presses)
        val rowH = 30.0
        val h = 50.0 + rowH * rows.size
        val out = ArrayList<FLine>()
        out += rect(0.0, 0.0, w, h, paper)
        out += label("press   L  M  R", 20.0, 26.0, dim, 13.0)
        rows.forEachIndexed { n, s ->
            val y = 56.0 + rowH * n
            out += label(if (n == 0) "start" else "%5d".format(n), 20.0, y, dim, 13.0)
            for (i in 0 until 3) {
                val moved = n > 0 && rows[n - 1][i] != s[i]
                val c = if (!moved) ink else if (i == 2) cyan else amber
                out += label("${s[i]}", 92.0 + 27 * i, y, c, 18.0)
            }
            if (n >= 2 && rows[n - 1][1] != rows[n - 2][1] && s[1] != rows[n - 1][1]) out += label("double step", 190.0, y, amber, 13.0)
            else if (n > 0 && s[1] != rows[n - 1][1]) out += label("right notch kicks middle", 190.0, y, dim, 12.0)
        }
        return out
    }

    /**
     * A crib slid along a ciphertext: one row per [alignments] offset, the crib letters under the
     * cipher letters, each clash (a letter that would encipher to itself) crossed out in red, and
     * the surviving alignments lit.
     */
    fun cribFigure(cipher: String, crib: String, w: Double = 720.0): List<FLine> {
        val c = cipher.uppercase().filter { it in 'A'..'Z' }
        val p = crib.uppercase().filter { it in 'A'..'Z' }
        val al = cribAlignments(c, p)
        val cell = minOf(22.0, (w - 70.0) / c.length)
        val rowH = cell * 0.95
        val h = 60.0 + rowH * (al.size + 1)
        val out = ArrayList<FLine>()
        out += rect(0.0, 0.0, w, h, paper)
        val x0 = 54.0
        val fs = minOf(14.0, cell * 0.75)
        c.forEachIndexed { i, ch -> out += label("$ch", x0 + cell * i, 30.0, ink, fs) }
        out += label("cipher", 4.0, 30.0, dim, 10.0)
        al.forEach { a ->
            val y = 30.0 + rowH * (a.offset + 1.3)
            out += label("%2d".format(a.offset), 18.0, y, if (a.possible) green else dim, 10.0)
            if (a.possible) out += rect(x0 - 3 + cell * a.offset, y - rowH * 0.8, cell * p.length, rowH, vec(0.15, 0.35, 0.2, 1.0))
            p.forEachIndexed { j, ch ->
                val clash = j in a.clashes
                val xx = x0 + cell * (a.offset + j)
                out += label("$ch", xx, y, if (clash) red else if (a.possible) green else dim, fs)
                if (clash) out += FLine().apply { moveTo(xx - 2, y - fs * 0.9).lineTo(xx + fs * 0.8, y + 3); color = red; thickness = 1.6 }
            }
        }
        return out
    }
}
