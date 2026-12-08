pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version ("1.0.0")
}
rootProject.name = "afield"

include(":tools:linalg-generator")
include(":tools:linalg-bench")
include(":tools:imaging-bench")

// --- Honour `.field-backdoor/verification.lock` -------------------------------------------------
// The smoke, UI-regression and docs wrappers (tools/verification_runtime.py `verification_lock`)
// serialise themselves on this file because two builds in one checkout corrupt shared Kotlin class
// output and incremental-compiler backups. A raw `./gradlew` used to ignore it, so AGENTS.md asked
// agents not to run one alongside a wrapper. This makes Gradle ask instead: while another live
// process holds the lock, wait (printing the owner) or, with AFIELD_VERIFICATION_LOCK=fail, stop.
//
// - Builds the lock owner spawns carry AFIELD_VERIFICATION_LOCK_OWNER=<owner pid> and go straight
//   through; that is how the wrapper's own `runJvm` avoids waiting on itself.
// - A lock whose pid is dead, or whose pid was reused by a process started after the lock was
//   taken, is stale and ignored. The file is only telemetry: the real lock is the owner's flock.
// - AFIELD_VERIFICATION_LOCK=off disables the check; IDE sync never waits.
// - The wait has no limit: a give-up after a fixed time turned a long guard ahead in the queue into
//   a red of its own. AFIELD_VERIFICATION_LOCK_WAIT_SEC, when set, bounds it and the build fails after.
run {
    val mode = providers.environmentVariable("AFIELD_VERIFICATION_LOCK").orNull?.trim()?.lowercase() ?: "wait"
    val ideSync = System.getProperty("idea.sync.active") == "true"
    val lockFile = settingsDir.resolve(".field-backdoor/verification.lock")
    if (mode != "off" && !ideSync && lockFile.isFile) {
        val ownerMarker = providers.environmentVariable("AFIELD_VERIFICATION_LOCK_OWNER").orNull?.trim()
        val maxWaitSec = providers.environmentVariable("AFIELD_VERIFICATION_LOCK_WAIT_SEC").orNull
            ?.toLongOrNull()

        /** The live other owner's description, or null when the lock is free, stale, or ours. */
        fun liveForeignOwner(): String? {
            val text = runCatching { lockFile.readText() }.getOrNull()?.trim().orEmpty()
            if (text.isEmpty()) return null
            val pid = Regex("\"pid\"\\s*:\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: return null
            if (pid.toString() == ownerMarker || pid == ProcessHandle.current().pid()) return null
            val handle = ProcessHandle.of(pid).orElse(null) ?: return null
            if (!handle.isAlive) return null
            val started = Regex("\"started\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1)
            val lockTakenAt = started?.let {
                runCatching {
                    java.time.OffsetDateTime.parse(
                        it, java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxx")
                    ).toInstant()
                }.getOrNull()
            }
            val processStart = handle.info().startInstant().orElse(null)
            // A pid reused by a process that began after the lock was written is not the owner.
            if (lockTakenAt != null && processStart != null && processStart.isAfter(lockTakenAt.plusSeconds(2))) return null
            return text
        }

        var owner = liveForeignOwner()
        if (owner != null) {
            val offHint = "Set AFIELD_VERIFICATION_LOCK=off to build anyway (risks corrupting this " +
                "checkout's Kotlin outputs)"
            val hint = "$offHint, or AFIELD_VERIFICATION_LOCK=fail to stop instead of waiting."
            if (mode == "fail") {
                throw GradleException(
                    "This checkout's verification lock is held by $owner -- a smoke/UI/docs " +
                        "verification is building from these outputs right now. Wait for it, " +
                        "or use another checkout. $offHint."
                )
            }
            val startedAt = System.nanoTime()
            var nextReport = 0L
            while (owner != null) {
                val waited = (System.nanoTime() - startedAt) / 1_000_000_000L
                if (maxWaitSec != null && waited >= maxWaitSec) {
                    throw GradleException(
                        "Gave up after ${waited}s waiting for this checkout's verification lock, " +
                            "held by $owner. $hint"
                    )
                }
                if (waited >= nextReport) {
                    println("WAIT gradle: waiting on verification lock held by $owner for ${waited / 60} min" +
                        (maxWaitSec?.let { " (limit ${it}s)" } ?: "") + ". $hint")
                    nextReport = waited + 60
                }
                Thread.sleep(500)
                owner = liveForeignOwner()
            }
            println("gradle: verification lock released; continuing.")
        }
    }
}

// --- Take `.field-backdoor/gradle-build.lock` for the length of the build ------------------------
// The check above only waits on a Python wrapper; it never takes a lock, so two raw ./gradlew builds
// in one checkout ran together. On 2026-11-28 that crashed compileKotlinJs (Fir2Ir) while another
// agent's checkBoxCodeCompiles compiled into the same build/ directory. Every root build now holds an
// exclusive OS lock (FileChannel.lock: released by the kernel if the daemon dies, so never stale) from
// settings evaluation until the build finishes.
//
// - The same AFIELD_VERIFICATION_LOCK modes apply: wait (default), fail, off; IDE sync never takes it.
// - A task that serves or runs an app releases it as it starts, because the app's lifetime is not a
//   build: every task in the `application` group (runJvm, runDesktop, the run* demos), and any task
//   that sets `extra["afield.releasesBuildLock"] = true`. Checks, generators and tests keep it: they
//   load classes from build/ lazily, and a build rewriting them mid-run breaks them.
// - Processes the build forks (Exec/JavaExec/Test) carry AFIELD_GRADLE_BUILD_LOCK_TOKEN; a nested
//   ./gradlew in this checkout that sees the holder's token goes through instead of deadlocking.
// - The lock file's text names the holder (pid, command, tasks, start); waiting builds print it, and
//   `tools/verification_runtime.py` (`gradle_build_lock_holder`) reports it when a wrapper starts.
abstract class CheckoutBuildLock : org.gradle.api.services.BuildService<org.gradle.api.services.BuildServiceParameters.None>, AutoCloseable {
    @Volatile var channel: java.nio.channels.FileChannel? = null
    @Volatile var lock: java.nio.channels.FileLock? = null

    @Synchronized
    override fun close() {
        runCatching { channel?.truncate(0) }
        runCatching { lock?.release() }
        runCatching { channel?.close() }
        lock = null
        channel = null
    }
}

run {
    val mode = providers.environmentVariable("AFIELD_VERIFICATION_LOCK").orNull?.trim()?.lowercase() ?: "wait"
    val ideSync = System.getProperty("idea.sync.active") == "true"
    val lockFile = settingsDir.resolve(".field-backdoor/gradle-build.lock")
    val inheritedToken = providers.environmentVariable("AFIELD_GRADLE_BUILD_LOCK_TOKEN").orNull?.trim()
    val heldText = runCatching { lockFile.readText() }.getOrNull().orEmpty()
    val nested = !inheritedToken.isNullOrEmpty() && heldText.contains("\"token\":\"$inheritedToken\"")
    if (mode != "off" && !ideSync && !nested) {
        lockFile.parentFile.mkdirs()
        val maxWaitSec = providers.environmentVariable("AFIELD_VERIFICATION_LOCK_WAIT_SEC").orNull
            ?.toLongOrNull()
        val channel = java.nio.channels.FileChannel.open(
            lockFile.toPath(),
            java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.READ,
            java.nio.file.StandardOpenOption.WRITE,
        )
        fun holder(): String = runCatching { lockFile.readText().trim() }.getOrNull()?.ifEmpty { null }
            ?: "another Gradle build"
        val startedAt = System.nanoTime()
        var nextReport = 0L
        var lock: java.nio.channels.FileLock? = null
        while (lock == null) {
            lock = try { channel.tryLock() } catch (_: java.nio.channels.OverlappingFileLockException) { null }
            if (lock != null) break
            val waited = (System.nanoTime() - startedAt) / 1_000_000_000L
            val hint = "Set AFIELD_VERIFICATION_LOCK=off to build anyway (risks corrupting this checkout's Kotlin outputs)."
            if (mode == "fail") {
                channel.close()
                throw GradleException("Another Gradle build in this checkout holds ${lockFile.name}: ${holder()}. $hint")
            }
            if (maxWaitSec != null && waited >= maxWaitSec) {
                channel.close()
                throw GradleException("Gave up after ${waited}s waiting for ${lockFile.name}, held by ${holder()}. $hint")
            }
            if (waited >= nextReport) {
                println("WAIT gradle: waiting on ${holder()} (holds ${lockFile.name}) for ${waited / 60} min" +
                    (maxWaitSec?.let { " (limit ${it}s)" } ?: "") + ".")
                nextReport = waited + 60
            }
            Thread.sleep(500)
        }
        if ((System.nanoTime() - startedAt) > 1_000_000_000L) println("gradle: ${lockFile.name} acquired; continuing.")
        val token = java.util.UUID.randomUUID().toString()
        val requested = gradle.startParameter.taskNames.joinToString(" ").replace("\\", "/").replace("\"", "'")
        val stamp = java.time.OffsetDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxx"))
        val text = "{\"pid\":${ProcessHandle.current().pid()},\"label\":\"gradle\",\"token\":\"$token\"," +
            "\"command\":\"gradle $requested\",\"cwd\":\"${settingsDir.path.replace("\\", "/")}\"," +
            "\"started\":\"$stamp\",\"tasks\":\"$requested\"}"
        channel.truncate(0)
        channel.write(java.nio.ByteBuffer.wrap(text.toByteArray()), 0)
        channel.force(false)
        val service = gradle.sharedServices.registerIfAbsent("checkoutBuildLock", CheckoutBuildLock::class.java) {}.get()
        service.channel = channel
        service.lock = lock
        gradle.allprojects(Action<Project> {
            tasks.configureEach(Action<Task> {
                (this as? org.gradle.process.ProcessForkOptions)?.environment("AFIELD_GRADLE_BUILD_LOCK_TOKEN", token)
                doFirst(Action<Task> {
                    val marked = extensions.extraProperties.let { it.has("afield.releasesBuildLock") && it.get("afield.releasesBuildLock") == true }
                    if (group == "application" || marked) {
                        logger.lifecycle("gradle: $path runs an app; releasing ${lockFile.name} for other builds.")
                        service.close()
                    }
                })
            })
        })
    }
}

// --- Materialize cached Git LFS build inputs --------------------------------------------------
// Some worktree creators deliberately skip LFS smudging. A pointer is Git-clean but is not a
// compiler JAR or a Kotlin/JS library, and otherwise fails later as "zip END header not found".
// Checkout only pointer files in libs/ and only from the local LFS cache: never download during a
// build or overwrite a real/edited file. Verify the result because `git lfs checkout` can exit 0
// even when an object is missing. This also covers raw Gradle and IDE builds that bypass field.sh.
run {
    val pointerHeader = "version https://git-lfs.github.com/spec/v1"
    fun isLfsPointer(file: java.io.File): Boolean = file.isFile && file.length() in 1..1024 &&
        runCatching { file.bufferedReader().use { it.readLine() == pointerHeader } }.getOrDefault(false)
    val pointers = settingsDir.resolve("libs").listFiles().orEmpty()
        .filter { (it.extension == "jar" || it.extension == "klib") && isLfsPointer(it) }
        .sortedBy { it.name }
    if (pointers.isNotEmpty()) {
        val paths = pointers.map { "libs/${it.name}" }
        val result = runCatching {
            ProcessBuilder(listOf("git", "lfs", "checkout", "--") + paths)
                .directory(settingsDir).redirectErrorStream(true).start().let { process ->
                    val output = process.inputStream.bufferedReader().use { it.readText() }
                    process.waitFor() to output.trim()
                }
        }
        val missing = pointers.filter(::isLfsPointer).map { "libs/${it.name}" }
        if (result.getOrNull()?.first != 0 || missing.isNotEmpty()) {
            val detail = result.exceptionOrNull()?.message ?: result.getOrNull()?.second.orEmpty()
            throw GradleException(
                "Git LFS build inputs are still pointer files: ${missing.ifEmpty { paths }.joinToString()}. " +
                    "The local LFS checkout could not restore them. Install Git LFS and run `git lfs pull` " +
                    "in this checkout, then retry." + if (detail.isNotEmpty()) "\n$detail" else ""
            )
        }
        println("gradle: restored ${paths.size} Git LFS build input(s) from the local cache.")
    }
}

// --- Take a machine-wide load slot for a check, test or guard build -----------------------------
// The locks above keep two builds out of one checkout. Nothing kept five checkouts from running
// their heaviest guards at once: on 2026-12-03 five `checkBoxCodeCompiles` JVMs (8 GiB heaps), one per
// worktree, ran beside an 11 GiB Kotlin daemon, 25 GiB went to swap and load reached 150. A build that
// asks for a check, test or guard task now holds one of the machine's load slots for its length
// (tools/machine_loads.py; AFIELD_MACHINE_SLOTS, default 2), taken after this checkout's build lock.
// A heavy build (checkBoxCodeCompiles) takes every slot; the helper weighs the label (`weight_for`).
//
// - The helper (`machine_loads.py hold`) waits, printing who holds the slot, then holds it until this
//   build closes its stdin; it lets go by itself if the daemon dies. The slot is a kernel lock.
// - Its holder record names the build: tasks, checkout, branch, routine (FIELD_ROUTINE_NAME), agent.
//   `python3 tools/machine_loads.py status` and the lander's `status --watch` list them.
// - Processes the build forks carry AFIELD_MACHINE_SLOT_TOKEN, and a build started inside a slot
//   (by a wrapper, or a nested ./gradlew) goes straight through.
// - The lander runs with AFIELD_LOAD_PRIORITY=0 and is served first. AFIELD_MACHINE_SLOT=off skips
//   the slot, except under a routine (FIELD_ROUTINE_NAME), where the helper refuses it; compiles, generators and app runs never take one; IDE sync never does.
abstract class MachineLoadSlot : org.gradle.api.services.BuildService<org.gradle.api.services.BuildServiceParameters.None>, AutoCloseable {
    @Volatile var process: Process? = null

    @Synchronized
    override fun close() {
        val held = process ?: return
        process = null
        runCatching { held.outputStream.close() }
        runCatching { if (!held.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) held.destroy() }
    }
}

run {
    val routine = providers.environmentVariable("FIELD_ROUTINE_NAME").orNull?.trim().orEmpty()
    // A routine may not opt out: the helper says so loudly and takes the slot anyway.
    val mode = (providers.environmentVariable("AFIELD_MACHINE_SLOT").orNull?.trim()?.lowercase() ?: "wait")
        .let { if (it == "off" && routine.isNotEmpty()) "wait" else it }
    val ideSync = System.getProperty("idea.sync.active") == "true"
    val heavyTask = Regex("^(check\\w*|build|\\w*[Tt]ests?|\\w*Gates)$")
    val requested = gradle.startParameter.taskNames.filter { !it.startsWith("-") }
    val heavy = requested.any { heavyTask.matches(it.substringAfterLast(':')) }
    val helper = settingsDir.resolve("tools/machine_loads.py")
    val windows = System.getProperty("os.name").lowercase().contains("windows")
    if (mode != "off" && !ideSync && heavy && helper.isFile && !windows) {
        val label = ("gradle " + requested.joinToString(" ")).take(200)
        val builder = ProcessBuilder("python3", helper.path, "hold", "--label", label, "--checkout", settingsDir.path)
            .redirectErrorStream(true)
        // The client's variables, which name the load and its priority, whatever the daemon's own are.
        for (name in listOf("AFIELD_MACHINE_SLOT", "AFIELD_MACHINE_SLOT_TOKEN", "AFIELD_MACHINE_SLOTS", "AFIELD_LOAD_PRIORITY",
                "AFIELD_LOAD_WEIGHT", "AFIELD_LOADS_DIR",
                "FIELD_ROUTINE_NAME", "CLAUDECODE", "CLAUDE_CODE_ENTRYPOINT", "CODEX_SANDBOX", "HOME", "PATH")) {
            providers.environmentVariable(name).orNull?.let { builder.environment()[name] = it }
        }
        val process = runCatching { builder.start() }.getOrNull()
        var token: String? = null
        if (process != null) {
            val reader = process.inputStream.bufferedReader()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.startsWith("ACQUIRED ")) {
                    token = line.removePrefix("ACQUIRED ").trim()
                    break
                }
                println(line)
            }
        }
        if (token == null) {
            println("WARN gradle: tools/machine_loads.py could not hold a machine slot; building without one.")
            runCatching { process?.destroy() }
        } else {
            val service = gradle.sharedServices.registerIfAbsent("machineLoadSlot", MachineLoadSlot::class.java) {}.get()
            service.process = process
            if (token != "-") {
                gradle.allprojects(Action<Project> {
                    tasks.configureEach(Action<Task> {
                        (this as? org.gradle.process.ProcessForkOptions)?.environment("AFIELD_MACHINE_SLOT_TOKEN", token)
                    })
                })
            }
        }
    }
}

// --- Warn when a live Field runs from this checkout's class output -------------------------------
// A Field started from this checkout loads its classes from build/classes/kotlin/jvm/main lazily; a
// build here rewrites them, and every class it had not loaded yet then fails for the rest of its life
// (NoClassDefFoundError). On 2026-11-16 an agent rebuilt under a running Field and an AI4 chat in it
// spent five rounds on errors that were only that. Field's own tools refuse such a build
// (RepoCommandTools.liveBuildHazard) and answer the errors with stage="field-stale"
// (afield.ai.conversation.FieldStaleClasses); a raw ./gradlew only warns, naming the pid to restart.
// AFIELD_LIVE_FIELD_CHECK=off silences it.
run {
    val off = providers.environmentVariable("AFIELD_LIVE_FIELD_CHECK").orNull?.trim()?.lowercase() == "off"
    val classes = runCatching { settingsDir.resolve("build/classes/kotlin/jvm/main").canonicalPath }.getOrNull()
    if (!off && classes != null && System.getProperty("idea.sync.active") != "true") {
        val me = ProcessHandle.current()
        val ancestors = generateSequence(me) { it.parent().orElse(null) }.map { it.pid() }.toSet()
        val live = runCatching {
            ProcessHandle.allProcesses().filter { h ->
                val cmd = h.info().commandLine().orElse("")
                h.pid() !in ancestors && "afield.app.server.Server" in cmd && classes in cmd
            }.map { it.pid() }.toList()
        }.getOrDefault(emptyList())
        if (live.isNotEmpty()) {
            println(
                "WARN gradle: a Field JVM (pid ${live.joinToString()}) runs from this checkout's build/classes. " +
                    "A compile here rewrites classes under it, and it will fail with NoClassDefFoundError until restarted " +
                    "(stop it: kill -INT <pid>). Build in another worktree to avoid that; AFIELD_LIVE_FIELD_CHECK=off silences this."
            )
        }
    }
}
