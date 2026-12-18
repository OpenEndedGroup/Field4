import afield.geometry.paper.PaperStrip

// a lampshade: radius 60 at the bottom, 25 at the top, 50 tall, three quarters of the way round
val (bottom, top) = PaperStrip.coneRails(60.0, 25.0, 50.0, 1.5 * PI, 37)
val shade = PaperStrip.between(bottom, top)
val pattern = shade.unfold()

threeLines(shade.surfaceLines(), channel = "shade", height = 320)
lines(*pattern.patternLines().toTypedArray(), channel = "pattern", w = 520.0, h = 300.0, fitToSize = true)
markdown("area", "paper: %.1f in 3D, %.1f flat".format(shade.area(), pattern.area()))
