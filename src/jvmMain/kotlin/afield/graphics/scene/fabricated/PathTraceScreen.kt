package afield.graphics.scene.fabricated

import afield.math.linalg.Vector3f
import afield.media.image.Img
import afield.media.image.srgbToLinear

/**
 * Light that comes from a moving picture: a screen in a path-traced scene whose image can be
 * replaced on every frame, and which the tracer samples as a lamp according to what it shows.
 *
 * Everything else about a `PathTraceScene` is a snapshot taken when a tracer is built. A
 * [PathTraceScreen] is the exception. [PathTraceScreen.show] hands over a picture from any
 * thread, cuts it into [EmissionLeaves] there, and returns; each tracer built from the scene copies
 * the newest picture and its sampling table to the GPU at the start of its next frame.
 * `PathTracingRenderer.lightHistory` decides what happens to the samples already accumulated under
 * the old picture.
 */

/** A picture that lights the scene, made by [PathTraceScene.screen] or [PathTraceScene.liveImage]. */
class PathTraceScreen internal constructor(
    /** This image's index, for a material's `emissionTexture`. */
    val index: Int,
    /** Width every picture shown must have, in pixels. */
    val width: Int,
    /** Height every picture shown must have, in pixels. */
    val height: Int,
    private val wrap: Int,
    /** Leaves the picture is cut into at most. */
    val leafBudget: Int,
) {
    /** One picture as it was shown, with the pieces it was cut into. */
    class Picture internal constructor(val image: Img, internal val texture: PathTraceTexture, internal val version: Int) {
        /** The quadtree cut from [image], which light samples are drawn from. */
        val leaves: EmissionLeaves get() = texture.leaves
    }

    /** What is showing now. Black until the first [show]. */
    @Volatile
    var picture = Picture(Img(width, height, 1, FloatArray(width * height)), texture(FloatArray(width * height * 4)), 0)
        private set

    /** The pieces of the picture showing now. */
    val leaves: EmissionLeaves get() = picture.leaves

    /** Milliseconds the last [show] took, from pixels to finished sampling table. */
    @Volatile
    var prepareMillis: Double = 0.0
        private set

    private fun texture(rgba: FloatArray) =
        PathTraceTexture(width, height, rgba, wrap, wrap, leafBudget = leafBudget)

    /**
     * Show [image], such as a frame of `videoFrames`, on this screen. Values are taken as ordinary
     * sRGB picture values in 0..1; pass `linear = true` for an image that already holds light. Showing
     * the picture that is already up changes nothing, so a paused film goes on converging.
     */
    fun show(image: Img, linear: Boolean = false) {
        require(image.width == width && image.height == height) {
            "This screen is ${width}x$height and the picture is ${image.width}x${image.height}"
        }
        val start = System.nanoTime()
        val c = image.channels
        fun light(v: Float) = when {
            !(v > 0f) -> 0f
            linear -> v
            v <= 1f -> SRGB[(v * (SRGB.size - 1) + 0.5f).toInt()]
            else -> srgbToLinear(v)
        }
        val rgba = FloatArray(width * height * 4)
        for (i in 0 until width * height) {
            rgba[4 * i] = light(image.data[i * c])
            rgba[4 * i + 1] = light(image.data[i * c + if (c == 1) 0 else 1])
            rgba[4 * i + 2] = light(image.data[i * c + if (c == 1) 0 else 2])
            rgba[4 * i + 3] = 1f
        }
        if (rgba.contentEquals(picture.texture.pixels)) return
        val next = texture(rgba)
        next.leaves
        synchronized(this) { picture = Picture(image, next, picture.version + 1) }
        prepareMillis = (System.nanoTime() - start) / 1e6
    }

    private companion object {
        /** Eight-bit video lands exactly on every sixteenth entry. */
        val SRGB = FloatArray(255 * 16 + 1) { srgbToLinear(it / (255f * 16f)) }
    }
}

/**
 * Add an image that can change while the scene is being traced, starting black. Use its
 * [PathTraceScreen.index] as a material's `emissionTexture`; [screen] does that for a flat panel.
 */
fun PathTraceScene.liveImage(width: Int, height: Int, repeat: Boolean = false,
                             leafBudget: Int = EmissionLeaves.DEFAULT_BUDGET): PathTraceScreen {
    require(width in 1..8192 && height in 1..8192)
    val live = PathTraceScreen(textureData.size, width, height, if (repeat) 0 else 1, leafBudget)
    textureData += live.picture.texture
    liveImages += live
    return live
}

/**
 * Add a flat screen, a rectangle that glows with whatever picture it is given.
 *
 * The corners are named as a viewer in front of the screen sees them. Only the front glows, and
 * from behind the screen is not there at all, so put something solid behind it if the back can be seen.
 *
 * ```kotlin
 * val screen = scene.screen(
 *     Vector3f(-2f, 0.5f, -3f), Vector3f(2f, 0.5f, -3f), Vector3f(2f, 3.5f, -3f), Vector3f(-2f, 3.5f, -3f),
 *     width = 480, height = 360, brightness = 12f,
 * )
 * screen.show(videoFrames("film.mp4", width = 480).first())
 * ```
 *
 * @param width pixels across, which every picture shown has to match.
 * @param height pixels down.
 * @param brightness radiance of a white pixel, in the same linear units as `PathTraceMaterial.emissive`.
 * @param leafBudget the most pieces the picture is cut into for sampling.
 */
fun PathTraceScene.screen(bottomLeft: Vector3f, bottomRight: Vector3f, topRight: Vector3f, topLeft: Vector3f,
                          width: Int, height: Int, brightness: Float = 10f,
                          leafBudget: Int = EmissionLeaves.DEFAULT_BUDGET): PathTraceScreen {
    val live = liveImage(width, height, leafBudget = leafBudget)
    val glow = material(PathTraceMaterial.emissive(brightness, brightness, brightness)
        .copy(roughness = 1f, emissionTexture = live.index, doubleSided = false))
    texturedQuad(bottomLeft, bottomRight, topRight, topLeft, glow)
    return live
}

/**
 * [PathTraceScene.quad] with a picture laid across it: the material's images run from their top left at
 * [topLeft] to their bottom right at [bottomRight], [across] times over and [down] times over.
 */
fun PathTraceScene.texturedQuad(bottomLeft: Vector3f, bottomRight: Vector3f, topRight: Vector3f, topLeft: Vector3f,
                                material: Int, across: Float = 1f, down: Float = 1f): PathTraceScene {
    fun uv(u: Float, v: Float) = FloatArray(8) { if (it % 2 == 0) u * across else v * down }
    fun half(p: List<Vector3f>, uv: List<FloatArray>) {
        val before = triangles.size
        triangle(p[0], p[1], p[2], material)
        if (triangles.size > before) triangles[before] = triangles[before].copy(uv = uv)
    }
    half(listOf(bottomLeft, bottomRight, topRight), listOf(uv(0f, 1f), uv(1f, 1f), uv(1f, 0f)))
    half(listOf(bottomLeft, topRight, topLeft), listOf(uv(0f, 1f), uv(1f, 0f), uv(0f, 0f)))
    return this
}
