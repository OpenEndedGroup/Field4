package afield.document.persistence

import afield.ai.conversation.AiBoxConversation
import afield.ai.conversation.AiImageBlobs
import afield.ai.conversation.AiSessionTree
import afield.ai.conversation.aiChatHistoryHtml
import afield.ai.conversation.chatlog.ChatArchive
import afield.app.protocol.Rect
import afield.app.server.SessionInformation
import afield.app.server.documents
import afield.app.server.insertTemplateInto
import afield.app.server.thisSessionInfo
import afield.document.graph.Box
import afield.document.graph.needsResync
import afield.document.workspace.duplicateWorkspaceDocument
import afield.runtime.lifecycle.Runloop
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A chat's pictures are inline in the `ai4_chat_history` property and references to `ai4_blobs/` in every file of the
 * document. Each reader of those files has a round trip here, and each way a picture could be lost has a case.
 */
class ChatPicturesOnDiskTest {
    private val workspace = Files.createTempDirectory("chat-pictures").toFile()
    private val opened = mutableListOf<SessionInformation>()

    @AfterTest fun cleanUp() {
        opened.forEach { info ->
            info.fileWatchManager.stop()
            documents.remove(info.filename)
            val mine = info.boxes.values.toSet() + info.root
            needsResync.removeAll { (box, _) -> box in mine }
        }
        thisSessionInfo.remove()
        Box.context.remove()
        workspace.walkTopDown().forEach { it.setWritable(true) }
        workspace.deleteRecursively()
    }

    private fun picture(seed: Long, size: Int = 3000): String =
        Base64.getEncoder().encodeToString(ByteArray(size).also { Random(seed).nextBytes(it) })

    private fun chatOf(vararg pictures: String) = "<<you>>\nlook\n<<ai>>\n" +
        pictures.joinToString("\n") { "_Output of box 'Plan'_\n\n![tool image](data:image/png;base64,$it)" } + "\nIt has a — dash.\n"

    private fun session(name: String, readOnly: Boolean = false): SessionInformation {
        val directory = File(workspace, name).apply { mkdirs() }
        val root = Box("root")
        val info = SessionInformation(filename = directory.absolutePath, documentName = name, root = root, readOnly = readOnly)
        root.inside = info
        root.name = "root"
        info.boxes[root.id] = root
        info.agentManaged = true
        documents[info.filename] = info
        thisSessionInfo.set(info)
        opened += info
        return info
    }

    private fun document(name: String, history: String): SessionInformation = session(name).also { info ->
        val chat = Box("chat")
        chat.inside = info
        info.boxes[chat.id] = chat
        chat.name = "chat"
        chat.frame = Rect(10.0, 20.0, 100.0, 50.0)
        info.root.connect(chat)
        chat.setPropertyRaw(AiBoxConversation.PROPERTY, history)
        save(info)
    }

    /** Save as the autosave does: what was pending when the save began is no longer an unsaved edit. */
    private fun save(info: SessionInformation) {
        val pending = info.pendingSidecarSnapshot()
        SavingContext().save(info.filename, info.boxes.values.toSet() + info.root, inline = true)
        info.clearSavedSidecars(pending)
    }

    private fun open(directory: File, readOnly: Boolean = false): SessionInformation {
        documents.remove(directory.absolutePath)
        return session(directory.name, readOnly).also { SavingContext().load(it.filename, initIfCreated = false) }
    }

    private val SessionInformation.dir get() = File(filename)
    private val SessionInformation.sidecar get() = File(filename, "chat_ai4_chat_history_.md")
    private val SessionInformation.blobs get() = File(filename, AiImageBlobs.FOLDER).listFiles().orEmpty().sortedBy { it.name }
    private val SessionInformation.history get() = AiBoxConversation.read(boxes.getValue("chat"))

    private fun runWatcher(info: SessionInformation, file: File) {
        runBlocking { info.fileWatchManager.handleFileChange(file) }
        repeat(5) { Runloop.runLoop.main.frame() }
    }

    // ---- what is written --------------------------------------------------------------------------------

    @Test fun noFileOfASavedDocumentHoldsAPictureAndTheBlobsHoldEachOnce() {
        val a = picture(1); val b = picture(2)
        val info = document("once", chatOf(a, b, a))
        repeat(3) { i -> info.boxes.getValue("chat").setPropertyRaw(AiBoxConversation.PROPERTY, info.history + "more $i\n"); save(info) }
        val files = info.dir.walkTopDown().filter { it.isFile && it.parentFile.name != AiImageBlobs.FOLDER }.toList()
        assertTrue(files.any { "_backup_" in it.name && "chat_history" in it.name } && files.any { it.name == "document.md" }, "premise: a backup and document.md")
        assertEquals(emptyList(), files.filter { ";base64," in it.readText() }.map { it.name })
        assertEquals(setOf(a, b), info.blobs.map { Base64.getEncoder().encodeToString(it.readBytes()) }.toSet())
        assertEquals(2, info.blobs.size)
        assertTrue(info.history.startsWith(chatOf(a, b, a)), "the property keeps its pictures inline")
    }

    @Test fun anOldDocumentOpensUnchangedAndConvertsOnlyWhenSaved() {
        val chat = chatOf(picture(3))
        val info = document("old", "placeholder")
        info.sidecar.writeText(chat)
        val again = open(info.dir)
        assertEquals(chat, again.history)
        assertEquals(chat, info.sidecar.readText(), "opening writes nothing")
        assertEquals(0, again.blobs.size)
        save(again)
        assertFalse(";base64," in again.sidecar.readText())
        val backup = File(again.dir, "backups").listFiles()!!.filter { "chat_history" in it.name && it.readText() == chat }
        assertEquals(1, backup.size, "what the save replaced is kept as it was")
        save(again); save(again)
        assertEquals(chat, backup.single().readText(), "and is not converted later")
    }

    // ---- readers ----------------------------------------------------------------------------------------

    @Test fun loadingGivesBackTheSameTextToTheCharacter() {
        val chat = chatOf(picture(4), picture(5, 3001), picture(6, 3002))
        val info = document("load", chat)
        assertTrue("ai4img:" in info.sidecar.readText(), "premise: the file holds references")
        assertEquals(chat, open(info.dir).history)
    }

    @Test fun aCopiedBoxCarriesItsPicturesIntoAnotherDocument() {
        val chat = chatOf(picture(7))
        val portable = document("copy-from", chat).let { SavingContext().exportEdnPackage(setOf(it.boxes.getValue("chat")), it.filename) }
        val target = session("copy-to")
        SavingContext().loadFromEdnText(portable, target.filename, preferInlineFiles = true, initIfCreated = false)
        assertEquals(chat, target.history)
        save(target)
        assertEquals(1, target.blobs.size, "the receiving document has the picture itself")
        assertEquals(chat, open(target.dir).history)
    }

    @Test fun aCopiedBoxCarriesThePicturesOfTurnsRewoundAway() {
        val data = picture(28)
        val source = document("rewound-from", "")
        val chat = source.boxes.getValue("chat")
        val turn = "<<you>>\nshow it\n<<ai>>\n![a](data:image/png;base64,$data)\n"
        AiBoxConversation.write(chat, turn)
        AiSessionTree.recordTurn(chat, "", turn, AiSessionTree.TurnMeta("chat", "code"))
        AiSessionTree.rewind(chat, 0, null)
        assertFalse(data in source.history, "premise: only the abandoned branch has the picture")
        val portable = SavingContext().exportEdnPackage(setOf(chat), source.filename)
        val target = session("rewound-to")
        SavingContext().loadFromEdnText(portable, target.filename, preferInlineFiles = true, initIfCreated = false)
        save(target)
        assertEquals(listOf(data), target.blobs.map { Base64.getEncoder().encodeToString(it.readBytes()) })
    }

    @Test fun aTemplateFolderBringsItsPictures() {
        val chat = chatOf(picture(8))
        val template = document("template", chat)
        val target = session("template-target")
        val inserted = insertTemplateInto(target, "template", template.filename).single()
        assertEquals(chat, AiBoxConversation.read(inserted))
        save(target)
        assertEquals(1, target.blobs.size)
    }

    @Test fun aTemplateFileIsCompleteWithoutABlobFolder() {
        val chat = chatOf(picture(9))
        val source = document("template-file-source", chat)
        val templates = File(workspace, "templates").apply { mkdirs() }
        SavingContext().saveAsTemplate("one", setOf(source.boxes.getValue("chat")), templates.path)
        source.dir.deleteRecursively()
        val target = session("template-file-target")
        assertEquals(chat, AiBoxConversation.read(insertTemplateInto(target, "one", File(templates, "one.edn").path).single()))
    }

    @Test fun duplicatingAndMovingADocumentKeepItsPictures() {
        val chat = chatOf(picture(10))
        val info = document("dup", chat)
        duplicateWorkspaceDocument(workspace.path, "dup", "dup-two")
        assertTrue(info.dir.renameTo(File(workspace, "moved")))
        assertEquals(chat, open(File(workspace, "dup-two")).history)
        assertEquals(chat, open(File(workspace, "moved")).history)
    }

    @Test fun anOutsideEditOfTheChatFileIsReadWithItsPictures() {
        val chat = chatOf(picture(11))
        val info = document("outside", chat)
        info.fileWatchManager
        info.sidecar.writeText(info.sidecar.readText() + "typed in another editor\n")
        runWatcher(info, info.sidecar)
        assertEquals(chat + "typed in another editor\n", info.history)
        save(info)
        assertFalse(";base64," in info.sidecar.readText())
    }

    @Test fun aFileThatOnlyDiffersByReferencesIsNotAnOverriddenEdit() {
        val info = document("same", chatOf(picture(12)))
        val path = FileWatchManager.SidecarPath("chat", AiBoxConversation.PROPERTY)
        assertEquals(null, info.fileWatchManager.preserveOverriddenEdit(info.sidecar, path))
    }

    @Test fun aHistoryVersionAndTheVirtualFileResolvePictures() {
        val chat = chatOf(picture(13))
        val info = document("version", chat)
        val context = SavingContext()
        val stored = context.readEdnTransfers(info.filename).single { it.id == "chat" }.properties[AiBoxConversation.PROPERTY]
        assertEquals(chat, context.resolveStoredValue(stored, info.filename))
        assertEquals(chat, context.resolveStoredValue(stored, info.filename, preferInlineFiles = true), "as the history browser reads it")
        assertEquals(chat, context.resolveStoredValueWithBoxes(stored, info.filename), "as a restore applies it")
    }

    @Test fun anInlineCopyInMetadataIsComparedWithItsPicturesResolved() {
        val chat = chatOf(picture(14))
        val info = document("inline-copy", chat)
        val value = FileInline(info.sidecar.name, chat)
        File(info.dir, SavingContext.METADATA_EDN).setLastModified(System.currentTimeMillis() + 60_000)
        assertEquals(chat, SavingContext().sidecarOrNewerInline(info.sidecar, value, info.filename))
        assertFalse(File(info.dir, "backups").listFiles().orEmpty().any { "before-inline" in it.name }, "the two are the same chat")
    }

    @Test fun theChatArchiveReadsAConvertedDocument() {
        val info = document("archive", chatOf(picture(15)))
        val image = ChatArchive.tree(ChatArchive.chats(info.dir).single()).headBlocks.flatMap { it.images }.single()
        assertEquals(true, image.resolved)
        assertEquals("ai4img:" + info.blobs.single().name, image.image.ref)
    }

    @Test fun theSessionTreesOwnCopyOfAnAttachmentIsAReferenceToo() {
        val data = picture(16)
        val info = document("session", "")
        val chat = info.boxes.getValue("chat")
        val turn = "<<you>>\nlike this\n![shot](data:image/png;base64,$data)\n<<ai>>\nYes.\n"
        AiBoxConversation.write(chat, turn)
        AiSessionTree.recordTurn(chat, "", turn, AiSessionTree.TurnMeta("chat", "code"))
        assertFalse(data in chat.getPropertyRaw(AiSessionTree.PROPERTY) as String, "a request is recorded with a reference")
        // A session file from before then has the picture inside the JSON, and the next save takes it out.
        val old = (chat.getPropertyRaw(AiSessionTree.PROPERTY) as String).replace(Regex("ai4img:[0-9a-f]{16}\\.png"), "data:image/png;base64,$data")
        chat.setPropertyRaw(AiSessionTree.PROPERTY, old)
        save(info)
        assertFalse(";base64," in File(info.dir, "chat_ai4_session_.jsonl").readText())
        val again = open(info.dir).boxes.getValue("chat")
        assertEquals(turn, AiImageBlobs.inline(AiSessionTree.load(again).let { it.renderRaw(it.head()) }, again))
        assertEquals("like this\n![shot](data:image/png;base64,$data)", AiSessionTree.rewind(again, 0, null).userText.let { AiImageBlobs.inline(it, again) })
    }

    // ---- a picture is never lost ------------------------------------------------------------------------

    @Test fun aPictureThatCannotBeStoredStaysInline() {
        val chat = chatOf(picture(17))
        val info = session("blocked")
        File(info.dir, AiImageBlobs.FOLDER).writeText("a file where the folder should be")
        val saved = document("blocked", chat)
        assertEquals(chat, saved.sidecar.readText())
        assertEquals(chat, open(saved.dir).history)
        // The next save tries again once the way is clear.
        File(saved.dir, AiImageBlobs.FOLDER).delete()
        val again = opened.last()
        save(again)
        assertFalse(";base64," in again.sidecar.readText())
        assertEquals(chat, open(again.dir).history)
    }

    @Test fun aHalfWrittenOrDeletedBlobIsPutRightByTheNextSave() {
        val chat = chatOf(picture(18))
        val info = document("half", chat)
        val blob = info.blobs.single()
        val whole = blob.readBytes()
        blob.writeBytes(whole.copyOf(whole.size / 2))
        save(info)
        assertTrue(whole.contentEquals(blob.readBytes()), "a damaged blob was trusted")
        blob.delete()
        save(info)
        assertTrue(whole.contentEquals(blob.readBytes()), "a deleted blob was trusted")
    }

    @Test fun aMissingOrDamagedBlobStaysAVisibleReferenceAndIsNeverWrittenBackEmpty() {
        val chat = chatOf(picture(19), picture(20))
        val info = document("missing", chat)
        val onDisk = info.sidecar.readText()
        val (gone, damaged) = info.blobs
        val bytes = gone.readBytes() to damaged.readBytes()
        gone.delete()
        damaged.writeBytes(bytes.second.copyOf(100))

        val again = open(info.dir)
        assertEquals(onDisk, again.history, "both references stand where the pictures were")
        val html = aiChatHistoryHtml(again.history, null)
        assertTrue("Picture missing or damaged" in html && gone.name in html && damaged.name in html, html)
        again.boxes.getValue("chat").setPropertyRaw(AiBoxConversation.PROPERTY, again.history + "next\n")
        save(again)
        assertEquals(onDisk + "next\n", again.sidecar.readText())

        gone.writeBytes(bytes.first)
        damaged.writeBytes(bytes.second)
        assertEquals(chat + "next\n", open(info.dir).history, "the pictures return with their files")
    }

    @Test fun base64ThatWouldNotComeBackTheSameStaysInline() {
        // "QUJDRB==" decodes to the bytes of "QUJDRA==": the last digit has bits the decoder drops.
        val text = "![a](data:image/png;base64,QUJDRB==)\n![b](data:image/png;base64,not base64)\n![c](data:image/png;base64,QUJDRA==)"
        val folder = File(workspace, "odd")
        val written = AiImageBlobs.toDisk(text, folder, "x")
        assertTrue("QUJDRB==" in written && "not base64" in written && "QUJDRA==" !in written, written)
        assertEquals(text, AiImageBlobs.fromDisk(written, folder))
    }

    @Test fun twoDocumentsEachHoldTheirOwnCopyOfASharedPicture() {
        val chat = chatOf(picture(22))
        val one = document("one", chat)
        val two = document("two", chat)
        one.dir.deleteRecursively()
        assertEquals(chat, open(two.dir).history)
    }

    @Test fun savesAndTurnsAtOnceLeaveOneGoodBlob() {
        val data = picture(23, 400_000)
        val chat = chatOf(data)
        val folder = File(workspace, "at-once")
        val results = java.util.concurrent.CopyOnWriteArrayList<String>()
        val start = java.util.concurrent.CyclicBarrier(8)
        List(8) { i -> kotlin.concurrent.thread { start.await(); results += AiImageBlobs.toDisk(chat, folder, "file-$i") } }.forEach { it.join() }
        assertEquals(1, results.toSet().size)
        assertFalse(";base64," in results.first())
        assertEquals(listOf(data), File(folder, AiImageBlobs.FOLDER).listFiles()!!.map { Base64.getEncoder().encodeToString(it.readBytes()) })
        assertEquals(chat, AiImageBlobs.fromDisk(results.first(), folder))
    }

    @Test fun aReadOnlyDocumentShowsItsPicturesAndIsNotWritten() {
        val chat = chatOf(picture(24))
        val info = document("read-only", chat)
        val before = info.dir.walkTopDown().filter { it.isFile }.associate { it.path to it.lastModified() }
        val again = open(info.dir, readOnly = true)
        assertEquals(chat, again.history)
        val box = again.boxes.getValue("chat")
        val reference = info.sidecar.readText().substringAfter("](").substringBefore(")")
        assertEquals("data:image/png;base64," + picture(24), AiImageBlobs.inline(reference, box), "the session tree reads them too")
        val other = "![new](data:image/png;base64,${picture(25)})"
        assertEquals(other, AiImageBlobs.inline(AiImageBlobs.extract(other, box), box), "a new picture is held in memory")
        save(again)
        assertEquals(before, info.dir.walkTopDown().filter { it.isFile }.associate { it.path to it.lastModified() })
    }

    // ---- Field's own write is not an outside edit -------------------------------------------------------

    /** An event handled while the write is still going on, which a 126 MB chat made likely, is Field's own. */
    @Test fun aWriteIsFieldsOwnFromBeforeItBegins() {
        val info = document("own", chatOf(picture(26)))
        val manager = info.fileWatchManager
        val next = info.sidecar.readText() + "next\n"
        manager.expectInternalSave(info.sidecar, next)
        assertTrue(manager.isInternalSaveEvent(info.sidecar), "the old text, still in place, is Field's as well")
        info.sidecar.safeSave(next, atomic = true)
        assertTrue(manager.isInternalSaveEvent(info.sidecar))
        info.sidecar.writeText(next + "someone else\n")
        assertFalse(manager.isInternalSaveEvent(info.sidecar), "an outside edit is still seen")
    }

    @Test fun aSidecarIsReplacedInOneStep() {
        val texts = listOf("b", "c").map { it.repeat(2_000_000) }
        val info = document("step", chatOf(picture(27)))
        val seen = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
        val stop = java.util.concurrent.atomic.AtomicBoolean()
        val reader = kotlin.concurrent.thread { while (!stop.get()) seen += runCatching { info.sidecar.length().toInt() }.getOrDefault(-1) }
        val lengths = mutableSetOf(info.sidecar.length().toInt())
        repeat(6) { i ->
            info.boxes.getValue("chat").setPropertyRaw(AiBoxConversation.PROPERTY, texts[i % 2] + i)
            save(info)
            lengths += info.sidecar.length().toInt()
        }
        stop.set(true)
        reader.join()
        assertEquals(emptySet(), seen - lengths, "a reader found the file missing or partly written")
    }
}
