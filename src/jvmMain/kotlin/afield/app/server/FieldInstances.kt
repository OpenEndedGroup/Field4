@file:afield.runtime.completion.CompletionCategory("Internal")
package afield.app.server

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** One running Field on this machine, as recorded in `~/.afield/instances/<pid>.json`. */
@Serializable
internal data class FieldInstance(
    val pid: Long,
    val port: Int,
    val workspace: String,
    val repoRoot: String,
    val branch: String? = null,
    val startedAtEpochMs: Long,
    /** When the operating system says the process began, so a recycled pid is not taken for a live Field. */
    val processStartedAtEpochMs: Long? = null,
    /** The port this Field has on the tailnet, while Tailscale Serve is forwarding it. */
    val tailnetPort: Int? = null,
)

/**
 * Every Field running on this machine. Each one writes its own file and removes it on the way out;
 * a reader skips, and deletes, the file of a process that is gone, so a killed Field needs no cleanup.
 */
internal class FieldInstances(
    private val directory: Path = Path.of(System.getProperty("user.home"), ".afield", "instances"),
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun publish(instance: FieldInstance) {
        Files.createDirectories(directory)
        val partial = directory.resolve("${instance.pid}.json.partial")
        Files.writeString(partial, json.encodeToString(FieldInstance.serializer(), instance))
        Files.move(partial, file(instance.pid), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    fun retract(pid: Long) {
        Files.deleteIfExists(file(pid))
    }

    fun running(): List<FieldInstance> {
        if (!Files.isDirectory(directory)) return emptyList()
        val files = Files.newDirectoryStream(directory, "*.json").use { it.toList() }
        return files.mapNotNull { path ->
            val instance = runCatching { json.decodeFromString(FieldInstance.serializer(), Files.readString(path)) }
                .getOrNull() ?: return@mapNotNull null
            if (isRunning(instance)) return@mapNotNull instance
            runCatching { Files.deleteIfExists(path) }
            null
        }.sortedBy { it.port }
    }

    private fun isRunning(instance: FieldInstance): Boolean {
        val process = ProcessHandle.of(instance.pid).orElse(null)?.takeIf { it.isAlive } ?: return false
        val recorded = instance.processStartedAtEpochMs ?: return true
        val actual = process.info().startInstant().orElse(null)?.toEpochMilli() ?: return true
        return kotlin.math.abs(actual - recorded) < 2_000
    }

    private fun file(pid: Long): Path = directory.resolve("$pid.json")
}

/** The branch checked out in [repoRoot], read from git's own files; null when detached or not a checkout. */
internal fun checkedOutBranch(repoRoot: Path): String? = runCatching {
    val dotGit = repoRoot.resolve(".git")
    val gitDir = if (Files.isDirectory(dotGit)) dotGit
    else repoRoot.resolve(Files.readString(dotGit).trim().removePrefix("gitdir:").trim())
    Files.readString(gitDir.resolve("HEAD")).trim().takeIf { it.startsWith("ref: refs/heads/") }
        ?.removePrefix("ref: refs/heads/")
}.getOrNull()
