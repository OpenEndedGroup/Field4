package afield.media.image

import java.io.File

/** Renders the broken drum loop that `public/docs/files_as_pictures.md` plays, with the edits its `glitch` box shows. */
object ByteGlitchSoundDocs {
    /** Write scene [name], which can only be `broken-loop`, to a stereo `.wav` at [outPath]. */
    fun renderWav(name: String, outPath: String) {
        require(name == "broken-loop") { "unknown scene '$name'; known: broken-loop" }
        val loop = File("public/docs/assets/audio_render_analysis/pat-dirt-study.wav").readBytes()
        val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(200, 235)
        val slice = 3444 * 4
        fun slices(range: IntRange) = 44 + slice * range.first until 44 + slice * (range.last + 1)
        val broken = loop
            .glitch(slices(16..31)) { shuffle(slice, seed = 4) }
            .glitch(slices(32..39)) { repeat(slice / 4) }
            .glitch(slices(40..49)) {
                paste(girl.toBmpBytes())
                for (i in 1 until bytes.size step 2) bytes[i] = (bytes[i] / 6).toByte()
            }
        File(outPath).writeBytes(broken)
    }
}
