import afield.graphics.texture.video.*

// a hand-coloured serpentine dance, 1896
prop(film) = VideoTexture(renderer, pixelFormat = VideoDecodeFormat.RGBA8, backgroundDecode = true)
film.load("public/docs/assets/particle_video/source.mp4")
film.play()
renderer.renderList += "film" to film

val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val sheet = fullscreenTriangle(module)
sheet.view = { shown }
module += "sheet" to sheet

// This takes the place of "the painting", under the pins. Run "the painting" and "the drawing" again to have her back.
frames {
    // the first frame takes a moment to arrive
    while (!film.hasFrame) frame()
    traced.clear()
    val pins = renderer.renderList.modules.remove("lines")
    renderer += "picture" to module
    pins?.let { renderer.renderList.modules["lines"] = it }
}
