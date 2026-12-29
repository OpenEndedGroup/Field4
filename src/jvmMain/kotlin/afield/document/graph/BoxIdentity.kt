package afield.document.graph

import afield.app.protocol.Message
import afield.app.protocol._send
import afield.app.protocol.send
import afield.app.server.thisSessionInfo
import afield.document.workspace.WorkspaceProjectScopes
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Which box this is, among every document this Field has open.
 *
 * A box id is unique inside one document and no further. A document copied in the Finder keeps its box ids, both copies
 * can be open at once, and every document's root box is called `root`. So a map that outlives one run and holds
 * something per box needs the document in its key as well:
 *
 *  - [openKey] for a key that stays in this process;
 *  - [documentScope] for an id that goes to a page or into a URL, where a path must not appear;
 *  - [sendToDocument] for a message about a box, whose payload names it by [Box.id] alone.
 *
 * None of these is ever saved: a document's path changes when it is moved. Saved values keep the plain id.
 * A map keyed by the [Box] itself needs none of this. `dev_docs/workspace/BOX_IDENTITY.md` has the rule and what it fixed.
 */

/** The document this box is in, as the path its session is registered under; blank for a box in no document. */
internal val Box.documentKey: String get() = if (isInsideInitialized()) inside.filename else ""

/** This box among all open documents: [documentKey] and [Box.id], for keys that never leave the process. */
internal val Box.openKey: String get() = openKeyOf(documentKey, id)

/** The [openKey] of box [boxId] of [document], for code that holds a session and an id but no box. */
internal fun openKeyOf(document: String, boxId: String): String = "$document\u0000$boxId"

/**
 * The [documentKey] of box [boxId] as the page whose message is being handled sees it: a page can also show the
 * metaroot, which is in no page's own document.
 */
internal fun documentKeyHere(boxId: String): String {
    if (boxId == METAROOT_ID) return metaroot.documentKey
    val session = runCatching { thisSessionInfo.get() }.getOrNull() ?: return ""
    return session.boxes[boxId]?.documentKey ?: session.filename
}

private val scopes = ConcurrentHashMap<String, String>()

/**
 * A name for this box's document that is safe in an element id or a URL: a UUID made from its canonical path, so it is
 * the same after a restart. A box in no document has one of its own.
 */
internal val Box.documentScope: String
    get() {
        val document = documentKey
        if (document.isNotEmpty()) return scopes.computeIfAbsent(document) {
            UUID.nameUUIDFromBytes(File(it).canonicalPath.toByteArray(Charsets.UTF_8)).toString()
        }
        return synchronized(this) { properties.getOrPut("_documentScope") { UUID.randomUUID().toString() }.toString() }
    }

/**
 * Send [message], which is about [box], to the pages showing its document. A box above the documents (the metaroot, a
 * project's root) belongs to every page beneath it, so its messages go to all of them.
 */
internal fun sendToDocument(box: Box, message: Message) {
    val document = box.documentKey
    when {
        document.isBlank() -> {}
        box.inside.root.let { it === metaroot || WorkspaceProjectScopes.isProjectRoot(it) } -> send(message)
        else -> _send(message, document = Regex.escape(document))
    }
}
