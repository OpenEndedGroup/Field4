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
 * Nothing here deletes a blob. The backups of a chat, and the branches a rewind left behind, refer to them too.
 */
object AiImageBlobs {
    const val FOLDER = "ai4_blobs"

    private val memory = ConcurrentHashMap<String, String>()
    private val DATA_URL = Regex("data:image/([a-z0-9.+-]+);base64,([A-Za-z0-9+/=]+)")
    private val REF = Regex("ai4img:([0-9a-f]{16})\\.([a-z0-9.+-]+)")

    // In a saved file only a Markdown image's address is converted, so prose that mentions a reference stays prose.
    private const val INLINE_ADDRESS = "](data:image/"
    private const val BASE64 = ";base64,"
    private val REF_ADDRESS = Regex("(?<=\\]\\()ai4img:([0-9a-f]{16})\\.([a-z0-9.+-]+)(?=\\))")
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
        if (!text.contains(INLINE_ADDRESS) || ReadOnlyDocuments.blocksWritesTo(document.path)) return text
        val folder = File(document, FOLDER)
        val memo = File(document, key).path
        converted[memo]?.let { last ->
            if (last.from.get() === text && last.names.all { stillGood(File(folder, it)) }) return last.to
        }
        val names = LinkedHashSet<String>()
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
                    out.append(text, copied, at + 2).append("ai4img:").append(name)
                    copied = dataEnd
                    names += name
                } else kept++
            }
            at = text.indexOf(INLINE_ADDRESS, maxOf(typeStart, dataEnd))
        }
        out.append(text, copied, text.length)
        val result = out.toString()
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

    /** [text], read from a file of [document], with every picture whose blob is there and good inline again. */
    fun fromDisk(text: String, document: File): String {
        if (!text.contains("](ai4img:")) return text
        val folder = File(document, FOLDER)
        var missing = 0
        val out = REF_ADDRESS.replace(text) { m -> read(folder, "${m.groupValues[1]}.${m.groupValues[2]}") ?: m.value.also { missing++ } }
        if (missing > 0) lprintln("warning,save", "$missing picture(s) of a chat in ${document.path} are missing from $FOLDER or damaged; the chat keeps their references")
        return out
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
        val before = statOf(file, "") ?: return null
        val data = dataOf(file) ?: return null
        val hash = sha256Hex(data)
        if (hash.take(16) != name.take(16)) return null
        good[file.path] = before.copy(hash = hash)
        return "data:image/${name.substring(17)};base64,$data"
    }
}
