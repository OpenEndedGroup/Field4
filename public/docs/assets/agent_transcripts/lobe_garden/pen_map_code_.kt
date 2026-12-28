import afield.geometry.path.*
import afield.graphics.render.*

// A click on the patch chooses the very lobe we drew it from.
fun patches(book: CurveLobes, here: CurveLobe, pick: (CurveLobe) -> Unit): List<FLine> {
    val cuts = book.pyramid.cuts
    val coarse = cuts[here.depth].curve.toFLine()
    val fine = cuts[here.depth + 1].curve.toFLine()
    val project = Paper.fit(book.pyramid.tree.sourcePoints(), 30.0, 110.0, 525.0, 340.0)

    coarse.color = vec(1, 1, 1, 0.92)
    fine.color = vec(0.55, 0.83, 0.94, 0.95)
    val regions = book.levels[here.depth].sortedByDescending { abs(it.signedArea) }
    val shapes = regions.map { lobe ->
        lobe.outline().apply {
            filled = true
            color = if (lobe == here) vec(1, 0.72, 0.4, 0.65) else vec(0.6, 0.82, 0.92, 0.24)
            hoverColor = vec(1, 0.85, 0.58, 0.9)
            tooltip = "Lobe " + lobe.id
            onClick = { pick(lobe) }
        }
    }
    return (shapes + coarse + fine).map { it.transform(project) }
}

propUpDown<PatchMap>(patchMap) = PatchMap(::patches)
