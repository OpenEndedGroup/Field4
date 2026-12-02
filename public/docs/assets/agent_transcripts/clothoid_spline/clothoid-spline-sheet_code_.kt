/*
Cells hold points and drawings. Column A is four points; B1 and B2 are splines through
them, drawn in their cells; C reads their widths. Edit a point and both curves follow.
B4 reads box 1's knots by name, and B5 is a clothoid through those.
*/
sheet(height = 520) {
    rows = 5
    cols = 3
    columnWidth("A", 130)
    columnWidth("B", 220)
    columnWidth("C", 130)
    rowHeight(1, 120)
    rowHeight(2, 120)
    rowHeight(5, 120)
    formula("A1", "vec(0.0, 0.0)")
    formula("A2", "vec(100.0, 60.0)")
    formula("A3", "vec(200.0, -20.0)")
    formula("A4", "vec(300.0, 50.0)")
    formula("B1", "clothoidSplineFrom(listOf(A1.v2, A2.v2, A3.v2, A4.v2))")
    formula("C1", "B1.width")
    formula("B2", "cubicSplineFrom(listOf(A1.v2, A2.v2, A3.v2, A4.v2))")
    formula("C2", "B2.width")
    formula("B4", "box(\"1 - Clothoid vs cubic, with combs\")[\"knots\"]")
    formula("C4", "count(B4)")
    formula("B5", "clothoidSplineFrom(B4.raw as List<Vec2>)")
    formula("C5", "B5.width")
}

// The box takes the curves back out of the sheet and draws them together.
val clothoid = sheetCellValue("B1") as FLine
val cubic = sheetCellValue("B2") as FLine
lines(
    cubic.apply {
        thickness = 2.0
        color = vec(1.0, 0.7, 0.3, 1.0)
    },
    clothoid.apply {
        thickness = 2.0
        color = vec(0.5, 0.8, 1.0, 1.0)
    },
    w = 420.0,
    h = 200.0,
    fitToSize = true,
)
check(sheetCellValue("B5") is FLine) { "B5 should be a spline through box 1's knots: ${sheetCell("B5")}" }
check(kotlin.math.abs(sheetCell("B1").width.d - 300.0) < 1.0) { "the clothoid should span the points' 300 across" }
