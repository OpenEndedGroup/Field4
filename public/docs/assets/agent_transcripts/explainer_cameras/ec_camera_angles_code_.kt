import afield.simulation.optics.*

val figure = ShotFigure.standing()
val scene = figure.scene()
val eyes = figure.landmarks.getValue(BodyLandmark.Eyes)

// A camera 3 m from the figure's eyes, [elevation] degrees above them (negative: below), aimed at
// the chest, turned by [roll]. Steeply below, it comes closer so as to stay above the floor.
fun shot(elevation: Double, roll: Double = 0.0): String {
    val e = elevation * PI / 180
    val r = if (e < 0) min(3.0, (eyes[1] - 0.05) / -sin(e)) else 3.0
    val camera = SensorCamera(
        y = eyes[1] + r * sin(e),
        z = -r * cos(e) - 0.001,
        lookY = 1.25,
        lookZ = 0.0,
        sensorDistance = 1.0,
        apertureDiameter = 0.005,
        rollDegrees = roll,
    )
    val name = nameShot(camera, figure)!!
    return "<figure style='margin:0'>" +
        camera.render(scene, 210, 140, samples = 8).html(width = 256) +
        "<figcaption style='font-size:12px'>" +
        name.angle.label +
        (if (name.dutch) ", Dutch" else "") +
        " (%+.0f°)".format(name.elevation) +
        "</figcaption></figure>"
}

val strip = [shot(0.0), shot(30.0), shot(80.0), shot(-30.0), shot(-65.0), shot(0.0, roll = 20.0)]
display(
    "angles",
    "<div style='display:grid;grid-template-columns:repeat(2,256px);gap:8px'>" + strip.joinToString("") + "</div>",
)
