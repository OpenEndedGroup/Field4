import afield.geometry.brep.Brep

// A block with two bores and a slot cut from it, every top rim rounded.
val block = Brep.extrudeRect(80, 50, 20, feature = "block")
val left = Brep.extrudeCircle(16, 30, cx = -22, z = -5, feature = "left")
val right = Brep.extrudeCircle(16, 30, cx = 22, z = -5, feature = "right")
val slot = Brep.extrudeRect(10, 60, 12, z = 10, feature = "slot")
val cut = block - left - right - slot
val part = cut.fillet(2, "block.end" to "left.side", "block.end" to "right.side")

println(part)
println("valid: ${part.check().isEmpty()}")
showMesh(part.mesh(0.02), view = MeshView(yawDegrees = 35.0, pitchDegrees = 32.0), renderer = MeshRenderer.CPU)
