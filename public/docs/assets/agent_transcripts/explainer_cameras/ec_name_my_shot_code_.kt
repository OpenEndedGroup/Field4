import afield.simulation.optics.*

// Name my shot: move the camera, and nameShot says what the picture is called.
val figure = ShotFigure.standing()
val scene = figure.scene()
var distance = 3.0
var height = 1.6
var lens = 50.0
var roll = 0.0
var orbit = 0.0
var aim = 1.3

fun draw() {
    val a = orbit * PI / 180
    val camera = SensorCamera(
        x = -distance * sin(a),
        y = height,
        z = -distance * cos(a),
        lookY = aim,
        lookZ = 0.0,
        sensorDistance = lens / 24,
        apertureDiameter = 0.005,
        rollDegrees = roll,
    )
    val name = nameShot(camera, figure)?.toString() ?: "no subject in frame"
    display(
        "shot",
        camera.render(scene, 300, 200, samples = 6).html(width = 540) +
            "<p style='font-size:20px;margin:8px 0'>$name</p>",
    )
}

draw()
controlGroup {
    slider("distance (m)", 0.5, 30.0, step = 0.1, initialValue = 3.0) {
        distance = it
        draw()
    }
    slider("camera height (m)", 0.1, 8.0, step = 0.05, initialValue = 1.6) {
        height = it
        draw()
    }
    slider("aim at height (m)", 0.0, 2.0, step = 0.05, initialValue = 1.3) {
        aim = it
        draw()
    }
    slider("lens (mm)", 18.0, 300.0, step = 1.0, initialValue = 50.0) {
        lens = it
        draw()
    }
    slider("roll (°)", -30.0, 30.0, step = 1.0, initialValue = 0.0) {
        roll = it
        draw()
    }
    slider("orbit (°)", -90.0, 90.0, step = 1.0, initialValue = 0.0) {
        orbit = it
        draw()
    }
}
