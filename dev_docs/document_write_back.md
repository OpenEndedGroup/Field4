# What opening a document writes

A Field document has `metadata.edn` and optional sidecars for sidecar-backed properties; authored
examples may also have a `document.md` mirror. Opening one and using it can produce additional
derived files in the same directory. That is fine in a workspace but matters for documents committed
to a repository. The following is the 2026-09-05 inventory, not a current count.

```
git ls-files '*metadata.edn' | wc -l        # 117 on 2026-09-05
```

## Read-only writer audit, 2026-10-25

The reachable writer backlog in `DocumentDirectoryWriterLedgerTest` is now gated at each
producer: resolving document files skips directory creation; macro saves, renames, deletes and
transcript checkpoints refuse document writes; history metrics and screenshot helpers refuse
writes; shared Kotlin boxes compile into temporary storage outside the document. Explicit workspace
and project macro exports remain available.

The ledger keeps its exemptions for workspace lifecycle operations, explicit exports, scratch
harnesses and writers protected by their callers. A GATED entry records that a source file consults
the predicate; the behavioral tests establish what the individual producer does. The added coverage
is `FileManagerFallbackTest`, `OperationTranscriptReadOnlyTest` and `HistoryMetricsReadOnlyTest`.

The sections below retain the original investigation and its historical measurements. In
particular, new documents now seed `AGENTS.md` only, and `checkTestTreeWrites` has since landed;
the old file counts and branch-status statements are not current instructions.

## The producers

Seven hang off `SavingContext.save`, in `src/jvmMain/kotlin/afield/document/persistence/saving.kt`. All but the first
two sit inside `if (altered)`, so one changed byte fires the whole set.

| what | written by | file |
|---|---|---|
| sidecars | the transfer loop | `<box>_<property>_.kt` and friends |
| the document | `checkDifference` | `metadata.edn`, `document.md` |
| backups | `safeSave`, `maxBackups = 10` | `backups/*_backup_*.edn` |
| flight recorder | `FlightRecorder.checkpointOnMetadataChange` | `transcript.edn` |
| operation transcript | `OperationTranscript.checkpoint` | `operations.yaml` |
| history metrics | `HistoryMetrics.recordCurrentSave` | `history_metrics.edn` |
| four-window screenshot | `HistoryScreenshotCapture.captureFourWindowsOnSave` | `history_screenshots/four-window/` |

Two more do not go through `save` at all:

- **`ensureAgentGuides`**, reached from `ensureDirectory`, which `load` calls. So it fires on
  *open*, not on save, and seeds `AGENTS.md` and `README.md` into any document directory lacking
  them. 28 of the 117 directories here have no tracked `AGENTS.md`, including the shipped demo at
  `dev_docs/agents/demos/python_cells`.
- **`store-history-screenshot`** (`history.kt`), which writes
  `history_screenshots/electron-window/`. The client sends it from Electron's
  `api.captureHistoryScreenshot()`, so it never passes through `save` and the
  `afield.ui.output.history.fourScreenshots` flag does not cover it. This is the screenshot that turns up in
  practice; the four-window one needs a live renderer window.

A first save into an empty directory therefore writes **six** files for one box, not three:
`metadata.edn`, `document.md`, the sidecar, `history_metrics.edn`, `AGENTS.md` and `README.md`.
`checkDifference` counts creating a file as an alteration, so a first write is "altered" and the
fan-out runs. `DocumentWriteBackLedgerTest` pins that set, and the three backups a second save adds.

## Monaco view state is not part of the document

Before 2026-09-05 the list above could fire from nothing but *selecting a box*. Monaco's
`monitorSelection` sends a `set-string` for `<property>_editorState` as soon as the editor binds,
`".*_editorState"` was in `Box.ioPersistentProperties`, and so a cursor position went into
`metadata.edn`. Measured against `dev_docs/agents/demos/midi_clip`: open it, click one box, move
nothing, and four paths appear in `git status`, with `code_editorState` the only content
difference in either tracked file.

`Box.ioNeverPersistedProperties` now vetoes it at the three write filters in `saving.kt`. A
deny-list rather than a deletion from `ioPersistentProperties`, because
`SavingContext.mergePersistentProperties` does `ioPersistentProperties.addAll(...)` with the list
stored in every `metadata.edn` it loads — and every document written before that date carries
`".*_editorState"` in that list, so the entry would come straight back on the first load.

The cost is that a cursor position no longer survives closing and reopening a document. Within a
session the client restores it from its own copy of the box. `code_decorationState` was already on
the other side of this line: in `uiResyncProperties`, deliberately absent from
`ioPersistentProperties`.

## Read-only

```bash
./field.sh dev_docs/agents/demos/midi_clip --read-only
AFIELD_READ_ONLY=1 ./field.sh ...
uv run --project . --group backdoor python tools/field_backdoor.py --port <p> \
  --read-only --document <document> --command status
```

A read-only session loads and runs the document and never writes back to it.
`SessionInformation.readOnly` is the state; `writesToDisk` is the predicate the four write gates
ask (the autosave loop, `set-string`'s sidecar marking, `Box.setPropertyRaw`'s, and the backdoor's).
`ReadOnlyDocuments.blocksWritesTo` guards `SavingContext.save` itself, because that function has
eight call sites and `Ai4AutoBoxNamer` and `FileWatchManager` reach it without passing the loop.

`readOnly` is not `ephemeral`. An ephemeral session is not a real document — no welcome listing, a
synthesised session key, `scratch=1` in the client URL, dropped from `documents` on detach. A
read-only session is a real named document with the write path switched off.

Two limits. `readOnly` is fixed when the session is built, so `open --read-only` against a document
another session already has open writable logs a warning and returns a writable session; the
snapshot reports the real value, so check it rather than assume it. And read-only still says
little about what a *box* does: a box that calls `File.writeText` writes the file. The one
exception is `saved {}`, which is gated — see below.

### Three writers that ignored all of that until 2026-09-07

The gates above are on `SavingContext.save`'s fan-out and on the interactive autosave loop. Three
producers were on neither path, and each was **observed writing in a read-only session** by running
`ReadOnlyWriteSurfaceTest` against the tree before the gate was added:

| writer | wrote | red-run evidence |
|---|---|---|
| `writeFileProxyContents` (`server/fileproxy.kt`) | the user's file, through a file-proxy box | `expected:<[as committed]> but was:<[edited in a read-only session]>` |
| `createProxyTarget` (`server/fileproxy.kt`) | dropped-file bytes **inside the document directory** | `expected:<[]> but was:<[dropped.txt]>` |
| `SavedJsonValue` (`stdlib/saved.kt`) | `<doc>/<box id>/<property>.json` | `expected:<[]> but was:<[counter.json, sketch]>` |

The third is the one nobody had listed, and it is the worst of the three, because it fires on a
**read**. `saved {}`'s `getValue` computes the default and writes it when there is no file yet, so a
read-only session that merely *ran* a box declaring `var n by saved { 0 }` left a file in the
document directory without the user touching anything.

They now ask `ReadOnlyDocuments.blocksWritesFrom(box)`, or
`blocksWritesFromCurrentSession()` where there is no box to hand (`createProxyTarget` reads
`thisSessionInfo`). Both fall back to `global` for a box with no session rather than to "writable":
a producer reached through a detached box is the direction the next escape comes in from. Neither is
`!writesToDisk`, because that also covers `ephemeral`, whose whole point is a scratch directory
nobody minds being written to.

Every refusal goes through `ReadOnlyDocuments.refuseWrite`, which logs
`write-refused-read-only` to `~/.afield/logs/save_reload.log` beside the existing
`save-refused-read-only`. **A refusal is never a silent no-op** — that was the second half of the
bug. `writeFileProxyContents` used to return a `Boolean` that its one caller ignored, and a refusal
could not have been reported as `false` anyway: the `set-string` handler calls it for every box
whose edited property happens to be named `contents`, so `false` already means the ordinary "not a
file proxy". It now returns `FileProxyWriteResult{NotAFileProxy, Refused, Written}` and the caller
tells the user, once per proxy box per process.

The three refusals deliberately have three different shapes:

- **Return a result** (`writeFileProxyContents`) — the caller has something useful to do with it.
- **Throw** (`createProxyTarget`) — its contract is to return a proxy that *exists*, and handing
  back a plausible one would put a box on the canvas pointing at a file that was never written.
  That is a worse lie than an error.
- **Return quietly, having logged** (`SavedJsonValue.save`) — this is stdlib that a user's sketch
  calls. Throwing would stop the box *running* rather than stop it saving. The value is still cached
  in memory, so the run behaves normally and forgets on exit.

## The client is told, because Field has no explicit save

Until 2026-09-07 the browser client had no idea. Measured:

```
git grep -c 'readOnly' -- 'src/jsMain/**/*.kt'    # nothing, across all 21 files
```

Case-insensitively there were exactly two hits, both in `Main.kt`'s
`copyDroppedPathToClipboard`, setting the HTML `readonly` attribute on a hidden `<textarea>` — the
`execCommand("copy")` fallback, unrelated. `SessionInformation.readOnly`'s own KDoc said a read-only
session "looks normal to the client", which was true and was the bug.

It matters more here than it would in most editors **because Field has no explicit save**. The only
write path is the ~5s autosave loop, so there is no save button to fail, no dirty marker and no
error dialog. A user could work for an hour in a read-only session, close the window, and lose all
of it without anything having said a word.

`SessionWriteStatus` (`commonMain/rpc.kt`) now goes server → client as
`set-session-write-status` from `registerDocumentSession` (`agent_backdoor.kt`) — the one function
every attach path funnels through, interactive `hello` included, and already where
`UserThemeManager` and `UserKeybindingsManager` push per-session config. The `hello` handler would
have been both narrower and wrong: `launchDocumentSessionAttach` is a coroutine launch, so the
handler returns before the session exists. It is sent for writable sessions too, so that a
reconnect onto a writable session *clears* a stale banner.

`ReadOnlyMode` (`src/jsMain/kotlin/afield/app/editor/readOnlyMode.kt`) has three surfaces, because a badge
alone is the weak version of this:

1. A **banner** from the moment the session attaches, saying in plain words that nothing will be
   saved. `pointer-events: none`, so it can never eat a click meant for the canvas.
2. A **live count of what is being discarded** — "12 changes so far will be discarded". A number the
   user watches climb is much harder to keep ignoring than a label that never changes.
3. A **`beforeunload` confirmation**, armed only once at least one change has been made. This is the
   only hook that fires before a close or a reload, and it is the moment the work is actually lost.
   Armed lazily on purpose: a page that always argues about being closed teaches the user to click
   through the dialog, which would make it useless on the one occasion it matters. Browsers replaced
   custom `beforeunload` text with a generic "Leave site?" years ago, so the banner and the
   notification carry the explanation and this is only the last-moment stop.

Plus a one-shot `notify` on the first edit, so the news arrives when it becomes relevant.

`window.currentDocumentReadOnly` mirrors the existing `window.currentDocumentScratch`, which is how
the client already publishes `ephemeral`. It is the hook a headless check or a Playwright assertion
reads, and it lets non-Kotlin client code see the state without a message of its own.

Counting edits uses a curated allowlist of unambiguously-mutating outgoing message names
(`set-string`, `set-rect`, …) hooked into `_send`, the single choke point for everything the client
sends. Deliberately an allowlist and not a denylist: a missing name means the counter under-reports
and the dialog might not arm, whereas treating everything except a denylist as an edit would arm it
after a pan or a zoom and turn the dialog into noise. The banner is visible regardless, so the floor
is never "no warning at all".

### Verified against a live Field, not just compiled

Read-only session on port 19320 from this checkout (listener PID cwd-verified), a copy of
`dev_docs/agents/demos/chart_primitive` as the document, driven through the agent backdoor's real
Playwright page:

```json
{"currentDocumentReadOnly": true, "currentDocumentScratch": false,
 "bannerExists": true, "bannerDisplay": "flex", "bannerVisibility": "visible",
 "bannerPointerEvents": "none", "bannerBackground": "rgba(235, 150, 70, 0.95)",
 "bannerRect": {"width": 314.8, "height": 26.0, "top": 0},
 "bannerText": "Read-onlyNothing you change here will be saved.", "boxCount": 5}
```

and the websocket frame that put it there, straight out of the backdoor log:

```json
{"name":"set-session-write-status","payload":{"readOnly":true,
 "documentName":"readonly_probe",
 "reason":"This document is open read-only. Nothing you change here will be saved."}}
```

## What is left dirty, and what is not

After the 2026-09-05 change, measured in a live Field on port 9532 against
`dev_docs/agents/demos/midi_clip`:

| action | `git status` |
|---|---|
| open, click a box, drag a box | clean — nothing written at all |
| open and rename a box | `M document.md`, `M metadata.edn`; the four side-artefacts exist but are ignored |
| any of the above with `--read-only` | clean |

The two tracked files still change when you change the document, which is correct. `.gitignore`
covers the derived five (`backups/`, `history_metrics.edn`, `transcript.edn`, `operations.yaml`,
`history_screenshots/`) anywhere in the tree rather than only under `metadata_store/`.

Thirteen files of this kind are already committed, all under `public/docs/assets/`, and
`rectsl_gallery/` is a complete instance including a four-window screenshot JPG. `.gitignore` does
not untrack them; they need deleting.
`DocumentWriteBackLedgerTest.noNewDerivedArtefactIsCommitted` pins the set so a fourteenth fails.

## The same disease outside Field: a test that writes into `public/docs/`

`./gradlew jvmTest` rewrites two committed PNGs, every run:

```
 M public/docs/assets/vector_algebra/read_swizzles.png
 M public/docs/assets/vector_algebra/write_swizzle.png
```

`VectorAlgebraDocCaptureTest` regenerates all **five** of that directory's PNGs in place, on every
run, unconditionally. Only two of the five come out different, which is why `git status` reports two:
the other three unconditional writes into the committed tree are invisible to it.

**The harness is deterministic, and the first version of this page said otherwise.** Rerunning it
leaves three of the five byte-identical, and the two that change are md5-identical to bytes already
committed on the unmerged branch `claude/determined-vaughan-4048f2`. So this is not run-to-run noise.
It is a **stale committed figure**: `1c51e6670` (2026-09-02, "`.h` on a vec4 shows all four
components") regenerated `assets/value_visualizers/vectors.png` and missed these two, so the
committed `write_swizzle.png` still draws a `vec4` as a 2-D scatter dot where the code now draws an
x/y/z/w bar chart. The practical consequence is the opposite of what "noise" would imply: those two
paths want `git add`, not `git checkout --`.

There is no guard against this **on `main`**. `checkTestTreeWrites` does exist — on
`claude/determined-vaughan-4048f2` at `5f2af71f3`, which is not an ancestor of `main`; check with
`git merge-base --is-ancestor 5f2af71f3 main` before relying on it. That branch also moves both
visualizer harnesses behind `AFIELD_DOCS_ASSETS=1` and commits the fresh bytes, which closes this
section's subject entirely. Until it lands, the convention that tests write to temp directories is
convention only. `TestProofDir.proofDir` is the pattern for visual proof artefacts; the doc-capture
tests do not use it, because their output is meant to be committed.

## A box move does not trigger a save, and did not before this change either

`set-rect` records into `OperationTranscript` and nothing else — it does not mark a sidecar pending,
so it does not wake the autosave loop. That was true before this change too, and the first version of
this section got the mechanism wrong by saying selection triggered a save.

It did not. `code_editorState` is **not** in `Box.ioSeparateProperties` (which holds `code`, `name`
and the shader properties), so an editorState write cannot mark a sidecar pending and cannot start a
save. What actually happened is the `altered` gate at `saving.kt:490`: a save running for some other
reason compared `metadata.edn`, found it different *only* because editorState had moved, set
`altered = true`, and detonated the whole seven-producer fan-out. Selection did not cause saves; it
caused saves that were already happening to write everything.

So the accumulated-moves behaviour is unchanged by this branch, not broken by it — save *triggering*
is bit-identical to base for any writable session, because every gate went `!ephemeral` ->
`writesToDisk` and those are equal whenever `readOnly` is false. "Drag some boxes, edit nothing,
quit" lost the layout before this change as well. Editing any sidecar-backed property saves and
flushes the moves: verified 2026-09-05 by dragging a box twice and then renaming it, after which
`metadata.edn` carried both drags.
