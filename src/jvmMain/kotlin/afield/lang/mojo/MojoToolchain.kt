package afield.lang.mojo

import afield.runtime.NativeArea
import afield.runtime.NativeCapability
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.isExecutable

/**
 * Where the Mojo compiler is, which version it is, and how to get it: [MojoToolchain].
 */

/**
 * The Mojo toolchain a Mojo box compiles with.
 *
 * Mojo is an **optional** dependency, like LuaJIT: a clone of Field builds and runs without it, and
 * only a Mojo box needs it. It installs as a Python package, so Field keeps it in a virtual
 * environment of its own under `~/.afield/mojo` rather than in the repo's `.venv`, which `uv sync`
 * prunes to the groups it was asked for:
 *
 * ```
 * uv venv ~/.afield/mojo/.venv && uv pip install --python ~/.afield/mojo/.venv 'mojo>=1.3,<1.4'
 * ```
 *
 * Resolution order, first hit wins:
 *
 *  1. `-Dafield.mojo=<path to the mojo executable>`
 *  2. `AFIELD_MOJO=<path>`
 *  3. `~/.afield/mojo/.venv/bin/mojo`
 *  4. `mojo` on the `PATH` (a pixi or conda environment that is active when Field starts)
 *
 * Field is written against Mojo 1.3: [version] reports what was found, and a box on another minor
 * version prints a warning above its output rather than refusing to run.
 */
object MojoToolchain : NativeCapability {
    override val name = "mojo"
    override val title = "Mojo boxes"
    override val area = NativeArea.LANGUAGES
    override val docsPage = "mojo.md"
    override val buildTask = ""

    /** The Mojo minor version the prelude and the docs are written against. */
    const val EXPECTED = "1.3"

    val INSTALL_COMMAND = "uv venv ~/.afield/mojo/.venv && uv pip install --python ~/.afield/mojo/.venv 'mojo>=1.3,<1.4'"

    /** What GPU kernels (`from field_gpu import *`) need beside Mojo: about 75 MB. */
    val GPU_INSTALL_COMMAND = "uv pip install --python ~/.afield/mojo/.venv 'mojo>=1.3,<1.4' max-core"

    /** What to install, if [buildOutput] is a build failing for want of what GPU kernels need; else null. */
    fun missingForGpu(buildOutput: String): String? = when {
        "unable to locate module 'max'" in buildOutput ->
            "GPU kernels need Modular's max-core package beside Mojo. Install it with ./gradlew prepareMojoGpu, or: $GPU_INSTALL_COMMAND"
        "missing Metal Toolchain" in buildOutput ->
            "GPU kernels need Apple's Metal Toolchain, which Xcode installs separately: xcodebuild -downloadComponent MetalToolchain"
        else -> null
    }

    override val install: Map<String, List<String>> = mapOf(
        "macos" to listOf(INSTALL_COMMAND),
        "linux" to listOf(INSTALL_COMMAND),
        "windows" to listOf("# Mojo runs on Windows only under WSL; run Field there"),
    )

    private val home: Path get() = Path.of(System.getProperty("user.home"))

    /** Every place [resolvedPath] looks, in order — quoted in the "not installed" error. */
    val searchedPaths: List<Path>
        get() = listOfNotNull(
            System.getProperty("afield.mojo")?.takeIf { it.isNotBlank() }?.let(Path::of),
            System.getenv("AFIELD_MOJO")?.takeIf { it.isNotBlank() }?.let(Path::of),
            home.resolve(".afield/mojo/.venv/bin/mojo"),
        ) + (System.getenv("PATH") ?: "").split(java.io.File.pathSeparator)
            .filter { it.isNotBlank() }.map { Path.of(it, "mojo") }

    /** Not cached: installing Mojo during a live session is picked up by the next box run. */
    val resolvedPath: Path? get() = searchedPaths.firstOrNull { it.exists() && it.isExecutable() }

    override val isAvailable: Boolean get() = resolvedPath != null
    override val location: String? get() = resolvedPath?.toString()

    @Volatile
    private var versionCache: Pair<Path, String>? = null

    /** `mojo --version`'s version number (`1.3.0`), or `null` when there is no Mojo or it will not say. */
    val version: String?
        get() {
            val path = resolvedPath ?: return null
            versionCache?.let { (p, v) -> if (p == path) return v }
            val text = runCatching {
                val process = ProcessBuilder(path.toString(), "--version").redirectErrorStream(true).start()
                val out = process.inputStream.bufferedReader().readText()
                process.waitFor(30, TimeUnit.SECONDS)
                out
            }.getOrNull() ?: return null
            val v = Regex("""Mojo\s+(\d+\.\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1) ?: return null
            versionCache = path to v
            return v
        }

    /** A line to show above a box's output when the Mojo found is not the one Field is written against. */
    fun versionWarning(): String? {
        val v = version ?: return null
        return if (v == EXPECTED || v.startsWith("$EXPECTED.")) null
        else "Field's Mojo boxes are written against Mojo $EXPECTED; this is Mojo $v, so the prelude may not compile"
    }

    /**
     * The directory of Mojo's runtime libraries (`libKGENCompilerRTShared`), beside the `bin`
     * holding [resolvedPath] once symlinks are followed. A built box library finds them through the
     * absolute rpath `mojo build` records, so this is for diagnostics.
     */
    val libDirectory: Path?
        get() {
            val real = resolvedPath?.let { runCatching { it.toRealPath() }.getOrNull() } ?: return null
            return real.parent?.parent?.resolve("lib")?.takeIf { Files.isDirectory(it) }
        }

    /** `mojo-lsp-server` beside the compiler, when it is there. */
    val lspServer: Path?
        get() {
            val bin = resolvedPath?.parent ?: return null
            return bin.resolve("mojo-lsp-server").takeIf { it.exists() && it.isExecutable() }
        }

    override fun describe(): String =
        resolvedPath?.let { "Mojo ${version ?: "(unknown version)"} at $it" }
            ?: "Mojo not found. Install it with ./field.sh --setup (Mojo 1.3 boxes), ./gradlew prepareMojo, or: $INSTALL_COMMAND  (or point -Dafield.mojo / AFIELD_MOJO at a mojo executable)"
}
