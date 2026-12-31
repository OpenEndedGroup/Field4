# implicit_painting printmaking: slow, not stuck

Journal item C1230-4a said the `printmaking` box (`dev_docs/agents/transcripts/implicit_painting.yaml`)
stayed inside native `wbrushStroke` and never showed its print. Measured 2026-12-31 (Apple silicon,
10 cores, built with `./gradlew buildPaintNative`; the paint library is not built by a plain run):

| Machine | Launch to `impression` output |
| --- | --- |
| quiet (load about 5) | 22 to 26 s; a second launch while the first runs also finishes |
| load average 51 plus ten busy loops | 129 s |
| load about 30 | 48 s |

Single `wash` strokes cost 0.2 to 1.3 s on a 630 px sheet (31 strokes in the box), whatever the path:
a one-point line, 94 tiny segments and one 1000 mm segment all return. So the native call is
CPU-bound and finite; a replay on a busy host that gives up at 75 s looks like a hang, and a thread
dump of it shows `wbrushStroke` because that is where the time goes.

What changed: the box reports "stroke n of N" on a `status` channel (cleared at the end, so the
`impression` channel the docs capture waits for stays the print) and ends with a timeout error after
300 s instead of seeming stuck. The print was looked at: three colours with sumi lines, not blank.

Not reproduced: C1230-1b (`run --value` then `launch` of a shader box left undrawn). The
traditional-triangle box, run with `--value` and then launched under a renderer parent, drew its
triangle (native screenshot). If it recurs, the box probably had a `frames`/compute stage; try that.
