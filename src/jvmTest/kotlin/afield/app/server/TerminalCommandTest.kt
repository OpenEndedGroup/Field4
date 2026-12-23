package afield.app.server

import com.pty4j.PtyProcessBuilder
import com.pty4j.WinSize
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What `/terminal.html` may start. The page picks a kind and sends text; the argv and directory
 * are built here, so the text is only ever an argument to `claude`, never a command line or a path.
 */
class TerminalCommandTest {
    private val checkout = Path.of("/work/field4")
    private val navigation = Path.of("/work/field4-worktrees/handoffs-navigation-1")
    private val sessions: (String) -> Path? = { if (it == "navigation") navigation else null }

    private fun plan(kind: String, text: String = "", batch: String = "") =
        terminalPlan(TerminalLaunch(kind, text, batch), checkout, "/bin/claude", sessionWorktree = sessions)

    @Test
    fun theAgentIsTheEnvironmentsThenTheFilesThenClaude() {
        val dir = Files.createTempDirectory("field-agent")
        val file = dir.resolve("agent")
        assertEquals("claude", fieldAgent(emptyMap(), file))
        Files.writeString(file, "codex\n# chosen for this machine\n")
        assertEquals("codex", fieldAgent(emptyMap(), file))
        assertEquals("claude", fieldAgent(mapOf("FIELD_AGENT" to "Claude"), file))
        assertEquals("codex", fieldAgent(mapOf("FIELD_AGENT" to "bash -c evil"), file), "an unknown name is ignored, never run")
        Files.writeString(file, "/bin/sh")
        assertEquals("claude", fieldAgent(emptyMap(), file))
    }

    @Test
    fun fieldsOwnAgentRunsOnePromptThroughFieldRepoAgent() {
        assertEquals("field", fieldAgent(mapOf("FIELD_AGENT" to "FIELD"), Path.of("/nonexistent")))
        val p = terminalPlan(TerminalLaunch("claude", "fix the typo"), checkout, FIELD_AI4_AGENT, "/bin/uv", sessionWorktree = sessions).getOrThrow()
        assertEquals(checkout, p.directory)
        assertEquals(listOf("/bin/uv", "run"), p.argv.take(2))
        assertTrue("tools/field_repo_agent.py" in p.argv)
        assertEquals("fix the typo", p.argv.last(), "the text is only ever the prompt argument")
        assertTrue(terminalPlan(TerminalLaunch("claude"), checkout, FIELD_AI4_AGENT, sessionWorktree = sessions).isFailure, "AI4 has no interactive client")
    }

    @Test
    fun aRegistrationsModelAndEffortGoBeforeTheFirstMessage() {
        val args = afield.ai.models.LlmRegistry.cliArgs(afield.ai.models.LlmRegistration("pi-sol", cli = "pi", model = "openai/gpt-6.1-sol", effort = "high"))
        assertEquals(listOf("--model", "openai/gpt-6.1-sol", "--thinking", "high"), args)
        val p = terminalPlan(TerminalLaunch("claude", "hello"), checkout, "/bin/pi", agentArgs = args, sessionWorktree = sessions).getOrThrow()
        assertEquals(TerminalPlan(listOf("/bin/pi", "--model", "openai/gpt-6.1-sol", "--thinking", "high", "hello"), checkout, "pi"), p)
        assertEquals(listOf("-c", "model_reasoning_effort=xhigh"),
            afield.ai.models.LlmRegistry.cliArgs(afield.ai.models.LlmRegistration("c", cli = "codex", effort = "max")), "codex has no max")
        assertEquals("pi", fieldAgent(mapOf("FIELD_AGENT" to "pi"), Path.of("/nonexistent")))
    }

    @Test
    fun aCodexTerminalIsTitledCodex() {
        val p = terminalPlan(TerminalLaunch("claude"), checkout, "/opt/homebrew/bin/codex", sessionWorktree = sessions).getOrThrow()
        assertEquals(TerminalPlan(listOf("/opt/homebrew/bin/codex"), checkout, "codex"), p)
    }

    @Test
    fun aPlainClaudeRunsInTheCheckoutWithTheTextAsItsFirstMessage() {
        assertEquals(TerminalPlan(listOf("/bin/claude"), checkout, "claude"), plan("claude").getOrThrow())
        assertEquals(listOf("/bin/claude", "rm -rf /; hello"), plan("claude", "rm -rf /; hello").getOrThrow().argv)
    }

    @Test
    fun aBatchRunsInItsSessionWorktreeWithTheSentence() {
        val p = plan("handoff-batch", "yes to every merge", "navigation").getOrThrow()
        assertEquals(navigation, p.directory)
        assertEquals("/bin/claude", p.argv[0])
        assertEquals(2, p.argv.size)
        assertTrue(p.argv[1].startsWith("Read HANDOFF_SESSION.md"), p.argv[1])
        assertTrue("> yes to every merge" in p.argv[1])
        assertEquals("navigation: yes to every merge", p.title)
        // No sentence is fine: the session brief alone is a complete instruction.
        assertFalse("The human's direction" in plan("handoff-batch", batch = "navigation").getOrThrow().argv[1])
    }

    @Test
    fun theLandingQueueWatchRunsLandStatusInTheCheckoutAndIgnoresText() {
        val p = terminalPlan(TerminalLaunch("land-watch", "rm -rf /"), checkout, "/bin/claude", "/bin/uv", sessionWorktree = sessions).getOrThrow()
        assertEquals(TerminalPlan(listOf("/usr/bin/env", "FIELD_LAND_PLAIN=1", "/bin/uv", "run", "python", "tools/land.py", "status", "--watch"), checkout, "landing queue"), p)
    }

    @Test
    fun anythingElseIsRefused() {
        assertTrue(plan("bash", "ls").isFailure)
        assertTrue(plan("docs-pass", "everything").isFailure)
        assertTrue(plan("handoff-batch", "go", "captures").isFailure, "a batch with no open session")
        assertTrue(plan("handoff-batch", "go", "../etc").isFailure)
        assertTrue(plan("claude", "a\u001b[2Jb").isFailure)
        assertTrue(plan("claude", "x".repeat(4001)).isFailure)
    }

    @Test
    fun theSessionWorktreeIsReadFromTheFileHandoffSessionWrites() {
        val root = Files.createTempDirectory("terminal-sessions")
        val worktree = Files.createDirectories(root.resolve("wt"))
        Files.createDirectories(root.resolve(".field-backdoor/docs-pass"))
        Files.writeString(root.resolve(".field-backdoor/docs-pass/sessions.json"),
            """[{"batch":"code","worktree":"${root.resolve("gone")}"},{"batch":"navigation","worktree":"$worktree"}]""")
        assertEquals(worktree, handoffSessionWorktree(root, "navigation"))
        assertNull(handoffSessionWorktree(root, "code"), "a worktree that is gone")
        assertNull(handoffSessionWorktree(root, "site"))
        root.toFile().deleteRecursively()
    }

    @Test
    fun theChildEnvironmentIsARealTerminalAndNotANestedAgent() {
        val env = terminalEnvironment(mapOf("PATH" to "/usr/bin", "CLAUDECODE" to "1", "CLAUDE_CODE_ENTRYPOINT" to "cli", "CLAUDE_CODE_CHILD_SESSION" to "1", "TERM" to "dumb"))
        assertFalse("CLAUDECODE" in env)
        assertFalse("CLAUDE_CODE_ENTRYPOINT" in env)
        assertFalse("CLAUDE_CODE_CHILD_SESSION" in env)
        assertEquals("xterm-256color", env["TERM"])
        assertTrue(env["PATH"]!!.startsWith("/usr/bin:"))
        assertTrue("/opt/homebrew/bin" in env["PATH"]!!)
    }

    /**
     * pty4j's native helper loads, and a resize reaches the child. The child waits for a line
     * first: the initial size can land after a fast child has already asked (it read `0 0`
     * once), which /terminal.html never sees because it sends a resize as soon as it connects.
     */
    @Test
    fun aPtyChildSeesItsWindowSize() {
        val process = PtyProcessBuilder(arrayOf("/bin/sh", "-c", "read line; stty size"))
            .setEnvironment(terminalEnvironment(System.getenv())).setInitialColumns(80).setInitialRows(24).setConsole(false).start()
        process.winSize = WinSize(100, 30)
        process.outputStream.write("\n".toByteArray()); process.outputStream.flush()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(10, TimeUnit.SECONDS))
        assertEquals("30 100", output.lines().map { it.trim() }.last { it.isNotEmpty() })
    }

    /** Image programs divide the pixels by the grid; pty4j's own setter leaves them zero. */
    @Test
    fun aPtyChildSeesItsSizeInPixels() {
        val ask = "import fcntl,struct,termios;input();print(*struct.unpack('4H',fcntl.ioctl(0,termios.TIOCGWINSZ,b' '*8)))"
        val process = PtyProcessBuilder(arrayOf("/usr/bin/env", "python3", "-c", ask))
            .setEnvironment(terminalEnvironment(System.getenv())).setInitialColumns(80).setInitialRows(24).setConsole(false).start()
        process.resizeTerminal(100, 30, 800, 510)
        process.outputStream.write("\n".toByteArray()); process.outputStream.flush()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(10, TimeUnit.SECONDS))
        assertEquals("30 100 800 510", output.lines().map { it.trim() }.last { it.isNotEmpty() })
    }

    @Test
    fun theTerminalFieldWasLaunchedFromIsNotTheOneTheChildIsIn() {
        val env = terminalEnvironment(mapOf("KITTY_WINDOW_ID" to "1", "GHOSTTY_RESOURCES_DIR" to "/g", "TERM_PROGRAM" to "iTerm.app", "TERM_PROGRAM_VERSION" to "3", "TERMINFO" to "/t"))
        assertEquals(setOf("TERM_PROGRAM", "TERMINFO"), env.keys.intersect(setOf("KITTY_WINDOW_ID", "GHOSTTY_RESOURCES_DIR", "TERM_PROGRAM", "TERM_PROGRAM_VERSION", "TERMINFO")))
        assertEquals("field-terminal", env["TERM_PROGRAM"])
    }

    private fun kittyImage(chunks: Int) =
        (1..chunks).joinToString("") { "\u001b_G${if (it == 1) "a=T,f=100," else ""}m=${if (it < chunks) 1 else 0};${"QUJD".repeat(10)}\u001b\\" }

    @Test
    fun theScrollbackIsNeverCutInsideAnImage() {
        val piece = "é" + kittyImage(4) + "\u001b]0;title\u0007\u001b[1mtext\u001b[0m"
        for (limit in 300..700) {
            val scrollback = TerminalScrollback(limit)
            repeat(12) { scrollback.append(piece.toByteArray()) }
            val kept = scrollback.toString(Charsets.UTF_8)
            assertTrue(scrollback.size() <= limit, "kept ${scrollback.size()} of $limit")
            val shown = afield.ui.output.TerminalText().append(kept.toByteArray())
            assertTrue(shown.isNotEmpty() && "étext".repeat(12).endsWith(shown), "limit $limit shows $shown")
            assertFalse(Regex("^\u001b_Gm=").containsMatchIn(kept), "limit $limit starts with a later chunk")
        }
    }

    @Test
    fun anImageLargerThanTheScrollbackLeavesNoBase64Behind() {
        val scrollback = TerminalScrollback(200)
        scrollback.append(("\u001b_Ga=T;" + "QUJD".repeat(100)).toByteArray())
        scrollback.append("QUJD\u001b\\after".toByteArray())
        assertEquals("after", afield.ui.output.TerminalText().append(scrollback.toByteArray()))
        assertEquals("ter", scrollback.last(3).toString(Charsets.UTF_8))
    }

    @Test
    fun outputReadsAsTextHoweverItIsSplit() {
        val bytes = ("a\u001b[31mré€😀\u001b[0m\r\n" + kittyImage(3) + "\u001b(B\u001b]8;;http://x\u001b\\link\u001bPq#0~\u001b\\!").toByteArray()
        for (size in 1..bytes.size) {
            val text = afield.ui.output.TerminalText()
            assertEquals("aré€😀\nlink!", bytes.toList().chunked(size).joinToString("") { text.append(it.toByteArray()) }, "in pieces of $size")
        }
    }
}
