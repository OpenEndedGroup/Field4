// The photograph the fragment shader dithers, bound by the shader's name for it: Alexander Gardner's
// 1863 portrait of Lincoln, the paper's Fig. 18 subject. spheres.jpg is a colour one for CMYK.
prop<LoadedTexture>(photo) = LoadedTexture("public/docs/assets/holder_dither/lincoln.jpg")
photo.transferNow()

// The shader's controls; each push constant reads its variable every frame. They start as
// single-pencil engraving with lines along the tangent, the paper's Fig. 18a.
var power = 1.0
var pencils = 1.0
var angle = 0.6
var spacing = 7.0
var follow = 1.0
var directions = 30.0
var radius = 16.0
var colour = 0.0
var layers = 1.0
var noise = 0.0
var confidence = 0.08

slider("p", min = -8.0, max = 8.0, step = 0.1, initialValue = power) { power = it }
slider("pencils", min = 1.0, max = 4.0, step = 1.0, initialValue = pencils) { pencils = it }
slider("angle", min = 0.0, max = PI, step = 0.01, initialValue = angle) { angle = it }
slider("spacing (px)", min = 3.0, max = 24.0, step = 0.5, initialValue = spacing) { spacing = it }
slider("follow: fixed, tangent, gradient", min = 0.0, max = 2.0, step = 1.0, initialValue = follow) { follow = it }
slider("directions K", min = 2.0, max = 64.0, step = 1.0, initialValue = directions) { directions = it }
slider("radius R (px)", min = 1.0, max = 24.0, step = 0.5, initialValue = radius) { radius = it }
slider("colour: grey, RGB, CMYK", min = 0.0, max = 2.0, step = 1.0, initialValue = colour) { colour = it }
slider("layers L", min = 1.0, max = 6.0, step = 0.1, initialValue = layers) { layers = it }
slider("noise", min = 0.0, max = 1.0, step = 0.01, initialValue = noise) { noise = it }
slider("flat-area fallback (0: raw paper rule)", min = 0.0, max = 0.2, step = 0.005, initialValue = confidence) {
    confidence = it
}

var module = moduleHere()
var m = Mesh()
module += "dither" to m
renderer += "holder dither" to module

m.power = { power.toFloat() }
m.pencils = { pencils.toFloat() }
m.angle = { angle.toFloat() }
m.spacing = { spacing.toFloat() }
m.follow = { follow.toFloat() }
m.directions = { directions.toFloat() }
m.radius = { radius.toFloat() }
m.colour = { colour.toFloat() }
m.layers = { layers.toFloat() }
m.noise = { noise.toFloat() }
m.confidence = { confidence.toFloat() }

// One triangle covering the window, so the fragment shader runs once per window pixel.
m.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
