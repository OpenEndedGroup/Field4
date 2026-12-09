import afield.geometry.topology.flag.*

// G14a and G14a + edge 0-1, from Table 1 of arXiv:2611.37649 (CC BY 4.0).
val g = FlagExamples.g14a
val plus = FlagExamples.g14aPlus
val at = circleLayout(g, 100.0, 100.0, 80.0)
val black = Img(200, 200, 3, FloatArray(200 * 200 * 3))
showImgGrid(
    "G14a: Betti F2 ${g.homology(2)}, ${FlagReducer.candidates(g).size} deletions possible" to
        black.drawFLines(g.toFLines(at, pointSize = 7.0), scale = 2.0),
    "plus edge 0-1: ${FlagReducer.reduce(plus).steps.size} steps to a point" to
        black.drawFLines(
            plus.toFLines(at, highlight = plus.edgeLink(0, 1), mark = [0, 1], pointSize = 7.0),
            scale = 2.0,
        ),
    columns = 2,
    cellSide = 420,
)
