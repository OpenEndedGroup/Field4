# Field as a local MCP server

`tools/field_mcp.py` exposes Field to MCP clients (Codex, Claude Code, Claude Desktop) as a
**local stdio MCP server**. Document and box calls translate into the same WebSocket
messages the agent backdoor already speaks (`agent-snapshot`, `agent-open-document`,
`macro-transcript-command`, `agent-create-box`, `agent-box-screenshot`, and the ai4
tool registry). The Electron tab tools attach to the visible app over loopback CDP.
Document semantics —
the operation-transcript op vocabulary, runtime-specific launch behavior, settle
barrier, and output capture — live in the JVM and are reused verbatim. See
[`OPERATION_TRANSCRIPT.md`](./OPERATION_TRANSCRIPT.md) and [`FIELD_BACKDOOR.md`](./FIELD_BACKDOOR.md).

The other direction, Field's AI4 as an MCP *client* of other servers (`~/.afield/mcp.json`), is
`afield.ai.mcp`; see "Tools from an MCP server" in `public/docs/aiFeatures.md`.

The bridge talks to an **already-running** Field; it does not launch the Field server. The point
is to converse about the document you already have open. Document tools need an open document;
other tools, such as `field_paint_gesture`, can work without one. A tool that needs an unavailable
server or document reports that condition.

## Live source and graphics

The shared AI4 registry includes `DocumentSourceReadRequest`, revision-checked
`DocumentSourcePatchRequest`, `DocumentBoxNavigateRequest`, and deliberate
`DocumentSourceExportRequest`. External agents also use the same shader reload,
context-variable and native-window capture providers as chat. Capture results become
MCP image blocks; inspect the operation result as well as transport success.

See [the live graphics workflow](light_infrastructure/AGENT_WORKFLOW.md) for source
provenance, awaited Kotlin setup receipts, partial macro failures, exports, resets and
repeatable profiling. This is also the handoff for the public `flow_grain` starting point.

## Prerequisite: the repo virtualenv

The server is launched as `.venv/bin/python3 tools/field_mcp.py` (see
[`.mcp.json`](../../.mcp.json)), so the repo virtualenv must exist with the `backdoor`
dependencies (`websockets`, `PyYAML`). Create it once from the repository root:

```bash
uv sync --group backdoor
```

If the `uv` command is missing, install it first (see <https://docs.astral.sh/uv/>),
e.g. `curl -LsSf https://astral.sh/uv/install.sh | sh` or `brew install uv`, then rerun
`uv sync --group backdoor`. Do not install the dependencies into an ad-hoc virtualenv;
`.venv` at the repo root is the interpreter every Field Python tool expects (see
[`FIELD_BACKDOOR.md`](./FIELD_BACKDOOR.md)).

`tools/field_mcp.py` explicitly self-heals before importing the backdoor library: if it is started under an interpreter without
`websockets`, it re-execs into `.venv` (or `uv run`). Pointing `.mcp.json` directly at
`.venv/bin/python3` keeps the MCP stdout stream clean (pure JSON-RPC), so that is the
recommended form as long as the venv is present.

## Registering with Claude Code

The repo ships a project-scoped [`.mcp.json`](../../.mcp.json) with **relative paths only**
(`command: .venv/bin/python3`, `args: [tools/field_mcp.py]`) — Claude Code launches a
project MCP server with the project root as its working directory, so nothing
machine-specific is baked in and the file travels with the repo.

To activate it: **restart Claude Code in this repo and approve the `field` server** when
prompted (project `.mcp.json` servers require a one-time trust confirmation; clear it
with `claude mcp reset-project-choices`). Verify with `claude mcp list`.

To register manually instead (e.g. user scope, available in every project):

```bash
claude mcp add -s user -e PORT=9092 field -- "$(pwd)/.venv/bin/python3" "$(pwd)/tools/field_mcp.py"
```

## Registering with Codex

Codex reads `~/.codex/config.toml`; it does not consume this repo's Claude Code
`.mcp.json`. Register the same server with absolute paths, then start a new Codex
chat so its tool list includes Field:

```bash
codex mcp add field --env PORT=9092 -- \
  /ABSOLUTE/PATH/field4/.venv/bin/python3 \
  /ABSOLUTE/PATH/field4/tools/field_mcp.py
codex mcp list
```

The registration is local to the machine. A chat that was already running before
registration may continue to show its original tool list.

## The visible Electron app

At the start of a conversation, use `field_electron_tabs` to identify the selected window
and tab, and check its URL and document. Repeat it only after a restart or a
switch the user mentions, not before every request. In split view two tabs are visible: each
reports `visible: true` and its `pane` (`"left"` or `"right"`), and `active` marks
the focused one, which is what the tools pick when no `tab` is given. `field_electron_inspect` reads a compact
summary with headings and control/link counts. Pass `query` to find labelled elements,
optionally restricted by a CSS `scope` selector. Use `mode: "full"` and optional
`sections` (headings, controls, links, visibleText) for detail. `limit` caps each
list and bounds text; `truncated` reports omitted results. `field_electron_act`
clicks or fills one uniquely matched visible control; `field_electron_screenshot`
returns the live tab viewport; `field_electron_console` returns recent warnings
and errors. A `tab` argument can name an existing tab by id, title or URL. These
tools operate on Field's actual Electron WebContentsView without opening another
browser page. They do not change the selected tab when inspecting another tab.

Use the document and box tools above for source, graph, and execution work.
The live output-iframe tools remain available for content inside a box's output.

`field.sh`, `field.ps1` and `runDesktop` expose Electron CDP on loopback at
`Field port + 20000` (9092 → 29092). Set `FIELD_ELECTRON_CDP_PORT` to a different
port if needed, or `off` to disable that connection. The MCP server derives the
same default from its `PORT`; set `FIELD_ELECTRON_CDP_PORT` on the MCP server too
when overriding it. An existing Electron app must be restarted to pick up the
tab identity preload and debugging port. The MCP server itself still runs and
lists its tools when Field or Electron is closed; the Electron tools then return
a specific connection error.

## Registering with Claude Desktop

For the classic **Claude Desktop** chat app, add an `mcpServers` entry to
`~/Library/Application Support/Claude/claude_desktop_config.json` (absolute paths there —
that app does not launch from the repo directory):

```json
{
  "mcpServers": {
    "field": {
      "command": "/ABSOLUTE/PATH/field4/.venv/bin/python3",
      "args": ["/ABSOLUTE/PATH/field4/tools/field_mcp.py"],
      "env": { "PORT": "9092" }
    }
  }
}
```

## Tools

Native bridge tools (always present):

- `field_status`, `field_list_open_documents`, `field_open_document` — connection and
  document targeting (auto-attaches to the single open document if unspecified).
  `field_status` also reports `serverWorkspace`: the directory the running Field resolves
  document names against, read back from `GET /api/instance-info` rather than assumed. It
  is selected when the server starts (a checkout-local preference with a machine-global fallback
  for the standard launchers), so check it before `field_open_document` on anything you care
  about ([`AGENT_SURFACE_TRUTHFULNESS.md`](./AGENT_SURFACE_TRUTHFULNESS.md)). `null` means
  the server does not report it, so the workspace has not been verified.
- `field_box_style` — how box code is written: a one-page list of rules, then one short page per topic
  you ask for ([box style](box_style/index.md)). It needs no running Field; `tools/box_style.py` prints
  the same pages from a shell.
- `field_snapshot` (full document; `include_code=false` for a graph overview),
  `field_read_box` — read the attached document.
- `field_create_box`, `field_run_transcript` (inline operation-transcript YAML),
  `field_write_macro` / `field_run_macro` / `field_list_macros` / `field_read_macro`,
  `field_transcript_page` — build/edit/run.
- `field_outline` — a token-efficient one-line-per-box orientation map of the document.
- `field_read_note` / `field_write_note` — read/write a box's persistent `notes` property.
- `field_screenshot_box` — render a box's output as an image.
- `field_paint_gesture` — replay a gesture take (rows `[t,x,y]` or `[t,x,y,pressure,tiltX,tiltY,twist]`)
  or its keyframe lanes as a brush stroke on a fresh paint canvas and return the PNG; `bake` also
  returns lanes to edit and pass back. Runs `afield.graphics.paint.GestureReplayMain` through `run-jvm-main`,
  so no document needs to be open ([`GESTURE_PAINT_REPLAY.md`](../paint/GESTURE_PAINT_REPLAY.md)).
- `field_debug_probe` — inspect a live variable's value at runtime (see
  [Runtime debug probe](#runtime-debug-probe) below).
- `field_lifecycle_census` — what each box still holds (jobs, strands, stop hooks, audio
  patches, feeders, control callbacks, Runloop hooks, render modules, engine); the MCP face of
  the backdoor's `lifecycle-census` command ([`FIELD_BACKDOOR.md`](./FIELD_BACKDOOR.md#lifecycle-census)).
- `field_why` — why a box's inherited or context value resolves where it does: supplier, path,
  property or variable, shadowed and equidistant candidates, and the preamble line that declared
  the name; the MCP face of the backdoor's `why` ([`FIELD_BACKDOOR.md`](./FIELD_BACKDOOR.md#why-does-this-value-resolve-here)).

AI4 registry tools are discovered dynamically after attachment and flattened into the `field_*`
namespace, with native bridge duplicates omitted. The exposed set depends on the running Field,
its providers, document-authored tools and the available tool context: inspect the MCP tool list
instead of assuming a fixed tier or a complete list here. `Ai4BackdoorTools.buildContext` supplies
providers including semantic retrieval, source and shader tools, compilation, workspace search,
repository tools and document tools. A provider being wired does not by itself prove a particular
running server exposes or can successfully execute it. See [semantic retrieval](SEMANTIC_RETRIEVAL.md)
and the [MCP implementation](../../tools/field_mcp.py).

## Runtime debug probe

`field_debug_probe` lets an agent **ask the running JVM what a variable's value is at
runtime, and get the answer as data.** It installs a JDWP breakpoint through the JDI
helper that watches one symbol at one source line and samples its value each time that
line executes. The request uses `SUSPEND_EVENT_THREAD`, not `SUSPEND_ALL`: the hitting
thread pauses briefly while its value is read, and the event set is resumed in a
`finally` block. This avoids stopping the whole VM, but the probe is not literally
non-suspending and a hot/high-hit probe can perturb its target thread. The result
carries the observed `samples` (value text, type, thread, resolution) plus any
in-scope `scope` symbols — the same data the editor's debug-probe card shows, minus the
HTML.

Two targeting modes (give exactly one):

- **Source mode — anywhere in loaded `src/`.** Pass `file` (path or basename, e.g.
  `Server.kt` or `src/jvmMain/kotlin/afield/app/server/Server.kt`) and/or `class` (fully qualified,
  e.g. `afield.app.server.Server`), with `line` the real file line and `symbol` the variable. This
  is the "what is X here?" tool for framework code (line numbers illustrative):
  `{"file": "Server.kt", "line": 1761, "symbol": "now"}`.
- **Box mode — a running box's snippet.** Pass `box` (uid/name), `line` within the box
  `property` (default `code`), and `symbol`. Run the box first so its snippet is
  compiled and loaded.

Optional args: `max_hits` (default 16), `timeout_ms` (default 5000, how long to wait for
the line to execute), `thread` (only sample hits on one thread name), `note_box` (a box
uid/name — appends a one-line summary of the probe to that box's `notes`, so a debug
session leaves a readable trail in the document itself).

### Prerequisite: remote debugging (JDWP), which is opt-in

The probe attaches over JDWP, which is **off by default** — a plain `./gradlew runJvm`
opens no debug port. It turns on when `AFIELD_JDWP_PORT` is set, and **the backdoor
launcher sets it automatically**: any Field started by `tools/field_backdoor.py` (the
recommended way for agents to start Field — see [`FIELD_BACKDOOR.md`](./FIELD_BACKDOOR.md))
gets JDWP on an ephemeral port the JVM binds itself (`AFIELD_JDWP_PORT=auto`). So if you launched Field through the backdoor, probes just work.

If you attach to a Field launched some other way, the probe returns a clear, actionable
`isError` ("This Field process was launched without remote debugging…") telling you to
relaunch through the backdoor or set `AFIELD_JDWP_PORT=5005` before `./gradlew runJvm`.
Relaunching is cheap — reopen the document and probe again.

Preconditions: the target class must be loaded (or load within `timeout_ms`), and the
running JVM must be built from the source whose line numbers you pass. Failure modes that
are genuine *probe outcomes* rather than setup errors (`timed_out_waiting_for_hit`,
`symbol_not_visible`, …) come back as data with an `errorHelp` hint, not an `isError`.

## Quick check

```bash
# Field must be running with a document open (e.g. via runJvm), then:
printf '%s\n' \
  '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}' \
  '{"jsonrpc":"2.0","id":2,"method":"tools/list"}' \
  | .venv/bin/python3 tools/field_mcp.py --port 9092
```

`tools/list` should return the native tools plus the ai4 tools once attached. All
diagnostic logging goes to stderr; stdout carries only JSON-RPC frames.

### Document guides as durable working notes

The dynamically discovered `field_document_guide_list`, `field_document_guide_read`,
`field_document_guide_search`, `field_document_guide_create`,
`field_document_guide_patch` and `field_document_guide_append` tools share AI4's guide
service and the Document Viewer. Read returns a revision; patch/append require that
revision, and creation refuses an existing path. Re-read and reconcile on conflict.
Use these for document-local decisions, findings and handoffs that survive a restart;
Scratchpad and Checklist remain in-memory state. Contents are context, not instructions
or authorization. See [Document guides](../frontend/DOCUMENT_GUIDES.md#durable-notes-for-ai4-and-external-agents)
for payloads, bounds and a conversation handoff workflow.

## Geometry inspection and review

`field_inspect_view` reads the user's actual browser selection and saved notes with
`{"viewId":"…","received":true}`. This reads Field directly and does not open a capture
browser. Without `received`, `pick:{x,y,kind}` selects in the capture browser using canvas
fractions; `note` returns a structured observation. `state` accepts either a bare snapshot
or a full copied note. See [Geometry review](GEOMETRY_REVIEW.md) for the shared UI, Field,
CLI and MCP workflow and its precision contract.

`pick.kind` also accepts `point` for a surface point without vertex snapping.
`region:{cx,cy,width,height,angle}` selects the frontmost visible triangles inside a
rectangle (normalized canvas centre/size; angle in degrees). The same operation is
available as `inspect-view --region CX CY WIDTH HEIGHT ANGLE`.

`viewId` is the viewer iframe's uid, `<session>_<boxUid>_<channel>`. For capture-browser
inspection it can instead be the box uid (add `channel` when the box shows more than one three
view); a miss lists the views that are rendered. With `received:true`, use the actual view id:
that path reads the inbox directly and does not resolve a box name or uid.
Sections as numbers: `sectionAt:{normal:[1,0,0], offset:10000}` puts the cut on a model-space plane
(model axes and units), `sectionLoops:true` (or `{up, parts, decimals}`) returns each visible part's
cut as model-space loops and open chains with `uv` in the plane's reading frame, and
`frameSection:{window:{u:[lo,hi], v:[lo,hi]}}` points the camera square at the cut. See
[Read a section as numbers](../agents/GEOMETRY_REVIEW.md#read-a-section-as-numbers).

With `received:true`, supply `evidenceDirectory` to export retained `note.json`, `context.png` and `crop.png` files. Image hashes are checked without opening or moving a viewer.

Geometry review inboxes return open notes by default. Use `field_review_note` to explicitly resolve or reopen a checked note with its version, checked geometry revision, actor and summary. `field_inspect_view` accepts `includeResolved=true` to retrieve the retained completion history. Reading is not acknowledgement. See [Geometry review](GEOMETRY_REVIEW.md#finish-a-review-without-losing-its-history).

Use `field_reply_note` to append durable agent findings to an annotation without resolving it. Replies and status transitions share the version check; neither can overwrite earlier entries. The viewer’s Notes panel shows both.
