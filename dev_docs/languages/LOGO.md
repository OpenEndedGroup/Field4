# Logo box language: internal notes

User page: `public/docs/logo.md`. Code: `src/jvmMain/kotlin/afield/lang/logo/`. Written from the public
Berkeley Logo manual after https://hitogata.neocities.org/Logo (licence unstated: no code or prose copied).

- **Machine.** `LogoProcess.step` runs an explicit stack of frames, so a program can be paused between any two
  words: that is what lets a launched box draw at the turtle's speed, show its calls, and run several
  turtles. A list is parsed when it is run, because how far a procedure's inputs reach depends on the
  procedures defined then; the parse is cached until a procedure changes.
- **Tail calls** replace the caller's frame and keep its bindings, since scope is dynamic. The program
  panel counts them as "round N".
- **Time** is virtual, one clock for each process, and the process furthest behind goes next. Run and launch therefore
  draw the same picture on any machine.
- **Limits.** 20 million steps for a run, 10,000 calls deep, 10 ms of each frame, and drawing takes at most a third
  of the time.
- **Run and programs with no end** (`LogoRun`). Whether a program ends can't be known without running it, so the sheet and
  the variables are kept at 10 s of turtle time (or 20,000 points, or 2 million steps) and the program runs on. If it ends,
  all of it is shown; if the steps run out, the kept state is put back, with a note and no error. A stack over 1,000 calls
  deep at that point is reported as runaway recursion. `print` and `setboxprop` after the kept moment have already happened.
  Not told apart: a tail call with its stop rule forgotten, which is a program like `spiral`.
- **Minus** follows Berkeley: `"by - :most` subtracts, `"by -:most` is a word and then a negative number.
- **The panel** is one pixel to a unit of the sheet (400 by 300, or `setscreen`), its longer side between 200 and 600.
  It keeps that size when the view grows, so a drawing cannot push into the boxes around it.
- **Checks.** `LogoInterpreterTest`: closed figures return to within 1e-9 of home; the dragon (10 levels) and
  Koch curve (4) match `turtleDraw` point by point to 1e-3.
- **Two sliders** share one `controls` panel, redisplayed together, because a second `slider(...)` on a channel replaces the first.
  Their callbacks belong to the run's `RunScope`.
- Missing: files, workspaces, macros, keyboard input, flood fill.
