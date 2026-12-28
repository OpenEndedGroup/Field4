import afield.geometry.marbling.*
import afield.media.image.*

val girl = javax.imageio.ImageIO.read(java.io.File("public/docs/assets/holder_dither/vermeer_face.jpg")).toImg()
val bath = marbling(544, 640) {
    comb(vec(0, 34), spacing = 30)
    swirl(420, 120, angle = -3.0, radius = 100)
}
showImgGrid(
    "the painting" to girl,
    "combed down, the turban turned" to bath.raster(544, photo = girl, samples = 3),
    columns = 2,
    cellSide = 460,
)
