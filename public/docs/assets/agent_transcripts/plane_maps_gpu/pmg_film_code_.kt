import afield.graphics.texture.video.*

// a hand-coloured serpentine dance, 1896
prop<VideoTexture>(film) = VideoTexture(renderer, pixelFormat = VideoDecodeFormat.RGBA8, backgroundDecode = true)
film.load("public/docs/assets/particle_video/source.mp4")
film.play()
renderer.renderList += "film" to film

// Drawn into a texture that has smaller copies of itself, for the boxes beneath to read.
prop<RenderToTexture>(screen) = RenderToTexture {
    width = 1024
    height = 768
    mipLevels = 11
    useDepth = false
}
screen.setDefaultSampler()
renderer.renderList += "screen" to screen.after(film)

val module = moduleHere { +screen }
module += "frame" to fullscreenTriangle(module)
frames {
    // the first frame takes a moment to arrive
    while (!film.hasFrame) frame()
    screen += "film" to module
}
