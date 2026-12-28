/*
The painting on the wall. This box holds an empty scene; the boxes beneath it draw into it, and
the shader in "room" includes it with #include "closures/garden".
*/
import afield.graphics.closures.*

prop<Closures2D>(garden)
garden = closures2DHere("garden")
