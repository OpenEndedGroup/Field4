import afield.geometry.topology.vectorfield.*
import afield.media.image.*
import afield.simulation.flow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg", 3).resize(272, 320)

// the flow that runs along the contours of a picture's brightness, with the light on one side
val gap = 12
val places = (0..320 step gap).flatMap { y -> (0..272 step gap).map { x -> Eddy(x, y, radius = 3.2 * gap, speed = 0) } }
fun contours(picture: Img): Current {
    val along = VectorFieldTopology.gradientOf(picture.luma().gaussianBlur(5.0), rotate = true)
    val wanted =
        (2 until 320 step 4).flatMap { y ->
            (2 until 272 step 4).flatMap { x ->
                flowTargets(vec(x, y), vec(along.get(x, y, 0), along.get(x, y, 1)) * 1000)
            }
        }
    return fitCurrent(places, wanted, ridge = 1e-3)
}

// a brush stroke from each of these points, going where the flow goes, in the colour it starts on
val random = kotlin.random.Random(2)
fun strokes(from: Img, flow: Current, count: Int, wide: Double, long: Double) = count { _ ->
    val p = vec(random.nextDouble() * 271, random.nextDouble() * 319)
    val speed = flow.velocity(p).length().d
    flow.path(p, long / max(speed, 2.0)).apply {
        color = vec(
            from.sampleBilinear(p.x.d, p.y.d, 0),
            from.sampleBilinear(p.x.d, p.y.d, 1),
            from.sampleBilinear(p.x.d, p.y.d, 2),
            1,
        )
        thickness = wide * 3
    }
}

// 1 paints from her every time; at 0 there is only the last painting to go by, and she melts
var remember = 1.0
controlGroup {
    slider("remember her", min = 0.0, max = 1.0, initialValue = remember) { remember = it }
}

// paint her, look at the painting, and paint her again along what you see
frames {
    var last = girl
    while (frame()) {
        val painting = runInterruptible(Dispatchers.Default) {
            val from = last.overlay(girl, opacity = remember)
            val flow = contours(last)
            from.drawFLines(strokes(from, flow, 5000, 2.5, 15.0) + strokes(from, flow, 9000, 0.6, 3.0), scale = 3.0)
        }
        showImg(painting, maxSide = 900)
        // back to her own size, or every painting would need more eddies than the one before
        last = painting.resize(272, 320)
    }
}
