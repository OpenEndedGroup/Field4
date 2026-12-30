# Field's server surface: the route and command inventory

Fresh installations bind HTTPS to `127.0.0.1` and enable the application-wide browser-origin
policy. This inventory records route-specific guards; `none` does not bypass those defaults.
LAN reachability requires `AFIELD_BIND_HOST=0.0.0.0`, and the older permissive browser policy
requires `AFIELD_API_REQUIRE_SAME_SITE=0`. Requests through Tailscale Serve arrive on a listener of
their own: `installTailnetGuard` (`FieldTailnet.kt`) admits the owner's login only, ahead of every
route and upgrade below, and the `loopback` guards count those requests as remote.


The maintainer's companion to `public/docs/server_surface.md`. That page explains the trust
boundary and the defences; this one is the **ledger** — every door in the wall, counted, with
the file it is declared in and the guard that runs on it.

Every table below is asserted against the source by
`ServerSurfaceLedgerTest`, **in both directions**: a route or command that exists in the
code but not in a table fails the build, and a row in a table with no corresponding
declaration fails the build too, for the declaration shapes the scanner recognizes. It does not
prove that every route or prose explanation is covered; see the limits below.

If a table below is out of date, **do not** hand-edit it to make the build green without
reading what changed. The failure message prints the exact rows to add or remove and names
the category, which is enough to decide whether the new door wanted a guard.

## What this page is not

It is not the whole story of Field's exposure, and two other guards own the parts it leaves
out:

- **state-changing HTTP routes** — 65 of them, 52 with a named verb and 13 that name no verb
  at all — belong to `FieldApiCorsExposureTest.everyMutatingRouteAndItsGuardIsPinned`, which
  has pinned them since 2026-08-12 and counts the routes without their own guard (**56 of 65**). The
  Local AI model-discovery probe has a same-site check and permits trusted remote Field clients. This
  page does not duplicate that table, but it does count the thirteen verbless routes below,
  because a door that answers every method has to appear in an inventory of doors;
- **the CORS block and the three WebSocket channels** belong to the same file's other tests.

What was uncovered before this page existed, and is what it adds:

| surface | count | previously guarded by |
| --- | --- | --- |
| HTTP **read** routes | 51 | nothing — the mutating census skips `get` outright |
| **all-method** routes (`route(…) { handle { … } }`) | 13 | nothing — they name no verb, so no verb regex saw them |
| `staticFiles` directory mounts | 7 | nothing — invisible to every route regex in the tree |
| `/ws` **command** names (`handlers`) | 170 | nothing |
| `/ws` **raw channels** (`rawHandlers`) | 10 | nothing — a second dispatch table nothing had counted |

The second and fifth rows arrived on 2026-08-22, and the first row moved from 34 to 36 the
same day. All three changes have the same cause, described under
[what the guard does and does not prove](#what-the-guard-does-and-does-not-prove): both
censuses were looking for a *verb call with a quoted path*, and Field declares routes three
other ways.

## The thing to understand before reading the tables

The brief that produced this page assumed Field's attack surface was its HTTP routes, and
that `src/jvmMain/kotlin/afield/server/*.kt` was nine thousand lines of them. It is not.

`fileproxy.kt`, `h2explorer.kt`, `browsing.kt`, `rendererBrowsing.kt`, `assimpBrowsing.kt`,
`importing.kt`, `inspecting.kt`, `templating.kt`, `spreadsheet.kt`, `logstream.kt` and
`executing.kt` declare, between them, **zero HTTP routes**. They are reached over the `/ws`
WebSocket, through a single dispatch table — `handlers`, a
`MutableMap<String, MutableSet<Handler>>` declared at `Messages.kt:18#val handlers` and keyed
by a message name. The `/ws` handler decodes a frame and fans it out to whatever is
registered under that name.

So the reach a reader would most want guarded — the file proxy, the H2 database explorer,
box execution, the agent backdoor — is not behind an HTTP route at all. It is behind the
door that got its **first** guard on 2026-08-19, in `3aa64af4d`. The browser-origin guard is now
enabled by default; it is not authentication for clients without browser-origin headers.

## HTTP read routes

The table has 75 routes, 50 of them with no route-specific guard. `guard` is computed from the handler
body by the docs-route vocabulary the mutating census also uses
(`docsAnnotations.kt:739#fun ApplicationCall.refuseUnlessSameSiteDocsClient`,
`docsAnnotations.kt:723#fun ApplicationCall.refuseUnlessLocalDocsClient`); there is no `install(Authentication)`
anywhere in the tree, so `none` means no route-specific guard; the application-wide
browser-origin policy still applies where configured.

Reads matter on their own terms, and it is worth saying why rather than assuming it. A read
route does not change your document, so it escapes the mutating census. The application-wide
`AFIELD_API_REQUIRE_SAME_SITE` policy also covers protected browser reads. For example,
`GET /api/instance-info` returns the absolute path of your checkout *and* the absolute path of
the workspace your documents live in, `GET /api/welcome-changelog`
returns your recent commit messages, and `GET /api/source` and `GET /api/workspace-search`
reach source text. All three were read by a foreign origin in the 2026-08-11 measurement
recorded in `dev_docs/DOCS_IMPROVEMENT_AGENT.md`. Exfiltration is not a lesser outcome than
mutation; it is a different one.

| route | declared in | guard |
| --- | --- | --- |
| `GET /api/agent-worktrees` | `Server.kt` | none |
| `GET /api/ai-local-feedback` | `Server.kt` | none |
| `GET /api/ai-tool-use-improvement` | `Server.kt` | none |
| `GET /api/ai-tool-use-improvement/view` | `Server.kt` | none |
| `GET /api/box-instrumentation` | `Server.kt` | none |
| `GET /api/chatlog/blob` | `ChatlogRoutes.kt` | loopback + same-site |
| `GET /api/chatlog/lens` | `ChatlogRoutes.kt` | loopback + same-site |
| `GET /api/code-use/failures` | `Server.kt` | none |
| `GET /api/code-use/launches` | `Server.kt` | none |
| `GET /api/code-use/snippets` | `Server.kt` | none |
| `GET /api/code-use/summary` | `Server.kt` | none |
| `GET /api/code-use/symbols` | `Server.kt` | none |
| `GET /api/code-use/unresolved` | `Server.kt` | none |
| `GET /api/docs-annotations` | `docsAnnotations.kt` | loopback + same-site |
| `GET /api/docs-improvement/pass` | `docsPass.kt` | loopback + same-site |
| `GET /api/docs-improvement/pass/diff` | `docsPass.kt` | loopback + same-site |
| `GET /api/docs-improvement/pass/handoff` | `docsPass.kt` | loopback + same-site |
| `GET /api/docs-search` | `Server.kt` | none |
| `GET /api/docs-source-file` | `docsSourceFile.kt` | loopback + same-site |
| `GET /api/document-guide-asset` | `documentGuides.kt` | none |
| `GET /api/text-frame-asset` | `textFrameAssets.kt` | none |
| `GET /api/export-tagged-documents` | `Server.kt` | none |
| `GET /api/instance-info` | `Server.kt` | none |
| `GET /api/kits` | `KitRoutes.kt` | none |
| `GET /api/kits/guide` | `KitRoutes.kt` | none |
| `GET /api/kits/instances` | `KitRoutes.kt` | none |
| `GET /api/kits/restart-status` | `KitRoutes.kt` | none |
| `GET /api/llms` | `llmsPage.kt` | loopback + same-site |
| `GET /api/maven-classpath` | `Server.kt` | none |
| `GET /api/maven-search` | `Server.kt` | none |
| `GET /api/patchy-document/{binding}` | `PatchyWebStorage.kt` | same-site |
| `GET /api/perf/spans` | `Server.kt` | none |
| `GET /api/python-settings` | `Server.kt` | none |
| `GET /api/semantic-search/model` | `Server.kt` | none |
| `GET /api/semantic-search/settings` | `Server.kt` | none |
| `GET /api/semantic-search/status` | `Server.kt` | none |
| `GET /api/source` | `Server.kt` | none |
| `GET /api/refactor-pass` | `refactorPass.kt` | loopback + same-site |
| `GET /api/remote-field/lan` | `FieldLanDiscovery.kt` | loopback + same-site |
| `GET /api/routines` | `routinesPage.kt` | loopback + same-site |
| `GET /api/routines/adopt` | `routinesPage.kt` | loopback + same-site |
| `GET /api/routines/detail` | `routinesPage.kt` | loopback + same-site |
| `GET /api/routines/report` | `routinesPage.kt` | loopback + same-site |
| `GET /api/terminal` | `terminal.kt` | loopback + same-site |
| `GET /api/webrtc-config` | `WebRTCRoutes.kt` | none |
| `GET /api/vulkan-status` | `Server.kt` | loopback + same-site |
| `GET /api/native-libraries-status` | `Server.kt` | loopback + same-site |
| `GET /api/native-geometry-status` | `Server.kt` | loopback + same-site |
| `GET /api/welcome-changelog` | `Server.kt` | none |
| `GET /api/voice-status` | `voicePage.kt` | loopback + same-site |
| `GET /api/welcome-docs` | `Server.kt` | none |
| `GET /api/welcome-docs/stream` | `Server.kt` | none |
| `GET /api/workspace-search` | `Server.kt` | none |
| `GET /app-url` | `Server.kt` | none |
| `GET /byte-viewer/{id}/{part}` | `byteViewer.kt` | none |
| `GET /controllers` | `controllers.kt` | none |
| `GET /controllers/controls` | `controllers.kt` | none |
| `GET /controllers/outputs` | `controllers.kt` | none |
| `GET /drawingon/buffers` | `drawingon.kt` | none |
| `GET /docs-pass-site/{...}` | `docsPass.kt` | loopback + same-site |
| `GET /extension-web/{...}` | `extensionWeb.kt` | none |
| `GET /field-audio/{...}` | `fieldAudioProxy.kt` | none |
| `GET /field-docs/{...}` | `docsAnnotations.kt` | loopback |
| `GET /fields` | `FieldTailnet.kt` | loopback or tailnet + same-site |
| `GET /fields/` | `FieldTailnet.kt` | loopback or tailnet + same-site |
| `GET /fields/instances.json` | `FieldTailnet.kt` | loopback or tailnet + same-site |
| `GET /health` | `Server.kt` | none |
| `GET /history-screenshot` | `Server.kt` | none |
| `GET /index.html` | `Server.kt` | none |
| `GET /local/{...}` | `Server.kt` | none |
| `GET /min/{...}` | `Server.kt` | none |
| `GET /signal-viewer/{id}` | `signalViewer.kt` | none |
| `GET /project/{...}` | `Server.kt` | none |
| `GET /three-buffers` | `Server.kt` | none |
| `GET /treemap` | `Server.kt` | none |
| `GET /treemap-buffers` | `Server.kt` | none |
| `GET /three-review` | `Server.kt` | loopback + same-site |
| `GET /three-review-image` | `Server.kt` | loopback + same-site |

### The seven that serve files off disk, which deserve reading twice

`/project/{...}`, `/min/{...}`, `/extension-web/{...}`, `/local/{...}`, `/field-docs/{...}`,
`/api/document-guide-asset` and `/api/text-frame-asset` turn a URL into a path on your machine. Five enforce path
boundaries, one requires an image reference authored in an open text frame, and one does not:

- `Server.kt#project file not found or outside project directory` canonicalises the
  resolved file and requires `Path.startsWith` against the canonical workspace. The comment
  there is explicit about why a string prefix check would be wrong — it would accept
  `/tmp/workspace-evil` for workspace `/tmp/workspace`;
- `Server.kt#Monaco asset not found` does the same for `/min/`, against the Monaco
  directory;
- `extensionWeb.kt#fun resolve` does the same for `/extension-web/`, against each registered
  web folder in turn (`src/personal/web`, extension roots' `web/`, `AFIELD_WEB_DIRS`), after
  `URI.getPath` has decoded the request, so `%2e%2e` is checked as `..`;
- `docsAnnotations.kt#Two independent checks now` checks both encodings: after a
  percent-encoding bug let `%2e%2e` through a textual `..` check, it now checks the
  *decoded* path textually **and** re-checks the assembled URI after `URI.normalize`;
- `/api/document-guide-asset` resolves only inside an already-open document, using canonical
  path containment, an image-extension allowlist, and a 20 MiB limit. Responses include a
  sandbox Content Security Policy and `nosniff`; these are content restrictions, not an
  origin guard;
- `/api/text-frame-asset` requires an existing, non-deleted text frame in an already-open document
  and an exact image reference in its current Markdown. It then uses that session's FileManager,
  including explicitly registered directories, home and absolute paths. Only image extensions
  up to 20 MiB are served, with sandbox CSP and `nosniff`. It cannot resolve an arbitrary spec
  absent from the frame. This is an author-selected file capability, not document containment.
- **`/local/{...}` has no containment check at all.** It takes the longest matching prefix
  from `dynamicRoutes`, joins the remainder onto the mapped directory with `File(parent,
  child)`, and calls `respondFile` if the result exists. No canonicalisation, and
  `java.net.URI.getPath` does not normalise `..` away.

`/local/{...}` is nevertheless **not reachable today**, and the reason is worth writing down
precisely rather than either alarming or reassuring: `DynamicDirectoryRoutes.addRoute` —
`dynamicRouting.kt:10#fun addRoute` — has **zero callers in the repository**. The map is
always empty, every longest-prefix match fails, and the route answers 404 unconditionally.
It is dead code with a latent traversal in it.

Confirmed against a real Field on port 9603, 2026-08-20, rather than read off the source:

| probe | result |
| --- | --- |
| `GET /local/anything` | 404, body `No dynamic route for /local/anything` |
| `GET /local/../../../../etc/passwd` | 404, same body |
| `GET /project/../../../../etc/passwd` | 404 — the containment check refused it |
| `GET /min/vs/loader.js` | 200 — that route is live and serves real files |
| `GET /min/../../../../etc/passwd` | 404 — the containment check refused it |

The `/local` **body** is the load-bearing detail. `No dynamic route for …` is the message from
the branch that runs when no prefix matched *at all*, which is direct evidence that the map is
empty — rather than evidence that some containment check saved us, which is what a bare 404
would have left ambiguous.

That is a finding, not a vulnerability. But it is the kind of dead code that stops being dead
the moment somebody wires up the feature it was written for, and at that point the traversal
arrives with it. **If you add a caller to `addRoute`, add the canonical containment check
that `/project` and `/min` already have in the same file.**

## All-method routes

Thirteen routes are declared as `route("/x") { handle { … } }`. `handle` installs a handler
with **no** `HttpMethodRouteSelector`, so the route answers `GET`, `POST`, `PUT`, `DELETE` and
everything else. That is not read off Ktor's documentation:
`FieldApiCorsExposureTest.aVerblessRouteReallyAnswersEveryMethodWhichIsWhyItIsInTheTable`
stands a `handle { }` and a `get { }` up in a real `testApplication` and asks both the same
four questions. Against Ktor 3.5.2 (`build.gradle.kts:61`) the verbless route answered all
four with the method name in the body; the named one answered `GET` and returned `405` to the
other three.

Until 2026-08-22 **none of these thirteen was in any census or on any page**, and that is
worse than the read-route gap it sat next to. A read route leaks; these accept writes. The
discovery on both sides was looking for `^\s*(get|post|put|delete|patch)\("…` — a verb call
with a quoted path — and a verbless route matches none of it. Demonstrated rather than argued:
an unguarded `route("/nightly-probe-verbless") { handle { … } }` planted in `Server.kt` left
the mutating census **BUILD SUCCESSFUL** on `d7d8dccc2`.

| route | declared in | guard |
| --- | --- | --- |
| `ANY /browse` | `Server.kt` | none |
| `ANY /code-use` | `Server.kt` | none |
| `ANY /dir` | `Server.kt` | none |
| `ANY /h2-explorer` | `Server.kt` | none |
| `ANY /history` | `Server.kt` | none |
| `ANY /inspect` | `Server.kt` | none |
| `ANY /keyframe` | `Server.kt` | none |
| `ANY /lazy-value-fragment` | `Server.kt` | none |
| `ANY /logs` | `Server.kt` | none |
| `ANY /threejs` | `Server.kt` | none |
| `ANY /tree` | `Server.kt` | none |
| `ANY /vision` | `Server.kt` | none |
| `ANY /welcome` | `Server.kt` | none |

Twelve of the thirteen read one HTML file out of `src/commonMain/resources/` and respond with
it through `filter()`. Serving a page to a `POST` is untidy rather than dangerous, and the
honest reading of those twelve is that they are `get { }` written the short way.

`ANY /lazy-value-fragment` is the exception and the one worth a decision. It takes four query
parameters — `root`, `kind`, `offset`, `depth` — straight into
`ValueVisualizer.renderLazyFragment`, on any method, from any origin, with no guard. It is how
a box's output panel expands a large value lazily, so it is a real feature with a real client;
it is also the only member of this table that does anything with its input.

**Open question for the human, not for a nightly agent:** should these thirteen be `get { }`?
Writing them as `get { }` would cost nothing — no client sends anything but `GET` — and would
take thirteen rows off the state-changing census, which would then read 43 rather than 56. The
reason this branch did not do it: it is a change to `Server.kt`'s behaviour rather than to a
test's accuracy, the `/vision` block's sibling `POST /vision/stream` shows the prefix is used
for more than pages, and nothing in the repository records whether any of these was ever
*meant* to answer a `POST`. Recorded here rather than decided.

## Static directory mounts

Seven `staticFiles` mounts, all in `Server.kt`, and **none of them is visible to any route
regex in the tree** — a `staticFiles` call is not a verb declaration, so every census
written before this page missed these mounts.

| mount | directory | declared in |
| --- | --- | --- |
| `/` | `File("./build/js/packages/afield/kotlin")` | `Server.kt` |
| `/` | `File("./src/commonMain/resources/")` | `Server.kt` |
| `/` | `File("./src/jsMain/resources/")` | `Server.kt` |
| `/` | `File("./src/jsMain/resources/monaco")` | `Server.kt` |
| `/` | `File(home)` | `Server.kt` |
| `/sample-assets` | `File("./public/docs/assets/fabricate_demo")` | `Server.kt` |
| `/patchy` | `patchyWebRoot` | `Server.kt` |

Four serve build output and bundled front-end resources. The fifth,
`Server.kt#staticFiles(remotePath = "", dir = File(home))`, serves **the workspace
directory** at `/`, which is the same tree `/project/{...}` serves with a containment check.
Ktor's own `staticFiles` does the containment check here, which is why this is a note rather
than a second `/local`.

The sixth arrived on 2026-09-13 and serves
the shared sample assets — the CC0 Khronos ToyCar GLB and the Venice sunset environment —
because a **head** box (a browser or a headset running Kotlin compiled to JavaScript) can
only fetch an asset over http, and the thing that reads as the answer to that,
`mapDirectory`, is dead: it sends a `files.map` message no route in this tree consumes, and
the `/local/{...}` route it was presumably written for is backed by the callerless
`addRoute` below. One directory, of files already published on the documentation site, and
Ktor's containment check applies to it as it does to the five above.

## The `/ws` command surface

The command names in the `handlers` table form the real command API, roughly twice
the size of the HTTP write surface, and until this page nothing enumerated it. It is not the
only `/ws` dispatch table: more channels live in `rawHandlers` and are counted in
[their own section](#the-other-ws-dispatch-table-rawhandlers) below.

The `order` column says what a command waits for before it runs: `Free` commands start at once, the
others take effect in the order their page sent them. It is `MESSAGE_ORDER` in `MessageOrder.kt`, and
[`WS_MESSAGE_ORDER.md`](agents/WS_MESSAGE_ORDER.md) says what each value means and how to choose one.
A command with no order fails `ServerSurfaceLedgerTest`, as one with no row does.

The `declared in` column is derived mechanically from where the `handlers[…]` assignment
sits, and that is deliberate. An earlier draft of this page tried to compute a *reach* column
per command — filesystem, process, database — from markers in each handler body. It was
abandoned because it was confidently wrong: the last handler in a file has no next handler
to bound it, so its "body" ran to end-of-file and absorbed every marker in the file, and
`launch-all` in `executing.kt` — which runs box code — came out tagged `document-state`. A
derived column that is wrong is worse than a coarse column that is right, so the column is
the file, and the reach is described per file below in prose that a human checked.

| declaring file | commands |
| --- | --- |
| `Server.kt` | 65 |
| `agent_backdoor.kt` | 28 |
| `history.kt` | 14 |
| `executing.kt` | 10 |
| `Ai4Installer.kt` | 13 |
| `importing.kt` | 4 |
| `NotationServer.kt` | 3 |
| `templating.kt` | 3 |
| `ElectronRTTView.kt` | 2 |
| `ai4Memory.kt` | 1 |
| `WebRTC.kt` | 4 |
| `UserKeybindingsManager.kt` | 2 |
| `McpConfigCommand.kt` | 1 |
| `VoiceTranscriber.kt` | 2 |
| `chat.kt` | 2 |
| `OutputRequests.kt` | 1 |
| `ButtonControlHandler.kt` | 1 |
| `CoroutineProfiling.kt` | 1 |
| `DocsSearchInstaller.kt` | 1 |
| `dependencies.kt` | 1 |
| `documentGuides.kt` | 1 |
| `fileproxy.kt` | 1 |
| `visualizers.kt` | 1 |
| `StrokeSketch.kt` | 1 |
| `FileChooser.kt` | 1 |
| `BoxCost.kt` | 1 |
| `LineHeat.kt` | 1 |
| `ShaderLineHeat.kt` | 1 |
| `MojoLanguage.kt` | 4 |

What each of those reaches, checked against the code rather than inferred from the name:

| file | what its commands reach |
| --- | --- |
| `Server.kt` | document and box state, the completion engine, clipboard, layers, FLine editing, `set-string`, which writes box source to disk, the live output iframe ready/reply relay, cookie changes in a watched web profile (`web-profile-event`, which only reaches box callbacks registered by `onCookieChange` for the same document and profile), and review decisions for the attached document’s text-frame edits. The relay accepts client readiness and replies within the existing `/ws` trust boundary; a native client can claim readiness, and a matching pending reply is accepted only from the selected socket |
| `agent_backdoor.kt` | the agent path: read/write boxes, run transcripts, screenshot, macros. The published automation surface |
| `history.kt` | the document history store — versions, screenshots, restore |
| `executing.kt` | **box execution.** `launch-all`, `launch-batch`, `launch-fragment`, `stop-box`, `stop-all`, `interrupt-box`. This is arbitrary Kotlin in Field's own JVM |
| `Ai4Installer.kt` | AI chat sessions and tool use; reads, initializes and queues anchored conversation-garden replies or dispatches them through the existing agent harness (`ai-garden`, attached document and box); reads or clears the attached document’s per-box saved chat, reports the last turn’s context metadata (`ai-chat-context`, no text), rewinds or switches a chat’s branches, and — when asked — undoes a rewound turn’s recorded edits and created boxes (`ai-chat-rewind-world`), reads the attached document’s saved state trees and bounded state details (`ai-state-tree`, including read/inspect callbacks registered by box code; no restore or fork), runs a document’s agent-extension chat commands (`ai-chat-command`, box code), suggests a completion of the chat draft (`ai-chat-suggest`) or a bounded Markdown text-frame continuation (`ai-text-frame-suggest`, text-frame boxes only) from the fast model, and reads the saved document chat (`chat_history`, `<document>/ai4_document_chat.md`, which `chat_input` appends to), behind the existing `/ws` boundary |
| `importing.kt` | notebook and EDN import — parses foreign documents into boxes |
| `NotationServer.kt` | the attached document's drawing (the root box's `drawing` property): merges a client's scene into it, records the drawing-layer selection (memory only), anchors marks to boxes. No reach beyond what `set-string` on `root.drawing` already had; it runs box code only as the `onNotation` reactions that box code itself registered |
| `StrokeSketch.kt` | `stroke-layer-ack`: a window says it has drawn the last stroke-layer frame, which only lets the next frame be sent to it. Reads nothing, writes nothing, runs no code |
| `templating.kt` | template read and write, under the templates directory |
| `chat.kt` | proxies to the configured chat server |
| `ElectronRTTView.kt` | an RTT view that box code has already created: `subscribe` points that view's frame-ready pushes at the caller's socket and starts receiving the view's IOSurface ring from its per-view Mach service (local processes only), and `release` frees a ring slot. Both name a view by an unguessable id (pid + nanoTime) and do nothing for an unknown one. The worst a frame can do is redirect or stall one view's frames |
| `ai4Memory.kt` | AI4 memory dreaming (`ai4-memory-dream`): consolidates the user's AI4 memory notes against the saved chats using the configured model, and replies with a summary; behind the existing `/ws` boundary |
| `WebRTC.kt` | WebRTC sources and sinks (`dev_docs/WEBRTC_SOURCES_SINKS.md`), all on objects box code has already created: `webrtc-sink-status` records a sink's status line, `webrtc-publishers-subscribe` points a publisher list's pushes at the caller's socket and `webrtc-publishers-pick` calls that list's pick callbacks, which run box code the box itself registered. `webrtc-aaaframe-signed-in` takes an aaaframe session cookie from Field's sign-in window and writes it to the user's `~/.afield/webrtc/aaaframe-sign-ins.json` (0600); it accepts only a network box code has already registered, so a hostile frame can at worst replace that one server's login with a bad one (the next 4401 prompts a fresh sign-in). No guard beyond the `/ws` boundary, decided 2026-10-21 |
| `UserKeybindingsManager.kt` | reload the user keybindings file; report the command inventory |
| `McpConfigCommand.kt` | `open-user-mcp-config`: writes a starter `~/.afield/mcp.json` (disabled examples) when there is none and replies with its path, which the page opens as a file proxy. Takes no arguments; starts no server |
| `VoiceTranscriber.kt` | AI4 push-to-talk: starts (once) and feeds a local Python Whisper worker, `python/fieldvoice/whisper_worker.py`, under the interpreter Field's Python boxes resolved or `FIELD_VOICE_PYTHON`. Each clip is written to a temp file, transcribed and deleted; the reply is text. No document or box state. No guard beyond the `/ws` boundary, decided 2026-10-04: the client supplies only audio bytes and prompt text, never a path, executable or code, so the worst a hostile frame can do is spend GPU time or start the worker |
| `OutputRequests.kt` | a live box-registered JSON callback addressed by a run-specific random binding ID. Bounded messages and a 64-request queue; execution is serialized with the owner box/document context. Re-run, stop or deletion revokes the binding; read-only documents refuse requests. The callback may run arbitrary trusted box code. The binding ID is a capability, not separate user authentication; transport uses the existing `/ws` boundary |
| `ButtonControlHandler.kt` | one control-widget callback |
| `BoxCost.kt` | `box-cost`: turns per-function timing on or off for one box of the attached session, clears it, or reads the in-memory snapshot (names and timings, no source). Reads and writes nothing on disk, runs no code beyond the box's own runs |
| `LineHeat.kt` | `line-heat-watch`: points one box property's line-hit counts at the caller's session, or stops. In memory only; reads and writes nothing on disk, runs no code. For a shader property it also rebuilds the shaders made from it, with or without counters |
| `ShaderLineHeat.kt` | `shader-line-pixels`: tints a counted fragment shader's output by whether each pixel reached one line. Rebuilds that shader; nothing on disk |
| `CoroutineProfiling.kt` | starts, latches, and reads bounded in-memory coroutine captures for the attached document; at most one recording process-wide, with a 30-second maximum |
| `DocsSearchInstaller.kt` | documentation search |
| `dependencies.kt` | the attached document's box-to-box dependency record (`PropertyDependencies`), for the dependency layer: `get` reads it, `clear` forgets it in memory, and the autosave then writes the empty record to `<document>/dependencies.edn` unless the document is read-only. The client sends no path, code or box id. No guard beyond the `/ws` boundary, decided 2026-10-09: the worst a hostile frame can do is erase that record, which box runs rebuild |
| `documentGuides.kt` | document-relative guide listing and reading, revision-checked saves, and shared file-proxy creation; writes reject read-only documents |
| `fileproxy.kt` | **creates a file-proxy box**, which writes a new file into the workspace |
| `visualizers.kt` | one control-widget callback: `array-update` carries a multislider, matrix, range-slider or menu value as a list of doubles to the callback box code registered for that control id, and records it in the control cache. Unguarded beyond the `/ws` boundary, like `slider-update` and `button-update` beside it; guarding the control-message family is one change for all of them |
| `FileChooser.kt` | `file-complete`, the `fileChooser(...)` control's completion: lists one directory's entries (names, sizes, modification times; never contents) for the path a person is typing, for a control id box code registered with a chooser, and nothing for any other id. The typed path may be absolute, `~/…` or `%name/…`, so it can list any directory the Field process can read. Reads `%name` roots from `FieldFileManager.mappedRoots()`, which records no access history. No guard beyond the `/ws` boundary, decided 2026-11-08: a frame that reaches `/ws` already reaches `launch-all`, which can list or read any of the same files, so a directory listing adds no reach. The choice itself arrives as an ordinary `string-update` |

`executing.kt` is the row that decides how seriously to read the rest. A command that reaches
`launch-all` runs the code in the document, in Field's JVM, with Field's privileges. There is
no sandbox between a `/ws` frame and that.

`agent-task` and `agent-eval` (2026-09-29) are in the same class and add one thing: in `live`
mode they call the configured AI provider, so a frame can also spend the machine's model tokens.
`memory-eval` (2026-11-07) runs a set of `agent-task`s and AI4 memory dream passes in fresh
headless documents, and writes its memory folders and report under a directory the client names.
The HTTP twins `POST /api/agent-task` and `POST /api/agent-eval` have their own guard
(`agentRouteAccess.kt`: loopback peer, `Host` of localhost/127.0.0.1/[::1], same-origin), which the
docs-annotation opt-ins do not loosen. The census pins both as
`loopback + localhost-host + same-site`; neither has a switch or a token, because the callers are
curl, the backdoor and `field_mcp` on this machine, whose user is already the boundary, and the
in-route same-site check stops a web page.

`agent-canvas-flight` and `agent-film-page` (2026-10-19) are the filming commands, and get no guard
beyond the `/ws` boundary, decided 2026-10-19. Each writes an MP4 to a path the client names, as
`agent-window-video` already does. `agent-canvas-flight` otherwise only flies the attached document's
canvas through its own bookmarks. `agent-film-page` loads a URL the client names (`file://` included)
into a capture context of its own in the server's Chromium and runs the client's setup and frame
scripts in that page, so a frame can film any page or local file the machine can open. That adds no
reach to a client that `agent-eval` and `launch-all` already let run arbitrary code in Field's JVM.

| command | declared in | order |
| --- | --- | --- |
| `agent-ai-tool-call` | `agent_backdoor.kt` | After |
| `agent-ai-tools-list` | `agent_backdoor.kt` | After |
| `agent-box-screenshot` | `agent_backdoor.kt` | After |
| `agent-box-video` | `agent_backdoor.kt` | After |
| `agent-canvas-flight` | `agent_backdoor.kt` | After |
| `agent-create-box` | `agent_backdoor.kt` | After |
| `agent-dispose-graphics-context` | `agent_backdoor.kt` | After |
| `agent-ensure-graphics-context` | `agent_backdoor.kt` | After |
| `agent-eval` | `agent_backdoor.kt` | After |
| `agent-film-page` | `agent_backdoor.kt` | After |
| `agent-get-property` | `agent_backdoor.kt` | After |
| `agent-lifecycle-census` | `agent_backdoor.kt` | After |
| `agent-native-window-record` | `agent_backdoor.kt` | After |
| `agent-native-window-screenshot` | `agent_backdoor.kt` | After |
| `agent-open-document` | `agent_backdoor.kt` | Free |
| `agent-open-editor` | `agent_backdoor.kt` | Free |
| `agent-open-playwright` | `agent_backdoor.kt` | Free |
| `agent-playwright-input` | `agent_backdoor.kt` | Latest |
| `agent-run-jvm-main` | `agent_backdoor.kt` | Free |
| `agent-save-document` | `agent_backdoor.kt` | After |
| `agent-set-property` | `agent_backdoor.kt` | Box |
| `agent-snapshot` | `agent_backdoor.kt` | After |
| `agent-task` | `agent_backdoor.kt` | After |
| `agent-wait-frames` | `agent_backdoor.kt` | After |
| `agent-why` | `agent_backdoor.kt` | After |
| `agent-window-screenshot` | `agent_backdoor.kt` | After |
| `agent-window-video` | `agent_backdoor.kt` | After |
| `ai-assist` | `Ai4Installer.kt` | After |
| `ai4-memory-dream` | `ai4Memory.kt` | Free |
| `ai-chat-command` | `Ai4Installer.kt` | After |
| `ai-chat-context` | `Ai4Installer.kt` | Free |
| `ai-chat-history` | `Ai4Installer.kt` | After |
| `ai-garden` | `Ai4Installer.kt` | After |
| `ai-chat-rewind-world` | `Ai4Installer.kt` | Document |
| `ai-chat-screenshot` | `Ai4Installer.kt` | After |
| `ai-chat-suggest` | `Ai4Installer.kt` | After |
| `ai-state-tree` | `Ai4Installer.kt` | After |
| `ai-text-frame-suggest` | `Ai4Installer.kt` | After |
| `ai-transcribe` | `VoiceTranscriber.kt` | Free |
| `ai-transcribe-warm` | `VoiceTranscriber.kt` | Free |
| `arrange-boxes-result` | `Server.kt` | Free |
| `arrange-by-presentation` | `Server.kt` | After |
| `array-update` | `visualizers.kt` | Control |
| `blame-history-line` | `history.kt` | After |
| `box-cost` | `BoxCost.kt` | Free |
| `button-update` | `ButtonControlHandler.kt` | Press |
| `chat_history` | `Ai4Installer.kt` | Free |
| `chat_input` | `Ai4Installer.kt` | After |
| `checkbox-update` | `Server.kt` | Control |
| `cherry-pick-history-version` | `history.kt` | Document |
| `color-update` | `Server.kt` | Control |
| `complete` | `Server.kt` | Free |
| `complete-kotlin-ai` | `Server.kt` | Free |
| `completion-interaction` | `Server.kt` | Free |
| `continue-all` | `executing.kt` | Run |
| `controller-selection` | `Server.kt` | Latest |
| `copy-boxes` | `Server.kt` | After |
| `coroutine-profile` | `CoroutineProfiling.kt` | Free |
| `create-file-proxy-box` | `fileproxy.kt` | After |
| `custom-marking-fire` | `Server.kt` | Free |
| `custom-marking-request` | `Server.kt` | After |
| `debug-probe` | `Server.kt` | Free |
| `debug-source-probe` | `Server.kt` | Free |
| `dependency-graph` | `dependencies.kt` | After |
| `diff-history-version` | `history.kt` | After |
| `docs_search_input` | `DocsSearchInstaller.kt` | Free |
| `document-guide` | `documentGuides.kt` | After |
| `electron-rtt-release` | `ElectronRTTView.kt` | Free |
| `electron-rtt-subscribe` | `ElectronRTTView.kt` | Free |
| `lines-drag` | `Server.kt` | Control |
| `lines-view` | `Server.kt` | Latest |
| `presentation-shown` | `Server.kt` | Latest |
| `webrtc-aaaframe-signed-in` | `WebRTC.kt` | Free |
| `webrtc-publishers-pick` | `WebRTC.kt` | Latest |
| `webrtc-publishers-subscribe` | `WebRTC.kt` | Free |
| `webrtc-sink-status` | `WebRTC.kt` | Latest |
| `execute-all` | `executing.kt` | Run |
| `execute-fragment` | `executing.kt` | Run |
| `execute-symbol` | `executing.kt` | Run |
| `export-document` | `Server.kt` | After |
| `export-web-document` | `Server.kt` | After |
| `export-ipynb` | `importing.kt` | After |
| `file-complete` | `FileChooser.kt` | Free |
| `file-upload-update` | `Server.kt` | Control |
| `fline-click` | `Server.kt` | Free |
| `fline-hover` | `Server.kt` | Control |
| `fline-edit-add-line` | `Server.kt` | Drawing |
| `fline-edit-append-line` | `Server.kt` | Drawing |
| `fline-edit-begin-line` | `Server.kt` | Drawing |
| `fline-edit-clear` | `Server.kt` | Drawing |
| `fline-edit-commit` | `Server.kt` | Drawing |
| `fline-edit-end-line` | `Server.kt` | Drawing |
| `fline-edit-translate` | `Server.kt` | Drawing |
| `get-all-layers` | `Server.kt` | After |
| `glsl-context` | `Server.kt` | Free |
| `hello` | `Server.kt` | Free |
| `hello_chat` | `Ai4Installer.kt` | Free |
| `history-box-story` | `history.kt` | After |
| `history-line-churn` | `history.kt` | After |
| `history-property-version` | `history.kt` | After |
| `history-rail-line-stats` | `history.kt` | Free |
| `history-selection-versions` | `history.kt` | After |
| `import-ipynb` | `importing.kt` | After |
| `import-metadata-edn` | `importing.kt` | After |
| `import-metadata-edn-nested` | `importing.kt` | After |
| `replay-output-areas` | `Server.kt` | Free |
| `initialize` | `Server.kt` | Free |
| `insert-template` | `templating.kt` | After |
| `interrupt-box` | `executing.kt` | Free |
| `kotlin-diagnostics` | `Server.kt` | Free |
| `launch-all` | `executing.kt` | Run |
| `launch-batch` | `executing.kt` | Run |
| `launch-fragment` | `executing.kt` | Run |
| `line-heat-watch` | `LineHeat.kt` | Latest |
| `shader-line-pixels` | `ShaderLineHeat.kt` | Latest |
| `line-note` | `Server.kt` | Free |
| `live-output-iframe-ready` | `Server.kt` | Free |
| `live-output-iframe-reply` | `Server.kt` | Free |
| `list-history-versions` | `history.kt` | Free |
| `load-chat-messages` | `chat.kt` | Free |
| `macro-transcript-command` | `Server.kt` | After |
| `memory-eval` | `agent_backdoor.kt` | Free |
| `mojo-definition` | `MojoLanguage.kt` | Free |
| `mojo-diagnostics` | `MojoLanguage.kt` | Free |
| `mojo-hover` | `MojoLanguage.kt` | Free |
| `mojo-signature` | `MojoLanguage.kt` | Free |
| `name-history-version` | `history.kt` | After |
| `nest-list-request` | `Server.kt` | After |
| `notation-anchor-selection` | `NotationServer.kt` | Box |
| `notation-scene` | `NotationServer.kt` | Box |
| `notation-selection` | `NotationServer.kt` | Latest |
| `open-user-mcp-config` | `McpConfigCommand.kt` | Free |
| `output-ack` | `Server.kt` | Free |
| `output-request` | `OutputRequests.kt` | Press |
| `paste-boxes` | `Server.kt` | After |
| `perform-action` | `Server.kt` | Document |
| `post-chat-message` | `chat.kt` | Free |
| `provisional-accept` | `Server.kt` | Document |
| `provisional-accept-all` | `Server.kt` | Document |
| `provisional-record-accepted-value` | `Server.kt` | Box |
| `provisional-reject` | `Server.kt` | Document |
| `provisional-reject-all` | `Server.kt` | Document |
| `reload-user-keybindings` | `UserKeybindingsManager.kt` | Free |
| `report-command-inventory` | `UserKeybindingsManager.kt` | Latest |
| `request-templates` | `templating.kt` | Free |
| `resolve-completion` | `Server.kt` | Free |
| `resolve-source` | `Server.kt` | Free |
| `restore-history-version` | `history.kt` | Document |
| `save-as-template` | `templating.kt` | After |
| `search-history-versions` | `history.kt` | After |
| `set-active-layer` | `Server.kt` | Document |
| `set-rect` | `Server.kt` | Box |
| `set-rects` | `Server.kt` | Box |
| `set-string` | `Server.kt` | Box |
| `set-viewport` | `Server.kt` | Latest |
| `set-viewports` | `Server.kt` | Latest |
| `set-visible-layers` | `Server.kt` | Document |
| `shared-ui-intent` | `Server.kt` | Latest |
| `slider-update` | `Server.kt` | Control |
| `slideshow-command` | `Server.kt` | Latest |
| `stacksl-regions` | `Server.kt` | Free |
| `stop-all` | `executing.kt` | Stop |
| `stop-box` | `executing.kt` | Stop |
| `text-frame-review` | `Server.kt` | Press |
| `store-history-screenshot` | `history.kt` | After |
| `string-update` | `Server.kt` | Control |
| `stroke-layer-ack` | `StrokeSketch.kt` | Free |
| `symbol-context` | `Server.kt` | Free |
| `transcript-line-activity` | `history.kt` | Free |
| `vec2-update` | `Server.kt` | Control |
| `web-profile-event` | `Server.kt` | Latest |

## The other `/ws` dispatch table: `rawHandlers`

The **raw channels**, until 2026-08-22 the one server surface of the five with no row
anywhere. `handlers` is keyed by a decoded message `address`; `rawHandlers` is keyed by a
channel name, and `Server.kt#rawHandlers.values` fans the **whole frame text** out to every
callback registered under it. So a `rawHandlers` channel is a `/ws` endpoint that parses the
frame itself.

Worth reading the near-miss rather than only the fix. The `handlers[…]` discovery regex was
unanchored, which *looks* as though it would have swept these up by accident and mis-filed
them. It did not: `rawHandlers` capitalises its H, so `handlers[` never matched it. The two
tables were disjoint by accident of spelling, and nobody had counted the second one. Anchoring
the regex (`ServerSurfaceLedgerTest#private val commandName`) therefore changed the command
census from **105 to 105** — the fix that mattered was adding the table below, not the anchor.

| channel | declared in |
| --- | --- |
| `rawHandlers["__browsing__"]` | `browsing.kt` |
| `rawHandlers["__h2_explorer__"]` | `h2explorer.kt` |
| `rawHandlers["__inspecting__"]` | `inspecting.kt` |
| `rawHandlers["__keyframe_browser__"]` | `keyframeBrowsing.kt` |
| `rawHandlers["__keyframes__"]` | `keyframes.kt` |
| `rawHandlers["__logs__"]` | `logstream.kt` |
| `rawHandlers["__spreadsheet__"]` | `spreadsheet.kt` |
| `rawHandlers["__threejs__"]` | `ThreeJsViewer.kt` |
| `rawHandlers["__treemap__"]` | `TreemapView.kt` |
| `rawHandlers["__visionmetal__"]` | `VisionMetal.kt` |
| `rawHandlers["__visionpose__"]` | `VisionPose.kt` |
| `rawHandlers["remote"]` | `RemoteJS.kt` |

Five are keyed by a `const val` rather than a literal — `H2_EXPLORER_CHANNEL`,
`KEYFRAME_BROWSER_CHANNEL`, `SPREADSHEET_CHANNEL`, `VISION_METAL_CHANNEL`, `VISION_POSE_CHANNEL` —
which is why the discovery resolves the key expression the same way it resolves a `route(…)`
prefix, and fails loudly rather than filing a channel under a made-up name.

That failure is not hypothetical: `__visionpose__` arrived with a smoke test that reached the
registered handler as `rawHandlers[VISION_POSE_CHANNEL]` from *another* file, where the constant
cannot be resolved, and the guard refused the commit. The fix was to keep the reference beside its
constant (`visionPoseRawHandler()` in `VisionPose.kt`) rather than to loosen the resolution — a
channel reachable only through a name this page cannot follow is the case the table exists to catch.

`__visionpose__` is also the only channel here that runs **device to host**: the visionOS head
publishes head and per-eye viewing geometry up it, so the Mac can render the frame the headset is
about to display. Everything else on `/ws` is the browser or a native client asking this process for
something.

These sit behind the same `/ws` upgrade as the commands, so the same sentence applies: the
guard arrived 2026-08-19 in `3aa64af4d`; it is enabled by default on fresh installations.

## What the guard does and does not prove

`ServerSurfaceLedgerTest` reads source with regular expressions. That is the same choice
`FieldApiCorsExposureTest` made and for the same reason — a route nobody remembered to
install in a test application is exactly the route an inventory needs to catch — and it has
the same limits, which are worth stating rather than implying:

- it is not a Kotlin parser. It sees three declaration shapes — a verb call with a quoted
  path, `route(…) { handle { … } }`, and a bodyless `route(…) { get { … } }` — and resolves
  each one's path from the `route(…)` blocks it is lexically **inside of**;
- it attributes a guard by textual containment between one declaration and the next, so a
  guard named in a comment would count;
- **a route whose path is a bare word — `get("resolve")` — would be invisible to it**, because
  a bare-word path is textually indistinguishable from `JsonObjectBuilder.put("resolve")`, of
  which this tree has hundreds. The test therefore *asserts its own blind spot away*: in the
  four files that declare Ktor routes it requires that no verb call has a quoted path lacking
  a leading `/` or `{`. Add one and the test tells you the discovery would miss it.

### The three things that were wrong on 2026-08-20, found on 2026-08-22

Worth writing down, because two of the three were *wrong answers* rather than missing ones,
and a wrong answer in an inventory is what a reader trusts:

- **the verbless shape.** Covered above. Thirteen routes, in no table anywhere;
- **the bodyless shape.** `route("/history-screenshot") { get { … } }` and
  `route("/controllers") { get { … } }` write no path, so no path regex saw them. Two read
  routes, which is why this page went from 34 to 36. Being invisible was not only a missing
  row: the guard column is computed from the text between one declaration and *the next*, so a
  shape the census cannot see is a boundary it cannot honour, and one route's guard can leak
  into the row above it;
- **the path resolution.** It used to join a relative path to the nearest *preceding*
  `route(…)` and return early on anything starting with `/`. `route("/controllers") { get("/controls") }`
  is served at `/controllers/controls`; it was filed as `/controls` here **and** written as
  `/controls` on this page, so the assertion asserted their agreement rather than the truth of
  either. Three declarations were wrong that way — `GET /controls`, `GET /outputs`, and
  `POST /stream`, which is really `POST /vision/stream` and lives in the mutating census.

Answering "which `route(…)` am I inside of" needs brace nesting, and brace nesting over Kotlin
needs a lexer, because brace counting is wrong the moment it counts a brace inside a string.
`KotlinRouteScan` blanks comments and literal *text* while preserving every offset, and
`KotlinRouteScanTest.everyKotlinFileIsBraceBalancedAfterSanitising` asserts that all 755 `.kt`
files under `src/jvmMain/kotlin/afield` come out brace-balanced with no underflow — the premise,
over the real input. Two cases in this tree broke a naive version, and neither was the obvious
one: `Server.kt:1622` is a `"…${` whose template expression continues on the *next line*, and
`MarkdownOutput.kt:129` closes a raw string with four quotes, which Kotlin ends at the **last**
`"""` of the run rather than the first.

### The key that appeared inside a counted route, 2026-09-13

A fourth finding of the same kind as the three above, and the one that says most about what a
route census is for. `GET /api/instance-info` gained a `workspace` key — the directory this
server resolves document names against, which on an ordinary install is a folder inside your
documents (`Server.kt:3608#workspace = displayWorkspacePath(home),`). The census stayed green
throughout, correctly: `GET /api/instance-info` is one of its landmarks
(`ServerSurfaceLedgerTest.kt:467#"GET /api/instance-info",`), and the door being counted did
not change. Only what gets handed through it did.

So a census of **routes** cannot see a new **key** inside a route's response, and while it was
not looking, four artifacts drifted into agreement with each other and out of agreement with
the payload: the route's own KDoc said "the path of your work", `public/docs/server_surface.md`
said "the absolute path of your checkout", this page said the same thing in two places, and
none of them mentioned the workspace. Three of those were found on 2026-09-13; the copy on this
page survived until 2026-09-15, which is the useful part of the story — the page that records a
docs-drift finding is not exempt from it. Closing this class means pinning the *shape of the
answer* and not just the existence of the question.

The payload, 246 bytes, `curl`ed from a Field started out of a worktree with an explicit
throwaway `--workspace`, home directory rewritten to `~`:

```json
{
  "repoRoot": "~/field4-worktrees/2026-09-13-3-instance-info-exposure-docs",
  "startedAtEpochMs": 1789290604492,
  "pid": 47573,
  "workspace": "~/field4-worktrees/2026-09-13-3-instance-info-exposure-docs/build/field-automation-workspace"
}
```

Two claims were established differently and are worth keeping apart. That the workspace path is
in the response body is measured directly — the capture above, whose `pid` matched the process
actually holding the port, so the answer came from the Field that was asked. That a page on
another origin is handed that body rather than a status code is measured one step short of a
browser: the same request with `Origin: https://evil.example` and `Sec-Fetch-Mode: cors` came
back `200` with `Access-Control-Allow-Origin: *` and `Content-Length: 246`. A real `fetch` from
a real foreign origin was not run for this; the 2026-08-11 probe table did that, against the
older checkout-path-only version of the same route.

**Open: whether `workspace` should be in that response at all.** Reporting it is what makes
"verify the workspace before you edit" a check that can fail, and taking it away makes that
check impossible again. Not answering cross-origin reads at all is the other end, and the end
that costs a behaviour change to a running system. `AFIELD_API_REQUIRE_SAME_SITE=1` now covers protected cross-site reads as well as writes; the
historical measurement above used the older behavior. Decide response contents in `Server.kt`,
not on the public page.

### Floors, landmarks, and what they cannot do

It asserts a **floor** on every count and a set of **landmark** entries — `GET /health`,
`GET /controllers/controls`, `ANY /lazy-value-fragment`, `File(home)`, `set-string`,
`create-file-proxy-box`, `launch-all`, `rawHandlers["__logs__"]`. The floors and landmarks
exist to separate the two ways a census can shrink: a route was deleted, which is fine and
wants a ledger edit, or *the discovery regex stopped matching*, which is not fine and would
otherwise present as a green tick over an empty set.

They are also not a completeness proof, and it is worth being blunt about that here because
all of them were in place on 2026-08-20 and none of them found the verbless routes. A floor
detects a census that **shrank**. It cannot detect a category the census never had a regex
for, because that category was never in the number the floor was set below. What found these
was a second, independently written census that disagreed on the totals. For a census, "I read
the source carefully" is not a measurement; two implementations forced to agree is.

Demonstrated rather than asserted:

| probe, planted then reverted | result |
| --- | --- |
| `get("/api/nightly-probe")` in `Server.kt`, 2026-08-20 | failed by name; green again on revert |
| `route("/nightly-probe-verbless") { handle { … } }` in `Server.kt`, 2026-08-22 | **green on `d7d8dccc2`** — that is the blind spot; after this change it fails naming `ANY /nightly-probe-verbless -> none` |
| `rawHandlers["__nightly_probe__"]` in `logstream.kt`, 2026-08-22 | failed naming the channel and its file |
| one ledger row's path edited by hand, 2026-08-22 | failed naming the row as both `missing` and `stale` |

### Geometry review

`GET /three-buffers?uid=<view>&generation=<id>` streams the binary arrays that a view's latest `three/geometry` description refers to; a superseded generation is a 404. It carries the trust of the WebSocket that delivered the description and no guard of its own: a remote native client may fetch it, and the application-wide origin guard refuses cross-site browser reads.

`GET /three-review?uid=<view>` reads the source box’s selection and saved geometry notes under the same-site docs access policy. `three-selection` and `three-observation` WebSocket messages validate the view and artifact before mutating the review inbox. See [Geometry review](agents/GEOMETRY_REVIEW.md).

`GET /three-review-image?uid=<view>&sha256=<hash>` serves bounded PNG sidecars only when the view’s retained notes reference that hash, under the same access policy.

`POST /three-review-note?uid=<view>` explicitly resolves/reopens one note or appends an attributed reply. It requires the same loopback/same-site guard, JSON content, a matching note version and the current geometry revision. Updates run on Field’s main thread and retain an audit history.

`POST /three-gltfpack` takes a GLB body (at most 512 MB) and returns it compressed by Field's optional gltfpack (`afield.geometry.mesh.Gltfpack`, `-cc -kn -km`), for the three viewer's **Export GLB**. It is 404 when no gltfpack is installed and 422 when gltfpack fails; it requires the same loopback/same-site guard, writes nothing outside a temporary directory it deletes, and runs gltfpack with an argument vector, not a shell.

`three-snapshot` is the viewer's answer, on the `__threejs__` channel, to a `three/snapshot-request` that `ThreeGeometryViewState.snapshot()` sent it: a PNG data URL of the view as drawn. It only completes a request the server made, by its random id; an unrequested or stale id is dropped.

`replay-output-areas` returns the current document's retained output panels and
control values to the requesting WebSocket session after its DOM is ready. It
uses the existing document WebSocket access boundary, accepts no file path or
code, does not execute boxes, and does not broadcast replay to other viewers.
It adds no stronger authentication than the other document read commands.

### Native Drawing On head

`/drawingon/ws?target=<name>` receives versioned Pencil/audio/layer/view capture events, appends them under `WORKSPACE/.drawingon/`, and invokes the named box target's callback after durable commit. It is a command WebSocket: the upgrade applies `refuseCrossSiteFieldWebSocket`, and a native client without browser-origin headers is accepted. Session IDs are canonical UUIDs, never paths; batches contain at most 64 events and frames at most 1 MiB. The target is an explicit box-owned name. Upload handshakes receive acknowledgements but never subscribe to reference geometry. This uses Field's existing trusted-client boundary and does not add authentication.

`GET /drawingon/buffers?target=<name>&generation=<id>` reads only that target's current FLine reference buffers, at most 32 MiB. It accepts no file path, returns 404 for a superseded generation, and has no route-specific guard, like `/three-buffers`; the application-wide origin policy still protects browser reads. References use the AVP Three typed-buffer format and SHA-256 verification in the native client. The route shares one synchronized receiver archive across the HTTPS application and loopback mirror.


### Spatial Ink

`/spatial-ink/ws` accepts versioned snapshots of completed 3D strokes from Field4Vision.
This command WebSocket uses `refuseCrossSiteFieldWebSocket`. The handler assigns a session UUID
and writes raw and fitted snapshots under the workspace's `.spatial-ink` directory. A client cannot
choose a path. Each request is limited to 1.5 MiB, 96 strokes and 384 samples per stroke. The fit
runs on the compute dispatcher and the snapshot write runs on the I/O dispatcher.
