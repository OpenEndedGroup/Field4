# Notation: Field's Kotlin ↔ Excalidraw interface

Status (2026-10-19): renewed — see "Parity, 2026-10-19" at the end. Earlier (2026-09-29): parts 1 (scene API, reactions, anchoring, selection) and 1b (reading by
intersection) are implemented and tested; live Kotlin/JS scripts (part 3) are not yet built. The drawing
layer itself (Alt+D, camera, persistence) is described in `DRAWING_LAYER_HANDOFF.md`; this page is
about making that drawing *mean* something to code, in both directions.

## The idea

One scene — the root box's `drawing` property, a complete `.excalidraw` document — is read and
written from three places that run at three different speeds:

| Layer | Runs | Direction | For |
| --- | --- | --- | --- |
| **Scene API** (`afield.ui.notation.notation`) | JVM, in box code | read + write | querying what was drawn, drawing from code, relating marks to boxes |
| **Reactions** (`onChange`, `onStroke`) | JVM, when the scene changes | drawing → code | treating a gesture, an arrow, a scribble as input |
| **Live scripts** (`// {{ notation }}` Kotlin/JS), proposed | in the page, every frame | both, locally | planned animation, hit-testing and custom tools |

And one structural service underneath all three:

| **Anchoring** | JVM, when boxes move | boxes → drawing | marks and arrow endpoints that follow the boxes they annotate |

A mark is any Excalidraw element. Hand-drawn marks and code-written marks live in the same scene
and are the same kind of thing; the difference is only *ownership*.

## 1. Scene API — `notation`

In box code `notation` is the document's scene as seen from this box (the box is the implicit
receiver, so it is just `notation`).

Reading:

```kotlin
notation.marks                  // every live mark, in z order
notation.strokes                // freedraw marks;  .arrows .texts .shapes .frames likewise
notation["id"]                  // by Excalidraw id
notation.named("tempo")         // by label: its own text, the text bound to it, or a code-given name
notation.over(thisBox)          // marks whose centre lies on a box
notation.arrowsFrom(thisBox)    // arrows starting on a box; arrowsTo likewise
notation.selected               // what is selected in the drawing layer right now

mark.kind  mark.bounds  mark.center  mark.points  mark.angle
mark.stroke  mark.fill  mark.text  mark.label  mark.owner
mark.box                        // the box under the mark, if any
arrow.fromBox  arrow.toBox       // the boxes an arrow's ends are on
mark.toFLine()                  // world-space geometry, for anything FLine can do
```

Writing — marks a box writes are *owned* by it, and re-running the box replaces them, the way
`display("channel", …)` replaces a channel:

```kotlin
notation {
    rect(100, 100, 200, 80, stroke = "#e03131")
    text("peak here", 110, 70)
    arrow(from = thisBox, to = otherBox)        // ends anchored: they follow both boxes
    stroke(someFLine, width = 2)
}
notation("overlay") { … }                       // a second, independently replaced set
notation.clear()                                // remove this box's marks
notation.edit(mark) { stroke = "#2f9e44"; text = "done" }   // any mark, including hand-drawn
notation.delete(mark)
```

Owned marks carry `customData.fieldOwner` (box uid) and `fieldKey`, and deterministic ids, so a
re-run *updates* them (Excalidraw sees a version bump) rather than flickering through a delete.

## 1b. Reading by intersection

Notation is interrogated by cutting it: a vertical line is an instant, a horizontal line a pitch.
That asks for four things beyond querying marks, and the API has each:

**A space.** "Time" and "pitch" exist only once a region is declared as a score and its axes are
mapped. The region can be a frame, a box (the box *is* the score, and moving it moves the score),
or a rect; y ranges can run downward so pitch is high at the top:

```kotlin
val score = notation.space("score", x = 0.0..8.0, y = 84.0..48.0)   // 8 beats, MIDI 84 at the top
```

**Cuts that return hits, not marks.** Different marks answer a cut differently. An open stroke gives
one hit per crossing (a line that doubles back is two voices at once). A closed shape or a text gives
a *span*, the stretch of the cut inside it (a piano-roll rectangle covers a pitch range):

```kotlin
score.vertical(2.0)        // what sounds at beat 2: List<Hit>, sorted by pitch
score.horizontal(66.0)     // when anything passes F#4: the hits' values are beats
notation.vertical(x)       // the same on the raw canvas, in world units
notation.intersect(a, b)   // a cut along any segment, ordered along it
notation.intersect(fline)  // a cut along any FLine
mark.yAt(x) / mark.xAt(y)  // one mark, all its crossings
```

**Detail at the hit.** `value` is the position (pitch), `span` the range for closed marks, `along`
is how far through the mark's own path the crossing is (0..1), `slope` the rate of change in the
space's units (semitones per beat, so a glissando's speed), and `pressure` the pen pressure there
(Excalidraw records it for pen strokes, so it can become dynamics). The mark itself carries colour,
label and owner.

**Events, not just snapshots.** A playhead needs what began and ended in an interval, or it misses
short notes between frames:

```kotlin
score.events               // every mark as start/end/value/endValue/range, sorted by start
score.between(t0, t1)      // what a playhead moving t0 → t1 has just reached
score.sounding(t)          // what is held at t
```

Each mark is flattened once per scene revision into world-space polylines, **with its rotation
applied**, and cached by content, so a cut every frame only walks segments. Marks count as in a
space if they overlap it; hits and spans outside it are clipped away.

Verified live (2026-09-29) on a hand-drawn pen stroke across a code-drawn frame: a cut at beat 4
of a stroke from (120, 450) to (880, 150) in an 800×400 score mapped to 0..8 × 84..48 read pitch
66.00, slope 3.6 semitones/beat, pressure 0.60 on a 0.3→0.9 pen ramp; the rectangle note read beats
2..3 at 64.2..66.0.

!!! note "Colours from code and the dark theme"
    Excalidraw's dark theme draws the whole canvas through `invert(93%) hue-rotate(180deg)`, so a
    colour given from code is shown transformed: `#ffd43b` (yellow) appears dark brown. Pick
    colours from Excalidraw's own palette, which is designed for the round trip.

## 2. Reactions

```kotlin
notation.onChange { edit -> … }         // any change; edit.added / edit.updated / edit.removed
notation.onStroke { stroke -> … }       // a freedraw stroke was finished
notation.onArrow { arrow -> … }         // an arrow was drawn or re-ended
notation.onText { text -> … }           // a text was typed or edited
```

Handlers are per box and per key: re-running the box replaces them, stopping it removes them. They
run in the box's context, after the client's debounce, on the server — so they see the merged
scene every client agrees on.

## 3. Proposed live scripts — Kotlin compiled to JavaScript beside Excalidraw

This section describes a proposed notation profile, not an available box API. The 2026-10-19
parity check below found it unimplemented; check the runtime before treating that historical result
as current.

A `kotlinjs` box whose first line is `// {{ notation }}` compiles against the notation surface and
is shipped to every Field page showing the document, where it runs next to Excalidraw's API:

```kotlin
// {{ notation }}
val sun = create(ellipse(0.0, 0.0, 40.0, 40.0, fill = "#ffd43b"))   // ephemeral: never saved
onFrame { t -> move(sun, 300 + 120 * cos(t), 200 + 120 * sin(t)) }
onPointer { p -> if (p.down) println("pressed at ${p.x}, ${p.y}") }
```

Marks a script creates are **ephemeral** — local to the page, never persisted, removed when the
script stops — so a 60 fps animation does not stream through the server. Edits a script makes to
persistent marks are ordinary edits and are saved. Stop disposes every frame loop, handler and
ephemeral mark the script registered. Compile errors land on the box at the author's line, as for
every Kotlin/JS box.

This reuses the existing Kotlin/JS machinery end to end (`KotlinToJsCompiler`, head profiles,
diagnostics, completion); the notation profile only supplies a surface and a transport whose
"head" is Field's own page.

## 4. Anchoring

A mark can be anchored to a box: `customData.fieldAnchor = {box, dx, dy}`. An arrow's ends can be
anchored separately: `fieldStart` / `fieldEnd = {box, u, v}` (position within the box's frame,
0..1). When a box's frame changes the server recomputes anchored marks from those — absolute, so
applying it twice is harmless — and the drawing follows the box.

- Arrows drawn by hand whose ends land on boxes are anchored automatically.
- **Anchor Drawing to Boxes** (palette) anchors selected marks to the box under each.
- `arrow(from = box, to = box)` and `mark.anchorTo(box)` do it from code.

## 4b. Gravity — `notation.gravity()`

`DrawingGravity.kt`. `DrawingPhysics` is pure: it reads a `NotationScene` plus the frames of boxes the
scene's arrows are anchored to, builds a `Dyn4jScene` for the marks and a `SimdVerletDyn4jBridge` for the ropes
(100 drawing units per metre, gravity +y, origin at the drawing's centre because particles are float32), and
`applyTo(scene)` writes `x`, `y`, `angle` back (bound text is carried by its container's displacement
and rotation). `sync(scene)` drops what was deleted and adds what was drawn. `DrawingGravity` drives it from a
box's returned `loop {}`; `Notation.freeze/restore/pin/tension` act on the session's current one. Coverage:
`DrawingGravityTest`.

- Element pose = displacement of the element's *bounding-box centre* (tracked as a body-local point,
  since that is what Excalidraw rotates about), not of the body's centre of mass.
- A rope is a `Strand` along the drawn path, tied at both ends, with `keepLength` so that a load cannot stretch it.
  Its rest length is a little short, to cancel its stretch under its own weight. An arrow bound to something, and
  an open pen stroke whose two ends lie on different marks, are ropes.
- A rope collides with every mark except the ones it is tied to and the ones it was drawn across; ropes ignore
  each other. Two marks joined by a rope collide (they used to pass through one another).
- Written back as two points when it is within 0.75 units of straight, else as a smooth arrow with a point about
  every 25 units; a pen stroke keeps all its nodes. Excalidraw binds an arrow a gap short of the target's bounding
  box, which is empty space beside a diamond or ellipse, so each bound end is moved onto the body first.
  `NotationAnchors` leaves ropes alone while they fall (`falling`), and otherwise aims a bent arrow at its bends.
- A rope's nodes are heavy (1/60 of the mark it holds, or 1/15 of the heaviest mark for a rope between two fixed ones).
  Lighter does not work at this step: between posts, 1/60 stretched the demo's hammock 16% and 1/150 40%; over a peg,
  1/200 let the peg through and the marks fell off. It is only their inertia that is needed, so as soon as a rope carries
  something (its limit pulls, or a mark pushes on it) `lighten` takes its weight away over a twentieth of a second. An
  empty rope keeps its weight, and so sags at the usual speed. `tension` leaves out whatever weight is left: an empty
  hammock reads 0, a loaded one its load, and `breakAt` goes by that.
- Steps are 1/240 s (1/120 with no ropes); Verlet needs them equal, so time left over is carried. Linear damping
  is 0.2 a second (it was 0.05): enough that a hung drawing comes to rest.
- Once nothing has moved a quarter of a unit in a second, `isSettled` stops the stepping and the writes until the
  scene is changed by someone else.
- Cost of a step, CPU per 60 Hz frame while falling: 1.7 ms for 80 loose marks, 20 hung ones and 20 ropes
  (0.7 ms when ropes were joints). Three quarters of it is dyn4j.
- Rate: a root-property write reaches clients on the server's 500 ms resync sweep, so each write
  calls `doResync()` itself (in a headless page: 6 scene updates in 3 s before, 72 after). Each write
  ships the whole scene JSON; `every =` thins writes; the default is 1 + marks/150.
- Boxes hang with fixed rotation (a `frame` has no angle); the box running `gravity()` does not fall.
- A box dragged by hand goes where the hand puts it, whether the drawing is moving or has settled, and so does the box
  running `gravity()`. `DrawingGravity.run` sees a frame that is not the one it last wrote and calls `moveBox`, which
  wakes the drawing and holds the box for 0.2 s, longer than the gap between two moves of a drag. Then it falls or swings
  from there, even if the mouse button is still down: the server is not told of a release. Taken further than its
  arrow reaches, it comes back within reach when let go (or the arrow snaps, with `breakAt`). Stop still puts it back
  where it was before the fall. Marks are different: one moved by hand goes back to where the physics has it.
- The arrows between boxes are ropes like any others, so while it runs the physics draws them, not `NotationAnchors`.

## Consistency

The server holds the authoritative scene. Every incoming client scene is *merged* into it by
element version (Excalidraw's own rule: higher `version` wins, ties by `versionNonce`), so a code
write and a hand edit arriving together both survive. Server writes bump versions the same way.

## Build order

1. Scene model, read API, server merge, write API with ownership. Unit tests.
2. Reactions.
3. Anchoring (server recompute on frame change; auto-anchor arrows; palette command).
4. Selection sync (client → server, not persisted).
5. Live scripts: page runtime + notation profile + transport.
6. Demo document, docs, handoff.

## Parity, 2026-10-19

Every API on this page was run live through the backdoor (port 9561, headless Playwright page
attached) by the `audit` box of `dev_docs/agents/transcripts/notation_elements.yaml`; reactions
were driven by its `hand` box, which sends a scene over the page's real `notation-scene` message.

| API | State | Note |
| --- | --- | --- |
| `marks` `strokes` `arrows` `lines` `texts` `shapes` `frames` `mine` | works | |
| `notation["id"]`, `named`, `over(box)`, `arrowsFrom/To`, `fromBox/toBox`, `selected` | works | |
| `mark.kind/bounds/points/pressures/stroke/owner`, `toFLine`, `yAt`, `xAt` | works | |
| `vertical` `horizontal` `intersect(a, b)` (world) | works | |
| `space(name / box / rect)`, `space.vertical/events/between/sounding` | works | |
| `space.marks` excluding the defining mark | **was broken** (N0929-4), fixed | matched by bounds: a note with the frame's bounds was dropped, the frame read as a note. Now by id. `NotationIntersectionTest.aSpaceExcludesItsDefiningMarkByIdNotByBounds`, red before |
| `space(mark)` | **added** | |
| `notation { }` builders: rect ellipse diamond text line stroke arrow frame | works | |
| `frame(...) { }` contents (frameId), `group { }` (groupIds), `fillStyle`, `opacity` per shape | **added** | `mark.groups`, `notation.grouped(m)`; tests in `NotationTest` |
| `edit` (incl. new `roughness` `strokeStyle` `dashed` `fillStyle`), `delete`, `anchor`, `unanchor`, `clear(key)` | works | |
| `mark.anchorTo(box)` | **was missing** (documented above, never written), added | |
| `onStroke` `onArrow` `onText` `onChange` | works | fire only for client (human) scenes, never for code writes — by design |
| `onNotation` (named in the table at the top) | **missing** | the API is `onChange`; the name above is stale |
| Part 3, live `// {{ notation }}` Kotlin/JS scripts | **missing** | still unbuilt |

Open finding: in the live page a solid-filled rectangle exactly the size of a frame, drawn first
inside it, hid the notes drawn after it (they were present in the scene and read correctly).
Not diagnosed; possibly Excalidraw's frame-clip rendering order. The demo no longer draws one.
