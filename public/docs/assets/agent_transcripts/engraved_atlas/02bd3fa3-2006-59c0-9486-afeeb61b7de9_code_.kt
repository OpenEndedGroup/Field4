import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)
val style = EngravingStyle(contourInterval = 0.05, hatchSpacing = 1.2)
val interval = style.contourInterval

val contours = ArrayList<FLine>()
val hachures = ArrayList<FLine>()
var level = map.seaLevel + interval
while (level < 1.0) {
    for (contour in map.levels(level)) {
        contours +=
            polylineFrom(contour, closed = true).also {
                it.color = vec(0.16, 0.12, 0.09, 0.5)
                it.thickness = 0.45
            }
        // one row: a stroke every hatchSpacing along the contour
        for (start in everyAlong(contour, style.hatchSpacing)) {
            val dark = map.darkness(start.x.toDouble(), start.y.toDouble(), style)
            // ground that faces the light stays white
            if (dark < style.minDarkness) continue
            // run downhill, stopping a little short of the next contour down
            val path = map.downhill(start, level - interval * 0.85, maxLength = 24.0)
            hachures +=
                polylineFrom(path).also {
                    it.color = style.ink
                    it.thickness = 0.3 + 0.9 * dark
                }
        }
    }
    level += interval
}

// the high ground in the middle of the island, close up: draw only what starts in the window
val window = Rect(105.0, 225.0, 90.0, 90.0)
fun inWindow(l: FLine) =
    l.nodes.first().to.let { it.x in window.x..(window.x + window.w) && it.y in window.y..(window.y + window.h) }
val near = hachures.filter { inWindow(it) }
showPlaneGrid(
    "the contours" to
        paper(map) +
            contours.filter { c ->
                c.nodes.any {
                    it.toOrNull?.let { p ->
                        p.x in window.x..(window.x + window.w) && p.y in window.y..(window.y + window.h)
                    } == true
                }
            },
    "${near.size} hachures in rows between them" to paper(map) + near,
    columns = 2,
    cellWidth = 420,
    window = window,
)
