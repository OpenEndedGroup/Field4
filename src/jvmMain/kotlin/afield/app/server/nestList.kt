package afield.app.server

import afield.app.protocol.NestListRow
import afield.document.graph.Box
import afield.document.graph.nested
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
 * "Size" is the UTF-8 byte count of the box's persisted string properties — what the box would
 * cost on disk as text, not its frame or topology.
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
            val size = persisted.sumOf { (_, value) ->
                (value as? String)?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L
            }
            val modified = sidecars
                .filter { it.name.startsWith("${box.id}_") }
                .maxOfOrNull { it.lastModified() }
                ?.takeIf { it > 0 }
            NestListRow(
                uid = box.id,
                name = (box.properties["name"] as? String)?.takeIf { it.isNotBlank() } ?: box.id,
                modified = modified,
                size = size,
                properties = persisted.map { it.key }.filter(::isListWorthy),
                nestedCount = box.nested.count { it.properties["_tombstone"] != true }
            )
        }
}

/** Bookkeeping every box has (geometry, topology, editor state) says nothing about what it is. */
private val housekeeping = setOf(
    "name", "frame", "children", "parents", "nested", "nestedIn", "layers", "layerFrames",
    "source_id", "templateId", "parentHint", "default_property", "metadata"
)

private fun isListWorthy(name: String): Boolean =
    name !in housekeeping && !name.startsWith("_") && !name.endsWith("_editorState")
