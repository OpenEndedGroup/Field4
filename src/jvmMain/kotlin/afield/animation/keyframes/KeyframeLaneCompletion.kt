package afield.animation.keyframes

import afield.document.context.ContextResolution
import afield.document.graph.Box
import afield.document.workspace.FileManager
import afield.runtime.completion.StringCompletionContext
import afield.runtime.completion.StringCompletionDetails
import afield.runtime.completion.StringCompletions
import afield.ui.visualization.h
import java.nio.file.Files

/** Names and notes from a live key or the scope that owns it, with previews of stored values. */
internal object KeyframeLaneNames : StringCompletions {
    private fun key(context: StringCompletionContext) =
        (context.receiver as? KeyframeScope.Key) ?: (context.receiverOwner as? KeyframeScope.Key)

    override fun candidates(context: StringCompletionContext): List<String> =
        key(context)?.completionNames().orEmpty()

    override fun details(context: StringCompletionContext, candidate: String): StringCompletionDetails {
        val key = key(context) ?: return StringCompletionDetails()
        val note = key.completionNote(candidate).orEmpty()
        return StringCompletionDetails(
            comment = note.lineSequence().firstOrNull().orEmpty(),
            documentation = note,
            previewHtml = if (candidate in key.values) runCatching { key.values[candidate].h }.getOrDefault("") else "",
        )
    }
}

private val identifier = """(?:`[A-Za-z_][A-Za-z0-9_]*`|[A-Za-z_][A-Za-z0-9_]*)"""
private val updateReceiver = Regex("""($identifier)\s*\.\s*(?:updateAndApply\s*(?:\(\s*\))?|updateAndAnimateTo\s*\([^{}]*\))\s*$""")
private val literalKeyFile = Regex("""^\s*"([^"\\$\r\n]*)"\s*\.path\s*\)""")

/**
 * The generic completion resolver handles already-run variables. Here, recognize the receiver of the
 * trailing lambda and the small set of scope calls emitted by the keyframe exporter. This reads a
 * literal saved file when available. It never runs the box, the update block, or missing-lane defaults.
 */
internal fun resolveKeyframeIndex(
    box: Box, code: String, receiver: String, bracket: Int, enclosingBrace: Int?,
): Pair<KeyframeScope.Key, Boolean>? {
    val map = receiver.endsWith(".values") || receiver == "values"
    val name = when (val normalized = receiver.removeSuffix(".values")) {
        "this", "values" -> enclosingBrace?.let { updateReceiver.find(code.substring(0, it)) }
            ?.groupValues?.get(1)?.trim('`') ?: return null
        else -> normalized.takeIf { it.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")) } ?: return null
    }
    val live = runCatching { box.ki.context.vars[name]?.value }.getOrNull() as? KeyframeScope.Key
    val before = code.substring(0, enclosingBrace ?: bracket)
    val binding = Regex("""(?m)^\s*(?:val|var)\s+${Regex.escape(name)}\s*=\s*($identifier)\s*\.\s*(Key|loadKey)\s*\(""")
        .findAll(before).lastOrNull()
    if (binding != null) {
        if (binding.groupValues[2] == "Key" && live != null) return live to map
        val scopeName = binding.groupValues[1].trim('`')
        val scope = ContextResolution.peek(
            box,
            ContextResolution.Query(scopeName, listOf(scopeName), { it is KeyframeScope }, { it.value is KeyframeScope }),
            ContextResolution.Policy.fromContext(includeLocalVariables = true, selfCandidate = false),
            ContextResolution.Mechanism.FROM_CONTEXT_NAMED,
        )?.value as? KeyframeScope
        if (scope != null) {
            val keyPath = if (binding.groupValues[2] == "loadKey")
                literalKeyFile.find(before.substring(binding.range.last + 1))?.groupValues?.get(1) else null
            val stored = if (keyPath != null && box.isInsideInitialized()) runCatching {
                val path = FileManager.forSession(box.inside).path(keyPath)
                if (Files.isRegularFile(path)) scope.readKeyForCompletion(path) else null
            }.getOrNull() else null
            return (stored ?: live ?: scope.Key()) to map
        }
    }
    return live?.let { it to map }
}
