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

## What still sends the whole chat

A turn sends the transcript to each panel once, in full and with its pictures, when it starts
(`AiChatPanelStream`), and then only what changes. Opening a panel asks for it once more. Sending less would
need the client to prove which text it already has, a change to the wire protocol.

## Known limits

- The copy of the `harbour` chat in `public/docs/assets/ai4_chat_archive` has pictures scaled down under their
  original names, so they do not match their hashes. The archive and the lens viewer show them; a chat panel
  opened on that document says they are missing or damaged. Before this it showed broken images.
- `ai4_document_chat.md` (the document chat) is written as it is. It has no backups and nothing repeats it.
- `ai4_blobs/` is never pruned.
- Only Field resolves `ai4img:`. Other Markdown viewers, and Field's own offline viewer
  (`offline-viewer.js`), show those pictures as broken images. Before this they were inline and showed.
- A Field from before 2026-12-30 loads the references into the property. Its next chat turn compares them with
  the session's pictures inline, finds a mismatch, and `AiSessionTree.reconcile` starts a new `import` root.
