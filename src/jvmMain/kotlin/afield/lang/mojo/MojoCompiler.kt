package afield.lang.mojo

import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.JAVA_DOUBLE
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandle
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Compiling a [MojoModule] into a shared library and loading it into the JVM: [MojoCompiler] and [MojoLibrary].
 */

/** A box's module compiled and loaded: its entry points, bound as FFM downcalls. */
class MojoLibrary internal constructor(
    val path: Path,
    val module: MojoModule,
    private val lookup: SymbolLookup,
) {
    private val linker = Linker.nativeLinker()

    /** `field_run(table) -> status`. */
    val run: MethodHandle = linker.downcallHandle(
        lookup.find("field_run").orElseThrow { IllegalStateException("$path has no field_run") },
        FunctionDescriptor.of(JAVA_LONG, JAVA_LONG),
    )

    /** `field_update(table, dt) -> status`, when the box defines `update`. */
    val update: MethodHandle? = if (!module.hasUpdate) null else lookup.find("field_update").map {
        linker.downcallHandle(it, FunctionDescriptor.of(JAVA_LONG, JAVA_LONG, JAVA_DOUBLE))
    }.orElse(null)

    /** The address of the exported symbol [name], for [MojoFunction]. */
    fun symbol(name: String): MemorySegment? = lookup.find(name).orElse(null)
}

/** What compiling a module gave: a library, or diagnostics. */
sealed class MojoBuild {
    abstract val diagnostics: List<MojoDiagnostic>

    class Ok(val library: MojoLibrary, override val diagnostics: List<MojoDiagnostic>, val seconds: Double, val cached: Boolean) : MojoBuild()
    class Failed(override val diagnostics: List<MojoDiagnostic>, val raw: String) : MojoBuild()
}

/**
 * Builds box modules with `mojo build --emit shared-lib` and loads them.
 *
 * - **Cached by content.** A build is keyed by a hash of the module, the prelude, the Mojo version
 *   and the flags, under `~/.afield/cache/mojo/`, so running a box again without changing it, or
 *   changing it back, loads the library it already has: no compiler.
 * - **Loaded once, never unloaded.** Every library goes into [Arena.global]. Mojo's runtime keeps
 *   process-wide state (its globals table, its thread pool) that can point into a library's code,
 *   so closing one could leave a dangling pointer for the process's exit to call. A library is tens
 *   of kilobytes; a long session of edits leaks megabytes, not more.
 * - **One build at a time.** The compiler already uses every core; two at once only make both late.
 */
object MojoCompiler {

    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "mojo-compiler").apply { isDaemon = true } }

    /** Compiled and loaded libraries by build key. */
    private val loaded = ConcurrentHashMap<String, MojoLibrary>()

    val cacheRoot: Path get() = Path.of(System.getProperty("user.home"), ".afield", "cache", "mojo")

    /** The prelude's text, from the jar. */
    val preludeText: String by lazy {
        MojoCompiler::class.java.getResource("/afield/mojo/field.mojo")?.readText()
            ?: error("afield/mojo/field.mojo is missing from the classpath")
    }

    /** `-O` for box builds: `AFIELD_MOJO_OPT` (0–3), else 3 — Mojo's default. */
    val optimization: Int get() = System.getenv("AFIELD_MOJO_OPT")?.toIntOrNull()?.coerceIn(0, 3) ?: 3

    private fun sha(vararg parts: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        parts.forEach { md.update(it.toByteArray()); md.update(0) }
        return md.digest().joinToString("") { "%02x".format(it) }.take(24)
    }

    /** The prelude, written once per content under the cache so `-I` can find it. */
    private fun preludeDirectory(): Path {
        val dir = cacheRoot.resolve("prelude-" + sha(preludeText))
        val file = dir.resolve("field.mojo")
        if (!Files.exists(file)) {
            Files.createDirectories(dir)
            val tmp = Files.createTempFile(dir, "field", ".tmp")
            Files.writeString(tmp, preludeText)
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
        return dir
    }

    /** Compile and load [module] on the compiler thread. */
    fun build(module: MojoModule): Future<MojoBuild> = executor.submit<MojoBuild> { buildNow(module) }

    /** Whether [module] is already compiled and loaded, so [build] will not start the compiler. */
    fun isLoaded(module: MojoModule): Boolean = loaded.containsKey(key(module))

    private fun key(module: MojoModule): String =
        sha(module.text, preludeText, MojoToolchain.version ?: "?", "O$optimization", System.getProperty("os.arch"))

    private val libraryExtension: String
        get() = if (System.getProperty("os.name").lowercase().contains("mac")) "dylib" else "so"

    /** Compile and load [module] on this thread. */
    fun buildNow(module: MojoModule): MojoBuild {
        val mojo = MojoToolchain.resolvedPath
            ?: return MojoBuild.Failed(listOf(MojoDiagnostic("error", MojoToolchain.describe(), -1, -1, -1)), "")
        val key = key(module)
        loaded[key]?.let { return MojoBuild.Ok(it, emptyList(), 0.0, cached = true) }

        val dir = cacheRoot.resolve(key)
        Files.createDirectories(dir)
        val source = dir.resolve("box.mojo")
        val library = dir.resolve("libbox_$key.$libraryExtension")
        Files.writeString(source, module.text)

        if (Files.exists(library)) {
            return MojoBuild.Ok(load(key, library, module), emptyList(), 0.0, cached = true)
        }

        val started = System.nanoTime()
        val partial = dir.resolve("libbox_$key.partial.$libraryExtension")
        val command = listOf(
            mojo.toString(), "build", source.toString(),
            "-I", preludeDirectory().toString(),
            "--emit", "shared-lib",
            "-O", optimization.toString(),
            "--diagnostic-format", "json",
            "-o", partial.toString(),
        )
        val process = ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true)
            .apply { environment()["MODULAR_TELEMETRY_ENABLED"] = "false" }
            .start()
        val output = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(10, TimeUnit.MINUTES)) {
            process.destroyForcibly()
            return MojoBuild.Failed(listOf(MojoDiagnostic("error", "mojo build did not finish in 10 minutes", -1, -1, -1)), output)
        }
        val seconds = (System.nanoTime() - started) / 1e9
        val diagnostics = MojoSource.parseDiagnostics(output, module, source.toString())
        if (process.exitValue() != 0 || !Files.exists(partial)) {
            val shown = diagnostics.filter { it.kind == "error" }.ifEmpty {
                listOf(MojoDiagnostic("error", cleanText(output).ifBlank { "mojo build failed (exit ${process.exitValue()})" }, -1, -1, -1))
            }
            return MojoBuild.Failed(shown + diagnostics.filter { it.kind == "warning" }, output)
        }
        if (libraryExtension == "dylib") {
            // As Mojo's own docs do for a shared library on macOS; harmless, and keeps `otool -L` honest.
            runCatching {
                ProcessBuilder("install_name_tool", "-id", "@rpath/${library.fileName}", partial.toString())
                    .redirectErrorStream(true).start().waitFor(30, TimeUnit.SECONDS)
            }
        }
        Files.move(partial, library, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        return MojoBuild.Ok(load(key, library, module), diagnostics, seconds, cached = false)
    }

    private fun load(key: String, library: Path, module: MojoModule): MojoLibrary =
        loaded.computeIfAbsent(key) { MojoLibrary(library, module, SymbolLookup.libraryLookup(library, Arena.global())) }

    /** The compiler's plain-text output without its Crashpad complaint. */
    private fun cleanText(output: String): String =
        output.lineSequence().filterNot { it.startsWith("Failed to initialize Crashpad") || it.isBlank() }.joinToString("\n")

    /** Delete cached builds not used for [days] days; returns how many went. Loaded ones stay. */
    fun prune(days: Long = 14): Int {
        val root = cacheRoot.toFile()
        if (!root.isDirectory) return 0
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days)
        var n = 0
        root.listFiles()?.filter { it.isDirectory && !it.name.startsWith("prelude-") && it.name !in loaded.keys }?.forEach { dir: File ->
            if (dir.lastModified() < cutoff) { dir.deleteRecursively(); n++ }
        }
        return n
    }
}
