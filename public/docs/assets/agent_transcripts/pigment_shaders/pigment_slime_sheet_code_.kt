val sheet = moduleHere {
    depthTest = false
    blend = false
}
val quad = Mesh()
sheet += "quad" to quad
renderer += "sheet" to sheet
quad.tooth = { tooth }
quad.strength = { strength.f }
quad.grain = { grain.f }
quad.ground = { ground }
quad.set(3, 0) {}
