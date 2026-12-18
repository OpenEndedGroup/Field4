import afield.geometry.paper.PaperStrip

// the cutting file for the lampshade: red outline to cut, blue rulings to score (dashed folds the other way)
val (bottom, top) = PaperStrip.coneRails(60.0, 25.0, 50.0, 1.5 * PI, 37)
val pattern = PaperStrip.between(bottom, top).unfold()
val svg = pattern.toSvg(unitsPerMm = 1.0)

display("svg", "<div style='background:white'>$svg</div>")
println("%.0f × %.0f mm, %d characters of SVG".format(pattern.size().first, pattern.size().second, svg.length))
