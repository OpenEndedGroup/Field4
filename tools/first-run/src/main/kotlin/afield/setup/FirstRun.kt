package afield.setup

import java.io.File
import java.util.Properties
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

internal data class InstallPlan(val commands: List<List<String>>, val notes: List<String>)

internal fun omitInstalledPacmanPackages(plan: InstallPlan, installed: Set<String>): InstallPlan {
    val commands = plan.commands.mapNotNull { command ->
        if (command.take(2) != listOf("sudo", "pacman")) return@mapNotNull command
        val separator = command.indexOf("--")
        check(separator >= 0)
        val missing = command.drop(separator + 1).filterNot { it in installed }
        if (missing.isEmpty()) null else command.take(separator + 1) + missing
    }
    return plan.copy(commands = commands, notes = if (commands.isEmpty())
        plan.notes.filterNot { it.startsWith("Use a fully updated Arch system.") } else plan.notes)
}

internal fun installedPacmanPackages(plan: InstallPlan): Set<String> {
    val packages = plan.commands.filter { it.take(2) == listOf("sudo", "pacman") }
        .flatMap { it.drop(it.indexOf("--") + 1) }.toSet()
    if (packages.isEmpty()) return emptySet()
    // --needed still upgrades installed packages whose repository version is newer. Query the
    // local database first; Field setup should not upgrade the user's desktop/driver libraries.
    val process = ProcessBuilder(listOf("pacman", "-Qq", "--") + packages)
        .redirectError(ProcessBuilder.Redirect.DISCARD).start()
    if (!process.waitFor(5, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        error("Could not check installed pacman packages; rerun setup after checking pacman.")
    }
    check(process.exitValue() in setOf(0, 1)) { "Could not query pacman's local package database." }
    return process.inputStream.bufferedReader().use { it.readLines() }.filter { it in packages }.toSet()
}

internal fun usesT64Packages(release: String): Boolean {
    val values = release.lineSequence().mapNotNull { line ->
        val parts = line.split('=', limit = 2)
        if (parts.size == 2) parts[0] to parts[1].trim('"', '\'') else null
    }.toMap()
    val major = values["VERSION_ID"]?.substringBefore('.')?.toIntOrNull() ?: return false
    return (values["ID"] == "ubuntu" && major >= 24) || (values["ID"] == "debian" && major >= 13)
}

internal fun packagePlan(manager: String?, desktop: Boolean, missing: Set<String>, extras: Set<String>, ubuntuT64: Boolean, platform: String = "other"): InstallPlan {
    val packages = linkedSetOf<String>()
    val notes = mutableListOf<String>()
    val commands = mutableListOf<List<String>>()
    if (manager != null && manager != "brew") packages += missing.filter { it in setOf("curl", "tar", "gzip") }
    val native = extras.any { it in setOf("ceres", "tetgen", "libpd", "csound", "paint", "syphon", "docs", "tracker", "patchy-web", "wivrn-macos", "wivrn-macos-kk") }
    val python = extras.any { it in setOf("python", "cv", "voice", "sentences", "ceres", "tetgen", "libpd", "csound", "docs", "tracker", "patchy-web", "wivrn-macos", "wivrn-macos-kk") }
    val buildMissing = (desktop || native) && missing.any { it in setOf("g++", "cmake", "make", "xcrun") }
    when (manager) {
        "apt-get" -> {
            if ("git-lfs" in missing) packages += "git-lfs"
            if (buildMissing) packages += listOf("build-essential", "cmake")
            if (desktop) packages += listOf(if (ubuntuT64) "libgtk-3-0t64" else "libgtk-3-0", "libnss3", if (ubuntuT64) "libasound2t64" else "libasound2", "libgbm1", "libxkbcommon0")
            if ("vulkan" in extras) packages += listOf("libvulkan1", "vulkan-tools")
            if (python) packages += listOf("python3", "python3-dev", "python3-venv", "build-essential")
            if ("csound" in extras) packages += listOf("flex", "bison", "pkg-config", "libsndfile1-dev")
            if (missing.any { it in setOf("cargo", "rustc") }) packages += "cargo"
            if ("tracker" in extras) packages += "ffmpeg"
            if ("polyvector" in extras) packages += listOf("libopencv-dev", "libboost-dev", "libeigen3-dev")
            if ("talk" in extras) packages += listOf("sox", "libsox-fmt-mp3")
            if ("talk" in extras && "node" in missing) packages += "nodejs"
            if (packages.isNotEmpty()) commands += listOf("sudo", "apt-get", "install", "--") + packages
        }
        "dnf" -> {
            if ("git-lfs" in missing) packages += "git-lfs"
            if (buildMissing) packages += listOf("gcc", "gcc-c++", "make", "cmake")
            if (desktop) packages += listOf("gtk3", "nss", "alsa-lib", "mesa-libgbm", "libxkbcommon")
            if ("vulkan" in extras) packages += listOf("vulkan-loader", "vulkan-tools")
            if (python) packages += listOf("python3", "python3-devel", "gcc", "gcc-c++", "make")
            if ("csound" in extras) packages += listOf("flex", "bison", "pkgconf-pkg-config", "libsndfile-devel")
            if (missing.any { it in setOf("cargo", "rustc") }) packages += "cargo"
            if ("tracker" in extras) packages += "ffmpeg-free"
            if ("polyvector" in extras) packages += listOf("opencv-devel", "boost-devel", "eigen3-devel")
            if ("talk" in extras) packages += "sox"
            if ("talk" in extras && "node" in missing) packages += "nodejs"
            if (packages.isNotEmpty()) commands += listOf("sudo", "dnf", "install", "--") + packages
        }
        "pacman" -> {
            if ("git-lfs" in missing) packages += "git-lfs"
            if (buildMissing) packages += listOf("base-devel", "cmake")
            if (desktop) packages += listOf("gtk3", "nss", "alsa-lib", "mesa", "libxkbcommon")
            if ("vulkan" in extras) packages += listOf("vulkan-icd-loader", "vulkan-tools")
            if (python) packages += listOf("python", "base-devel")
            if ("csound" in extras) packages += listOf("flex", "bison", "pkgconf", "libsndfile")
            if (missing.any { it in setOf("cargo", "rustc") }) packages += "rust"
            if ("tracker" in extras) packages += "ffmpeg"
            if ("polyvector" in extras) packages += listOf("opencv", "boost", "eigen")
            if ("talk" in extras) packages += "sox"
            if ("talk" in extras && "node" in missing) packages += "nodejs"
            // Do not refresh only the package index on Arch: that can create a partial upgrade.
            if (packages.isNotEmpty()) commands += listOf("sudo", "pacman", "-S", "--needed", "--") + packages
            if (packages.isNotEmpty()) notes += "Use a fully updated Arch system. If package downloads return 404, update the system normally before retrying."
        }
        "winget" -> {
            val winget = wingetPlan(missing)
            commands += winget.commands
            notes += winget.notes
            if ("vulkan" in extras) notes += "Use Field's Vulkan panel for Windows GPU driver/SDK setup."
        }
        "brew" -> {
            if ("git-lfs" in missing) packages += "git-lfs"
            if (python && "python3" in missing) packages += "python@3.12"
            if ("cmake" in missing && native) packages += "cmake"
            if (missing.any { it in setOf("cargo", "rustc") }) packages += "rust"
            if ("csound" in extras) packages += listOf("flex", "bison", "pkg-config", "libsndfile")
            if ("tracker" in extras) packages += "ffmpeg"
            if ("manifold" in extras) packages += "manifold"
            if ("lua" in extras) packages += "luajit"
            if ("talk" in extras) packages += "sox"
            if ("talk" in extras && "node" in missing) packages += "node"
            if ("polyvector" in extras) packages += listOf("opencv", "boost", "eigen")
            if (packages.isNotEmpty()) commands += listOf("brew", "install", "--") + packages
            if ("xcrun" in missing) notes += "Apple Command Line Tools: xcode-select --install (finish Apple's dialog, then rerun setup)."
            if ("vulkan" in extras) notes += "Use the welcome page's Vulkan panel for macOS SDK/driver setup; Linux Vulkan packages do not apply."
        }
        else -> {
            // A Mac without Homebrew: name the two things a fresh Mac lacks and how to get them,
            // rather than pointing at a package manager it does not have.
            val generic = if (platform == "mac") missing - setOf("xcrun", "git-lfs") else missing
            if (platform == "mac" && "xcrun" in missing) notes += "Apple Command Line Tools: xcode-select --install (finish Apple's dialog, then rerun setup)."
            if (platform == "mac" && "git-lfs" in missing) notes += "Git LFS: install Homebrew (https://brew.sh) and rerun setup to have it offered here, or use the macOS installer from https://git-lfs.com. Then run git lfs install."
            if (generic.isNotEmpty()) notes += "Install missing tools with your platform's package manager: ${generic.sorted().joinToString()}."
            if ("vulkan" in extras) notes += "Use the welcome page's Vulkan panel for your platform's driver/SDK instructions."
            if ("python" in extras) notes += "Install CPython and its development tools, then use the welcome page's Python panel to select it and install JEP."
        }
    }
    if ("python" in extras) notes += "This installs Python prerequisites, not JEP. After launch, select the interpreter in the Python panel and install JEP matching Field's bundled 4.3.1 JAR."
    if ("vulkan" in extras) notes += "Vulkan diagnostics are not a GPU driver. Install the driver for your GPU and check the Vulkan panel after launch."
    if ("talk" in extras && manager in setOf("apt-get", "dnf", "pacman")) notes += "The voice bridge needs Node 23.5 or newer; check node --version, and if your distribution's is older install a current one from https://nodejs.org or with nvm."
    if ("uv" in missing && manager != "winget") notes += "Install uv using its official instructions before running the selected Python/agent/shader tools: https://docs.astral.sh/uv/getting-started/installation/"
    if ("cl" in missing) notes += "Native Windows builds need Visual Studio C++ Build Tools; rerun setup from its Developer PowerShell so cl.exe is on PATH."
    if (manager == "brew" && "csound" in extras) notes += "Homebrew flex/bison may be keg-only; expose their bin directories on PATH before building Csound."
    return InstallPlan(commands, notes)
}

internal fun findExecutable(name: String, environment: Map<String, String> = System.getenv()): File? {
    val windows = System.getProperty("os.name").startsWith("Windows")
    val suffixes = if (windows) listOf(".exe", ".cmd", ".bat", "") else listOf("")
    return environment.entries.firstOrNull { it.key.equals("PATH", ignoreCase = true) }?.value.orEmpty()
        .split(File.pathSeparator).filter { it.isNotBlank() }.flatMap { dir -> suffixes.map { File(dir, name + it) } }
        .firstOrNull { it.isFile && (windows || it.canExecute()) }
}

/**
 * Recovery advice printed after a package-manager command fails. Homebrew's commonest first-run
 * failure is its own state, not Field's request: an earlier interrupted install leaves a keg
 * poured and linked but unrecorded, so the next install re-pours it and stops at
 * "Cannot link <formula> / Another version is already linked" even when both versions match.
 * Unlinking that formula lets the rerun link it cleanly.
 */
internal fun installFailureAdvice(manager: String?): List<String> = when (manager) {
    "brew" -> listOf(
        "If Homebrew said \"Cannot link <formula>\" and \"Another version is already linked\", an earlier install was interrupted. Run brew unlink <formula> (e.g. brew unlink ca-certificates), then rerun --setup.",
        "For other Homebrew errors, brew doctor names what it found broken.",
    )
    else -> emptyList()
}

internal fun toolAvailable(name: String): Boolean {
    // Windows' App Execution Alias can exist without an installed Python interpreter.
    if (name == "python" && System.getProperty("os.name").startsWith("Windows")) return commandWorks("python", "--version")
    // /usr/bin/xcrun ships with macOS itself, so finding it on PATH proves nothing. Ask it for
    // clang++ the way field.sh's check_install does: that fails until Command Line Tools exist.
    if (name == "xcrun") return commandWorks("xcrun", "--find", "clang++")
    if (findExecutable(name) != null) return true
    if (name != "git-lfs") return false
    // Git for Windows can resolve bundled LFS through its exec-path even when only Git/cmd is
    // on the user's PATH. Use the same subcommand the launcher checks instead of rejecting it.
    val git = findExecutable("git") ?: return false
    return runCatching {
        val proc = ProcessBuilder(git.absolutePath, "lfs", "version").redirectErrorStream(true).start()
        if (!proc.waitFor(5, TimeUnit.SECONDS)) {
            proc.destroyForcibly()
            false
        } else proc.exitValue() == 0
    }.getOrDefault(false)
}

/** How a missing tool is named to the person reading setup's status lines. */
internal fun toolLabel(name: String): String = if (name == "xcrun") "Apple Command Line Tools" else name

internal fun commandDisplay(command: List<String>): String = command.joinToString(" ") { arg ->
    if (arg.any { it.isWhitespace() || it in "'\"$;&" }) "'" + arg.replace("'", "'\\''") + "'" else arg
}

private fun readAnswer(prompt: String): String? {
    print(terminalUi.prompt(prompt))
    System.out.flush()
    return readlnOrNull()?.trim()
}

private fun runCommand(command: List<String>, root: File): Boolean {
    terminalUi.paragraph("Running")
    terminalUi.command(command)
    return runCatching { commandSucceeded(command, ProcessBuilder(command).directory(root).inheritIO().start().waitFor()) }
        .onFailure { println(terminalUi.error("Could not run it: ${it.message}")) }.getOrDefault(false)
}

private fun hasLfsPointers(root: File): Boolean = File(root, "libs").listFiles()?.any { file ->
    file.isFile && file.length() < 1024 && file.readText().startsWith("version https://git-lfs.github.com")
} == true

fun main(args: Array<String>) {
    val root = args.indexOf("--root").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }?.let(::File) ?: File(".")
    val config = args.indexOf("--config").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }?.let(::File)
        ?: File(System.getProperty("user.home"), ".field4/first-run.properties")
    val interactive = "--interactive" in args && System.console() != null
    val os = System.getProperty("os.name")
    val arch = System.getProperty("os.arch")
    val ui = terminalUi
    ui.welcome()
    ui.status("Your machine", "$os / $arch")
    ui.status("Free space", "%.1f GB".format(root.usableSpace / 1e9), root.usableSpace < 10_000_000_000L)
    println()
    ui.paragraph("Field brings its own Java and Node. Kotlin and the editor work without Python, AI keys or GPU tools.")
    ui.paragraph("First build: allow 20–25 minutes, 10 GB free space and preferably 16 GB RAM. Later launches reuse caches.", dim = true)
    if ((os.startsWith("Mac") && arch !in setOf("aarch64", "arm64")) || (os.startsWith("Windows") && arch !in setOf("amd64", "x86_64"))) {
        println(ui.error("This platform is not supported by Field's pinned GraalVM toolchain."))
        ui.paragraph("See public/docs/installation.md.")
        exitProcess(1)
    }
    val manager = when {
        os.startsWith("Mac") -> "brew".takeIf { toolAvailable(it) }
        os.startsWith("Linux") -> listOf("apt-get", "dnf", "pacman").firstOrNull { toolAvailable(it) }
        os.startsWith("Windows") -> "winget".takeIf { commandWorks(it, "--version") }
        else -> null
    }
    val basic = mutableSetOf("git-lfs")
    if (!os.startsWith("Windows")) basic += listOf("curl", "tar", "gzip")
    if (os.startsWith("Linux")) basic += listOf("g++", "cmake", "make")
    if (os.startsWith("Mac")) basic += "xcrun"
    val platform = platformId(os)
    val coreTools = if ("--server-only" in args) basic.filter { it in setOf("git-lfs", "curl", "tar", "gzip") } else basic.toList()
    val coreMissing = coreTools.filter { !toolAvailable(it) }
    ui.status("Launch tools", if (coreMissing.isEmpty()) "found" else "missing " + coreMissing.sorted().joinToString(transform = ::toolLabel), coreMissing.isNotEmpty())
    val lfsPointers = hasLfsPointers(root)
    ui.status("Compiler content", if (lfsPointers) "Git LFS download needed" else "present", lfsPointers)
    if (root.usableSpace < 10_000_000_000L) ui.paragraph("Make room before the initial build or optional downloads.")
    if (platform == "windows" && manager == null) ui.paragraph("Winget is unavailable. Install or update Microsoft's App Installer, or install prerequisites manually.", dim = true)
    if (!interactive) {
        printExtras(root, platform)
        ui.paragraph("Read-only report: no interactive terminal, no packages installed, no preferences changed.")
        ui.paragraph("Run ./field.sh --setup (Windows: field.bat --setup) in a terminal to choose.")
        return
    }
    val previous = Properties().also { if (config.isFile) config.inputStream().use(it::load) }
    val defaultMode = if ("--server-only" in args || previous.getProperty("launchMode") == "server-only") "2" else "1"
    ui.section(1, "How would you like to start?")
    ui.choice(1, "Desktop app [recommended]", "Field in its own window.")
    ui.choice(2, "Browser / server", "Use your browser; skip Electron and desktop bridge compilers.")
    val mode = readAnswer("Choose 1 or 2 [$defaultMode]: ")?.ifEmpty { defaultMode } ?: return
    if (mode !in setOf("1", "2")) { println(ui.error("Choose 1 or 2. No changes made.")); exitProcess(1) }
    ui.section(2, "Make it yours")
    val options = featureOptions(platform, winget = manager == "winget", homebrew = manager == "brew")
    val remembered = previous.getProperty("extras", "").split(',').filter(String::isNotEmpty).toSet()
    val extras = selectFeatures(options, remembered) ?: return
    val applicable = extrasCatalog.filter { it.id in extras && platform in it.platforms }.map { it.id }.toSet()
    val required = basic.filter { mode == "1" || it in setOf("git-lfs", "curl", "tar", "gzip") }
    val selectedTools = required.toSet() + extraTools(extras, platform) +
        if (platform == "windows" && "paint" in extras) setOf("rustup") else emptySet()
    val selectedMissing = selectedTools.filter { !toolAvailable(it) }.toSet() +
        options.filter { it.extra.id in extras }.flatMap { it.missing }
    val release = File("/etc/os-release").takeIf { it.isFile }?.readText().orEmpty()
    val proposed = packagePlan(manager, mode == "1", selectedMissing, applicable, usesT64Packages(release), platform)
    val plan = if (manager == "pacman") omitInstalledPacmanPackages(proposed, installedPacmanPackages(proposed)) else proposed
    val prepare = preparationCommands(extras, platform)
    ui.section(3, "Your setup plan")
    ui.status("Launch mode", if (mode == "1") "Desktop app" else "Browser / server")
    ui.status("Optional features", if (extras.isEmpty()) "none needed to get started" else extras.joinToString(", "))
    ui.status("Prerequisite tools", if (selectedMissing.isEmpty()) "found" else "missing " + selectedMissing.sorted().joinToString(transform = ::toolLabel), selectedMissing.isNotEmpty())
    if (extras.isNotEmpty()) printExtras(root, platform, extras)
    println()
    ui.paragraph("System packages", dim = true)
    plan.commands.forEach(ui::command)
    plan.notes.forEach { ui.paragraph(it, dim = true) }
    if (plan.commands.isEmpty()) ui.paragraph("Nothing to install through a package manager.")
    if (prepare.isNotEmpty()) {
        println()
        ui.paragraph("Optional builds / downloads", dim = true)
        prepare.forEach(ui::command)
    }
    println()
    ui.paragraph("Only the commands you approve will run. No API keys requested; no services started or LAN access enabled.", dim = true)
    var installed = false
    if (plan.commands.isNotEmpty()) {
        ui.paragraph("Your package manager may ask for administrator credentials.", dim = true)
        val install = readAnswer("INSTALL to run system packages / Enter for later: ") ?: return
        if (install == "INSTALL") {
            if (plan.commands.any { !runCommand(it, root) }) {
                println(ui.error("Installation failed. Fix the reported error and rerun --setup."))
                installFailureAdvice(manager).forEach { ui.paragraph(it, dim = true) }
                exitProcess(1)
            }
            installed = true
        }
    }
    // Only obtain LFS content with the human's explicit consent, and never interpret a shell string.
    val pointer = hasLfsPointers(root)
    if (pointer && toolAvailable("git-lfs")) {
        ui.paragraph("The compiler content still needs its Git LFS download.")
        ui.command(listOf("git", "lfs", "install", "--local"))
        ui.command(listOf("git", "lfs", "pull"))
        if (readAnswer("PULL to fetch compiler content / Enter for later: ") == "PULL") {
            if (!runCommand(listOf("git", "lfs", "install", "--local"), root) || !runCommand(listOf("git", "lfs", "pull"), root)) exitProcess(1)
        }
    }
    val ready = required.all { toolAvailable(it) } && !hasLfsPointers(root)
    var built = false
    val deferPreparation = shouldDeferPreparation(manager, installed)
    if (prepare.isNotEmpty() && !deferPreparation) {
        if (readAnswer("BUILD to prepare the displayed extras / Enter for later: ") == "BUILD") {
            // Only tools for executable preparations gate BUILD; guidance-only selections do not.
            val buildExtras = extrasCatalog.filter { it.id in applicable && (it.task != null || it.preparation.isNotEmpty()) }.map { it.id }.toSet()
            val buildMissing = extraTools(buildExtras, platform).filter { !toolAvailable(it) }
            if (!ready || buildMissing.isNotEmpty()) {
                println(ui.error("Cannot prepare yet. Resolve core prerequisites/LFS and missing build tools: ${buildMissing.joinToString()}. Rerun --setup."))
                exitProcess(1)
            }
            if ("paint" in buildExtras) {
                val errors = paintToolchainErrors()
                if (errors.isNotEmpty()) {
                    errors.forEach { println(ui.error(it)) }
                    exitProcess(1)
                }
            }
            if (prepare.any { !runCommand(it, root) }) {
                println(ui.error("Optional preparation failed. Fix the first reported error and rerun --setup."))
                exitProcess(1)
            }
            built = true
            ui.success("Preparation complete")
            ui.paragraph("Use each feature's guide/runtime probe to verify it before use.")
            printExtras(root, platform, buildExtras)
        }
    }
    val settings = Properties().apply {
        setProperty("completed", ready.toString())
        setProperty("launchMode", if (mode == "1") "desktop" else "server-only")
        setProperty("extras", extras.sorted().joinToString(","))
        setProperty("preparedExtras", if (built) extrasCatalog.filter { it.id in applicable && (it.task != null || it.preparation.isNotEmpty()) }.joinToString(",") { it.id } else "")
    }
    config.parentFile.mkdirs()
    config.outputStream().use { settings.store(it, "Field first-run choices; no credentials") }
    ui.section(4, if (ready) "You're set" else "A little more to do")
    if (ready) ui.success("Ready for Field's first build") else println(ui.warning("Required tools or Git LFS content are still missing."))
    ui.paragraph("Saved choices: ${config.absolutePath}", dim = true)
    if (deferPreparation) ui.paragraph("Windows tools installed or already present. Open a fresh terminal and rerun .\\field.bat --setup so PATH changes are visible; optional builds have been left for later.")
    if (extras.isNotEmpty()) ui.paragraph("Selected extras are saved requests. Preparation and runtime availability are separate checks.", dim = true)
    println()
    ui.paragraph("Launch: ${if (os.startsWith("Windows")) ".\\field.bat" else "./field.sh"}${if (mode == "2") " --server-only" else ""}")
    ui.paragraph("Revisit any time: ${if (os.startsWith("Windows")) ".\\field.bat" else "./field.sh"} --setup", dim = true)
    if (!ready) exitProcess(1)
}
