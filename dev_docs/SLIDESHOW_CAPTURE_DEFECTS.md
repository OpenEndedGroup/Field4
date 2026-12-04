# Slideshow capture defects: 2026 review

The 2026-09-24 review found three misleading figures on
[`interactive_guides.md`](../public/docs/interactive_guides.md): a note captured during its reveal,
empty template values, and literal backslashes before quotes in a raw-string example. On
2026-10-29, source and committed figures were checked again: all three were fixed. A later attempted
recapture failed before reaching the page, so it was not evidence of a successful run.

At that review there was no automated guard proving an animated note had finished revealing before
capture. Check the current runner before treating that as an open defect. Inspect captures themselves;
a passing execution alone does not establish that the figure is complete.

The original report, dated findings and fix evidence remain in Git:

```sh
git show 369df6e11bf3:dev_docs/SLIDESHOW_CAPTURE_DEFECTS.md
```
