/*
The GLSL behind `#include "closures/painting"`. Field writes it from the closures. The strokes share four
shapes and four shades, and "canvas" calls them through `painting_shape` and `painting_shade`. Change a
lambda in "sky" or "wheat", run that box, and read what it became here.
*/
var shown = ""

loop {
    val glsl = painting.glsl()
    if (glsl != shown) {
        val listing = "<pre>${highlightSyntax(glsl)}</pre>"
        display("GLSL", "<div style='width:900px;height:560px;overflow:auto'>$listing</div>")
        displayOpen("GLSL")
    }
    shown = glsl
}
