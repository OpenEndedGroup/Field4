@file:OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalDistributionDsl::class)

import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJsCompile
import org.jetbrains.kotlin.gradle.targets.js.dsl.ExperimentalDistributionDsl
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpack
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.PathSensitivity
import org.gradle.jvm.tasks.Jar
import java.io.InputStream
import java.io.PrintStream
import java.io.ByteArrayOutputStream
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.net.HttpURLConnection
import java.net.URI
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicBoolean
import java.util.Properties
import javax.imageio.ImageIO
import javax.net.ssl.*

val lwjglVersion = "3.4.3"

val osName = System.getProperty("os.name")!!
val osArch = System.getProperty("os.arch")!!
println("$osName, $osArch")
val normalizedOsArch = osArch.lowercase()
val lwjglNatives = when {
    arrayOf("Mac OS X", "Darwin").any { osName.startsWith(it) } ->
        if (normalizedOsArch == "aarch64" || normalizedOsArch == "arm64") "natives-macos-arm64" else "natives-macos"

    arrayOf("Windows").any { osName.startsWith(it) } ->
        "natives-windows"

    arrayOf("Linux").any { osName.startsWith(it) } ->
        when (normalizedOsArch) {
            "aarch64", "arm64" -> "natives-linux-arm64"
            "x86_64", "amd64" -> "natives-linux"
            else -> throw Error("Unsupported Linux architecture for LWJGL natives: $osArch")
        }

    else ->
        throw Error("Unrecognized or unsupported platform. Please set \"lwjglNatives\" manually")
}
val extraLwjglNativeClassifiers =
    if (lwjglNatives == "natives-macos-arm64") listOf("natives-macos") else emptyList()


val kotlinVersion = "2.5.0-Beta1"
// Name-based destructuring needs no flag at language 2.5: the full form and `[a, b]` are on by default,
// and the short form (which would make a plain `(a, b)` bind by name) stays off.
val kotlinExperimentalCompilerArgs = listOf(
    "-Xcollection-literals",
)
val serializationVersion = "1.6.0"
val ktorVersion = "3.5.2"
val logbackVersion = "1.2.11"
val imguiVersion = "1.90.0"
val smileVersion = "5.0.1"
val luceneVersion = "10.3.2"
val onnxRuntimeVersion = "1.27.0"
val djlTokenizersVersion = "0.36.0"
val javaToolchainVersion = 25
// The org.graalvm.polyglot:* version, which is also the graalvm-ce-builds release tag
// (`graal-<this>`). Since the 25 "Innovation" releases the JDK inside carries its own version,
// pinned separately as the archive's build name: field.sh and field.ps1 read both lines.
val graalvmVersion = "25.4.4.1.1"
val graalvmJdkBuild = "25i4-25.0.4.1.1"

// JVM args that unlock CPU vectorization on our GraalVM toolchain.
//
// GraalVM defaults to the Graal (JVMCI) compiler as the *host* JIT. Under that compiler Lucene refuses
// its Panama SIMD path (it hard-gates on -XX:+UseJVMCICompiler), and Graal doesn't auto-vectorize plain
// scalar numeric loops the way C2 does. Forcing C2 as the host JIT — while keeping JVMCI *enabled* —
// unlocks Lucene's internal SIMD and C2 scalar-loop autovectorization, and silences the recurring
// "Java runtime is using JVMCI Compiler; Java vector incubator API can't be enabled." warning.
//
// Truffle/GraalWasm are unaffected: they keep JIT-compiling guest JS/WASM through JVMCI (verified: guest
// code still runs on the optimizing "GraalVM CE" Truffle runtime, not the interpreter fallback).
// (--add-modules jdk.internal.vm.ci is intentionally dropped: JVMCI is built in on GraalVM and unused by
// our own code; -XX:+EnableJVMCI keeps it available for Truffle.)
val vectorizationJvmArgs = listOf(
    "--add-modules", "jdk.incubator.vector",
    "-XX:+EnableJVMCI",
    "-XX:-UseJVMCICompiler",
    // Field loads LWJGL/JavaCV native libraries and LWJGL still probes sun.misc.Unsafe on JDK 25.
    // Declare those two deliberate compatibility boundaries so every app/test launch is quiet;
    // otherwise a green `check` prints warnings that look like project failures.
    "--enable-native-access=ALL-UNNAMED",
    "--sun-misc-unsafe-memory-access=allow",
)

// Bytedeco FFmpeg for video support
val ffmpegVersion = "6.1.1-1.5.10"
val opencvVersion = "4.9.0-1.5.10"
val openblasVersion = "0.3.26-1.5.10"
// Deliberately off the 1.5.10 generation the rest of these share: bytedeco's arpack-ng has no
// macosx-arm64 build until 1.5.12. At 3.9.1-1.5.10 it ships linux-arm64, linux-ppc64le,
// linux-x86_64, macosx-x86_64 and windows-x86_64 and nothing else, so resolving
// arpack-ng:3.9.1-1.5.10:macosx-arm64 404s and, because prepareSmileNative resolves at
// CONFIGURATION time, no Gradle task on an Apple Silicon machine can be configured at all --
// every guard and every test, not just the Smile ones. openblas does have macosx-arm64 at
// 1.5.10, which is what makes pairing them at one generation look right; it builds on Intel Mac
// and on Linux. Safe to advance alone because prepareSmileNative only unzips the native dylib
// out of this artifact for Smile to find by name -- there is no javacpp binding, so nothing here
// is coupled to the 1.5.10 ABI.
//
// This makes the build configure and the arm64 dylib extract; it does NOT make Smile's own ARPACK
// path work here. `otool -L` on the extracted libarpack.dylib wants four @rpath libraries:
// libarpack.2 and libopenblas.0, both of which prepareSmileNative copies, plus libgfortran.5 and
// libquadmath.0, which neither bytedeco artifact ships on macosx-arm64 — so dlopen fails with
// "Cannot open library: libarpack.dylib". Homebrew gcc carries both at
// /opt/homebrew/opt/gcc/lib/gcc/current, but reaching for them would contradict the vendoring
// intent stated above. Of the three options once left open here the third was taken: smileMds
// probes the binding once and falls back to LAPACK's dsyevd (smile_mds.kt), so SmileMdsTest and
// its two siblings now run on this platform. Vendoring a Fortran runtime remains unexplored.
val arpackVersion = "3.9.1-1.5.12"
val javacppVersion = "1.5.10"
val javacvVersion = "1.5.10"
val bytedecoPlatformClassifier = when {
    osName.startsWith("Linux") && normalizedOsArch in setOf("aarch64", "arm64") -> "linux-arm64"
    osName.startsWith("Linux") -> "linux-x86_64"
    osName.startsWith("Mac") || osName.startsWith("Darwin") ->
        if (normalizedOsArch in setOf("aarch64", "arm64")) "macosx-arm64" else "macosx-x86_64"
    osName.startsWith("Win") -> "windows-x86_64"
    else -> error("Unsupported Bytedeco platform: $osName-$osArch")
}
//val kotlinWrappersVersion = "1.0.0-pre.621"
val electronDir = layout.projectDirectory.dir("electron")
fun abletonLinkNativeLibraryName(): String {
    val os = System.getProperty("os.name").lowercase()
    return when {
        os.contains("windows") -> "abl_link_jvm.dll"
        os.contains("mac") || os.contains("darwin") -> "libabl_link_jvm.dylib"
        else -> "libabl_link_jvm.so"
    }
}

val abletonLinkNative = layout.projectDirectory.file("libs/${abletonLinkNativeLibraryName()}")

// The Ceres wrapper the JVM loads. Nothing is committed — the solver is an optional extra, so a fresh
// clone builds it once with `buildCeresRedistributable` (self-contained, shippable) or
// `buildCeresNative` (links the Homebrew Ceres, seconds instead of minutes, for iterating on the
// wrapper). -PceresLibrary=<path> points every run/test/smoke task at a specific one, which is how two
// wrappers get A/B'd against each other.
// dylib/so/dll, chosen the same way tools/build_ceres_native.py and CeresNativeLibrary choose it.
fun ceresNativeLibraryName(): String {
    val os = System.getProperty("os.name").lowercase()
    return when {
        os.contains("windows") -> "ken_ceres_jvm.dll"
        os.contains("mac") || os.contains("darwin") -> "libken_ceres_jvm.dylib"
        else -> "libken_ceres_jvm.so"
    }
}

val ceresNativeBuilt = layout.buildDirectory.file("ken-ceres/${ceresNativeLibraryName()}")
val ceresRedistributable = layout.buildDirectory.file("ken-ceres-redistributable/${ceresNativeLibraryName()}")
val ceresNative: RegularFile = providers.gradleProperty("ceresLibrary")
    .map { layout.projectDirectory.file(it) }
    .getOrElse(ceresRedistributable.get())
// Steam Audio's libphonon, which the FFM bindings in afield.audio.spatial.steamaudio load. Valve ships
// prebuilt binaries only, and they are large — 113 MB across the three platforms, out of a 173 MB
// release zip — so nothing is committed here either. A fresh clone unpacks this host's copy once with
// `fetchSteamAudioNatives`, pinned by SHA-256 in native/steamaudio/checksums.txt.
// -PsteamaudioLibrary=<path> points every run/test/demo task at one specific library instead, which
// is how a locally built libphonon gets used — Linux arm64 being the case that needs it, since Valve
// ships no aarch64 build.
//
// Names and directory layout match SteamAudioNatives.Platform, which is what resolves them at runtime.
fun steamAudioPlatformDirectory(): String {
    val os = System.getProperty("os.name").lowercase()
    return when {
        os.contains("windows") -> "windows-x64"
        os.contains("mac") || os.contains("darwin") -> "macos"
        else -> "linux-x64"
    }
}

fun steamAudioLibraryName(): String = when (steamAudioPlatformDirectory()) {
    "windows-x64" -> "phonon.dll"
    "macos" -> "libphonon.dylib"
    else -> "libphonon.so"
}

val steamAudioChecksums = layout.projectDirectory.file("native/steamaudio/checksums.txt")
val steamAudioNativeTree: Directory = layout.buildDirectory.dir("steamaudio").get()
val steamAudioLibraryOverride: Provider<String> = providers.gradleProperty("steamaudioLibrary")
val steamAudioNative: RegularFile = steamAudioLibraryOverride
    .map { layout.projectDirectory.file(it) }
    .getOrElse(steamAudioNativeTree.file("${steamAudioPlatformDirectory()}/${steamAudioLibraryName()}"))

/**
 * How a launched JVM is told where libphonon is.
 *
 * Without an override this hands over the whole unpacked tree rather than the one file, because
 * `SteamAudioNatives` preloads `GPUUtilities.dll` and `TrueAudioNext.dll` from the platform
 * directory before `phonon.dll` — load order matters on Windows, and the single-file property
 * deliberately skips it.
 */
fun steamAudioJvmArg(): String = if (steamAudioLibraryOverride.isPresent) {
    "-Dsteamaudio.library.file=${steamAudioNative.asFile.absolutePath}"
} else {
    "-Dsteamaudio.library.path=${steamAudioNativeTree.asFile.absolutePath}"
}

// src/jvmMain/java holds the jextract-generated Steam Audio bindings and nothing else: 77 files of
// FFM accessors, regenerated rather than edited. Kotlin 2.4 compiles that directory as part of the
// jvm target, but `compileJvmMainJava` otherwise inherits the toolchain's 25 while `compileKotlinJvm`
// targets 24, and Gradle rejects the pair outright ("Inconsistent JVM-target compatibility"). FFM has
// been final since 22, so matching Kotlin at 24 costs the bindings nothing.
tasks.matching { it.name == "compileJvmMainJava" }.configureEach {
    this as JavaCompile
    options.release.set(24)
}

val printRunJvmClasspath = providers.gradleProperty("printRunJvmClasspath")
    .map(String::toBoolean)
    .orElse(true)
val linalgArenaChecks = providers.gradleProperty("linalgArenaChecks")
    .map { value ->
        value.toBooleanStrictOrNull()
            ?: error("-PlinalgArenaChecks must be true or false, got '$value'")
    }
    .orElse(true)
val linalgBuildProfileDirectory = layout.buildDirectory.dir("generated/linalg-profile/kotlin")
val generateLinalgBuildProfile = tasks.register("generateLinalgBuildProfile") {
    group = "code generation"
    description = "Generates compile-time linear-algebra arena safety flags."
    inputs.property("arenaChecks", linalgArenaChecks)
    outputs.dir(linalgBuildProfileDirectory)
    doLast {
        val output = linalgBuildProfileDirectory.get().file(
            "afield/math/linalg/arena/ArenaBuildProfile.kt"
        ).asFile
        output.parentFile.mkdirs()
        output.writeText(
            """
            // Generated by generateLinalgBuildProfile. Do not edit.
            package afield.math.linalg.arena

            internal const val ARENA_CHECKS_COMPILED: Boolean = ${linalgArenaChecks.get()}
            """.trimIndent() + "\n"
        )
    }
}
val fieldAotCacheFile = layout.buildDirectory.file("aot/field.aot")
val fieldAotCacheStampFile = layout.buildDirectory.file("aot/field.aot.stamp")
val fieldAotTrainingPort = providers.gradleProperty("fieldAotPort")
    .orElse(providers.environmentVariable("AFIELD_AOT_PORT"))
    .orElse("9478")
val fieldAotTrainingHttpPort = providers.gradleProperty("fieldAotHttpPort")
    .orElse(providers.environmentVariable("AFIELD_AOT_HTTP_PORT"))
val fieldAotTrainingTimeoutSeconds = providers.gradleProperty("fieldAotTrainingTimeoutSeconds")
    .orElse(providers.environmentVariable("AFIELD_AOT_TRAINING_TIMEOUT_SECONDS"))
    .map { it.toLongOrNull() ?: 90L }
    .orElse(90L)
val kotlinRuntimeModulesShadowedByLocalJars = listOf(
    "kotlin-compiler-embeddable",
    "kotlin-daemon-embeddable",
    "kotlin-scripting-compiler-embeddable",
    "kotlin-scripting-compiler-impl-embeddable",
    "kotlin-scripting-jvm",
    "kotlin-scripting-common",
    "kotlin-script-runtime",
)

fun firstNonBlank(vararg values: String?): String? =
    values.firstOrNull { !it.isNullOrBlank() }?.trim()

fun booleanSetting(value: String?): Boolean? = when (value?.trim()?.lowercase()) {
    "1", "true", "yes", "on", "enabled" -> true
    "0", "false", "no", "off", "disabled" -> false
    else -> null
}

fun fieldAotCacheSetting(): String? = firstNonBlank(
    providers.gradleProperty("fieldAotCache").orNull,
    System.getProperty("afield.aot.cache"),
    System.getenv("AFIELD_AOT_CACHE")
)

fun requestedFieldAotCacheFile(defaultWhenDisabled: Boolean = false): File? {
    val defaultCache = fieldAotCacheFile.get().asFile
    val configured = fieldAotCacheSetting()

    return when (booleanSetting(configured)) {
        true -> defaultCache
        false -> defaultCache.takeIf { defaultWhenDisabled }
        null -> configured?.let(::File) ?: defaultCache
    }
}

fun fieldAotAutoGenerateEnabled(): Boolean {
    val configured = firstNonBlank(
        providers.gradleProperty("fieldAotAutoGenerate").orNull,
        System.getProperty("afield.aot.autoGenerate"),
        System.getenv("AFIELD_AOT_AUTO_GENERATE")
    )
    booleanSetting(configured)?.let { return it }
    if (booleanSetting(fieldAotCacheSetting()) == false) return false

    val requested = requestedFieldAotCacheFile() ?: return false
    val cacheSetting = fieldAotCacheSetting()
    return requested.exists() || cacheSetting != null
}

fun fieldAotCacheIsCurrent(
    classpath: FileCollection,
    javaLauncher: org.gradle.jvm.toolchain.JavaLauncher,
    cacheFile: File,
    streamableObjectArgs: List<String>,
): Boolean {
    val stampFile = fieldAotCacheStampFile.get().asFile
    return cacheFile.exists() &&
        stampFile.exists() &&
        stampFile.readText() == fieldAotBuildFingerprint(
            classpath,
            javaLauncher,
            cacheFile,
            streamableObjectArgs,
        )
}

data class FieldAotRuntimeLaunch(
    val cacheJvmArgs: List<String>,
    val statusJvmArgs: List<String>,
)

fun fieldAotStatusJvmArgs(
    state: String,
    summary: String,
    cacheFile: File?,
    autoGenerate: Boolean,
    attempted: Boolean,
    detail: String,
): List<String> = listOf(
    "-Dafield.aot.state=$state",
    "-Dafield.aot.summary=$summary",
    "-Dafield.aot.cache.path=${cacheFile?.absolutePath.orEmpty()}",
    "-Dafield.aot.autoGenerate=$autoGenerate",
    "-Dafield.aot.attempted=$attempted",
    "-Dafield.aot.detail=$detail",
)

fun fieldAotRuntimeLaunch(
    classpath: FileCollection,
    javaLauncher: org.gradle.jvm.toolchain.JavaLauncher,
    logger: org.gradle.api.logging.Logger,
): FieldAotRuntimeLaunch {
    val autoGenerate = fieldAotAutoGenerateEnabled()
    val candidate = requestedFieldAotCacheFile() ?: return FieldAotRuntimeLaunch(
        cacheJvmArgs = emptyList(),
        statusJvmArgs = fieldAotStatusJvmArgs(
            state = "disabled",
            summary = "not attempted",
            cacheFile = null,
            autoGenerate = autoGenerate,
            attempted = false,
            detail = "AOT cache is disabled by fieldAotCache/AFIELD_AOT_CACHE."
        )
    )
    val cacheSetting = fieldAotCacheSetting()

    if (!candidate.exists()) {
        if (cacheSetting != null) {
            logger.lifecycle("Field AOT cache ${candidate.absolutePath} does not exist; launching without AOT.")
        }
        val notAttempted = cacheSetting == null && !autoGenerate
        return FieldAotRuntimeLaunch(
            cacheJvmArgs = emptyList(),
            statusJvmArgs = fieldAotStatusJvmArgs(
                state = if (notAttempted) "not-attempted" else "missing",
                summary = if (notAttempted) "not attempted" else "missing",
                cacheFile = candidate,
                autoGenerate = autoGenerate,
                attempted = !notAttempted,
                detail = if (notAttempted) {
                    "No AOT cache was requested. Start with ./gradlew runDesktop -PfieldAotCache=true to generate and use it."
                } else {
                    "Configured AOT cache file does not exist; launching without AOT."
                }
            )
        )
    }

    val streamableObjectArgs = aotStreamableObjectJvmArgs(javaLauncher.metadata.languageVersion.asInt(), logger)
    if (!fieldAotCacheIsCurrent(classpath, javaLauncher, candidate, streamableObjectArgs)) {
        logger.lifecycle(
            "Field AOT cache ${candidate.absolutePath} is stale for the current Field jar/classpath; " +
                "launching without AOT. Run ./gradlew generateFieldAotCache to rebuild it."
        )
        return FieldAotRuntimeLaunch(
            cacheJvmArgs = emptyList(),
            statusJvmArgs = fieldAotStatusJvmArgs(
                state = "stale",
                summary = "stale",
                cacheFile = candidate,
                autoGenerate = autoGenerate,
                attempted = true,
                detail = "AOT cache fingerprint does not match the current Field jar/classpath; launching without AOT."
            )
        )
    }

    return FieldAotRuntimeLaunch(
        cacheJvmArgs = listOf("-XX:AOTCache=${candidate.absolutePath}"),
        statusJvmArgs = fieldAotStatusJvmArgs(
            state = "working",
            summary = "working",
            cacheFile = candidate,
            autoGenerate = autoGenerate,
            attempted = true,
            detail = "AOT cache fingerprint matches the current Field jar/classpath."
        )
    )
}

fun MutableList<String>.addOrReplaceFieldAotCacheArgs(args: List<String>) {
    removeAll { it.startsWith("-XX:AOTCache=") }
    addAll(args)
}

fun fieldAotRuntimeClasspathFiles(classpath: FileCollection): List<File> {
    val jvmJarFile = tasks.named<Jar>("jvmJar").get().archiveFile.get().asFile
    val files = mutableListOf(jvmJarFile)
    classpath.asPath
        .split(File.pathSeparator)
        .filter { it.isNotBlank() }
        .map(::File)
        .filter { it.isFile && it.absoluteFile != jvmJarFile.absoluteFile }
        .forEach { file ->
            if (files.none { it.absoluteFile == file.absoluteFile }) files += file
        }
    return files
}

fun fieldAotRuntimeClasspath(classpath: FileCollection): String =
    fieldAotRuntimeClasspathFiles(classpath).joinToString(File.pathSeparator) { it.absolutePath }

fun fieldAotClasspathFingerprint(classpath: FileCollection): String =
    fieldAotRuntimeClasspathFiles(classpath).joinToString("\n") { file ->
        "${file.absolutePath}:${file.length()}:${file.lastModified()}"
    }

fun fieldAotBuildFingerprint(
    classpath: FileCollection,
    javaLauncher: org.gradle.jvm.toolchain.JavaLauncher,
    cacheFile: File,
    streamableObjectArgs: List<String>,
): String = listOf(
    "cache=${cacheFile.absolutePath}",
    "java=${javaLauncher.metadata.languageVersion}:${javaLauncher.executablePath.asFile.absolutePath}",
    "jvmArgs=${requiredRunJvmArgs().joinToString("\u0000")}",
    "streamableObjectArgs=${streamableObjectArgs.joinToString("\u0000")}",
    "classpath=${fieldAotClasspathFingerprint(classpath)}",
).joinToString("\n")

// --- the personal layer -------------------------------------------------------------------
// src/personal is gitignored, local-only code. It compiles to its own jar (see the `personal`
// compilation on the jvm target and the `personalJar` task) and is deliberately kept OFF the
// launch -cp: the app loads it through afield.app.settings.PersonalLayer, a URLClassLoader parented to the
// app loader, so the whole layer can eventually be dropped and rebuilt without restarting.
// The path is announced to the app via a system property rather than the classpath.
// Optional project-owned extensions share the existing isolated personal compilation.
// Never add these roots to core: the dependency direction remains extension -> Field.
// Welcome writes an immutable package profile for the next launch. Gradle reads data, never kit build scripts.
val kitDirectory = file(providers.gradleProperty("fieldKitsDir").orNull
    ?: System.getenv("AFIELD_KITS_DIR") ?: "${System.getProperty("user.home")}/.afield/kits")
val kitProfile = Properties().apply {
    val profile = File(kitDirectory, "runtime.properties")
    if (profile.isFile) profile.inputStream().use { load(it) }
}
val kitCount = kitProfile.getProperty("count", "0").toInt()
fun kitValues(name: String): List<String> = (0 until kitCount).flatMap { k ->
    val prefix = "kit.$k.$name"
    (0 until kitProfile.getProperty("$prefix.count", "0").toInt()).map { kitProfile.getProperty("$prefix.$it") }
}
val kitCoordinates = kitValues("dependencies").distinct()
val kitJars = files(kitValues("jars"))
val kitDependencies = configurations.create("kitRuntime") {
    isCanBeConsumed = false
    isCanBeResolved = true
    resolutionStrategy.failOnVersionConflict()
    resolutionStrategy.failOnDynamicVersions()
    resolutionStrategy.failOnChangingVersions()
}
kitCoordinates.forEach { coordinate -> dependencies.add(kitDependencies.name, coordinate) }
val kitClasspath = kitJars + kitDependencies
val externalExtensionRoots = ((providers.gradleProperty("fieldExtensionDirs").orNull
    ?: providers.environmentVariable("AFIELD_EXTENSION_DIRS").orNull).orEmpty()
    .split(File.pathSeparatorChar).filter { it.isNotBlank() } + kitValues("extensions"))
    .map { file(it.trim()).canonicalFile }.distinct().onEach { root ->
        require(root.isDirectory && listOf("kotlin", "resources", "web").any { File(root, it).isDirectory }) {
            "Field extension root must contain kotlin/, resources/ or web/: $root"
        }
    }
val personalSourceRoots = (listOf(file("src/personal")) + externalExtensionRoots).distinctBy { it.canonicalPath }
// `-PfastTestRoots=a:b` narrows the fast lane to those roots (each holding kotlin/ and resources/),
// e.g. `src/personal/fastTest`; by default it is every root's `fastTest` folder plus the public one.
val fastTestSourceRoots: List<File> = providers.gradleProperty("fastTestRoots").orNull
    ?.split(File.pathSeparatorChar)?.filter { it.isNotBlank() }?.map { file(it.trim()).canonicalFile }
    ?: (listOf(file("src/jvmFastTest")) + personalSourceRoots.map { File(it, "fastTest") })
val hasPersonalLayer = personalSourceRoots.any { File(it, "kotlin").isDirectory || File(it, "resources").isDirectory } || kitCoordinates.isNotEmpty() || !kitJars.isEmpty
val personalLayerJar: File = layout.buildDirectory.file("personal/afield-personal.jar").get().asFile
/** Must match `afield.app.settings.PersonalLayer.CLASSPATH_PROPERTY`. */
val personalLayerProperty = "afield.personal.classpath"

fun requiredRunJvmArgs(): List<String> {
    val os = System.getProperty("os.name").lowercase()
    val onWindowsOrLinux = os.contains("windows") || os.contains("linux")
    val maxHeap = providers.gradleProperty("fieldMaxHeap").orNull
        ?: providers.environmentVariable("AFIELD_MAX_HEAP").orNull ?: "8g"
    require(maxHeap.matches(Regex("[1-9][0-9]*[kKmMgG]"))) {
        "fieldMaxHeap / AFIELD_MAX_HEAP must be a positive JVM heap size, for example 24g"
    }

    return buildList {
        add("-Xmx$maxHeap")
        add("--add-opens=java.base/java.net=ALL-UNNAMED")
        // Offline MIDI rendering. `MidiSystem.getSynthesizer()` actually returns
        // `com.sun.media.sound.AudioSynthesizer`, and its `openStream` is the only way to pull
        // Gervill's output faster than real time — every public alternative writes to an audio line
        // and so cannot be captured to a file. `java.desktop` does not export that package.
        //
        // This arrived test-only when the MIDI surface landed, on the argument that the shipping
        // application has no reason to render MIDI to a file. That argument was wrong about how the
        // feature reads from inside Field: `renderWav` is reachable from any box, and without the
        // flag the honest-but-dead-end answer ("openStream is not accessible … relaunch with") is
        // what a person gets for calling it. `renderToWav` still consults
        // `midiRenderUnavailableReason()`, so a JVM launched without this — a bare `java -cp`, or a
        // future packaging that drops it — degrades with a stated reason rather than throwing.
        add("--add-exports=java.desktop/com.sun.media.sound=ALL-UNNAMED")
        // Headless AWT is mandatory in any JVM that also passes -XstartOnFirstThread (below).
        // AWT's macOS font manager dispatches to the process's first thread and blocks until it
        // answers, but that thread belongs to GLFW and never pumps a CFRunLoop — so the first
        // java.awt.Font.createGlyphVector deadlocks the caller forever. Headless AWT keeps the
        // whole font/glyph/raster stack (which the afield.graphics.text typography is built on) and drops
        // only the windowing toolkit, which Field does not use: it renders through GLFW/Vulkan
        // and its UI is Electron. Must be a -D on the command line, since it is read once when
        // the first AWT class initialises.
        add("-Djava.awt.headless=true")
        add("-Dorg.lwjgl.system.stackSize=256")
        add("-Xlog:gc*,safepoint:file=build/gc-safepoint.log:time,uptime,level,tags")
        add("--enable-native-access=ALL-UNNAMED")
        add("-Dableton.link.library=${abletonLinkNative.asFile.absolutePath}")
        add("-Dafield.ceres.library=${ceresNative.asFile.absolutePath}")
        add("-Dafield.opendlssnr.root=${layout.buildDirectory.dir("native/field-opendlssnr").get().asFile.absolutePath}")
        add(steamAudioJvmArg())
        if (hasPersonalLayer) add("-D$personalLayerProperty=" + (files(personalLayerJar) + kitClasspath).asPath)
        // Each extension root's web/ folder, served at /extension-web/ (must match ExtensionWeb.DIRS_PROPERTY).
        add("-Dafield.extension.web=" + personalSourceRoots.map { File(it, "web").path }.joinToString(File.pathSeparator))
        add("-Dafield.kits.dir=${kitDirectory.absolutePath}")
        add("-Dafield.kit.revisions=" + (0 until kitCount).joinToString(",") {
            kitProfile.getProperty("kit.$it.id") + "@" + kitProfile.getProperty("kit.$it.revision")
        })
        add("-Dafield.kit.sources=" + kitValues("extensions").map { File(it, "kotlin").path }.joinToString(File.pathSeparator))
        add("-Dafield.kit.packages=" + (0 until kitCount).joinToString(File.pathSeparator) { kitProfile.getProperty("kit.$it.directory") })
        val nativeDirs = kitValues("natives")
        if (nativeDirs.isNotEmpty()) add("-Djava.library.path=" + (nativeDirs + System.getProperty("java.library.path").split(File.pathSeparator)).distinct().joinToString(File.pathSeparator))
        (0 until kitCount).forEach { k ->
            (0 until kitProfile.getProperty("kit.$k.properties.count", "0").toInt()).forEach { i ->
                add("-D" + kitProfile.getProperty("kit.$k.properties.$i.key") + "=" + kitProfile.getProperty("kit.$k.properties.$i.value"))
            }
        }
        if (!onWindowsOrLinux) {
            add("-XstartOnFirstThread")
            add("-Xdock:name=Field4")
            val dockIcon = electronDir.file("icon-1024.png").asFile
            if (dockIcon.exists()) {
                add("-Xdock:icon=${dockIcon.absolutePath}")
            }
            add("-Dorg.lwjgl.util.Debug=true")
            add("-Dorg.lwjgl.util.DebugLoader=true")
        }
        addAll(vectorizationJvmArgs)
    }
}

fun desktopLowLatencyJvmArgs(): List<String> = listOf(
    "-XX:+UseZGC",
    "-Xms8g",
    "-Xmx8g",
    "-XX:+AlwaysPreTouch",
    "-XX:-ZUncommit",
    "-XX:+DisableExplicitGC",
    "-XX:ReservedCodeCacheSize=512m",
)

fun MutableList<String>.addOrReplaceJvmOptions(args: List<String>) {
    fun optionKey(arg: String): String = when {
        arg.startsWith("-Xms") -> "-Xms"
        arg.startsWith("-Xmx") -> "-Xmx"
        arg.startsWith("-XX:+") || arg.startsWith("-XX:-") -> arg.substringAfter("-XX:").drop(1).substringBefore("=")
        arg.startsWith("-XX:") -> arg.substringAfter("-XX:").substringBefore("=")
        else -> arg.substringBefore("=")
    }

    args.forEach { arg ->
        val key = optionKey(arg)
        removeAll { optionKey(it) == key }
        add(arg)
    }
}

fun configuredAi4TraceJvmArgs(): List<String> {
    val trace = firstNonBlank(
        providers.gradleProperty("ai4Trace").orNull,
        providers.gradleProperty("ai4TracePath").orNull,
        System.getProperty("afield.ai4.trace"),
        System.getProperty("afield.ai4.trace.path"),
        System.getenv("AFIELD_AI4_TRACE"),
        System.getenv("AFIELD_AI4_TRACE_PATH")
    )
    val max = firstNonBlank(
        providers.gradleProperty("ai4TraceMax").orNull,
        System.getProperty("afield.ai4.trace.max"),
        System.getenv("AFIELD_AI4_TRACE_MAX")
    )

    return buildList {
        trace?.let { add("-Dafield.ai4.trace=$it") }
        max?.let { add("-Dafield.ai4.trace.max=$it") }
    }
}

fun MutableList<String>.addOrReplaceSystemProperties(args: List<String>) {
    args.forEach { arg ->
        val key = arg.substringBefore("=")
        removeAll { it.substringBefore("=") == key }
        add(arg)
    }
}

// Remote debugging (JDWP) is OPT-IN, OFF by default. A plain `./gradlew runJvm`
// does NOT open a debug port. It turns on only when AFIELD_JDWP_PORT (or
// -Dafield.jdwp.port) is set to a port — which the backdoor python launcher does
// automatically (tools/field_backdoor.py sets AFIELD_JDWP_PORT), so agent probes
// work against backdoor-launched Field without exposing a debug port on manual runs.
// off/none/false/0 (or unset) keep it disabled. `auto` (the backdoor's default) has the
// JDWP agent bind an ephemeral port itself, which RuntimeDebugProbeService reads back from
// the agent's `sun.jdwp.listenerAddress`. A port chosen before the build could be taken by
// another launch before this JVM binds it, and a JDWP bind failure stops the JVM.
fun jdwpPortSetting(): String? {
    val raw = (System.getProperty("afield.jdwp.port")
        ?: System.getenv("AFIELD_JDWP_PORT")
        ?: return null).trim()
    if (raw.isEmpty() || raw.lowercase() in setOf("off", "none", "false", "no", "disabled", "0")) {
        return null
    }
    return raw
}

val JDWP_LISTENER_EXPORT = "--add-exports=java.base/jdk.internal.vm=ALL-UNNAMED"

fun jdwpHostSetting(): String =
    (System.getProperty("afield.jdwp.host")
        ?: System.getenv("AFIELD_JDWP_HOST")
        ?: "127.0.0.1").trim()

fun configuredJdwpArg(): String? {
    val port = jdwpPortSetting() ?: return null
    val suspendFlag = (System.getProperty("afield.jdwp.suspend")
        ?: System.getenv("AFIELD_JDWP_SUSPEND")
        ?: "false").trim().lowercase() in setOf("1", "true", "yes", "on")
    val bind = if (port.lowercase() == "auto") "0" else port
    // suspend=n is deliberate: never freeze Field's render/compute loop for a probe.
    return "-agentlib:jdwp=transport=dt_socket,server=y,suspend=${if (suspendFlag) "y" else "n"},address=${jdwpHostSetting()}:$bind"
}

plugins {
    kotlin("multiplatform") version "2.5.0-Beta1"
    kotlin("plugin.serialization") version "2.5.0-Beta1"
    id("me.filippov.gradle.jvm.wrapper") version "0.14.0"
    id("com.github.node-gradle.node") version "7.1.0"
}

jvmWrapper {
    unixJvmInstallDir = "${"$"}{HOME}/.field4/gradle-jvm"
    winJvmInstallDir = "%LOCALAPPDATA%\\gradle-jvm"
    linuxAarch64JvmUrl = "https://corretto.aws/downloads/latest/amazon-corretto-25-aarch64-linux-jdk.tar.gz"
    linuxX64JvmUrl = "https://corretto.aws/downloads/latest/amazon-corretto-25-x64-linux-jdk.tar.gz"
    macAarch64JvmUrl = "https://corretto.aws/downloads/latest/amazon-corretto-25-aarch64-macos-jdk.tar.gz"
    macX64JvmUrl = "https://corretto.aws/downloads/latest/amazon-corretto-25-x64-macos-jdk.tar.gz"
    windowsX64JvmUrl = "https://corretto.aws/downloads/latest/amazon-corretto-25-x64-windows-jdk.zip"
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(javaToolchainVersion)
        // Constrain vendor to avoid Foojay returning non-directly-downloadable builds (which can 4xx on /redirect).
//        vendor = JvmVendorSpec.ADOPTIUM
        vendor = JvmVendorSpec.GRAAL_VM
    }
    }

// The launcher every JavaExec/exec task in this file should use.
//
// The toolchain above pins the vendor, but that only governs compilation. A `launcherFor {}` spec
// that names *only* the language version matches any vendor 25, so Gradle is free to hand a run
// task some other Adoptium 25 it downloaded for an unrelated project. That is not a cosmetic
// difference: `vectorizationJvmArgs` passes -XX:+EnableJVMCI, which is built in on GraalVM but
// experimental on HotSpot, and a HotSpot JVM refuses to start at all —
//   "Error: VM option 'EnableJVMCI' is experimental and must be enabled via
//    -XX:+UnlockExperimentalVMOptions"
// — so the task dies before main(). Pin the vendor at the launcher too.
fun JavaToolchainService.fieldLauncher(): Provider<JavaLauncher> = launcherFor {
    languageVersion.set(JavaLanguageVersion.of(javaToolchainVersion))
    vendor.set(JvmVendorSpec.GRAAL_VM)
}
tasks.register("verifyFieldToolchain") {
    group = "verification"
    description = "Report the GraalVM toolchain used to compile and run Field."
    doLast {
        val metadata = javaToolchains.fieldLauncher().get().metadata
        logger.lifecycle("Field GraalVM / Java ${metadata.javaRuntimeVersion} at ${metadata.installationPath}")
    }
}

group = "afield"
version = "1.1-SNAPSHOT"

val managedNodeVersion = "22.12.0"
val managedNpmVersion = "10.9.0"
val managedNodePlatform = when {
    osName.lowercase().contains("windows") -> "win"
    osName.lowercase().contains("mac") || osName.lowercase().contains("darwin") -> "darwin"
    osName.lowercase().contains("linux") -> "linux"
    else -> throw GradleException("Unsupported Node platform for Electron wrapper: $osName")
}
val managedNodeArch = when (osArch.lowercase()) {
    "amd64", "x86_64" -> "x64"
    "aarch64", "arm64" -> "arm64"
    else -> throw GradleException("Unsupported Node architecture for Electron wrapper: $osArch")
}

fun managedNodeExecutable(): File {
    val nodeDir = layout.projectDirectory
        .dir(".gradle/nodejs/node-v${managedNodeVersion}-${managedNodePlatform}-${managedNodeArch}")
        .asFile
    return if (managedNodePlatform == "win") File(nodeDir, "node.exe") else File(nodeDir, "bin/node")
}

fun electronHostBinary(): File {
    val distDir = electronDir.file("node_modules/electron/dist").asFile
    return when (managedNodePlatform) {
        "win" -> File(distDir, "electron.exe")
        "darwin" -> {
            val field4 = File(distDir, "Field4.app/Contents/MacOS/Field4")
            val electronAlias = File(distDir, "Electron.app/Contents/MacOS/Field4")
            val electron = File(distDir, "Electron.app/Contents/MacOS/Electron")
            when {
                field4.exists() -> field4
                electronAlias.exists() -> electronAlias
                else -> electron
            }
        }
        else -> File(distDir, "electron")
    }
}

fun writeWindowsIconFromPng(sourcePng: File, targetIco: File) {
    val source = ImageIO.read(sourcePng)
        ?: throw GradleException("Could not decode Electron icon source at ${sourcePng.absolutePath}")
    val sizes = listOf(16, 24, 32, 48, 64, 128, 256)
    val pngEntries = sizes.map { size ->
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            graphics.drawImage(source, 0, 0, size, size, null)
        } finally {
            graphics.dispose()
        }

        ByteArrayOutputStream().use { bytes ->
            ImageIO.write(image, "png", bytes)
            size to bytes.toByteArray()
        }
    }

    targetIco.parentFile.mkdirs()
    targetIco.outputStream().use { out ->
        fun writeShort(value: Int) {
            out.write(value and 0xff)
            out.write((value ushr 8) and 0xff)
        }

        fun writeInt(value: Int) {
            out.write(value and 0xff)
            out.write((value ushr 8) and 0xff)
            out.write((value ushr 16) and 0xff)
            out.write((value ushr 24) and 0xff)
        }

        writeShort(0) // reserved
        writeShort(1) // icon
        writeShort(pngEntries.size)

        var imageOffset = 6 + (pngEntries.size * 16)
        pngEntries.forEach { (size, pngBytes) ->
            out.write(if (size == 256) 0 else size)
            out.write(if (size == 256) 0 else size)
            out.write(0) // colors
            out.write(0) // reserved
            writeShort(1) // color planes
            writeShort(32) // bits per pixel
            writeInt(pngBytes.size)
            writeInt(imageOffset)
            imageOffset += pngBytes.size
        }

        pngEntries.forEach { (_, pngBytes) -> out.write(pngBytes) }
    }
}

node {
    download.set(true)
    version.set(managedNodeVersion)
    npmVersion.set(managedNpmVersion)
    nodeProjectDir.set(electronDir.asFile)
}

configurations.matching { it.name in setOf("jvmRuntimeClasspath", "jvmMainRuntimeClasspath") }.configureEach {
    kotlinRuntimeModulesShadowedByLocalJars.forEach { moduleName ->
        exclude(group = "org.jetbrains.kotlin", module = moduleName)
    }
}

// No SNAPSHOT (changing) and no dynamic (`+`, `latest.*`, ranges) versions from a repository.
// Gradle re-checks both daily, and offline that check fails or stalls: that is how `./field.sh`
// hung without a network while LWJGL was `3.4.2-SNAPSHOT`. AGENTS.md used to ask for this in
// prose. Local `files(...)` jars (the `2.4.255-SNAPSHOT` Kotlin fork under libs/) are not
// resolved from a repository, so neither rule reaches them.
//
// One exemption, by exact name: `kotlinAbiValidationCompatClasspath` is the Kotlin Gradle
// plugin's own, and it asks for `kotlin-build-tools-impl:[2.4.0-Beta2, 2.5.0)`, a range we
// cannot pin from here. No task in this build resolves it (ABI validation is not enabled);
// `./gradlew dependencies` is the only thing that does, and it reported it FAILED under the rule.
val configurationsExemptFromVersionRules = setOf("kotlinAbiValidationCompatClasspath")
configurations.matching { it.name !in configurationsExemptFromVersionRules }.configureEach {
    resolutionStrategy {
        failOnDynamicVersions()
        failOnChangingVersions()
    }
}

repositories {
    mavenCentral()
    maven("https://packages.jetbrains.team/maven/p/compose/dev")
    maven("https://central.sonatype.com/repository/maven-snapshots") {
        mavenContent { snapshotsOnly() }
    }
    maven("https://repo.kotlin.link")
    maven(url = "https://repo.clojars.org/")
//    maven("https://jogamp.org/deployment/maven")
}



kotlin {
    jvm {
        binaries {
            executable {
                mainClass.set("afield.app.server.Server")

                println(System.getProperty("os.name"))
                var args = if (System.getProperty("os.name").lowercase()
                        .contains("windows") || System.getProperty("os.name").lowercase()
                        .contains("linux")
                ) mutableListOf("--add-opens=java.base/java.net=ALL-UNNAMED") else mutableListOf(
                    "-XstartOnFirstThread",
                    "--add-opens=java.base/java.net=ALL-UNNAMED",
                    "-Dorg.lwjgl.util.Debug=true","-Dorg.lwjgl.util.DebugLoader=true"
                )

                // See requiredRunJvmArgs: -XstartOnFirstThread makes non-headless AWT deadlock on
                // the first glyph lookup, and Field's own UI needs no AWT toolkit.
                args += "-Djava.awt.headless=true"
                args += "-Dorg.lwjgl.system.stackSize=257"
                args += "-Xlog:gc*,safepoint:file=build/gc-safepoint.log:time,uptime,level,tags"
                args += "--enable-native-access=ALL-UNNAMED"
                args += "-Dableton.link.library=${abletonLinkNative.asFile.absolutePath}"
                args += "-Dafield.ceres.library=${ceresNative.asFile.absolutePath}"
                args += "-Dafield.opendlssnr.root=${layout.buildDirectory.dir("native/field-opendlssnr").get().asFile.absolutePath}"
                args += steamAudioJvmArg()

                applicationDefaultJvmArgs.set(args)
            }
        }

        // `src/personal` is its own JVM compilation rather than extra source dirs on jvmMain.
        // Nothing in core references a personal package (the dependency only ever runs
        // personal -> core), and a separate compilation makes the compiler enforce that instead
        // of leaving it to discipline. It also gives the runtime one artifact -- `personalJar`,
        // build/personal/afield-personal.jar -- to hand to its own classloader (see PersonalLayer).
        //
        // associateWith(main) hands this compilation core's output *and* core's dependency set,
        // so everything src/personal/dependencies.gradle.kts adds to jvmMainImplementation stays
        // visible here without being redeclared. Those dependencies deliberately stay on the main
        // classpath: several of them (ortools, jolt-jni) load JNI natives, and a native library can
        // only ever be loaded by one classloader per JVM, so they belong in the stable layer.
        if (hasPersonalLayer) {
            val jvmMainCompilation = compilations.getByName("main")
            compilations.create("personal") {
                associateWith(jvmMainCompilation)
                compileDependencyFiles += kitClasspath
                defaultSourceSet {
                    kotlin.setSrcDirs(personalSourceRoots.map { File(it, "kotlin") })
                    resources.setSrcDirs(personalSourceRoots.map { File(it, "resources") })
                }
            }
        }

        // The fast lane (`fastTest`, registered below): kotlin.test classes compiled against core, and
        // the personal layer when there is one, without jvmTest's thousand-file compilation and without
        // a Field server. Its sources are src/jvmFastTest/kotlin plus `fastTest/kotlin` under
        // src/personal and every extension root, or only the roots `-PfastTestRoots` names.
        val jvmCompilations = compilations
        jvmCompilations.create("fastTest") {
            associateWith(jvmCompilations.getByName("main"))
            if (hasPersonalLayer) {
                associateWith(jvmCompilations.getByName("personal"))
                compileDependencyFiles += kitClasspath
                runtimeDependencyFiles = (runtimeDependencyFiles ?: files()) + kitClasspath
            }
            defaultSourceSet {
                kotlin.setSrcDirs(fastTestSourceRoots.map { File(it, "kotlin") })
                resources.setSrcDirs(fastTestSourceRoots.map { File(it, "resources") })
                dependencies {
                    implementation(kotlin("test"))
                    implementation(kotlin("test-junit"))
                }
            }
        }
    }
    js {
        useEsModules()

        browser {
            webpackTask {
                mainOutputFileName = "afield.mjs"
            }
            useEsModules()
        }
        binaries.executable()
    }



    tasks.withType<KotlinJsCompile>().configureEach {
        compilerOptions {
            target = "es2015"
            freeCompilerArgs.addAll(kotlinExperimentalCompilerArgs)
            // At language 2.5 the klib IR inliner defaults to `intra-module`, and under incremental
            // compilation it cannot re-inline an unchanged file's inline function from the IC cache:
            // edit one file and the next build dies with "IrClassSymbolImpl is unbound: kotlin/Unit"
            // or "Cannot deserialize inline function from a non-Kotlin library". Reproduced on stock
            // 2.5.0-Beta1 in two files, 6 of 6 rebuilds; with this flag 0 of 6
            // (dev_docs/KOTLIN_2_5_JS_IC_INLINER.md). Remove when a 2.5 release survives that repro.
            freeCompilerArgs.add("-Xklib-ir-inliner=disabled")
        }

        // The Kotlin/JS incremental-compilation cache treats every entry in its cache directory as
        // a library cache, so a Finder-written `.DS_Store` in there aborts the build with
        // "IC internal error: can not find removed library name; cache dir: …/.DS_Store" — a failure
        // that reads like a compiler bug but is only stray metadata. `clean` does not protect a long
        // build, because Finder writes those files whenever a window views a directory and so they
        // appear *during* it. Sweep them immediately before compiling.
        doFirst {
            val cacheRoot = layout.buildDirectory.dir("klib/cache").get().asFile
            if (cacheRoot.isDirectory) {
                cacheRoot.walkBottomUp()
                    .filter { it.isFile && it.name == ".DS_Store" }
                    .forEach { it.delete() }
            }
        }
    }

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:$serializationVersion")
                implementation("io.ktor:ktor-client-core:$ktorVersion")
//                implementation("org.jetbrains.kotlinx:kotlinx-rpc-core")
            }
        }

        val targetOs = when {
            osName == "Mac OS X" -> "macos"
            osName.startsWith("Win") -> "windows"
            osName.startsWith("Linux") -> "linux"
            else -> error("Unsupported OS: $osName")
        }

        val targetArch = when (osArch) {
            "x86_64", "amd64" -> "x64"
            "aarch64" -> "arm64"
            else -> error("Unsupported arch: $osArch")
        }

        val version = "0.9.47"
        val target = "${targetOs}-${targetArch}"

        // FFmpeg platform classifier for bytedeco (uses slightly different naming convention)
        val ffmpegPlatform = when (targetOs) {
            "macos" -> if (targetArch == "arm64") "macosx-arm64" else "macosx-x86_64"
            "windows" -> "windows-x86_64"
            "linux" -> if (targetArch == "arm64") "linux-arm64" else "linux-x86_64"
            else -> error("Unsupported platform for FFmpeg: $targetOs-$targetArch")
        }

        val jvmMain by getting {

            kotlin.srcDir("src/generatedLinalg/kotlin")
            kotlin.srcDir(linalgBuildProfileDirectory)

            // src/personal/{kotlin,resources} are NOT source dirs here -- they compile as the
            // separate `personal` compilation declared on the jvm target above. Only personal's
            // *dependencies* stay on jvmMain, so the JNI-bearing ones live in the stable layer.

            dependencies {

                // We use kotlin-reflect directly -- `kotlin.reflect.full` appears in 14 files
                // across jvmMain and jvmTest -- but never declared it, so its version was decided
                // by conflict resolution between six transitive requests and landed on 2.3.21:
                // *older* than the 2.4.0 compiler and stdlib reflecting over the same classes.
                //
                // That is not only a skew, it is a moving one. On 2026-08-07 a Ktor bump
                // (3.3.0 -> 3.5.2) changed the winner, kotlin-reflect's `KType.toString()` started
                // spelling function types `(Key) -> Unit` instead of `Function1<Key, Unit>`, and
                // KeyframerCoverageTest went red on `main` with no Kotlin source having changed.
                // The test now normalises both spellings (1fc84cf50), which is the right fix for
                // the oracle; this is the other half -- a direct dependency we actually have,
                // declared at the compiler's version so no transitive bump can move it again.
                implementation(kotlin("reflect"))

                val personalDeps = file("src/personal/dependencies.gradle.kts")
                if (personalDeps.exists()) {
                    apply(from = personalDeps.path)
                }

                implementation("org.slf4j:slf4j-api:2.0.16")
                runtimeOnly("org.slf4j:slf4j-simple:2.0.16")

                // Cross-platform terminal styling + capability/size detection (enables Windows VT).
                // Backs afield.app.diagnostics.logging.PinnedConsole.
                implementation("com.github.ajalt.mordant:mordant:3.0.2")

                implementation("eu.sirotin.kotunil:kotunil-jvm:4.2.3")

                implementation(project.dependencies.platform("org.lwjgl:lwjgl-bom:$lwjglVersion"))

                implementation("org.lwjgl:lwjgl:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-assimp:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-glfw:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-openal:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-opengl:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-par:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-meshoptimizer:$lwjglVersion")
                //                implementation("org.lwjgl:lwjgl-openvr:${lwjglVersion}")
                implementation("org.lwjgl:lwjgl-openxr:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-stb:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-tinyexr:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-vma:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-shaderc:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-spvc:$lwjglVersion")
                implementation("org.lwjgl:lwjgl-vulkan")

                implementation("io.github.spair:imgui-java-binding:$imguiVersion")
                implementation("io.github.spair:imgui-java-natives-$targetOs:$imguiVersion")

                val addLwjglNativeArtifacts: (String) -> Unit = { classifier ->
                    implementation("org.lwjgl:lwjgl-glfw::$classifier")
                    implementation("org.lwjgl:lwjgl-stb::$classifier")
                    implementation("org.lwjgl:lwjgl-tinyexr::$classifier")
                    implementation("org.lwjgl:lwjgl-shaderc::$classifier")
                    implementation("org.lwjgl:lwjgl-spvc::$classifier")
                    implementation("org.lwjgl:lwjgl::$classifier")
                    implementation("org.lwjgl:lwjgl-assimp::$classifier")
                    implementation("org.lwjgl:lwjgl-openal::$classifier")
                    implementation("org.lwjgl:lwjgl-opengl::$classifier")
                    if (!classifier.contains("macos")) implementation("org.lwjgl:lwjgl-openxr::$classifier")
                    implementation("org.lwjgl:lwjgl-par::$classifier")
                    implementation("org.lwjgl:lwjgl-vma::$classifier")
                    if (classifier.contains("macos")) implementation("org.lwjgl:lwjgl-vulkan::$classifier")
                }

                addLwjglNativeArtifacts(lwjglNatives)
                extraLwjglNativeClassifiers.forEach(addLwjglNativeArtifacts)

                implementation("io.github.earcut4j:earcut4j:2.2.2")

//                implementation("io.insert-koin:koin-ktor:4.0.4")
                implementation("io.ktor:ktor-client-okhttp:$ktorVersion")
                // AI4's MCP client (afield.ai.mcp): stdio and streamable-HTTP servers become AI4 tools.
                implementation("io.modelcontextprotocol:kotlin-sdk-client:0.16.0")

                implementation("org.jetbrains.trove4j:trove4j:20160824")
                implementation("org.json:json:20240303")
                implementation("org.xerial:sqlite-jdbc:3.47.2.0")
                // PDF text for AI4's AttachmentRequest on file boxes (readFileAsText in fileproxy.kt).
                implementation("org.apache.pdfbox:pdfbox:3.0.2")
                implementation("org.apache.lucene:lucene-core:$luceneVersion")
                implementation("org.apache.lucene:lucene-analysis-common:$luceneVersion")
                implementation("org.apache.lucene:lucene-queryparser:$luceneVersion")
                implementation("com.microsoft.onnxruntime:onnxruntime:$onnxRuntimeVersion")
                implementation("ai.djl.huggingface:tokenizers:$djlTokenizersVersion")

                implementation("io.arrow-kt:arrow-core:1.2.4")
                implementation("io.arrow-kt:arrow-fx-coroutines:1.2.4")
                implementation("org.jspecify:jspecify:1.0.0")

                implementation("io.ktor:ktor-serialization:$ktorVersion")
                implementation("io.ktor:ktor-server-content-negotiation:$ktorVersion")
                implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
                implementation("io.ktor:ktor-server-cors:$ktorVersion")
                implementation("io.ktor:ktor-server-compression:$ktorVersion")
                implementation("io.ktor:ktor-server-core-jvm:$ktorVersion")
                implementation("io.ktor:ktor-server-netty:$ktorVersion")
                implementation("io.ktor:ktor-server-websockets:$ktorVersion")
                implementation("io.ktor:ktor-server-partial-content:$ktorVersion")
                implementation("io.ktor:ktor-server-auto-head-response:$ktorVersion")
                implementation("ch.qos.logback:logback-classic:$logbackVersion")
                implementation("io.ktor:ktor-serialization-gson:$ktorVersion")

                implementation("org.apache.commons:commons-math4-core:4.0-beta1")
                implementation("org.apache.commons:commons-math4-legacy:4.0-beta1")
                implementation("org.dyn4j:dyn4j:5.0.2")
                implementation("ai.koog:koog-agents:0.5.0")

                implementation("com.microsoft.playwright:playwright:1.65.2")


                // for parse tree rewriting — still useful for remote js
//                implementation("org.openjdk.nashorn:nashorn-core:15.6")
                implementation(files("libs/nashorn-core-15.6.jar"))
                implementation(files("libs/ableton-link-ffm.jar"))
                implementation("org.ow2.asm:asm:7.3.1")
                implementation("org.ow2.asm:asm-commons:7.3.1")
                implementation("org.ow2.asm:asm-tree:7.3.1")
                implementation("org.ow2.asm:asm-util:7.3.1")

                implementation("com.aallam.openai:openai-client:4.0.1")
                implementation("com.openai:openai-java:4.29.0")
                implementation("com.anthropic:anthropic-java:2.34.0")
                implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.19.1")

                implementation("org.jetbrains:markdown:0.5.2")
                // The pseudo-terminal behind /terminal.html (afield/app/server/terminal.kt).
                implementation("org.jetbrains.pty4j:pty4j:0.14.0")
                implementation("io.github.sashirestela:simple-openai:3.22.2")

                val customKotlinVersion = "2.5.255-SNAPSHOT"

                /*
                gently customized versions of the kotlin scripting front-end to provide better completion and skip the history check on the repl evaluator to allow us to reused compiled fragments
                 */
                implementation(files("libs/analysis-api-$customKotlinVersion.jar"))

                implementation(files("libs/jep-4.3.1.jar"))

                implementation(files("libs/kotlin-compiler-embeddable-$customKotlinVersion.jar"))
                implementation(files("libs/kotlin-scripting-compiler-impl-embeddable-$customKotlinVersion.jar"))
                implementation(files("libs/kotlin-scripting-compiler-embeddable-$customKotlinVersion.jar"))
                // ktfmt 0.64, the last release, cannot link against the 2.5 PSI. This is Kotlin/ktfmt
                // main with a kotlin-2.5 compatibility source set (dev_docs/KTFMT_KOTLIN_2_5.md);
                // replace it with org.jetbrains:ktfmt once a release supports 2.5. A local jar has no
                // POM, so its runtime dependencies are named here, at the versions 0.64 resolved to.
                implementation(files("libs/ktfmt-0.65-SNAPSHOT-kotlin-2.5.jar"))
                implementation("com.google.googlejavaformat:google-java-format:1.23.0")
                implementation("com.google.guava:guava:33.5.0-jre")
                implementation("org.ec4j.core:ec4j-core:1.2.0")

                implementation(files("libs/kotlin-scripting-ide-services-$customKotlinVersion.jar"))
                implementation(files("libs/kotlin-scripting-common-$customKotlinVersion.jar"))
                implementation(files("libs/kotlin-scripting-jsr223-$customKotlinVersion.jar"))
                implementation(files("libs/kotlin-scripting-jvm-$customKotlinVersion.jar"))
                implementation(files("libs/kotlin-scripting-jvm-host-$customKotlinVersion.jar"))
                implementation(files("libs/kotlin-script-runtime-$customKotlinVersion.jar"))
                implementation(files("libs/names-$customKotlinVersion.jar"))

//                implementation("org.jetbrains.kotlin:kotlin-scripting-jvm:$customKotlinVersion")
                implementation(files("libs/kotlin-scripting-dependencies-$customKotlinVersion.jar"))
                implementation(files("libs/kotlin-scripting-dependencies-maven-$customKotlinVersion.jar"))

                // EXPERIMENT: Wither compiler plugin (kyay10/wither) wired into the K2 REPL.
                // - annotations jar carries io.github.kyay10.wither.with/context (script-visible via
                //   dependenciesFromClassloader wholeClasspath)
                // - plugin jar is located on java.class.path at runtime and passed to the REPL
                //   compiler via -Xplugin (see KotlinInterface2 init) -- but note that -Xplugin is
                //   NOT what actually activates it. Because the jar is an `implementation`
                //   dependency it sits on the app classpath, and it ships
                //   META-INF/services/org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
                //   naming WitherPluginComponentRegistrar, so the embedded compiler picks it up by
                //   ServiceLoader whether or not -Xplugin is passed. Measured: suppressing both
                //   -Xplugin args (compilerPluginArgs == []) still produced 10
                //   io.github.kyay10.wither frames. The practical consequence is that Wither
                //   CANNOT be turned off at runtime -- only by removing the line below.
                // - and it is not neutral: until 2026-10-04 its IrGenerationExtension failed every
                //   box that called a local function (or a member of a local or anonymous class) as
                //   a statement, with "... has no callableId". The jar is now built from
                //   ~/temp/wither branch field/kotlin-2.5.0-beta1, which fixes that. See
                //   dev_docs/k2_repl_provide_delegate.md and afield.runtime.kotlin.ReplSnippetDeclarationsSmokeTest.
                implementation(files("libs/wither-annotations.jar"))
                implementation(files("libs/wither-plugin.jar"))

                // Kotlin DataFrame. The RUNTIME goes on the classpath here; the compiler PLUGIN
                // deliberately does not — libs/dataframe-plugin.jar vendors ~1000 classes of the
                // DataFrame runtime of its own, so putting it here would give box code two copies of
                // `DataFrame`. KotlinInterface2 hands that jar to the compiler via -Xplugin instead,
                // which loads it in the compiler's own plugin classloader. The plugin was built from
                // our 2.5.255-SNAPSHOT fork, whose libs.versions.toml pins this runtime version;
                // the plugin statically interprets the runtime's API, so the two must stay in step.
                implementation("org.jetbrains.kotlinx:dataframe-core:1.0.0-Beta4")
                implementation("org.apache.maven:maven-core:3.8.8")
                implementation("org.apache.maven.resolver:maven-resolver-api:1.9.22")
                implementation("org.apache.maven.resolver:maven-resolver-connector-basic:1.9.22")
                implementation("org.apache.maven.resolver:maven-resolver-impl:1.9.22")
                implementation("org.apache.maven.resolver:maven-resolver-transport-file:1.9.22")
                implementation("org.apache.maven.resolver:maven-resolver-transport-wagon:1.9.22")
                implementation("org.apache.maven.resolver:maven-resolver-util:1.9.22")
                implementation("org.apache.maven.wagon:wagon-http:3.5.3")
                implementation("commons-io:commons-io:2.18.0")


                implementation("io.ktor:ktor-server-netty-jvm:$ktorVersion")

                implementation("org.jetbrains.skiko:skiko-awt-runtime-$target:$version")

                implementation("com.google.devtools.ksp:symbol-processing-aa-embeddable:2.1.0-1.0.29")
                implementation("com.google.devtools.ksp:symbol-processing-api:2.1.0-1.0.29")
                implementation("com.google.devtools.ksp:symbol-processing:2.1.0-1.0.29")

                implementation("space.kscience:plotlykt-core:0.7.1.1")
                implementation("space.kscience:plotlykt-server:0.7.1.1")

                implementation("org.locationtech.jts:jts-core:1.20.0")

                implementation("io.github.classgraph:classgraph:4.8.179")

                implementation("com.illposed.osc:javaosc-core:0.9")

                implementation("org.ejml:ejml-simple:0.43.1")
                implementation("com.github.jelmerk:hnswlib-core:1.1.0")
                implementation("com.github.quickhull3d:quickhull3d:1.0.0")
                implementation("com.github.haifengl:smile-core:$smileVersion")
                implementation("com.github.haifengl:smile-kotlin:$smileVersion")
                implementation("org.msgpack:msgpack-core:0.9.12")
                implementation("org.clojure:clojure:1.11.3")
                implementation("org.clojure:tools.reader:1.5.1")
                implementation("compliment:compliment:0.5.5")
                implementation("org.clojure:data.json:2.5.0")

                // personal only
                implementation("org.yaml:snakeyaml:2.4")

                // Bytedeco FFmpeg for video texture support
                implementation("org.bytedeco:javacpp:$javacppVersion")
                implementation("org.bytedeco:javacv:$javacvVersion")
                implementation("org.bytedeco:ffmpeg:$ffmpegVersion")
                implementation("org.bytedeco:ffmpeg:$ffmpegVersion:$ffmpegPlatform")
                implementation("org.bytedeco:opencv:$opencvVersion")
                implementation("org.bytedeco:opencv:$opencvVersion:$ffmpegPlatform")
                implementation("org.bytedeco:openblas:$openblasVersion:$ffmpegPlatform")

                implementation("com.github.stephengold:jolt-jni-Windows64:3.6.0")
                implementation("com.github.stephengold:jolt-jni-Linux64:3.6.0:DebugSp")
                implementation("com.github.stephengold:jolt-jni-Linux_ARM64:3.6.0:DebugSp")
                implementation("com.github.stephengold:jolt-jni-Windows64:3.6.0:DebugSp")
                implementation("com.github.stephengold:jolt-jni-MacOSX64:3.6.0:DebugSp")
                implementation("com.github.stephengold:jolt-jni-MacOSX_ARM64:3.6.0:DebugSp")

                implementation("org.graalvm.polyglot:polyglot:${graalvmVersion}")
                implementation("org.graalvm.polyglot:wasm:${graalvmVersion}")
                implementation("org.graalvm.polyglot:js:${graalvmVersion}")

            }
        }


        val jsMain by getting {
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-html-js:0.11.0")
                implementation("io.ktor:ktor-client-js:$ktorVersion")
                implementation("io.ktor:ktor-client-content-negotiation:$ktorVersion")
                implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
                implementation("io.ktor:ktor-client-websockets:$ktorVersion")
                implementation("org.jetbrains.kotlin-wrappers:kotlin-styled-next:1.2.4-pre.779")
            }
        }

        val jvmTest by getting {
            dependencies {
                implementation(kotlin("test"))
                // Lets a test stand up the *actual* Ktor routes and drive them over the wire.
                // Field's security tests used to call `internal fun`s directly, so deleting
                // the guard call at the head of a handler left every one of them green: the
                // guards were tested, their installation was not.
                implementation("io.ktor:ktor-server-test-host:$ktorVersion")
                // ClusterLodTest needs meshoptimizer's native library, which the app itself
                // treats as an optional extra (prepareMeshoptimizer).
                runtimeOnly("org.lwjgl:lwjgl-meshoptimizer:$lwjglVersion:$lwjglNatives")
            }
        }



    }

}

val generateLinalg = tasks.register("generateLinalg") {
    group = "code generation"
    description = "Generates Field's linear-algebra heap and arena sources."
    dependsOn(":tools:linalg-generator:run")
}

val checkGeneratedLinalg = tasks.register("checkGeneratedLinalg") {
    group = "verification"
    description = "Checks that generated linear-algebra sources are current."
    dependsOn(":tools:linalg-generator:checkGeneratedLinalg")
}



// The dev server serves the executable package before the source resource directories.
// KGP's incremental executable sync can retain old resource copies after resource-only edits;
// track the processed resources and refresh them as part of that same sync task.
tasks.matching { it.name in setOf("jsDevelopmentExecutableCompileSync", "jsProductionExecutableCompileSync") }
    .configureEach {
        val browserResources = layout.buildDirectory.dir("processedResources/js/main")
        dependsOn("jsProcessResources")
        inputs.dir(browserResources).withPropertyName("fieldBrowserResources").withPathSensitivity(PathSensitivity.RELATIVE)
        doLast {
            project.copy {
                from(browserResources)
                into(layout.buildDirectory.dir("js/packages/afield/kotlin"))
            }
        }
    }

//// include JS artifacts in any JAR we generate
tasks.named<Jar>("jvmJar").configure {
    val productionJs = providers.gradleProperty("isProduction")
        .map(String::toBoolean)
        .orElse(false)
        .get()
    val taskName = if (productionJs
        || project.gradle.startParameter.taskNames.contains("installDist")
    ) {
        "jsBrowserProductionWebpack"
    } else {
        "jsBrowserDevelopmentWebpack"
    }

    val webpackTask = tasks.named<KotlinWebpack>(taskName)
    dependsOn(webpackTask)
    from(webpackTask.map { it.mainOutputFile.get().asFile }) {
        into("static")
    }
}

// The personal layer's single artifact. Not on any launch -cp; the launch scripts point
// -Dafield.personal.classpath at it and afield.app.settings.PersonalLayer loads it in a child classloader.
val personalJar = if (hasPersonalLayer) {
    tasks.register<Jar>("personalJar") {
        group = "build"
        description = "Jars src/personal into ${personalLayerJar.name}, loaded at runtime by afield.app.settings.PersonalLayer."
        val personal = kotlin.jvm().compilations.getByName("personal")
        from(personal.output.allOutputs)
        destinationDirectory.set(personalLayerJar.parentFile)
        archiveFileName.set(personalLayerJar.name)
    }
} else null

// The fast JVM-only lane: unit tests for pure code (geometry, solvers, the DSL core) in one plain
// test JVM, compiled apart from jvmTest so that a run costs its own sources, not the whole suite.
// No Field server, no personalJar, no docs inputs. Narrow it with `--tests 'pkg.*'` or
// `-PfastTestRoots=<root>`. It takes the same worker setup as every Test task (JVM args, Smile and
// Steam Audio natives, the tree-write guard), and Manifold loads exactly as it does in jvmTest.
// dev_docs/testing/TESTING_STRATEGY.md ("Fast JVM-only lane") is the reference.
tasks.register<org.gradle.api.tasks.testing.Test>("fastTest") {
    group = "verification"
    description = "Runs kotlin.test unit tests from src/jvmFastTest and personal/extension fastTest roots, without Field."
    val compilation = kotlin.jvm().compilations.getByName("fastTest")
    testClassesDirs = compilation.output.classesDirs
    classpath = compilation.output.allOutputs + compilation.runtimeDependencyFiles!!
    useJUnit()
    // A selector that matches nothing is a mistyped package, not a pass.
    filter { isFailOnNoMatchingTests = true }
}

tasks {
    withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_24)
            languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_5)
            javaParameters.set(true)
            freeCompilerArgs.addAll(kotlinExperimentalCompilerArgs)
        }
    }
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    jvmArgs(vectorizationJvmArgs)

    // Rendering a MIDI sequence to audio offline needs `com.sun.media.sound.AudioSynthesizer`, the
    // internal interface that `MidiSystem.getSynthesizer()` actually returns. It is what exposes
    // `openStream`, and `openStream` is the only way to pull Gervill's output faster than real time
    // — every public alternative writes to an audio line and cannot be captured headlessly.
    // `java.desktop` does not export that package, so without this flag the call fails at invoke
    // time with IllegalAccessException, and `MidiRoundTripTest` skips its audio assertions.
    //
    // Repeated here rather than inherited: test tasks do not take `requiredRunJvmArgs()`, they take
    // `vectorizationJvmArgs` above. `requiredRunJvmArgs()` now carries the same flag, so Field's own
    // JVM can render too — see the longer note there for why the original test-only scoping was
    // reversed. Both copies are needed and neither is redundant.
    jvmArgs("--add-exports=java.desktop/com.sun.media.sound=ALL-UNNAMED")

    // A test that compiles Kotlin the way a box does (`KotlinInterface2`, e.g. `SpreadsheetTest`
    // evaluating formulas) attaches resolved Maven jars to the app class loader through
    // `URLClassLoader.addURL`, which needs `java.net` opened, as `requiredRunJvmArgs()` opens it for
    // Field. Without it the engine's constructor throws InaccessibleObjectException.
    jvmArgs("--add-opens=java.base/java.net=ALL-UNNAMED")

    // Where libphonon is, for the Steam Audio tests. Passed unconditionally and harmlessly: the
    // property only says where to look, and nothing loads until a test touches the bindings. On a
    // clone that has never run `fetchSteamAudioNatives` the directory is simply absent, and
    // `SteamAudioNatives.unavailableReason` says so, which is what lets those tests skip with a
    // stated reason rather than fail — the same shape as the TetGen and Manifold guards.
    jvmArgs(steamAudioJvmArg())

    // Gradle gives a test worker 512m by default, and that is not enough to hold a ClassGraph scan of
    // Field's classpath. Both of PropMacroRegressionTest's cases were failing with
    // `ClassGraphException … Caused by: OutOfMemoryError` rather than with an assertion — a uniform
    // failure across every case in a class, which is the signature of the harness and not of the code.
    // They are the only cover `prop<T>(name)`'s import emission has, so the effect was that the macro
    // whose import behaviour caused the nineteen-fixture drift had no working test at all.
    //
    // 4g rather than "just enough", because the threshold is a knife-edge: measured, the pair fails
    // 5/5 at 512m and passes at 768m. A margin that narrow is decided by how much happens to be on the
    // runtime classpath, which differs between two worktrees at the same commit — and did. Two nightly
    // branches measured the 90230b1f4 baseline on this machine and got different failure *sets* (5
    // here, 3 on the other) for that reason alone, which makes "how many tests fail at this commit"
    // itself non-reproducible. See dev_docs/HERMETIC_COMPLETION_INPUTS.md.
    maxHeapSize = "4g"

    // AI4's per-turn tool-I/O log, its tool-evidence store and the request ledger all default to
    // `~/.afield/logs/`, where `tools/ai_tool_usage.py`, the tool-use improvement monitor and every
    // usage count read them as real sessions. Bridge fixtures were writing there on every run:
    // on 2026-10-06, 1,015 of 3,835 tool-I/O files were `conv_test`, and all 120 Anthropic ones
    // were `claude-test` (so the logs showed Anthropic sessions where no real one had ever run),
    // and the one improvement dry run on record reviewed twelve fixtures and nothing else.
    // Pointing them under build/ here means no test can forget to turn them off, and the tests
    // that read the log still have one. Relative, so this checkout's absolute path stays out of
    // the task's inputs (see `SmileNativeLibraryPath`); the worker's working directory is the
    // project. Set before the `afield.` forwarding below, so an explicit `-D…` still wins.
    systemProperty("afield.ai4.toolIoLog.path", "build/test-ai-logs/ai4_tool_io")
    systemProperty("afield.ai4.toolEvidence.path", "build/test-ai-logs/ai4_tool_io/evidence")
    systemProperty("afield.ai4.imageOriginals.path", "build/test-ai-logs/ai4_image_originals")
    systemProperty("afield.ai.usageLog.path", "build/test-ai-logs/ai_usage")
    // The code-use database (`CodeUseTelemetryService`) records every snippet a session compiles,
    // and test workers were the largest writer to the user's ~/.afield copy: on 2026-11-20, 709,834
    // of its 1,042,011 snippets came from `DemoTranscriptExecSmokeTest.freshSession` documents in
    // `afield-demo-exec-*` temp folders, opened by jvmTest classes such as
    // DocumentedApiEvaluationTest, and the file had reached 4.1 GB. Automated servers already move
    // it (`automation_log_environment` in tools/verification_runtime.py); this covers the tests.
    systemProperty("afield.codeUse.path", "build/test-ai-logs/code-use/field-code-use.sqlite")
    // No test reads this machine's LLM registry (~/.afield/llms.json): a test that wants one points
    // `afield.ai.configDir` at its own folder (LlmRegistryTest), and every other one sees none, so AI4
    // answers from the old settings exactly as it did before the registry.
    environment("AFIELD_LLMS_FILE", "build/test-ai-logs/no-llm-registry/llms.json")
    environment("AFIELD_LLMS_IMPORT", "off")

    // A test worker is a fresh JVM and does not inherit the build's system properties, so the
    // `-Dafield.…=write` switches our characterization tests document for regenerating their
    // goldens never actually reached them. Forward that one namespace and nothing else: it keeps
    // the documented recipes working without making the whole build's property soup an input.
    for ((key, value) in System.getProperties()) {
        val name = key.toString()
        if (name.startsWith("afield.")) systemProperty(name, value.toString())
    }
}

// Smile 5's manifold solvers use Java FFM and therefore need a discoverable BLAS/LAPACK library.
// Field already ships Bytedeco OpenBLAS for JavaCV. Reuse it, add the matching Bytedeco ARPACK
// runtime, and expose both under the unversioned names Smile requests rather than requiring system
// BLAS/LAPACK packages.
val smileOpenBlasRuntime by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}
dependencies {
    add(smileOpenBlasRuntime.name, "org.bytedeco:openblas:$openblasVersion:$bytedecoPlatformClassifier")
    add(smileOpenBlasRuntime.name, "org.bytedeco:arpack-ng:$arpackVersion:$bytedecoPlatformClassifier")
}
val smileNativeDirectory = layout.buildDirectory.dir("smile-native")
val prepareSmileNative = tasks.register<org.gradle.api.tasks.Sync>("prepareSmileNative") {
    from({ smileOpenBlasRuntime.map { zipTree(it) } }) {
        include(
            "**/libopenblas.so.0", "**/libopenblas*.dylib", "**/libopenblas.dll",
            "**/libarpack.so.*", "**/libarpack*.dylib", "**/libarpack*.dll",
        )
        eachFile { path = name }
        includeEmptyDirs = false
    }
    into(smileNativeDirectory)
    doLast {
        val directory = smileNativeDirectory.get().asFile.toPath()
        fun alias(prefix: String, target: String) {
            val source = Files.list(directory).use { files ->
                files.filter { it.fileName.toString().startsWith(prefix) }.findFirst().orElseThrow {
                    GradleException("Missing $prefix native library in $directory for $bytedecoPlatformClassifier")
                }
            }
            val destination = directory.resolve(target)
            if (source != destination) Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING)
        }
        when {
            osName.startsWith("Linux") -> {
                alias("libopenblas", "libopenblas.so")
                alias("libarpack", "libarpack.so")
            }
            osName.startsWith("Mac") || osName.startsWith("Darwin") -> {
                alias("libopenblas", "libopenblas.dylib")
                alias("libarpack", "libarpack.dylib")
            }
            else -> {
                alias("libopenblas", "openblas.dll")
                alias("libarpack", "arpack.dll")
            }
        }
    }
}

// java.library.path goes through an argument provider rather than systemProperty(): a system
// property is a task input by value, so the absolute path of this checkout's native directory put
// every JavaExec and Test task's cache key out of reach of every other worktree. The provider
// declares the directory by content instead.
class SmileNativeLibraryPath(
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) val directory: Provider<Directory>,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-Djava.library.path=${directory.get().asFile.absolutePath}")
}

fun org.gradle.process.JavaForkOptions.useSmileNative() {
    val nativePath = smileNativeDirectory.get().asFile.absolutePath
    systemProperty("smile.lib.lapack", "openblas")
    systemProperty("smile.lib.arpack", "arpack")
    jvmArgumentProviders.add(SmileNativeLibraryPath(smileNativeDirectory))
    val pathVariable = when {
        osName.startsWith("Win") -> "PATH"
        osName.startsWith("Mac") || osName.startsWith("Darwin") -> "DYLD_LIBRARY_PATH"
        else -> "LD_LIBRARY_PATH"
    }
    environment(
        pathVariable,
        listOf(nativePath, System.getenv(pathVariable).orEmpty())
            .filter(String::isNotBlank)
            .joinToString(File.pathSeparator),
    )
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    dependsOn(prepareSmileNative)
    useSmileNative()
}
tasks.withType<JavaExec>().configureEach {
    dependsOn(prepareSmileNative)
    useSmileNative()
    // Every JavaExec here but `runJvm` (the user's own Field) is a check, generator or study whose
    // boxes are throwaway. Each compile they do used to land in the user's code-use database
    // (~/.afield/code-use, `CodeUseTelemetryService`): on 2026-11-20, 709,834 of its 1,042,011
    // snippets came from `DemoTranscriptExecSmokeTest.freshSession` documents in
    // `afield-demo-exec-*` temp folders, from transcript guards such as checkAgentTranscripts and
    // checkAgentDemos, and the file had reached 4.1 GB. Automated servers already move it
    // (`automation_log_environment` in tools/verification_runtime.py); test workers do the same
    // above.
    if (name != "runJvm") {
        systemProperty("afield.codeUse.path", "build/field-automation-logs/code-use/field-code-use.sqlite")
    }
}

// Measurement fixtures deliberately print publishable timing/search data and make no assertions.
// They used to be ordinary @Test classes, so `check` unexpectedly spent roughly ten minutes in
// stochastic Morpho searches. Keep the fixtures runnable, but give them an explicit opt-in task so
// the default correctness contract is fast and deterministic.
val jvmTestTask = tasks.named<org.gradle.api.tasks.testing.Test>("jvmTest") {
    exclude("**/*Measurements.class")
    // `ServerSurfaceLedgerTest` compares Field's route and `/ws` command surface against tables in
    // this Markdown page, which makes the page a test *input* Gradle cannot infer. Without this line
    // an edit to the page leaves `jvmTest` UP-TO-DATE and the ledger "passes" without running —
    // measured 2026-08-20, a stale-row edit at 02:55 was still reporting the 02:41 result. Same
    // lesson and same fix as the `publishedDocs` input on `citationGates` below.
    //
    // The Kotlin side needs no declaration: the test reads `src/jvmMain/kotlin/afield/**`, and an
    // edit there changes the compiled classpath this task already depends on.
    inputs.file("dev_docs/server_surface_inventory.md")
        .withPropertyName("serverSurfaceLedger")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // Same reason, second page. `ProjectionExamplesPageTest` recomputes every figure published by
    // `public/docs/projection_examples.md` and asserts both that the recomputed value formats to the
    // string on the page and that the sentence carrying it is still there. Both halves are inert if
    // a Markdown-only edit can leave this task UP-TO-DATE.
    inputs.file("public/docs/projection_examples.md")
        .withPropertyName("projectionExamplesPage")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // Third input, third reason, same lesson. `HeadlessPuppetBrowserTest` spawns the Electron
    // producer, which is *read from the checkout at runtime* — it is on no JVM classpath, so an
    // edit to it invalidates nothing and the only live test of the browser stack inherits an
    // UP-TO-DATE green. Measured on 2026-08-29 while deliberately breaking that file to check the
    // test could fail at all: one of five mutations reported no failures purely because the task
    // never re-ran, and reported a genuine failure the moment it was forced to. A guard that can
    // pass stale reads as evidence, which is worse than not having one.
    inputs.file("electron/browser-texture-producer.js")
        .withPropertyName("browserTextureProducer")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("electron/browser-texture-preload.js")
        .withPropertyName("browserTexturePreload")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("electron/browser-input-queue.cjs")
        .withPropertyName("browserInputQueue")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

// A known red recorded only in CI prose has been misgraded three times: once as an ordinary
// regression, once as green after its cause was fixed, and once as still expected after a different
// deliberate red landed. Keep accepted reds executable and two-sided instead. Ordinary jvmTest
// excludes only the exact committed selectors, so every unregistered failure remains a normal test
// failure. The companion task runs those selectors and ignores Gradle's raw red only long enough for
// check_expected_test_failures.py to prove that every registered test failed and that none passed or
// disappeared. The register is empty when main has no deliberately accepted failing test.
val expectedTestFailureRegistry = file("dev_docs/testing/expected_test_failures.json")
val expectedTestFailureSelectors: List<String> = try {
    val parsed = groovy.json.JsonSlurper().parse(expectedTestFailureRegistry) as Map<*, *>
    val entries = parsed["expectedFailures"] as? List<*>
        ?: throw GradleException("expected_test_failures.json needs an expectedFailures array")
    entries.mapIndexed { index, raw ->
        val entry = raw as? Map<*, *>
            ?: throw GradleException("expected-test-failure entry ${index + 1} must be an object")
        entry["test"] as? String
            ?: throw GradleException("expected-test-failure entry ${index + 1} needs a test selector")
    }
} catch (error: Exception) {
    throw GradleException("Cannot configure expected JVM test failures", error)
}

jvmTestTask.configure {
    inputs.file(expectedTestFailureRegistry)
        .withPropertyName("expectedTestFailures")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    filter {
        expectedTestFailureSelectors.forEach(::excludeTestsMatching)
    }
}

val expectedFailureTests = tasks.register<org.gradle.api.tasks.testing.Test>("expectedFailureTests") {
    group = "verification"
    description = "Runs only deliberately accepted JVM test failures for the two-sided registry check."
    dependsOn("jvmTestClasses")
    testClassesDirs = jvmTestTask.get().testClassesDirs
    classpath = jvmTestTask.get().classpath
    ignoreFailures = true
    filter {
        if (expectedTestFailureSelectors.isEmpty()) {
            includeTestsMatching("__afield_no_expected_test_failures__")
        } else {
            expectedTestFailureSelectors.forEach(::includeTestsMatching)
        }
        isFailOnNoMatchingTests = expectedTestFailureSelectors.isNotEmpty()
    }
    shouldRunAfter(jvmTestTask)
}

// Resolve `uv` to an absolute path rather than trusting PATH.
//
// Every gate that shells Python goes through here, and a bare "uv" makes all of them depend on
// the PATH of whichever process happened to start the Gradle daemon. A daemon captures its
// environment at first start and is then reused for hours, so the same commit can pass from one
// shell and fail from another with nothing but an opaque
//
//     A problem occurred starting process 'command 'uv''
//
// Measured 2026-09-25: the pre-commit guard runs `./gradlew` *with* the daemon while the nightly
// CI runs everything `--no-daemon`, so a commit that had just passed four gates by hand was
// rejected by a stale daemon whose PATH lacked `uv`. `./gradlew --stop` cleared it. That is a
// repair, not a fix — the next long-lived daemon reintroduces it.
//
// This is the `uv` instance of the hazard already recorded for `python3` (backlog #73): a build
// task may not depend on PATH order. Probe for the executable instead of remembering a location,
// because this machine has had `uv` at two different absolute paths and a run has already been
// lost to a remembered path that did not exist that night. `AFIELD_UV` overrides everything.
val resolvedUvExecutable: String = run {
    val exeName = if (osName.startsWith("Windows")) "uv.exe" else "uv"
    val candidates = sequence {
        System.getenv("AFIELD_UV")?.trim()?.takeIf { it.isNotEmpty() }?.let { yield(File(it)) }
        System.getenv("PATH").orEmpty().split(File.pathSeparator)
            .filter { it.isNotBlank() }
            .forEach { yield(File(it, exeName)) }
        yield(File("/opt/homebrew/bin", exeName))
        yield(File("/opt/homebrew/Caskroom/miniconda/base/bin", exeName))
        yield(File(System.getProperty("user.home"), ".local/bin/$exeName"))
        yield(File("/usr/local/bin", exeName))
    }
    candidates.firstOrNull { it.isFile && it.canExecute() }?.absolutePath ?: exeName
}

val rootPythonCommand = listOf(resolvedUvExecutable, "run", "--project", ".", "--frozen", "python")

val checkExpectedTestFailures = tasks.register<Exec>("checkExpectedTestFailures") {
    group = "verification"
    description = "Fails when a registered JVM test passes/disappears or an unregistered test enters the expected-failure task."
    dependsOn(expectedFailureTests)
    workingDir = rootDir
    commandLine(
        rootPythonCommand + listOf(
        "tools/check_expected_test_failures.py",
        "--registry", expectedTestFailureRegistry.absolutePath,
        "--results", layout.buildDirectory.dir("test-results/expectedFailureTests").get().asFile.absolutePath,
        "--root", rootDir.absolutePath,
        )
    )
}

// Native-gated tests against their freshly built native, refusing a skip. In plain jvmTest a machine
// without build/field-<lib> reports every such test SKIPPED (a JUnit assumption; the scan in
// tools/check_native_gated_tests.py keeps it so), and no landing runs jvmTest at all, so a red
// paint test once sat on main unnoticed. Each check<Lib>Tests builds its library first and fails
// if any selected test still skipped: where the native IS built, a skip means it did not load.
// The landing guard selects checkPaintTests for a diff under native/field-paint or
// afield/graphics/paint (tools/check_staged_generated_artifacts.py); the others are local
// (they need cmake and, once, the network). dev_docs/testing/TESTING_STRATEGY.md "Native-gated tests".
fun registerNativeGatedTests(
    name: String,
    library: String,
    buildTask: String,
    packages: List<String>,
    excludes: List<String> = emptyList(),
) = tasks.register<org.gradle.api.tasks.testing.Test>(name) {
    group = "verification"
    description = "Builds the $library native and runs ${packages.joinToString()} with no skips allowed."
    dependsOn("jvmTestClasses", buildTask)
    testClassesDirs = jvmTestTask.get().testClassesDirs
    classpath = jvmTestTask.get().classpath
    filter {
        packages.forEach { includeTestsMatching("$it.*") }
        excludes.forEach(::excludeTestsMatching)
    }
    exclude("**/*Measurements.class")
    workingDir = rootDir
    outputs.upToDateWhen { false }
    val skipped = mutableListOf<String>()
    var ran = 0
    addTestListener(object : org.gradle.api.tasks.testing.TestListener {
        override fun beforeSuite(suite: org.gradle.api.tasks.testing.TestDescriptor) {}
        override fun afterSuite(suite: org.gradle.api.tasks.testing.TestDescriptor, result: org.gradle.api.tasks.testing.TestResult) {}
        override fun beforeTest(test: org.gradle.api.tasks.testing.TestDescriptor) {}
        override fun afterTest(test: org.gradle.api.tasks.testing.TestDescriptor, result: org.gradle.api.tasks.testing.TestResult) {
            ran++
            if (result.resultType == org.gradle.api.tasks.testing.TestResult.ResultType.SKIPPED) skipped += "${test.className}.${test.name}"
        }
    })
    doLast {
        if (skipped.isNotEmpty()) throw GradleException(
            "$name: ${skipped.size} of $ran $library test(s) skipped although its native was built; " +
                "the library did not load:\n" + skipped.joinToString("\n")
        )
        logger.lifecycle("$name: $ran $library test(s) ran, none skipped")
    }
}

registerNativeGatedTests("checkPaintTests", "paint", "buildPaintNative", listOf("afield.graphics.paint"))
registerNativeGatedTests("checkPdTests", "libpd", "buildLibpdNative", listOf("afield.audio.pd"))
registerNativeGatedTests("checkCsoundTests", "Csound", "buildCsoundNative", listOf("afield.audio.csound"))
registerNativeGatedTests("checkTetgenTests", "TetGen", "buildTetgenNative", listOf("afield.geometry.mesh.tetgen"))
registerNativeGatedTests("checkLorisTests", "Loris", "buildLorisNative", listOf("afield.audio.analysis.loris"))
registerNativeGatedTests("checkPolyvectorTests", "polyvector", "buildPolyvectorNative", listOf("afield.geometry.vectorize.polyvector"))
// The benchmarks are opt-in by environment variable, so they skip on purpose.
registerNativeGatedTests(
    "checkMorseSmaleTests", "Morse-Smale", "buildMorseSmaleNative",
    listOf("afield.geometry.topology.morsesmale"), excludes = listOf("*Benchmark"),
)
registerNativeGatedTests(
    "checkPrincipalCurvesTests", "principal curves", "buildPrincipalCurvesNative",
    listOf("afield.geometry.curves.principal"), excludes = listOf("*Benchmark"),
)
// Rhino3dmLocalFilesTest reads the user's own files named by AFIELD_RHINO_3DM_FILES: opt-in.
registerNativeGatedTests(
    "checkOpenNurbsTests", "openNURBS", "buildOpenNurbsNative",
    listOf("afield.geometry.rhino"), excludes = listOf("*Rhino3dmLocalFilesTest"),
)

tasks.register<org.gradle.api.tasks.testing.Test>("jvmMeasurements") {
    group = "verification"
    description = "Runs opt-in JVM measurement fixtures excluded from the deterministic check task."
    dependsOn("jvmTestClasses")
    testClassesDirs = jvmTestTask.get().testClassesDirs
    classpath = jvmTestTask.get().classpath
    include("**/*Measurements.class")
    shouldRunAfter(jvmTestTask)
}

val citationGuardTestClasses = listOf(
    "afield.tools.docs.CitationContractTest",
    "afield.tools.docs.SmallLanguageAnatomyTest",
    "afield.geometry.path.CloseNodeCitationDriftTest",
    "afield.tools.docs.DocsGatesWiringTest",
    "afield.tools.docs.DocsFenceTreatmentTest",
    // A documentation guard like the rest: it holds dev_docs/server_surface_inventory.md to the
    // route and /ws command surface it claims to inventory, in both directions. It belongs in the
    // docs gate because a docs-only branch that edits that page must not be able to go green.
    "afield.app.server.ServerSurfaceLedgerTest",
    // The prose half of the same contract: a number written in a *sentence* on a guarded page,
    // pinned to a population derived from the code. Here for the same reason as the line above — a
    // docs-only branch that restates a count must not be able to go green without recomputing it.
    "afield.tools.docs.ProseNumeralContractTest",
    // The *arithmetic* half, added 2026-09-13. ProseNumeralContractTest pins a number to a population
    // derived from the code; this pins a number to the arithmetic the page itself claims for it — the
    // case where both operands are cited, both resolve, and the step between them is wrong. Here for
    // the same reason as its two neighbours and more strongly: it reads nothing but Markdown, across
    // the whole of dev_docs/**.md and public/docs/**.md, both declared inputs below and neither on any
    // JVM classpath. In the broad jvmTest a docs-only edit would inherit an UP-TO-DATE result and the
    // guard would serve a cached verdict about the previous text.
    "afield.tools.docs.DerivedArithmeticContractTest",
    // The claim half: a dev_docs sentence asserting that something is *impossible*, or that a cause has
    // been *ruled out*, must carry a reproducer, a citation or an explicit conjecture marker. Here
    // rather than in the broad jvmTest for the decisive reason — it reads Markdown, and citationGates
    // is the only task that declares dev_docs/**.md as an input, so it is the only one that cannot go
    // UP-TO-DATE after a Markdown-only edit. See dev_docs/impossibility_claims.md.
    "afield.tools.docs.ImpossibilityClaimContractTest",
    // The one-way boundary around `src/personal/`: Field may read private work, nothing committed may
    // depend on it. Here rather than in the broad jvmTest for the same reason as its neighbours — it
    // reads `.md` and `.edn` as well as `.kt`, because box code is committed three ways (a loose
    // sidecar, an `#afield/file-inline` string, a page fence) and a leak through the embedded copy is
    // as broken for a reader as one in the sidecar. citationGates is the only task that declares
    // published and dev Markdown as inputs, so it is the only one that cannot inherit an UP-TO-DATE
    // pass after a Markdown-only edit.
    "afield.tools.docs.PersonalBoundaryTest",
    // "Compiled is not run": which APIs a published page teaches that CI only ever type-checks. Here
    // for the same reason as the two above — it reads Markdown and transcript yaml, so it must not be
    // able to inherit an UP-TO-DATE result from an unchanged test classpath.
    "afield.tools.docs.DocumentedApiEvaluationTest",
    // One instance of that blind spot, closed rather than measured: the StackSL programs committed in
    // transcript yaml as `stack.auto` slot bindings. `gpu_state.yaml`'s stopped compiling for six days
    // when a builtin word appeared under a name it defines, because the binding is an *assignment* a
    // COMPILE_ONLY transcript type-checks and never runs. Here rather than in the broad jvmTest for the
    // usual reason — the whole population is transcript yaml, and citationGates is the only task that
    // declares `dev_docs/**/*.yaml` as an input, so it is the only one that cannot go UP-TO-DATE after
    // a transcript-only edit. The compile is pure (`afield.graphics.shader.stackAutoShaderReport`), so no GPU.
    "afield.tools.docs.TranscriptStackAutoCompileTest",
    // The guard on the guards' own inputs: every repo path the classes in this list read must be
    // covered by one of the `inputs.` declarations below. It reads build.gradle.kts and the test
    // sources, both of which already invalidate this task, so it needs no declaration of its own —
    // and it is in this list rather than in jvmTest so that it runs in the same task it audits.
    "afield.tools.docs.GateInputDeclarationTest",
    // The reference's page labels, and the property that a documentation change cannot alter the
    // completion popup. Here rather than in the broad jvmTest because it reads
    // `public/zensical.yml` and `public/docs/reference/` — a nav entry deleted, or a generated page
    // added without one, changes no Kotlin at all and must not be able to inherit an UP-TO-DATE
    // green. See dev_docs/kdoc_reference_contract.md.
    "afield.tools.docs.LanguagesCategoryTest",
)

// These tests read Markdown and JavaScript directly from the checkout. Keeping them inside the broad
// jvmTest task lets a docs-only edit inherit an UP-TO-DATE result because Gradle sees no changed test
// classpath. citationGates declares those non-classpath inputs below and is attached to `check`, so run
// the contract tests there exactly once instead of making every docs edit rerun the entire JVM suite.
jvmTestTask.configure {
    // A substantial set of ordinary tests reads published Markdown directly. Without declaring it,
    // a docs-only edit can inherit an UP-TO-DATE jvmTest result and make `check` look green without
    // re-reading the page. This deliberately prefers a slower honest check over stale evidence.
    inputs.files(fileTree("public/docs") { include("**/*.md") })
        .withPropertyName("publishedDocsReadByJvmTests")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("public/docs/assets/afield_four_graphics/00-traditional-triangle.png")
        .withPropertyName("nativeCaptureOrientationWitness")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    filter {
        citationGuardTestClasses.forEach(::excludeTestsMatching)
    }
}

val citationGates = tasks.register<org.gradle.api.tasks.testing.Test>("citationGates") {
    group = "verification"
    description = "Runs the citation-contract guards without the rest of the JVM test suite."
    dependsOn("jvmTestClasses")
    testClassesDirs = jvmTestTask.get().testClassesDirs
    classpath = jvmTestTask.get().classpath
    filter {
        citationGuardTestClasses.forEach(::includeTestsMatching)
        isFailOnNoMatchingTests = true
    }
    // Progress, one line per guard class as it starts and finishes. The task runs for minutes inside
    // every landing, and `tools/land.py status` reads these lines to say which guard it is on.
    val guardTotal = citationGuardTestClasses.size
    var guardsDone = 0
    addTestListener(object : TestListener {
        override fun beforeSuite(suite: TestDescriptor) {
            if (suite.className != null) println("citationGates: running ${suite.className!!.substringAfterLast('.')}")
        }
        override fun afterSuite(suite: TestDescriptor, result: TestResult) {
            val name = suite.className ?: return
            guardsDone++
            val seconds = (result.endTime - result.startTime) / 1000.0
            println("citationGates: [$guardsDone/$guardTotal] ${name.substringAfterLast('.')} ${result.resultType} in ${"%.1f".format(seconds)}s")
        }
        override fun beforeTest(testDescriptor: TestDescriptor) {}
        override fun afterTest(testDescriptor: TestDescriptor, result: TestResult) {}
    })
    // These guards read documentation, not just classes, so Gradle must be told: without this the
    // task is UP-TO-DATE after a pure Markdown edit and the guards "pass" without running. Measured
    // on 2026-08-19 — a deliberately planted bad fence went green until `--rerun-tasks`. A guard
    // that can pass stale is worse than no guard, because it reads as evidence.
    inputs.files(fileTree("public/docs") { include("**/*.md") })
        .withPropertyName("publishedDocs")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("public/docs_hooks.py").withPathSensitivity(PathSensitivity.RELATIVE)
    // `LanguagesCategoryTest.every committed reference page is reachable from the docs nav` reads the
    // site navigation, which is neither Kotlin nor Markdown, so nothing else here invalidates on it.
    inputs.file("public/zensical.yml").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("build.gradle.kts").withPathSensitivity(PathSensitivity.RELATIVE)
    // AgentDemoRegistrationTest uses Git ignore rules to exclude local scratch directories.
    inputs.file(".gitignore").withPathSensitivity(PathSensitivity.RELATIVE)
    // The dev_docs pages these guards read, for the same reason as the line above: the citation
    // corpus and the server-surface ledger both live under dev_docs, which is not `public/docs`.
    inputs.files(fileTree("dev_docs") { include("**/*.md") })
        .withPropertyName("guardedDevDocs")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // Committed box code, in the three forms it is committed in: a loose `<uid>_code_.kt` sidecar, an
    // `#afield/file-inline` string inside `metadata.edn`, and a program embedded in an operation
    // transcript. `PersonalBoundaryTest` reads all three looking for an import of a private package,
    // and the `**/*.md` trees above do not cover any of them — which `GateInputDeclarationTest`
    // caught on the commit that added that guard, naming all five paths. Without these the task goes
    // UP-TO-DATE after an edit to a bundle's box code and serves its previous verdict as fresh.
    // One `include` per pattern, not the multi-argument form: `GateInputDeclarationTest` parses these
    // declarations out of this file's *text* with `include\("([^"]+)"\)`, which requires the closing
    // paren after the first string. `include("a", "b")` is therefore invisible to it — a declaration
    // Gradle honours and the guard cannot see. It fails in the safe direction (a spurious "undeclared"
    // rather than a spurious pass) and it cost a commit to find, so match the idiom: every other
    // fileTree in this block is single-argument too.
    //
    // `.patch`/`.diff` are here for `PersonalBoundaryTest` too, though they are not box code: a patch
    // quotes the body of the files it changes, so it can carry private source outright, and agents
    // leave them under `dev_docs/agents/`. A diff arriving there must not inherit a previous verdict.
    inputs.files(fileTree("dev_docs") {
        include("**/*.kt")
        include("**/*.edn")
        include("**/*.yaml")
        include("**/*.patch")
        include("**/*.diff")
    })
        .withPropertyName("guardedDevDocsBoxCode")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("public/docs") {
        include("**/*.kt")
        include("**/*.edn")
        include("**/*.yaml")
        include("**/*.patch")
        include("**/*.diff")
    })
        .withPropertyName("guardedPublishedBoxCode")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("templates") {
        include("**/*.kt")
        include("**/*.edn")
        include("**/*.patch")
        include("**/*.diff")
    })
        .withPropertyName("guardedTemplateBoxCode")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // The fast lane's public sources are on no classpath this task sees, and `PersonalBoundaryTest`
    // scans them: a public fast test compiles against the personal layer, so it is where an import of
    // a private package would first slip through.
    inputs.files(fileTree("src/jvmFastTest") {
        include("**/*.kt")
    })
        .withPropertyName("guardedFastTestSources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("dev_docs/agents/transcript_layout_exceptions.yaml")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // The non-Kotlin, non-Markdown *code* these guards scrape. Same lesson as the two blocks above,
    // one step further out: a Kotlin edit invalidates this task through the test classpath and a
    // Markdown edit through the file trees, but a change to a source file in a language that is on
    // no JVM classpath invalidates nothing at all.
    //
    // Measured 2026-08-27, before these lines existed: planting a sixth
    // `static let … = "head: …"` span in `native/field-visionos/Field4Vision/Pose/PoseLatency.swift`
    // — the population `ProseNumeralContractTest`'s `visionPoseDeviceSpans` derives, and the number
    // `public/docs/vision.md` publishes — left `citationGates` reporting
    // `> Task :citationGates UP-TO-DATE` and `BUILD SUCCESSFUL in 924ms`. The gate did not re-run at
    // all, so its green was a cached verdict about the previous contents of a file it exists to read.
    // With the declaration below the same edit re-runs the task and it fails on the count.
    inputs.files(fileTree("native") { include("**/*.swift") })
        .withPropertyName("guardedNativeSources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // `CitationContractTest.theInputThatRulesOutTheGradleMarkerIsReallyInThisRepo` asserts on the
    // shape of this in-repo Gradle subproject — its own settings.gradle.kts, and no `.git` of its
    // own — because that shape is the premise behind `CitationGuard.isForeignCheckout` not treating
    // it as a nested checkout. It acquiring a `.git` must not be able to pass stale.
    inputs.files(fileTree("tools/code-use-semantic-sidecar") {
        include("settings.gradle.kts")
        include("src/main/kotlin/**")
    })
        .withPropertyName("guardedSidecarSubproject")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // `CitationContractTest.noGuardedPageCitesIntoASubmoduleByAnAbbreviatedPath` reads the submodule
    // list out of this file and fails when it is empty, so adding or removing a submodule changes
    // what that guard checks.
    inputs.file(".gitmodules").withPathSensitivity(PathSensitivity.RELATIVE)
    // Python reproducers. `ImpossibilityClaimGuard.validateReproducer` accepts a `tools/**.py`
    // path as evidence for a dev_docs impossibility claim and opens it to check it defines
    // something runnable, so a tool losing its `def` silently un-substantiates a published claim.
    //
    // Found by `GateInputDeclarationTest` rather than by hand — the fourth instance of this bug on
    // this branch and the first nobody had to notice. It was hidden for one run by a lenient
    // "this directory contains a declared tree" branch in that class, which counted `tools` as
    // covered because `tools/code-use-semantic-sidecar` sits underneath it. A partly-declared
    // parent is not a declared input.
    //
    // The `exclude` is not tidiness, it is what keeps this declaration legal. `tools` also holds
    // in-repo Gradle subprojects, and `:tools:imaging-bench` and `:tools:linalg-bench` write
    // generated sources and classes into `tools/*/build`. Declaring the tree without the exclude
    // makes `tools` an input location that overlaps those outputs, and Gradle fails
    // `:citationGates` with one "uses this output ... without declaring an explicit or implicit
    // dependency" validation problem per producing task — three on 2026-08-27 when the tree was
    // widened, five by 2026-09-01 as `linalg-bench` grew tasks, and one more for every such task
    // anyone adds under `tools` in future. It is a build-graph defect rather than a citation
    // failure, and it made `check` red on `main` for five days.
    //
    // Measured 2026-09-01 rather than argued: the same minimal graph
    // (`citationGates :tools:imaging-bench:compileKotlin :tools:linalg-bench:compileKotlin
    // --rerun-tasks`) reports 5 validation problems without this exclude and 0 with it.
    //
    // Excluding build output loses no coverage — `ImpossibilityClaimGuard.validateReproducer`
    // accepts committed `tools/**.py` reproducers, never a generated one. And it is only safe to
    // write because `GateInputDeclarationTest.coverage()` now parses excludes too; until it did,
    // this line would have narrowed the real declaration while the model that certifies these
    // declarations went on calling the narrowed paths covered.
    inputs.files(fileTree("tools") { include("**/*.py"); exclude("**/build/**") })
        .withPropertyName("guardedReproducerTools")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // The agent transcript corpus. It lives under `dev_docs` but it is yaml, so the `**/*.md` tree
    // above does not see it — and it is the whole population `DocumentedApiEvaluationTest` measures.
    inputs.files(fileTree("dev_docs/agents/transcripts") { include("**/*.yaml") })
        .withPropertyName("guardedTranscriptCorpus")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

// The generated-artifact guards above all answer "is this committed file still what its generator
// produces". This one answers the question underneath them: did running the tests *write into the
// repository at all*.
//
// That bug has now shipped three times, each time in a different class, each time found by a human
// noticing a dirty `git status` and fixed one test at a time:
//
//   1. Relative-path proof writes — `File("sparkline-proof")`, `File("chebyshev-proof.svg")` —
//      which resolved against whatever tree the suite happened to run in, so junk accumulated in
//      the checkout and in every nightly agent worktree on every run. Fixed by `proofDir()`; its
//      KDoc in src/jvmTest/kotlin/afield/tools/docs/TestProofDir.kt is the record.
//   2. `ArraySparklineVisualizerTest`, the same thing again in a class the first fix did not touch.
//   3. `ValueVisualizerDocCaptureTest` and `VectorAlgebraDocCaptureTest`, which wrote their
//      docs-capture PNGs straight into `public/docs/assets/…` on every single `./gradlew jvmTest`.
//      Fixed on 2026-09-04 by `docsAssetDir()`, alongside the two figures the primary checkout had
//      been carrying as unstaged modifications for who knows how long.
//
// A tree diff rather than a scan of the test sources, deliberately. It does not care how a test
// names its destination, so `File(root, computeName())` and a path assembled at runtime are caught
// exactly as well as a string literal — and a static scan demonstrably cannot do that here:
// `GateInputDeclarationTest` counts non-literal `File(root, x)` sites precisely because it cannot
// see through them.
//
// It reads mtimes as well as `git status`, because content diffs are only half of it. Before the
// 2026-09-04 fix all five `public/docs/assets/vector_algebra` PNGs were rewritten on every run and
// only two differed in bytes; the other three unconditional writes into committed paths were
// invisible to `git status`, and would have stayed invisible for exactly as long as that renderer
// stayed deterministic. The defect is the write, not the diff it sometimes produces.
//
// Wired onto every `Test` task rather than onto `check`: the command that has to fail is the one
// people actually type, `./gradlew jvmTest`. `finalizedBy` so a failing test cannot skip the guard
// — the 2026-08-12 lesson recorded further down this file, where a red :jvmTest left three gates
// unexecuted. Regeneration is a real need, so the check honours an explicit opt-in variable
// (AFIELD_DOCS_ASSETS=1, FIELD_CITATIONS_WRITE=1, AFIELD_PROOF_DIR=…) but only for the paths that
// variable is registered to rewrite; an unregistered one fails, which is the safe direction.
val testTreeWriteBaselineFile = layout.buildDirectory.file("test-tree-writes/baseline.json")
val testTreeWriteRanDir = layout.buildDirectory.dir("test-tree-writes/ran")

val recordTestTreeBaseline = tasks.register<Exec>("recordTestTreeBaseline") {
    group = "verification"
    description = "Snapshots the Git working tree before any test task runs. Paired with checkTestTreeWrites; not useful alone."
    workingDir = rootDir
    commandLine(rootPythonCommand + listOf(
        "tools/check_test_tree_writes.py",
        "--root", rootDir.absolutePath,
        "--snapshot", testTreeWriteBaselineFile.get().asFile.absolutePath,
        "--ran-dir", testTreeWriteRanDir.get().asFile.absolutePath,
    ))
    // A regeneration run (`merge_regen.py`) puts JavaExec rewriters such as
    // checkCompletionCorpusFixtures in the same invocation as citationGates. Snapshotting before
    // they run charged their intended rewrites (182 corpus files) to the first test task's guard.
    // Only Test tasks are guarded, so baselining after every scheduled JavaExec loses nothing.
    mustRunAfter(tasks.withType<JavaExec>())
}

val checkTestTreeWrites = tasks.register<Exec>("checkTestTreeWrites") {
    group = "verification"
    description = "Fails when a test task wrote into the Git working tree — a new file, a modified committed file, or a committed file rewritten with identical bytes. Fix by rendering into a temp directory (proofDir/docsAssetDir)."
    dependsOn(recordTestTreeBaseline)
    workingDir = rootDir
    // Some of the committed-artifact rewrites tests offer are gated on a system property rather
    // than an environment variable (`-Dafield.rectsl.headingfigure=write` and five siblings). The
    // check runs in its own process and cannot see them, so forward the same `afield.` namespace
    // the test workers get above — otherwise a documented regeneration recipe fails this guard.
    val forwardedProperties = System.getProperties()
        .map { (key, value) -> key.toString() to value.toString() }
        .filter { (name, _) -> name.startsWith("afield.") }
        .sortedBy { it.first }
        .flatMap { (name, value) -> listOf("--property", "$name=$value") }
    commandLine(
        rootPythonCommand + listOf(
            "tools/check_test_tree_writes.py",
            "--root", rootDir.absolutePath,
            "--check", testTreeWriteBaselineFile.get().asFile.absolutePath,
            "--ran-dir", testTreeWriteRanDir.get().asFile.absolutePath,
        ) + forwardedProperties
    )
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    dependsOn(recordTestTreeBaseline)
    finalizedBy(checkTestTreeWrites)
    // `doFirst`, not `doLast`: the marker records that this task *started*, which is what makes the
    // difference between "the tests ran and wrote nothing" and "no test ran, so the green is about
    // nothing". A failing test still ran, and may still have written, so its marker has to exist.
    // An UP-TO-DATE task executes neither hook, and correctly leaves no marker.
    val ranMarker = testTreeWriteRanDir.map { it.file(name) }
    doFirst {
        val marker = ranMarker.get().asFile
        marker.parentFile.mkdirs()
        marker.writeText("")
    }
}

tasks.named("compileKotlinJvm") {
    dependsOn(generateLinalgBuildProfile)
}

// A full Kratos parameter study is several hundred container solves — a nightly experiment, not a
// smoke, so it gets a task rather than a catalog entry. `kratos.study.parameter-sweep` is the
// catalog-sized version of the same code path. Pass arguments through -Pkratos:
//   ./gradlew runKratosStudy -Pkratos="--grid 11 11 --budget 40 --out build/kratos-studies"
//   ./gradlew runKratosStudy -Pkratos="--explore"
tasks.register<JavaExec>("runKratosStudy") {
    group = "verification"
    description = "Sweeps the Kratos thermal design space against a real worker and writes the landscape and convergence figures. -Pkratos=\"…\" passes arguments."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.simulation.kratos.KratosStudyRun")
    jvmArgs(vectorizationJvmArgs)
    args((project.findProperty("kratos") as String? ?: "").split(" ").filter { it.isNotBlank() })
}

// An overnight creature evolution: exploration runs, then refinements of the best champions, saved
// after every run to <dir>/marathon.json and resumable. Any MarathonPlan field passes as --name value:
//   ./gradlew runCreatureMarathon -Pmarathon="--dir field-user-dir/creature_marathon/run1 --threads 10"
tasks.register<JavaExec>("runCreatureMarathon") {
    group = "application"
    description = "Evolves creatures for hours and saves every champion to a resumable marathon.json. -Pmarathon=\"--dir <folder> …\" passes arguments."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.simulation.creatures.CreatureMarathonRun")
    jvmArgs(vectorizationJvmArgs)
    args((project.findProperty("marathon") as String? ?: "").split(" ").filter { it.isNotBlank() })
}

tasks.register<JavaExec>("runSkinningEvidence") {
    group = "verification"
    description = "Regenerates the rigged glTF fixture, measures skeletal skinning against it, and writes the deformation frames under dev_docs/agents/evidence/skinning."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.graphics.scene.SkinningEvidence")
    jvmArgs(vectorizationJvmArgs)
}

tasks.register<JavaExec>("runGpuSkinningEvidence") {
    group = "verification"
    description = "Renders GPU-skinned characters and a 64-instance crowd through the real Vulkan renderer, differences each pose against the CPU-skinned frame, and writes the PNGs under dev_docs/agents/evidence/gpu_skinning."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.graphics.scene.GpuSkinningEvidence")
    jvmArgs(requiredRunJvmArgs())
}

tasks.register<JavaExec>("runGpuSkinningSmoke") {
    group = "verification"
    description = "Runs the GPU-vertex-skinning parity smoke (afield.examples.four.GpuSkinningSmoke) directly: the same entrypoint as `tools/run_field_tests.py --id four.gpu-skinning.smoke`, but without needing a Field server. Opens a window, so it needs an awake display."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.four.GpuSkinningSmoke")
    // requiredRunJvmArgs(), not vectorizationJvmArgs: this opens a GLFW window, and GLFW on macOS
    // refuses to initialise without -XstartOnFirstThread, which only that list carries.
    jvmArgs(requiredRunJvmArgs())
}

tasks.register<JavaExec>("runTrackingResonatorResynthesisExample") {
    group = "application"
    description = "Analyzes a WAV file with TrackingResonatorBank and writes three additive-resynthesis WAV variants."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.audio.TrackingResonatorResynthesisExampleKt")
    jvmArgs(vectorizationJvmArgs)
}

tasks.register<JavaExec>("runDocsPanelCodeLinksSmokeTest") {
    group = "verification"
    description = "Exercises the documentation-panel code-link backend (KDoc linkification + source-card resolution) against the real Kotlin source index."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.DocsPanelCodeLinksSmokeTest")
    jvmArgs(vectorizationJvmArgs)
}

// The evidence behind public/docs/aiFeatures.md's "Give the AI a tool of your own": the literal tool
// schemas AgentToolExtensions.describe() emits for the example tool set, the literal function-call
// output, and the literal PNG the bridge hands the model. No API key and no model — execute() is the
// production path and takes a name and a JSON string.
//
// With an output directory it writes; with none it drift-checks the committed copies from a temp dir,
// which is the mode the ai.tool-extensions.demo FIELD_TEST uses so that a check never writes a
// committed asset. Deliberately not wired into `check`: it reads a 5.4 MB GLB through Assimp.
tasks.register<JavaExec>("runAgentToolDemo") {
    group = "documentation"
    description = "Rewrites public/docs/assets/ai_tool_demo/ — the committed schema, result JSON and rendered image behind the aiFeatures.md tool-authoring section."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.AgentToolDemoEvidence")
    jvmArgs(vectorizationJvmArgs)
    args(file("public/docs/assets/ai_tool_demo").absolutePath)
}

tasks.register<JavaExec>("generateCodebaseReference") {
    group = "documentation"
    description = "Regenerates the committed codebase reference (public/docs/reference/) from the KDoc in the package roots StdlibReferenceGenerator.SOURCE_ROOTS names. Pass -Pout=<dir> to write elsewhere; with no output dir the generator drift-checks the committed pages instead."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.StdlibReferenceGenerator")
    val out = (project.findProperty("out") as String?) ?: "public/docs/reference"
    args(file(out).absolutePath)
}

tasks.register<JavaExec>("checkCodebaseReference") {
    group = "verification"
    description = "Fails if public/docs/reference/ is not what the current KDoc produces. Same drift guard as the docs.codebase-reference.generate FIELD_TEST, without needing a Field server."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.StdlibReferenceGenerator")
}

// public/docs/reference/ and dev_docs/kdoc_worklist.md are generated from the KDoc in the packages
// StdlibReferenceGenerator.SOURCE_ROOTS names — seventeen of them as of 2026-09-11, not the two this
// comment used to claim — so *any* edit to a summary in any of them can put the pages
// out of date, and the pages are published. `tools/check_staged_generated_artifacts.py` reads that
// same list out of the generator rather than keeping its own copy; the copy it used to keep named
// two roots and so was blind to 232 of the generator's 402 tracked input files. Wiring the
// byte-exact guard into `check` means the
// staleness is caught by an ordinary build rather than only by the docs.codebase-reference.generate
// FIELD_TEST, which needs the test catalog to be run. Fix a failure with:
//   ./gradlew generateCodebaseReference
// A KDoc block that the extractor cannot attach to the declaration below it is *not* caught by the
// byte-exact guard above: the generated page stays well-formed, it just carries the wrong prose (or
// none at all), because the extractor slides an unattachable block onto whatever declaration parses
// next. That shipped a wrong row on 2026-07-26. Fix a failure by moving the block — see
// dev_docs/kdoc_reference_contract.md.
tasks.register<JavaExec>("checkKDocAttachment") {
    group = "verification"
    description = "Fails if a KDoc block in src/ does not attach to the declaration it sits above — the silent failure that publishes one symbol's prose under another's name. Pass --args=--verbose to list the known-benign sites too."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.KDocAttachmentGuard")
}

// Rendering a source *file* as a docs page needs a fact neither of the guards above establishes: that
// the file can be cut into spans losslessly. A page that lifts KDoc into prose and numbers its code
// fences from real source lines is only honest if the partition it came from accounts for every line —
// lose three and every fence below them is numbered wrong, on a well-formed page, with nothing to
// notice it. This checks the tiling over the whole repository, and pins the count of lines the cutter
// cannot attribute to anything named. See KotlinSourcePartition for the invariants.
tasks.register<JavaExec>("checkSourcePartition") {
    group = "verification"
    description = "Fails if a Kotlin file in src/ cannot be cut into spans losslessly — the invariant a source-rendering docs page depends on. Pass --args=--verbose for the per-file and per-shape breakdowns."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.SourcePartitionGuard")
}

// The source pages themselves: KDoc as prose, declarations as headings, bodies in fences numbered
// from their real lines. Unlike every other generated artifact here these are NOT committed — a
// source mirror changes whenever any line of its source changes, so committing it would double every
// diff in the repository and make each source commit require a regeneration step. They are built
// into the docs tree by tools/build_zensical_docs.py instead, and the citation links degrade to plain
// chips when they are absent. checkSourcePages is the guard that matters: it parses the fences back
// out of the emitted markdown and asserts each is verbatim source at the line it claims, which is the
// only property that makes a numbered fence honest.
//
// Declared inputs and output make it up-to-date when nothing it reads has changed, and cacheable, so a
// fresh worktree on an already-built commit takes the pages from the shared build cache instead of
// rendering all of them. It reads every .kt under src/ (a citation is resolved by basename anywhere
// there) and the citations in public/docs; build_zensical_docs.py copies build/source-pages into the
// docs tree rather than pointing this task at the tree it wipes on every build.
tasks.register<JavaExec>("generateSourcePages") {
    group = "documentation"
    description = "Renders the reference packages and every cited source file as docs pages into build/source-pages."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.SourcePageGenerator")
    val outDir = layout.buildDirectory.dir("source-pages")
    inputs.files(fileTree("src") { include("**/*.kt") })
        .withPropertyName("kotlinSources").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("public/docs") { include("**/*.md") })
        .withPropertyName("docsProse").withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(outDir).withPropertyName("pages")
    outputs.cacheIf { true }
    doFirst { outDir.get().asFile.deleteRecursively() }
    // No output argument: the generator defaults to <repo>/build/source-pages, and an absolute path
    // here would be an input that differs per worktree, so no worktree could hit another's cache entry.
}

tasks.register<JavaExec>("checkSourcePages") {
    group = "verification"
    description = "Fails if any source page's code fence is not verbatim source at the line its linenums claims. Writes nothing."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.SourcePageGenerator")
    args("--check")
}

// `public/docs/assets/agent_transcripts/` is generated from the transcript yaml in
// `dev_docs/agents/transcripts/` and is *committed*: the welcome screen's starting points, the docs
// gallery and the search index all read it. AgentTranscriptMaterializer already drift-checks it —
// materialize to a temp dir, compare against the committed bundle — but until now that guard ran
// only inside the FIELD_TEST catalog, which means only when somebody chose to run
// `tools/run_field_tests.py`. The result was the same failure three nights running: a transcript
// edited, the bundle not regenerated, and nothing in the build anyone actually runs to say so. The
// symptom got fixed each time; this is the structural half. Fix a failure by regenerating:
//   python3 tools/run_field_tests.py --id examples.agent-transcripts.materialize   # to verify
//   ./gradlew regenerateAgentTranscriptStartingPoints                              # to fix
// It materializes into a temp directory, so a `check` run never writes a committed asset — the
// "tests: no committed writes" invariant. Measured at ~25s on this machine.
tasks.register<JavaExec>("checkAgentTranscripts") {
    group = "verification"
    description = "Fails if public/docs/assets/agent_transcripts/ is not what the transcript yaml produces. Same drift guard as the examples.agent-transcripts.materialize FIELD_TEST, wired into check."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.AgentTranscriptMaterializer")
    // As in runPersonalLayerSmokeTest: -XX:+EnableJVMCI, which arrives inside requiredRunJvmArgs,
    // is experimental on the default toolchain and has to be unlocked first. The rest of those args
    // matter because materializing a transcript builds real boxes: the add-opens are what let a
    // KotlinInterface2 be constructed at all.
    jvmArgs("-XX:+UnlockExperimentalVMOptions")
    jvmArgs(requiredRunJvmArgs())
}

// Box code as published has to compile, and has to avoid the idioms agents keep copying from it
// (dev_docs/agents/BOX_CODE_REVISION_PASS.md). Both read AFIELD_GUARD_CHANGED_PATHS_FILE, which
// tools/check_staged_generated_artifacts.py writes, so a landing checks only what it changed; run
// by hand with neither, they cover the whole corpus (the compile takes as long as the smoke sweep).
tasks.register<JavaExec>("checkBoxCodeCompiles") {
    group = "verification"
    description = "Compiles, without evaluating, every box of the changed agent transcripts (all of them when no change list is given)."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.BoxCodeCompileGuard")
    jvmArgs("-XX:+UnlockExperimentalVMOptions")
    jvmArgs(requiredRunJvmArgs())
}

tasks.register<JavaExec>("formatBoxCode") {
    group = "formatting"
    description = "Formats box code in transcripts (or the given files) with the editor's formatter, in place; --check only reports."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.BoxCodeFormat")
    workingDir = rootDir
    jvmArgs("-XX:+UnlockExperimentalVMOptions")
    jvmArgs(requiredRunJvmArgs())
}

tasks.register<JavaExec>("boxImportCensus") {
    group = "reporting"
    description = "Reports what every published box's imports are for, and which packages could join the box intro; changes no box."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.BoxImportCensus")
    workingDir = rootDir
    jvmArgs("-XX:+UnlockExperimentalVMOptions")
    jvmArgs(requiredRunJvmArgs())
}

// Box code and docs fences are formatted by formatBoxCode; this fails when a touched file is not, so the
// formatting cannot drift again after the 2026-10-31 reformat. Scoped by AFIELD_GUARD_CHANGED_PATHS_FILE
// like checkBoxIdioms; unscoped it checks every corpus. Fix with ./gradlew formatBoxCode --args="--all".
tasks.register<JavaExec>("checkBoxCodeFormat") {
    group = "verification"
    description = "Fails if a changed transcript, *_code_.kt sidecar or public/docs page is not formatted as formatBoxCode would format it."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.BoxCodeFormat")
    workingDir = rootDir
    args("--guard", "--check")
    jvmArgs("-XX:+UnlockExperimentalVMOptions")
    jvmArgs(requiredRunJvmArgs())
}

tasks.register<Exec>("checkBoxIdioms") {
    group = "verification"
    description = "Flags redundant renderer lookups, bindPushConstant calls, Box.context lookups and spaced //%- markers in the changed box code (tools/check_box_idioms.py)."
    workingDir = rootDir
    commandLine("uv", "run", "--project", ".", "--group", "backdoor", "--frozen", "python", "tools/check_box_idioms.py")
}

// The *other* half of the same artifact, and the half nothing checked until 2026-08-06:
// `public/docs/agent_transcripts.md` is the published, hand-written index of the same corpus, and it
// had drifted to 28 entries for 52 transcripts while its opening paragraph claimed that "every one of
// them is exercised end-to-end in CI". The generated bundle above stayed current for months precisely
// because a guard watched it; the prose beside it did not. This is that guard for the prose. It is not
// a regeneration task on purpose — the entries quote the number a box prints and why it matters, which
// no generator over the op-verb yaml can write — so a failure is fixed by writing a paragraph. Reads
// text only: no boxes, no runloop, no GPU, so it costs a fraction of checkAgentTranscripts.
tasks.register<JavaExec>("checkAgentTranscriptIndex") {
    group = "verification"
    description = "Fails if public/docs/agent_transcripts.md is not a true index of dev_docs/agents/transcripts/ — a missing or orphaned entry, a dead starting-point link, or a CI claim that does not match DemoTranscriptExecSmokeTest's classification."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.AgentTranscriptIndexGuard")
}

tasks.register<JavaExec>("checkAgentTranscriptLayouts") {
    group = "verification"
    description = "Fails when OperationTranscript create frames are invisible, off the positive canvas, or unusually large without a reviewed per-box exception."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.AgentTranscriptLayoutGuard")
}

tasks.register<JavaExec>("checkBoxOutputChannels") {
    group = "verification"
    description = "Fails when one box writes two figures to the same output channel — display(channel, …) replaces rather than appends, so the first figure is never seen."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.BoxOutputChannelGuard")
}

tasks.register<JavaExec>("checkCompletionCorpusFixtures") {
    group = "verification"
    description = "Fails if tools/completion-corpus/boxes no longer matches the transcript and template corpus after real macro expansion."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.runtime.completion.CompletionCorpusHarvest")
    jvmArgs("-XX:+UnlockExperimentalVMOptions")
    jvmArgs(requiredRunJvmArgs())
}

tasks.register<JavaExec>("regenerateAgentTranscriptStartingPoints") {
    group = "documentation"
    description = "Rewrites the committed public/docs/assets/agent_transcripts/ bundle from dev_docs/agents/transcripts/*.yaml — the fix for a checkAgentTranscripts failure."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.AgentTranscriptMaterializer")
    jvmArgs("-XX:+UnlockExperimentalVMOptions")
    jvmArgs(requiredRunJvmArgs())
    args(file("public/docs/assets/agent_transcripts").absolutePath)
}

// Loadable documents under dev_docs/agents/demos keep large properties both inline in metadata.edn
// and in loose sidecar files. Field prefers the loose file, so editing one makes the live demo look
// correct while the canonical portable document silently stays stale. Check every pair byte-for-byte;
// regenerate through SavingContext's EDN codec rather than hand-editing the serialized document.
// The comparison is on decoded values, which is blind to spelling — the EDN parser accepts \uXXXX
// and the printer only ever writes the character — so the guard also requires each metadata.edn to
// be byte-for-byte what the codec produces. Without that, a hand-authored document passes the guard
// yet comes back modified from every regenerate, in every branch.
tasks.register<JavaExec>("checkAgentDemos") {
    group = "verification"
    description = "Fails when an authored document's metadata.edn inline fallback (dev_docs/agents/demos, and documents directly under public/docs/assets, templates and tools/presentation/example) differs from its loose sidecar file, or when metadata.edn is not byte-for-byte what Field's EDN codec writes."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.AgentDemoDriftGuard")
}

// Regenerating writes metadata.edn for every document it visits, and re-encoding is not always
// byte-identical to what is committed: logging_layer was hand-authored with \uXXXX escapes that the
// codec re-emits as literal characters, so until 2026-09-14 adding one demo came back with an
// unrelated file modified — an add/add conflict waiting for two branches that each add a demo.
// The committed corpus is now all in the codec's own form, so a full run is a no-op on a clean
// tree; -Ponly=<name>[,<name>] narrows it further, to the document(s) actually being worked on.
tasks.register<JavaExec>("regenerateAgentDemos") {
    group = "documentation"
    description = "Refreshes the inline fallbacks in every document checkAgentDemos covers from their loose files through Field's EDN codec. Pass -Ponly=<document>[,<document>] (a directory name or a path) to touch only those documents."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.tools.docs.AgentDemoDriftGuard")
    args("--write")
    (project.findProperty("only") as String?)?.takeIf { it.isNotBlank() }?.let { args("--only", it) }
}

// Field's automation substrate has Python tests, and until 2026-07-30 nothing ran them. The three
// tools/test_*.py suites pin the shared run_field_tests.py backdoor argument emitter, the
// docs-capture freshness classifier and the smoke runner's worktree-scoped JVM reaper — all of it
// code that every nightly run and every docs build goes through — yet they were referenced by no
// Gradle task, no FIELD_TEST and no CI entrypoint, so they only ever executed when a human typed
// `python -m unittest`. tools/run_python_tests.py globs them (a new tools/test_*.py is wired in by
// existing), runs them, prints each suite's pass count and exits non-zero if any test fails or any
// suite cannot be imported. No inputs are declared on purpose: the whole thing takes well under a
// second, and a "cached" verification task is worth less than the second it saves.
// Through `uv`, not bare `python3`, and that is the whole point. `Exec` inherits the PATH of
// whatever shell started Gradle, and on macOS `/usr/bin/python3` is 3.9.6 while this project
// declares `requires-python = ">=3.12"`. So the same commit graded green from a login shell
// (which resolves a 3.11+ python first) and red from a non-interactive one, and the red arrived
// as five `asyncio.Condition()` setUp errors from March plus one unloadable module — six failures
// that look like a regression in the code under test and are not. `uv run --project .` resolves
// the interpreter from pyproject.toml instead of from the ambient PATH, which is how every other
// Python entry point in this repo is invoked (see the two fieldAudio* gates below), and
// run_python_tests.py carries the matching floor check for anyone who runs it by hand.
// And `--group backdoor`, which is equally load-bearing: three of these suites need `pillow`,
// `pyyaml` and `websockets`, and all three live in the `backdoor`/`docs` dependency groups rather
// than in the base `dependencies`. Without the flag `uv` builds a base-only `.venv` and the suites
// report a missing PIL as three test *errors* — a dependency-declaration problem wearing the
// costume of a code defect. 2026-08-21 verified this gate against an already-populated `.venv` and
// so could not see it; 2026-08-22's fresh worktree created the venv with this task and did.
val checkRefactorEngine = tasks.register<Exec>("checkRefactorEngine") {
    group = "verification"
    description = "Tests and builds the standalone source-migration parser before the Python container/transaction integration tests."
    workingDir = rootDir
    val wrapper = if (osName.startsWith("Windows")) listOf("cmd", "/c", "gradlew.bat") else listOf("./gradlew")
    commandLine(wrapper + listOf("--no-daemon", "--console=plain", "-p", "tools/refactor-engine", "test", "installDist"))
}

tasks.register<Exec>("checkDocsPublications") {
    group = "verification"
    description = "Checks captured docs against their sources and accounts for every supported publication recipe, without launching Field."
    workingDir = rootDir
    commandLine("uv", "run", "--project", ".", "--group", "backdoor", "--frozen", "python", "tools/docs_publications.py", "check")
}

// Two file-only landing guards (no JVM, under a second each), added 2026-11-06 after a transcript
// and a docs figure each needed a follow-up commit once they had landed. See
// dev_docs/testing/LANDING_ASSET_GUARDS.md.
tasks.register<Exec>("checkTranscriptRegistration") {
    group = "verification"
    description = "Fails when a top-level dev_docs/agents/transcripts/*.yaml has no public/docs/agent_transcripts.md entry or no DemoTranscriptExecSmokeTest classification, naming the line to add."
    workingDir = rootDir
    commandLine("uv", "run", "--project", ".", "--group", "backdoor", "--frozen", "python", "tools/check_transcript_registration.py")
}

tasks.register<Exec>("checkDocAssetBudget") {
    group = "verification"
    description = "Fails when a tracked public/docs/assets PNG exceeds 2 MiB or 3840x2160, a video exceeds 4 MiB, or a published box output (web_publications/*/outputs/*.html) exceeds 4 MiB, outside dev_docs/testing/doc_asset_budget_exceptions.json (enforced both ways)."
    workingDir = rootDir
    commandLine("uv", "run", "--project", ".", "--group", "backdoor", "--frozen", "python", "tools/check_doc_assets.py", "--budget-only")
}

tasks.register<Exec>("checkPythonTools") {
    dependsOn(checkRefactorEngine)
    group = "verification"
    description = "Runs the tools/test_*.py unittest suites — the backdoor argument emitter, the docs-capture freshness classifier and the worktree-scoped JVM reaper — and prints each suite's pass count."
    workingDir = rootDir
    commandLine("uv", "run", "--project", ".", "--group", "backdoor", "--frozen", "python", "tools/run_python_tests.py")
}

// The Analysis-API completion sidecar is Field's default completion backend, but it is a standalone
// Gradle build (`tools/code-use-semantic-sidecar/settings.gradle.kts`). Consequently none of the root
// Kotlin compile tasks sees its source or warnings. Keep the builds separate, while giving warning
// audits one entry point that cannot silently reuse an incremental sidecar compile: the nested build
// always receives --rerun-tasks. Invoke the aggregate itself with --rerun-tasks so the three root
// source-set compiles are forced as well:
//   ./gradlew --no-daemon --rerun-tasks warningGates
val completionSidecarCompileForWarnings = tasks.register<Exec>("completionSidecarCompileForWarnings") {
    group = "verification"
    description = "Force-compiles the standalone default completion backend so its warnings enter the warning audit."
    workingDir = rootDir
    val wrapper = if (osName.startsWith("Windows")) {
        listOf("cmd", "/c", "gradlew.bat")
    } else {
        listOf("./gradlew")
    }
    commandLine(
        wrapper + listOf(
            "--no-daemon",
            "--console=plain",
            "-p", "tools/code-use-semantic-sidecar",
            "compileKotlin",
            "--rerun-tasks",
        )
    )
}

val warningCompileTasks = listOf(
    "compileKotlinJvm",
    "compileKotlinJs",
    "compileTestKotlinJvm",
)

completionSidecarCompileForWarnings.configure {
    mustRunAfter(warningCompileTasks)
}

tasks.register("warningGates") {
    group = "verification"
    description = "Force-compiles Field and its standalone default completion backend for a source warning audit."
    dependsOn(warningCompileTasks)
    dependsOn(completionSidecarCompileForWarnings)
    doFirst {
        println(
            "warningGates scope: Kotlin source sets only (JVM, JS, JVM tests, completion sidecar). " +
                "Gradle caches Kotlin DSL compilation independently of --rerun-tasks, so this command " +
                "does not certify build.gradle.kts compiler warnings."
        )
    }
}

// Field Audio is a pinned companion service, not part of Field's build-time dependency graph.
// These tasks are intentionally absent from `check`: a normal Field clone can compile, test and
// build the public docs from the committed contract snapshot without initializing the private
// submodule or installing its Python workers. Invoke one of these tasks only when changing the
// integration boundary.
val fieldAudioDirectory = layout.projectDirectory.dir("services/field-audio-ai")
val fieldAudioPyproject = fieldAudioDirectory.file("pyproject.toml")

fun Exec.requireFieldAudioCheckout() {
    doFirst {
        if (!fieldAudioPyproject.asFile.isFile) {
            throw GradleException(
                "Field Audio checkout is absent. Run: git submodule update --init services/field-audio-ai"
            )
        }
    }
}

tasks.register<Exec>("fieldAudioCoreTest") {
    group = "verification"
    description = "Runs the companion service's lightweight core tests; no worker or model download."
    workingDir = fieldAudioDirectory.asFile
    commandLine("uv", "run", "--frozen", "--extra", "dev", "pytest")
    environment("UV_CACHE_DIR", "/tmp/field-audio-field4-uv-cache")
    requireFieldAudioCheckout()
}

val fieldAudioContractCheck = tasks.register<Exec>("fieldAudioContractCheck") {
    group = "verification"
    description = "Checks the pinned service OpenAPI/reference artifacts without loading workers."
    workingDir = fieldAudioDirectory.asFile
    commandLine("uv", "run", "--frozen", "python", "scripts/generate-docs.py", "--check")
    environment("UV_CACHE_DIR", "/tmp/field-audio-field4-uv-cache")
    requireFieldAudioCheckout()
}

tasks.register<Exec>("fieldAudioDocsCheck") {
    group = "verification"
    description = "Checks Field's committed Field Audio reference against the pinned submodule."
    dependsOn(fieldAudioContractCheck)
    workingDir = rootDir
    commandLine(rootPythonCommand + listOf("tools/sync_field_audio_docs.py", "--check"))
    requireFieldAudioCheckout()
}

tasks.register<Exec>("fieldAudioDocsRefresh") {
    group = "documentation"
    description = "Explicitly refreshes Field's committed reference from the pinned service checkout."
    workingDir = rootDir
    commandLine(rootPythonCommand + listOf("tools/sync_field_audio_docs.py"))
    requireFieldAudioCheckout()
}

tasks.register<Exec>("fieldAudioAnalysisTest") {
    group = "verification"
    description = "Opt-in analysis-worker import test; installs librosa and Basic Pitch."
    workingDir = fieldAudioDirectory.asFile
    commandLine("./scripts/test-analysis-worker.sh")
    requireFieldAudioCheckout()
}

tasks.register<Exec>("fieldAudioAudioCraftImportTest") {
    group = "verification"
    description = "Opt-in AudioCraft environment/import test; never downloads a model checkpoint."
    workingDir = fieldAudioDirectory.asFile
    commandLine("./scripts/test-audiocraft-worker.sh")
    requireFieldAudioCheckout()
}

tasks.register<Exec>("fieldAudioModelSmoke") {
    group = "verification"
    description = "Explicit large-checkpoint smoke test; requires FIELD_AUDIO_ALLOW_MODEL_DOWNLOAD=1."
    workingDir = fieldAudioDirectory.asFile
    commandLine("./scripts/test-audiocraft-worker.sh", "--model")
    requireFieldAudioCheckout()
}

tasks.named("check") {
    dependsOn("verifyFieldToolchain")
    dependsOn("checkCodebaseReference")
    dependsOn("checkKDocAttachment")
    dependsOn("checkSourcePartition")
    dependsOn("checkSourcePages")
    dependsOn("checkPythonTools")
    dependsOn("checkAgentTranscripts")
    dependsOn("checkAgentTranscriptIndex")
    dependsOn("checkDocsPublications")
    dependsOn("checkTranscriptRegistration")
    dependsOn("checkDocAssetBudget")
    dependsOn("checkAgentTranscriptLayouts")
    dependsOn("checkBoxOutputChannels")
    dependsOn("checkCompletionCorpusFixtures")
    dependsOn("checkAgentDemos")
    // Wired 2026-09-25. A drift guard of exactly the same species as `checkCodebaseReference`
    // — "generated linear-algebra sources are current" — that was registered, grouped under
    // `verification`, described, and reachable from NOTHING: absent from both `check` and
    // `docsGates`, so it ran zero times in a full nightly. It costs 6 seconds. An unreachable
    // gate is worse than no gate, because it reads as coverage.
    dependsOn("checkGeneratedLinalg")
    dependsOn(checkExpectedTestFailures)
    dependsOn(citationGates)
}

tasks.register("certify") {
    group = "verification"
    description = "Runs the complete check graph and continues after failures so independent gate results are visible."
    dependsOn("check")
    gradle.startParameter.setContinueOnFailure(true)
}

// These documentation gates are attached to `check` with no ordering constraint, which means Gradle is free
// to schedule them anywhere relative to `:allTests` — and without `--continue`, a single failing test
// stops the build before an arbitrary subset of them has run. That is not hypothetical: on 2026-08-12
// a baseline `check` ran checkPythonTools, checkAgentTranscriptIndex and checkAgentTranscripts, then
// :jvmTest failed, and checkKDocAttachment, checkCodebaseReference and checkCompletionCorpusFixtures
// never executed at all. `check --dry-run` lists them in a *different* order again, so which evidence
// you get is not reproducible from this file. Three of these are JavaExec and emit no test XML, so
// their absence is invisible to any "N tests, 0 failures" summary.
//
// Hence this: one task that runs the documentation gates and the focused citation-contract tests,
// with no :allTests in the way. For a human checking a docs change, and for the nightly harness,
// which needs to report checkCodebaseReference explicitly rather than hope it ran.
//   ./gradlew --no-daemon docsGates
// This does not change what `check` does. See dev_docs/citation_contracts.md.
tasks.register("docsGates") {
    group = "verification"
    description = "Runs the documentation/generated-artifact and citation guards without :allTests."
    dependsOn("checkCodebaseReference")
    dependsOn("checkKDocAttachment")
    dependsOn("checkSourcePartition")
    dependsOn("checkSourcePages")
    dependsOn("checkAgentTranscripts")
    dependsOn("checkAgentTranscriptIndex")
    dependsOn("checkDocsPublications")
    dependsOn("checkTranscriptRegistration")
    dependsOn("checkDocAssetBudget")
    dependsOn("checkAgentTranscriptLayouts")
    dependsOn("checkBoxOutputChannels")
    dependsOn("checkCompletionCorpusFixtures")
    dependsOn("checkPythonTools")
    dependsOn("checkAgentDemos")
    // Wired 2026-09-25. A drift guard of exactly the same species as `checkCodebaseReference`
    // — "generated linear-algebra sources are current" — that was registered, grouped under
    // `verification`, described, and reachable from NOTHING: absent from both `check` and
    // `docsGates`, so it ran zero times in a full nightly. It costs 6 seconds. An unreachable
    // gate is worse than no gate, because it reads as coverage.
    dependsOn("checkGeneratedLinalg")
    dependsOn(checkExpectedTestFailures)
    dependsOn(citationGates)
}

// Run the focused JVM tests after the seven non-test gates. A citation failure must not recreate the
// old failure mode where :jvmTest stopped Gradle before generated-artifact evidence was produced.
citationGates.configure {
    mustRunAfter(
        "checkCodebaseReference",
        "checkKDocAttachment",
        "checkAgentTranscripts",
        "checkAgentTranscriptIndex",
        "checkAgentTranscriptLayouts",
        "checkBoxOutputChannels",
        "checkCompletionCorpusFixtures",
        "checkPythonTools",
        "checkAgentDemos",
    )
}

tasks.register<JavaExec>("runSidecarPathParseSmokeTest") {
    group = "verification"
    description = "Verifies FileWatchManager.parseSidecarPath splits underscore-bearing box ids/properties without spawning phantom boxes."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.SidecarPathParseSmokeTest")
}

tasks.register<JavaExec>("runPersonalLayerSmokeTest") {
    group = "verification"
    description = "Verifies src/personal is off -cp yet still resolves for the K2 REPL through afield.app.settings.PersonalLayer."
    javaLauncher.set(javaToolchains.fieldLauncher())
    // Deliberately the plain runtime classpath, with the personal jar reaching the test only via
    // -Dafield.personal.classpath out of requiredRunJvmArgs() — the same way the real launch does
    // it. Adding it to `classpath` here would make the test pass for the wrong reason. The rest of
    // those args matter too: building a KotlinInterface2 needs the java.net add-opens.
    classpath = sourceSets["jvmMain"].runtimeClasspath
    // As in runImGuiVrPanelDemo: -XX:+EnableJVMCI inside requiredRunJvmArgs is experimental on the
    // default Adoptium toolchain and has to be unlocked first.
    jvmArgs("-XX:+UnlockExperimentalVMOptions")
    jvmArgs(requiredRunJvmArgs())
    personalJar?.let { dependsOn(it) }
    mainClass.set("afield.app.settings.PersonalLayerSmokeTest")
}

tasks.register<JavaExec>("runSimdVerletBulkKernelsExample") {
    group = "application"
    description = "Worked example of the generated bulk SIMD vector kernels and their SimdVerlet helpers (velocity read-out, spring-to-target force)."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.SimdVerletBulkKernelsExample")
    jvmArgs(vectorizationJvmArgs)
}

tasks.register<JavaExec>("runImGuiVrPanelDemo") {
    group = "application"
    description = "ImGui-as-a-VR-panel demo: Dear ImGui -> RTT -> stereo quad, packed side-by-side, blitted to the desktop window; mouse/controller ray hit-testing. Pass --args=\"capture <out.png>\" for a verification capture."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.four.ImGuiVrPanelDemo")
    // -XX:+EnableJVMCI (from vectorizationJvmArgs, inside requiredRunJvmArgs) is experimental on the
    // default Adoptium toolchain, so it must be unlocked first.
    jvmArgs("-XX:+UnlockExperimentalVMOptions")
    jvmArgs(requiredRunJvmArgs())
}

tasks.register<JavaExec>("runDocsSearchRetrievalHarness") {
    group = "verification"
    description = "Eyeball the local docs-search retrieval (Lucene hybrid + GLSL includes) for a fixed or --args query set; no LLM call."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.examples.DocsSearchRetrievalHarness")
    jvmArgs(vectorizationJvmArgs)
}

tasks.named<JavaExec>("runJvm").configure {
    val requiredJvmArgs = requiredRunJvmArgs()
    // Field outlives the build: release .field-backdoor/gradle-build.lock as it starts (settings.gradle.kts).
    extra["afield.releasesBuildLock"] = true

    doFirst {
        val merged = (jvmArgs ?: emptyList<Any>()).map { it.toString() }.toMutableList()
        requiredJvmArgs.forEach { arg ->
            if (!merged.contains(arg)) merged += arg
        }
        configuredJdwpArg()?.let { jdwpArg ->
            if (merged.none { it.startsWith("-agentlib:jdwp=") }) {
                merged += jdwpArg
            }
            // Lets RuntimeDebugProbeService read the port an `auto` agent bound (VMSupport's
            // agent properties); harmless for a fixed port.
            if (JDWP_LISTENER_EXPORT !in merged) merged += JDWP_LISTENER_EXPORT
            // Tell the in-JVM RuntimeDebugProbeService which port/host to attach the
            // JDI helper to. Needed because the port may come from the default rather
            // than an env var the app JVM would otherwise inherit.
            merged.addOrReplaceSystemProperties(
                listOf(
                    "-Dafield.jdwp.port=${jdwpPortSetting()}",
                    "-Dafield.jdwp.host=${jdwpHostSetting()}",
                )
            )
        }
        merged.addOrReplaceSystemProperties(configuredAi4TraceJvmArgs())
        val aotLaunch = fieldAotRuntimeLaunch(classpath, javaLauncher.get(), logger)
        if (aotLaunch.cacheJvmArgs.isNotEmpty()) {
            classpath = files(fieldAotRuntimeClasspathFiles(classpath))
        }
        merged.addOrReplaceSystemProperties(aotLaunch.statusJvmArgs)
        merged.addOrReplaceFieldAotCacheArgs(aotLaunch.cacheJvmArgs)
        setJvmArgs(merged)

        if (printRunJvmClasspath.get()) {
            val entries = classpath.files.map { it.absolutePath }
            val reportFile = layout.buildDirectory.file("reports/runJvm-classpath.txt").get().asFile
            reportFile.parentFile.mkdirs()
            reportFile.writeText(entries.joinToString(separator = System.lineSeparator(), postfix = System.lineSeparator()))

            val shadowedKotlinEntries = entries.filter { entry ->
                entry.contains("/.gradle/caches/modules-2/") &&
                    kotlinRuntimeModulesShadowedByLocalJars.any { moduleName ->
                        entry.substringAfterLast('/').startsWith("$moduleName-")
                    }
            }

            logger.lifecycle("runJvm runtime classpath (${entries.size} entries):")
            entries.forEachIndexed { index, entry ->
                logger.lifecycle("  ${index + 1}: $entry")
            }
            logger.lifecycle("runJvm runtime classpath written to ${reportFile.absolutePath}")
            if (shadowedKotlinEntries.isNotEmpty()) {
                logger.warn("runJvm runtime classpath still contains Kotlin compiler/scripting modules shadowed by local jars:")
                shadowedKotlinEntries.forEach { entry ->
                    logger.warn("  $entry")
                }
            }
        }
    }

    dependsOn(tasks.named("jvmJar"))
    personalJar?.let { dependsOn(it) }
    if (fieldAotAutoGenerateEnabled()) {
        dependsOn("generateFieldAotCache")
    }
}

fun urlStatus(url: String, method: String = "GET", timeoutMs: Int = 1000): Int? =
    runCatching {
        (URI(url).toURL().openConnection() as HttpURLConnection).run {
            requestMethod = method
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            if (method == "POST") {
                doOutput = true
                outputStream.use { }
            }
            try {
                responseCode
            } finally {
                disconnect()
            }
        }
    }.getOrNull()

fun aotStreamableObjectJvmArgs(javaMajorVersion: Int, logger: org.gradle.api.logging.Logger): List<String> {
    val configured = firstNonBlank(
        providers.gradleProperty("fieldAotStreamableObjects").orNull,
        System.getProperty("afield.aot.streamableObjects"),
        System.getenv("AFIELD_AOT_STREAMABLE_OBJECTS")
    )
    val requested = booleanSetting(configured) ?: (javaMajorVersion >= 26)
    if (!requested) return emptyList()
    if (javaMajorVersion < 26) {
        logger.lifecycle(
            "Skipping -XX:+AOTStreamableObjects: JEP 516 requires JDK 26+, " +
                "but the Field toolchain is JDK $javaMajorVersion."
        )
        return emptyList()
    }
    return listOf("-XX:+AOTStreamableObjects")
}

tasks.register("cleanFieldAotCache") {
    group = "application"
    description = "Deletes Field's generated JVM AOT cache."

    doLast {
        val cacheFile = fieldAotCacheFile.get().asFile
        val stampFile = fieldAotCacheStampFile.get().asFile
        if (cacheFile.exists()) {
            cacheFile.delete()
            logger.lifecycle("Deleted Field AOT cache at ${cacheFile.absolutePath}")
        }
        if (stampFile.exists()) {
            stampFile.delete()
            logger.lifecycle("Deleted Field AOT cache stamp at ${stampFile.absolutePath}")
        }
    }
}

tasks.register("generateFieldAotCache") {
    group = "application"
    description = "Starts Field briefly with -XX:AOTCacheOutput to generate the JVM AOT cache used by runJvm/runDesktop."

    dependsOn(tasks.named("jvmJar"))
    dependsOn(tasks.named("generateLocalKeystore"))
    personalJar?.let { dependsOn(it) }
    inputs.files(providers.provider {
        val runJvmTask = tasks.named<JavaExec>("runJvm").get()
        fieldAotRuntimeClasspathFiles(runJvmTask.classpath)
    })
        .withPropertyName("fieldAotRuntimeClasspath")
        .withPathSensitivity(PathSensitivity.ABSOLUTE)
    inputs.property("fieldAotClasspathFingerprint", providers.provider {
        val runJvmTask = tasks.named<JavaExec>("runJvm").get()
        fieldAotClasspathFingerprint(runJvmTask.classpath)
    })
    inputs.property("fieldAotJvmArgs", providers.provider {
        requiredRunJvmArgs().joinToString("\u0000")
    })
    inputs.property("fieldAotJavaLauncher", providers.provider {
        val javaLauncher = tasks.named<JavaExec>("runJvm").get().javaLauncher.get()
        "${javaLauncher.metadata.languageVersion}:${javaLauncher.executablePath.asFile.absolutePath}"
    })
    outputs.file(providers.provider {
        requestedFieldAotCacheFile(defaultWhenDisabled = true) ?: fieldAotCacheFile.get().asFile
    })
    outputs.file(fieldAotCacheStampFile)

    doLast {
        val runJvmTask = tasks.named<JavaExec>("runJvm").get()
        val javaLauncher = runJvmTask.javaLauncher.get()
        val javaMajorVersion = javaLauncher.metadata.languageVersion.asInt()
        if (javaMajorVersion < 25) {
            throw GradleException("Field AOT cache generation requires JDK 25+; selected toolchain is JDK $javaMajorVersion.")
        }

        val cacheFile = requestedFieldAotCacheFile(defaultWhenDisabled = true) ?: fieldAotCacheFile.get().asFile
        val stampFile = fieldAotCacheStampFile.get().asFile
        val streamableObjectArgs = aotStreamableObjectJvmArgs(javaMajorVersion, logger)
        val fingerprint = fieldAotBuildFingerprint(
            runJvmTask.classpath,
            javaLauncher,
            cacheFile,
            streamableObjectArgs,
        )
        if (cacheFile.exists() && stampFile.exists() && stampFile.readText() == fingerprint) {
            logger.lifecycle("Field AOT cache is current at ${cacheFile.absolutePath}")
            return@doLast
        }

        cacheFile.parentFile.mkdirs()
        stampFile.parentFile.mkdirs()
        if (cacheFile.exists()) cacheFile.delete()
        if (stampFile.exists()) stampFile.delete()

        val port = fieldAotTrainingPort.get().toIntOrNull()
            ?: throw GradleException("fieldAotPort/AFIELD_AOT_PORT must be an integer.")
        val httpPort = fieldAotTrainingHttpPort.orNull?.toIntOrNull() ?: (port + 10000)
        if (httpPort !in 1..65535) {
            throw GradleException("Field AOT HTTP port $httpPort is outside the valid port range.")
        }

        val backendMain = runJvmTask.mainClass.orNull
            ?: throw GradleException("runJvm has no mainClass configured")
        val javaExecutable = javaLauncher.executablePath.asFile.absolutePath
        val backendJvmArgs = requiredRunJvmArgs().toMutableList()
        backendJvmArgs.addOrReplaceSystemProperties(configuredAi4TraceJvmArgs())
        backendJvmArgs += streamableObjectArgs
        backendJvmArgs += "-XX:AOTCacheOutput=${cacheFile.absolutePath}"

        val os = System.getProperty("os.name").lowercase()
        val isWindows = os.contains("windows")
        val backendCommand = mutableListOf<String>()
        backendCommand += javaExecutable
        backendCommand += backendJvmArgs

        if (isWindows) {
            val argFile = File(project.layout.buildDirectory.asFile.get(), "tmp/aot-classpath-argfile.txt")
            argFile.parentFile.mkdirs()
            argFile.writeText("-cp\n${javaArgfileToken(fieldAotRuntimeClasspath(runJvmTask.classpath))}\n")
            backendCommand += "@${argFile.absolutePath}"
        } else {
            backendCommand += "-cp"
            backendCommand += fieldAotRuntimeClasspath(runJvmTask.classpath)
        }

        backendCommand += backendMain

        logger.lifecycle("Generating Field AOT cache at ${cacheFile.absolutePath}")
        logger.lifecycle("Starting Field AOT training server on http://localhost:$httpPort/health")
        val process = ProcessBuilder(backendCommand)
            .directory(project.projectDir)
            .redirectErrorStream(true)
            .apply {
                environment()["PORT"] = port.toString()
                environment()["AFIELD_HTTP_PORT"] = httpPort.toString()
                environment()["AFIELD_PORT_FALLBACK_COUNT"] = "1"
                environment()["AFIELD_SYSTEM_BROWSER"] = "true"
                environment()["AFIELD_SKIP_WORKSPACE_PERSIST"] = "true"
            }
            .start()

        val outputThread = Thread {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line -> logger.lifecycle("[field-aot] $line") }
            }
        }.apply {
            isDaemon = true
            start()
        }

        val healthUrl = "http://localhost:$httpPort/health"
        val deadline = System.currentTimeMillis() + fieldAotTrainingTimeoutSeconds.get() * 1000L
        var ready = false
        while (System.currentTimeMillis() < deadline && process.isAlive) {
            if (urlStatus(healthUrl) == 200) {
                ready = true
                break
            }
            Thread.sleep(250)
        }

        if (!ready) {
            process.destroyForcibly()
            throw GradleException("Field AOT training server did not become healthy at $healthUrl.")
        }

        urlStatus("http://localhost:$httpPort/api/shutdown-instance", method = "POST", timeoutMs = 5000)
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw GradleException("Field AOT training server did not exit after shutdown.")
        }
        outputThread.join(1000)

        val exitCode = process.exitValue()
        if (exitCode != 0) {
            throw GradleException("Field AOT training server exited with code $exitCode.")
        }
        if (!cacheFile.exists()) {
            throw GradleException("Field AOT cache was not written at ${cacheFile.absolutePath}.")
        }

        stampFile.writeText(fingerprint)
        logger.lifecycle("Generated Field AOT cache at ${cacheFile.absolutePath} (${cacheFile.length()} bytes)")
    }
}

tasks.named("npmInstall") {
    group = "application"
    description = "Installs npm dependencies for the Electron wrapper."
}

val buildFieldBrowserBridge = tasks.register("buildFieldBrowserBridge") {
    group = "application"
    description = "Builds the native Electron/JVM bridge used by accelerated browser textures."
    dependsOn(tasks.named("nodeSetup"))

    // Each platform builds its own source twice from one file: a Node-API addon the Electron
    // producer loads to send its handle, and a plain shared library the JVM opens through LWJGL to
    // receive it. Keeping both halves in one translation unit is what keeps the wire struct between
    // them from drifting.
    val isMac = osName.startsWith("Mac") || osName.startsWith("Darwin")
    val isLinux = osName.startsWith("Linux")
    val source = layout.projectDirectory.file(
        if (isLinux) "native/field-browser-bridge/linux_bridge.cc"
        else "native/field-browser-bridge/macos_bridge.cc"
    )
    val outputDir = layout.buildDirectory.dir("field-browser-bridge/${if (isLinux) "linux" else "macos"}")
    val sharedLibraryName = if (isLinux) "libfield_browser_bridge.so" else "libfield_browser_bridge.dylib"
    inputs.file(source)
    outputs.files(
        outputDir.map { it.file("field_browser_bridge.node") },
        outputDir.map { it.file(sharedLibraryName) },
    )

    onlyIf { isMac || isLinux }

    doLast {
        val out = outputDir.get().asFile.also { it.mkdirs() }
        val nodeInclude = File(managedNodeExecutable().parentFile.parentFile, "include/node")
        val src = source.asFile
        if (!nodeInclude.resolve("node_api.h").isFile) {
            throw GradleException("Managed Node headers not found at ${nodeInclude.absolutePath}")
        }

        fun compile(vararg args: String) {
            val driver = if (isLinux) listOf("g++") else listOf("xcrun", "clang++")
            val command = driver + listOf("-std=c++17", "-O2") + args
            val exit = ProcessBuilder(command)
                .directory(project.projectDir)
                .inheritIO()
                .start()
                .waitFor()
            if (exit != 0) throw GradleException("Native browser bridge compile failed (${command.joinToString(" ")})")
        }

        val platformLinkArgs = if (isLinux) emptyList() else listOf("-framework", "IOSurface", "-framework", "CoreFoundation")

        compile(
            *(if (isLinux) arrayOf("-shared", "-fPIC") else arrayOf("-dynamiclib")),
            src.absolutePath,
            *platformLinkArgs.toTypedArray(),
            "-o", File(out, sharedLibraryName).absolutePath,
        )
        compile(
            // An addon resolves Node's symbols from the host process at load time, so both
            // toolchains have to be told not to fail on them here.
            *(if (isLinux) arrayOf("-shared", "-fPIC") else arrayOf("-bundle", "-undefined", "dynamic_lookup")),
            "-DFIELD_NODE_ADDON=1",
            "-DNODE_GYP_MODULE_NAME=field_browser_bridge",
            "-I", nodeInclude.absolutePath,
            src.absolutePath,
            *platformLinkArgs.toTypedArray(),
            "-o", File(out, "field_browser_bridge.node").absolutePath,
        )
    }
}

// The Linux RTT view reverses the native-handle handoff: the JVM sends dma-buf FDs to Electron.
val buildFieldFdPass = tasks.register("buildFieldFdPass") {
    group = "application"
    description = "Builds the isolated JNI FD sender used by the Linux Electron RTT view."
    val source = layout.projectDirectory.dir("native/field-fdpass")
    inputs.files(source.file("CMakeLists.txt"), source.file("src/fdpass.c"),
        source.file("java/fieldfdpass/UnixFdPassNative.java"))
    outputs.files(source.file("build/libfieldfdpass.so"), source.file("build/fieldfdpass-native.jar"))
    onlyIf { osName.startsWith("Linux") }
    doLast {
        val cache = source.file("build/CMakeCache.txt").asFile
        val cachedHome = cache.takeIf { it.isFile }?.readLines()
            ?.firstOrNull { it.startsWith("CMAKE_HOME_DIRECTORY:INTERNAL=") }?.substringAfter('=')
        if (cachedHome != null && File(cachedHome).canonicalFile != source.asFile.canonicalFile) {
            logger.lifecycle("Checkout moved; rebuilding the FD helper's CMake output.")
            delete(source.dir("build"))
        }
        fun run(vararg command: String) {
            val process = ProcessBuilder(*command).directory(project.projectDir).inheritIO()
            process.environment()["JAVA_HOME"] = System.getProperty("java.home")
            if (process.start().waitFor() != 0) throw GradleException("FD helper build failed: ${command.joinToString(" ")}")
        }
        run("cmake", "-S", source.asFile.absolutePath, "-B", source.dir("build").asFile.absolutePath)
        run("cmake", "--build", source.dir("build").asFile.absolutePath)
    }
}

val electronInstall = tasks.register("electronInstall") {
    group = "application"
    description = "Installs Electron wrapper dependencies in electron/."
    dependsOn(tasks.named("npmInstall"), buildFieldBrowserBridge, buildFieldFdPass)

    doLast {
        val isMac = System.getProperty("os.name").lowercase().contains("mac")
        val pngIcon = electronDir.file("icon-1024.png").asFile
        val windowsIcon = electronDir.file("Field4.ico").asFile

        val hostBinary = electronHostBinary()
        if (!hostBinary.exists()) {
            val nodeExe = managedNodeExecutable()
            val installScript = electronDir.file("node_modules/electron/install.js").asFile
            if (!nodeExe.exists()) {
                throw GradleException("Managed Node not found at ${nodeExe.absolutePath}; run ./gradlew nodeSetup")
            }
            if (!installScript.exists()) {
                throw GradleException("Electron installer not found at ${installScript.absolutePath}; run ./gradlew npmInstall")
            }
            logger.lifecycle("Installing Electron binary with managed Node ${managedNodeVersion}.")
            val exit = ProcessBuilder(nodeExe.absolutePath, installScript.absolutePath)
                .directory(project.projectDir)
                .inheritIO()
                .start()
                .waitFor()
            if (exit != 0 || !hostBinary.exists()) {
                throw GradleException("Electron binary install failed; expected ${hostBinary.absolutePath}")
            }
        }

        if (pngIcon.exists() && (!windowsIcon.exists() || windowsIcon.lastModified() < pngIcon.lastModified())) {
            writeWindowsIconFromPng(pngIcon, windowsIcon)
            logger.lifecycle("Generated Windows app icon from ${pngIcon.absolutePath}.")
        } else if (!pngIcon.exists()) {
            logger.warn("Electron PNG icon not found at ${pngIcon.absolutePath}; skipping Windows icon generation.")
        }

        if (!isMac) return@doLast

        val distDir = electronDir.file("node_modules/electron/dist").asFile
        val electronApp = File(distDir, "Electron.app")
        val field4App = File(distDir, "Field4.app")

        if (electronApp.exists() && !field4App.exists()) {
            Files.move(electronApp.toPath(), field4App.toPath())
            Files.createSymbolicLink(electronApp.toPath(), Paths.get("Field4.app"))
            logger.lifecycle("Renamed Electron.app bundle to Field4.app and created Electron.app symlink.")
        } else if (!electronApp.exists() && field4App.exists()) {
            Files.createSymbolicLink(electronApp.toPath(), Paths.get("Field4.app"))
            logger.lifecycle("Created Electron.app symlink to existing Field4.app bundle.")
        }

        val appBundle = if (field4App.exists()) field4App else electronApp
        val plistFile = File(appBundle, "Contents/Info.plist")
        if (!plistFile.exists()) {
            logger.warn("Electron Info.plist not found at ${plistFile.absolutePath}; skipping app name patch.")
            return@doLast
        }

        fun replacePlistString(source: String, key: String, value: String): String {
            val pattern = Regex("""(<key>$key</key>\s*<string>)([^<]*)(</string>)""")
            val replaced = source.replace(pattern, "$1$value$3")
            if (replaced != source) return replaced

            val insertion = """
                |	<key>$key</key>
                |	<string>$value</string>
                |""".trimMargin()
            return source.replaceFirst("</dict>", "$insertion\n</dict>")
        }

        val iconSource = electronDir.file("Field4.icns").asFile
        if (iconSource.exists()) {
            val resourcesDir = File(appBundle, "Contents/Resources")
            resourcesDir.mkdirs()
            iconSource.copyTo(File(resourcesDir, "Field4.icns"), overwrite = true)
            logger.lifecycle("Installed macOS app icon from ${iconSource.absolutePath}.")
        } else {
            logger.warn("macOS app icon not found at ${iconSource.absolutePath}; skipping bundle icon patch.")
        }

        val original = plistFile.readText()
        var updated = original
        updated = replacePlistString(updated, "CFBundleDisplayName", "Field4")
        updated = replacePlistString(updated, "CFBundleName", "Field4")
        updated = replacePlistString(updated, "CFBundleExecutable", "Field4")
        updated = replacePlistString(updated, "CFBundleIdentifier", "com.field4.desktop")
        updated = replacePlistString(updated, "CFBundleIconFile", "Field4.icns")

        if (updated != original) {
            plistFile.writeText(updated)
            logger.lifecycle("Patched macOS Electron app name to Field4 in Info.plist.")
        }

        val macOsDir = File(appBundle, "Contents/MacOS")
        val electronExecutable = File(macOsDir, "Electron")
        val field4Executable = File(macOsDir, "Field4")
        if (electronExecutable.exists() && !field4Executable.exists()) {
            runCatching {
                Files.createSymbolicLink(field4Executable.toPath(), Paths.get("Electron"))
            }.onFailure {
                electronExecutable.copyTo(field4Executable, overwrite = true)
                field4Executable.setExecutable(true)
            }
            logger.lifecycle("Prepared macOS executable alias: ${field4Executable.absolutePath}")
        }
    }
}

fun javaArgfileToken(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\""

val verifyKitDependencies = tasks.register("verifyKitDependencies") {
    group = "verification"
    doLast {
        (0 until kitCount).forEach { k ->
            val directory = file(kitProfile.getProperty("kit.$k.directory")).canonicalFile
            val expected = (0 until kitProfile.getProperty("kit.$k.files.count", "0").toInt()).map { kitProfile.getProperty("kit.$k.files.$it.path") }.toSet()
            directory.walkTopDown().onEnter { folder ->
                require(!Files.isSymbolicLink(folder.toPath())) { "Kit snapshot contains a directory symlink: $folder" }
                true
            }.filter { it.isFile && it.name != ".DS_Store" }.forEach { path ->
                require(path.relativeTo(directory).invariantSeparatorsPath in expected) { "Kit snapshot has an unregistered file: $path" }
            }
            (0 until kitProfile.getProperty("kit.$k.files.count", "0").toInt()).forEach { i ->
                val path = File(directory, kitProfile.getProperty("kit.$k.files.$i.path")).canonicalFile
                require(path.toPath().startsWith(directory.toPath()) && path.isFile) { "Kit snapshot file is missing: $path" }
                val digest = MessageDigest.getInstance("SHA-256")
                path.inputStream().use { input -> val buffer = ByteArray(65536); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                require(actual == kitProfile.getProperty("kit.$k.files.$i.hash")) { "Kit snapshot changed: $path. Reinstall from its source folder." }
            }
        }
        if (kitCoordinates.isNotEmpty()) {
            val core = configurations.getByName("jvmRuntimeClasspath").resolvedConfiguration.resolvedArtifacts
                .associate { "${it.moduleVersion.id.group}:${it.name}" to it.moduleVersion.id.version }
            kitDependencies.resolvedConfiguration.resolvedArtifacts.forEach { artifact ->
                val id = artifact.moduleVersion.id
                val existing = core["${id.group}:${artifact.name}"]
                require(existing == null || existing == id.version) {
                    "Kit dependency ${id.group}:${artifact.name}:${id.version} conflicts with Field's $existing. Use the host version."
                }
            }
        }
    }
}
tasks.matching { it.name == "compilePersonalKotlinJvm" }.configureEach { dependsOn(verifyKitDependencies) }
if (kitValues("extensions").isNotEmpty()) {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().matching { it.name == "compilePersonalKotlinJvm" }.configureEach {
        // Every kit revision moves its sources to a new immutable path. K2 incremental compilation
        // can retain the previous path's package declarations and report false conflicting overloads.
        // Rebuild this optional extension layer as a unit; core compilation stays incremental.
        incremental = false
    }
}

val fieldServerOnly = providers.gradleProperty("fieldServerOnly").map(String::toBoolean).orElse(false)

tasks.register("dumpFieldLaunch") {
    group = "application"
    description = "Writes build/field-launch/{java,args} so ./field.sh and .\\field.ps1 can launch " +
        "afield.app.server.Server directly in a terminal (stdout stays a TTY, so the pinned console renders)."
    dependsOn(tasks.named("jvmJar"), prepareSmileNative, verifyKitDependencies)
    dependsOn(tasks.named("generateLocalKeystore"))
    if (!fieldServerOnly.get()) dependsOn(electronInstall)
    personalJar?.let { dependsOn(it) }
    outputs.upToDateWhen { false }

    doLast {
        val runJvmTask = tasks.named<JavaExec>("runJvm").get()
        val javaExecutable = runJvmTask.javaLauncher.get().executablePath.asFile.absolutePath
        val mainClass = runJvmTask.mainClass.orNull
            ?: throw GradleException("runJvm has no mainClass configured")

        // Mirror runDesktop's backend args: the executable's default JVM args + requiredRunJvmArgs().
        val jvmArgs = (runJvmTask.jvmArgs ?: emptyList()).toMutableList()
        requiredRunJvmArgs().forEach { if (it !in jvmArgs) jvmArgs += it }

        val outDir = File(project.layout.buildDirectory.asFile.get(), "field-launch")
        outDir.mkdirs()
        File(outDir, "java").writeText(javaExecutable + System.lineSeparator())
        // Java @argfile: quote every token so whitespace, backslashes and # survive on all OSes.
        File(outDir, "args").writeText(
            buildString {
                jvmArgs.forEach { appendLine(javaArgfileToken(it)) }
                appendLine("-cp")
                appendLine(javaArgfileToken(runJvmTask.classpath.asPath))
                appendLine(javaArgfileToken(mainClass))
            }
        )

        // Electron launch spec, so field.sh / field.ps1 can open the Electron shell alongside the
        // terminal-hosted backend (same binary/args/dir runDesktop uses). The scripts orchestrate both.
        val os = System.getProperty("os.name").lowercase()
        val electronArgs = if (os.contains("windows") || os.contains("mac")) {
            emptyList()
        } else {
            listOf("--ozone-platform-hint=auto")
        }
        File(outDir, "electron").writeText(
            (if (fieldServerOnly.get()) "" else electronHostBinary().absolutePath) + System.lineSeparator()
        )
        File(outDir, "electron-dir").writeText(electronDir.asFile.absolutePath + System.lineSeparator())
        File(outDir, "electron-args").writeText(
            electronArgs.joinToString(separator = System.lineSeparator(), postfix = if (electronArgs.isEmpty()) "" else System.lineSeparator())
        )
        logger.lifecycle("Wrote ${outDir}/ — launch Field with ./field.sh (macOS/Linux) or .\\field.ps1 (Windows).")
    }
}

tasks.register("runDesktop") {
    group = "application"
    description = "Runs backend and Electron together, then shuts both down cleanly. Use -PwithDevTools=true to open DevTools."

    dependsOn(electronInstall)
    dependsOn(tasks.named("jvmJar"))
    dependsOn(tasks.named("generateLocalKeystore"))
    personalJar?.let { dependsOn(it) }
    if (fieldAotAutoGenerateEnabled()) {
        dependsOn("generateFieldAotCache")
    }
    outputs.upToDateWhen { false }

    doLast {
        val runJvmTask = tasks.named<JavaExec>("runJvm").get()
        val javaExecutable = runJvmTask.javaLauncher.get().executablePath.asFile.absolutePath
        val backendMain = runJvmTask.mainClass.orNull
            ?: throw GradleException("runJvm has no mainClass configured")

        fun parseBooleanFlag(value: String?): Boolean = when (value?.trim()?.lowercase()) {
            "1", "true", "yes", "on" -> true
            else -> false
        }

        fun highlightImportantUrlLines(line: String): String {
            val isTargetLine =
                line.contains("last document: https://") ||
                    line.contains("last document: http://") ||
                    line.contains("welcome page: https://") ||
                    line.contains("welcome page: http://")
            if (!isTargetLine) return line

            val green = "\u001B[32m"
            val reset = "\u001B[0m"
            val urlPattern = Regex("""https?://\S+""")
            return line.replace(urlPattern) { matchResult ->
                green + matchResult.value + reset
            }
        }

        fun forwardProcessOutput(process: Process) {
            fun pump(input: InputStream, sink: PrintStream): Thread {
                val thread = Thread {
                    input.use { source ->
                        source.bufferedReader().useLines { lines ->
                            for (line in lines) {
                                val rendered = highlightImportantUrlLines(line)
                                synchronized(sink) {
                                    sink.println(rendered)
                                    sink.flush()
                                }
                            }
                        }
                    }
                }
                thread.isDaemon = true
                thread.start()
                return thread
            }

            fun pumpRaw(input: InputStream, sink: PrintStream): Thread {
                val thread = Thread {
                    input.use { source ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = source.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            synchronized(sink) {
                                sink.write(buffer, 0, read)
                                sink.flush()
                            }
                        }
                    }
                }
                thread.isDaemon = true
                thread.start()
                return thread
            }

            pump(process.inputStream, System.out)
            pumpRaw(process.errorStream, System.err)
        }

        val withDevTools = parseBooleanFlag(project.findProperty("withDevTools")?.toString()) ||
            parseBooleanFlag(System.getenv("WITH_DEVTOOLS"))
        if (withDevTools) {
            logger.lifecycle("DevTools enabled for Electron this run.")
        }
        val port = System.getenv("PORT")?.trim()?.takeIf { it.isNotEmpty() } ?: "9092"
        val portNumber = port.toIntOrNull()
            ?: throw GradleException("PORT must be an integer for runDesktop; got '$port'.")

        fun isPortListening(port: Int): Boolean {
            return runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), 250)
                    true
                }
            }.getOrDefault(false) || runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("::1", port), 250)
                    true
                }
            }.getOrDefault(false)
        }

        if (isPortListening(portNumber)) {
            throw GradleException(
                "Refusing to run Field desktop: port $port is already in use. " +
                    "Close the existing Field server or set PORT to a free port. " +
                    "Electron will not be launched against an existing server."
            )
        }

        val backendJvmArgs = (runJvmTask.jvmArgs ?: emptyList()).toMutableList()
        requiredRunJvmArgs().forEach { arg ->
            if (!backendJvmArgs.contains(arg)) backendJvmArgs += arg
        }
        backendJvmArgs.addOrReplaceJvmOptions(desktopLowLatencyJvmArgs())
        backendJvmArgs.addOrReplaceSystemProperties(configuredAi4TraceJvmArgs())
        val aotLaunch = fieldAotRuntimeLaunch(runJvmTask.classpath, runJvmTask.javaLauncher.get(), logger)
        backendJvmArgs.addOrReplaceSystemProperties(aotLaunch.statusJvmArgs)
        backendJvmArgs.addOrReplaceFieldAotCacheArgs(aotLaunch.cacheJvmArgs)
        val backendClasspath = if (aotLaunch.cacheJvmArgs.isNotEmpty()) {
            fieldAotRuntimeClasspath(runJvmTask.classpath)
        } else {
            runJvmTask.classpath.asPath
        }

        val os = System.getProperty("os.name").lowercase()
        val isWindows = os.contains("windows")

        val backendCommand = mutableListOf<String>()
        backendCommand += javaExecutable
        backendCommand += backendJvmArgs

        // On Windows, the classpath can exceed the ~32K command-line limit.
        // Write it to a temporary argfile and use Java's @argfile syntax.
        if (isWindows) {
            val argFile = File(project.layout.buildDirectory.asFile.get(), "tmp/classpath-argfile.txt")
            argFile.parentFile.mkdirs()
            argFile.writeText("-cp\n${javaArgfileToken(backendClasspath)}\n")
            backendCommand += "@${argFile.absolutePath}"
        } else {
            backendCommand += "-cp"
            backendCommand += backendClasspath
        }

        backendCommand += backendMain
        backendCommand += (runJvmTask.args ?: emptyList())

        logger.lifecycle("Starting backend process via runJvm settings.")
        val backendProcess = ProcessBuilder(backendCommand)
            .directory(project.projectDir)
            .redirectInput(ProcessBuilder.Redirect.INHERIT)
            .apply {
                environment()["PORT"] = port
                environment()["AFIELD_PORT_FALLBACK_COUNT"] = "1"
            }
            .start()
        forwardProcessOutput(backendProcess)
        val isMac = os.contains("mac")
        val linuxElectronGpuArgs = listOf("--ozone-platform-hint=auto")
        val electronCommand = if (isWindows) {
            listOf(electronHostBinary().absolutePath, ".")
        } else if (isMac) {
            listOf(electronHostBinary().absolutePath, ".")
        } else {
            listOf(electronHostBinary().absolutePath) + linuxElectronGpuArgs + "."
        }
        val cdpSetting = System.getenv("FIELD_ELECTRON_CDP_PORT")?.trim().orEmpty()
        val cdpPort = when {
            cdpSetting.equals("off", ignoreCase = true) -> null
            cdpSetting.isEmpty() -> portNumber + 20000
            else -> cdpSetting.toIntOrNull()
                ?: throw GradleException("FIELD_ELECTRON_CDP_PORT must be a port or off; got '$cdpSetting'.")
        }
        if (cdpPort != null && cdpPort !in 1..65535) {
            throw GradleException("Electron debugging port is out of range: $cdpPort.")
        }
        val electronLaunchCommand = if (cdpPort == null) electronCommand else
            electronCommand.dropLast(1) + listOf(
                "--remote-debugging-address=127.0.0.1",
                "--remote-debugging-port=$cdpPort",
                electronCommand.last(),
            )
        val electronBinary = File(electronLaunchCommand.first())
        if (!electronBinary.exists()) {
            backendProcess.destroyForcibly()
            throw GradleException("Electron binary not found at ${electronBinary.absolutePath}. Run ./gradlew electronInstall")
        }

        val healthUrl = "https://localhost:${port}/health"
        val appUrlEndpoint = "https://localhost:${port}/app-url"

        val trustAll = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
        }
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        val socketFactory = sslContext.socketFactory
        val hostnameVerifier = HostnameVerifier { _, _ -> true }

        fun getHttps(url: String): Pair<Int, String> {
            val connection = (URI(url).toURL().openConnection() as HttpsURLConnection).apply {
                sslSocketFactory = socketFactory
                this.hostnameVerifier = hostnameVerifier
                requestMethod = "GET"
                connectTimeout = 1500
                readTimeout = 1500
            }
            return try {
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()
                    ?.use { reader -> reader.readText() }
                    ?.trim()
                    .orEmpty()
                code to body
            } finally {
                connection.disconnect()
            }
        }

        fun stopProcessTree(process: Process) {
            if (!process.isAlive) return
            process.toHandle().descendants().forEach { it.destroy() }
            process.destroy()
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.toHandle().descendants().forEach { it.destroyForcibly() }
                process.destroyForcibly()
                process.waitFor(5, TimeUnit.SECONDS)
            }
        }

        val deadline = System.currentTimeMillis() + 120_000
        var backendReady = false
        while (System.currentTimeMillis() < deadline) {
            if (!backendProcess.isAlive) {
                throw GradleException("Backend exited before becoming ready (exit code ${backendProcess.exitValue()}).")
            }

            val healthy = runCatching {
                val (code, body) = getHttps(healthUrl)
                code in 200..299 && body.contains("ok", ignoreCase = true)
            }.getOrDefault(false)

            if (healthy) {
                backendReady = true
                break
            }

            Thread.sleep(500)
        }

        if (!backendReady) {
            stopProcessTree(backendProcess)
            throw GradleException("Backend did not become reachable at ${healthUrl} within 120 seconds.")
        }
        logger.lifecycle("Backend is reachable at ${healthUrl}.")

        val appUrl = runCatching {
            val (code, body) = getHttps(appUrlEndpoint)
            if (code in 200..299 && body.isNotBlank()) body else "https://localhost:${port}/index.html"
        }.getOrDefault("https://localhost:${port}/index.html")
        logger.lifecycle("Launching Electron with APP_URL=${appUrl}.")

        val electronProcess = ProcessBuilder(electronLaunchCommand)
            .directory(electronDir.asFile)
            .redirectInput(ProcessBuilder.Redirect.INHERIT)
            .apply {
                environment()["APP_URL"] = appUrl
                environment()["WITH_DEVTOOLS"] = if (withDevTools) "1" else "0"
            }
            .start()
        forwardProcessOutput(electronProcess)

        val stopping = AtomicBoolean(false)

        fun shutdownAll() {
            if (!stopping.compareAndSet(false, true)) return
            stopProcessTree(electronProcess)
            stopProcessTree(backendProcess)
        }

        val shutdownHook = Thread { shutdownAll() }
        Runtime.getRuntime().addShutdownHook(shutdownHook)

        val backendWatcher = Thread {
            val code = backendProcess.waitFor()
            if (!stopping.get()) {
                logger.warn("Backend exited with code ${code}; closing Electron.")
                shutdownAll()
            }
        }
        backendWatcher.isDaemon = true
        backendWatcher.start()

        val electronExit = try {
            electronProcess.waitFor()
        } finally {
            shutdownAll()
            runCatching { Runtime.getRuntime().removeShutdownHook(shutdownHook) }
        }

        if (electronExit != 0) {
            throw GradleException("Electron exited with code ${electronExit}.")
        }
    }
}

fun JavaExec.configureCeresSmokeTask(entrypoint: String, taskDescription: String) {
    javaLauncher.set(javaToolchains.fieldLauncher())
    group = "verification"
    description = taskDescription
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set(entrypoint)
    workingDir = projectDir
    jvmArgs(requiredRunJvmArgs())
    // Optional on purpose. Nothing is committed, so on a fresh clone this file is simply absent, and
    // a required input fails at validation time with Gradle's generic "an input file was expected to
    // be present" — which tells you nothing about what to do. Declaring it optional lets the check
    // below run and name the command instead.
    inputs.files(ceresNative)
    doFirst {
        if (!ceresNative.asFile.exists()) {
            throw GradleException(
                "No Ceres native library at ${ceresNative.asFile.absolutePath}.\n" +
                    "The solver is an optional extra and is not committed; build it once with\n" +
                    "  ./gradlew buildCeresRedistributable\n" +
                    "or, if you have `brew install ceres-solver` and are iterating on the wrapper,\n" +
                    "  ./gradlew buildCeresNative -PceresLibrary=build/ken-ceres/libken_ceres_jvm.dylib",
            )
        }
    }
}

// Unpack the pinned Steam Audio libraries for this host into build/steamaudio.
//
// Not wired into `check`, for the reason TetGen and Ceres are not: a fresh clone has no network
// guarantee, and spatial audio is an optional capability. The Steam Audio tests in jvmTest therefore
// skip with a stated reason when the library is absent rather than failing, so `check` stays green on
// a clone that has never run this — and stays honest, because the skip names what is missing.
//
// The 173 MB release zip is cached outside the build directory by tools/native_download_cache.py, so
// `clean` costs a re-extract rather than a re-download.
val fetchSteamAudioNatives = tasks.register<Exec>("fetchSteamAudioNatives") {
    group = "build"
    description = "Unpacks the pinned Steam Audio libraries for this host (needs the network once)."
    workingDir = rootDir
    inputs.file(steamAudioChecksums)
        .withPropertyName("steamAudioChecksums")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(steamAudioNativeTree)
    commandLine(
        rootPythonCommand + listOf(
            "tools/fetch_steamaudio_natives.py",
            "--manifest", steamAudioChecksums.asFile.absolutePath,
            "--out", steamAudioNativeTree.asFile.absolutePath,
        )
    )
}

/**
 * Shared configuration for the Steam Audio demos, which render to a file rather than asserting.
 *
 * They are `verification`-group runs like the Ceres smokes, not part of `check`: each one writes
 * audio a person has to listen to on headphones, and `hrtfProbe` prints a table to read rather
 * than a pass or a fail.
 */
fun JavaExec.configureSteamAudioDemoTask(entrypoint: String, taskDescription: String) {
    javaLauncher.set(javaToolchains.fieldLauncher())
    group = "verification"
    description = taskDescription
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set(entrypoint)
    workingDir = projectDir
    jvmArgs(requiredRunJvmArgs())
    // The demos read these to vary Ambisonic order, reflection type, reverb duration and which
    // half of the chain to render, and name their output file after whichever were set. Forwarded
    // rather than redeclared per task so every demo takes the same knobs:
    //   ./gradlew caveDemo -Dsteamaudio.demo.reflectionType=parametric
    for (key in listOf(
        "steamaudio.demo.order",
        "steamaudio.demo.reflectionType",
        "steamaudio.demo.reflectionsOnly",
        "steamaudio.demo.pathingOnly",
        "steamaudio.demo.duration",
    )) {
        providers.systemProperty(key).orNull?.let { systemProperty(key, it) }
    }
    // Optional for the same reason as ceresNative: nothing is committed, so on a fresh clone this
    // file is absent, and a required input would fail at validation time with Gradle's generic
    // "an input file was expected to be present" instead of naming the command that fixes it.
    inputs.files(steamAudioNative)
    doFirst {
        if (!steamAudioNative.asFile.exists()) {
            throw GradleException(
                "No Steam Audio library at ${steamAudioNative.asFile.absolutePath}.\n" +
                    "Valve ships prebuilt binaries only and they are not committed; unpack this\n" +
                    "host's copy once with\n" +
                    "  ./gradlew fetchSteamAudioNatives\n" +
                    "or point at one you built yourself with\n" +
                    "  -PsteamaudioLibrary=<path to libphonon>",
            )
        }
    }
}

tasks.register<JavaExec>("orbitDemo") {
    configureSteamAudioDemoTask(
        "afield.examples.steamaudio.OrbitDemoKt",
        "Renders a source orbiting the listener's head to build/demo/orbit.wav. Headphones.",
    )
}

tasks.register<JavaExec>("headTrackedDemo") {
    configureSteamAudioDemoTask(
        "afield.examples.steamaudio.HeadTrackedPatternDemoKt",
        "Renders a pattern placed in a room, heard from a head that turns and walks, to " +
            "build/demo/head-tracked.wav, offline and faster than realtime. Headphones.",
    )
}

tasks.register<JavaExec>("caveDemo") {
    configureSteamAudioDemoTask(
        "afield.examples.steamaudio.CaveDemoKt",
        "Renders the reverberative cave: dynamic planes, live reflections, binaural output. Headphones.",
    )
}

tasks.register<JavaExec>("pathingDemo") {
    configureSteamAudioDemoTask(
        "afield.examples.steamaudio.PathingDemoKt",
        "Renders sound reaching the listener by an indirect path around geometry. Headphones.",
    )
}

tasks.register<JavaExec>("binauralQuality") {
    configureSteamAudioDemoTask(
        "afield.examples.steamaudio.BinauralQualityProbeKt",
        "Reports binaural spatialisation quality measures for the HRTF chain.",
    )
}

tasks.register<JavaExec>("geometryBenchmark") {
    configureSteamAudioDemoTask(
        "afield.examples.steamaudio.GeometryBenchmarkKt",
        "Times scene builds and per-frame commits for moving geometry.",
    )
}

tasks.register<JavaExec>("reflectionHandednessProbe") {
    configureSteamAudioDemoTask(
        "afield.examples.steamaudio.ReflectionHandednessProbeKt",
        "Measures which ear the reflected field arrives from for a reflector on a known side.",
    )
}

tasks.register<JavaExec>("hrtfProbe") {
    configureSteamAudioDemoTask(
        "afield.examples.steamaudio.HrtfProbeKt",
        "Prints the measured per-azimuth ILD/ITD table for the binaural chain.",
    )
}

// Explicit optional build, following the Ceres/TetGen download-cache convention. Normal build/check
// stays dependency-free; the script initializes only the pinned RTXNS submodule when requested.
tasks.register<Exec>("buildLearnedShaders") {
    group = "build"
    description = "Prepares the pinned optional lighting toolchain and builds scalar/cooperative learned shaders."
    inputs.file("tools/lighting/build_learned_shader.py")
    inputs.file("tools/native_download_cache.py")
    inputs.file("optional/lighting/toolchains.json")
    inputs.file("src/jvmMain/resources/afield/four/neural/learned.slang")
    outputs.dir(layout.buildDirectory.dir("lighting/learned-shader"))
    outputs.file(layout.buildDirectory.file("lighting/slangc.path"))
    // Revalidate the submodule/compiler pins on each explicit invocation. Downloads remain cached.
    outputs.upToDateWhen { false }
    commandLine(rootPythonCommand + listOf("tools/lighting/build_learned_shader.py") +
        if (gradle.startParameter.isOffline) listOf("--offline") else emptyList())
    if (gradle.startParameter.isOffline) environment("UV_OFFLINE", "1")
}

// The compiler alone, for live Slang boxes (`vertex_fragment`, `compute_s`, ...): no submodule, no shader
// builds. First-run setup offers it as its own extra; buildLearnedShaders also records the same pointer.
tasks.register<Exec>("prepareSlangCompiler") {
    group = "build"
    description = "Fetches the pinned Slang compiler and records it in build/lighting/slangc.path for live Slang shaders."
    inputs.file("tools/lighting/build_learned_shader.py")
    inputs.file("tools/native_download_cache.py")
    inputs.file("optional/lighting/toolchains.json")
    outputs.file(layout.buildDirectory.file("lighting/slangc.path"))
    outputs.upToDateWhen { false }
    commandLine(rootPythonCommand + listOf("tools/lighting/build_learned_shader.py", "--compiler-only") +
        if (gradle.startParameter.isOffline) listOf("--offline") else emptyList())
    if (gradle.startParameter.isOffline) environment("UV_OFFLINE", "1")
}

// gltfpack (meshoptimizer), for compressed GLB export: a pinned, checksummed release binary recorded in
// build/gltfpack.path. First-run setup offers it as the "gltfpack" extra; without it GLBs are written plain.
tasks.register<Exec>("prepareGltfpack") {
    group = "build"
    description = "Fetches the pinned gltfpack and records it in build/gltfpack.path for compressed GLB export."
    inputs.file("tools/prepare_gltfpack.py")
    inputs.file("tools/native_download_cache.py")
    inputs.file("optional/gltfpack/pin.json")
    outputs.file(layout.buildDirectory.file("gltfpack.path"))
    outputs.upToDateWhen { false }
    commandLine(rootPythonCommand + listOf("tools/prepare_gltfpack.py") +
        if (gradle.startParameter.isOffline) listOf("--offline") else emptyList())
}

// Mojo 1.3, for Mojo boxes: uv makes ~/.afield/mojo/.venv and installs the mojo wheel into it, which is
// where MojoToolchain looks. First-run setup offers it as the "mojo" extra; normal builds never run it.
tasks.register<Exec>("prepareMojo") {
    group = "optional"
    description = "Installs Mojo 1.3 into ~/.afield/mojo/.venv for Mojo boxes."
    outputs.upToDateWhen { false }
    commandLine(rootPythonCommand + listOf("tools/prepare_mojo.py", "--uv", resolvedUvExecutable) +
        if (gradle.startParameter.isOffline) listOf("--offline") else emptyList())
}

// The same, with Modular's max-core for GPU kernels in Mojo boxes (`from field_gpu import *`).
tasks.register<Exec>("prepareMojoGpu") {
    group = "optional"
    description = "Installs Mojo 1.3 and what its GPU kernels need into ~/.afield/mojo/.venv."
    outputs.upToDateWhen { false }
    commandLine(rootPythonCommand + listOf("tools/prepare_mojo.py", "--gpu", "--uv", resolvedUvExecutable) +
        if (gradle.startParameter.isOffline) listOf("--offline") else emptyList())
}

// meshoptimizer's native library, for ClusterLod's cluster level of detail. The Java bindings are
// always on the classpath; the native library is an optional first-run extra ("meshoptimizer"),
// unpacked into build/meshoptimizer/ and recorded in build/meshoptimizer.path. ClusterLod reads that
// path (or AFIELD_MESHOPTIMIZER_LIBRARY) and says how to prepare it when it is missing.
val meshoptimizerNatives by configurations.creating
dependencies { meshoptimizerNatives("org.lwjgl:lwjgl-meshoptimizer:$lwjglVersion:$lwjglNatives") }
tasks.register("prepareMeshoptimizer") {
    group = "build"
    description = "Unpacks meshoptimizer's native library (LWJGL $lwjglVersion) into build/meshoptimizer for ClusterLod."
    val natives = meshoptimizerNatives
    val outDir = layout.buildDirectory.dir("meshoptimizer")
    val pathFile = layout.buildDirectory.file("meshoptimizer.path")
    inputs.files(natives)
    outputs.dir(outDir)
    outputs.file(pathFile)
    doLast {
        val dir = outDir.get().asFile
        dir.deleteRecursively(); dir.mkdirs()
        var library: File? = null
        natives.files.forEach { jar ->
            zipTree(jar).matching { include("**/*lwjgl_meshoptimizer*") }.forEach { f ->
                val target = File(dir, f.name)
                f.copyTo(target, overwrite = true)
                library = target
            }
        }
        val found = library ?: throw GradleException("no meshoptimizer native library in ${natives.files}")
        pathFile.get().asFile.writeText(found.absolutePath + "\n")
        println("meshoptimizer native library: ${found.absolutePath}")
    }
}

// Native preparation scripts use the platform Python command, like the source launcher.
val nativeBuildPython = if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3"

// Patchy is an explicit first-run extra. Its pinned source, Qt/emsdk toolchains and built
// WebAssembly site live in ~/.field4/patchy-web, never in this checkout or its normal build.
val buildPatchyWeb = tasks.register<Exec>("buildPatchyWeb") {
    group = "build"
    description = "Builds the optional pinned Patchy Web editor with Field's small bridge patch."
    val recipe = layout.projectDirectory.dir("optional/patchy-web")
    val script = layout.projectDirectory.file("tools/build_patchy_web.py")
    inputs.file(recipe.file("pin.json"))
    inputs.file(recipe.file("field-bridge.patch"))
    inputs.file(recipe.file("iosevka-field-ui.ttf"))
    inputs.file(layout.projectDirectory.file("public/docs/assets/fonts/iosevka/LICENSE.txt"))
    inputs.file(script)
    outputs.dir(File(System.getProperty("user.home"), ".field4/patchy-web/site"))
    commandLine(nativeBuildPython, script.asFile.absolutePath)
}

// Build native/field-tetgen: TetGen behind a flat C ABI, for the body-fitted structural route.
//
// Unlike Ceres there is nothing to find_package — TetGen is two source files with no dependencies —
// so the Python script downloads a pinned, checksummed tarball and CMake compiles it straight into
// the wrapper. That download is why this is a `providers.exec` of the script rather than a pair of
// cmake calls: the pin, the checksum and the -O0 predicates rule all live in one place.
//
// Not wired into `check`: a fresh clone has no network guarantee, and the structural formulation is
// optional. Run it by hand, then point the runtime at the result if it is not in the default place:
//
//     ./gradlew buildTetgenNative
//     ./gradlew jvmTest --tests 'afield.geometry.mesh.tetgen.TetgenTest'
val buildTetgenNative = tasks.register("buildTetgenNative") {
    group = "build"
    description = "Builds native/field-tetgen into build/field-tetgen (needs cmake and, once, the network)."

    val sourceDir = layout.projectDirectory.dir("native/field-tetgen")
    val script = layout.projectDirectory.file("tools/build_tetgen_native.py")
    val cacheHelper = layout.projectDirectory.file("tools/native_download_cache.py")
    inputs.dir(sourceDir)
    inputs.file(script)
    inputs.file(cacheHelper)
    outputs.dir(layout.buildDirectory.dir("field-tetgen/build"))

    doLast {
        val command = listOf(nativeBuildPython, script.asFile.absolutePath)
        val result = providers.exec {
            commandLine(command)
            isIgnoreExitValue = true
        }
        val code = result.result.get().exitValue
        if (code != 0) {
            throw GradleException(
                "${command.joinToString(" ")} failed with exit code $code:\n" +
                    result.standardOutput.asText.get() + result.standardError.asText.get(),
            )
        }
        logger.lifecycle(result.standardOutput.asText.get().trim())
    }
}

// Build native/field-opennurbs: McNeel's openNURBS behind a flat C ABI, so box code can read Rhino
// .3dm files (afield.geometry.rhino.Rhino3dm) — layers, meshes, curves, text, blocks.
//
// The same shape as buildTetgenNative: the Python script owns the pinned, checksummed source
// tarball and the CMake invocation; openNURBS's own CMakeLists builds the static library that is
// linked whole into the wrapper. Not wired into `check` — a fresh clone has no network guarantee,
// and the .3dm tests skip without the library.
//
//     ./gradlew buildOpenNurbsNative
//     ./gradlew jvmTest --tests 'afield.geometry.rhino.*'
val buildOpenNurbsNative = tasks.register("buildOpenNurbsNative") {
    group = "build"
    description = "Builds native/field-opennurbs into build/field-opennurbs (needs cmake and, once, the network)."

    val sourceDir = layout.projectDirectory.dir("native/field-opennurbs")
    val script = layout.projectDirectory.file("tools/build_opennurbs_native.py")
    val cacheHelper = layout.projectDirectory.file("tools/native_download_cache.py")
    inputs.dir(sourceDir)
    inputs.file(script)
    inputs.file(cacheHelper)
    outputs.dir(layout.buildDirectory.dir("field-opennurbs/build"))

    doLast {
        val command = listOf(nativeBuildPython, script.asFile.absolutePath)
        val result = providers.exec {
            commandLine(command)
            isIgnoreExitValue = true
        }
        val code = result.result.get().exitValue
        if (code != 0) {
            throw GradleException(
                "${command.joinToString(" ")} failed with exit code $code:\n" +
                    result.standardOutput.asText.get() + result.standardError.asText.get(),
            )
        }
        logger.lifecycle(result.standardOutput.asText.get().trim())
    }
}

// Build one optional native geometry library (native/field-<module>): plain CMake, no downloads,
// no third-party packages, and its native test runs as part of the build. Field compiles and runs
// without any of them; afield.geometry.network.NativeGeometry reports which are present.
//
//     ./gradlew buildMorseSmaleNative
//     ./gradlew jvmTest --tests 'afield.geometry.topology.morsesmale.*'
fun registerNativeGeometryBuild(taskName: String, module: String) = tasks.register(taskName) {
    group = "build"
    description = "Builds native/field-$module into build/field-$module and runs its native test (needs cmake)."
    val sourceDir = layout.projectDirectory.dir("native/field-$module")
    val script = layout.projectDirectory.file("tools/build_native_geometry.py")
    inputs.dir(sourceDir)
    inputs.file(script)
    outputs.dir(layout.buildDirectory.dir("field-$module/build"))
    doLast {
        val command = listOf(nativeBuildPython, script.asFile.absolutePath, module)
        val result = providers.exec {
            commandLine(command)
            isIgnoreExitValue = true
        }
        val code = result.result.get().exitValue
        if (code != 0) {
            throw GradleException(
                "${command.joinToString(" ")} failed with exit code $code:\n" +
                    result.standardOutput.asText.get() + result.standardError.asText.get(),
            )
        }
        logger.lifecycle(result.standardOutput.asText.get().trim().lines().last())
    }
}

val buildMorseSmaleNative = registerNativeGeometryBuild("buildMorseSmaleNative", "morse-smale")
val buildPrincipalCurvesNative = registerNativeGeometryBuild("buildPrincipalCurvesNative", "principal-curves")
val buildPolyvectorNative = registerNativeGeometryBuild("buildPolyvectorNative", "polyvector")

// Build native/field-slug, the helper afield.graphics.text.slug.SlugPath shells out to. Explicit opt-in
// like Loris: build.sh fetches the pinned Slughorn revision from GitHub on first run.
val buildSlugNative = tasks.register<Exec>("buildSlugNative") {
    group = "build"
    description = "Builds native/field-slug (pinned Slughorn + C++20), which SlugPath and four.slug.readback need."
    inputs.files("native/field-slug/build.sh", "native/field-slug/main.cpp")
    outputs.file("native/field-slug/build/field-slug")
    commandLine("bash", "native/field-slug/build.sh")
}

// The natives the FIELD_TEST smoke catalog needs that `clean` or a fresh worktree leaves absent.
// The docs set is buildDocsNativePrerequisites; this one is what run_field_tests.py launches against.
tasks.register("buildSmokeNativePrerequisites") {
    group = "build"
    description = "Builds or fetches the native helpers the smoke catalog needs (Steam Audio, field-slug)."
    dependsOn(fetchSteamAudioNatives, buildSlugNative, buildD2LayoutHelper)
}

// native/field-d2-layout, the Go helper behind PetriLayout.TALA and box layout, built where D2Layout looks
// for it. Go is optional: without it this says how to get it and succeeds, and TALA falls back to FORCE.
val buildD2LayoutHelper = tasks.register("buildD2LayoutHelper") {
    group = "build"
    description = "Builds native/field-d2-layout (d2's TALA layout) when a Go toolchain is on PATH; skips otherwise."
    val dir = layout.projectDirectory.dir("native/field-d2-layout").asFile
    val windows = System.getProperty("os.name").lowercase().contains("windows")
    val exe = File(dir, "build/field-d2-layout" + if (windows) ".exe" else "")
    inputs.files(fileTree(dir) { include("*.go", "go.mod", "go.sum") }).withPropertyName("goSources")
    outputs.file(exe).withPropertyName("helper")
    // A skipped run produced nothing, so it must not count as up to date once Go is installed.
    outputs.upToDateWhen { exe.isFile }
    doLast {
        val go = (System.getenv("PATH") ?: "").split(File.pathSeparator)
            .map { File(it, if (windows) "go.exe" else "go") }.firstOrNull { it.canExecute() }
        if (go == null) {
            println("Go not found; PetriLayout.TALA needs it, install Go and re-run ./gradlew buildD2LayoutHelper")
            return@doLast
        }
        val process = ProcessBuilder(go.path, "build", "-o", exe.path, ".").directory(dir).inheritIO().start()
        check(process.waitFor() == 0) { "go build of native/field-d2-layout failed (exit ${process.exitValue()})" }
    }
}

// Explicit opt-in: no ordinary build, check or Field startup downloads/builds Loris.
tasks.register("buildLorisNative") {
    group = "build"
    description = "Builds the optional pinned Loris analysis/resynthesis worker (CMake + C++17)."
    inputs.dir("native/field-loris")
    inputs.file("tools/build_loris_native.py")
    inputs.file("tools/native_download_cache.py")
    outputs.dir(layout.buildDirectory.dir("field-loris/build"))
    doLast {
        val result = providers.exec {
            commandLine(nativeBuildPython, "tools/build_loris_native.py")
            isIgnoreExitValue = true
        }
        if (result.result.get().exitValue != 0) throw GradleException(
            result.standardOutput.asText.get() + result.standardError.asText.get())
        logger.lifecycle(result.standardOutput.asText.get().trim())
    }
}

// Build native/field-paint: claude-paint's `paint` crate (a bristle-brush oil-paint simulation) behind
// a flat C ABI, for afield.graphics.paint.PaintCanvas. It is two libraries over one wrapper, because
// the newer engines mix pigments and save their state differently: field_paint_jvm is engines 1 to 5
// (native/field-paint/vendor/paint) and field_paint10_jvm engines 7 to 10 (vendor/paint10). Each
// vendored crate's VENDORED.md says what it is and what Field added.
//
// Optional and not wired into `check`: it needs cargo, and the first build fetches the crates'
// dependencies from crates.io (pinned by the two Cargo.lock files). The docs page
// (public/docs/paint_canvas.md) declares `requires="paint"`, so buildDocsNativePrerequisites builds
// both. The output is build/field-paint/release, which PaintLibrary searches; -Dafield.paint.library
// and -Dafield.paint10.library (or AFIELD_PAINT_LIBRARY and AFIELD_PAINT10_LIBRARY) point elsewhere.
//
//     ./gradlew buildPaintNative
//     ./gradlew jvmTest --tests 'afield.graphics.paint.PaintCanvasTest'
fun registerPaintLibrary(task: String, manifest: String, library: String, engines: String) = tasks.register<Exec>(task) {
    group = "build"
    description = "Builds native/field-paint's engines $engines into build/field-paint (needs cargo and, once, the network)."
    val sourceDir = layout.projectDirectory.dir("native/field-paint")
    inputs.dir(sourceDir)
    outputs.file(layout.buildDirectory.file("field-paint/release/${System.mapLibraryName(library)}"))
    commandLine(
        "cargo", "build", "--release", "--locked",
        "--manifest-path", sourceDir.file(manifest).asFile.absolutePath,
        "--target-dir", layout.buildDirectory.dir("field-paint").get().asFile.absolutePath,
    )
}
val buildPaint10Native = registerPaintLibrary("buildPaint10Native", "engine10/Cargo.toml", "field_paint10_jvm", "7 to 10")
val buildPaintNative = registerPaintLibrary("buildPaintNative", "Cargo.toml", "field_paint_jvm", "1 to 5")
buildPaintNative.configure { dependsOn(buildPaint10Native) }

// Build native/field-syphon: a flat C ABI over the Syphon framework (BSD-2, pinned by revision in
// native/field-syphon/build.sh), for afield.io.syphon — publishing Field frames to, and receiving
// frames from, Resolume / TouchDesigner / MadMapper / OBS on macOS.
//
// Optional, macOS-only and not wired into `check`: it needs Xcode, and the first build clones the
// Syphon-Framework repository. Output is build/field-syphon (Syphon.framework,
// libfield_syphon.dylib, and the field_syphon_probe test peer), which SyphonLibrary searches;
// -Dafield.syphon.library or AFIELD_SYPHON_LIBRARY point elsewhere.
//
//     ./gradlew buildSyphonNative
//     ./gradlew jvmTest --tests 'afield.io.syphon.SyphonTest'
val buildSyphonNative = tasks.register<Exec>("buildSyphonNative") {
    group = "build"
    description = "Builds native/field-syphon into build/field-syphon (macOS; needs Xcode and, once, the network)."
    val sourceDir = layout.projectDirectory.dir("native/field-syphon")
    inputs.dir(sourceDir)
    outputs.dir(layout.buildDirectory.dir("field-syphon"))
    commandLine(
        "bash", sourceDir.file("build.sh").asFile.absolutePath,
        layout.buildDirectory.dir("field-syphon").get().asFile.absolutePath,
    )
}

// Fetch the pinned subset of tidalcycles/Dirt-Samples the docs' sample clips are rendered from.
//
// Not a native library, but the same kind of dependency: third-party, too large to vendor (~400MB
// for the whole set), and required by documentation captures. tools/fetch_dirt_samples.py reads
// the folder list, commit and per-file SHA-256s from the manifest the JVM also reads
// (src/jvmMain/resources/afield/four/synth/dirt-samples-pinned.json), seeds from a local Tidal quark
// when its bytes match, downloads the rest file by file, and verifies all of them. The result is
// the per-user native download cache, which DirtRender.pinnedSampleRoot() finds. A render that
// needs it and does not have it fails with this task's name in the message; there is no fallback.
//
//     ./gradlew fetchDocsDirtSamples
val fetchDocsDirtSamples = tasks.register("fetchDocsDirtSamples") {
    group = "documentation"
    description = "Fetches the pinned Dirt-Samples folders the docs render (~6MB, checksummed, shared across worktrees)."

    val script = layout.projectDirectory.file("tools/fetch_dirt_samples.py")
    val manifest = layout.projectDirectory.file("src/jvmMain/resources/afield/four/synth/dirt-samples-pinned.json")
    inputs.file(script)
    inputs.file(manifest)
    inputs.file(layout.projectDirectory.file("tools/native_download_cache.py"))
    // The output is outside the build directory (a per-user cache), so let the script decide.
    outputs.upToDateWhen { false }

    doLast {
        val command = listOf(nativeBuildPython, script.asFile.absolutePath) +
            if (gradle.startParameter.isOffline) listOf("--check") else emptyList()
        val result = providers.exec {
            commandLine(command)
            isIgnoreExitValue = true
        }
        val code = result.result.get().exitValue
        if (code != 0) {
            throw GradleException(
                "${command.joinToString(" ")} failed with exit code $code:\n" +
                    result.standardOutput.asText.get() + result.standardError.asText.get(),
            )
        }
        logger.lifecycle(result.standardOutput.asText.get().trim())
    }
}

// The tiny-voca speech model and its phonemizer's data files, which spectral_examples.md's speech
// clips need. speak(...) fetches them on first use; afield.audio.synth.FetchSpeechModels is that
// fetch on its own, reading the same pinned URLs and digests. Skipped once both the model and the
// lexicon are in the ONNX cache (AFIELD_ONNX_CACHE_ROOT, else ~/.afield/onnx/models).
//
//     ./gradlew fetchDocsSpeechModels
tasks.register<JavaExec>("fetchDocsSpeechModels") {
    javaLauncher.set(javaToolchains.fieldLauncher())
    group = "documentation"
    description = "Fetches the tiny-voca speech model and phonemizer data the docs' speech clips use (checksummed)."
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.audio.synth.FetchSpeechModels")
    workingDir = projectDir
    jvmArgs(requiredRunJvmArgs())
    val onnxRoot = System.getenv("AFIELD_ONNX_CACHE_ROOT")?.takeIf { it.isNotBlank() }?.let(::File)
        ?: File(System.getProperty("user.home"), ".afield/onnx/models")
    onlyIf("the tiny-voca model or lexicon is not cached yet") {
        !File(onnxRoot, "tiny-voca/model.onnx").isFile || !File(onnxRoot, "tiny-voca/phonemizer/lexicon.tsv").isFile
    }
}

// Build libpd — Pure Data as a C library — into build/field-libpd, for afield.audio.pd.
//
// There is no wrapper: afield.audio.pd binds z_libpd.h directly through FFM. The script shallow-clones
// one pinned libpd tag (and its pure-data submodule) into the per-user native download cache,
// checks both commit hashes, and builds the multi-instance variant (PD_MULTI=ON) that PdInstance
// requires. Optional like TetGen and not wired into `check`; the libpd tests skip without it.
//
//     ./gradlew buildLibpdNative
//     ./gradlew jvmTest --tests 'afield.audio.pd.PdTest'
val buildLibpdNative = tasks.register("buildLibpdNative") {
    group = "build"
    description = "Builds libpd (multi-instance) into build/field-libpd (needs cmake, git and, once, the network)."

    val script = layout.projectDirectory.file("tools/build_libpd_native.py")
    val cacheHelper = layout.projectDirectory.file("tools/native_download_cache.py")
    inputs.file(script)
    inputs.file(cacheHelper)
    outputs.dir(layout.buildDirectory.dir("field-libpd/build"))

    doLast {
        val command = listOf(nativeBuildPython, script.asFile.absolutePath)
        val result = providers.exec {
            commandLine(command)
            isIgnoreExitValue = true
        }
        val code = result.result.get().exitValue
        if (code != 0) {
            throw GradleException(
                "${command.joinToString(" ")} failed with exit code $code:\n" +
                    result.standardOutput.asText.get() + result.standardError.asText.get(),
            )
        }
        logger.lifecycle(result.standardOutput.asText.get().trim().lines().last())
    }
}

// Build libcsound — Csound as a C library — into build/field-csound, for afield.audio.csound.
//
// No wrapper: afield.audio.csound binds csound.h directly through FFM. The script downloads one pinned,
// checksummed Csound release tarball into the per-user native download cache and builds only the
// library (no frontends, drivers or plugin opcodes). Needs cmake, flex, bison and libsndfile.
// Optional like libpd and not wired into `check`; the Csound tests skip without it.
//
//     ./gradlew buildCsoundNative
//     ./gradlew jvmTest --tests 'afield.audio.csound.*'
val buildCsoundNative = tasks.register("buildCsoundNative") {
    group = "build"
    description = "Builds libcsound into build/field-csound (needs cmake, flex, bison, libsndfile and, once, the network)."

    val script = layout.projectDirectory.file("tools/build_csound_native.py")
    val cacheHelper = layout.projectDirectory.file("tools/native_download_cache.py")
    inputs.file(script)
    inputs.file(cacheHelper)
    outputs.dir(layout.buildDirectory.dir("field-csound/build"))

    doLast {
        val command = listOf(nativeBuildPython, script.asFile.absolutePath)
        val result = providers.exec {
            commandLine(command)
            isIgnoreExitValue = true
        }
        val code = result.result.get().exitValue
        if (code != 0) {
            throw GradleException(
                "${command.joinToString(" ")} failed with exit code $code:\n" +
                    result.standardOutput.asText.get() + result.standardError.asText.get(),
            )
        }
        logger.lifecycle(result.standardOutput.asText.get().trim().lines().last())
    }
}

// Write src/commonMain/resources/csound-vocabulary.json from libcsound's own opcode list
// (csoundNewOpcodeList): what a Csound box completes against. Needs a built libcsound
// (buildCsoundNative); CsoundVocabularyTest fails when the committed file has drifted from it.
tasks.register<JavaExec>("generateCsoundVocabulary") {
    group = "documentation"
    description = "Regenerates csound-vocabulary.json from the built libcsound's opcode list."
    javaLauncher.set(javaToolchains.fieldLauncher())
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.audio.csound.CsoundVocabulary")
    jvmArgs("-XX:+UnlockExperimentalVMOptions")
    jvmArgs(requiredRunJvmArgs())
    workingDir = projectDir
}

// Build native/ken-ceres against a Ceres found by CMake's find_package — on macOS, the Homebrew
// one. Seconds rather than minutes, which is what you want while changing the wrapper; the result
// carries /opt/homebrew in its load commands, so it is not the one to ship (see
// buildCeresRedistributable for that).
//
// This is deliberately not wired into `check` or into the smoke tasks: it needs a system Ceres
// (`brew install ceres-solver`) that a fresh clone will not have. Run it by hand, then point the
// runtime at the result:
//
//     ./gradlew buildCeresNative
//     ./gradlew smokeCeres -PceresLibrary=build/ken-ceres/libken_ceres_jvm.dylib
val buildCeresNative = tasks.register("buildCeresNative") {
    group = "build"
    description = "Builds native/ken-ceres into build/ken-ceres (needs cmake and a system Ceres)."

    val sourceDir = layout.projectDirectory.dir("native/ken-ceres")
    val buildDir = layout.buildDirectory.dir("ken-ceres")
    inputs.dir(sourceDir)
    outputs.file(ceresNativeBuilt)

    doLast {
        val out = buildDir.get().asFile
        out.mkdirs()
        listOf(
            listOf("cmake", "-S", sourceDir.asFile.absolutePath, "-B", out.absolutePath, "-DCMAKE_BUILD_TYPE=Release"),
            listOf("cmake", "--build", out.absolutePath, "--parallel"),
        ).forEach { command ->
            val result = providers.exec {
                commandLine(command)
                isIgnoreExitValue = true
            }
            val code = result.result.get().exitValue
            if (code != 0) {
                throw GradleException(
                    "${command.joinToString(" ")} failed with exit code $code:\n" +
                        result.standardOutput.asText.get() + result.standardError.asText.get(),
                )
            }
        }
        logger.lifecycle("ken_ceres_jvm -> ${ceresNativeBuilt.get().asFile.absolutePath}")
    }
}

// The redistributable counterpart of `buildCeresNative`: same wrapper, but statically linked against
// a Ceres built from pinned source, so `otool -L` shows only libc++ and libSystem. This is the one
// the runtime looks for by default, and nothing is committed, so a fresh clone runs this once before
// any solver feature works. See tools/build_ceres_native.py, which owns the version
// pins, the checksums, and the self-containment assertion.
//
// Also not wired into `check`: it needs the network on its first run, and building Ceres takes
// minutes where `buildCeresNative` takes seconds. Reach for it when you intend to *ship* an artifact;
// reach for buildCeresNative while iterating on the wrapper.
//
//     ./gradlew buildCeresRedistributable
//     ./gradlew smokeCeres -PceresLibrary=build/ken-ceres-redistributable/libken_ceres_jvm.dylib
val buildCeresRedistributable = tasks.register("buildCeresRedistributable") {
    group = "build"
    description = "Builds a self-contained ken_ceres_jvm from pinned Ceres/Eigen source (needs cmake, network on first run)."

    val script = layout.projectDirectory.file("tools/build_ceres_native.py")
    val cacheHelper = layout.projectDirectory.file("tools/native_download_cache.py")
    val sourceDir = layout.projectDirectory.dir("native/ken-ceres")
    inputs.dir(sourceDir)
    inputs.file(script)
    inputs.file(cacheHelper)
    outputs.file(ceresRedistributable)

    doLast {
        // `python3` everywhere but Windows, where the launcher is `python`. Both are what
        // tools/ci_ceres_abi.py is invoked as in .github/workflows/ceres-abi.yml.
        val python = if (System.getProperty("os.name").lowercase().contains("windows")) "python" else "python3"
        val result = providers.exec {
            commandLine(python, script.asFile.absolutePath)
            isIgnoreExitValue = true
        }
        val out = result.standardOutput.asText.get()
        val err = result.standardError.asText.get()
        val code = result.result.get().exitValue
        if (code != 0) {
            throw GradleException("${script.asFile.name} failed with exit code $code:\n$out$err")
        }
        out.trim().lines().forEach { logger.lifecycle(it) }
    }
}

// One callable preparation gate for every native dependency declared by a documentation fence.
// Ceres, TetGen, openNURBS, SolidCraft, libpd, the native browser bridge and the Electron runtime are built here, and the
// pinned Dirt-Samples subset is fetched; Manifold and
// JEP remain system/interpreter dependencies and the checker reports their exact resolved paths
// and remedies. The source archives used by the downloaded builds live in the shared per-user
// cache owned by tools/native_download_cache.py.
//
// The last two joined this list on 2026-09-25, after a clean nightly CI build spent 3h47m reaching
// `puppet_browser.md` and failed there — twice, on two different artifacts, each revealed only by
// fixing the one before it. `buildFieldBrowserBridge`'s dylib lives under `build/` and `clean`
// deletes it; `electronInstall`'s runtime lives under `electron/node_modules/` and a fresh
// worktree simply never had it. Neither is rebuilt by anything on the compile or docs path, and
// the page declared no `requires=` at all, so the preflight that exists precisely to catch this
// could not see either of them. The bridge is skipped on Windows, where
// BrowserHandleTransport.forThisPlatform has no producer bridge to offer.
// The system tools and libraries those native builds need (flex, cargo, OpenCV, ...), checked before
// any of them starts, so a fresh Linux install hears about all of them at once with one install line.
val docsNativeTaskNames = listOf(
    "buildCeresRedistributable", "buildTetgenNative", "buildOpenNurbsNative", "buildMorseSmaleNative",
    "buildPrincipalCurvesNative", "buildPolyvectorNative", "buildPaintNative", "buildLibpdNative",
    "buildCsoundNative", "buildFieldBrowserBridge", "electronInstall", "fetchDocsDirtSamples",
    "fetchSteamAudioNatives", "buildLorisNative", "buildD2LayoutHelper", "buildSolidCraftNative",
    "buildManifoldNative", "fetchDocsSpeechModels", "prepareMeshoptimizer",
)
val checkDocsSystemPrerequisites = tasks.register<Exec>("checkDocsSystemPrerequisites") {
    group = "documentation"
    description = "Fails, with one install command, if the system tools and libraries the docs native prerequisites build with are missing (Linux)."
    commandLine(rootPythonCommand + listOf("tools/check_docs_system_prerequisites.py"))
}

tasks.register<Exec>("buildDocsNativePrerequisites") {
    group = "documentation"
    description = "Builds and verifies all native dependencies required by documentation captures."
    dependsOn(checkDocsSystemPrerequisites)
    dependsOn(docsNativeTaskNames)
    commandLine(rootPythonCommand + listOf("tools/check_docs_native_prerequisites.py"))
}
tasks.matching { it.name in docsNativeTaskNames }.configureEach { mustRunAfter(checkDocsSystemPrerequisites) }

val smokeCeresGeometryPrimitives = tasks.register<JavaExec>("smokeCeresGeometryPrimitives") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresGeometryPrimitivesSmokeKt",
        "Runs the Ceres FFM geometry primitive smoke example.",
    )
}

val smokeCeresArchitecturalDsl = tasks.register<JavaExec>("smokeCeresArchitecturalDsl") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresArchitecturalDslSmokeKt",
        "Runs the Ceres architectural DSL smoke example.",
    )
}

val smokeCeresInteractionExamples = tasks.register<JavaExec>("smokeCeresInteractionExamples") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresInteractionExamplesKt",
        "Runs the Ceres interaction examples smoke suite.",
    )
}

// A session built on one thread and solved and closed on another, closed twice: the house sketch's runloop rebuild.
val smokeCeresCrossThreadClose = tasks.register<JavaExec>("smokeCeresCrossThreadClose") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresCrossThreadCloseSmokeKt",
        "Runs the Ceres smoke that solves and closes a native session off the thread that built it.",
    )
}

// Solver options, the summary, a selectable loss, and the midsphere/global constraint family.
val smokeCeresSolverOptions = tasks.register<JavaExec>("smokeCeresSolverOptions") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresSolverOptionsSmokeKt",
        "Runs the Ceres solver-options smoke: midsphere constraints, options, summary, error channel.",
    )
}

// Same plan, both realizers, on a ladder of Conway solids.
tasks.register<JavaExec>("ceresPolytopeComparison") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresPolytopeRealizerComparisonKt",
        "Compares the Kotlin and Ceres polyhedron realizers on the same relaxation plans.",
    )
    group = "application"
}

// Prints the shape of the Ceres problem behind each canonical realization.
tasks.register<JavaExec>("ceresRealizerDiagnostic") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresRealizerDiagnosticKt",
        "Reports parameter/residual counts for the Ceres polyhedron realizer.",
    )
    group = "application"
}

// Plane parameterisation and rotation gauge, measured.
tasks.register<JavaExec>("ceresPlaneFormulationStudy") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresPlaneFormulationStudyKt",
        "Measures PLANAR vs PLANAR_HESSE vs PLANAR_FIT, with and without a rotation gauge.",
    )
    group = "application"
}

// Checks the Ceres realizer reaches a real canonical form, not just a small residual.
val smokeCeresCanonical = tasks.register<JavaExec>("smokeCeresCanonical") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresCanonicalVerificationKt",
        "Verifies the three canonical conditions on the Ceres realizer's output.",
    )
}

// The residual expression VM: equivalence with the hand-written opcodes, DAG sharing, validation,
// and the Thomson problem — which no opcode in the vocabulary can express.
val smokeCeresExpression = tasks.register<JavaExec>("smokeCeresExpression") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresExpressionSmokeKt",
        "Runs the Ceres residual-expression VM smoke.",
    )
}

// Where the time in relaxWithCeres goes: program mapping vs native compile vs solve. Needs the v2
// wrapper. This is the measurement behind relaxWithCeres' KDoc note about repeated solves.
tasks.register<JavaExec>("ceresRealizerCacheCost") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresRealizerCacheCostKt",
        "Measures how much of a relaxWithCeres call a cached native program could remove.",
    )
    group = "application"
}

// Free variables and manifolds in the expression VM: PLANAR_HESSE re-derived as a Kotlin expression
// over the whole kk family, plus closed-form fits whose unknowns are not points at all.
val smokeCeresExpressionVariables = tasks.register<JavaExec>("smokeCeresExpressionVariables") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresExpressionVariablesSmokeKt",
        "Runs the Ceres expression free-variable smoke: PLANAR_HESSE in Kotlin, manifolds, fits.",
    )
}

// What the expression VM costs against the equivalent hand-written functor.
tasks.register<JavaExec>("ceresExpressionCost") {
    configureCeresSmokeTask(
        "afield.examples.ceres.CeresExpressionCostKt",
        "Times the residual-expression VM against the equivalent native opcode.",
    )
    group = "application"
}

// The Brief notation, solved through the real backend against answers worked out on paper. Every case
// is over-determined on purpose, so what is checked is the weighted *compromise* rather than that the
// solver converged — see the file header. Deliberately not a jvmTest: a JUnit test would have to skip
// when the optional native library is absent, and a test that skips is silently green.
val smokeBrief = tasks.register<JavaExec>("smokeBrief") {
    configureCeresSmokeTask(
        "afield.examples.brief.BriefSolveSmokeKt",
        "Solves Brief notation programs through Ceres and checks them against analytic answers.",
    )
}

tasks.register("smokeCeres") {
    group = "verification"
    description = "Runs all Ceres FFM smoke examples."
    // All of them: before there was one committed ABI v1 artifact and the newer smokes could not
    // run against it, so they were left out of here. There is one wrapper now.
    dependsOn(
        smokeCeresGeometryPrimitives,
        smokeCeresArchitecturalDsl,
        smokeCeresInteractionExamples,
        smokeCeresCrossThreadClose,
        smokeCeresSolverOptions,
        smokeCeresCanonical,
        smokeCeresExpression,
        smokeCeresExpressionVariables,
        smokeBrief,
    )
}

// The Manifold binding's smoke. Deliberately much thinner than the Ceres block above it, because the
// two optional native dependencies are shaped differently: Ceres needs a wrapper this repo builds and
// a `-D` pointing at it, while Manifold ships its own C ABI (`libmanifoldc`) that `brew install
// manifold` puts somewhere ManifoldLibrary already looks (where there is no package, as on Ubuntu,
// buildManifoldNative below builds one into a place it also looks). So there is nothing to point
// at and no artifact to declare as an input — and the smoke skips cleanly, exit code 0, when the
// library is absent, since a clone without it must still pass `check`.
//
//     brew install manifold          # once (Linux: ./gradlew buildManifoldNative)
//     ./gradlew smokeManifold
tasks.register<JavaExec>("smokeManifold") {
    javaLauncher.set(javaToolchains.fieldLauncher())
    group = "verification"
    description = "Runs the Manifold FFM smoke: exact volumes, booleans, offsets, level-set upcalls."
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.geometry.solid.manifold.ManifoldSmokeTest")
    workingDir = projectDir
    jvmArgs(requiredRunJvmArgs())
}

// Manifold where no package manager has it (Ubuntu 26.04): the pinned release with its C binding,
// built into build/field-manifold/install, the last place ManifoldLibrary looks. When a system
// libmanifoldc is already where ManifoldLibrary looks first (Homebrew, /usr/local, ...), the
// script says so and builds nothing; --force builds anyway.
//
//     ./gradlew buildManifoldNative
tasks.register<Exec>("buildManifoldNative") {
    group = "build"
    description = "Builds Manifold 3.5.5's libmanifoldc into build/field-manifold/install, unless a system one exists (needs cmake)."
    inputs.file("tools/build_manifold_native.py")
    commandLine(listOf(nativeBuildPython, "tools/build_manifold_native.py"))
}

// SolidCraft is an opt-in native CAD dependency. Neither compilation nor `check` fetches Rust
// sources or builds the bridge. The smoke is the explicit entry point for a first installation.
val buildSolidCraftNative = tasks.register<Exec>("buildSolidCraftNative") {
    group = "build"
    description = "Builds the optional SolidCraft Rust/FFM bridge from pinned source."
    workingDir = projectDir
    commandLine(if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3", "tools/build_solidcraft_native.py")
}

tasks.register<JavaExec>("smokeSolidCraft") {
    javaLauncher.set(javaToolchains.fieldLauncher())
    group = "verification"
    description = "Builds the optional SolidCraft bridge and checks parameter editing, mesh, STEP export and built sketches, sweeps and surfaces."
    dependsOn(buildSolidCraftNative)
    classpath = sourceSets["jvmMain"].runtimeClasspath
    mainClass.set("afield.geometry.solid.solidcraft.SolidCraftSmokeTest")
    workingDir = projectDir
    jvmArgs(requiredRunJvmArgs())
}

tasks.register<JavaExec>("runfilestore") {
    javaLauncher.set(javaToolchains.fieldLauncher())
    group = "application"
    description = "Runs AI4 filestore CLI"

    classpath = sourceSets["jvmMain"].runtimeClasspath

    mainClass.set("afield.ai.knowledge.AI4FilestoreCliKt")
    standardInput = System.`in`
}

tasks.register<JavaExec>("improveAiToolUse") {
    javaLauncher.set(javaToolchains.fieldLauncher())
    group = "application"
    description = "Runs AI4 tool-use log review and prompt/tool-description improvement CLI"

    classpath = sourceSets["jvmMain"].runtimeClasspath

    mainClass.set("afield.ai.tools.tooluse.AiToolUseImprovementCliKt")
    standardInput = System.`in`
}

tasks.register<JavaExec>("improveAiToolUseDryRun") {
    javaLauncher.set(javaToolchains.fieldLauncher())
    group = "application"
    description = "Runs AI4 tool-use improvement CLI without writing source files"

    classpath = sourceSets["jvmMain"].runtimeClasspath

    mainClass.set("afield.ai.tools.tooluse.AiToolUseImprovementCliKt")
    args("--dry-run")
    standardInput = System.`in`
}


	val generateLocalKeystore = tasks.register("generateLocalKeystore") {
		group = "application"
		description = "Generates a self-signed PKCS12 keystore for local HTTPS (config/field4-local.p12)."

		val javaLauncher = javaToolchains.fieldLauncher()

    val keystoreFile = layout.projectDirectory.file("config/field4-local.p12").asFile
    outputs.file(keystoreFile)
    inputs.property("javaHome", javaLauncher.map { it.metadata.installationPath.asFile })

    doLast {
        if (keystoreFile.exists()) {
            logger.lifecycle("Keystore already exists at ${keystoreFile}; delete it to regenerate.")
            return@doLast
        }

        keystoreFile.parentFile.mkdirs()

        val javaHome = javaLauncher.get().metadata.installationPath.asFile
        val keytoolName = if (System.getProperty("os.name").lowercase().contains("windows")) "keytool.exe" else "keytool"
        val keytoolPath = javaHome.toPath().resolve("bin").resolve(keytoolName).toFile()

        if (!keytoolPath.exists()) {
            throw GradleException("keytool not found at ${keytoolPath.absolutePath}")
        }

        val exit = ProcessBuilder(
            keytoolPath.absolutePath,
            "-genkeypair",
            "-alias", "field4",
            "-keyalg", "RSA",
            "-storetype", "PKCS12",
            "-keystore", keystoreFile.absolutePath,
            "-storepass", "changeit",
            "-keypass", "changeit",
            "-dname", "CN=localhost",
            "-validity", "3650",
            "-ext", "SAN=dns:localhost,ip:127.0.0.1"
        )
            .directory(projectDir)
            .inheritIO()
            .start()
            .waitFor()
        if (exit != 0) {
            throw GradleException("keytool failed with exit code $exit")
        }
    }
}

tasks.named<JavaExec>("runJvm").configure {
    dependsOn(generateLocalKeystore)
}


tasks.named("jvmDistTar") {
    enabled = false
}

tasks.named("jvmDistZip") {
    enabled = false
}

// Explicit optional preparation: ordinary compilation/startup never downloads NR assets.
tasks.register<Exec>("fetchOpenDlssNrWeights") {
    group="build"
    description="Fetch and verify the pinned OpenDLSS-NR model into the shared native cache"
    commandLine(rootPythonCommand+listOf("tools/build_opendlssnr.py","--weights-only")+
        if(gradle.startParameter.isOffline)listOf("--offline") else emptyList())
}
tasks.register<Exec>("buildOpenDlssNrNative") {
    group="build"
    description="Build the optional Vulkan OpenDLSS-NR adapter and kernels"
    commandLine(rootPythonCommand+listOf("tools/build_opendlssnr.py")+
        if(gradle.startParameter.isOffline)listOf("--offline") else emptyList())
}
tasks.register("buildOpenDlssNr") {
    group="build"
    description="Prepare the optional OpenDLSS-NR library, kernels and weights"
    dependsOn("buildOpenDlssNrNative")
}

// Selected explicitly by first-run's sentence-diagram extra; normal drawing needs no parser.
tasks.register<Exec>("prepareSentenceParser") {
    group = "optional"
    description = "Install the separate Stanza parser environment, download English models and verify CPU inference."
    commandLine(nativeBuildPython, "tools/prepare_sentence_parser.py")
}

tasks.register<Exec>("prepareNovelty") {
    group = "optional"
    description = "Install the separate novelty image-explorer environment (optional/novelty) and verify a CPU ingest."
    commandLine(nativeBuildPython, "tools/prepare_novelty.py")
}

tasks.register<Exec>("buildKosmicKrispMeshNative") {
    group = "build"
    description = "Build and test the optional direct mesh Vulkan driver on Apple silicon."
    commandLine(resolvedUvExecutable, "run", "--no-project", "--script", "tools/build_kosmickrisp_mesh.py")
}
