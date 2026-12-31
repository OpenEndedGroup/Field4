package afield.ai.conversation

import afield.app.diagnostics.logging.lprintln
import afield.app.server.ReadOnlyDocuments
import afield.data.formats.sha256Hex
import afield.document.graph.Box
import java.io.File
import java.lang.ref.WeakReference
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * The pictures in an AI4 chat, kept once per document in `<document>/ai4_blobs/` instead of in every file that quotes the chat.
 *
 * [AiImageBlobs] names a picture by a hash of its content, writes it, and turns `data:image/...` into a short
 * `ai4img:` reference and back.
 */

/**
 * # Pictures stored once
 *
 * A picture in a chat is a data URL: `![tool image](data:image/png;base64,...)`. A long chat holds a hundred
 * megabytes of them, and every save used to write that text again into the chat's own file, `document.md` and a
 * backup. On disk a picture is now `![tool image](ai4img:<sha16>.<ext>)`, and its bytes are in
 * `ai4_blobs/<sha16>.<ext>`. The name is the first 16 hex digits of the SHA-256 of the base64 text.
 *
 * ## Two uses
 *
 * - **The session tree** ([extract], [inline]) holds references in memory as well as on disk.
 * - **The transcript** ([toDisk], [fromDisk]) is always inline in the box property, which the panel, the model's
 *   context and box code read. `SavingContext` converts it as it writes a document and back as it reads one.
 *
 * ## A picture is never given up for a smaller file
 *
 * A picture is replaced by a reference only once its blob is on disk and has been read back and compared. Where that
 * fails (a full disk, a folder that cannot be written, two pictures whose short hashes agree, base64 that would not
 * come back the same) it stays inline. A reference whose blob is missing or damaged stays a reference: the text still
 * says which picture is meant, a later save writes it back unchanged, and the picture returns when its file does.
 *
 * ## Links that open anywhere
 *
 * In the session tree a picture is `ai4img:<sha16>.<ext>`, which only Field reads. The transcript's own file
 * (`<box>_ai4_chat_history_.md`) sits in the document folder beside `ai4_blobs/`, so [toDisk] writes a transcript's
 * pictures as `![tool image](ai4_blobs/<sha16>.<ext>)`, a relative link any Markdown viewer draws. [fromDisk]
 * reads either spelling, so a file written by an older Field opens as it did, and [canonical] turns the relative
 * spelling back into `ai4img:` for code that compares a transcript with a session tree.
 *
 * ## Pruning
 *
 * [sweepPictures] deletes a blob only when nothing names it: not a live box's chat or session tree, not any text
 * file of the document (the chat's files, `document.md`, `metadata.edn`, every backup), and the file is older than a
 * grace period. A rewound turn's picture, a picture a history version restores, and a blob another save has just
 * written all stay. [AiImageBlobs.extract] runs one sweep per document per session.
 */
object AiImageBlobs {
    const val FOLDER = "ai4_blobs"

    private val memory = ConcurrentHashMap<String, String>()
    private val DATA_URL = Regex("data:image/([a-z0-9.+-]+);base64,([A-Za-z0-9+/=]+)")
    private val REF = Regex("ai4img:([0-9a-f]{16})\\.([a-z0-9.+-]+)")

    // In a saved file only a Markdown image's address is converted, so prose that mentions a reference stays prose.
    private const val INLINE_ADDRESS = "](data:image/"
    private const val BASE64 = ";base64,"
    private val REF_ADDRESS = Regex("(?<=\\]\\()(?:ai4img:|$FOLDER/)([0-9a-f]{16})\\.([a-z0-9.+-]+)(?=\\))")
    private val RELATIVE_ADDRESS = Regex("(?<=\\]\\()$FOLDER/(?=[0-9a-f]{16}\\.[a-z0-9.+-]+\\))")
    private val ABSOLUTE_ADDRESS = Regex("(?<=\\]\\()ai4img:(?=[0-9a-f]{16}\\.[a-z0-9.+-]+\\))")
    private val TYPE = Regex("[a-z0-9.+-]+")

    /** The document folder of [box], or null for a box in no document. */
    private fun documentOf(box: Box): File? =
        runCatching { box.inside.filename.takeIf { it.isNotBlank() }?.let(::File) }.getOrNull()

    // ---- the session tree -----------------------------------------------------------------------------

    /**
     * [markdown] with its pictures as references: their bytes in the document's folder, or in memory for a document
     * that does not write to disk. A picture that could not be stored stays inline.
     */
    fun extract(markdown: String, box: Box): String {
        if (!markdown.contains("data:image/")) return markdown
        val folder = if (runCatching { box.inside.writesToDisk }.getOrDefault(false)) documentOf(box)?.let { File(it, FOLDER) } else null
        // Once per document per session, before this call stores anything, and only of what nothing names.
        if (folder != null && swept.add(folder.path)) runCatching { sweepPictures(box) }
            .onFailure { lprintln("warning,save", "could not sweep ${folder.path}: ${it.message}") }
        return DATA_URL.replace(markdown) { m ->
            val (type, data) = m.destructured
            val hash = sha256Hex(data)
            val name = "${hash.take(16)}.$type"
            val stored = if (folder != null) store(folder, name, hash, data)
                else memory.putIfAbsent(name, m.value).let { it == null || it == m.value }
            if (!stored) m.value else {
                memory.putIfAbsent(name, m.value)
                "ai4img:$name"
            }
        }
    }

    /** [markdown] with its references as pictures again. One whose picture is not to be had is left as it is. */
    fun inline(markdown: String, box: Box): String {
        if (!markdown.contains("ai4img:")) return markdown
        val folder = documentOf(box)?.let { File(it, FOLDER) }
        return REF.replace(markdown) { m ->
            val (sha, type) = m.destructured
            val name = "$sha.$type"
            memory[name] ?: folder?.let { read(it, name) }?.also { memory[name] = it } ?: m.value
        }
    }

    /**
     * [box]'s session tree as a copied box or a template file carries it, which has no blob folder: the pictures of
     * turns rewound away are inline. The transcript goes along with the rest, so those stay references.
     */
    fun portableSession(session: String, box: Box): String {
        if (!session.contains("ai4img:")) return session
        val carried = DATA_URL.findAll(AiBoxConversation.read(box)).mapTo(HashSet()) { "${sha256Hex(it.groupValues[2]).take(16)}.${it.groupValues[1]}" }
        return REF.replace(session) { m -> if (m.value.removePrefix("ai4img:") in carried) m.value else inline(m.value, box) }
    }

    // ---- a document's files ---------------------------------------------------------------------------

    /** Whether the sidecar called [path] holds a transcript, whose references [fromDisk] resolves on reading. */
    fun isTranscriptFile(path: String): Boolean = path.endsWith("_${AiBoxConversation.PROPERTY}_.md")

    /** [text] with the relative `ai4_blobs/<name>` links of a transcript file spelled as `ai4img:<name>` references. */
    fun canonical(text: String): String = if (text.contains("](" + FOLDER + "/")) RELATIVE_ADDRESS.replace(text, "ai4img:") else text

    /** Whether [property] is saved with its pictures in blobs. */
    fun isStoredByReference(property: String): Boolean =
        property == AiBoxConversation.PROPERTY || property == AiSessionTree.PROPERTY

    /** What [text] became on disk, while the same string is saved again: most saves change something else. */
    private class Converted(val from: WeakReference<String>, val to: String, val names: Set<String>)
    private val converted = ConcurrentHashMap<String, Converted>()

    /** How many pictures a file last kept inline, so that a save every few seconds does not repeat the warning. */
    private val keptInline = ConcurrentHashMap<String, Int>()

    /**
     * [text] as a file of [document] holds it: each picture a reference, once its blob is known to be good, and
     * inline otherwise. [key] names the file, to remember its last conversion.
     */
    fun toDisk(text: String, document: File, key: String): String {
        if (ReadOnlyDocuments.blocksWritesTo(document.path)) return text
        // A reference left from a missing blob is spelled as a link too, so it opens where its file is put back.
        if (!text.contains(INLINE_ADDRESS)) return if (isTranscriptFile(key)) ABSOLUTE_ADDRESS.replace(text, "$FOLDER/") else text
        val folder = File(document, FOLDER)
        val memo = File(document, key).path
        converted[memo]?.let { last ->
            if (last.from.get() === text && last.names.all { stillGood(File(folder, it)) }) return last.to
        }
        val names = LinkedHashSet<String>()
        val scheme = if (isTranscriptFile(key)) "$FOLDER/" else "ai4img:"
        var kept = 0
        val out = StringBuilder(minOf(text.length, 1 shl 20))
        var copied = 0
        var at = text.indexOf(INLINE_ADDRESS)
        while (at >= 0) {
            val typeStart = at + INLINE_ADDRESS.length
            val typeEnd = text.indexOf(';', typeStart)
            val dataStart = typeEnd + BASE64.length
            val dataEnd = if (typeEnd in typeStart..typeStart + 40 && text.startsWith(BASE64, typeEnd)) text.indexOf(')', dataStart) else -1
            if (dataEnd > dataStart) {
                val type = text.substring(typeStart, typeEnd)
                val data = text.substring(dataStart, dataEnd)
                val hash = sha256Hex(data)
                val name = "${hash.take(16)}.$type"
                if (TYPE.matches(type) && store(folder, name, hash, data)) {
                    out.append(text, copied, at + 2).append(scheme).append(name)
                    copied = dataEnd
                    names += name
                } else kept++
            }
            at = text.indexOf(INLINE_ADDRESS, maxOf(typeStart, dataEnd))
        }
        out.append(text, copied, text.length)
        val result = out.toString().let { if (isTranscriptFile(key)) ABSOLUTE_ADDRESS.replace(it, "$FOLDER/") else it }
        // Not remembered while a picture is still inline: the next save tries again.
        if (kept == 0) {
            converted[memo] = Converted(WeakReference(text), result, names)
            keptInline.remove(memo)
        } else {
            converted.remove(memo)
            if (keptInline.put(memo, kept) != kept) lprintln("warning,save", "$key: $kept picture(s) could not be stored in ${folder.path} and are saved inside the file instead")
        }
        return result
    }

    /**
     * [text], read from a file of [document], with every picture whose blob is there and good inline again. One whose
     * blob is missing or damaged becomes an `ai4img:` reference whichever way the file spelled it, which the chat panel
     * reports as a missing picture instead of asking the page for a file it cannot reach.
     */
    fun fromDisk(text: String, document: File): String {
        if (!text.contains("](ai4img:") && !text.contains("]($FOLDER/")) return text
        val folder = File(document, FOLDER)
        var missing = 0
        val out = REF_ADDRESS.replace(text) { m -> read(folder, "${m.groupValues[1]}.${m.groupValues[2]}") ?: "ai4img:${m.groupValues[1]}.${m.groupValues[2]}".also { missing++ } }
        if (missing > 0) lprintln("warning,save", "$missing picture(s) of a chat in ${document.path} are missing from $FOLDER or damaged; the chat keeps their references")
        return out
    }

    // ---- pruning --------------------------------------------------------------------------------------

    /** What [sweepPictures] found: the blobs it removed (or would remove), and how many it kept. */
    data class Pruned(val kept: Int, val removed: List<File>, val dryRun: Boolean, val bytes: Long = removed.sumOf { it.length() }) {
        override fun toString() =
            "${if (dryRun) "would remove" else "removed"} ${removed.size} chat picture(s), ${"%.1f".format(bytes / 1e6)} MB; kept $kept"

        /** What a sweep tells the log: how many, how big, which (the first twelve), and where from. */
        fun logLine(document: File): String =
            "$this from ${File(document, FOLDER).path}: ${removed.take(12).joinToString { it.name }}${if (removed.size > 12) ", ..." else ""} " +
                "(${"%.1f".format(bytes / 1e6)} MB freed)"
    }

    /** A blob younger than this may belong to a save not yet written, so it is never swept. */
    const val GRACE_MILLIS = 24 * 60 * 60 * 1000L

    /** Every blob this process has stored or read; one a live session might name is never deleted. */
    private val pinned = HashSet<String>()
    private val lock = Any()
    private val swept = ConcurrentHashMap.newKeySet<String>()

    private val NAMED = Regex("(?:ai4img:|$FOLDER/)([0-9a-f]{16}\\.[a-z0-9.+-]+)")
    private val TEXT_FILES = setOf("md", "edn", "jsonl", "json", "txt", "yaml", "yml")

    /** The blob names [text] refers to, by reference or as an inline picture. */
    internal fun namesIn(text: String): Set<String> {
        val out = HashSet<String>()
        if (text.contains("ai4img:") || text.contains("$FOLDER/")) NAMED.findAll(text).mapTo(out) { it.groupValues[1] }
        if (text.contains("data:image/")) DATA_URL.findAll(text).mapTo(out) { "${sha256Hex(it.groupValues[2]).take(16)}.${it.groupValues[1]}" }
        return out
    }

    private fun scanNames(reader: java.io.Reader, out: MutableSet<String>) {
        val buffer = CharArray(1 shl 16)
        var carry = ""
        while (true) {
            val n = reader.read(buffer)
            if (n < 0) break
            val chunk = carry + String(buffer, 0, n)
            NAMED.findAll(chunk).mapTo(out) { it.groupValues[1] }
            carry = chunk.takeLast(48)
        }
        NAMED.findAll(carry).mapTo(out) { it.groupValues[1] }
    }

    /**
     * The blob names any file of [document] refers to, backups included, read in chunks so a huge old chat costs no
     * memory. The saved box states under `ai4_blobs/state/` are read too, unpacked: a state is whatever an extension
     * snapshotted, and nothing says it cannot hold a chat's text.
     */
    internal fun namedOnDisk(document: File): Set<String> {
        val out = HashSet<String>()
        document.walkTopDown().onEnter { it.name != FOLDER }.filter { it.isFile && it.extension in TEXT_FILES }.forEach { file ->
            runCatching { file.bufferedReader().use { scanNames(it, out) } }
        }
        File(document, "$FOLDER/state").listFiles { f -> f.isFile && f.name.endsWith(".state.gz") }.orEmpty().forEach { file ->
            runCatching {
                java.util.zip.GZIPInputStream(file.inputStream().buffered(1 shl 16)).use { scanNames(it.reader(Charsets.ISO_8859_1), out) }
            }
        }
        return out
    }

    /**
     * Delete the blobs of [document] that nothing names. A blob stays when its name is in [live] (the chats of the
     * boxes now open), in any text file of the document (see [namedOnDisk]), when this process has stored or read
     * it, or when it is younger than [graceMillis]. Nothing is deleted when [dryRun]. Null when the document has
     * no blob folder.
     */
    fun sweepPictures(document: File, live: Collection<String>, dryRun: Boolean = false, graceMillis: Long = GRACE_MILLIS,
                      now: Long = System.currentTimeMillis()): Pruned? {
        val folder = File(document, FOLDER).takeIf { it.isDirectory } ?: return null
        val named = namedOnDisk(document) + live
        val files = folder.listFiles { f -> f.isFile && REF.matches("ai4img:" + f.name) }.orEmpty()
        val removed = ArrayList<File>()
        val pruned: Pruned
        synchronized(lock) {
            for (f in files) {
                if (f.name in named || f.path in pinned || now - f.lastModified() < graceMillis) continue
                removed += f
            }
            // Sizes are taken before the files go, so the report and the log say what was freed.
            pruned = Pruned(files.size - removed.size, removed, dryRun)
            if (!dryRun) removed.forEach { f -> f.delete(); good.remove(f.path) }
        }
        if (!dryRun && removed.isNotEmpty()) lprintln("info,save", pruned.logLine(document))
        return pruned
    }

    /** The names the chats of every box in [box]'s document refer to, as they are in memory now. */
    private fun liveNames(box: Box): Set<String> {
        val boxes = if (box.isInsideInitialized()) box.inside.boxes.values.toList() else listOf(box)
        return boxes.flatMapTo(HashSet()) { b ->
            listOf(AiBoxConversation.PROPERTY, AiSessionTree.PROPERTY).flatMap { p -> namesIn(b.getPropertyRaw(p) as? String ?: "") }
        }
    }

    /** [sweepPictures] for the document of [box]; null for one that does not write to disk. */
    fun sweepPictures(box: Box, dryRun: Boolean = false): Pruned? {
        if (!runCatching { box.inside.writesToDisk }.getOrDefault(false)) return null
        return sweepPictures(documentOf(box) ?: return null, liveNames(box), dryRun)
    }

    // ---- blobs ----------------------------------------------------------------------------------------

    /** A blob as it was when last compared with the whole hash of its picture; stale once the file's stat differs. */
    private data class Good(val hash: String, val size: Long, val modified: Long)
    private val good = ConcurrentHashMap<String, Good>()

    private fun statOf(file: File, hash: String): Good? = runCatching {
        val a = Files.readAttributes(file.toPath(), java.nio.file.attribute.BasicFileAttributes::class.java)
        if (a.isRegularFile) Good(hash, a.size(), a.lastModifiedTime().to(java.util.concurrent.TimeUnit.NANOSECONDS)) else null
    }.getOrNull()

    private fun stillGood(file: File): Boolean = good[file.path]?.let { it == statOf(file, it.hash) } ?: false

    private fun dataOf(file: File): String? = runCatching { Base64.getEncoder().encodeToString(file.readBytes()) }.getOrNull()

    /**
     * Make sure [folder] holds the picture [data] as [name], and say whether it does. [hash] is the whole SHA-256 of
     * [data]. A new blob is written beside its place, forced to disk, moved in, and read back.
     */
    private fun store(folder: File, name: String, hash: String, data: String): Boolean {
        val file = File(folder, name)
        synchronized(lock) { pinned += file.path }
        good[file.path]?.let { if (it.hash == hash && it == statOf(file, hash)) return true }
        return try {
            // The stat comes before the bytes, so a file changed while it is read does not pass for the one compared.
            fun holds(): Boolean {
                val stat = statOf(file, hash) ?: return false
                return (dataOf(file) == data).also { if (it) good[file.path] = stat }
            }
            if (holds()) return true
            val bytes = Base64.getDecoder().decode(data)
            if (Base64.getEncoder().encodeToString(bytes) != data) return false
            // Something else under this name: another picture whose short hash agrees is left alone; a damaged file is replaced.
            if (file.exists() && dataOf(file)?.let { sha256Hex(it).take(16) } == name.take(16)) return false
            folder.mkdirs()
            val temporary = File.createTempFile("$name.", ".tmp", folder)
            try {
                temporary.writeBytes(bytes)
                FileChannel.open(temporary.toPath(), WRITE).use { it.force(true) }
                Files.move(temporary.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                temporary.delete()
            }
            holds()
        } catch (e: Exception) {
            lprintln("warning,save", "could not store the chat picture $name in ${folder.path}: ${e.message}")
            false
        }
    }

    /** The picture [name] as a data URL, or null when its blob is missing or is not the picture it is named for. */
    private fun read(folder: File, name: String): String? {
        val file = File(folder, name)
        synchronized(lock) { pinned += file.path }
        val before = statOf(file, "") ?: return null
        val data = dataOf(file) ?: return null
        val hash = sha256Hex(data)
        if (hash.take(16) != name.take(16)) return null
        good[file.path] = before.copy(hash = hash)
        return "data:image/${name.substring(17)};base64,$data"
    }
}
