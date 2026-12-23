package afield.lang.mojo

import afield.document.graph.Box
import afield.document.graph.named
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle

/**
 * Kotlin boxes calling Mojo boxes: [mojo] finds a Mojo box's compiled library, [MojoFunction] calls one of its
 * `@export` functions, and [mojoBuffer] shares memory with it.
 */

/**
 * The compiled Mojo of [box], for calling the functions it exports.
 *
 * It follows the box: the library is whichever the box's latest whole run loaded, so editing the Mojo
 * box and running it again changes what the next call runs, without running the Kotlin again.
 * `functions` lists what it exports; `this["symbol"]` gets one.
 */
class MojoBindings internal constructor(val box: Box, private val execution: MojoExecution) {

    /** The library the box's latest whole run loaded. */
    val library: MojoLibrary
        get() = execution.library ?: throw IllegalStateException("'${box.name}' has not run yet: run it, then call into it")

    /** The box's `@export` functions, by symbol, as its latest build declares them. */
    val functions: Map<String, MojoExport> get() = library.module.exports.associateBy { it.symbol }

    private val bound = HashMap<String, MojoFunction>()

    /** The exported function [symbol], typed from its Mojo signature. */
    operator fun get(symbol: String): MojoFunction = bound.getOrPut(symbol) {
        val functions = functions
        if (symbol !in functions) throw IllegalArgumentException(
            "'${box.name}' exports no function '$symbol'" +
                if (functions.isEmpty()) " (it has no @export(\"name\") def ... abi(.c) functions)" else "; it exports ${functions.keys.joinToString()}")
        MojoFunction(box, symbol) { execution.library }
    }

    override fun toString() = "Mojo '${box.name}': ${functions.values.joinToString { "${it.symbol}(${it.parameters.joinToString { p -> p.second }}) -> ${it.returns}" }}"
}

/**
 * One `@export("symbol") def f(...) abi(.c) -> R` function of a Mojo box, callable from Kotlin.
 *
 * Arguments are converted by their Mojo type: `Int`/`Int64`/`UInt64` take any Kotlin integer,
 * `Int32`/`UInt32` an `Int`, `Float32` and `Float64` any number, `Bool` a Boolean. A pointer-shaped
 * `Pointer[...]` parameter takes a [MojoBuffer] or a `MemorySegment`, passed as it is, or a
 * `FloatArray`/`DoubleArray`/`IntArray`/`LongArray`, which is copied into native memory for the call
 * and copied back after it, so what the Mojo function wrote is in the array. A [MojoBuffer] is the
 * no-copy way. An `Int` parameter also takes a [MojoBuffer], as its address.
 *
 * Each call goes to the library [current] names at that moment — the Mojo box's latest build — and
 * holds it loaded until the call returns; a new build with a changed signature is re-read.
 */
class MojoFunction internal constructor(val box: Box, val symbol: String, private val current: () -> MojoLibrary?) {

    /** Bound to one library for good: for a library you hold a use of yourself. */
    internal constructor(box: Box, symbol: String, library: MojoLibrary) : this(box, symbol, { library })

    private class Binding(val library: MojoLibrary, val export: MojoExport, val layouts: List<ValueLayout>, val handle: MethodHandle)

    @Volatile
    private var binding: Binding? = null

    /** The signature as the latest build declares it. */
    val export: MojoExport
        get() = (current() ?: throw notRun()).module.exports.find { it.symbol == symbol }
            ?: throw IllegalStateException("'${box.name}' no longer exports '$symbol'")

    private fun notRun() = IllegalStateException("'${box.name}' has not run yet: run it, then call into it")

    private fun bindingFor(library: MojoLibrary): Binding {
        binding?.takeIf { it.library === library }?.let { return it }
        val export = library.module.exports.find { it.symbol == symbol }
            ?: throw IllegalStateException("'${box.name}' no longer exports '$symbol'; it exports ${library.module.exports.joinToString { it.symbol }.ifEmpty { "nothing" }}")
        val address = library.symbol(symbol) ?: throw IllegalStateException("'${box.name}' declares $symbol but its library has no such symbol")
        val layouts = export.parameters.map { (_, type) -> layoutFor(type) }
        val returns = if (export.returns == "None" || export.returns.isBlank()) null else layoutFor(export.returns)
        val descriptor = if (returns == null) FunctionDescriptor.ofVoid(*layouts.toTypedArray<MemoryLayout>())
            else FunctionDescriptor.of(returns, *layouts.toTypedArray<MemoryLayout>())
        return Binding(library, export, layouts, Linker.nativeLinker().downcallHandle(address, descriptor)).also { binding = it }
    }

    /** Call it. Returns the Mojo function's value as a Kotlin `Long`, `Int`, `Float`, `Double` or `Boolean`, or `Unit`. */
    operator fun invoke(vararg args: Any?): Any {
        val library = MojoCompiler.retainCurrent(current) ?: throw notRun()
        try {
            return call(bindingFor(library), args)
        } finally {
            MojoCompiler.release(library)
        }
    }

    private fun call(b: Binding, args: Array<out Any?>): Any {
        val export = b.export
        require(args.size == export.parameters.size) {
            "${export.symbol} takes ${export.parameters.size} argument${if (export.parameters.size == 1) "" else "s"} " +
                "(${export.parameters.joinToString { "${it.first}: ${it.second}" }}), not ${args.size}"
        }
        Arena.ofConfined().use { arena ->
            val copies = ArrayList<Pair<Any, MemorySegment>>()
            val converted = args.mapIndexed { i, a -> convert(export, a, export.parameters[i], b.layouts[i], arena, copies) }
            val result = MojoHost.withBox(box, null) { b.handle.invokeWithArguments(converted) }
            // Arrays went in as copies; bring what the Mojo function wrote back.
            copies.forEach { (array, seg) ->
                when (array) {
                    is FloatArray -> MemorySegment.copy(seg, ValueLayout.JAVA_FLOAT, 0, array, 0, array.size)
                    is DoubleArray -> MemorySegment.copy(seg, ValueLayout.JAVA_DOUBLE, 0, array, 0, array.size)
                    is IntArray -> MemorySegment.copy(seg, ValueLayout.JAVA_INT, 0, array, 0, array.size)
                    is LongArray -> MemorySegment.copy(seg, ValueLayout.JAVA_LONG, 0, array, 0, array.size)
                }
            }
            return result ?: Unit
        }
    }

    private fun convert(export: MojoExport, value: Any?, parameter: Pair<String, String>, layout: ValueLayout, arena: Arena, copies: MutableList<Pair<Any, MemorySegment>>): Any {
        val (name, type) = parameter
        fun bad(): Nothing = throw IllegalArgumentException("${export.symbol}: '$name' is $type, not ${value?.let { it::class.simpleName } ?: "null"}")
        return when {
            layout == ValueLayout.ADDRESS -> when (value) {
                is MojoBuffer -> value.segment
                is MemorySegment -> value
                is FloatArray -> arena.allocateFrom(ValueLayout.JAVA_FLOAT, *value).also { copies += value to it }
                is DoubleArray -> arena.allocateFrom(ValueLayout.JAVA_DOUBLE, *value).also { copies += value to it }
                is IntArray -> arena.allocateFrom(ValueLayout.JAVA_INT, *value).also { copies += value to it }
                is LongArray -> arena.allocateFrom(ValueLayout.JAVA_LONG, *value).also { copies += value to it }
                is Long -> MemorySegment.ofAddress(value)
                else -> bad()
            }
            layout == ValueLayout.JAVA_LONG -> when (value) {
                is Number -> value.toLong()
                is MojoBuffer -> value.address
                is MemorySegment -> value.address()
                else -> bad()
            }
            layout == ValueLayout.JAVA_INT -> (value as? Number)?.toInt() ?: bad()
            layout == ValueLayout.JAVA_FLOAT -> (value as? Number)?.toFloat() ?: bad()
            layout == ValueLayout.JAVA_DOUBLE -> (value as? Number)?.toDouble() ?: bad()
            layout == ValueLayout.JAVA_BOOLEAN -> value as? Boolean ?: bad()
            layout == ValueLayout.JAVA_SHORT -> (value as? Number)?.toShort() ?: bad()
            layout == ValueLayout.JAVA_BYTE -> (value as? Number)?.toByte() ?: bad()
            else -> bad()
        }
    }

    override fun toString() = binding?.export?.let { e -> "${e.symbol}(${e.parameters.joinToString { "${it.first}: ${it.second}" }}) -> ${e.returns}" } ?: "$symbol(…)"

    companion object {
        /** The C layout for a Mojo parameter or return type. */
        internal fun layoutFor(type: String): ValueLayout = when (type.substringBefore('[').trim()) {
            "Int", "Int64", "UInt", "UInt64", "c_long", "c_size_t", "c_ssize_t" -> ValueLayout.JAVA_LONG
            "Int32", "UInt32", "c_int", "c_uint" -> ValueLayout.JAVA_INT
            "Int16", "UInt16", "c_short" -> ValueLayout.JAVA_SHORT
            "Int8", "UInt8", "c_char" -> ValueLayout.JAVA_BYTE
            "Float32", "c_float" -> ValueLayout.JAVA_FLOAT
            "Float64", "c_double" -> ValueLayout.JAVA_DOUBLE
            "Bool" -> ValueLayout.JAVA_BOOLEAN
            "Pointer", "OpaquePointer", "MutOpaquePointer", "ImmOpaquePointer" -> ValueLayout.ADDRESS
            else -> throw IllegalArgumentException("Field can't call a Mojo function with a '$type' parameter or result from Kotlin; " +
                "use Int, Int32, Float32, Float64, Bool or a Pointer")
        }
    }
}

/**
 * The compiled Mojo of the box named [name] in this document, for calling its `@export` functions:
 * `val rms = mojo("kernels")["rms"]`, then `rms(samples, count)`. A Mojo box that has not run yet is compiled
 * here, which takes a second or two the first time; its top-level statements wait for it to be run.
 */
fun Box.mojo(name: String): MojoBindings {
    val target = named(name)
    val execution = target.ke as? MojoExecution
        ?: throw IllegalStateException("'$name' is not a Mojo box (give its parent Mojo as its Main Language)")
    execution.libraryForCalls()
    return MojoBindings(target, execution)
}

/** The shared Float32 buffer [name] with [count] floats, made zeroed if new — the same memory a Mojo box's `buffer(name, count)` sees. */
fun mojoBuffer(name: String, count: Int): MojoBuffer = MojoBuffers.get(name, count)

/** The shared Float32 buffer [name] as a Mojo box (or another Kotlin box) made it; throws when there is none. */
fun mojoBuffer(name: String): MojoBuffer = MojoBuffers.find(name)
    ?: throw NoSuchElementException("there is no Mojo buffer called '$name' yet (made ones: ${MojoBuffers.all.keys.joinToString().ifEmpty { "none" }})")
