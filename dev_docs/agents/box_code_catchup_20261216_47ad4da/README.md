# Teaching-code catch-up from 47ad4da71b

The mailbox was empty. The pass pinned local main at
`47ad4da71b531eb657decb2e5c53d2cfeb780327`. The whole-range baseline was
`863485c4bd816a1ac079112f79224af3e258a70d`, with no newer whole-range trailer. The
inventory reported 16 covered paths, no revisits and 287 unreviewed paths.

I took the iframe round trip first because the previous pass had verified its edit and
deferred the recapture on battery. This run started on AC power. I paired the piano starting
place with its spreadsheet fence because both teach the same solver and both invite the
same edit. The live checks used scratch documents in the topic worktree.

## Iframe request

The displayed question had its own hard-coded operation. The output module now prints the
request object it sends, so an edit has one source. The page links the factory, binding
class and request method.

## Piano string

The old box checked for 220 Hz and always sent MIDI 57 to the piano. The sheet stays
editable and persistent. On rerun the box reads its solved frequency, tension and hanging
mass, then plays the nearest piano key. The sheet and starting-place label now describe a
tuning target that can change, and the page links the operations used to read and play it.

## Live results

- The original and revised iframe request both returned `inspect` with the box name. In
  the same revised box, `measure` appeared in both the request readout and the reply.
- At 220 Hz the old and new piano boxes both solved to 528.3809 N and produced identical
  four-second WAVs. Editing B7 to 440 Hz brought the tension to 2113.5235 N on rerun. The new
  recording had a strong 440 Hz component and nearly no energy at 220 Hz. In the page's
  sheet, lengthening the string to 0.7 m at that target raised the tension to 2694.1357 N.
- The other changed piano body uses the default `log10` import. Both versions reported
  −110.7, −25.2 and −26.5 dB for the three pedal settings. Setting the first take to pedal
  down made it match the second at −25.2 dB.
- The Boolean rhythm fence had two default-math-import changes. Both versions picked seed
  87 with a seven-step cycle and ten gated hits. The live renders matched pixel for pixel,
  and the retained figure shows the same grid. Targeting five steps instead picked seed
  154 with nine gated hits and a different drawing. The existing reference links cover
  the network and the attractor search.

The live scripts, JSON results and screenshots are in `build/teaching-code-review/` in
the topic worktree. The sheet probe had to reread the cells after Field replaced their
DOM nodes and allow for the solver's rounding. The longer-string result was checked
against the actual sheet after correcting the probe's expected value.

## Captures and remaining review

The docs runner reproduced the iframe reply in `assets/output_requests/round_trip.png` and
all eight spreadsheet rows in `assets/spreadsheets/string.png`. I kept these two screenshots
and restored the captures from unchanged spreadsheet examples. The publication refresh
replayed only `physical_piano` and captured 23 channels. Its string sheet readout shows
220.0 Hz and 528.4 N. The nearest-key audio check used the live Field starting place.

Field's import formatter and ktfmt ran on the selected sources, and the stricter
collection-literal check passed. The starting-place generator materialized 456 documents.
The piano sidecar matches its authored box, and the worksheet in the docs matches the
worksheet in that box. Explainer mirrors and the scraped completion fixtures matched.
The final site build passed the link gate across 2,424 pages. I checked both images,
all eight added API links and the piano publication readout in that build.

This bounded pass records four files, three with edits. It leaves 283 paths from the
pinned inventory open and keeps the whole-range baseline in place. The next pass can
start with the web address history and its capture transcript, or the changed graphics
and shader starting places that need live rendering.
