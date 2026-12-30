# Teaching-code catch-up, 30 December 2026

The mailbox was empty. The run pinned local `main` at
`0ef1d8ef8021bd4cd0706925ceb56f09d772fc40`. The ledger baseline remains
`863485c4bd816a1ac079112f79224af3e258a70d`. There was no newer whole-range
review trailer. The inventory showed 51 covered paths, one revisit and 450
unreviewed paths. This bounded pass takes the revisit first.

## What Field Is

The [tour](../../../public/docs/funFeatures.md) changed since blob `293ecfa3cd88`.
Its only new body was the Kotlin query in Where is Mars? The marbled alphabet
addition links to an existing image. The Mars video belongs to the separate
[lesson](../../../public/docs/explainer_mars.md), which gives the evening
observation time. The tour calls `Frames.oldStyle` at midnight at the start of
that Julian date. I kept the date and made the difference explicit so a reader
can reproduce the result without mistaking it for the evening reading.

The original print expression hid the calculation. The box now names
`longitude` and the text points to the [simulation reference](../../../public/docs/reference/simulation.md)
for both classes and methods. The position is Earth-centred and the longitude
uses the J2000 ecliptic. The adjacent video has its own capture in the lesson.
The tour query is a static fence with a printed result, so it needs no new
image, shader reload or starting place.

## Checks

Field's import formatter and ktfmt reported zero further changes.
The box idiom check with collection literals passed. In a scratch box on
automation port 9478, the backdoor ran the original, the revision, a date edit
and the restored revision in order. All four runs succeeded.

| Run | Printed longitude |
| --- | --- |
| Original, 4 March 1590 | 29.5° |
| Revised, 4 March 1590 | 29.5° |
| Revised, 14 March 1590 | 36.8° |
| Restored, 4 March 1590 | 29.5° |

## Connecting boxes

The [tour](../../../public/docs/tour_connecting_boxes.md) and
[Garden transcript](../transcripts/shared_kotlin_garden.yaml) now let Field
infer the type of `flower` from the constructor. The
[parent and child transcript](../transcripts/two_box_context.yaml) does the
same for the greeting in both the stored code and its execution copy.
The published sidecars match the authored examples. I kept these bodies
and the check in Garden view. The tour now tells readers to change both the
settings and the expected values, and links to `prop` and `markdown`.

The scratch replay shared `Flower` with the document and passed the view's
check for both versions. I inspected the real output panels in
`/tmp/mars-0ef-pink.png` and `/tmp/mars-0ef-blue.png`. The first read
“A pink flower with 5 petals”, matching the published
[figure](../../../public/docs/assets/tour_connecting_boxes/shared-flower.png).
The second read “A blue flower with 7 petals”. The other child printed
“child inherited: value from parent” and then “child inherited: new greeting”.
Both transcripts and the tour passed the import, ktfmt and idiom checks.

## Built site

The HTML-only build retained the existing captures. I compared the rendered
Mars fence with the tested source, checked the Garden edit instructions and
followed all six new links to their anchors. The link gate passed on 2,577
pages with the known 404 skip link exception. The separate source asset check
reported an absent `ai4img:2e830bad36f29af5.jpeg` in `document_on_disk.md`.
That reference predates this batch and remains open.

## Next pass

The ledger records all four reviewed blobs. The 447 unreviewed paths at the pinned
target remain open. Local main also gained Letters that dance after the pin.
The next inventory will see that new fence against this review. No whole-range
trailer is due.
