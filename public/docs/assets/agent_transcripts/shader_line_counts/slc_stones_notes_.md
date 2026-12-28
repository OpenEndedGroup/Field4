Launch the renderer, then this box. Open the fragment property, press F1 and choose Toggle Live Line Heat. The
number after each line is how many times one frame reaches it.

Three lines to look at.

The grey one is a mistake. Two lintels should be missing from the ring and only one is: `gap == FALLEN` never
happens, because atan runs from -pi to pi and so numbers the gaps from -5 to 4. Change FALLEN to -3.0.

`return t; // inside a stone` should never run, and does for a hundred pixels or so. Put the cursor on it, press
F1 and choose Light the Pixels That Reach This Line. They are along the waterline, where the first step of a
reflected ray, 0.03, is already inside the stone it stands beside.

`return GAVE_UP` is a ray that ran out of steps. Light its pixels and move the steps slider.
