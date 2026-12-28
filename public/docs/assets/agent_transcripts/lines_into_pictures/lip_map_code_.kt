import afield.geometry.marbling.*
import afield.graphics.closures.*
import afield.graphics.vulkan.util.*
import afield.media.image.*

// The picture is 384 across and 452 down, and the window shows a little more than that.
prop<Vector4f>(shown) = vec(-12, -14, 408, 480)
prop<ShaderMap>(into)

fun face(name: String) = imgFromFile("public/docs/assets/holder_dither/$name.jpg").toLinear()

// From an even sheet of light to each face. This takes a few seconds.
val girl = transportDensity(face("vermeer_face").resize(384, 452))
val lincoln = transportDensity(face("lincoln").resize(384, 518).crop(0, 40, 384, 452))

var hold = false
var part = 1.0
var comb = 0.0
controlGroup("map") {
    checkbox("hold", initialValue = hold) { hold = it }
    slider("part", min = 0.0, max = 1.0, initialValue = part) { part = it }
    slider("comb", min = 0.0, max = 40.0, initialValue = comb) { comb = it }
}

// what you do by hand, oldest first
var byHand = listOf<Stylus>()

into = mapHere("into") {
    // ten seconds each: out to the picture, wait there, and back
    val seconds = renderer.frameCounter / 60.0
    val turn = (seconds / 10.0) % 2.0
    val along = turn % 1.0
    val rise = (1.6 * sin(PI * along)).coerceIn(0.0, 1.0)
    val t = if (hold) part else rise * rise * (3 - 2 * rise)
    val picture = if (turn < 1.0) girl else lincoln
    var map = picture.partWay(t) then Comb(vec(0, comb), spacing = 48.0)
    for (s in byHand) map = map then s
    map
}

// Drag to pull a stick through the lines. Right-click takes the last one back.
fun place(at: Vec2) = vec(shown.x + at.x * shown.z, shown.y + at.y * shown.w)
var path = listOf<Vec2>()
var before = byHand
val mouse = MouseEvents(renderer)
mouse.onDown("left", "stick") { e: MouseEvent ->
    before = byHand
    path = [place(e.uv)]
    DownResult.Keep
}
mouse.onDrag("left", "stick") { e ->
    path += place(e.uv)
    byHand = before + Stylus(path, radius = 16.0)
    true
}
mouse.onDown("right", "stick") { e: MouseEvent ->
    byHand = byHand.dropLast(1)
    DownResult.Keep
}

loop {
    if (renderer.frameCounter % 30 == 0L) markdown("into", "$into")
}
