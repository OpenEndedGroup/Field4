# The order of messages on `/ws`

Messages a page sends on `/ws` take effect in the order it sent them, wherever the order matters. Each
message name has a `MessageOrder` in
[`MessageOrder.kt`](../../src/jvmMain/kotlin/afield/app/server/MessageOrder.kt), and
[`EditLanes`](../../src/jvmMain/kotlin/afield/app/server/EditLanes.kt) keeps one socket's messages to it.
The order of every name is a column of the command table in
[`server_surface_inventory.md`](../server_surface_inventory.md#the-ws-command-surface).

## Adding a message

Add the name to `MESSAGE_ORDER` and the `order` cell to its row in the inventory;
`ServerSurfaceLedgerTest` fails until both are there. (Tried on 2026-12-23 with a handler named
`race-negative-control`: "these /ws commands have no order ... was:<[race-negative-control]>".) To choose, ask what goes wrong when the handler runs
before the message sent just ahead of it, or after the one sent just behind.

| order | what it is for | waits for | held up by it |
| --- | --- | --- | --- |
| `Free` | replies, acknowledgements, interrupt, requests that carry all they need | nothing | nothing |
| `Box` | a change to the boxes it names | earlier changes to those boxes, earlier `Document` | later changes to those boxes; `Document`, `Run`, `After`, `Press` |
| `Document` | a change to the graph, or to boxes it does not name | every earlier `Box`, `Run` and `Document` | every later `Box`, `Run`, `Document`, `After`, `Press` |
| `Run` | running a box, which may read any other box | every earlier `Box` and `Document`, earlier runs of the box | later runs and stops of the box, `Document` |
| `Stop` | stopping a box | an earlier run of the box, 250 ms at most | later runs of the box |
| `After` | reading the document, or a request that takes long | every earlier `Box` and `Document` | nothing |
| `Control` | a control's value | every earlier `Control` and `Press` | every later one |
| `Press` | a button, or a review of text just typed | as `Control`, and every earlier `Box` and `Document` | as `Control` |
| `Drawing` | a stroke or drag on an editable drawing | earlier messages for that drawing | later ones |
| `Latest` | a value that replaces the last, such as a viewport | earlier messages of the same name | later ones |

A `set-rects` for several boxes takes a place in the lane of each. A frame for `rawHandlers` (the keyframe
editor, a spreadsheet, a three.js view, a headset's poses) is in order for the view that sent it, by its
`debug_uid`, or for its `channel` when it names no view. RemoteJS's frames have neither and never wait.

A name with no order is a reply the server asked for with `sendWithReply`, and is `Free`.

## What keeps it from getting stuck

- **A reply never waits.** A handler may block for an answer from its own page, and that answer is behind
  it on the socket. Anything a handler can wait for has to be `Free`.
- **A handler that hangs holds up the others for ten seconds of its own running time.** Then they go ahead,
  one warning is logged on `server`, and later messages do not wait for it at all. Only a message in the
  same lane keeps waiting, because its older value would otherwise win. So a handler that waits for the
  Runloop belongs in `Document`, never in `Box`.
- **Handlers that take long hold nothing.** `After` messages run as children of the socket. Run and launch
  handlers only queue the run and return, so an endless box does not hold the lane.
- **A page that closes** has its messages finished before its document is detached: five seconds, then one
  more in which edits stop waiting for other lanes.

Handlers must do their work before they return, or put it on an ordered queue of its own
(`ControlCallbackLanes`, the launch queue). A `GlobalScope.launch` in a handler undoes the order: the pen
strokes had one, and lost points even at a pen's pace.

## Running lines

Order on the socket was not enough for `execute-fragment`. A run leaves the Runloop while it compiles, so the
second of two quick runs could evaluate first, and a line run just after the whole box always ran in
the engine that was about to be replaced. `KotlinExecution.inOrder` now runs a box's `execute-all` and
`execute-fragment` one at a time. A launch has its own queue and is not ordered against them.

## Measurements, 2026-12-23

`tools/ws_order_race.py` sends what a page sends together and reads which message won:

```bash
uv run --project . --group backdoor python tools/ws_order_race.py --port <a running Field's port>
```

The machine was shared with other builds (load average 30 to 170), which makes these races more likely than on a
quiet one. "Before" is `a8a40219ea`.

| scenario | wrong before | wrong after |
| --- | --- | --- |
| `frames`: the last of eight moves of a box | 92 of 200 | 0 of 200 |
| `mixed-frames`: moves of two boxes, then of one | 145 of 200 | 0 of 200 |
| `layers`: a box put on a layer and taken off | 0 of 200; 5 of 40 in another run | 0 of 200 |
| `layer-frames`: a move, then leaving the layer | 0 of 100 | 0 of 100 |
| `new-box-connect`: make a box and connect it | 17 of 40 | 0 of 40 |
| `connect-disconnect`: connect two boxes, then undo it | 102 of 200 | 0 of 200 |
| `strokes`: a pen stroke sent in one burst | 190 of 200 | 0 of 200 |
| `strokes-paced`: the same, a point every 8 ms | 1 of 100 | 0 of 100 |
| `runs-in-order`: two lines run one after the other | 23 of 50 | 0 of 100 |
| `run-then-line`: the whole box, then a line of it | 8 of 8 | 0 of 40 |
| `edit-then-run`: edit a property, then run | 0 of 100 | 0 of 100 |
| `launch-then-stop`: launch a box and stop it at once | 3 of 8; 8 of 40 | 0 of 40 |
| `phone-slider`: where a slider on the phone was let go | 9 of 200 | 0 of 200 |
| `phone-button`: a press on the phone before its release | 5 of 200 | 0 of 200 |

A slider is no slower. From sending a value to its callback, `--latency --trials 600` at 120 values a second,
two runs each, in milliseconds:

| | median before | median after | 95th percentile before | 95th percentile after |
| --- | --- | --- | --- | --- |
| slider alone | 1.26, 0.78 | 0.91, 0.63 | 42.2, 3.4 | 2.1, 0.9 |
| with edits alongside | 1.07, 0.82 | 1.18, 0.69 | 40.9, 21.9 | 4.8, 1.1 |

The 42 ms is a run of the old code, and the same code gave 3.4 ms a minute later, so it is the load of the moment.
Old and new were measured one after the other, not interleaved, so this shows no slowdown and does not prove a gain.

Of the 169 names, 116 depend on an order. Before, 11 had one (`set-string`, and ten names on one shared queue);
of the other 105, 48 change something or act on it and 57 only had to see the edits sent before them.

Two suspected races did not show. `edit-then-run` was never wrong: a run evaluates on the Runloop well
after the edit has landed, and it carries its own code. Leaving a layer just after a move (`layer-frames`)
was never wrong either. Both are ordered now all the same, since nothing but timing protected them.

## Two workarounds that stay

- The sequence number of `mojo-diagnostics` picks the newest check among all the tabs with the box open.
  Each tab has a socket of its own, and order holds within one socket.
- `VisionPoseStream` still drops a pose older than the one it has. One socket's poses now come in order, but a
  head that reconnects has two sockets for a moment.

## The other direction, and the other sockets

What the server sends to a page was already in order: `OrderedSessionSender` is one queue per socket, and
buffered outputs go through it too. `control-value-update` is the exception, by design: only the newest
value of a control is sent.

The controller page a phone opens has its own socket, `/controllers/ws`. It read its frames in order and then
launched each callback separately, so a slider could end on an older value. Its callbacks now go through
`ControlCallbackLanes`, as the canvas's do. The remaining sockets (`/drawingon/ws`, `/spatial-ink/ws`,
`/pty/{id}`, `/ws/webrtc-signaling` and the OSCQuery server's) handle each frame in the loop that reads it.
That was read in the source, not measured.
