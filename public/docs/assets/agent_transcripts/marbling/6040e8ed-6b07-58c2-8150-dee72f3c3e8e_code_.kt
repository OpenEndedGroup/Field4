import afield.geometry.marbling.*

// eight circles, drawn as cream discs on ink
val ink = hexColor("#16324f")
val cream = hexColor("#f6efdf")
val sheet = Rect(0.0, 0.0, 240.0, 240.0)
val rings =
    (8 downTo 1).map { k ->
        fline {
            circle(120, 120, k * 13)
            filled = true
            stroked = false
            color = if (k % 2 == 0) ink else cream
        }
    }
fun after(map: MarblingMap) = [
    fline {
        rect(sheet)
        filled = true
        stroked = false
        color = cream
    },
] + rings.map { map(it) }

val drop = Drop(vec(80, 120), radius = 34.0, color = hexColor("#c8402f"))
showPlaneGrid(
    "a drop" to
        after(drop) +
            fline {
                circle(80, 120, 34)
                filled = true
                stroked = false
                color = drop.color
            },
    "a tine" to after(Comb(shift = vec(0, 80), width = 9.0, through = vec(135, 0))),
    "a comb" to after(Comb(shift = vec(0, 60), spacing = 34.0)),
    "a swirl" to after(Swirl(vec(85, 120), angle = 4.0, radius = 45.0)),
    columns = 4,
    cellWidth = 215,
    cellHeight = 215,
    padding = 0.0,
    window = sheet,
)
