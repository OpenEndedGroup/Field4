# AI features

Ask a question about the box you're working in, ask for an edit at the cursor, or let AI suggest
what to write next. Field includes the selected box and cursor position with your request, so the
conversation starts where your work already is.

Start a conversation with ++cmd+4++, ask for an edit with ++cmd+3++, or press
++ctrl+space++ to mix AI suggestions into ordinary completion. You can also use `ai("...")` to fill
in a function body from its signature. First, configure OpenAI, OpenRouter, Anthropic or a
[local model server](local_ai.md) from [`/welcome`](history_overview.md) or from the environment.

## Chat about one box

Select one box and press ++cmd+4++, or run **AI Chat (panel)** from the
command palette. Field opens the `ai-chat` output area for that box. The chat
receives the box's current code and can use the Field tools made available by
the server to inspect or propose edits to box properties and related source.

To speak a prompt instead of typing it, hold Right Option and Right Shift together
(Right Ctrl on Windows and Linux): see [Talking to AI4](voice_input.md).

![an AI Chat output area opened beneath a box named Texture. The reader's question, right-aligned in italics, is "how does Camera work in this code?"; under a GPT-5.2 label the answer runs as headed prose with copyable code blocks, quoting the box's own three lines back, then the push-constant block from the vertex shader, then the opening of `Camera.kt` with its file path named](assets/screenshot_47.png)

The conversation belongs to the box. Field saves it with the document, including model
labels, tool results and images. When you reopen a document or restart Field, its panels return
without running the boxes, with their selected code properties, sizes and collapsed states. Close a
panel and you can reopen it with **AI Chat (panel)**; the conversation is still there. Restoring
panels leaves keyboard focus where it is. Unsent drafts are not saved. Different property editors
of the same box share the conversation.
`/clear` deletes the box's saved conversation and starts a new one. Finish the current
AI turn before clearing. Ordinary document autosave also checkpoints running replies.

After a restart, AI4 first tries to resume from a matching provider checkpoint. OpenAI uses its
saved conversation and response IDs; Local and OpenRouter use structured message history, including
tool calls and results. A checkpoint must match the provider, endpoint, model, code property,
assistance mode and saved transcript. If it cannot be used, or the provider has no checkpoint
support, AI4 starts a new thread with recent saved text as context.

The full transcript stays in the document's `<box-id>_ai4_chat_history_.md` sidecar. When Field
reconstructs a thread from text, it uses at most the most recent 64,000 characters, preferring whole
turns. The chat's pictures are files in the document's [`ai4_blobs` folder](document_on_disk.md#the-pictures-in-an-ai4-chat). Saved images remain visible in that case, but must be attached again for fresh image analysis.

Use `/context` to see whether a checkpoint was saved or resumed, or why Field fell back to the
transcript. The same events appear in the server log under `ai4.continuation`, with the provider,
model and opaque continuation IDs; credentials and conversation text are excluded. The last 12
are also available on the box as `getPropertyRaw("_ai4_continuation_diagnostics")`.

### Suggestions as you type

Pause while writing a message and AI4's fast model suggests how it goes on, in grey after the
cursor. Press ++tab++ to take the suggestion, ++arrow-right++ to take its next word, or ++escape++ to drop it; typing
the same letters keeps the rest. A suggestion is one short request with the box's name, the start of
its code, the last few turns and your draft. `/autocomplete off` turns suggestions off in this
browser and `/autocomplete on` brings them back; `AFIELD_AI4_CHAT_AUTOCOMPLETE=off` turns them off
for a whole Field, and `AFIELD_AI4_CHAT_AUTOCOMPLETE_MODEL` picks a model other than the fast one.
Moving the caret to the end also schedules a suggestion; trailing whitespace is preserved. Field
runs one request per composer at a time. If you change the draft while it is running, Field requests
the latest draft after the stale reply returns.

??? aside "Suggestion requests and diagnostics"
    On the direct OpenAI path, the default fast model uses a single tool-free request with reasoning
    disabled. Local and OpenRouter use the same small text request without hosted conversation state.
    Stable box and conversation context is sent separately before the draft so backends can reuse its
    prefix. Cache hits depend on the provider, matching content and minimum cacheable length; Field
    does not pad short prompts. Cached-input and cache-write tokens appear in the usage ledger.
    The direct OpenAI GPT-6 path marks the stable context boundary with a 30-minute cache lifetime,
    without writing each changing draft into the prompt cache. Local and OpenRouter omit those options.

    Request timings and model identity are logged under `ai_completions` and in
    `~/.afield/logs/ai_usage/`. In the developer console,
    `(await import('./aiChatAutocomplete.js')).chatAutocompleteDiagnostics()` distinguishes
    requested, shown and discarded suggestions, including empty replies, moved cursors and typing
    past a suggestion. It records character counts and outcomes, not the draft or suggested words.

Misspelled words in the message are underlined as you type. In Field's own window, right-click one
for corrections or to add it to the dictionary.

### Writing while it works

Open the **≡** menu at the bottom right of the chat to send your draft with **Correct this run**
or **Do next**. Return sends a correction; Alt–Return sends a follow-up.
The same menu holds **Stop**, **Recall queued**, **Context** and **Open Garden**.
A correction enters after the current tool round. A follow-up waits until the current run ends.
If AI4 is idle, either choice starts a turn immediately.

Undelivered messages appear as *queued*, labelled with their timing. **Recall queued** returns
all undelivered messages and their attachments to the input so you can edit them. A message already
read by the model cannot be recalled. Queues are held in memory and do not survive closing Field.

**Stop** requests cancellation and returns undelivered messages as drafts instead of running them.
It does not undo edits or stop a box that AI4 has already launched. A blocking provider request or
tool may take time to return; no subsequent tool should start after the stop request.

#### Try correcting a run

Run this in a box to give AI4 a small tool with a visible pause. The pause suspends the tool without
blocking Field's main loop. This demo and the next two use your configured model when you send their
requests; running the setup code alone makes no model request.

<!-- ai4-demo: controls -->
```diffstatic {data-lang=kotlin}
import kotlinx.coroutines.delay

aiTool("demo.tick") {
    describe("Wait two seconds, then return the requested label.")
    val label by param<String>("label for this step")
    action {
        delay(2000)
        mapOf("success" to true, "label" to label())
    }
}
markdown("demo", "Open this box's AI4 chat and ask for five labelled steps using demo.tick.")
```

Ask: “Call demo.tick five times, one at a time, with labels red-1 through red-5.” While it is
working, send “Use blue for the remaining labels” with **Correct this run**. Then choose **Do next** from the menu
and send “Explain the labels you used.” The correction belongs inside the first run; the explanation
starts afterwards. Repeat and use **Recall queued** or **Stop** to compare their effects.

![AI4 chat reports red-1 followed by blue-2 through blue-5, answers the queued explanation in a later turn, and shows a subsequent run stopped by the user. The burger menu inside the text entry shows Correct this run, Do next, Stop, Recall queued, Context and Open Garden.](assets/ai4_run_features/controls.png)

The **Garden** view has its own queue. Each reply keeps the branch it was sent from; it does not
steer a running turn in the linear chat.

### Waiting for long builds

An agent that starts a long [derived build](studies.md#build-derived-results-without-blocking-edits)
can end its turn and leave the waiting to Field, which resumes the conversation with the build's
outcome when it finishes. No model request is made while it waits. See
[Let AI4 Wait for Long Builds](ai4_long_builds.md).

### Browsing saved states

When a document registers a `stateTree` provider or an extension uses `branchState`,
**States** appears at the top of AI4 chat to browse its histories and saved conversation
branches. Saved extension snapshots also keep the browser available after reopening.
In an ordinary chat, you can open the browser from **Branches** in the ☰ menu beside the message box.
The current position has a cyan circle and a **current** label. Select any node to inspect it
without leaving your current state.

Choose **Reference in chat** to add the selected state to your draft. AI4 can then retrieve its
contents when needed. To compare two states, choose **Keep for comparison**, select the second,
and choose **Discuss differences**. Field keeps your draft and waits for you to send it.

The tree updates as states are saved, keeping your selection and draft. You can also refresh it
or use Older/Newer to page through a long history; edges whose parents are outside the current
page are labelled.

Conversation nodes identify the extension snapshots that were recorded at that point. Each
provider describes what it saves, such as a retained undo chain or checked source revisions.
For the chat’s own conversation history, use **Continue from here** to make the selected node
current (see [Going back](#going-back)). Other histories are available for browsing only; there
is no merge or whole-document restore here.

AI4 and external agents share four tools:

| Tool | Behaviour |
| --- | --- |
| `StateListRequest` | List histories, search names/IDs, page through node metadata, and discover `canFork`. No state bodies are included. |
| `StateReadRequest` | Read by exact ID or unique exact name within a history. Large states have bounded character pages; pass the returned `revision` on subsequent pages. |
| `StateShowRequest` | Reveal the history and selected state in the human browser. Success requires frontend acknowledgement. This shows ancestry and saved text, not reconstructed geometry. |
| `StateForkRequest` | Create a named saved child within this document, leaving the active state unchanged. Only available for providers reporting `canFork`. |

For example, ask AI4 to “list saved states”, “read Courtyard alternative”, or
“show that state in the browser”. History labels and state names must be unique;
ambiguous names require the exact IDs returned by the list tool. References from
the browser already carry those IDs. No operation silently chooses among duplicates.

Conversation forks are saved empty children that inherit the transcript, memory
and registered snapshots. Continue one with **Continue from here**, or with
`/branches` and `/branch <number>`; both follow the same restoration and conflict rules.
A `SourceStudy` fork copies the saved source into a named child revision without
compilation or changes to live source or `HEAD`. Creating a branch does not activate
it. These are provider-specific histories, not complete document forks.

A document can expose an existing history without adopting a new persistence format:

```diffstatic {data-lang=kotlin}
import afield.ai.completion.*
import afield.ai.diagnostics.*
import afield.ai.models.*

// Connect these callbacks to your existing saved-state store.
stateTree(
    "design",
    "Design",
    read = {
        StateTreeSnapshot(
            nodes = [StateTreeNode("saved-1", title = "Initial design")],
            current = "saved-1",
            note = "Saved authored states",
        )
    },
    inspect = { id ->
        require(id == "saved-1")
        "Width: 6000 mm"
    },
)
```

The callbacks must only read saved data: no compilation, restoration or builds.
Node IDs must remain stable and unique; `parents` contains explicit ancestry.
For an existing `SourceStudy`, use `stateTree("recipe", "Recipe", myStudy)`.
This reads saved revision metadata and verifies source hashes without re-running
admission. It also supports named saved forks. A custom provider remains read-only
unless it supplies a `fork = { parentId, name -> ... }` callback that returns a new
saved child ID without activation or restoration. Histories that prune old states
must establish durable branch storage before offering that callback. Registration
belongs to the box's run and is replaced when re-run.

### Going back

Hover over one of your messages and two buttons appear. **rewind** takes the
conversation back to just before that message; **edit** does the same and puts
the message back in the input, so you can change it and send it again. Nothing
is thrown away: the turns after that point stay as a branch.

To see the branches, open the ☰ menu beside the message box and choose
**Branches**. The conversation is drawn as a graph with the current point marked.
Select any point to read it. Choose **Continue from here** and carry on chatting from there.
The branch you leave is kept, so you can come back the same way.
From the keyboard, `/branches` lists the branches and `/branch 1` switches to one.

If the turns you rewound changed the document, Field asks whether to undo those
changes too. It undoes the box edits those turns made, and only those, and
deletes the boxes they created. An edit someone has changed since is left alone,
and so is a created box someone has since edited, moved or connected to another;
the reply names the boxes it kept and why.
The shape of the conversation is kept in `<box-id>_ai4_session_.jsonl` beside the
transcript, with its images in the document's `ai4_blobs` folder.

`/context` shows what the last turn sent besides the conversation itself: each
part of the instructions, its size, and what the provider keeps of it. That
differs by provider. OpenAI keeps the conversation on its side, so the stable
instructions go into it once and the context that changes between turns is added
with every turn. A long conversation grows that way, but it stays cacheable, which
costs less than sending the changing context separately.
Anthropic gets the stable instructions with every request and the changing context
with the newest request only.

### Inspecting a run

The **Context** button opens the same report as `/context`, followed by pending-input counts and
recent durable run events. Inspecting a run is local to the panel: the report is not appended to the
conversation sent to the model.

Tool events distinguish **started**, **completed** and **failed**. A completed tool has returned;
its separate verdict says whether the structured result reported success. A start without an ending
event can help you find work interrupted when Field closed.

#### Try successful and unsuccessful calls

Run this setup in another box. Its tool returns a verdict without throwing an exception.

<!-- ai4-demo: events -->
```diffstatic {data-lang=kotlin}
aiTool("demo.verdict") {
    describe("Return a requested test verdict without changing the document.")
    val pass by param<Boolean>("whether this test should pass")
    action {
        mapOf("success" to pass(), "message" to if (pass()) "Passed" else "Held")
    }
}
markdown("demo", "Ask AI4 to call demo.verdict with pass=true, then pass=false.")
```

Send “Call demo.verdict once with pass=true and once with pass=false, then report both outcomes.”
Open **Context** afterwards. Both calls completed, but the second verdict is false. Reopen the
saved document and inspect again: durable events remain even when the in-memory context report
is no longer available.

![The run inspector shows demo.verdict returning success=false, followed by a tool.completed event. Argument and result snapshot references appear beside the call.](assets/ai4_run_features/events.png)

### When older context is shortened

For local and other stateless Responses providers, Field shortens older outputs between turns and
drops whole older turns when a request would exceed the context window. Context-reduction events
record why this happened and keep before-and-after snapshots locally. The saved conversation is
not deleted. A provider-managed compaction is labelled separately: Field cannot recover the
provider's hidden context from its response identifier.

#### Try shortening an earlier tool result

This tool generates a small table long enough for Field's old-output reduction to apply. Use a
local or other stateless Responses provider for this exercise.

<!-- ai4-demo: context -->
```diffstatic {data-lang=kotlin}
aiTool("demo.samples") {
    describe("Generate eighty labelled square-number samples as a table.")
    action {
        (1..80).joinToString("\n") { i -> "sample %03d: value=%06d, square=%08d".format(i, i, i * i) }
    }
}
markdown("demo", "Ask AI4 to call demo.samples, then send a second message in this chat.")
```

Ask “Call demo.samples and tell me the last square.” After the reply, send “What was the first
sample?” Open **Context** to find the `settle-old-output` reduction and its before-and-after
snapshot references. Enter `/context <hash>` with either reference to read that snapshot without
changing the conversation. The inspector shows the first 32,000 characters; the complete compressed
snapshot stays on disk. On a hosted provider this particular reduction is not expected; the report
continues to describe the provider's own placement and any compaction it reports.

![A context.reduced event records the settle-old-output reason and separate before and after snapshot references, followed by the next run's prepared input.](assets/ai4_run_features/context.png)

??? aside "About these captures"
    The three examples are executed by the [demo and capture runner](https://github.com/OpenEndedGroup/Field4/blob/main/tools/capture_ai4_run_features.py)
    in a separate browser and temporary workspace. The reduction figure exercises Field's real stateless
    Responses bridge against the live OpenAI API; it is not a local-model performance result. The
    model generates the reply and Field performs the reduction. No transcript or inspector content is
    substituted for the capture.

Snapshots can include prompts, source and images. They stay in the document's `ai4_events` folder
alongside the event log, and are not automatically pruned. Treat that folder as conversation data
when sharing a document. Inspecting an earlier context does not rerun tools or restore the live world.

You can paste images into the chat input when the change you want is easier to point at than
describe. OpenAI and Claude models receive them with your message, even when you send it while
AI4 is still working.

Field shrinks large pictures to 2048 pixels on the longer side before sending them to the model,
whether you've pasted them or a tool has captured them. You can still ask AI4 to "read the small
label in the corner" of a large window. It can use
[`CropImageRequest`](ai4_tools.md#tool-cropimagerequest) to look at a small part of the original at
full resolution. Field keeps the originals in `~/.afield/logs/ai4_image_originals`, removing the
oldest first to keep the folder within 2 GB.

A chat is saved with its box, rewound turns included. [Reading saved AI4 chats](ai4_chat_archive.md)
shows how to read one back as a tree and have AI4 write a shorter version of it beside the original.

![two boxes on the canvas, window joined to Texture by a cyan cable, with the Texture box's AI Chat area open below them. The question is "what do you see in this image?", and above it sits the pasted attachment itself: a screenshot of these same two boxes. The answer describes a dark node-based canvas with a smaller node labelled window and a larger one labelled Texture, a curved cable between them, and a panel labelled AI Chat. An empty input reading "Ask about this box..." is at the bottom](assets/screenshot_53.png)

For a complete conversation that changes code and inspects its result, try
[Talking a function into existence](function_conversation.md). It provides a
blank three-channel signal document, a developed example with saved conversations,
and editable tools for plotting, checking and exporting the function.
[Talking a shader into existence](stacksl_conversation.md) does the same for a
StackSL program drawn live in a window, with three recorded sessions, and
[Talking to the StackSL in your shader](stackauto_conversation.md) for the
`stack.auto` slots inside your own vertex and fragment shaders.

### Giving AI4 a directory of context

Drop a folder onto the canvas and choose **Create directory context proxy** to let AI4 read from
it. The desktop client can supply its path; in a browser, Field may ask for the absolute path on the
server's machine. The resulting box points to the folder. It does not copy the tree or create a box
for each file. To use an external folder, link it rather than choosing **Create proxy for copy in
document folder**.

For example, drop a source checkout or a folder of Markdown notes, then ask:

> List the files available through the “Reference notes” proxy. Search its Markdown files for
> “boundary conditions”, read the matching passages, and cite the file paths and lines.

Replace “Reference notes” with your proxy box's name. AI4 can read the box to get a fresh catalogue
of its contents, then read a file through a reference such as `proxy:<box-uid>/notes/boundaries.md`.
Each excerpt includes a source hash and continuation offset, so a later read can detect if the file
has changed. PDFs use the same text-layer extraction as individual PDF proxies; scanned pages still
need extraction or OCR.

Literal search uses `WorkspaceSearchRequest` with `scope="FILE_PROXY"`, `proxyBox` set to the
box UID or unique name, and the usual query, extension and root-relative path filters. Its matches
include a directly readable `attachmentRef`. Other literal-search scopes remain confined to their
selected roots: they do not silently expand to every linked folder.

Saved directory proxies also join semantic search's **workspace** corpus, with results owned by
the proxy box and paths that can be read through it. Save the document so the index can discover
the proxy. External edits, additions and deletions are checked independently of the document's
metadata, with a five-second fingerprint cache; semantic results still depend on index rebuilding.
For a just-edited file, use literal search or an attachment read rather than assuming the semantic
index has already caught up.

!!! note "Bounded, read-oriented context"
    Enumeration considers at most 10,000 entries and 2,000 candidate files, to depth 32, under a
    two-second cooperative time limit. Candidates are at most 2 MiB; explicit child reads allow
    up to 10 MiB. Semantic indexing retains up to 80,000 text characters per file. Partial scans
    are reported rather than presented as exhaustive; narrow literal search with `pathPrefix`
    to search a particular subtree.

    Hidden entries, symlinked children and common generated/dependency directories are excluded.
    Nested `.gitignore` files support basic patterns and negation; global Git excludes and
    `.git/info/exclude` are not consulted. Unsupported escaped patterns fail closed for that
    subtree. These are read boundaries, not a sandbox for arbitrary code an agent can execute.

    The box's displayed `contents` is a generated description, not an editable directory or a
    promise that every file has been loaded into the prompt. Linked folders are not bundled
    when you share the Field document; the receiving machine needs the referenced paths.

## Chat at an editor location

Press ++cmd+3++, or run **AI Chat in editor**. With a selection, Field
marks that range as the requested rewrite; without a selection, it marks the
cursor position. The request also identifies the current box property and line.

![three lines of a Kotlin box, the first reading `var v = listOf<Vec2>()`, with a single-line request field opened inline between lines 3 and 4 and holding the typed text "give me 100 random Vec2's"](assets/screenshot_46.png)

An edit can arrive as a *provisional* value rather than immediately replacing
the saved property:

![a box named Untitled on the left, ringed in a dashed orange outline with a small orange `code` chip on its corner. On the right the editor holds the list construction on line 4 and, below it, a three-line `v.map { ... }` block on a green background with a green bar down the right-hand gutter; line 6 beneath it is on a dark red background with a red gutter bar](assets/screenshot_48.png)

Monaco shows additions and deletions. Use the editor controls or the command
palette actions **Accept All Provisional** / **Reject All Provisional**, either
for the current editor or everywhere, to resolve them.

![the command palette open over the editor with `>ac` typed. "Accept All Provisional (Everywhere)" is selected at the top and marked "recently used"; "AI Chat (panel)" follows with its command-4 shortcut, then a rule, then "Accept All Provisional (This Editor)" under the heading "other commands", and the Add Cursor entries with their shortcuts below that](assets/screenshot_49.png)

## Ask AI about a displayed error

**Apply Intelligence to Error message** sends the current editor context plus
Field's last displayed error. Any resulting code change follows the same
provisional-edit path, so it remains reviewable before acceptance.

![the command palette open with `>ai` typed, listing AI Chat (panel), AI Chat in editor, Apply Intelligence, and "Apply Intelligence to Error message", which is the selected row, with the shift-option-0 shortcut beside it. Behind the palette, line 10 of the box reads `Math.cost(a)` with a red dot under the typo, and a red-bordered banner directly beneath it reads "Unresolved reference: cost"](assets/screenshot_51.png)

![the same box after the request. Its canvas tile now carries a small red mark instead of a green one. In the editor, line 10 with `Math.cost(a)` is on a dark red background above the "Unresolved reference: cost" banner, and below the banner a two-line block on a green background offers the same expression spelled `Math.cos(a)`](assets/screenshot_52.png)

## AI-assisted completion

++ctrl+space++ opens Field's [completion panel](completion_doc_browser.md). Kotlin completions come from
Field's compiler-backed completion path; [Python](python.md) completion uses Jedi. Field can
also request AI candidates in the background and add at most three of them to
the same list when they arrive.

```diffstatic_runner {data-lang=kotlin capture="ui" region="editor" warm-completion=true screenshot="assets/ai-autocomplete.png" wait="0" timeout="90" embed=true hidden=true name="ai-autocomplete"}
ui.eval(
    "window.localStorage.removeItem('field.suggest.recency.v1'); var s=document.createElement('style');s.textContent='.tick_text.ok{display:none !important}';document.head.appendChild(s);return 'setup';",
)
ui.openEditor(id)
ui.pause(700)
ui.waitForSelector(".monaco-editor", 15000.0)
ui.clickSelector(".monaco-editor")
ui.pause(300)
ui.press("Control+A")
ui.type("var time = 0.0\nval speed = 0.5\nval wobble = si")
ui.pause(300)
ui.press("Control+Space")
ui.waitForSelector(".afield-suggest-row", 30000.0)
ui.waitForSelector("text=AI 1", 20000.0)
ui.pause(600)
```

AI completion is asynchronous. The ordinary completion list can be used before
the AI request finishes, and a missing key or remote failure should not prevent
compiler-backed candidates from appearing. Where AI suggestions sit among the others is described
in [How completions are ranked](completion_ranking.md).

## The `ai()` function macro

Inside a named Kotlin function with explicit parameter and return types,
`ai("description")` asks Field to generate the implementation of a private
forwarded function:

```diffstatic {data-lang=kotlin}
fun randomWiggle(radius: Double, center: Vec3): FLine {
    ai("makes an FLine that wiggles around center")
}
```

On the first expansion, Field asks the configured model for a function with the
derived name and exact signature, then compile-checks the answer. It makes three
attempts, handing the compiler's errors back to the model between them; if the
third still does not compile, Field keeps that code and says so in a
notification rather than failing the expansion. The generated block is stored in
the box's `attic` property. Later expansions reuse it only while the function
signature and prompt still match; changing either causes Field to generate a
replacement.

![a box named wiggle with its `lines` output area open below it, holding a white jagged path that doubles back on itself several times. In the editor beside it, `fun randomWiggle(radius : Double, center : Vec3) : FLine` has a single-line body, `ai("makes an FLine that wiggles around center")`, and line 7 calls it, with a small `ok` chip at the end of that line](assets/screenshot_56.png)

## Give the AI a tool of your own

The tools a chat already has, with a worked call for the common ones, are listed on
[AI4's built-in tools](ai4_tools.md).

You can give AI4 tools for your own work. Write a Kotlin class and a lambda,
register them together, and on the next turn the model can call your tool by name
and read what it returns.

The API is `afield.ai.tools.AgentToolExtensions`; you can register a tool directly
from a box.

### The smallest version

Paste this into a box and run it. It needs no API key: the last three lines call
the tool the same way a model's tool call does, so you can see the whole loop
before involving a model at all.

<!--
FIELD_TEST
id: docs.ai-features.tool-authoring.register-and-call
runner: backdoor-box
tags: [docs, ai4, tools]
timeoutSec: 90
expect:
  outputContains:
    - "MeasureRoom"
    - "The room's width in metres."
    - "[\"width\",\"depth\"]"
    - "area=13.02 acceptable=true"
  eventKinds:
    - output
-->
```diffstatic {data-lang=kotlin}
:::static
import com.fasterxml.jackson.annotation.JsonClassDescription
import com.fasterxml.jackson.annotation.JsonPropertyDescription

/*
The request class IS the schema. Its name is the tool's name, and these two
annotations are the only prompt this tool gets — write them for a reader who
cannot see the code.
*/
@JsonClassDescription("Measure a rectangular room and say whether it meets a minimum floor area.")
data class MeasureRoom(
    @JsonPropertyDescription("The room's width in metres.") val width: Double,
    @JsonPropertyDescription("The room's depth in metres.") val depth: Double,
    @JsonPropertyDescription("The smallest floor area, in square metres, that counts as acceptable.")
    val minimumArea: Double = 11.0,
)

// Implementing SummarisesForToolLog is what puts something readable in Field's
// tool I/O log; without it the log records only this class's name.
data class MeasureRoomResult(val area: Double, val acceptable: Boolean) : SummarisesForToolLog {
    override fun toolLogSummary() = "area=%.2f acceptable=%s".format(area, acceptable)
}

AgentToolExtensions.register(MeasureRoom::class.java) { _, request ->
    val area = request.width * request.depth
    MeasureRoomResult(area, area >= request.minimumArea)
}

// Now look at it the way the model will, with no model involved.
val ctx = ToolExecutionContext()
println(AgentToolExtensions.describe(ctx).single { "MeasureRoom" in it })

val answer =
    AgentToolExtensions.execute(
        ctx,
        "MeasureRoom",
        """{"width": 4.2, "depth": 3.1}""",
    ) as MeasureRoomResult
println(answer.toolLogSummary())
```

The first `println` is the schema, and it is worth reading: `width` and `depth`
are `required` because they have no default, `minimumArea` is not because it has
one, and every `@JsonPropertyDescription` is there. Enums become a string with an
enumerated list. That is the whole schema language.

The second is `13.02`, and it arrived by way of a JSON string, through the same
Jackson call the bridge makes, so a request class whose defaults or enums do not
survive the trip fails here rather than in the middle of a conversation.

Now select any box, press ++cmd+4++, and ask *"is a 4.2 by 3.1 metre room
big enough?"*

### Live coding

Registration is keyed on the tool's **name**, so re-running the box replaces the
tool rather than adding a second copy of it, and there is no order you have to
follow: register before you open the chat or after, and a conversation that is
already running picks the change up on its next turn. Editing the handler and
re-running is the intended way to work.

`AgentToolExtensions.unregister("MeasureRoom")` takes it away again.

One rule: the class's simple name has to be unique across the whole
conversation, which includes Field's own built-in tools. Naming your request
class `Commentary` or `EditFileRequest` is rejected with an error saying so,
rather than shadowing a tool the model has been told it can rely on.

### Deciding when a tool is offered

Every registered tool costs its schema on every request, in every conversation,
whether or not the subject ever comes up. The second argument is a gate, asked
each turn:

```diffstatic {data-lang=kotlin}
AgentToolExtensions.register(
    MeasureRoom::class.java,
    available = { thereIsAPlanOpen() },
) { _, request ->
    /* … */
}
```

A closed gate removes the tool from the list the model is shown, rather than
leaving it visible and failing when called.

A tool most conversations never need can be listed by name only. Its schema is
sent the first time the model asks for it, and stays for the rest of that
conversation:

```diffstatic {data-lang=kotlin}
aiTool("survey.export") {
    describe("Write the survey as CSV.")
    exposure(ToolExposure.DEFERRED)
    effects(ToolEffect.FILESYSTEM_WRITE)
    action { /* … */ }
}
```

`effects(...)` says what a call does. A tool that declares
`ToolEffect.MUTATE_DOCUMENT` is refused on a read-only document before its action
runs, and MCP clients see the declaration as `readOnlyHint` and `destructiveHint`.
For `AgentToolExtensions.register` the same two settings are
`meta = ToolMeta(namespace, exposure, effects)`.

### Many calls at once

The chat has a tool for writing small programs over its other tools. When a
request means a dozen similar calls (run every box, try eight values, tag every
note that has a TODO), the model can send one short JavaScript program instead,
and only what the program returns comes back into the conversation. Your tools
are callable from those programs like the built-in ones: `tools.MeasureRoom({...})`,
and a box-authored tool by its own name or the name the model sees,
`tools["echo.box"]({...})` or `tools.echo_box({...})`. The model sees a box tool's
name with every character other than letters, digits, `_` and `-` turned into `_`,
because the model providers accept no others, so two tools whose names would meet
that way (`house.check` and `house_check`) cannot both be registered. In the chat panel,
the program's title tells you what it set out to do. Open it to see its code, its output and
each tool call with its timing.

A call that fails stops the program. If a tool could not run, or its result says
`success: false` or `error: true`, the call throws a `ToolFailure` whose `result` is
what the tool returned, so the steps after a failed check do not run unless the
program catches it. `tools.MeasureRoom.raw({...})` returns the result without
throwing, for a program that looks at failures on purpose. A tool that ran and
reports a verdict, such as `qualified: false` or a list of holds, has not failed;
`check(r.qualified, "the openings are not qualified")` is how a program stops on it.

`progress("Checking 12 window placements")` shows a line in the panel while the
program runs; `text(...)` lines come back to the model when it ends. A program has
60 seconds unless it asks for more, at most 300, and is never retried. A tool call
it makes that waits (`timeoutSeconds`, `waitSeconds`) waits no longer than the
program has left, so a long job should be started and its handle returned, not
waited for inside the program. A result too large to keep in the conversation is
stored whole, and the call's record names it (`evidence: "ai4ev:…"`) for
`ReadToolEvidenceRequest` to read back.

Programs run in a sandbox that reaches the tools and nothing else: no files,
network, timers or Java. Edits a program makes are applied as it goes, exactly as
the same calls made one at a time would be, so a program that stops halfway leaves
its earlier edits in place, undoable like any other.

### More than a tool: `agentExtension`

A box can give the agent more than tools. Inside `agentExtension { }` it can add
context the agent reads at the start of every turn, look at each tool call before
it runs and refuse it, look at the result afterwards, and add chat commands:

```diffstatic {data-lang=kotlin}
agentExtension("studio") {
    context("tempo") { "The piece is at 96 bpm; keep edits in time." }
    beforeTool({ it == "DeleteBoxRequest" }) { refuse("Ask before deleting boxes in this document.") }
    afterTool { call, result -> if (!result.ok) println("${call.name} failed: ${result.summary}") }
    command("tempo", "show the tempo") { "**96 bpm**" }
}
```

An extension follows the same rules as `aiTool`: re-running the box replaces the
whole extension, a run that no longer declares a part removes it, and deleting the
box removes all of it. It applies to conversations about its own document. Each
hook has a quarter of a second; one that throws or takes longer is skipped and
reported in the log, so a broken hook cannot stop the agent. A `beforeTool` marked
`mandatory = true` is a guard instead: if it throws or does not answer within its
`timeoutMs`, the call is refused rather than run. Keep the checks that must hold
(a design revision, a qualification) in the tool that does the work as well, where
no extension can be missing. Context arrives marked
as coming from the document rather than as instructions, at most 4,000 characters a
part. `/help` lists the commands extensions add. [AI4 paints](ai4_painting.md)
is a whole studio built this way, and [Experimenting with AI4](ai4_experiments.md)
adds a tool to it in the middle of a conversation.

Some state belongs to the conversation rather than to the document: a canvas the
agent paints on, a simulation it is steering. `branchState` hands that state to the
chat, which keeps a copy with every turn:

```diffstatic {data-lang=kotlin}
agentExtension("studio") {
    branchState(
        "canvas",
        save = { file -> canvas.saveState(file.path) },
        restore = { file -> canvas = file?.let { PaintCanvas.load(it.path) } ?: PaintCanvas() },
    )
}
```

Field calls `save` before and after every chat turn in the document and keeps
each copy once, by content, in the document's `ai4_blobs/state` folder. Rewinding
the chat to a request calls `restore` with the state from just before that request.
Switching to another branch with `/branch` restores the state at the end of that
branch. `restore` gets `null` when the conversation has no copy, for example a
conversation that began before the extension existed.

Before restoring, Field saves the state as it is and compares it with the state the
conversation last left. If something else changed it in the meantime, a person
dragging or a tool run from outside the chat, the state is left as it is and the
chat says so. `onConflict = BranchConflict.RESTORE` restores anyway, for state that
belongs to the conversation alone; the replaced state stays saved either way.
`resumeOnOpen = true` restores the state where the document's latest conversation
left it when the document opens. Leave it off for state the document saves itself.

### Returning something the model can read — and see

Two optional interfaces let the tool report what it did and return images:

- `SummarisesForToolLog`: one line for Field's tool I/O log. Without it the
  log records only your result's class name, so you cannot tell a turn
  where the model got what it needed from one where it got an error and gave up.
- `CarriesToolImages`: pictures. Both agent loops send them as real images:
  OpenAI and OpenRouter as a message following the tool output, Anthropic as
  image blocks inside the tool result itself. This is how a tool lets a model
  *look* at what it just did. A tool called over the MCP bridge returns them too, as MCP image
  content beside the JSON result (up to eight per call).

```diffstatic {data-lang=kotlin}
data class RoomReport(
    val area: Double,
    val acceptable: Boolean,
    override val toolImages: List<ToolImage>,
) : SummarisesForToolLog, CarriesToolImages {
    override fun toolLogSummary() = "area=%.2f acceptable=%s".format(area, acceptable)
}
```

`toolImages` is annotated `@get:JsonIgnore` on the interface, so override it as
shown rather than declaring your own image field. A tool result is serialised to
JSON and sent to the model as the function output, and a base64 PNG inside that
JSON is spent as text tokens: the model cannot see an image encoded in a string.

### A worked example you can run

`afield.graphics.render.GeometryAgentTools` is a real, public tool set built exactly
this way, over the loaders in [Geometry from disk](geometry_from_disk.md). Point
it at a directory and the model can find out what geometry you have and look at
any of it:

```diffstatic {data-lang=kotlin}
import java.io.File

GeometryAgentTools.addSearchRoot(File(System.getProperty("user.home"), "scans"))
GeometryAgentTools.register()
```

Two tools appear. This is the schema the model is shown for the second one,
verbatim from `AgentToolExtensions.describe(...)`:

```diffstatic {data-lang=json}
{
  "name": "InspectGeometryFile",
  "description": "Load one 3D geometry file and report its measurements — vertex and triangle counts, bounding-box extent, surface area, watertightness — and, unless render is false, return a rendered image of it to look at. Paths come from ListGeometryFiles.",
  "inputSchema": {
    "type": "object",
    "properties": {
      "path": {"type": "string", "description": "The file to inspect: a path from ListGeometryFiles, or an absolute path inside a search root."},
      "render": {"type": "boolean", "description": "Return a rendered image of the mesh. True by default; set false when only the numbers are wanted."},
      "yawDegrees": {"type": "number", "description": "Camera orbit around the vertical axis in degrees. Ask again with a different value to see another side."},
      "pitchDegrees": {"type": "number", "description": "Camera height above the horizon in degrees. Positive looks down on the object."},
      "wireframe": {"type": "boolean", "description": "Draw the triangle edges over the shading. Useful for judging mesh density; illegible above about 50,000 triangles."}
    },
    "required": ["path"]
  }
}
```

Called on the glTF sample that ships with Field, it answers with 77429 vertices,
108936 triangles, an extent of 0.073 × 0.029 × 0.074 metres, and this picture:

![The rendered mesh a model receives when it calls InspectGeometryFile](assets/ai_tool_demo/toycar_inspect.png)

The full session (both descriptors, both calls, both results) is in
[`session.md`](https://github.com/OpenEndedGroup/Field4/blob/main/public/docs/assets/ai_tool_demo/session.md);
it needs no API key and no model.

If you have no scans handy, this makes some and runs both tools over them,
including putting the picture the model would receive into the box's output:

<!--
FIELD_TEST
id: docs.ai-features.tool-authoring.geometry-tool
runner: backdoor-box
tags: [docs, ai4, tools, geometry]
timeoutSec: 120
expect:
  outputContains:
    - "InspectGeometryFile"
    - "watertight=true"
  eventKinds:
    - output
-->
```diffstatic {data-lang=kotlin}
:::static
import java.io.File

val root = File(System.getProperty("java.io.tmpdir"), "field-ai-tool-docs").also { it.mkdirs() }
if (!File(root, "knot.obj").isFile) torusMesh().saveObj(File(root, "knot.obj"))

GeometryAgentTools.clearSearchRoots()
GeometryAgentTools.addSearchRoot(root)
GeometryAgentTools.register()

val ctx = ToolExecutionContext()
println(AgentToolExtensions.availableToolNames(ctx))

val report =
    AgentToolExtensions.execute(
        ctx,
        "InspectGeometryFile",
        """{"path": "knot.obj", "yawDegrees": 34.0}""",
    ) as InspectGeometryFileResult

println((report as SummarisesForToolLog).toolLogSummary())

/*
The picture is NOT in the JSON the model reads — see the note above. It comes
back on the CarriesToolImages channel, which is what the bridge turns into a
real image message. Here it is in the box output instead:
*/
val image = (report as CarriesToolImages).toolImages.single()
display("<img src='" + image.dataUrl + "' style='width:100%'/>")
```

`execute` takes a name and a JSON string, which is exactly the shape a model's
tool call arrives in, so this runs the real tool path with the model left out.

Both examples are side by side in the
[ai_tool_demo](agent_transcripts.md#ai_tool_demo) starting point.

### If your tool takes a path, or anything else from the outside

A tool argument is a value a language model chose. For most tools that is
unremarkable, but a tool that reads a file, runs a command or calls a network
service needs a boundary of its own, and needs it in the handler rather than in
the prompt. `GeometryAgentTools` will only read inside directories you added as
search roots: it canonicalises the requested path and then walks up the parent
chain, which refuses a `..` that escapes, a symlink that points out, and a
sibling directory whose name merely starts with a root's name.

??? aside "Agents: how the chat and MCP bridges use a registration"
    How the two bridges (the chat and MCP) use your registration is described in
    `dev_docs/ai/AGENT_TOOL_EXTENSIONS.md`.

A tool set that edits something which draws — a program, a scene, numbers in a
property — does not have to be written from scratch. [Studies](studies.md) shows a
box handing one of its own properties to `registerStudyTools`, which gives the
chat ten tools for inspecting, editing, comparing and trying variants of it, each
answering with pictures.

## Tools from an MCP server

AI4 can use tools from [MCP](https://modelcontextprotocol.io) servers, like those
you connect to Claude Code, Codex or Cursor. List the servers in
`~/.afield/mcp.json`, in the same `mcpServers` shape those programs read.

Run **Open MCP Servers** from the command palette (++cmd+shift+p++) and Field opens
the file as a box on the canvas, so you can edit it in Field. When there is no file
yet, Field writes one first, holding two disabled examples, one per kind of server,
with every key at its default. Remove `"disabled": true` from an entry, or add your own:

```diffstatic {data-lang=json}
{
  "mcpServers": {
    "novelty": {
      "command": "/path/to/novelty/.venv/bin/novelty",
      "args": ["mcp"]
    },
    "docs": {
      "url": "https://example.org/mcp",
      "headers": { "Authorization": "Bearer …" }
    }
  }
}
```

A server with `command` runs as a child process of Field and speaks over its
standard input and output; `args`, `env` and `cwd` are passed as given. A server
with `url` is reached over streamable HTTP. Give `command` as an absolute path:
Field started from the Dock does not have your shell's `PATH`.

The chat panel on a box, the document chat and `agent-task` get the servers'
tools. The first turn that needs them starts the servers and lists their
tools; they keep running until Field exits. Each tool is named after its
server, so `rank` on the `novelty` server is `novelty.rank` in Field and
`novelty__rank` to the model, and it keeps the server's own description and
argument schema. A server's instructions go into the model's instructions.

Text a tool returns reaches the model as text. Images reach it as images, the
way a render capture does, and show in the chat. A result the server marks as an
error counts as a failed call. A call that runs past `timeoutSec` fails and leaves
the server running; a server that exits fails the call it was in, with its exit
code and the end of its stderr, and starts again on the next call. A server that
will not start is named in the instructions, so the model can say why its tools
are missing; Field tries it again a little later.

An edit to `mcp.json` applies on the next turn. A server whose entry changed is
restarted; one that was removed is stopped.

### What a server's tools are allowed to do

Field cannot tell what an outside tool does, so it treats each one's effects as
undeclared: never read-only, and on HTTP servers also `network`. Declare
effects for a server you trust, for all its tools or tool by tool, using the
names in the Effects column on [AI4's built-in tools](ai4_tools.md#every-built-in-tool):

```diffstatic {data-lang=json}
"novelty": {
  "command": "/path/to/novelty/.venv/bin/novelty",
  "args": ["mcp"],
  "effects": ["FILESYSTEM_WRITE"],
  "toolEffects": { "look": ["CAPTURE_IMAGE"], "rank": ["FILESYSTEM_READ"] }
}
```

A server's own `readOnlyHint` and `destructiveHint` are ignored: they are claims
by the server about itself.

### Every key

| Key | Default | Meaning |
| --- | --- | --- |
| `command`, `args`, `env`, `cwd` | | A stdio server: the program, its arguments, extra environment, working directory. |
| `url`, `headers` | | A streamable HTTP server and the headers sent with every request. |
| `timeoutSec` | `120` | How long one call may take. |
| `startupTimeoutSec` | `30` | How long starting, the handshake and listing tools may take. |
| `exposure` | `direct` | `deferred` lists the tools by name only; the model loads their schemas when it needs them. Worth it for a server with many tools. |
| `tools` | all | Only these tools, by the server's names. |
| `effects`, `toolEffects` | undeclared | What the tools do; see above. |
| `disabled` | `false` | Keep the entry but do not start the server. |

`AFIELD_MCP_CONFIG` (or `-Dafield.mcp.config`) points Field at another file.

??? aside "Agents: where this lives"
    The client is `afield.ai.mcp` (`McpServers`, `McpTool`, `McpConfig`), on the
    official Kotlin MCP SDK. Its tools join box `aiTool`s on `ToolRegistry`'s dynamic
    path (`DynamicAgentTool`), gated by `ToolExecutionContext.mcp`. The smoke test
    `ai.mcp.client` runs it against `FakeMcpServer` in a child JVM. Field's own MCP
    server, the other direction, is `dev_docs/agents/FIELD_MCP.md`.

## Provider and key settings

AI4's providers, keys and models are registrations on the [LLMs page](llms.md)
(**Welcome → AI → LLMs**): OpenAI, OpenRouter, Anthropic (Claude) or a model server
of your own. Chat, small jobs such as box naming and completion, and the fallback
each take one, and any of AI4's other jobs can take its own; one may even run on
another provider than chat. A change takes effect on the next AI request. Provider
threads are reset when it does; box conversations remain saved, and the next turn
uses the saved conversation as context with the new registration. Saved keys live
under `~/.afield/`; they are not stored in a document.

Anthropic needs no key: it authenticates from an `ant auth login` profile, minting a
short-lived bearer token per request. `ANTHROPIC_API_KEY` or `ANTHROPIC_AUTH_TOKEN`
in the environment is used ahead of the profile.
[LLMs and Keys](llms.md#keys) lists the environment variables each provider reads,
and the ones that override a choice for one run.

Some AI features maintain conversation state with the configured provider. The
documentation/code search path indexes selected Kotlin source roots and GLSL
include libraries locally. Automatic startup indexing never uploads source to
OpenAI, OpenRouter, or Anthropic; the model receives only the excerpts selected
for the current request. The explicitly invoked filestore maintenance CLI is a
separate OpenAI-specific tool and may upload the files it is given.
See [Semantic retrieval](semantic_index.md) for Field's separate local indexes.

## Source edits, captures and launch receipts

AI4 can inspect the live, saved and last executed revisions of a box property, then
patch it against the revision it just read. A conflicting edit is refused instead
of overwriting newer work. `DocumentSourceReadRequest` and `DocumentSourcePatchRequest`
are shared with external agents through Field's MCP bridge.

`DocumentBoxNavigateRequest` selects a box, centers the canvas and opens the requested
property. `DocumentSourceExportRequest` writes a new graph snapshot and selected guides,
with source hashes and warnings about omitted runtime state. Export does not launch code;
review external assets, root preambles and dependencies before publishing a starting point.

Reloading a shader and grabbing the native window work the same way whether you ask in
chat or from an external tool. External captures arrive as images. A failed shader reload
may leave the last good picture visible, so its diagnostics remain separate from the
screenshot.

When AI4 launches a Kotlin box, it gets back a receipt naming the source that
completed setup. A box showing its running stripe may still be compiling, and a box
whose setup succeeded may still stop animating later, so the receipt is what says
setup finished. A Kotlin macro whose later steps depend on a launch stops when setup
fails, and keeps the changes made so far so you can inspect them; undoing them is up
to you.

Macros in other languages wait (up to ten seconds) for each engine's execution verdict, so their
receipts report completion too, and a failed execution is an error.
The external backdoor's awaited `run`, `launch` and `continue` commands get a receipt
from every engine, not only Kotlin. A box that printed an error comes back failed even
when its engine reported success.

See [Flow grain and motion](flow_grain.md) for an editable graphics example with resets,
parameters, motion correspondence and a repeatable profiling scenario.
