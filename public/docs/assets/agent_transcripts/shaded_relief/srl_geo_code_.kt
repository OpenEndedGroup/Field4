/*
geography: towns, the railway and Monte Cinto drawn in longitude and latitude and projected onto the relief.
*/
import afield.geometry.terrain.*

/*
Corsica at zoom 11: every terrain tile over the island (98 of them, cached after the first run),
cropped to it, about 57 m a sample. The tiles store the sea as 0 m, so the coast is put just
above it; then the sea is made shallow and the heights put in 0..1
*/
val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.50, south = 41.33, east = 9.60, north = 43.05)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
val relief = Relief(map, ReliefStyle(sunAltitude = 30.0, zScale = map.trueZScale(3.0), aoRadius = 60.0))
val ink = vec(0.45, 0.08, 0.06, 1.0)

// longitude, latitude in degrees
val towns = mapOf(
    "Ajaccio" to vec(8.737, 41.919),
    "Corte" to vec(9.149, 42.306),
    "Bastia" to vec(9.451, 42.698),
    "Calvi" to vec(8.757, 42.568),
    "Porto-Vecchio" to vec(9.280, 41.591),
    "Bonifacio" to vec(9.159, 41.387),
)
val ponteLeccia = vec(9.205, 42.461)

// the railway as straight segments between stations, drawn in degrees and then projected
val rail = [
    polylineFrom([towns["Ajaccio"]!!, towns["Corte"]!!, ponteLeccia, towns["Bastia"]!!]),
    polylineFrom([ponteLeccia, towns["Calvi"]!!]),
].onEach {
    it.color = ink
    it.thickness = 6.0
}
val marks = ArrayList<FLine>()
for ((name, lonLat) in towns) {
    val p = map.project(lonLat.x.toDouble(), lonLat.y.toDouble())
    marks +=
        FLine().circle(p.x, p.y, 12.0).also {
            it.filled = true
            it.color = ink
        }
    marks +=
        atlasLabel(name, p.x + 20.0, p.y + 12.0, size = 40.0, font = "timesr", ink = ink).also { it.thickness = 3.0 }
}
val cinto = map.project(8.946, 42.379)
marks +=
    FLine()
        .moveTo(cinto.x, cinto.y - 22)
        .lineTo(cinto.x + 20, cinto.y + 14)
        .lineTo(cinto.x - 20, cinto.y + 14)
        .lineTo(cinto.x, cinto.y - 22)
        .also {
            it.color = vec(0.1, 0.1, 0.1, 1.0)
            it.thickness = 5.0
        }

val picture = relief.image(ReliefLayer.SHADED, lines = map.projected(rail) + marks)
// about twice the panel's width: the full picture is thousands of pixels across
val shown = picture.scaledTo(1000)
showImage(shown.pixels, shown.width, shown.height, "relief")
