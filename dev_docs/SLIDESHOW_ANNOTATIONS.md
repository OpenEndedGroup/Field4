# Slideshow annotations and text animation

Authoring examples are in the annotations section of `public/docs/interactive_guides.md`. Builder
signatures and defaults belong on `annotate`, `annotateToLine`, and `note` in
`src/jvmMain/kotlin/afield/ui/slides/SlideShow.kt`. Rendering behavior is documented at the top of
`src/jsMain/kotlin/afield/app/client/slideshowSupport.kt`.

Implementation invariants:

- annotation `id` is the stable interpolation-state key; every line starts from the note overlay as
  a whole and targets either a box or Monaco line region;
- paths are clipped, resampled Dubins curves with a straight fallback and an arrow head;
- redraw follows note animation, editor visibility/property changes, scrolling, drag/resize, and
  overlay movement;
- changing/stopping a step clears both SVG nodes and stored interpolation paths;
- animated notes preserve markup and reveal text-node characters, with punctuation pauses.

`tools/run_ui_regressions.py --id slideshow-annotation-zoom` checks real DOM geometry after a pan and
at multiple zooms. Changes should also exercise Monaco visibility and target movement as applicable.
Styling examples and speculative future features do not belong in this developer contract.
