import afield.media.image.*

val girl = javax.imageio.ImageIO.read(java.io.File("public/docs/assets/holder_dither/vermeer_face.jpg")).toImg()
val square = Rect(-1.0, -1.0, 2.0, 2.0)

// how many copies further in you are after going once round the middle
var turns = 1.0
controlGroup("droste") { slider("turns", min = -1.0, max = 1.0, step = 1.0, initialValue = 1.0) { turns = it } }

loop {
    val lean = Complexd(1.0, turns * ln(0.25) / (2 * PI))
    val zoom = 0.25.pow((AnimationClock.nowSeconds() * 0.15) % 1.0)

    // where on the painting each place in the result comes from
    val back = complexMap { z ->
        val p = (z.ln() * lean).exp() * zoom
        // every copy is a quarter the size of the last, so step out to the one that covers this place
        val size = max(abs(p.re), abs(p.im))
        p / 0.25.pow(floor(ln(size) / ln(0.25)))
    }
    val picture = girl.through(
        back.reversed(),
        lies = square,
        window = square,
        outWidth = 560,
        outHeight = 560,
        border = Border.CLAMP,
    )
    showImg(picture, maxSide = 560)
}
