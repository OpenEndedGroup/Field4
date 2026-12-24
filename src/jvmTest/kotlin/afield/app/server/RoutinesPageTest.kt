package afield.app.server

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The routines page's routes turn a request into a `tools/routines.py` argv only for what the page
 * would send: a real name and harness, a cron schedule, a known runner and effort, a message id.
 */
class RoutinesPageTest {
    @Test
    fun aRoutineAndHarnessBecomeAnInstallArgv() {
        assertEquals(listOf("install", "self-improve", "--harness", "launchd", "--json"), routineAdoptArguments("self-improve", "launchd"))
        for (harness in routineHarnesses) assertEquals(harness, routineAdoptArguments("reap-worktrees", harness)?.get(3))
    }

    @Test
    fun anythingElseIsRefusedBeforeAProcessStarts() {
        for (name in listOf("", "../etc", "Self-Improve", "a", "self improve", "--apply", "x".repeat(60))) {
            assertNull(routineAdoptArguments(name, "prompt"), name)
        }
        for (harness in listOf("", "launchd --apply", "systemd", "PROMPT")) {
            assertNull(routineAdoptArguments("nightly-ci", harness), harness)
        }
    }

    @Test
    fun configureSendsOnlyTheFieldsThePageSet() {
        val command = routineActionCommand(RoutineAction(action = "configure", name = "scout", enabled = true, runner = "codex", note = "be brief"))
        assertEquals(listOf("configure", "scout", "--json", "--enabled=yes", "--runner=codex", "--note-stdin"), command?.arguments)
        assertEquals("be brief", command?.stdin)
        val cleared = routineActionCommand(RoutineAction(action = "configure", name = "scout", schedule = "", model = ""))
        assertEquals(listOf("configure", "scout", "--json", "--schedule=", "--model="), cleared?.arguments)
        assertEquals(
            listOf("configure", "scout", "--json", "--schedule=20 */4 * * *"),
            routineActionCommand(RoutineAction(action = "configure", name = "scout", schedule = "20 */4 * * *"))?.arguments,
        )
    }

    @Test
    fun textGoesOverStdinAndValuesCannotBecomeFlags() {
        val reply = routineActionCommand(RoutineAction(action = "mail-reply", name = "scout", id = "20261202-151719-014209-routine", subject = "--apply", text = "yes"))
        assertEquals(listOf("mail", "reply", "scout", "20261202-151719-014209-routine", "--subject=--apply", "--json"), reply?.arguments)
        assertEquals("yes", reply?.stdin)
        val edit = routineActionCommand(RoutineAction(action = "propose-edit", name = "scout", file = "PLAYBOOK.md", subject = "tighter", text = "body"))
        assertEquals(listOf("propose-edit", "scout", "--file=PLAYBOOK.md", "--note=tighter", "--json"), edit?.arguments)
        val companion = routineActionCommand(RoutineAction(action = "propose-edit", name = "self-improve", file = "MISSION.md", subject = "s", text = "body"))
        assertEquals(listOf("propose-edit", "self-improve", "--file=MISSION.md", "--note=s", "--json"), companion?.arguments)
        assertEquals(
            listOf("start", "nightly-ci", "--json", "--runner=claude", "--effort=high"),
            routineActionCommand(RoutineAction(action = "start", name = "nightly-ci", runner = "claude", effort = "high"))?.arguments,
        )
        assertEquals(listOf("show", "scout", "nightly/scout-journal:reports/2026-12-01.md", "--json"),
            routineReportArguments("scout", "nightly/scout-journal:reports/2026-12-01.md"))
    }

    @Test
    fun actionsThePageWouldNeverSendAreRefused() {
        val refused = listOf(
            RoutineAction(action = "configure", name = "../x"),
            RoutineAction(action = "configure", name = "scout", schedule = "0 1 * * *; rm -rf"),
            RoutineAction(action = "configure", name = "scout", runner = "Gpt 5"),
            RoutineAction(action = "configure", name = "scout", model = "a b"),
            RoutineAction(action = "configure", name = "scout", effort = "huge"),
            RoutineAction(action = "configure", name = "scout", note = "x".repeat(4001)),
            RoutineAction(action = "start", name = "scout", model = "--dangerously"),
            RoutineAction(action = "mail-reply", name = "scout", id = "../../etc", text = "x"),
            RoutineAction(action = "mail-reply", name = "scout", id = "20261202-151719-014209-routine", text = " "),
            RoutineAction(action = "mail-new", name = "scout", subject = "two\nlines", text = "x"),
            RoutineAction(action = "propose-edit", name = "scout", file = "../../AGENTS.md", text = "x"),
            RoutineAction(action = "propose-edit", name = "scout", file = "sources.json", text = "x"),
            RoutineAction(action = "install", name = "scout"),
            RoutineAction(action = "", name = "scout"),
        )
        for (request in refused) assertNull(routineActionCommand(request), request.toString())
        for (source in listOf("", "--json", "a\nb", "x".repeat(1001))) assertNull(routineReportArguments("scout", source), source)
        assertEquals(listOf("show", "scout", "/r/a.log", "--json", "--whole"), routineReportArguments("scout", "/r/a.log", whole = true))
        assertNull(routineDetailArguments("Scout"))
    }

    @Test
    fun marginNotesGoOverStdinAsJsonWithTheAnswer() {
        val notes = listOf(RoutineNote(14, 26, "yes: the figures"), RoutineNote(40, 52, "later"))
        val reply = routineActionCommand(RoutineAction(action = "mail-reply", name = "scout", id = "20261202-151719-014209-routine", notes = notes))
        assertEquals(listOf("mail", "reply", "scout", "20261202-151719-014209-routine", "--subject=", "--json", "--json-stdin"), reply?.arguments)
        assertEquals(
            """{"body":"","notes":[{"start":14,"end":26,"comment":"yes: the figures"},{"start":40,"end":52,"comment":"later"}]}""",
            reply?.stdin,
        )
        for (bad in listOf(RoutineNote(5, 5, "x"), RoutineNote(-1, 3, "x"), RoutineNote(0, 3, " "), RoutineNote(0, 300_000, "x"))) {
            assertNull(routineActionCommand(RoutineAction(action = "mail-reply", name = "scout", id = "20261202-151719-014209-routine", notes = listOf(bad))), bad.toString())
        }
    }

    @Test
    fun anotherSchedulerMarkedPausedIsOneValueNeverAFlag() {
        val label = "Claude scheduled task field4-nightly-consolidate"
        assertEquals(
            listOf("configure", "consolidate", "--json", "--paused-elsewhere=$label"),
            routineActionCommand(RoutineAction(action = "configure", name = "consolidate", pausedElsewhere = label))?.arguments,
        )
        assertEquals(
            listOf("configure", "consolidate", "--json", "--resumed-elsewhere=--apply"),
            routineActionCommand(RoutineAction(action = "configure", name = "consolidate", resumedElsewhere = "--apply"))?.arguments,
        )
        for (bad in listOf("", "a\nb", "x".repeat(201))) {
            assertNull(routineActionCommand(RoutineAction(action = "configure", name = "consolidate", pausedElsewhere = bad)), bad)
        }
    }

    @Test
    fun continueAndHandoffRunAFixedCommandOnOneOfTheRoutinesLogs() {
        val log = "/Users/marc/.afield/routines/scout/20261202-191549-393411.log"
        assertEquals(listOf("tools/routines.py", "resume", "scout", log),
            routineTerminalArguments(RoutineAction(action = "continue", name = "scout", source = log)))
        assertEquals(listOf("tools/routines.py", "handoff", "scout", log),
            routineTerminalArguments(RoutineAction(action = "handoff", name = "scout", source = log)))
        for (bad in listOf("", "--whole", "nightly/ci-journal:reports/2026-12-02.md", "/etc/passwd", "a\nb.log")) {
            assertNull(routineTerminalArguments(RoutineAction(action = "continue", name = "scout", source = bad)), bad)
        }
        assertNull(routineTerminalArguments(RoutineAction(action = "continue", name = "Not A Name", source = log)))
        assertNull(routineTerminalArguments(RoutineAction(action = "start", name = "scout", source = log)))
    }

    @Test
    fun aRoutineTerminalReportsTheFolderItsAgentRunsIn() {
        val answer = """{"argv": ["/bin/claude", "--resume", "abc"], "cwd": "/Users/marc/field4"}"""
        assertEquals(Path.of("/Users/marc/field4"), routineTerminalDirectory("$answer\n"))
        assertEquals(Path.of("/Users/marc/field4"), routineTerminalDirectory("warning: a note on stderr\n$answer\n"))
        for (bad in listOf("", "scout: that run recorded no agent session", "{}", """{"cwd": "relative"}""", """{"cwd": null}""")) {
            assertNull(routineTerminalDirectory(bad), bad)
        }
    }

    @Test
    fun aRoutineTerminalsTitleSaysWhichRunItIs() {
        val log = "/Users/marc/.afield/routines/scout/20261202-191549-393411.log"
        assertEquals("scout: its own session, run of 2026-12-02 19:15",
            routineTerminalTitle(RoutineAction(action = "continue", name = "scout", source = log)))
        assertEquals("scout: handoff, run of 2026-12-02 19:15",
            routineTerminalTitle(RoutineAction(action = "handoff", name = "scout", source = log)))
        assertEquals("scout: handoff", routineTerminalTitle(RoutineAction(action = "handoff", name = "scout", source = "/x/other.log")))
    }

    @Test
    fun aPastedTokenGoesOverStdinWithTheTerminalsLineBreakRemoved() {
        // `claude setup-token` prints the token wrapped across two lines; a paste keeps the break.
        val stored = routineActionCommand(RoutineAction(action = "sign-in-token", text = "sk-ant-oat01-abcdefghij\nKLMNOP_qrs-tuv \n"))
        assertEquals(listOf("install-scheduler", "--apply", "--json", "--env=CLAUDE_CODE_OAUTH_TOKEN"), stored?.arguments)
        assertEquals("sk-ant-oat01-abcdefghijKLMNOP_qrs-tuv\n", stored?.stdin)
        for (bad in listOf("", "short", "sk-ant-oat01-abcdefghij;rm -rf /", "x".repeat(1001))) {
            assertNull(routineActionCommand(RoutineAction(action = "sign-in-token", text = bad)), bad)
        }
        assertEquals(
            listOf("install-scheduler", "--apply", "--json", "--unset-env=CLAUDE_CODE_OAUTH_TOKEN"),
            routineActionCommand(RoutineAction(action = "sign-in-forget"))?.arguments,
        )
        assertEquals(listOf("check-sign-in", "--runner=codex", "--json"), routineActionCommand(RoutineAction(action = "sign-in-check", runner = "codex"))?.arguments)
        for (runner in listOf(null, "", "field", "--x")) assertNull(routineActionCommand(RoutineAction(action = "sign-in-check", runner = runner)), runner.toString())
    }
}
