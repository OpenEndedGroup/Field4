# A chat's pictures on disk

Since 2026-12-30 every file of a document refers to a chat's pictures, and `ai4_blobs/` holds each one once.
The `ai4_chat_history` property is unchanged: inline data URLs, which the panel, the model's context and box
code read. `AiImageBlobs` converts, and only at two boundaries:

| Direction | Where |
| --- | --- |
| to disk | `SavingContext.save` (once per save, before any file is written), `SavingContext.toFile` |
| from disk | `SavingContext.resolveValue` and `sidecarOrNewerInline`, `fromTypedPair`, `FileWatchManager.sidecarText` |
| neither | `ChatArchive` reads references as they are; `exportEdnPackage` writes from memory, so it is inline |

A new reader of a `*_ai4_chat_history_.md` file has to call `AiImageBlobs.fromDisk`, or accept references.
`tools/conversation_demo.py` has `read_chat` for Python.

## Measured

A copy of a real document: one chat of 126,025,884 bytes, 67 pictures (65 different). Bytes written by one
save, backups made by rename not counted; same machine, loaded, before and after within the hour.

| | before | after |
| --- | ---: | ---: |
| chat sidecar | 126,026,024 | 213,171 |
| `document.md` | 144,988,664 | 922,616 |
| session sidecar | 18,615,231 | 362,041 |
| written by a save after a chat message | 271,629,023 | 1,750,123 |
| written by a save after a code edit | 145,955,933 | 1,889,889 |
| time, chat message | 2.1 to 5.5 s | 0.35 to 0.9 s |
| time, code edit | 2.7 to 6.1 s | 0.08 to 0.19 s |
| time, first save, which converts | | 2.3 to 2.5 s |

The chat reloaded from the converted files equals the property character for character. What is left of a chat
save is hashing 126 MB of base64; a save that changed something else reuses the last conversion after a `stat`
of each blob. `metadata.edn` never carried an inline copy of a chat (`referencesSidecar`).

The session sidecar was large because a turn's `user` field repeated the pictures attached to the request.
Those are references now, in new turns and in old lines when they are next saved.

## The `.external-` copies

They were Field's own saves. A sidecar was registered with the watcher after it was written, and writing and
hashing 126 MB takes long enough for the watcher's poll to land in between; with a newer value pending, the
file on disk looked like somebody else's edit. Forty saves of a 126 MB chat while its text went on changing
left ten copies (the cap, `EXTERNAL_COPIES_KEPT`), one of them cut off at 121,954,304 bytes, so the watcher
could also read half a file. Sidecars are now announced first (`expectInternalSave`) and replaced by a rename.
The same run leaves none.

## What sends the whole chat

A turn used to send the transcript to each panel once, in full and with its pictures, when it started
(`AiChatPanelStream`). On the harbour chat (9 pictures, 6.1 MB of base64) that first message was 6,061,414
characters; it is now the new user block and the reply so far (31 characters in the page probe) plus about
0.7 kB of check (`AiChatLive.base`: length, first and last 256 units, and a hash of every 97th unit of the part
left out). The panel recomputes the check on the text it holds (`aiChatBaseMatches` in `outputareas2.js`;
`AiChatBase.sampleOf` is the same function, pinned by a shared test vector) and, if it differs or the panel
holds less, asks for the chat whole with `ai-chat-history` as it already did for a missing `ai-chat-append`.
Opening a panel still asks for the whole chat once. `controllers.kt` and `BoxOutputLog` ignore a message with a
base, since they would record a fragment; the once-a-second save notes the whole transcript for both.
A later full send in the same turn (a build wait's row opening) leaves out only what it shares with the
prefix last sent whole.

## Pruning the pictures

`AiImageBlobs.sweepPictures` (`Box.pruneAiPictures`, dry run by default) keeps a blob if its name is in any
live chat or session tree of the document, in any `.md/.edn/.jsonl/.json/.txt/.yaml` file of the document
(backups included, read in 64 kB chunks), if this process stored or read it (`pinned`, so a rewind in a running
session never loses a picture), or if it is under 24 hours old. `extract` runs one sweep per document per
process before it stores anything. Measured in `ChatPicturesOnDiskTest`: with 30 pictures and a chat cut to
10, nothing is removed while a backup names them; in a fresh process, after the ten backups have rotated, 20 of
30 go (2 MB of 3 MB). In the same process nothing goes, by design. The harbour chat's 13 blobs are all named.

## Links

The transcript sidecar writes `![..](ai4_blobs/<name>)` (`toDisk` for `isTranscriptFile`); the session tree and
every in-memory string keep `ai4img:`. `fromDisk` reads both; a blob that is missing returns as `ai4img:` (the
panel reports it) and is written back as a relative link. `ChatArchive.asBlobRefs` normalises with
`AiImageBlobs.canonical`. Rendering the harbour chat's first three picture blocks through Python-Markdown and
Chrome gives three grey broken images with `ai4img:` and the three pictures with `ai4_blobs/` (the chat file
beside its folder).

## Known limits

- The copy of the `harbour` chat in `public/docs/assets/ai4_chat_archive` has pictures scaled down under their
  original names, so they do not match their hashes. The archive and the lens viewer show them; a chat panel
  opened on that document says they are missing or damaged. Before this it showed broken images.
- `ai4_document_chat.md` (the document chat) is written as it is. It has no backups and nothing repeats it.
- Pruning waits for backups to rotate (ten saves) and for a new session; it never touches `ai4_blobs/state/` (`AiStatePruning`).
- A transcript file read from another folder than its document's shows broken images; the chat in `backups/` links
  `ai4_blobs/` from the wrong place. The offline viewer (`offline-viewer.js`) was not retested.
- A Field from before 2026-12-30 loads the references into the property. Its next chat turn compares them with
  the session's pictures inline, finds a mismatch, and `AiSessionTree.reconcile` starts a new `import` root.

## Verification notes (2026-12-31)

- Page probe through the backdoor on port 9960: a panel holding the saved chat applied a base-trimmed
  `set-output` (value 31 characters, whole text 4,920) and ended with exactly the whole text; a panel holding a chat
  that differed by one word did not apply it.
- Tests run: `ChatPicturesOnDiskTest`, `ChatArchiveTest`, `AiSessionTreeTest`, `AiBoxConversationTest`,
  `AiChatPanelStreamTest` (67 tests). `./gradlew :jvmTest`, not `test`, which hits the tool subprojects and fails
  with "No tests found". A test run can wait 25 minutes for a machine slot behind a smoke catalog.
- Not run (left to the lander): the guards listed in the commit hook output.
