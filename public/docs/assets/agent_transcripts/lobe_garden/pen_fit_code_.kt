import afield.geometry.path.*

propUpDown<Map<String, List<Vec3>>>(strokes)
val fit = CurveFit(1.05, costs = CurveCosts(quadratic = 2.5))
propUpDown<Map<String, CurveLobes>>(gardens) = strokes.mapValues {
    val tree = it.value.fitCurveTree(fit)
    CurvePyramid(tree).lobes(minArea = 0.01)
}
