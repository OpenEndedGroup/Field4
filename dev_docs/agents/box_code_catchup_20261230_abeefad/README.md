# Teaching code, 30 December 2026

The mailbox was empty. Local main was pinned at `abeefadcdb0819f8af3e939154a95f2eb04deb1f`.
The baseline remains `863485c4bd816a1ac079112f79224af3e258a70d`. There was no
newer whole-range trailer. Starting inventory had 35 covered paths, zero revisits,
459 unreviewed, 124 prose-only and one deletion.

This bounded pass takes the 17 demo AGENTS.md files with changed shell fences.
They share two blobs. Each has two changed commands. The ledger names every
path. Seven other guide changes touch prose only. I grouped the commands because
one private Field session can exercise both versions without running the demos.
No Kotlin or shader body, starting place, publication or API example changed
in this batch. The next pass has 442 unreviewed paths, including flow_grain
resources and the frame_history_reprojection demo.

## Checks and follow-up

The launch and screenshot commands now specify --attach-existing. Previously
the default could start a private server outside the intended workspace.
The backdoor rejects absolute document names. Both run and launch read stored
code when value and file are omitted. I checked these paths in field_backdoor.py.

I used build/guide-check on port 9579 with document guide. The macro rejected
the display name Probe. With the UUID in BOX_ID it applied one launch and
printed 42. Editing 6 * 7 to 6 * 8 printed 48. Running again without a value
printed 48. The scratch session log is build/guide-result.log.

Follow-up for the shared demo guide template. A fresh Playwright invocation
with only screenshot-box reported no visible output after the earlier print.
The guide should show a run producing a display panel in the same invocation
before screenshot-box, and distinguish inline print output. I verified this
with display and the computed product. The inspected scratch capture at
/tmp/teaching-dec30-guide.png showed 48 in main. Keep the generated copies
together when revising the template.

The built-site link gate passed on 2,565 pages and 5,878 local targets. The
known 404 skip anchor remains. The builder warned about 49 untracked paths
in prose. It reused 2,481 captures and found no stale publications.
