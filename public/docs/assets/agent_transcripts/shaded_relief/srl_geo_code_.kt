/*
geography: towns, the railway and Monte Cinto drawn in longitude and latitude and projected onto the relief.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(1)
val relief = Relief(map, ReliefStyle(sunAltitude = 30.0, zScale = map.trueZScale(2.0)))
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
    it.thickness = 1.6
}
val marks = ArrayList<FLine>()
for ((name, lonLat) in towns) {
    val p = map.project(lonLat.x.toDouble(), lonLat.y.toDouble())
    marks +=
        FLine().circle(p.x, p.y, 2.2).also {
            it.filled = true
            it.color = ink
        }
    marks += atlasLabel(name, p.x + 4.0, p.y + 2.0, size = 7.0, ink = ink)
}
val cinto = map.project(8.946, 42.379)
marks +=
    FLine()
        .moveTo(cinto.x, cinto.y - 4)
        .lineTo(cinto.x + 3.5, cinto.y + 2.5)
        .lineTo(cinto.x - 3.5, cinto.y + 2.5)
        .lineTo(cinto.x, cinto.y - 4)
        .also {
            it.color = vec(0.1, 0.1, 0.1, 1.0)
            it.thickness = 1.2
        }

val picture = relief.image(ReliefLayer.SHADED, pixelsPerSample = 2.0, lines = map.projected(rail) + marks)
showImage(picture.pixels, picture.width, picture.height, "relief")
