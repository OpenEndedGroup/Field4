// The photograph the fragment shader dithers, bound by the shader's name for it.
prop<LoadedTexture>(photo) = LoadedTexture("public/docs/assets/holder_dither/spheres.jpg")
photo.transferNow()

// The shader's controls; each push constant reads its variable every frame.
var power = 4.0
var pencils = 2.0
var angle = 0.6
var spacing = 14.0
var follow = 0.0
var colour = 0.0

slider("p", min = -8.0, max = 8.0, step = 0.1, initialValue = power) { power = it }
slider("pencils", min = 1.0, max = 4.0, step = 1.0, initialValue = pencils) { pencils = it }
slider("angle", min = 0.0, max = PI, step = 0.01, initialValue = angle) { angle = it }
slider("spacing (px)", min = 3.0, max = 24.0, step = 0.5, initialValue = spacing) { spacing = it }
checkbox("follow edges", follow > 0.5) { follow = if (it) 1.0 else 0.0 }
checkbox("colour", colour > 0.5) { colour = if (it) 1.0 else 0.0 }

var module = moduleHere()
var m = Mesh()
module += "dither" to m
renderer += "holder dither" to module

m.power = { power.toFloat() }
m.pencils = { pencils.toFloat() }
m.angle = { angle.toFloat() }
m.spacing = { spacing.toFloat() }
m.follow = { follow.toFloat() }
m.colour = { colour.toFloat() }

// One triangle covering the window, so the fragment shader runs once per window pixel.
m.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
