/*
terrain: the heightmap as a triangle mesh under the shared camera, every vertex coloured by
terrainColour (the wash style, lit from the north-west). The "colour" slider runs from bare paper
to the full style. Needs "atlas layers" as its parent.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)
val zScale = 40.0
var style = WashStyle.HEIGHTENED
var colour = 1.0

var m = Mesh()
var module = moduleHere()
module += "terrain" to m
renderer += "atlas terrain" to module

m.p = flineCamera.p
m.m = flineCamera.m

// One vertex per sample, two triangles per grid cell; the sea is held flat at sea level.
fun build() {
    val w = map.width
    val h = map.height
    m.set(w * h, 2 * (w - 1) * (h - 1)) {
        for (j in 0 until h) for (i in 0 until w) {
            val height = maxOf(map[i, j], map.seaLevel) - map.seaLevel
            pos.add(i, height * zScale, j)
            val c = terrainColour(map, i.toDouble(), j.toDouble(), style, colour)
            col.add(c.x, c.y, c.z, 1.0)
        }
        for (j in 0 until h - 1) for (i in 0 until w - 1) {
            val k = j * w + i
            tri.add(k, k + 1, k + w)
            tri.add(k + 1, k + w + 1, k + w)
        }
    }
}

slider("colour", min = 0.0, max = 1.0, initialValue = colour) {
    colour = it
    build()
}
build()
