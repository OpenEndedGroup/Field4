// The letter R as a sheet of triangles, flat and then bent by five pins.
import afield.geometry.conformal.*

val face = typefaceFromFile("src/commonMain/resources/Iosevka-Light.ttf", 136)
val thin = face.glyph('R').outline
val card = thin.byUnionWith(thin.byJavaOffsetting(10f))
val mesh = PlanarMesh.outline(card, h = 5.0)

// Each pin: where it goes through the card, and where it moves to.
val pins =
    mesh.pin(vec(8, -4)) +
        mesh.pin(vec(62, -4), vec(80, -20)) +
        mesh.pin(vec(8, -94), vec(-8, -92)) +
        mesh.pin(vec(48, -88), vec(40, -100)) +
        mesh.pin(vec(34, -45), vec(30, -48))
val sheet = PinnedMesh(mesh, pins.keys).rigid(pins, rounds = 100)

fun triangles(map: MeshMap) = fline {
    for (t in map.mesh.triangles.toList().chunked(3)) {
        moveTo(map.u[t[0]], map.v[t[0]])
        for (i in [t[1], t[2], t[0]]) lineTo(map.u[i], map.v[i])
    }
    color = hexColor("#f7ead0")
    thickness = 0.7
}
fun inked(line: FLine, ink: String) = line.copy {
    filled = true
    stroked = false
    color = hexColor(ink)
}
val flat = MeshMap(mesh, mesh.x, mesh.y)
val red = "#e8452c"
val wall = inked(fline { rect(-30, -120, 440, 140) }, "#f7ead0")
val bent = card.through(sheet)
lines(
    [
        wall,
        inked(thin, red),
        inked(card, red) + vec(95, 0),
        triangles(flat) + vec(95, 0),
        inked(bent, red) + vec(205, 0),
        triangles(sheet) + vec(205, 0),
        inked(bent, red) + vec(315, 0),
    ],
    channel = "a sheet of card",
    w = 960.0,
    h = 305.0,
    fitToSize = true,
    sizePanel = true,
)
print("${mesh.triangleCount} triangles")
