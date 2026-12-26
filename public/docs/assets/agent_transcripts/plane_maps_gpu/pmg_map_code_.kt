import afield.geometry.marbling.*
import afield.graphics.closures.*
import afield.graphics.vulkan.util.*

// The painting is 544 across and 640 down. The window shows this much of the plane around it.
prop<Vector4f>(shown) = vec(-40, -27, 624, 694)
prop<ShaderMap>(warp)

var pull = 34.0
var spacing = 60.0
var twist = 2.5
controlGroup("bath") {
    slider("pull", min = 0.0, max = 120.0, initialValue = pull) { pull = it }
    slider("spacing", min = 8.0, max = 200.0, initialValue = spacing) { spacing = it }
    slider("twist", min = -8.0, max = 8.0, initialValue = twist) { twist = it }
}

// what you do by hand, oldest first
var byHand: PlaneMap = Affine2D.IDENTITY

// Run once a frame. Shaders beneath this box get it from #include "maps/warp".
warp = mapHere("warp") {
    val seconds = renderer.frameCounter / 60.0
    val comb = Comb(vec(0, pull * sin(seconds * 0.8)), spacing)
    val swirl = Swirl(vec(405, 130), angle = twist * sin(seconds * 0.5), radius = 110.0)
    comb then swirl then byHand
}

// Drag to pull a stick through the paint. Right-click to drop ink.
fun place(at: Vec2) = vec(shown.x + at.x * shown.z, shown.y + at.y * shown.w)
val inks = [hexColor("#e4572e"), hexColor("#f2b134"), hexColor("#f6efdf"), hexColor("#2e86ab")]
var path = listOf<Vec2>()
var before = byHand
var drops = 0
val mouse = MouseEvents(renderer)
mouse.onDown("left", "bath") { e: MouseEvent ->
    before = byHand
    path = [place(e.uv)]
    DownResult.Keep
}
mouse.onDrag("left", "bath") { e ->
    path += place(e.uv)
    byHand = before then Stylus(path, radius = 22.0)
    true
}
mouse.onDown("right", "bath") { e: MouseEvent ->
    byHand = byHand then Drop(place(e.uv), radius = 30.0, inks[drops++ % inks.size])
    DownResult.Keep
}

loop {
    if (renderer.frameCounter % 30 == 0L) markdown("warp", "$warp")
}
