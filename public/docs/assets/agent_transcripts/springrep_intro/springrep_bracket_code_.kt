import afield.geometry.brep.Brep

// A 60 × 40 × 8 mm plate, a 12 mm bore through it, the bore's top rim rounded 1.5 mm.
val plate = Brep.extrudeRect(60, 40, 8, feature = "plate")
val bore = Brep.extrudeCircle(12, 10, z = -1, feature = "bore")
val part = (plate - bore).fillet(1.5, "plate.end" to "bore.side")

val m = part.measure()
println("volume  ${m.volume.f6} mm³")
println("area    ${m.area.f6} mm²")
val file = part.writeStep("~/Downloads/bracket.step", name = "bracket")
println("wrote ${file.path}, ${m.faces} faces")
