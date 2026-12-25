import afield.geometry.marbling.*

// Drops of ink on a bath, and one swirl that winds up and unwinds.
val frames =
    30 { i ->
        marbling(320, 200, paper = hexColor("#f6ecd9")) {
                sprinkle(40, radius = 18, colors = [hexColor("#12372f")], seed = 1)
                sprinkle(50, radius = 16, colors = [hexColor("#d6402b")], seed = 2)
                sprinkle(50, radius = 12, colors = [hexColor("#e9cf4a"), hexColor("#f6ecd9")], seed = 3)
                swirl(160, 100, angle = 5 * sin(2 * PI * i / 30), radius = 60)
            }
            .raster(320)
    }
val gif = frames.toGif(fps = 15.0, colors = 32)
gif.save("/tmp/docs-marbling.gif")
display("film", gif.bytes)
print(gif)
