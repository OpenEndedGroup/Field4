import afield.simulation.optics.*

// US 2017/0299845 A1, lens system 110 (Tables 1, 2A-2C).
val phone = LensPrescription.smartphone()
val fans = [0.0, 15.0, 28.0]
val colors = [vec(0.4, 0.9, 1.0, 1.0), vec(0.6, 1.0, 0.5, 1.0), vec(1.0, 0.6, 0.2, 1.0)]

val parts = phone.sideView(fans, colors, scale = 75.0, left = 90.0, axis = 180.0, maxFieldDeg = 38.0, rays = 9)
showPlane(
    parts,
    channel = "side",
    width = 600,
    height = 338,
    padding = 0.0,
    window = Rect(0.0, 0.0, 640.0, 360.0),
    interactive = false,
)
markdown(
    "readout",
    "paraxial focal length ${phone.paraxialFocalLength().f3} mm (the patent: 4 mm), lens ${phone.sensorZ.f2} mm long",
)
