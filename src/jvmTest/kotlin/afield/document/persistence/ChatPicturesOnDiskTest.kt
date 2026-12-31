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

    // ---- links that open anywhere -----------------------------------------------------------------------

    private fun sha16(data: String) = afield.data.formats.sha256Hex(data).take(16)

    @Test fun aSavedTranscriptLinksItsPicturesRelativelyAndTheSessionTreeKeepsReferences() {
        val a = picture(30)
        val info = document("links", chatOf(a))
        val name = "${sha16(a)}.png"
        val text = info.sidecar.readText()
        assertTrue("![tool image](ai4_blobs/$name)" in text, text)
        assertFalse("ai4img:" in text, "the transcript file holds no Field-only reference")
        assertTrue(File(info.sidecar.parentFile, "ai4_blobs/$name").isFile, "the link resolves from the file's own folder")
        assertEquals(chatOf(a), AiImageBlobs.fromDisk(text, info.dir), "and Field reads it back to the character")
        assertEquals("![x](ai4img:$name)", AiImageBlobs.canonical("![x](ai4_blobs/$name)"))
        assertEquals("prose about ai4_blobs/$name stays", AiImageBlobs.canonical("prose about ai4_blobs/$name stays"))
        val opened = open(info.dir)
        assertEquals(chatOf(a), opened.history)
    }

    @Test fun anOlderFileWithReferencesStillOpensAndIsRewrittenRelative() {
        val a = picture(31)
        val info = document("older", chatOf(a))
        val name = "${sha16(a)}.png"
        info.sidecar.writeText(info.sidecar.readText().replace("ai4_blobs/$name", "ai4img:$name"))
        val again = open(info.dir)
        assertEquals(chatOf(a), again.history, "the older spelling is read")
        again.boxes.getValue("chat").setPropertyRaw(AiBoxConversation.PROPERTY, again.history + "more\n")
        save(again)
        assertTrue("](ai4_blobs/$name)" in again.sidecar.readText(), "and the next save writes the relative one")
    }

    @Test fun aMissingBlobBecomesAReferenceThePanelCanReport() {
        val a = picture(32)
        val info = document("lost", chatOf(a))
        val name = "${sha16(a)}.png"
        File(info.dir, "ai4_blobs/$name").delete()
        val text = AiImageBlobs.fromDisk(info.sidecar.readText(), info.dir)
        assertTrue("](ai4img:$name)" in text, "not a relative link the panel would ask the server for")
    }

    // ---- pruning ----------------------------------------------------------------------------------------

    private fun blob(info: SessionInformation, seed: Long, ageMillis: Long = 0): String {
        val data = picture(seed)
        val name = "${sha16(data)}.png"
        val file = File(info.dir, "ai4_blobs/$name").apply { parentFile.mkdirs(); writeBytes(Base64.getDecoder().decode(data)) }
        file.setLastModified(System.currentTimeMillis() - ageMillis)
        return name
    }

    private val week = 7 * 24 * 3600_000L

    @Test fun pruningKeepsWhatAnythingNamesAndRemovesTheRest() {
        val kept = picture(40)
        val info = document("prune", chatOf(kept))
        val keptName = "${sha16(kept)}.png"
        val orphan = blob(info, 41, week)
        val inBackup = blob(info, 42, week)
        val inSession = blob(info, 43, week)
        val inMemoryOnly = blob(info, 44, week)
        val young = blob(info, 45, 1000)
        File(info.dir, "backups").mkdirs()
        File(info.dir, "backups/chat_ai4_chat_history__backup_00003.md").writeText("<<ai>>\n![old](ai4_blobs/$inBackup)\n")
        File(info.dir, "chat_ai4_session_.jsonl").writeText("""{"t":"turn","markdown":"![x](ai4img:$inSession)"}""" + "\n")
        val dry = AiImageBlobs.sweepPictures(info.boxes.getValue("chat"), dryRun = true)!!
        assertEquals(setOf(orphan, inMemoryOnly), dry.removed.map { it.name }.toSet(), "a dry run names them and removes none")
        assertTrue(File(info.dir, "ai4_blobs/$orphan").isFile)
        // A rewound turn's picture held only by an unsaved property is live.
        info.boxes.getValue("chat").setPropertyRaw(AiSessionTree.PROPERTY, """{"t":"turn","markdown":"![x](ai4img:$inMemoryOnly)"}""")
        val done = AiImageBlobs.sweepPictures(info.boxes.getValue("chat"))!!
        assertEquals(listOf(orphan), done.removed.map { it.name })
        assertEquals(setOf(keptName, inBackup, inSession, inMemoryOnly, young), info.blobs.map { it.name }.toSet())
        assertEquals(chatOf(kept), open(info.dir).history, "the chat still opens whole")
    }

    @Test fun pruningNeverTouchesABlobThisProcessHasStoredOrRead() {
        val a = picture(50)
        val info = document("pinned", chatOf(a))
        val name = "${sha16(a)}.png"
        // Nothing on disk names it any more, as with a chat cleared in a session that still shows it.
        info.sidecar.writeText("<<you>>\ncleared\n")
        File(info.dir, "document.md").delete()
        val result = AiImageBlobs.sweepPictures(info.dir, emptyList(), now = System.currentTimeMillis() + 10 * week)!!
        assertEquals(emptyList(), result.removed.map { it.name })
        assertEquals(listOf(name), info.blobs.map { it.name })
    }

    @Test fun pruningAFolderOfUnreadBlobsRemovesOnlyTheUnnamed() {
        val info = session("cold")
        val named = blob(info, 60, week); val loose = blob(info, 61, week)
        File(info.dir, "chat_ai4_chat_history_.md").writeText("<<ai>>\n![a](ai4_blobs/$named)\n")
        File(info.dir, "stray.png").writeBytes(byteArrayOf(1))
        val result = AiImageBlobs.sweepPictures(info.dir, emptyList())!!
        assertEquals(listOf(loose), result.removed.map { it.name })
        assertEquals(1, result.kept)
        assertTrue(File(info.dir, "stray.png").isFile && File(info.dir, "ai4_blobs/$named").isFile)
        assertEquals(null, AiImageBlobs.sweepPictures(File(workspace, "nowhere"), emptyList()))
    }

    @Test fun pruningTheDocumentedHarbourChatKeepsEveryPictureItsBranchesName() {
        val source = File("public/docs/assets/ai4_chat_archive/chats/harbour")
        val copy = File(workspace, "harbour").also { source.copyRecursively(it) }
        val before = File(copy, "ai4_blobs").listFiles()!!.count { it.extension in setOf("png", "jpeg") }
        val named = AiImageBlobs.namedOnDisk(copy)
        val result = AiImageBlobs.sweepPictures(copy, emptyList(), now = System.currentTimeMillis() + 10 * week)!!
        println("harbour: $before blobs, ${named.size} named by the chat, session and metadata; $result")
        assertEquals(before - result.removed.size, result.kept)
        assertTrue(named.all { File(copy, "ai4_blobs/$it").isFile }, "every named picture is still there")
        assertTrue(result.removed.none { it.name in named })
    }

    @Test fun aClearedChatsPicturesGoOnlyOnceItsBackupsHaveAgedOut() {
        val pictures = List(30) { picture(100L + it, 100_000) }
        val info = document("cleared", chatOf(*pictures.toTypedArray()))
        val chat = info.boxes.getValue("chat")
        fun bytes() = info.blobs.sumOf { it.length() }
        val full = bytes()
        val all = info.blobs.size
        // Keep ten of them in the chat; the backups still hold all thirty.
        chat.setPropertyRaw(AiBoxConversation.PROPERTY, chatOf(*pictures.take(10).toTypedArray()))
        save(info)
        val old = System.currentTimeMillis() + 10 * week
        val whileBackedUp = AiImageBlobs.sweepPictures(info.dir, emptyList(), dryRun = true, now = old)!!
        assertEquals(0, whileBackedUp.removed.size, "a backup still names them, so History can restore them")
        repeat(12) { i -> chat.setPropertyRaw(AiBoxConversation.PROPERTY, info.history + "edit $i\n"); save(info) }
        val aged = AiImageBlobs.sweepPictures(info.dir, emptyList(), dryRun = true, now = old)!!
        println("cleared chat: $all blobs ${full / 1000} kB; backed up: would remove ${whileBackedUp.removed.size}; after the backups aged out: $aged")
        // This process stored the thirty, so it keeps them; a fresh process would not have them pinned.
        assertEquals(0, aged.removed.size, "pictures this session stored stay until it ends")
        val unpinned = File(workspace, "cleared-copy").also { info.dir.copyRecursively(it) }
        val gone = AiImageBlobs.sweepPictures(unpinned, emptyList(), now = old)!!
        assertEquals(20, gone.removed.size)
        assertEquals(10, File(unpinned, "ai4_blobs").listFiles()!!.size)
        assertEquals(chatOf(*pictures.take(10).toTypedArray()) + (0 until 12).joinToString("") { "edit $it\n" }, open(unpinned).history.let { it })
    }

    @Test fun aSavedBoxStateThatNamesAPictureKeepsIt() {
        val info = session("states")
        val inState = blob(info, 70, week); val loose = blob(info, 71, week)
        val states = File(info.dir, "ai4_blobs/state").apply { mkdirs() }
        java.util.zip.GZIPOutputStream(File(states, "0123456789abcdef01234567.state.gz").outputStream()).use {
            it.write("{\"chat\":\"![x](ai4_blobs/$inState)\"}".toByteArray())
        }
        val result = AiImageBlobs.sweepPictures(info.dir, emptyList(), now = System.currentTimeMillis() + 10 * week)!!
        assertEquals(listOf(loose), result.removed.map { it.name })
        assertTrue(File(info.dir, "ai4_blobs/$inState").isFile && File(states, "0123456789abcdef01234567.state.gz").isFile, "states are read, never swept here")
    }

    @Test fun aSweepSaysWhatItRemovedAndHowMuch() {
        val info = session("logged")
        val a = blob(info, 80, week); val b = blob(info, 81, week)
        File(info.dir, "ai4_blobs/$a").let { it.writeBytes(ByteArray(5000) { i -> i.toByte() }.also { _ -> }); it.setLastModified(System.currentTimeMillis() - week) }
        val result = AiImageBlobs.sweepPictures(info.dir, emptyList())!!
        assertEquals(setOf(a, b), result.removed.map { it.name }.toSet())
        assertFalse(File(info.dir, "ai4_blobs/$a").exists(), "premise: they are gone")
        assertTrue(result.bytes > 5000, "the size was taken before they went: ${result.bytes}")
        val line = result.logLine(info.dir)
        assertTrue("removed 2 chat picture(s)" in line && a in line && b in line && "MB freed" in line, line)
        assertTrue(AiImageBlobs.sweepPictures(info.dir, emptyList(), dryRun = true)!!.logLine(info.dir).startsWith("would remove 0"))
    }

    // ---- readers ----------------------------------------------------------------------------------------

    @Test fun loadingGivesBackTheSameTextToTheCharacter() {
        val chat = chatOf(picture(4), picture(5, 3001), picture(6, 3002))
        val info = document("load", chat)
        assertTrue("](ai4_blobs/" in info.sidecar.readText(), "premise: the file holds links to blobs")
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
        assertEquals(onDisk.replace("](ai4_blobs/", "](ai4img:"), again.history, "both references stand where the pictures were, whichever way the file spelled them")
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
        val reference = info.sidecar.readText().substringAfter("](").substringBefore(")").replace("ai4_blobs/", "ai4img:")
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
