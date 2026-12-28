// Everything is in this box's fragment property. Open it, press F1 and choose Toggle Live Line Heat.
var steps = 45
var turning = 0.05
controlGroup("walk") {
    slider("steps", min = 10.0, max = 200.0, initialValue = steps.toDouble()) { steps = it.toInt() }
    slider("turning", min = 0.0, max = 0.5, initialValue = turning) { turning = it }
}

val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val view = fullscreenTriangle(module)
var angle = 2.5
view.angle = { angle.toFloat() }
view.aspect = {
    val size = renderer.swapChain.swapChainExtent
    size.width().toFloat() / size.height()
}
view.steps = { steps }
module += "view" to view
renderer += "stones" to module

loop { angle += turning / 60.0 }
