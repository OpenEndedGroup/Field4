package afield.lang.mojo

import afield.document.graph.Box
import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.thickness
import afield.math.linalg.vec
import afield.ui.output.slider
import afield.ui.visualization.lines
import afield.runtime.lifecycle.Runloop
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_DOUBLE
import java.lang.foreign.ValueLayout.JAVA_FLOAT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The Kotlin end of `field.mojo`: [MojoHost]'s table of upcalls, and [MojoBuffers], the Float32 arrays Mojo and Kotlin share.
 */

/**
 * A Float32 array in native memory, shared by name between Mojo boxes (`buffer(name, count)`) and
 * Kotlin boxes ([mojoBuffer]). Its memory stays put until something asks for the same name with a
 * different count, which makes a fresh, zeroed buffer and frees this one: reading a freed buffer
 * from Kotlin throws rather than reading garbage.
 */
class MojoBuffer internal constructor(val name: String, val count: Int) {
    private val arena: Arena = Arena.ofShared()

    /** The memory: `count` floats, 64-byte aligned so any SIMD width loads it aligned. */
    val segment: MemorySegment = arena.allocate(4L * count.coerceAtLeast(1), 64)

    /** Its address, as a Mojo `Int`. */
    val address: Long get() = segment.address()

    operator fun get(i: Int): Float = segment.getAtIndex(JAVA_FLOAT, i.toLong())
    operator fun set(i: Int, v: Float) = segment.setAtIndex(JAVA_FLOAT, i.toLong(), v)
    operator fun set(i: Int, v: Double) = set(i, v.toFloat())

    /** A live view of the same memory. */
    fun asFloatBuffer(): FloatBuffer = segment.asByteBuffer().order(ByteOrder.nativeOrder()).asFloatBuffer()

    /** A copy, as a Kotlin array. */
    fun toFloatArray(): FloatArray = segment.toArray(JAVA_FLOAT)

    /** Copy [values] in from the start. */
    fun copyFrom(values: FloatArray) {
        MemorySegment.copy(values, 0, segment, JAVA_FLOAT, 0, minOf(values.size, count))
    }

    internal fun free() = runCatching { arena.close() }

    override fun toString() = "MojoBuffer('$name', $count floats)"
}

/** Every shared buffer by name: one namespace for the whole Field process. */
object MojoBuffers {
    private val buffers = ConcurrentHashMap<String, MojoBuffer>()

    /** The buffer [name] with [count] floats: the existing one if its count matches, else a fresh zeroed one. */
    fun get(name: String, count: Int): MojoBuffer {
        require(count >= 0) { "a buffer's count can't be negative ($count)" }
        return buffers.compute(name) { _, old ->
            if (old != null && old.count == count) old
            else { old?.free(); MojoBuffer(name, count) }
        }!!
    }

    /** The buffer [name] as it is, or `null`. */
    fun find(name: String): MojoBuffer? = buffers[name]

    /** Names and sizes, for a census. */
    val all: Map<String, Int> get() = buffers.mapValues { it.value.count }
}

/**
 * The table of function pointers every Mojo entry point receives, built once per process.
 *
 * Slot *i* holds an FFM upcall stub; `field.mojo` casts it to a `thin abi(.c)` function and calls it.
 * The order is the prelude's `_PRINT`, `_DISPLAY`, ... constants and must match them.
 *
 * Box code runs on the main thread, one box at a time, so the box a call is *for* is [current],
 * set around every downcall by [withBox]. A callback that throws would take the JVM down with it, so
 * every upcall catches everything and reports it to the box instead.
 */
object MojoHost {

    /** The box whose Mojo is running now. */
    @Volatile
    var current: Box? = null
        private set

    /** Callbacks for the running box: what a slider does when moved. Set by [MojoExecution]. */
    @Volatile
    internal var hooks: Hooks? = null

    /** What the running box's execution provides to the host. */
    interface Hooks {
        fun sliderMoved(box: Box, name: String, value: Double)
        fun sliderShown(box: Box, name: String): Boolean
    }

    /** Run [block] with [box] as the box Mojo callbacks address. */
    fun <T> withBox(box: Box, hooks: Hooks?, block: () -> T): T {
        val before = current
        val beforeHooks = this.hooks
        current = box
        this.hooks = hooks
        try { return block() } finally { current = before; this.hooks = beforeHooks }
    }

    /** The last error a box's Mojo raised (through the prelude), taken by whoever ran it. */
    @Volatile
    private var lastError: String? = null

    fun takeError(): String? = lastError.also { lastError = null }

    private val arena = Arena.global()
    private val linker = Linker.nativeLinker()
    private val started = System.nanoTime()

    private const val SLOTS = 11

    /** The table's address, as the generated entry points take it. */
    val table: Long by lazy { build().address() }

    private fun build(): MemorySegment {
        val t = arena.allocate(8L * SLOTS, 8)
        val lookup = MethodHandles.lookup()
        fun stub(slot: Int, method: String, type: MethodType, descriptor: FunctionDescriptor) {
            val handle = lookup.findStatic(MojoHost::class.java, method, type)
            t.setAtIndex(JAVA_LONG, slot.toLong(), linker.upcallStub(handle, descriptor, arena).address())
        }
        val j = Long::class.javaPrimitiveType!!
        val d = Double::class.javaPrimitiveType!!
        stub(0, "hostPrint", MethodType.methodType(j, j, j), FunctionDescriptor.of(JAVA_LONG, JAVA_LONG, JAVA_LONG))
        stub(1, "hostDisplay", MethodType.methodType(j, j, j, j, j), FunctionDescriptor.of(JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG))
        stub(2, "hostBuffer", MethodType.methodType(j, j, j, j), FunctionDescriptor.of(JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG))
        stub(3, "hostFrame", MethodType.methodType(j), FunctionDescriptor.of(JAVA_LONG))
        stub(4, "hostGetNumber", MethodType.methodType(d, j, j, d), FunctionDescriptor.of(JAVA_DOUBLE, JAVA_LONG, JAVA_LONG, JAVA_DOUBLE))
        stub(5, "hostSetNumber", MethodType.methodType(j, j, j, d), FunctionDescriptor.of(JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_DOUBLE))
        stub(6, "hostSlider", MethodType.methodType(d, j, j, d, d, d), FunctionDescriptor.of(JAVA_DOUBLE, JAVA_LONG, JAVA_LONG, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE))
        stub(7, "hostLines", MethodType.methodType(j, j, j, j, j), FunctionDescriptor.of(JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG))
        stub(8, "hostNow", MethodType.methodType(d), FunctionDescriptor.of(JAVA_DOUBLE))
        stub(9, "hostError", MethodType.methodType(j, j, j), FunctionDescriptor.of(JAVA_LONG, JAVA_LONG, JAVA_LONG))
        stub(10, "hostBufferCount", MethodType.methodType(j, j, j, j), FunctionDescriptor.of(JAVA_LONG, JAVA_LONG, JAVA_LONG, JAVA_LONG))
        return t
    }

    private fun text(address: Long, length: Long): String {
        if (address == 0L || length <= 0) return ""
        return String(MemorySegment.ofAddress(address).reinterpret(length).toArray(JAVA_BYTE), Charsets.UTF_8)
    }

    private inline fun <T> guarded(fallback: T, block: (Box) -> T): T {
        val box = current ?: return fallback
        return try { block(box) } catch (t: Throwable) {
            runCatching { box.println("Field could not do that for Mojo: ${t.message ?: t}") }
            fallback
        }
    }

    // ── the upcalls: static, primitive-typed, never throwing ─────────────────────────────────────

    @JvmStatic
    fun hostPrint(address: Long, length: Long): Long = guarded(0L) { box ->
        box.println(text(address, length).removeSuffix("\n"))
        0L
    }

    @JvmStatic
    fun hostDisplay(channel: Long, channelLength: Long, html: Long, htmlLength: Long): Long = guarded(0L) { box ->
        box.display(text(channel, channelLength).ifBlank { "output" }, text(html, htmlLength))
        0L
    }

    @JvmStatic
    fun hostBuffer(name: Long, nameLength: Long, count: Long): Long = guarded(0L) {
        MojoBuffers.get(text(name, nameLength), count.toInt()).address
    }

    @JvmStatic
    fun hostBufferCount(name: Long, nameLength: Long, @Suppress("UNUSED_PARAMETER") unused: Long): Long = guarded(-1L) {
        MojoBuffers.find(text(name, nameLength))?.count?.toLong() ?: -1L
    }

    @JvmStatic
    fun hostFrame(): Long = Runloop.runLoop.frame.toLong()

    @JvmStatic
    fun hostNow(): Double = (System.nanoTime() - started) / 1e9

    @JvmStatic
    fun hostGetNumber(name: Long, nameLength: Long, default: Double): Double = guarded(default) { box ->
        (inheritedProperty(box, text(name, nameLength)) as? Number)?.toDouble() ?: default
    }

    @JvmStatic
    fun hostSetNumber(name: Long, nameLength: Long, value: Double): Long = guarded(0L) { box ->
        box.setPropertyRaw(text(name, nameLength), value, true)
        0L
    }

    @JvmStatic
    fun hostSlider(name: Long, nameLength: Long, lo: Double, hi: Double, initial: Double): Double = guarded(initial) { box ->
        val key = text(name, nameLength)
        val value = (box.getPropertyRaw(key) as? Number)?.toDouble()?.coerceIn(minOf(lo, hi), maxOf(lo, hi)) ?: initial
        val hooks = hooks
        if (hooks == null || !hooks.sliderShown(box, key)) {
            if (box.getPropertyRaw(key) == null) box.setPropertyRaw(key, value, true)
            // A power-of-ten step, so a slider from 1 to 12 starting at 5 shows 5, not 5.004.
            val step = Math.pow(10.0, kotlin.math.floor(kotlin.math.log10(kotlin.math.abs(hi - lo).coerceAtLeast(1e-9) / 1000)))
            box.slider(key, lo, hi, step = step, initialValue = value) { v ->
                box.setPropertyRaw(key, v, true)
                hooks?.sliderMoved(box, key, v)
            }
        }
        value
    }

    @JvmStatic
    fun hostLines(ops: Long, count: Long, channel: Long, channelLength: Long): Long = guarded(0L) { box ->
        val list = linesFromOps(MemorySegment.ofAddress(ops).reinterpret(count * OP_FLOATS * 4), count.toInt())
        box.lines(list, channel = text(channel, channelLength).ifBlank { "lines" })
        list.size.toLong()
    }

    @JvmStatic
    fun hostError(address: Long, length: Long): Long {
        lastError = text(address, length)
        return 0L
    }

    /** Floats per op record in a `Lines`: the op, then six arguments. */
    const val OP_FLOATS = 7

    /** Turn a prelude `Lines` op list into FLines: a new FLine at each `new_line()`. */
    internal fun linesFromOps(seg: MemorySegment, count: Int): List<FLine> {
        val out = ArrayList<FLine>()
        var line = FLine()
        var empty = true
        var rgba: List<Double>? = null
        var thick: Double? = null
        var fill: Boolean? = null
        fun style(f: FLine) {
            rgba?.let { f.color = vec(it[0], it[1], it[2], it[3]) }
            thick?.let { f.thickness = it }
            fill?.let { f.filled = it }
        }
        fun flush() { if (!empty) { style(line); out += line }; line = FLine(); empty = true }
        for (i in 0 until count) {
            fun a(k: Int) = seg.getAtIndex(JAVA_FLOAT, (i * OP_FLOATS + k).toLong()).toDouble()
            when (a(0).toInt()) {
                0 -> { line.moveTo(a(1), a(2)); empty = false }
                1 -> { line.lineTo(a(1), a(2)); empty = false }
                2 -> line.close()
                3 -> rgba = listOf(a(1), a(2), a(3), a(4))
                4 -> thick = a(1)
                5 -> flush()
                6 -> fill = a(1) != 0.0
                7 -> {
                    val cx = a(1); val cy = a(2); val r = a(3)
                    val n = 48
                    for (k in 0..n) {
                        val t = 2 * PI * k / n
                        if (k == 0) line.moveTo(cx + r * cos(t), cy + r * sin(t)) else line.lineTo(cx + r * cos(t), cy + r * sin(t))
                    }
                    line.close()
                    empty = false
                }
                8 -> { line.cubicTo(a(1), a(2), 0, a(3), a(4), 0, a(5), a(6), 0); empty = false }
            }
        }
        flush()
        return out
    }

    /** [name] on [box], or the nearest parent's: how Field's inherited properties read. */
    private fun inheritedProperty(box: Box, name: String): Any? {
        val seen = HashSet<Box>()
        val queue = ArrayDeque(listOf(box))
        while (queue.isNotEmpty()) {
            val b = queue.removeFirst()
            if (!seen.add(b)) continue
            b.getPropertyRaw(name)?.let { return it }
            queue.addAll(b.parents)
        }
        return null
    }
}
