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

/**
 * A box's module compiled and loaded: its entry points, bound as FFM downcalls.
 *
 * Its users (the box whose current build it is, a launched box's frame loop, a Kotlin call in
 * progress) each hold one use, taken with [MojoCompiler.retain] and given back with
 * [MojoCompiler.release]; when the last goes, the library is unloaded.
 */
class MojoLibrary internal constructor(
    val path: Path,
    val module: MojoModule,
    internal val key: String,
    private val arena: Arena,
) {
    private val linker = Linker.nativeLinker()
    private val lookup: SymbolLookup = SymbolLookup.libraryLookup(path, arena)

    /** Uses held; guarded by [MojoCompiler]. */
    internal var uses = 0

    /** Whether it has been unloaded: nothing may call into it again. */
    @Volatile
    var unloaded = false
        private set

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

    internal fun unload() {
        unloaded = true
        arena.close()
    }
}

/** What compiling a module gave: a library, or diagnostics. */
sealed class MojoBuild {
    abstract val diagnostics: List<MojoDiagnostic>

    /** A build that loaded: the caller holds one use of [library] and gives it back with [MojoCompiler.release]. */
    class Ok(val library: MojoLibrary, override val diagnostics: List<MojoDiagnostic>, val seconds: Double, val cached: Boolean) : MojoBuild()
    class Failed(override val diagnostics: List<MojoDiagnostic>, val raw: String) : MojoBuild()
}

/**
 * Builds box modules with `mojo build --emit shared-lib` and loads them.
 *
 * - **Cached by content.** A build is keyed by a hash of the module, the prelude, the Mojo version
 *   and the flags, under `~/.afield/cache/mojo/`, so running a box again without changing it, or
 *   changing it back, loads the library it already has: no compiler.
 * - **Unloaded when nothing uses it.** A library is loaded into its own arena and closed (`dlclose`)
 *   when its last use is given back: the box ran newer code, its frame loop ended, a Kotlin call
 *   returned. Kept loaded, each one costs about 175 kB of the process and makes every later
 *   `dlopen` a little slower (1,000 reloads of a small kernel: 175 MB kept, 7 MB unloaded). Mojo 1.3's runtime copies a global's name and never calls
 *   its destructor, so the library that first made the host-table global can go too. `AFIELD_MOJO_UNLOAD=0`
 *   (or `-Dafield.mojo.unload=false`) keeps every library loaded instead.
 * - **One build at a time.** The compiler already uses every core; two at once only make both late.
 */
object MojoCompiler {

    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "mojo-compiler").apply { isDaemon = true } }

    /** Compiled and loaded libraries by build key. Changed, like every [MojoLibrary.uses], only under `this`. */
    private val loaded = ConcurrentHashMap<String, MojoLibrary>()

    /** Whether a library nothing uses is unloaded; see the class comment. */
    val unloads: Boolean
        get() = System.getProperty("afield.mojo.unload")?.let { it != "false" }
            ?: (System.getenv("AFIELD_MOJO_UNLOAD")?.let { it != "0" && it != "false" } ?: true)

    /** Take one use of [library], which must still be loaded. */
    @Synchronized
    fun retain(library: MojoLibrary) {
        check(!library.unloaded) { "${library.path.fileName} was already unloaded" }
        library.uses++
    }

    /** Take one use of the library [current] names at this moment, or null when it names none. */
    @Synchronized
    fun retainCurrent(current: () -> MojoLibrary?): MojoLibrary? = current()?.also { retain(it) }

    /** Give back one use of [library]; the last one unloads it. */
    @Synchronized
    fun release(library: MojoLibrary) {
        if (library.uses <= 0) return
        if (--library.uses == 0 && unloads) {
            loaded.remove(library.key, library)
            library.unload()
        }
    }

    /** How many libraries are loaded now. */
    val loadedCount: Int get() = loaded.size

    val cacheRoot: Path get() = Path.of(System.getProperty("user.home"), ".afield", "cache", "mojo")

    /** Field's own Mojo modules by file name, from the jar: the prelude, and `field_gpu.mojo` for boxes that import it. */
    val preludes: Map<String, String> by lazy {
        listOf("field.mojo", GPU_PRELUDE).associateWith { name ->
            MojoCompiler::class.java.getResource("/afield/mojo/$name")?.readText()
                ?: error("afield/mojo/$name is missing from the classpath")
        }
    }

    private const val GPU_PRELUDE = "field_gpu.mojo"

    /** The prelude every box starts from. */
    val preludeText: String get() = preludes.getValue("field.mojo")

    /** `-O` for box builds: `AFIELD_MOJO_OPT` (0–3), else 3 — Mojo's default. */
    val optimization: Int get() = System.getenv("AFIELD_MOJO_OPT")?.toIntOrNull()?.coerceIn(0, 3) ?: 3

    private fun sha(vararg parts: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        parts.forEach { md.update(it.toByteArray()); md.update(0) }
        return md.digest().joinToString("") { "%02x".format(it) }.take(24)
    }

    /** The preludes, written once per content under the cache so `-I` can find them. */
    private fun preludeDirectory(): Path {
        val dir = cacheRoot.resolve("prelude-" + sha(*preludes.values.toTypedArray()))
        for ((name, text) in preludes) {
            val file = dir.resolve(name)
            if (Files.exists(file)) continue
            Files.createDirectories(dir)
            val tmp = Files.createTempFile(dir, "field", ".tmp")
            Files.writeString(tmp, text)
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
        return dir
    }

    /** Compile and load [module] on the compiler thread. */
    fun build(module: MojoModule): Future<MojoBuild> = executor.submit<MojoBuild> { buildNow(module) }

    /** Whether [module] is already compiled and loaded, so [build] will not start the compiler. */
    fun isLoaded(module: MojoModule): Boolean = loaded.containsKey(key(module))

    private fun key(module: MojoModule): String {
        val parts = listOf(module.text, preludeText, MojoToolchain.version ?: "?", "O$optimization", System.getProperty("os.arch"))
        // Only for a box that uses it, so a change to it leaves every other box's build cached.
        return sha(*(if (module.usesGpu) parts + preludes.getValue(GPU_PRELUDE) else parts).toTypedArray())
    }

    private val libraryExtension: String
        get() = if (System.getProperty("os.name").lowercase().contains("mac")) "dylib" else "so"

    /** Compile and load [module] on this thread. */
    fun buildNow(module: MojoModule): MojoBuild {
        val mojo = MojoToolchain.resolvedPath
            ?: return MojoBuild.Failed(listOf(MojoDiagnostic("error", MojoToolchain.describe(), -1, -1, -1)), "")
        val key = key(module)
        synchronized(this) {
            loaded[key]?.let { retain(it); return MojoBuild.Ok(it, emptyList(), 0.0, cached = true) }
        }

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
            MojoToolchain.missingForGpu(output)?.let { missing ->
                return MojoBuild.Failed(listOf(MojoDiagnostic("error", missing, module.gpuImportLine, -1, -1)), output)
            }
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

    @Synchronized
    private fun load(key: String, library: Path, module: MojoModule): MojoLibrary =
        loaded.getOrPut(key) { MojoLibrary(library, module, key, if (unloads) Arena.ofShared() else Arena.global()) }.also { retain(it) }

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
