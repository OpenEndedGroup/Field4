import afield.simulation.optics.*

// A figure between two rows of pillars that run away from the camera.
val figure = ShotFigure.standing()
val pillars =
    [2.0, 5.0, 8.0, 11.0].flatMap { z ->
        [-1.4, 1.4].flatMap { x -> (0 until 8).map { k -> OpticsSphere(x, 0.25 + 0.3 * k, z, 0.25, 0.85, 0.7, 0.45) } }
    }
val scene = figure.scene(pillars)
val chest = 1.3

// The coupling: the lens grows with the distance, so the figure stays the same size in the frame.
val lensPerMetre = 0.55
fun camera(distance: Double) = SensorCamera(
    y = chest,
    z = -distance,
    lookY = chest,
    lookZ = 0.0,
    sensorDistance = lensPerMetre * distance,
    apertureDiameter = 0.005,
)

fun label(c: SensorCamera, distance: Double) =
    "%.1f m, %.0f mm: %s".format(distance, c.equivalentFocalLength, nameShot(c, figure)?.size?.label)

fun draw(distance: Double) {
    val c = camera(distance)
    display(
        "dolly zoom",
        c.render(scene, 330, 220, samples = 6).html(width = 480) +
            "<p style='font-size:14px;margin:6px 0'>" +
            label(c, distance) +
            "</p>",
    )
}

draw(3.0)
slider("camera distance", 1.5, 14.0, step = 0.25, initialValue = 3.0) { draw(it) }

// Four stops along the move, side by side.
val stops =
    [1.5, 3.0, 6.0, 12.0].joinToString("") { d ->
        val c = camera(d)
        "<figure style='margin:0'>" +
            c.render(scene, 180, 120, samples = 6).html(width = 256) +
            "<figcaption style='font-size:12px'>" +
            label(c, d) +
            "</figcaption></figure>"
    }
display("four stops", "<div style='display:grid;grid-template-columns:repeat(2,256px);gap:8px'>$stops</div>")
