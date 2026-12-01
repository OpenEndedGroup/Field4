prop<LoadedTexture>(camera) = NumpyShared.image("camera").texture()

var module = moduleHere {}
var m = Mesh()
module += m named "camera quad"
renderer += module

// the image fills the window. Field's NDC is y-up, image v is y-down: v = 0 is the top edge
m.set(4, 6) {
    pos.add(-1, -1, 0.9, 1, -1, 0.9, 1, 1, 0.9, -1, 1, 0.9)
    tc.add(0, 1, 1, 1, 1, 0, 0, 0)
    tri.add(0, 1, 2, 0, 2, 3)
}