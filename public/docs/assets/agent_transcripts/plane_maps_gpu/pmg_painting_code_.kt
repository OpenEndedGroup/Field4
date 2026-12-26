prop<LoadedTexture>(photo) =
    LoadedTexture.fromFile(
        "public/docs/assets/holder_dither/vermeer_face.jpg",
        renderer,
        requestedMipLevels = 0, // as many as there are
        generateMipmaps = true,
    )
photo.setDefaultSampler()
photo.transferNow()

val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val sheet = fullscreenTriangle(module)
sheet.view = { shown }
module += "sheet" to sheet
renderer += "picture" to module
