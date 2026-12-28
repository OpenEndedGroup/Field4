package afield.graphics.shader

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.BitSet

/**
 * Inserts a counter into every piece of a compiled shader that runs or does not run as a whole, and says which source
 * lines each one stands for.
 *
 * It works on SPIR-V compiled with debug lines rather than on GLSL text. By then the compiler has dealt with comments,
 * macros, `#if`, `#include`, unbraced arms, fall-through and short-circuit operators: a basic block is a label, and an
 * `OpLine` gives each instruction its file and line. Nothing here parses GLSL, so there is nothing for awkward GLSL to
 * confuse, and the author's own compile, with its error messages, is not involved. `dev_docs/SHADER_LINE_COUNTS.md` has
 * the comparison with a source pass.
 */

/** How a counted shader records that a line was reached. */
enum class LineCounting {
    /** No counting: the shader is compiled as it would be without any of this. */
    OFF,

    /** How many times each line was reached, added up as each invocation ends. */
    EXACT,

    /** Whether each line was reached at all: a flag, written the first time in a frame. */
    HIT_OR_MISS
}

/** One line of one compiled source, by the name the compiler was given for it. */
internal data class SpirvLine(val file: String, val line: Int)

/**
 * A counted stage. [slots] holds, for each counter, the lines whose code runs exactly when that counter is bumped;
 * [entry] is the counter for the start of `main`, so its count is how many times the shader itself ran.
 */
internal class CountedSpirv(
    val words: ByteArray,
    val slots: List<Set<SpirvLine>>,
    val entry: Int,
    val set: Int,
    val binding: Int,
    /** True when early fragment tests were asked for, so hidden fragments are not counted. */
    val afterDepthTest: Boolean,
    /** True when the shader can tint its output by whether the pixel reached a chosen line. */
    val canHighlight: Boolean,
    /** The names of the functions that have code. A function nothing calls is dropped by the compiler. */
    val functions: Set<String>,
) {
    /** `data[]`: one flag, then the low words, the high words and the highlight flags, then arrivals and a word that stays 0. */
    val dataWords: Int get() = 3 + 3 * slots.size
}

/** A module this pass will not touch, with the reason in words for the person who asked for counts. */
internal class CannotCountLines(message: String) : Exception(message)

internal object SpirvLineCounter {
    /** The first binding tried; one per stage follows, above the ones `fieldStats` (61, 62) and `fieldProbe` (63) use. */
    const val FIRST_BINDING = 64

    private const val MAGIC = 0x07230203

    // Opcodes, by their names in the SPIR-V specification.
    private const val SourceContinued = 2
    private const val Source = 3
    private const val Name = 5
    private const val StringOp = 7
    private const val Line = 8
    private const val MemoryModel = 14
    private const val EntryPoint = 15
    private const val ExecutionMode = 16
    private const val TypeVoid = 19
    private const val TypeBool = 20
    private const val TypeInt = 21
    private const val TypeFloat = 22
    private const val TypeVector = 23
    private const val TypeArray = 28
    private const val TypeStruct = 30
    private const val TypePointer = 32
    private const val TypeFunction = 33
    private const val Constant = 43
    private const val ConstantComposite = 44
    private const val ConstantFalse = 42
    private const val ConstantTrue = 41
    private const val Function = 54
    private const val FunctionParameter = 55
    private const val FunctionEnd = 56
    private const val FunctionCall = 57
    private const val Variable = 59
    private const val Load = 61
    private const val Store = 62
    private const val AccessChain = 65
    private const val Decorate = 71
    private const val MemberDecorate = 72
    private const val IAdd = 128
    private const val FAdd = 129
    private const val FMul = 133
    private const val IEqual = 170
    private const val INotEqual = 171
    private const val AtomicLoad = 227
    private const val AtomicStore = 228
    private const val AtomicIAdd = 234
    private const val Phi = 245
    private const val LoopMerge = 246
    private const val SelectionMerge = 247
    private const val Label = 248
    private const val Branch = 249
    private const val BranchConditional = 250
    private const val Kill = 252
    private const val Return = 253
    private const val NoLine = 317
    private const val ImageWrite = 99
    private const val TerminateInvocation = 4416
    private const val IgnoreIntersection = 4448
    private const val TerminateRay = 4449
    private const val Demote = 5380
    private const val EmitMeshTasks = 5294
    private const val ULessThan = 176
    private const val BitwiseAnd = 199

    private const val StorageBuffer = 12
    private const val Private = 6
    private const val Output = 3

    private const val BlockDecoration = 2
    private const val ArrayStrideDecoration = 6
    private const val BuiltInDecoration = 11
    private const val LocationDecoration = 30
    private const val IndexDecoration = 32
    private const val BindingDecoration = 33
    private const val SetDecoration = 34
    private const val OffsetDecoration = 35

    private const val EarlyFragmentTests = 9
    private const val DepthReplacing = 12
    private const val StencilReplacing = 5027
    private const val BuiltInSampleMask = 20
    private const val VulkanMemoryModel = 3

    /** Everything that comes before the types, constants and global variables. */
    private val preamble: BitSet = BitSet().apply {
        intArrayOf(2, 3, 4, 5, 6, 7, 10, 11, 14, 15, 16, 17, 71, 72, 73, 74, 75, 330, 331, 332, 5632, 5633).forEach(::set)
    }

    /** Ends the invocation wherever it stands, so what follows it, here or in a caller, may not run. */
    private val ending = intArrayOf(Kill, TerminateInvocation, IgnoreIntersection, TerminateRay, Demote, EmitMeshTasks).toHashSet()

    /** Growable list of words. */
    private class Words(capacity: Int = 256) {
        var a = IntArray(capacity)
        var n = 0
        fun add(w: Int) {
            if (n == a.size) a = a.copyOf(n * 2)
            a[n++] = w
        }
        fun op(opcode: Int, vararg operands: Int) {
            add(((operands.size + 1) shl 16) or opcode)
            operands.forEach(::add)
        }
        fun copy(from: IntArray, start: Int, count: Int) {
            for (i in start until start + count) add(from[i])
        }
    }

    private fun words(code: ByteBuffer): IntArray {
        val view = code.duplicate().order(ByteOrder.nativeOrder())
        view.rewind()
        return IntArray(view.remaining() / 4).also { view.asIntBuffer().get(it) }
    }

    private fun literal(w: IntArray, start: Int, end: Int): String {
        val bytes = ArrayList<Byte>()
        for (i in start until end) for (b in 0..3) {
            val c = (w[i] ushr (8 * b)).toByte()
            if (c.toInt() == 0) return String(bytes.toByteArray())
            bytes += c
        }
        return String(bytes.toByteArray())
    }

    /** A run of instructions that all execute or none do: from [at] (a word index to insert at) to the next one. */
    private class Segment(val at: Int, val isEntry: Boolean) {
        val lines = LinkedHashSet<SpirvLine>()
        var slot = -1
    }

    /**
     * [code], compiled with debug lines, with a counter in every block that has a line. [bindingHint] picks among the
     * stages of one pipeline. With [highlight], a fragment shader also gets the code that tints its first colour output.
     */
    fun instrument(code: ByteBuffer, kind: ShaderKind, mode: LineCounting, highlight: Boolean = false): CountedSpirv {
        val w = words(code)
        if (w.size < 5 || w[0] != MAGIC) throw CannotCountLines("the compiled shader is not SPIR-V this machine can read")

        // ---- what the module already has
        val strings = HashMap<Int, String>()
        val names = HashMap<Int, String>()
        val pointerTypes = HashMap<Pair<Int, Int>, Int>()
        val pointerClass = HashMap<Int, Int>()
        val resultType = HashMap<Int, Int>()
        val variables = ArrayList<IntArray>()
        val vectors = HashMap<Int, Pair<Int, Int>>()
        val locations = HashMap<Int, Int>()
        val indexed = HashSet<Int>()
        val sets = HashMap<Int, Int>()
        val bindings = HashMap<Int, Int>()
        var uint = 0; var void = 0; var bool = 0; var float = 0
        var memoryModel = 1
        var typesAt = -1
        var functionsAt = -1
        var entryAt = -1
        var entryFunction = 0
        var entryPoints = 0
        var modesAt = -1
        val executionModes = HashSet<Int>()
        var writesSampleMask = false
        var writesMemory = false
        val functionTypes = HashMap<List<Int>, Int>()

        var i = 5
        while (i < w.size) {
            val op = w[i] and 0xffff
            val n = w[i] ushr 16
            if (n == 0 || i + n > w.size) throw CannotCountLines("the compiled shader is truncated")
            if (typesAt < 0 && !preamble.get(op)) typesAt = i
            when (op) {
                StringOp -> strings[w[i + 1]] = literal(w, i + 2, i + n)
                Name -> names[w[i + 1]] = literal(w, i + 2, i + n)
                MemoryModel -> memoryModel = w[i + 2]
                EntryPoint -> { entryPoints++; entryAt = i; entryFunction = w[i + 2]; modesAt = i + n }
                ExecutionMode -> { executionModes += w[i + 2]; modesAt = i + n }
                TypeVoid -> void = w[i + 1]
                TypeBool -> bool = w[i + 1]
                TypeInt -> if (w[i + 2] == 32 && w[i + 3] == 0) uint = w[i + 1]
                TypeFloat -> if (w[i + 2] == 32) float = w[i + 1]
                TypeVector -> vectors[w[i + 1]] = w[i + 2] to w[i + 3]
                TypePointer -> { pointerTypes[w[i + 2] to w[i + 3]] = w[i + 1]; pointerClass[w[i + 1]] = w[i + 2] }
                TypeFunction -> functionTypes[(2 until n).map { w[i + it] }] = w[i + 1]
                Variable -> { variables += intArrayOf(w[i + 2], w[i + 1], w[i + 3]); resultType[w[i + 2]] = w[i + 1] }
                // Everything that can yield a pointer, for finding what a store writes to.
                AccessChain, 66, 67, 70, FunctionParameter, FunctionCall, Load, 83, 120, 124, 169, Phi, 1 -> resultType[w[i + 2]] = w[i + 1]
                Decorate -> when (w[i + 2]) {
                    LocationDecoration -> locations[w[i + 1]] = w[i + 3]
                    IndexDecoration -> if (w[i + 3] != 0) indexed += w[i + 1]
                    SetDecoration -> sets[w[i + 1]] = w[i + 3]
                    BindingDecoration -> bindings[w[i + 1]] = w[i + 3]
                    BuiltInDecoration -> if (w[i + 3] == BuiltInSampleMask) writesSampleMask = true
                }
                Function -> if (functionsAt < 0) functionsAt = i
                Store -> {
                    val target = resultType[w[i + 1]]?.let(pointerClass::get)
                    if (target == null || target !in intArrayOf(7, Private, Output, 4)) writesMemory = true
                }
                ImageWrite, 63, 64 -> writesMemory = true
                in AtomicStore..242, 5614, 5615, 6035 -> writesMemory = true
            }
            i += n
        }
        if (entryPoints != 1 || functionsAt < 0) throw CannotCountLines("the compiled shader has $entryPoints entry points, and counting handles one")
        // An OpLine belongs to the function after it.
        while (true) {
            val before = previous(w, functionsAt, typesAt) ?: break
            if (w[before] and 0xffff != Line && w[before] and 0xffff != NoLine) break
            functionsAt = before
        }

        // ---- functions, segments, and which calls may not come back
        val calls = HashMap<Int, MutableSet<Int>>()
        val ends = HashSet<Int>()
        i = functionsAt
        var function = 0
        while (i < w.size) {
            val op = w[i] and 0xffff
            when {
                op == Function -> function = w[i + 2]
                op == FunctionCall -> calls.getOrPut(function) { HashSet() } += w[i + 3]
                op in ending -> ends += function
            }
            i += w[i] ushr 16
        }
        val mayEnd = HashSet(ends)
        do {
            val grew = calls.filter { (caller, callees) -> caller !in mayEnd && callees.any { it in mayEnd } }.keys
            mayEnd += grew
        } while (grew.isNotEmpty())

        val segments = ArrayList<Segment>()
        val returns = ArrayList<Int>()
        val functionNames = LinkedHashSet<String>()
        i = functionsAt
        var line: SpirvLine? = null
        var header: SpirvLine? = null
        var current: Segment? = null
        var firstBlock = false
        var awaiting = false
        fun open(at: Int, entry: Boolean) {
            current = Segment(at, entry).also(segments::add)
        }
        while (i < w.size) {
            val op = w[i] and 0xffff
            val n = w[i] ushr 16
            when (op) {
                Line -> line = strings[w[i + 1]]?.let { SpirvLine(it, w[i + 2]) }
                NoLine -> line = null
                Function -> {
                    function = w[i + 2]
                    names[function]?.let { functionNames += it.substringBefore('(') }
                    header = line
                    firstBlock = true
                    current = null
                }
                FunctionParameter, FunctionEnd -> line = null
                Label -> { awaiting = true; line = null; current = null }
                Phi, Variable -> {}
                else -> {
                    if (awaiting) {
                        // Past the label, its phis and the function's variables: the first place a call may go.
                        open(i, function == entryFunction && firstBlock)
                        if (firstBlock) header?.let { current!!.lines += it }
                        firstBlock = false
                        awaiting = false
                    }
                    if (op != SelectionMerge && op != LoopMerge) line?.let { current!!.lines += it }
                    if (op == Return && function == entryFunction) returns += i
                    if (op == Demote || (op == FunctionCall && w[i + 3] in mayEnd)) open(i + n, false)
                }
            }
            i += n
        }

        val counted = segments.filter { it.lines.isNotEmpty() || it.isEntry }
        counted.forEachIndexed { index, s -> s.slot = index }
        val count = counted.size
        val entry = counted.single { it.isEntry }.slot

        // ---- where the counters are bound
        val usedSet = bindings.keys.mapNotNull { sets[it] ?: 0 }.minOrNull() ?: 0
        val taken = bindings.filter { (sets[it.key] ?: 0) == usedSet }.values.toHashSet()
        var binding = FIRST_BINDING + kind.ordinal
        while (binding in taken) binding += ShaderKind.entries.size

        // ---- new ids, types and functions
        var bound = w[3]
        fun id() = bound++
        val annotations = Words()
        val globals = Words()
        val interfaceIds = ArrayList<Int>()
        fun pointer(storage: Int, type: Int): Int = pointerTypes.getOrPut(storage to type) {
            id().also { globals.op(TypePointer, it, storage, type) }
        }
        if (uint == 0) { uint = id(); globals.op(TypeInt, uint, 32, 0) }
        if (void == 0) { void = id(); globals.op(TypeVoid, void) }
        if (bool == 0) { bool = id(); globals.op(TypeBool, bool) }
        val constants = HashMap<Int, Int>()
        fun constant(v: Int): Int = constants.getOrPut(v) { id().also { globals.op(Constant, uint, it, v) } }

        val array = id()
        globals.op(TypeArray, array, uint, constant(3 + 3 * count))
        annotations.op(Decorate, array, ArrayStrideDecoration, 4)
        val struct = id()
        globals.op(TypeStruct, struct, array)
        annotations.op(Decorate, struct, BlockDecoration)
        annotations.op(MemberDecorate, struct, 0, OffsetDecoration, 0)
        val structPointer = pointer(StorageBuffer, struct)
        val wordPointer = pointer(StorageBuffer, uint)
        val counters = id()
        globals.op(Variable, structPointer, counters, StorageBuffer)
        annotations.op(Decorate, counters, SetDecoration, usedSet)
        annotations.op(Decorate, counters, BindingDecoration, binding)
        interfaceIds += counters

        val colour = if (highlight && kind == ShaderKind.FRAGMENT_SHADER) variables.firstOrNull { (variable, type, storage) ->
            storage == Output && locations[variable] == 0 && variable !in indexed &&
                pointerTypes.entries.firstOrNull { it.value == type }?.key?.second?.let(vectors::get)
                    ?.let { (component, size) -> component == float && size >= 3 } == true
        } else null
        val lights = colour != null
        var reached = 0
        val yes = id()
        if (lights) {
            val no = id()
            globals.op(ConstantTrue, bool, yes)
            globals.op(ConstantFalse, bool, no)
            reached = id()
            globals.op(Variable, pointer(Private, bool), reached, Private, no)
            interfaceIds += reached
        }

        fun functionType(vararg parameters: Int): Int = functionTypes.getOrPut(listOf(void) + parameters.toList()) {
            id().also { globals.op(TypeFunction, it, void, *parameters) }
        }
        // Device scope, or queue family where the module declares the Vulkan memory model without device scope.
        val scope = constant(if (memoryModel == VulkanMemoryModel) 5 else 1)
        val relaxed = constant(0)
        val zero = constant(0)
        val one = constant(1)
        val bodies = Words()

        // Each invocation keeps its own tally, in variables the compiler can hold in registers, and adds it to the buffer as
        // it ends. An atomic add at every step of a loop costs many times what the loop does.
        //
        // The tallies start from `begin`, not from 0. Apple's shader compiler takes a count that rises from a constant in a
        // loop to be equal across a SIMD group, though its members leave the loop at different times, and adds the first
        // one's 32 times over. What an atomic add returns differs between them, so a count that starts there is not merged.
        val tallies = IntArray(count) {
            id().also { tally ->
                globals.op(Variable, pointer(Private, uint), tally, Private, zero)
                interfaceIds += tally
            }
        }

        val settle = id()
        run {
            val slot = id(); val times = id()
            bodies.op(Function, void, settle, 0, functionType(uint, uint))
            bodies.op(FunctionParameter, uint, slot)
            bodies.op(FunctionParameter, uint, times)
            bodies.op(Label, id())
            val any = id(); val some = id(); val none = id()
            bodies.op(INotEqual, bool, any, times, zero)
            bodies.op(SelectionMerge, none, 0)
            bodies.op(BranchConditional, any, some, none)
            bodies.op(Label, some)
            val low = id(); val lowAt = id()
            bodies.op(IAdd, uint, low, slot, one)
            bodies.op(AccessChain, wordPointer, lowAt, counters, zero, low)
            val old = id(); val test = id(); val then = id(); val done = id()
            if (mode == LineCounting.EXACT) {
                // 64 bits: a full-window shader with a long loop passes 2^32 in one frame.
                val now = id()
                bodies.op(AtomicIAdd, uint, old, lowAt, scope, relaxed, times)
                bodies.op(IAdd, uint, now, old, times)
                bodies.op(ULessThan, bool, test, now, old)
            } else {
                bodies.op(AtomicLoad, uint, old, lowAt, scope, relaxed)
                bodies.op(IEqual, bool, test, old, zero)
            }
            bodies.op(SelectionMerge, done, 0)
            bodies.op(BranchConditional, test, then, done)
            bodies.op(Label, then)
            if (mode == LineCounting.EXACT) {
                val high = id(); val highAt = id()
                bodies.op(IAdd, uint, high, low, constant(count))
                bodies.op(AccessChain, wordPointer, highAt, counters, zero, high)
                bodies.op(AtomicIAdd, uint, id(), highAt, scope, relaxed, one)
            } else {
                bodies.op(AtomicStore, lowAt, scope, relaxed, one)
            }
            bodies.op(Branch, done)
            bodies.op(Label, done)
            if (lights) {
                val at = id(); val flagAt = id(); val flag = id(); val chosen = id(); val mark = id(); val end = id()
                bodies.op(IAdd, uint, at, low, constant(2 * count))
                bodies.op(AccessChain, wordPointer, flagAt, counters, zero, at)
                bodies.op(Load, uint, flag, flagAt)
                bodies.op(INotEqual, bool, chosen, flag, zero)
                bodies.op(SelectionMerge, end, 0)
                bodies.op(BranchConditional, chosen, mark, end)
                bodies.op(Label, mark)
                bodies.op(Store, reached, yes)
                bodies.op(Branch, end)
                bodies.op(Label, end)
            }
            bodies.op(Branch, none)
            bodies.op(Label, none)
            bodies.op(Return)
            bodies.op(FunctionEnd)
        }

        val begin = id()
        run {
            bodies.op(Function, void, begin, 0, functionType())
            bodies.op(Label, id())
            val arrivalsAt = id(); val nothingAt = id(); val arrival = id(); val nothing = id(); val start = id()
            bodies.op(AccessChain, wordPointer, arrivalsAt, counters, zero, constant(1 + 3 * count))
            bodies.op(AccessChain, wordPointer, nothingAt, counters, zero, constant(2 + 3 * count))
            bodies.op(AtomicIAdd, uint, arrival, arrivalsAt, scope, relaxed, one)
            bodies.op(Load, uint, nothing, nothingAt)
            bodies.op(BitwiseAnd, uint, start, arrival, nothing)
            tallies.forEach { bodies.op(Store, it, start) }
            bodies.op(Return)
            bodies.op(FunctionEnd)
        }

        val finish = id()
        bodies.op(Function, void, finish, 0, functionType())
        bodies.op(Label, id())
        tallies.forEachIndexed { slot, tally ->
            val times = id()
            bodies.op(Load, uint, times, tally)
            bodies.op(FunctionCall, void, id(), settle, constant(slot), times)
        }
        bodies.op(Return)
        bodies.op(FunctionEnd)

        var tint = 0
        if (lights) {
            val (output, outputPointer, _) = colour
            val vector = pointerTypes.entries.first { it.value == outputPointer }.key.second
            val size = vectors.getValue(vector).second
            fun vec(vararg v: Float): Int {
                val parts = v.take(size).map { f -> id().also { globals.op(Constant, float, it, f.toRawBits()) } }
                return id().also { globals.op(ConstantComposite, vector, it, *parts.toIntArray()) }
            }
            val dim = vec(0.22f, 0.22f, 0.22f, 1f)
            val glow = vec(0.78f, 0.36f, 0.04f, 0f)
            tint = id()
            bodies.op(Function, void, tint, 0, functionType())
            bodies.op(Label, id())
            val onAt = id(); val on = id(); val test = id(); val then = id(); val done = id()
            bodies.op(AccessChain, wordPointer, onAt, counters, zero, zero)
            bodies.op(Load, uint, on, onAt)
            bodies.op(INotEqual, bool, test, on, zero)
            bodies.op(SelectionMerge, done, 0)
            bodies.op(BranchConditional, test, then, done)
            bodies.op(Label, then)
            val was = id(); val dimmed = id(); val lit = id(); val add = id()
            bodies.op(Load, vector, was, output)
            bodies.op(FMul, vector, dimmed, was, dim)
            bodies.op(Store, output, dimmed)
            val r = id()
            bodies.op(Load, bool, r, reached)
            bodies.op(SelectionMerge, add, 0)
            bodies.op(BranchConditional, r, lit, add)
            bodies.op(Label, lit)
            val brighter = id()
            bodies.op(FAdd, vector, brighter, dimmed, glow)
            bodies.op(Store, output, brighter)
            bodies.op(Branch, add)
            bodies.op(Label, add)
            bodies.op(Branch, done)
            bodies.op(Label, done)
            bodies.op(Return)
            bodies.op(FunctionEnd)
        }

        // A shader that writes memory is run for hidden fragments too, unless it asks for its depth test first. Asking is
        // safe when nothing it does could tell: no discard, no depth or coverage output, no writes of its own.
        val early = EarlyFragmentTests in executionModes
        val askEarly = kind == ShaderKind.FRAGMENT_SHADER && !early && ends.isEmpty() && !writesMemory && !writesSampleMask &&
            DepthReplacing !in executionModes && StencilReplacing !in executionModes

        // ---- the module again, with all of that in it
        val out = Words(w.size + 4096)
        out.copy(w, 0, 5)
        val insertions = counted.associateBy({ it.at }, { it.slot })
        val returnSet = returns.toHashSet()
        i = 5
        while (i < w.size) {
            val op = w[i] and 0xffff
            val n = w[i] ushr 16
            if (i == typesAt) out.copy(annotations.a, 0, annotations.n)
            if (i == functionsAt) out.copy(globals.a, 0, globals.n)
            insertions[i]?.let { slot ->
                if (slot == entry) out.op(FunctionCall, void, id(), begin)
                val was = id(); val now = id()
                out.op(Load, uint, was, tallies[slot])
                out.op(IAdd, uint, now, was, one)
                out.op(Store, tallies[slot], now)
            }
            if (i in returnSet || op in ending) out.op(FunctionCall, void, id(), finish)
            if (tint != 0 && i in returnSet) out.op(FunctionCall, void, id(), tint)
            when {
                // Debug lines and the embedded source have done their work.
                op == Line || op == NoLine || op == Source || op == SourceContinued -> {}
                i == entryAt -> {
                    val at = out.n
                    out.copy(w, i, n)
                    // From SPIR-V 1.4 an entry point lists every global it uses.
                    if (w[1] >= 0x00010400) {
                        interfaceIds.forEach(out::add)
                        out.a[at] = ((n + interfaceIds.size) shl 16) or op
                    }
                }
                else -> out.copy(w, i, n)
            }
            i += n
            if (i == modesAt && askEarly) out.op(ExecutionMode, entryFunction, EarlyFragmentTests)
        }
        out.copy(bodies.a, 0, bodies.n)
        out.a[3] = bound

        val bytes = ByteArray(out.n * 4)
        ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).asIntBuffer().put(out.a, 0, out.n)
        return CountedSpirv(
            words = bytes,
            slots = counted.map { it.lines },
            entry = entry,
            set = usedSet,
            binding = binding,
            afterDepthTest = early || askEarly,
            canHighlight = lights,
            functions = functionNames,
        )
    }

    /** The instruction just before [at], walking from [from] because instructions only link forwards. */
    private fun previous(w: IntArray, at: Int, from: Int): Int? {
        var i = from
        var last: Int? = null
        while (i < at) { last = i; i += w[i] ushr 16 }
        return last
    }
}
