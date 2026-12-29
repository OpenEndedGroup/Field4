package afield.app.server

import afield.app.protocol.NestListRow
import afield.document.graph.Box
import afield.document.graph.nested
import afield.document.graph.openKey
import java.io.File

/**
 * The rows of a nest's list view: the nest panel's alternative to its spatial canvas, where each
 * nested box reads like a file in a Finder window — name, last modified, size and the properties
 * it carries.
 *
 * Field keeps no per-box edit time, so "modified" is the newest modification time among the box's
 * sidecar files (`<uid>_<property>_.<ext>` in [documentDir]). Saving rewrites a sidecar only when its
 * text changed, so that time moves with real edits; a box with no sidecar yet has none.
 *
 * Sidecars only move when the document saves, so the server also remembers a fingerprint of each
 * box's persisted text between requests; when it changes, "modified" becomes the time the change was
 * seen. The list view re-asks every couple of seconds, so edits show up without waiting for a save.
 *
 * "Size" is the UTF-8 byte count of the box's persisted string properties — what the box would
 * cost on disk as text, not its frame or topology. Properties that are set but blank (an empty
 * `preamble`, `attic`) are not listed.
 */
fun nestListRows(nest: Box, documentDir: File?): List<NestListRow> {
    val sidecars = documentDir?.listFiles()?.filter { it.isFile && it.name.contains("_") }.orEmpty()
    val persistent = Box.persistentPropertiesFor(documentDir?.path).map { it.toRegex() }
    return nest.nested
        .filterNot { it.properties["_tombstone"] == true }
        .map { box ->
            val persisted = box.properties.entries.filter { (name, value) ->
                value != null && persistent.any { name.matches(it) } && !Box.isNeverPersisted(name)
            }
            val fingerprint = persisted.sumOf { (name, value) -> 31L * name.hashCode() + value.hashCode() }
            val seen = lastSeen[box.openKey]
            val now = System.currentTimeMillis()
            val editedAt = when {
                seen == null -> null
                seen.first != fingerprint -> now
                else -> seen.second
            }
            lastSeen[box.openKey] = fingerprint to editedAt
            val size = persisted.sumOf { (_, value) ->
                (value as? String)?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L
            }
            val modified = sidecars
                .filter { it.name.startsWith("${box.id}_") }
                .maxOfOrNull { it.lastModified() }
                ?.takeIf { it > 0 }
                .let { onDisk -> listOfNotNull(onDisk, editedAt).maxOrNull() }
            NestListRow(
                uid = box.id,
                name = (box.properties["name"] as? String)?.takeIf { it.isNotBlank() } ?: box.id,
                modified = modified,
                size = size,
                properties = persisted
                    .filterNot { (_, value) -> value is String && value.isBlank() }
                    .map { it.key }.filter(::isListWorthy),
                nestedCount = box.nested.count { it.properties["_tombstone"] != true }
            )
        }
}

/** Box ([openKey]) → (fingerprint of its persisted properties, when that fingerprint was last seen to change). */
private val lastSeen = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long?>>()

/** Bookkeeping every box has (geometry, topology, editor state) says nothing about what it is. */
private val housekeeping = setOf(
    "name", "frame", "children", "parents", "nested", "nestedIn", "layers", "layerFrames",
    "source_id", "templateId", "parentHint", "default_property", "metadata", "autorun", "nest_view"
)

private fun isListWorthy(name: String): Boolean =
    name !in housekeeping && !name.startsWith("_") && !name.startsWith("ai4_auto_name") && !name.endsWith("_editorState")
