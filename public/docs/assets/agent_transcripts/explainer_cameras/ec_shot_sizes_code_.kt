import afield.simulation.optics.*

val figure = ShotFigure.standing()
val scene = figure.scene()
val eyes = 1.75 * BodyLandmark.Eyes.heightFraction

// A camera [distance] in front of the figure at [height], aimed level, with a lens of [mm]. Its
// caption is what nameShot calls the picture.
fun shot(distance: Double, mm: Double, height: Double = eyes): String {
    val camera = SensorCamera(
        y = height,
        z = -distance,
        lookY = height,
        lookZ = 0.0,
        sensorDistance = mm / 24,
        apertureDiameter = 0.005,
    )
    return "<figure style='margin:0'>" +
        camera.render(scene, 210, 140, samples = 8).html(width = 256) +
        "<figcaption style='font-size:12px'>" +
        nameShot(camera, figure)?.size?.label +
        "</figcaption></figure>"
}

val strip = [
    shot(30.0, 50.0, height = 1.0),
    shot(12.0, 50.0, height = 1.0),
    shot(6.0, 50.0, height = 1.0),
    shot(8.5, 100.0),
    shot(5.0, 100.0),
    shot(2.6, 100.0),
    shot(2.0, 150.0),
    shot(1.0, 150.0),
]
display(
    "shot sizes",
    "<div style='display:grid;grid-template-columns:repeat(2,256px);gap:8px'>" + strip.joinToString("") + "</div>",
)
