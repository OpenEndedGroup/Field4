val count = 500_000
val width = 640
val height = 480
val points = mojoBuffer("thomas", count * 4)
val picture = mojoBuffer("thomas picture", width * height)
val mover = mojo("thomas")
var angle = 0.0

// The Mojo box moves the points; this one asks it for a picture of them.
loop {
    angle += 0.01
    mover["splat"](points, count, picture, width, height, angle)
    showImg(Img(width, height, 1, picture.toFloatArray()).colormap("magma", 0f, 3f))
}
