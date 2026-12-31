// Follow the flow both ways, averaging quantities before resolving the wash.
var reach = 0.28
var strength = 0.86
var body = 1.7
var mixing = 1.0
var ground = 0.0
controlGroup("watercolor") {
    slider("reach", 0.0, 0.9, step = 0.01, initialValue = reach) { reach = it }
    slider("filter", 0.0, 1.0, step = 0.01, initialValue = strength) { strength = it }
    slider("paint", 0.0, 6.0, step = 0.05, initialValue = body) { body = it }
    slider("mix", 0.0, 1.0, step = 0.01, initialValue = mixing) { mixing = it }
    slider("black", 0.0, 1.0, step = 0.01, initialValue = ground) { ground = it }
}

prop<RenderToTexture>(sourcePaint) = loads
prop(splitView) = BooleanArray(1)
val washPass = moduleHere {
    primitiveType = triangles
    depthTest = false
    depthWrite = false
    blend = false
}
val sheet = Mesh()
washPass += "sheet" to sheet
renderer += "wash" to washPass
sheet.compare = { if (splitView[0]) 1f else 0f }
sheet.wind = { wind }
sheet.reach = { reach.f }
sheet.strength = { strength.f }
sheet.body = { body.f }
sheet.mixing = { mixing.f }
sheet.ground = { ground.f }
sheet.aspectRatio = { window.width / window.height.toFloat() }
sheet.set(3, 0) {}
