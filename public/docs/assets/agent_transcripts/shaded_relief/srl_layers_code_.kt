/*
X
*/
import afield.geometry.terrain.*

// the mountains round Monte Cinto at zoom 12, about 28 m a sample
val hills =
    Heightmap.terrariumArea(zoom = 12, west = 8.70, south = 42.25, east = 9.05, north = 42.55)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
// three times as steep as they are, a sun 25 degrees up in the north-west
val relief =
    Relief(hills, ReliefStyle(sunAzimuth = 315.0, sunAltitude = 25.0, zScale = hills.trueZScale(3.0), aoRadius = 80.0))

val picture = besides(
    relief.image(ReliefLayer.LAMBERT),
    relief.image(ReliefLayer.SHADOWS),
    relief.image(ReliefLayer.AMBIENT_OCCLUSION),
    relief.image(ReliefLayer.LIGHT),
)
// about twice the panel's width: the full picture is thousands of pixels across
val shown = picture.scaledTo(1824)
showImage(shown.pixels, shown.width, shown.height, "relief")
