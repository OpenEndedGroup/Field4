@file:afield.runtime.completion.CompletionCategory("Synthesis")
package afield.audio.synth

import afield.ui.visualization.PenSample
import java.util.PriorityQueue
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Four strings, a body and a bow: a bowed-string instrument that is simulated rather than sampled.
 *
 * The bow is described the way a player holds it, by its [speed], its [force] and its [position], and
 * all three are [Param]s, so each takes a number, a slider or a signal. The friction between bow and
 * string decides at every step whether the string is stuck to the hair or slipping under it, and the
 * note, the scratch or the whistle is whatever comes of that. Nothing in the model knows the note is
 * meant to sound at its pitch: the string does that.
 *
 * ```kotlin
 * val fiddle = BowedStrings()
 * fiddle.play(pat("g3 d4 a4 e5"), cycles = 2, cps = 0.25)   // one stroke a note, down and up
 * audio(fiddle, gain = 1f)
 *
 * // or hold the bow yourself
 * audio(BowedStrings(speed = Param(0.2f), force = Param(0.4f), pitch = Param(57f)), gain = 1f)
 * ```
 *
 * # Inputs that move while it sounds
 *
 * | input | what it is |
 * | --- | --- |
 * | [speed] | bow speed, m/s; negative is an up-bow. 0.05 is slow, 1 is very fast |
 * | [force] | how hard the bow presses, N; 0 lifts it |
 * | [position] | bow to bridge, as a fraction of the sounding string; 0.05 is close, 0.2 over the fingerboard |
 * | [pitch] | the left hand, as a MIDI note number; at or under an open string leaves it open |
 * | [string] | which string, 0 the lowest; between two whole numbers both are bowed. -1 picks one for the pitch |
 * | [touch], [touchAt] | a finger resting lightly on the bowed string: how firmly, and where |
 * | [unevenness] | how uneven the hair is: random variation in the force, which is heard as hiss |
 *
 * Notes, [bow] and [stroke] **add** to [speed], [force] and [pitch], so a Param left at 0 stays out of
 * their way, and a small oscillator on [pitch] is vibrato on whatever is being played.
 *
 * All of the simulation belongs to the audio thread. [noteOn], [play], [bow] and [stroke] only leave
 * messages for it, stamped with the sample they are for. [picture] is what other threads may look at:
 * one period of the bowed string's motion, published about twenty times a second.
 *
 * The output does not depend on the block size: every control is read per sample and every message
 * lands on its own sample. A `Param` with a `supplier` is the exception, since it is evaluated once
 * a block by definition.
 *
 * It is a model of one point of hair on an ideal string. It has no bow width, no springy stick, no
 * bounce, and vibrates in one plane; the body is made up ([BowedBody.violin]).
 */
class BowedStrings(
    val strings: List<BowedString> = BowedString.violin,
    val body: BowedBody = BowedBody.violin(),
    val speed: Param = Param(0f),
    val force: Param = Param(0f),
    val position: Param = Param(0.13f),
    val pitch: Param = Param(0f),
    val string: Param = Param(-1f),
    /** 0 is no finger. About 0.3 is a finger light enough for a harmonic; 5 is firm enough to swallow a wave that reaches it. */
    val touch: Param = Param(0f),
    /** Where the light finger rests, as a fraction of the sounding string. */
    val touchAt: Param = Param(0.5f),
    val unevenness: Param = Param(0.03f),
    val room: Param = Param(0.25f),
    val gain: Param = Param(1f),
    val rosin: Rosin = Rosin.Curve,
    /** Let the strings twist as well as swing. The bow rubs their surface, so twisting gives it a little. */
    val torsion: Boolean = true,
    val sampleRate: Int = 48_000,
) : StereoNode() {
    init { require(strings.isNotEmpty()) { "an instrument needs a string" } }

    private class Event(
        val frame: Long, val order: Long, val kind: Int, val midi: Double = 0.0, val a: Double = 0.0, val b: Double = 0.0,
        val c: Double = 0.0, val stroke: BowStroke? = null,
    )

    private val incoming = ConcurrentLinkedQueue<Event>()
    private val pending = PriorityQueue<Event>(64, compareBy<Event>({ it.frame }, { it.order }))
    private val order = AtomicLong()

    /** Frames rendered so far; the clock `atFrame` is on. */
    @Volatile var frame: Long = 0L
        private set

    /** The bowed string over one recent period, or null until it has been bowed. */
    @Volatile var picture: BowedPicture? = null
        private set

    /** Energy in each string, joules, as of about a hundredth of a second ago. */
    @Volatile var energies: DoubleArray = DoubleArray(strings.size)
        private set

    /** Seconds of work per second of sound, averaged over the last second or so of blocks. */
    @Volatile var load: Double = 0.0
        private set

    // Everything below belongs to the thread that renders.
    private var fs = 0.0
    private lateinit var core: BowedCore
    private lateinit var roomFx: PianoRoom
    private var bufs = Array(PARAMS) { FloatArray(0) }
    private val lr = DoubleArray(2)
    private val on = DoubleArray(strings.size)
    private val stopNow = DoubleArray(strings.size)
    private val stopWant = DoubleArray(strings.size)
    private val since = IntArray(strings.size)
    private var noteMidi = 0.0; private var noteString = -1
    private var noteSpeed = 0.0; private var noteSpeedWant = 0.0; private var noteForce = 0.0; private var noteForceWant = 0.0
    private var acceleration = 0.0
    private var direction = 1.0
    private var handSpeed = 0.0; private var handForce = 0.0; private var handPosition = Double.NaN
    private var handSpeedWant = 0.0; private var handForceWant = 0.0; private var handPositionWant = Double.NaN
    private var dragWant = 0.0; private var dragNow = 0.0; private var dragSpeed = 0.0; private var dragUntil = 0L
    private var stroke: BowStroke? = null; private var strokeStart = 0L
    private var noise = 0.0; private var dice = 0x2545F4914F6CDD1DL
    private var dcL = 0.0; private var dcR = 0.0; private var hpL = 0.0; private var hpR = 0.0
    private val camera = Camera()

    init { build(sampleRate.toDouble()) }

    private fun build(rate: Double) {
        fs = rate
        core = BowedCore(strings, body, rate * OVER, rosin, torsion, topHz = min(16_000.0, 0.4 * rate))
        roomFx = PianoRoom(rate, PianoVoicing())
        for (i in strings.indices) { stopNow[i] = strings[i].midi; stopWant[i] = strings[i].midi; on[i] = 0.0; since[i] = Int.MAX_VALUE / 2 }
    }

    /**
     * Bow [midi] in a new stroke, or in the same one if [slur]. [velocity] 0..1 sets the bow's speed
     * and force together, so louder is also brighter. [onString] picks a string, 0 the lowest; -1
     * takes the highest one the note is on.
     */
    fun noteOn(midi: Int, velocity: Double = 0.6, atFrame: Long = -1L, onString: Int = -1, slur: Boolean = false) =
        send(0, atFrame, midi.toDouble(), velocity.coerceIn(0.02, 1.0), onString.toDouble(), if (slur) 1.0 else 0.0)

    /** Lift the bow, if it is still playing [midi]. The string rings on. */
    fun noteOff(midi: Int, atFrame: Long = -1L) = send(1, atFrame, midi.toDouble())

    /**
     * Your hand on the bow, from any thread: [speed] in m/s, [force] in N, and [position] if you
     * want to move that too. The bow follows within about 10 ms and stays until told otherwise;
     * `bow(0.0, 0.0)` lifts it.
     */
    fun bow(speed: Double, force: Double, position: Double = Double.NaN, atFrame: Long = -1L) = send(2, atFrame, 0.0, speed, force, position)

    /**
     * Your hand on the bow, given as how much hair has gone by: [travel] in metres, as from a pointer
     * that is dragged. Call it for every movement; the bow's speed is how fast [travel] changes,
     * smoothed over a few hundredths of a second. After a fifth of a second without a call the bow lifts.
     */
    fun drag(travel: Double, force: Double, position: Double = Double.NaN) = send(4, -1L, 0.0, travel, force, position)

    /** Play a recorded [stroke] from [atFrame], replacing any stroke under way. */
    fun stroke(stroke: BowStroke, atFrame: Long = -1L) { incoming.add(Event(at(atFrame), order.getAndIncrement(), 3, stroke = stroke)) }

    private fun at(frame: Long) = if (frame < 0) this.frame else frame
    private fun send(kind: Int, frame: Long, midi: Double, a: Double = 0.0, b: Double = 0.0, c: Double = 0.0) {
        incoming.add(Event(at(frame), order.getAndIncrement(), kind, midi, a, b, c))
    }

    /**
     * Schedules [cycles] cycles of [pattern] from [startFrame] (default: 50 ms from now), a stroke to
     * a note, down-bow and up-bow by turns; [slur] puts that many notes under one stroke.
     *
     * Atoms are note names or MIDI numbers, as on [Piano.play]; `gain` scales [velocity], `sustain`
     * overrides [legato], and a `string` annotation picks the string. With [legato] 1 the bow stays on
     * the string from note to note.
     */
    fun play(
        pattern: PatPattern<String>, cycles: Int = 1, cps: Double = 0.5, velocity: Double = 0.6, legato: Double = 1.0,
        slur: Int = 1, startFrame: Long = -1L,
    ) {
        val origin = if (startFrame >= 0) startFrame else frame + (fs / 20).toLong()
        var count = 0
        for (c in 0 until cycles) {
            for (e in pattern.events(PatArc(PatQ.of(c), PatQ.of(c + 1))).filter { it.hasOnset }.sortedBy { it.extent.start.toDouble() }) {
                val midi = e.annotations["note"]?.toDoubleOrNull()?.roundToInt() ?: pianoNoteNumber(e.value) ?: continue
                val start = origin + Math.round(e.extent.start.toDouble() / cps * fs)
                val length = (e.extent.end - e.extent.start).toDouble() / cps * fs
                val hold = (e.annotations["sustain"]?.toDoubleOrNull() ?: legato).coerceIn(0.0, 1.0)
                val level = (velocity * (e.annotations["gain"]?.toDoubleOrNull() ?: 1.0)).coerceIn(0.02, 1.0)
                noteOn(midi, level, start, e.annotations["string"]?.toDoubleOrNull()?.roundToInt() ?: -1, slur = count % max(1, slur) != 0)
                noteOff(midi, start + max(1L, Math.round(length * hold)))
                count++
            }
        }
    }

    /** Silences the strings and forgets every message. Call from the thread that renders, or before playing. */
    fun reset() {
        incoming.clear(); pending.clear(); stroke = null; picture = null
        noteMidi = 0.0; noteString = -1; noteSpeed = 0.0; noteSpeedWant = 0.0; noteForce = 0.0; noteForceWant = 0.0; direction = 1.0
        handSpeed = 0.0; handForce = 0.0; handPosition = Double.NaN; handSpeedWant = 0.0; handForceWant = 0.0; handPositionWant = Double.NaN
        dragSpeed = 0.0; dragUntil = 0L
        dcL = 0.0; dcR = 0.0; hpL = 0.0; hpR = 0.0; noise = 0.0; dice = 0x2545F4914F6CDD1DL
        build(fs)
    }

    private fun apply(e: Event, position: Double) {
        when (e.kind) {
            0 -> {
                val slurred = e.c > 0.5 && noteForceWant > 0
                if (!slurred) direction = if (noteMidi == 0.0) 1.0 else -direction
                noteMidi = e.midi; noteString = e.b.toInt()
                val s = if (noteString in strings.indices) noteString else stringFor(e.midi)
                noteSpeedWant = direction * (0.08 + 0.42 * e.a)
                noteForceWant = noteForce(abs(noteSpeedWant), position, core.strings[s].impedance, e.a, rosin)
                acceleration = abs(noteSpeedWant) / ATTACK_SECONDS
            }
            1 -> if (e.midi == noteMidi) { noteSpeedWant = 0.0; noteForceWant = 0.0 }
            2 -> { handSpeedWant = e.a; handForceWant = max(0.0, e.b); handPositionWant = e.c; dragUntil = 0L }
            3 -> { stroke = e.stroke; strokeStart = e.frame }
            4 -> {
                if (dragUntil == 0L) { dragNow = e.a; dragSpeed = 0.0 }
                dragWant = e.a; dragUntil = e.frame + (0.2 * fs).toLong()
                handForceWant = max(0.0, e.b); handPositionWant = e.c
            }
        }
    }

    /** The highest string whose open note is no higher than [midi]. */
    private fun stringFor(midi: Double): Int {
        var best = 0
        for (i in strings.indices) if (strings[i].midi <= midi + 0.3 && strings[i].midi >= strings[best].midi) best = i
        return best
    }

    override fun generateStereo(outL: FloatArray, outR: FloatArray, numFrames: Int, ctx: SynthContext) {
        val began = System.nanoTime()
        if (ctx.sampleRate.toDouble() != fs) build(ctx.sampleRate.toDouble())
        if (bufs[0].size < numFrames) bufs = Array(PARAMS) { FloatArray(numFrames) }
        val (bSpeed, bForce, bPos, bPitch, bString) = bufs
        val bTouch = bufs[5]; val bTouchAt = bufs[6]; val bUneven = bufs[7]; val bRoom = bufs[8]; val bGain = bufs[9]
        speed.render(bSpeed, numFrames, ctx); force.render(bForce, numFrames, ctx); position.render(bPos, numFrames, ctx)
        pitch.render(bPitch, numFrames, ctx); string.render(bString, numFrames, ctx); touch.render(bTouch, numFrames, ctx)
        touchAt.render(bTouchAt, numFrames, ctx); unevenness.render(bUneven, numFrames, ctx); room.render(bRoom, numFrames, ctx)
        gain.render(bGain, numFrames, ctx)
        pianoFinite(bSpeed, numFrames, 0f, 20f); pianoFinite(bForce, numFrames, 0f, 100f); pianoFinite(bPos, numFrames, 0.13f)
        pianoFinite(bPitch, numFrames, 0f, 140f); pianoFinite(bString, numFrames, -1f); pianoFinite(bTouch, numFrames, 0f, 100f)
        pianoFinite(bTouchAt, numFrames, 0.5f); pianoFinite(bUneven, numFrames, 0f, 1f); pianoFinite(bRoom, numFrames, 0f, 10f)
        pianoFinite(bGain, numFrames, 1f)
        while (true) pending.add(incoming.poll() ?: break)

        val start = frame
        val follow = 1 - exp(-1 / (0.006 * fs))
        val press = 1 - exp(-1 / (0.004 * fs))
        val hop = 1 - exp(-1 / (0.008 * fs))
        val finger = 1 - exp(-CONTROL / (0.003 * fs))
        val leave = (0.12 * fs).toInt()
        val hp = exp(-2 * PI * 25 / fs)
        val drift = exp(-2 * PI * 1500 / (fs * OVER))
        for (i in 0 until numFrames) {
            val now = start + i
            while (pending.isNotEmpty() && pending.peek().frame <= now) apply(pending.poll(), bPos[i].toDouble().coerceIn(0.02, 0.5))

            // The right hand.
            if (dragUntil > 0L) {
                if (now < dragUntil) {
                    dragSpeed += (DRAG * DRAG * (dragWant - dragNow) - 2 * DRAG * dragSpeed) / fs
                    dragNow += dragSpeed / fs
                    handSpeedWant = dragSpeed
                } else { dragUntil = 0L; handSpeedWant = 0.0; handForceWant = 0.0 }
            }
            noteSpeed += (noteSpeedWant - noteSpeed).coerceIn(-acceleration / fs, acceleration / fs)
            noteForce += press * (noteForceWant - noteForce)
            handSpeed += follow * (handSpeedWant - handSpeed); handForce += follow * (handForceWant - handForce)
            if (handPositionWant.isNaN()) handPosition = Double.NaN
            else handPosition = if (handPosition.isNaN()) handPositionWant else handPosition + follow * (handPositionWant - handPosition)
            var v = bSpeed[i] + noteSpeed + handSpeed
            var f = bForce[i] + noteForce + handForce
            var where = if (handPosition.isNaN()) bPos[i].toDouble() else handPosition
            var midi = bPitch[i] + noteMidi
            val st = stroke
            if (st != null) {
                val t = (now - strokeStart) / fs
                if (t >= st.seconds) stroke = null
                else {
                    st.read(t, reading)
                    v += reading[0]; f += reading[1]; midi += reading[3]
                    if (!reading[2].isNaN()) where = reading[2]
                }
            }
            if (f < 1e-4) f = 0.0
            where = where.coerceIn(0.005, 0.5)

            // Which strings the bow leans on, each arriving and leaving over a few milliseconds.
            val pick = when {
                bString[i] >= 0f -> min(bString[i].toDouble(), strings.size - 1.0)
                noteString in strings.indices && noteMidi > 0 -> noteString.toDouble()
                else -> stringFor(midi).toDouble()
            }
            val main = pick.roundToInt()
            for (s in strings.indices) {
                val want = (1.5 - 2 * abs(pick - s)).coerceIn(0.0, 1.0)
                on[s] += hop * (want - on[s])
                if (on[s] < 1e-3 && want == 0.0) on[s] = 0.0
                if (want > 0) since[s] = 0 else if (since[s] < Int.MAX_VALUE / 2) since[s]++
                if (s == main) stopWant[s] = max(midi, strings[s].midi) else if (since[s] > leave) stopWant[s] = strings[s].midi
            }
            noise = drift * noise + (1 - drift) * roll()

            // The left hand, 3000 times a second at 48 kHz.
            if (now % 1024 == 0L) core.settle()
            if (now % 512 == 0L) energies = DoubleArray(strings.size) { core.strings[it].energy() }
            if (now % CONTROL == 0L) for (s in strings.indices) {
                val open = strings[s].midi
                if (since[s] > leave) stopNow[s] = stopWant[s]
                else stopNow[s] += finger * (stopWant[s] - stopNow[s])
                val stopped = stopNow[s] > open + 0.02
                core.strings[s].tune(440.0 * 2.0.pow((stopNow[s] - 69) / 12), stopped)
                if (on[s] > 0) core.strings[s].place(where)
                val z = 2 * core.strings[s].impedance
                if (s == main) {
                    core.strings[s].touchAt(bTouchAt[i].toDouble().coerceIn(0.01, 0.99))
                    core.touch[s] = 0.2 * z * max(0f, bTouch[i])
                } else {
                    // A stopped string the bow has left is damped by the finger coming off it.
                    core.strings[s].touchAt(0.37)
                    core.touch[s] = if (stopped) z else 0.0
                }
            }

            var l = 0.0; var r = 0.0
            for (k in 0 until OVER) {
                for (s in strings.indices) {
                    val c = core.contacts[s]
                    c.speed = v
                    c.force = max(0.0, f * on[s] * (1 + 8 * bUneven[i] * noise))
                }
                core.step()
                l += core.left; r += core.right
                camera.look(main, v, where)
            }
            lr[0] = highpassL(OUTPUT * l / OVER, hp); lr[1] = highpassR(OUTPUT * r / OVER, hp)
            roomFx.process(lr, bRoom[i].toDouble())
            val g = bGain[i]
            outL[i] = pianoLimitOutput(lr[0] * g).toFloat(); outR[i] = pianoLimitOutput(lr[1] * g).toFloat()
            if (!(outL[i].isFinite() && outR[i].isFinite())) { outL[i] = 0f; outR[i] = 0f; core.reset(); roomFx.reset(); hpL = 0.0; hpR = 0.0; dcL = 0.0; dcR = 0.0 }
        }
        frame = start + numFrames
        val spent = (System.nanoTime() - began) * 1e-9 * fs / numFrames
        load += min(1.0, numFrames / fs) * (spent - load)
    }

    private val reading = DoubleArray(4)
    private fun highpassL(x: Double, k: Double): Double { hpL = x - dcL + k * hpL; dcL = x; return hpL }
    private fun highpassR(x: Double, k: Double): Double { hpR = x - dcR + k * hpR; dcR = x; return hpR }

    /** Uniform in -1..1. */
    private fun roll(): Double {
        dice = dice xor (dice shl 13); dice = dice xor (dice ushr 7); dice = dice xor (dice shl 17)
        return dice / 9.223372036854775807E18
    }

    /** Films one period of the bowed string at a time and publishes it. */
    private inner class Camera {
        private var wait = 0
        private var at = -1
        private var period = 0
        private var modes = 0
        private var string = 0
        private var wasSticking = false
        private var frames = FloatArray(0); private var velocity = FloatArray(0); private var friction = FloatArray(0); private var slip = FloatArray(0)
        private var next = 0

        fun look(main: Int, speed: Double, where: Double) {
            val c = core.contacts[main]
            if (at < 0) {
                // Start as the string is caught again, so successive films begin at the same moment.
                val caught = c.sticking && !wasSticking
                wasSticking = c.sticking
                if (wait > 0) { wait--; return }
                if (c.force <= 0.0 || (!caught && ++next < 4 * core.rate / 50)) return
                val m = core.strings[main]
                string = main; modes = m.n; next = 0; at = 0
                period = (core.rate / m.hz).roundToInt()
                frames = FloatArray(SHOTS * modes); velocity = FloatArray(period); friction = FloatArray(period); slip = FloatArray(period)
            }
            val m = core.strings[string]
            if (string != main || m.n != modes) { at = -1; return }
            if (next < SHOTS && at * SHOTS >= next * period) { m.copyDisplacements(frames, next * modes); next++ }
            val k = core.contacts[string]
            velocity[at] = (m.bowVelocity + m.twistVelocity).toFloat(); friction[at] = k.friction.toFloat(); slip[at] = k.slip.toFloat()
            if (++at == period) {
                while (next < SHOTS) { m.copyDisplacements(frames, next * modes); next++ }
                picture = BowedPicture(string, m.hz, speed, k.force, where, frames, SHOTS, modes, velocity, friction, slip, frame)
                at = -1; next = 0; wait = (core.rate / 20).toInt()
            }
        }
    }

    companion object {
        private const val PARAMS = 10
        /** Simulation steps per output sample. */
        private const val OVER = 2
        /** Samples between updates of pitch and place. */
        private const val CONTROL = 16
        private const val SHOTS = 60
        /** How quickly a dragged bow catches up with the pointer, per second. */
        private const val DRAG = 50.0
        private const val ATTACK_SECONDS = 0.06
        private const val OUTPUT = 25.0

        /**
         * Newtons for a note at [speed], from the scan in `dev_docs/audio/BOWED_STRINGS.md`: the forces that
         * start the most notes cleanly from rest at the default position.
         */
        internal fun noteForce(speed: Double, position: Double, impedance: Double, velocity: Double, rosin: Rosin): Double =
            (if (rosin == Rosin.Curve) 0.7 else 0.3 + 0.1 * velocity) * impedance * speed / position
    }
}

/**
 * One period of a bowed string, as [BowedStrings.picture] publishes it: the whole string at [shots]
 * moments, and the velocity and friction under the bow at every simulation step. It starts as the bow
 * catches the string.
 */
class BowedPicture internal constructor(
    /** Which string, 0 the lowest, and the note it was sounding in Hz. */
    val string: Int, val hz: Double,
    /** The bow: m/s, N, and the fraction of the string from the bridge. */
    val bowSpeed: Double, val bowForce: Double, val position: Double,
    private val amplitudes: FloatArray, val shots: Int, private val modes: Int,
    /** Velocity of the string's surface under the bow, m/s, over the period. */
    val velocity: FloatArray,
    /** Friction force on the string, N, over the period. */
    val friction: FloatArray,
    /** Speed of the hair over the string, m/s: 0 while it sticks. */
    val slip: FloatArray,
    /** The instrument's clock when it was published. */
    val frame: Long,
) {
    /** Displacements in metres at [points] places along the string, bridge first, at [phase] 0..1 of the period. */
    fun shape(phase: Double, points: Int = 160): FloatArray {
        val p = (phase - kotlin.math.floor(phase)) * shots
        val i = min(p.toInt(), shots - 1); val u = (p - i).toFloat()
        val j = (i + 1) % shots
        val out = FloatArray(points)
        for (k in 0 until modes) {
            val a = amplitudes[i * modes + k] * (1 - u) + amplitudes[j * modes + k] * u
            // sin((k+1)πx) by recurrence along the string.
            val w = (k + 1) * PI / (points - 1)
            val c = 2 * cos(w)
            var s0 = 0.0; var s1 = sin(w)
            for (q in 1 until points) { out[q] += (a * s1).toFloat(); val s2 = c * s1 - s0; s0 = s1; s1 = s2 }
        }
        return out
    }

    /** Fraction of the period spent slipping. */
    val slipFraction: Double get() = slip.count { it != 0f }.toDouble() / slip.size
}

/**
 * A bow stroke as a recording: what the bow does at a list of moments. Play it with
 * [BowedStrings.stroke].
 */
class BowStroke(samples: List<Moment>) {
    /** The bow at [t] seconds: speed in m/s, force in N, position (NaN leaves the instrument's own), and semitones to add to the pitch. */
    class Moment(val t: Double, val speed: Double, val force: Double, val position: Double = Double.NaN, val pitch: Double = 0.0)

    /** The moments in time order. */
    val moments: List<Moment> = samples.filter { it.t.isFinite() && it.speed.isFinite() && it.force.isFinite() }.sortedBy { it.t }

    /** When it ends. */
    val seconds: Double get() = moments.lastOrNull()?.t ?: 0.0

    /** Speed, force, position and pitch at [t], by straight lines between moments. */
    internal fun read(t: Double, into: DoubleArray) {
        if (moments.isEmpty()) { into.fill(0.0); into[2] = Double.NaN; return }
        var lo = 0; var hi = moments.size - 1
        while (hi - lo > 1) { val m = (lo + hi) ushr 1; if (moments[m].t <= t) lo = m else hi = m }
        val a = moments[lo]; val b = moments[hi]
        val u = if (b.t > a.t) ((t - a.t) / (b.t - a.t)).coerceIn(0.0, 1.0) else 0.0
        into[0] = a.speed + u * (b.speed - a.speed); into[1] = max(0.0, a.force + u * (b.force - a.force))
        into[2] = a.position + u * (b.position - a.position); into[3] = a.pitch + u * (b.pitch - a.pitch)
    }

    companion object {
        /**
         * A pen's take as a bow stroke. Going sideways is bowing: [metres] of bow for one unit of x.
         * The pressure presses, from [lightest] to [hardest] newtons, and lifting the pen (pressure 0)
         * lifts the bow. Height puts the bow somewhere in [positions], from y = -1 to y = 1, or, if
         * [pitches] is given, bends the note by that many semitones instead.
         *
         * Speeds are smoothed over [smooth] seconds, since a pen's position comes in steps.
         */
        fun fromPen(
            pen: List<PenSample>, metres: Double = 0.3, lightest: Double = 0.05, hardest: Double = 1.0,
            positions: ClosedFloatingPointRange<Double> = 0.06..0.2, pitches: ClosedFloatingPointRange<Double>? = null, smooth: Double = 0.02,
        ): BowStroke {
            if (pen.size < 2) return BowStroke(emptyList())
            val ts = pen.map { it.t }
            fun x(t: Double): Double {
                val i = ts.binarySearch(t).let { if (it >= 0) it else -it - 2 }.coerceIn(0, pen.size - 2)
                val a = pen[i]; val b = pen[i + 1]
                return if (b.t > a.t) a.x + ((t - a.t) / (b.t - a.t)).coerceIn(0.0, 1.0) * (b.x - a.x) else b.x
            }
            return BowStroke(pen.map { p ->
                val high = ((p.y + 1) / 2).coerceIn(0.0, 1.0)
                val h = if (p.pressure.isNaN()) 0.5 else p.pressure.coerceIn(0.0, 1.0)
                Moment(
                    p.t - ts.first(), metres * (x(p.t + smooth) - x(p.t - smooth)) / (2 * smooth),
                    if (h == 0.0) 0.0 else lightest * (hardest / lightest).pow(h),
                    if (pitches == null) positions.start + high * (positions.endInclusive - positions.start) else Double.NaN,
                    if (pitches == null) 0.0 else pitches.start + high * (pitches.endInclusive - pitches.start),
                )
            })
        }
    }
}

/**
 * Renders [seconds] of [bowed] offline, after [setup] has scheduled notes and strokes; frame 0 is the
 * first sample. [eachBlock] runs after every [blockFrames] samples, to keep [BowedStrings.energies] or
 * [BowedStrings.picture] as it goes.
 */
fun bowedRender(
    seconds: Double, bowed: BowedStrings = BowedStrings(), blockFrames: Int = 256, eachBlock: (BowedStrings) -> Unit = {},
    setup: BowedStrings.() -> Unit = {},
): StereoRender {
    bowed.setup()
    return renderStereoNode(seconds, bowed, bowed.sampleRate, blockFrames) { eachBlock(bowed) }
}
