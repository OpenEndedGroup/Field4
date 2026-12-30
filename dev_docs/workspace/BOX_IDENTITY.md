# Which box is this? Keys for state kept per box

A box id is unique inside one document and no further:

- A document copied in the Finder keeps its box ids, and Field can have the original and the copy open together.
- Every document's root box is called `root`, so root boxes collide with no copying at all.

A map that outlives one run and is keyed by `box.id` therefore gives two boxes one entry. Until 2026-12-29 moving a
slider in one copy ran the other copy's callback and saved the value in the other copy's file.

## The rule

State kept per box in an `object` or a top-level `val` has the document in its key. The helpers are in
`src/jvmMain/kotlin/afield/document/graph/BoxIdentity.kt`:

| You have | Use |
|---|---|
| a `Box`, and the entry should go when the box does | the `Box` itself, as a (weak) map key |
| a `Box`, and a key that stays in the process | `box.openKey` |
| a session and a box id from the page | `openKeyOf(session.filename, id)`, or `documentKeyHere(id)` for the document |
| an id that goes into HTML, a URL or a message | `"${box.documentScope}_${box.id}_…"`; it holds no path |
| a message about a box, naming it by id | `sendToDocument(box, message)`, never `send(message)` |
| something in the editor's compiled code | `SnippetOrigin.boxKey` and `SnippetOrigin.document` |

`send(message)` goes to every open page. A page knows its boxes by id alone, so a message about a box sent that way is
believed by the copy's page too. `sendToDocument` sends a metaroot's or project root's messages to all pages, since those
boxes are above every document.

Payloads keep the plain box id. The page has only its own document and cannot read a compound key.

**Never save one of these keys.** They hold the document's path, which changes when the document is moved. Saved values keep the
plain id: a control's id on the page ends in its document's scope, and `savedControlId` takes that off before it is written.

A document's path does not change while it is open (`SessionInformation.filename` is a `val`). A box in no document has a blank
`documentKey` and a `documentScope` of its own.

## Testing one

`TwoCopiesOfADocumentTest` opens two sessions holding boxes of the same ids. Add a case there for a new registry.

## Still shared

- **Remote Javascript.** A head names a box's tasks `box_<name>|<id>`, and `RemoteJsBoxSurface.boxFor` finds the first open box of that
  id. With two copies open and one head connected, a launch in one replaces the other's task, and late output can go to
  either. The name is parsed in the head's Javascript as well, so both ends would change together.
- **Vision Pro programs.** `visionMetalUID` is `<id>_<name>`, and is what the headset asks for.
- **The stall watchdog.** Snippet classes are named after their box id, so `BoxInterrupt` can read the copy's `watchdog` seconds for a
  stalled box. The interrupt itself goes to the thread, and lands in the right code.
- **Saved source blocks.** `sourceBackedBlockBox(id)` with no calling box takes the first open document that has the id.
