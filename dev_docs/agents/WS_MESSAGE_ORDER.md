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
| `Stop` | stopping a box | an earlier run of the box, 250 ms at most; withdraws a launch still waiting | later runs of the box |
| `After` | reading the document, or a request that takes long | every earlier `Box` and `Document` | nothing |
| `Control` | a control's value | every earlier `Control` and `Press` | every later one |
| `Press` | a button, or a review of text just typed | as `Control`, and every earlier `Box` and `Document` | as `Control` |
| `Drawing` | a stroke or drag on an editable drawing | earlier messages for that drawing | later ones |
| `Latest` | a value that replaces the last, such as a viewport | earlier messages of the same name | later ones |

A `set-rects` for several boxes takes a place in the lane of each. A frame for `rawHandlers` (the keyframe
editor, a spreadsheet, a three.js view, a headset's poses) is in order for the view that sent it, by its
`debug_uid`, or for its `channel` when it names no view. RemoteJS's frames have neither and never wait.

A name with no order is a reply the server asked for with `sendWithReply`, and is `Free`.

## When a handler hangs

A handler can block: an action that waits for a dead server, a box edit that builds a slow engine. The page must
get over that by itself.

- **Nobody waits for more than ten seconds of one handler's running time**, in its own lane or another. The
  messages behind it then go ahead, in their own order, and later ones do not wait for it at all. Time that a
  message spends waiting does not count, so an edit that is only queued behind a slow one is not passed by.
  Several handlers that hang one after the other cost ten seconds each.
- **The same limit holds for every order.** An earlier version let a box's own edits wait for good, because the
  older value would otherwise win. They go ahead too: when the late one returns, the newest value sent since is set
  again. That covers `set-string`, `set-rect`, `set-rects`, `agent-set-property` and the viewport. See below for
  what it cannot cover.
- **A stop and an interrupt get through.** An interrupt waits for nothing. A stop waits 250 ms at most. A launch
  that is still waiting when its stop arrives never starts, and its sender is told so; one that is in the middle of
  its handler is stopped again when the handler returns. A run that is only waiting (`execute-all`,
  `execute-fragment`) still runs after a stop, as it did before: it ends by itself.
- **A reply never waits.** A handler may block for an answer from its own page, and that answer is behind
  it on the socket. Anything a handler can wait for has to be `Free`.
- **A blocked handler blocks only its own thread.** Handlers run on `SocketThreads`: 256 threads for the lanes and
  256 for the rest, made as they are needed. They used to run on the network threads and on
  `Dispatchers.Default`, where one could stop a page, and as many as there are cores could stop all of them, since
  what is sent to a page goes through the same threads. Past 256 blocked at once, later messages wait for a thread.
- **A page that closes** has its messages finished before its document is detached: five seconds, then one
  more in which nothing waits for anything. What still has not run is dropped, and each one is logged.

What the lanes cannot do is undo a late effect. A hung handler is still running, and a JVM thread that is blocked
cannot be ended safely, so there is no button that claims to cancel it. When it returns:

- An action does whatever it was going to do, on top of what was done meanwhile. If it moves a box you have moved
  since, its position wins.
- A pen point lands after the points that passed it.
- A pasted passage is not set again, since pasting moves it.
- If the page has closed by then, the newer value is not set again either.

### What the user sees

One notification, in the page that sent the message:

> **Stalled** Action 'Tidy the sketch' on 'Sketch' has been running since 14:02:11 (12s ago). Field has stopped waiting for it, and later changes go ahead.

The time keeps counting. A page keeps its last four notifications, but this one stays, however many come after it,
until the handler returns or the page loses its connection. When the handler returns, the same notification changes to "… finished after 26 s. It may
have changed things you edited meanwhile."

It appears when the ten seconds are up *and* something was waiting. A long action that holds nobody up is not a
stall: whoever started it knows that it is running. Ten seconds is also when Field acts, so the notification never
describes something that has yet to happen. The usual slow things don't reach it: compiling a box and loading a
document hold no lane, and the first edit to a box, which builds its engine, holds up only that box.

The log (`server`) has a line when a message is passed, naming both, one when it returns, with how many went ahead,
and one for each message dropped.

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

The machine was shared with other builds (load average 30 to 170 before, 20 to 42 after), which makes these races
more likely than on a quiet one. "Before" is `a8a40219ea`; "after" is `1bbc2f1514`.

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
| `slow-edit-launch-stop`: an action of 0.6 s, a launch and its stop | 8 of 20 | 0 of 40 |
| `hung-action`: connect two boxes while an action hangs for 25 s | 2 of 3 | 0 of 6 |
| `phone-slider`: where a slider on the phone was let go | 9 of 200 | 0 of 200 |
| `phone-button`: a press on the phone before its release | 5 of 200 | 0 of 200 |

From sending a slider's value to its callback, `--latency --trials 600` at 120 values a second, two runs each, in
milliseconds:

| | median before | median after | 95th percentile before | 95th percentile after |
| --- | --- | --- | --- | --- |
| slider alone | 1.26, 0.78 | 1.29, 2.25 | 42.2, 3.4 | 37.7, 3.0 |
| with edits alongside | 1.07, 0.82 | 1.66, 1.91 | 40.9, 21.9 | 2.6, 2.7 |

The 95th percentile of a slider alone is anywhere from 3 to 42 ms, before and after alike. The medians after are up
to 1.5 ms higher. Old and new were measured hours apart on a loaded machine, so this neither shows nor rules out a
slowdown of that size.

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
