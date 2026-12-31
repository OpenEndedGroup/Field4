import afield.geometry.topology.vectorfield.*
import afield.media.image.*
import afield.simulation.flow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg", 3).resize(272, 320)

// the flow that runs along the contours of her brightness, with the light on one side
val shade = girl.luma().gaussianBlur(5.0)
val along = VectorFieldTopology.gradientOf(shade, rotate = true)

val gap = 12
val places = (0..320 step gap).flatMap { y -> (0..272 step gap).map { x -> Eddy(x, y, radius = 3.2 * gap, speed = 0) } }
val wanted =
    (2 until 320 step 4).flatMap { y ->
        (2 until 272 step 4).flatMap { x -> flowTargets(vec(x, y), vec(along.get(x, y, 0), along.get(x, y, 1)) * 1000) }
    }
val flow = fitCurrent(places, wanted, ridge = 1e-3)
print("$flow, fastest ${flow.eddies.maxOf { abs(it.speed) }.f1}")

// a brush stroke from each of these points, going where the flow goes, in the colour it starts on
val random = kotlin.random.Random(2)
fun strokes(count: Int, wide: Double, long: Double) = count { _ ->
    val p = vec(random.nextDouble() * 271, random.nextDouble() * 319)
    // the 8 keeps the strokes short enough to hold her likeness; take it out and the brush runs away with her
    val speed = flow.velocity(p).length().d * 8
    flow.path(p, long / max(speed, 2.0)).apply {
        color = vec(
            girl.sampleBilinear(p.x.d, p.y.d, 0),
            girl.sampleBilinear(p.x.d, p.y.d, 1),
            girl.sampleBilinear(p.x.d, p.y.d, 2),
            1,
        )
        thickness = wide * 4
    }
}

// painted over the picture itself, broad strokes first, while Field gets on with everything else
go {
    val painting = runInterruptible(Dispatchers.Default) {
        girl.drawFLines(strokes(5000, 4.5, 26.0) + strokes(9000, 1.6, 15.0), scale = 4.0)
    }
    showImg(painting, maxSide = 900)
}
