/**
 * [ModalDrum]: a live drum voice for Field's audio engine, one damped complex phasor per mode of a
 * [ModeSet]: a meshed drum's [DrumModes] or a spring network's [GraphModes]. Box code returns it (it is a [Signal]) and calls [ModalDrum.strike] or
 * [ModalDrum.retune] from anywhere; those only post requests, and the audio thread applies them
 * at the top of its next block, so the oscillator state stays owned by the audio thread.
 *
 * Given the [DrumPose]s of a [DrumFamily], the voice also knows how the modes of one shape turn into
 * those of the next, and carries what is ringing across by that instead of by position in the list.
 */
package afield.audio.modal

import afield.audio.synth.Signal
import afield.audio.synth.SynthContext
import java.util.PriorityQueue
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A playable drum made from [modes] (a [DrumModes] or a [GraphModes]). Each mode is a phasor z ← z·r·e^(iω) whose imaginary part is
 * summed into the output; a strike adds its projection onto each mode to that mode's phasor, and a
 * retune changes ω and r while keeping the phasors, so a morphing shape glides instead of clicking.
 *
 * @param fundamental Hz of the lowest mode.
 * @param alpha base decay rate in 1/s; [beta] adds β·(fᵢ/f₀)² so higher modes die faster.
 * @param every if > 0, the drum strikes itself every [every] seconds at ([autoX], [autoY]),
 *   sample-accurately on the audio thread.
 * @param morph if not empty, a sequence of shapes (same mode count) the drum glides through, one
 *   pass every [morphPeriod] seconds and back: frequencies are interpolated between neighbours on
 *   the audio thread, so the pitch of every ringing mode bends as the outline changes. Neighbours
 *   are matched mode k to mode k, so to follow each mode through a crossing pass a [DrumFamily.path].
 * @param pickupX where on the unit disk behind a [DrumFamily] the drum is heard, with [pickupY]: a
 *   mode is loud there if the skin moves there. Other mode sets are heard as the plain sum of their modes.
 * @param glide seconds over which pitch and loudness move to a new [DrumPose] after [retune]; at least
 *   one audio block. Set it near the interval between your calls, about 0.02 for one a frame.
 */
class ModalDrum @JvmOverloads constructor(
    modes: ModeSet,
    val fundamental: Double = 110.0,
    val alpha: Double = 1.5,
    val beta: Double = 0.25,
    val gain: Double = 0.15,
    val every: Double = 0.0,
    val autoX: Double = 0.0,
    val autoY: Double = 0.0,
    morph: List<ModeSet> = emptyList(),
    val morphPeriod: Double = 4.0,
    val pickupX: Double = 0.45,
    val pickupY: Double = 0.3,
    val glide: Double = 0.0,
) : Signal() {
    private class Bank(val modes: ModeSet, val ratio: DoubleArray, val auto: DoubleArray?, val hear: DoubleArray) {
        val pose = modes as? DrumPose
    }

    /** A strike, due when [by] reads [due], or at once. The audio thread works out its [frame]. */
    private class Hit(val amplitudes: DoubleArray, val bank: Bank, val by: () -> Double, val due: Double?) {
        var frame = 0L
    }

    private val pending = AtomicReference(bankOf(modes))
    private val strikes = ConcurrentLinkedQueue<Hit>()

    /** Strikes the audio thread has taken but not reached yet, soonest first. */
    private val waiting = PriorityQueue<Hit>(compareBy { it.frame })

    /** The bank the audio thread last played (written by it), which [morph] moves along the list. */
    @Volatile
    private var bank: Bank? = null
    private var re = DoubleArray(0)
    private var im = DoubleArray(0)
    private val morphBanks: List<Bank> = morph.map { bankOf(it) }
    private var morphFrame = 0L

    // Where the last block of a DrumPose ended, so the next one ramps on from there.
    private var ratioNow = DoubleArray(0)
    private var hearNow = DoubleArray(0)
    private var rampLeft = 0.0

    // The basis the phasors are in, one row per mode in the family's frame, on its way to the pose's own.
    private var turnNow: Array<DoubleArray> = emptyArray()
    private var sinceAuto = Long.MAX_VALUE / 2

    init {
        latest = this
    }

    companion object {
        /** The most recently created drum, for inspecting a running one from another box or the backdoor. */
        @Volatile
        @JvmStatic
        var latest: ModalDrum? = null
            private set

        private val WALL = { System.nanoTime() * 1e-9 }

        /** Seconds, longer than the gaps between the engine's bursts. A dropout delays strikes for at most two. */
        private const val WINDOW = 0.15
    }

    /** Total samples this voice has rendered (written by the audio thread). */
    @Volatile
    var framesRendered: Long = 0L
        private set

    /** The seconds strikes are timed in: wall time, or while [record] runs, the time in the recording. */
    @Volatile
    internal var clock: () -> Double = WALL

    // Used only by the audio thread, as are the four below it: the clock and sample rate of the last block.
    private var timedBy: (() -> Double)? = null
    private var rate = 0.0

    /**
     * [framesRendered] minus the frames [clock] alone would count, at the furthest ahead the engine got
     * in the last one to two [WINDOW]s. It asks for blocks in bursts, so strikes timed from
     * [framesRendered] by itself would be uneven; the most ahead it gets is a steady reference. After a gap
     * in the sound the old reference is soon forgotten.
     */
    private var lead = 0.0
    private var leadNow = 0.0
    private var leadBefore = 0.0
    private var windowEnd = 0.0

    private fun findLead(sampleRate: Double) {
        val by = clock
        val time = by()
        val ahead = framesRendered - time * sampleRate
        val fresh = timedBy !== by || rate != sampleRate || time > windowEnd + WINDOW
        if (fresh || time > windowEnd) {
            leadBefore = if (fresh) ahead else leadNow
            leadNow = ahead
            windowEnd = time + WINDOW
        }
        leadNow = max(leadNow, ahead)
        lead = max(leadNow, leadBefore)
        timedBy = by; rate = sampleRate
    }

    /** Peak absolute output of the most recent block (written by the audio thread). */
    @Volatile
    var lastBlockPeak: Float = 0f
        private set

    /**
     * What is ringing: [levels]`[k]` is the amplitude of mode k of [modes], and [frame] the sample it
     * was taken at. The audio thread publishes a new one every block, for pictures and meters.
     */
    class Ringing(val modes: ModeSet, val levels: DoubleArray, val frame: Long)

    /** The state of the drum at the end of the latest block, null before the first. */
    @Volatile
    var ringing: Ringing? = null
        private set

    /** The modes currently sounding (the latest retune, once the audio thread has taken it). */
    val modes: ModeSet get() = playing().modes

    private fun playing(): Bank = (if (morphBanks.size > 1) bank else null) ?: pending.get()

    /**
     * Strike the drum at (x, y) with a mallet of [radius]. It lands at the start of the next block, or
     * [after] seconds from now on the exact sample, which is how a pattern keeps time:
     *
     *     pat("a b [a a] b").respondAhead(ahead = 0.05) { event ->
     *         drum.strike(0.3, 0.2, after = event.start - now)
     *     }
     */
    @JvmOverloads
    fun strike(x: Double, y: Double, radius: Double = 0.03, velocity: Double = 1.0, after: Double = 0.0) {
        // strikeShape divides out the mallet's own mass, so aᵢ ≈ φᵢ(x, y) whatever the radius
        val b = playing()
        val a = b.modes.strikeShape(x, y, radius)
        for (i in a.indices) a[i] *= velocity
        val by = clock
        strikes.add(Hit(a, b, by, if (after > 0) by() + after else null))
    }

    /** Set mode [mode] alone ringing with [amplitude], added to whatever rings already. */
    @JvmOverloads
    fun ring(mode: Int, amplitude: Double = 1.0) {
        val b = playing()
        strikes.add(Hit(DoubleArray(b.ratio.size).also { it[mode] = amplitude }, b, clock, null))
    }

    /**
     * Swap in new modes (a changed shape); ringing modes keep their energy and change pitch. Between
     * two [DrumPose]s of one family the head keeps its displacement: where modes have changed places
     * or mixed, their oscillators do too.
     */
    fun retune(newModes: ModeSet) {
        pending.set(bankOf(newModes))
    }

    /**
     * Play this drum for [seconds] straight into an array, as fast as it computes, calling [before] with
     * the time at the start of every block: strike, ring and retune there. A strike's `after` counts from
     * that time. For a drum that no audio engine is playing.
     */
    @JvmOverloads
    fun record(seconds: Double, sampleRate: Int = 44100, before: (Double) -> Unit = {}): FloatArray {
        val size = 256
        val context = SynthContext(sampleRate.toFloat(), size)
        val block = FloatArray(size)
        val out = FloatArray((seconds * sampleRate / size).toInt() * size)
        val live = clock
        val first = framesRendered
        clock = { (framesRendered - first) / sampleRate.toDouble() }
        try {
            for (start in out.indices step size) {
                before(start.toDouble() / sampleRate)
                render(block, size, context)
                context.cycleId++
                block.copyInto(out, start)
            }
        } finally {
            clock = live
        }
        return out
    }

    // built on the caller's thread, so the audio thread never projects a strike itself
    private fun bankOf(m: ModeSet): Bank {
        val ratio = m.ratios()
        return Bank(
            m, ratio,
            if (every > 0) m.strikeShape(autoX, autoY, 0.03) else null,
            (m as? DrumPose)?.pickup(pickupX, pickupY) ?: DoubleArray(ratio.size) { 1.0 },
        )
    }

    /** [a], one value per row of [from], as values per row of [to]: the same motion of the head. */
    private fun carry(a: DoubleArray, from: Array<DoubleArray>, to: Array<DoubleArray>): DoubleArray {
        val n = a.size
        val inFrame = DoubleArray(n)
        for (k in 0 until n) for (i in 0 until n) inFrame[i] += from[k][i] * a[k]
        return DoubleArray(n) { k -> var s = 0.0; for (i in 0 until n) s += to[k][i] * inFrame[i]; s }
    }

    private fun related(a: Bank?, b: Bank): Boolean = a?.pose != null && a.pose.family === b.pose?.family

    /** Turn the ringing state onto the basis [to], which becomes [turnNow]. */
    private fun turnTo(to: Array<DoubleArray>) {
        val from = turnNow
        if (from === to) return
        re = carry(re, from, to); im = carry(im, from, to); hearNow = carry(hearNow, from, to)
        // A mode that is a mix of old ones starts from the mean of their pitches.
        ratioNow = DoubleArray(ratioNow.size) { k ->
            var s = 0.0
            for (q in ratioNow.indices) {
                var o = 0.0
                for (i in ratioNow.indices) o += to[k][i] * from[q][i]
                s += o * o * ratioNow[q]
            }
            s
        }
        turnNow = to
    }

    /** Make [next] the playing bank, keeping the ringing state. */
    private fun adopt(next: Bank) {
        if (bank === next) return
        if (!related(bank, next)) {
            val n = next.ratio.size
            if (re.size != n) { re = re.copyOf(n); im = im.copyOf(n) }
            ratioNow = next.ratio.copyOf(); hearNow = next.hear.copyOf()
            next.pose?.let { turnNow = it.turn }
        }
        bank = next
    }

    override fun generate(output: FloatArray, numFrames: Int, ctx: SynthContext) {
        val sr = ctx.sampleRate.toDouble()
        findLead(sr)
        var next = pending.get()
        var ratio = next.ratio
        var hear = next.hear
        var turn = next.pose?.turn
        if (morphBanks.size > 1) {
            // triangle wave 0 → last → 0 over 2·morphPeriod, evaluated once per block
            val u = (morphFrame / (sr * morphPeriod)) % 2.0
            val pos = (if (u < 1) u else 2 - u) * (morphBanks.size - 1)
            val i0 = min(pos.toInt(), morphBanks.size - 2)
            val w = pos - i0
            val b0 = morphBanks[i0]; val b1 = morphBanks[i0 + 1]
            next = if (w < 0.5) b0 else b1
            ratio = DoubleArray(min(b0.ratio.size, b1.ratio.size)) { b0.ratio[it] * (1 - w) + b1.ratio[it] * w }
            hear = DoubleArray(ratio.size) { b0.hear[it] * (1 - w) + b1.hear[it] * w }
            if (turn != null && related(b0, b1)) turn = between(b0.pose!!.turn, b1.pose!!.turn, w) ?: turn
            morphFrame += numFrames
        }
        val moved = bank !== next
        adopt(next)
        // The list of a morph is a moving target, so there every block is a ramp of its own.
        if (moved || morphBanks.size > 1) rampLeft = max(numFrames.toDouble(), if (morphBanks.size > 1) 0.0 else glide * sr)
        // Modes trade a little motion wherever the shape changes. Doing it a little every block, not all at
        // once for each new pose, keeps a slow change from shaking other modes awake.
        if (turn != null) {
            val part = if (morphBanks.size > 1) 1.0 else min(1.0, numFrames / max(rampLeft, 1.0))
            turnTo(if (part >= 1.0) turn else between(turnNow, turn, part) ?: turn)
        }
        while (true) {
            val hit = strikes.poll() ?: break
            // One timed before or during a recording and reached after it keeps what is left of its wait.
            if (hit.due != null) {
                val until = if (hit.by === timedBy) hit.due * sr + lead else framesRendered + (hit.due - hit.by()) * sr
                hit.frame = until.roundToLong()
            }
            waiting.add(hit)
        }
        val auto = next.pose?.let { p -> next.auto?.let { carry(it, p.turn, turnNow) } } ?: next.auto
        val n = min(re.size, ratio.size)
        val cr = DoubleArray(n); val ci = DoubleArray(n); val gains = DoubleArray(n); val rise = DoubleArray(n)
        val autoPeriod = if (every > 0) (every * sr).toLong() else 0L
        // A pose is reached by a ramp in short segments, so neither pitch nor loudness steps. Other
        // modes are taken at once.
        val segment = if (next.pose != null) 32 else numFrames
        var peak = 0f
        var begin = 0
        while (begin < numFrames) {
            // Everything due by now lands, and the segment stops where the next strike does.
            while (waiting.isNotEmpty() && waiting.peek().frame <= framesRendered + begin) {
                val hit = waiting.poll()
                val a = if (related(hit.bank, next)) carry(hit.amplitudes, hit.bank.pose!!.turn, turnNow) else hit.amplitudes
                for (k in 0 until min(a.size, re.size)) re[k] += a[k]
            }
            val until = waiting.peek()?.let { it.frame - framesRendered } ?: Long.MAX_VALUE
            val end = min(min(numFrames, begin + segment).toLong(), until).toInt()
            val step = if (next.pose == null || rampLeft <= end - begin) 1.0 else (end - begin) / rampLeft
            rampLeft = max(0.0, rampLeft - (end - begin))
            for (k in 0 until n) {
                ratioNow[k] += (ratio[k] - ratioNow[k]) * step
                gains[k] = hearNow[k]
                hearNow[k] += (hear[k] - hearNow[k]) * step
                rise[k] = (hearNow[k] - gains[k]) / (end - begin)
                val q = ratioNow[k]
                val f = fundamental * q
                val sigma = alpha + beta * q * q
                val r = if (f < sr * 0.45) exp(-sigma / sr) else 0.0
                cr[k] = r * cos(2 * PI * f / sr); ci[k] = r * sin(2 * PI * f / sr)
            }
            for (t in begin until end) {
                if (autoPeriod > 0 && sinceAuto >= autoPeriod) {
                    if (auto != null) for (k in 0 until min(auto.size, n)) re[k] += auto[k]
                    sinceAuto = 0
                }
                sinceAuto++
                var s = 0.0
                for (k in 0 until n) {
                    val nr = re[k] * cr[k] - im[k] * ci[k]
                    val ni = re[k] * ci[k] + im[k] * cr[k]
                    re[k] = nr; im[k] = ni
                    gains[k] += rise[k]
                    s += ni * gains[k]
                }
                val v = (s * gain).toFloat()
                output[t] = v
                if (abs(v) > peak) peak = abs(v)
            }
            begin = end
        }
        val x = next.pose?.let { carry(re, turnNow, it.turn) } ?: re
        val y = next.pose?.let { carry(im, turnNow, it.turn) } ?: im
        ringing = Ringing(next.modes, DoubleArray(n) { sqrt(x[it] * x[it] + y[it] * y[it]) }, framesRendered + numFrames)
        lastBlockPeak = peak
        framesRendered += numFrames
    }
}

/**
 * The orthogonal matrix [t] of the way from [a] to [b], both orthogonal with matching rows; null when
 * their rows differ too much for a halfway point to mean anything.
 */
private fun between(a: Array<DoubleArray>, b: Array<DoubleArray>, t: Double): Array<DoubleArray>? {
    val n = a.size
    var m = Array(n) { k -> DoubleArray(n) { (1 - t) * a[k][it] + t * b[k][it] } }
    // Newton's iteration towards the nearest orthogonal matrix, M ← (3 − M Mᵀ) M / 2.
    repeat(6) {
        val g = Array(n) { i -> DoubleArray(n) { j -> var s = 0.0; for (k in 0 until n) s += m[i][k] * m[j][k]; s } }
        var off = 0.0
        for (i in 0 until n) for (j in 0 until n) off = max(off, abs(g[i][j] - if (i == j) 1.0 else 0.0))
        if (off < 1e-9) return m
        m = Array(n) { i ->
            val row = DoubleArray(n)
            for (j in 0 until n) { val w = (if (i == j) 1.5 else 0.0) - 0.5 * g[i][j]; for (k in 0 until n) row[k] += w * m[j][k] }
            row
        }
    }
    return null
}
