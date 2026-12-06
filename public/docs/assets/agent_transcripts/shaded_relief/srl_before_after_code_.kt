/*
before and after: the coast around Calvi from the old zoom 8 map drawn sample by sample, and from zoom 12 drawn pixel by pixel.
*/
import afield.geometry.terrain.*

// the old map: zoom 8, stretched to 270 across and blurred, as the engraving uses it
val old =
    Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
        .floored(-60.0)
        .cropped(8, 0, 210, 440)
        .normalized()
        .resized(270)
        .smoothed(1)

// the same box of ground from each, drawn 600 pixels across: the old map sample by sample, the
// new one (zoom 12 here, about 28 m a sample) pixel by pixel
val box = listOf(8.55, 42.42, 8.95, 42.68)
fun calvi(m: Heightmap, perCell: Boolean): afield.ui.visualization.RasterImage {
    val crop = m.croppedTo(west = box[0], south = box[1], east = box[2], north = box[3])
    val relief = Relief(crop, ReliefStyle(zScale = crop.trueZScale(3.0), aoRadius = 40.0 * crop.width / 300.0))
    return relief.image(ReliefLayer.SHADED, pixelsPerSample = 600.0 / crop.width, perCell = perCell)
}
val fine =
    Heightmap.terrariumArea(zoom = 12, west = box[0], south = box[1], east = box[2], north = box[3])
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()

val picture = besides(calvi(old, true), calvi(fine, false))
showImage(picture.pixels, picture.width, picture.height, "relief")
