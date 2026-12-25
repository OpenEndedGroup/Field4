package afield.lang.mojo

/**
 * What the editor offers while typing in a Mojo box: [MojoCatalog].
 */

/** One completion: a name, its kind, a signature to show beside it, and a line of documentation. */
data class MojoCompletion(val name: String, val kind: String, val signature: String?, val doc: String)

/**
 * Completions for a Mojo box, from three places: the names the box itself declares (`def`, `struct`,
 * `var`, `comptime`), Field's prelude (`field.mojo`), and a short list of Mojo's keywords and the
 * standard-library names a box reaches for most. After a `.`, the members of the prelude's `Buffer`
 * and `Lines` and the commonest `List`, `String` and `SIMD` methods.
 *
 * With Mojo's language server ([MojoLsp]) answering, its members replace the list after a `.` and its
 * names join the list otherwise; this catalog then supplies the documentation for the names it knows.
 */
object MojoCatalog {

    val KEYWORDS = listOf(
        "def", "struct", "trait", "enum", "union", "comptime", "var", "ref", "mut", "out", "deinit",
        "raises", "abi", "thin", "if", "elif", "else", "for", "in", "while", "break", "continue",
        "return", "try", "except", "finally", "raise", "with", "guard", "match", "case", "from",
        "import", "as", "pass", "True", "False", "None", "and", "or", "not", "is", "Self", "self",
    )

    private val PRELUDE = listOf(
        MojoCompletion("print", "function", "print(*values, sep=\" \", end=\"\\n\")", "Print to the box's output."),
        MojoCompletion("display", "function", "display(channel, html)", "Set one panel of the box's output to HTML; display(html) sets `output`."),
        MojoCompletion("buffer", "function", "buffer(name, count) -> Buffer", "A Float32 array Field owns, shared by name with Kotlin boxes (mojoBuffer) and kept across runs."),
        MojoCompletion("number", "function", "number(name, default=0.0) -> Float64", "The box's numeric property `name`, looked up through its parents."),
        MojoCompletion("set_number", "function", "set_number(name, value)", "Set the box's numeric property `name`."),
        MojoCompletion("slider", "function", "slider(name, lo, hi, initial) -> Float64", "A slider in the box's output that writes property `name`; returns its value."),
        MojoCompletion("frame", "function", "frame() -> Int", "Field's frame counter."),
        MojoCompletion("now", "function", "now() -> Float64", "Seconds since Field started; in a docs video, since the film did."),
        MojoCompletion("show", "function", "show(lines, channel=\"lines\", w=0, h=0)", "Display a Lines drawing in the box's output, w by h if you give a size."),
        MojoCompletion("Lines", "struct", "Lines()", "A drawing: move_to, line_to, cubic_to, circle, close, new_line, color, thickness, filled."),
        MojoCompletion("Buffer", "struct", "Buffer(address, count)", "A shared Float32 array: b[i], b.load[8](i), b.store(i, v), len(b)."),
        MojoCompletion("gpu_run", "function", "gpu_run[kernel](count, *args, wait=True)", "Run a kernel on the GPU for count indices (from field_gpu import *)."),
        MojoCompletion("gpu_buffer", "function", "gpu_buffer(name, count)", "A shared buffer as a GPU kernel takes it, in place (from field_gpu import *)."),
        MojoCompletion("gpu", "function", "gpu() -> DeviceContext", "Modular's DeviceContext, one for the whole of Field (from field_gpu import *)."),
        MojoCompletion("Floats", "comptime", null, "A gpu_buffer inside a kernel: a pointer to its floats (from field_gpu import *)."),
        MojoCompletion("update", "function", "def update(dt: Float64)", "Define it, then Launch the box: Field calls it once a frame."),
    )

    private val STDLIB = listOf(
        MojoCompletion("range", "function", "range(end) / range(start, end, step)", "Integers from start to end."),
        MojoCompletion("len", "function", "len(x) -> Int", "The length of a Sized value."),
        MojoCompletion("abs", "function", "abs(x)", "Absolute value."),
        MojoCompletion("min", "function", "min(a, b)", "The smaller value."),
        MojoCompletion("max", "function", "max(a, b)", "The larger value."),
        MojoCompletion("Int", "struct", null, "A machine-width signed integer."),
        MojoCompletion("Float32", "struct", null, "SIMD[DType.float32, 1]."),
        MojoCompletion("Float64", "struct", null, "SIMD[DType.float64, 1]."),
        MojoCompletion("Bool", "struct", null, "True or False."),
        MojoCompletion("String", "struct", null, "A UTF-8 string."),
        MojoCompletion("List", "struct", "List[T]()", "A growable array."),
        MojoCompletion("Dict", "struct", "Dict[K, V]()", "A hash map."),
        MojoCompletion("SIMD", "struct", "SIMD[DType.float32, 8](...)", "A fixed-width vector of one dtype."),
        MojoCompletion("DType", "struct", null, "Element types: DType.float32, DType.int32, ..."),
        MojoCompletion("Error", "struct", "Error(message)", "Raise one to stop the run with a message."),
        MojoCompletion("Pointer", "struct", "Pointer[T, origin](unsafe_from_address=...)", "A raw pointer; prefer Buffer."),
        MojoCompletion("MutUntrackedOrigin", "comptime", null, "The origin for a pointer whose memory Mojo does not track."),
        MojoCompletion("vectorize", "function", "vectorize[width](size, fn)", "from std.algorithm import vectorize — fn is `def f[width: Int](i: Int) {var b}:`, its captures in braces."),
        MojoCompletion("sqrt", "function", "sqrt(x)", "from std.math import sqrt"),
        MojoCompletion("sin", "function", "sin(x)", "from std.math import sin"),
        MojoCompletion("cos", "function", "cos(x)", "from std.math import cos"),
        MojoCompletion("pi", "comptime", null, "from std.math import pi"),
        MojoCompletion("simd_width_of", "function", "simd_width_of[DType.float32]()", "from std.sys import simd_width_of — the target's natural SIMD width."),
    )

    private val MEMBERS = listOf(
        MojoCompletion("load", "method", "b.load[width](i) -> SIMD", "Buffer: load width floats from index i."),
        MojoCompletion("store", "method", "b.store(i, v)", "Buffer: store a SIMD vector at index i."),
        MojoCompletion("fill", "method", "b.fill(value)", "Buffer: set every element."),
        MojoCompletion("ptr", "method", "b.ptr() -> Pointer[Float32, ...]", "Buffer: the raw pointer."),
        MojoCompletion("count", "field", null, "Buffer: its length."),
        MojoCompletion("move_to", "method", "l.move_to(x, y)", "Lines: start a path."),
        MojoCompletion("line_to", "method", "l.line_to(x, y)", "Lines: a straight segment."),
        MojoCompletion("cubic_to", "method", "l.cubic_to(c1x, c1y, c2x, c2y, x, y)", "Lines: a cubic Bézier segment."),
        MojoCompletion("circle", "method", "l.circle(x, y, r)", "Lines: a closed circle."),
        MojoCompletion("close", "method", "l.close()", "Lines: close the path."),
        MojoCompletion("new_line", "method", "l.new_line()", "Lines: start a separate line with its own style."),
        MojoCompletion("color", "method", "l.color(r, g, b, a=1.0)", "Lines: the current line's color, 0–1."),
        MojoCompletion("thickness", "method", "l.thickness(t)", "Lines: stroke thickness."),
        MojoCompletion("filled", "method", "l.filled(True)", "Lines: fill the current line."),
        MojoCompletion("append", "method", "xs.append(x)", "List: add to the end."),
        MojoCompletion("reduce_add", "method", "v.reduce_add()", "SIMD: sum of the lanes."),
        MojoCompletion("reduce_max", "method", "v.reduce_max()", "SIMD: the largest lane."),
        MojoCompletion("byte_length", "method", "s.byte_length()", "String: length in bytes."),
        MojoCompletion("format", "method", "\"{} {}\".format(a, b)", "String: fill `{}` placeholders."),
    )

    private val DECLARED = Regex("""^\s*(?:def|struct|trait|enum|union|comptime|var)\s+([A-Za-z_]\w*)""", RegexOption.MULTILINE)

    /** Completions for [prefix] in [code]; [member] when the word follows a `.`. */
    fun complete(code: String, prefix: String, member: Boolean, server: List<MojoLsp.Item>? = null): List<MojoCompletion> {
        val pool = if (member) MEMBERS else {
            val own = DECLARED.findAll(code).map { it.groupValues[1] }.filter { !it.startsWith("__field") }.distinct()
                .map { MojoCompletion(it, "value", null, "declared in this box") }.toList()
            own + PRELUDE + STDLIB + KEYWORDS.map { MojoCompletion(it, "keyword", null, "Mojo keyword") }
        }
        val listed = pool.filter { it.name.startsWith(prefix) && it.name != prefix }.distinctBy { it.name }
        if (server.isNullOrEmpty()) return listed
        // The server knows the real members and what is in scope; the catalog knows what they mean.
        val documented = (if (member) MEMBERS else PRELUDE + STDLIB).associateBy { it.name }
        val offered = server.asSequence()
            .filter { it.label.startsWith(prefix) && it.label != prefix }
            .filter { prefix.startsWith("_") || !it.label.startsWith("_") }
            .filter { it.label !in SERVER_NOISE }
            // Methods and fields first, then types and the rest, CONSTANTS last; the server's order within each.
            .sortedBy { when { it.label.none { c -> c.isLowerCase() } -> 2; it.kind in setOf(2, 3, 4, 5, 10) -> 0; else -> 1 } }
            .map { documented[it.label] ?: MojoCompletion(it.label, MojoLsp.kindName(it.kind), null, "") }
            .toList()
        return (if (member) offered else listed + offered).distinctBy { it.name }
    }

    /** Names the server offers that a box never writes: the implicit `std`, and what the prelude imports for itself. */
    private val SERVER_NOISE = setOf("std", "initialize_runtime")
}
