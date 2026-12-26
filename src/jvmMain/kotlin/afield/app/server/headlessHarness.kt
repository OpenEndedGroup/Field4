package afield.app.server

import afield.document.graph.Box
import afield.document.persistence.SavingContext
import afield.runtime.lifecycle.Runloop
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

/**
 * An empty, ephemeral document called `doc` in a new temporary directory named from
 * [workspacePrefix], installed as the calling thread's current session. For the smoke entrypoints and
 * probes, which drive documents without a server.
 */
internal fun openScratchSession(workspacePrefix: String): SessionInformation {
    thisSessionInfo.remove()
    val workspace = Files.createTempDirectory(workspacePrefix).toFile()
    workspace.deleteOnExit()
    val document = File(workspace, "doc").also { it.mkdirs() }
    File(document, SavingContext.METADATA_EDN).writeText("{:version 2 :boxes []}\n")
    val root = Box("root")
    val session = SessionInformation(
        filename = document.absolutePath,
        documentName = document.name,
        boxes = ConcurrentHashMap(),
        root = root,
        ephemeral = true,
    )
    root.inside = session
    session.boxes[root.id] = root
    thisSessionInfo.set(session)
    return session
}

/**
 * Run the runloop on a daemon thread called [threadName] and return once it has ticked; a headless
 * harness skips the server startup that would otherwise start it. With a [label], prints
 * `label: runloop up (frame=N)`.
 */
internal fun startHarnessRunloop(threadName: String, label: String? = null) {
    val t = Thread({ Runloop.runLoop.start() }, threadName)
    t.isDaemon = true
    t.start()
    val deadline = System.currentTimeMillis() + 30_000
    while (Runloop.runLoop.frame < 1L) {
        check(System.currentTimeMillis() < deadline) { "runloop did not start within 30s" }
        Thread.sleep(20)
    }
    if (label != null) println("$label: runloop up (frame=${Runloop.runLoop.frame})")
}
