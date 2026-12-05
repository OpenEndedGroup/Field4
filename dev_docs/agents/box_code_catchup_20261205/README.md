# Teaching-code catch-up, 5 December 2026

The ledger baseline was `863485c4bd816a1ac079112f79224af3e258a70d`. This pass pinned
local `main` at `306291cbd1f18b77288f794fd7418474f16ee15f`. The mailbox was empty, no later
whole-range review trailer was present, and coverage listed two covered paths, zero to
revisit and 129 unreviewed. This batch follows the actor tutorial through all three of the
starting places it names. Reviewing them together kept the examples and API references in sync.

## Review

- **Ring and relays.** `laps` used to set the census and chart length while each relay stopped
  at hop 10. Ring now publishes the hop limit as an inherited `Int`. The chart starts its path
  with `breakNext()` and tightens row spacing when more hops have to fit. Re-running Ring
  creates a fresh hop list and still tells each relay to reset its count. The five relay
  boxes share one authored YAML body.
- **Hive, Comb and Bee.** Hive's String handler and Comb's Int handler already showed how
  handlers are selected up the graph. Bee now names the two messages at the top, and its
  checks follow the chosen number and question.
- **Glider and sender.** The glider's time appears at the top as `glideSeconds`. Its position
  and target are both vectors. The sender lists the four destinations before it sends and
  reports actual frame counts, so the readout stays accurate when the duration changes.
- **Actors on the docs page.** The two changed fences now show the same eased movement and
  redraw schedule as the starting place. The sender uses the actual name of the glider box
  and names its destination. The page links to `MessageScope` and the individual message and
  frame methods. The short vector-length handler was unchanged from the baseline.

## Live verification

A scratch workspace in the topic worktree ran the original and revised transcripts in Field
with JVM Playwright. Both Ring defaults finished with 10 hops, two per relay, and identical
chart markup. With `laps = 3`, only Ring needed a rerun. The chart showed all 15 hops and the
census counted three per relay. Bee's defaults still returned 42 and the original question.
Changing its inputs to `37` and `"which flowers are open?"` returned 74 and Hive's reply to the
new question.

The glider's two default replays produced identical final drawings at `(60, 190)`. With a
`0.25` second glide and a final destination of `(340, 100)`, the four replies reported
202, 194, 165 and 217 frames, down from 460, 526, 528 and 535 in the revised default run.
A separate scratch replay compiled both published glide fences with the starting place's drawing
setup. The sender drew the disc at `(540, 60)` and then at `(340, 100)` after an edit. Its final
output matched the starting place at that point. The screenshots and JSON receipts are in
`build/teaching-code-review/` in the topic worktree.

## Published outputs

The starting-place generator rewrote the three affected bundles. All 22 code sidecars in those
bundles match the authored transcript bodies. The completion harvest refreshed the affected
manifest rows and the six inherited-property preambles for Ring and the relays. The scraped
completion fixture file and explainer mirrors already matched. Field's import formatter and
ktfmt checked the selected Kotlin, and the collection-literal and box-idiom checks passed.

The named publication replays captured 7 channels for `actor_relay`, 4 for `box_graph_demo`
and 5 for `frames_lifecycle`, with no capture warnings. The published panels show Ring's chart
and census, Bee's two default replies, and the glider's drawing and frame counts.

The page's old message-passing film showed a different example. The docs runner now records
Ring's output panels directly from the authored replay. The four-second film shows the chart
filling and holds on the final census. The UI-drive attempt held the actor mailbox pump until
the drive ended. The box recorder runs on frame boundaries and gives message delivery time to
finish.

The built site included the recaptured MP4 and all seven actor API links. Its link gate passed
across 2,380 pages, including the source mirror. All 5,281 distinct local targets resolved.

## Deferred review

This pass records four reviewed paths and keeps the existing baseline. The pinned inventory has
125 unreviewed paths after this batch, including the spreadsheet and geometry examples, Text One,
and the GPU lessons and capture drivers. Those examples and their hardware checks remain open.
