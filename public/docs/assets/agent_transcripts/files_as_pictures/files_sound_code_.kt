val loop = java.io.File("public/docs/assets/audio_render_analysis/pat-dirt-study.wav").readBytes()
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(200, 235)

// 16-bit stereo is 4 bytes for each moment, and a slice of this loop is 3,444 moments long.
val slice = 3444 * 4
fun slices(range: IntRange) = 44 + slice * range.first until 44 + slice * (range.last + 1)

val broken =
    loop
        .glitch(slices(16..31)) { shuffle(slice, seed = 4) }
        .glitch(slices(32..39)) { repeat(slice / 4) }
        .glitch(slices(40..49)) {
            paste(girl.toBmpBytes())
            // Every second byte is the loud half of a number. Turn it down: a picture is noisy.
            for (i in 1 until bytes.size step 2) bytes[i] = (bytes[i] / 6).toByte()
        }

val view = showBytes(broken, width = slice / 5, offset = 44, look = ByteLook.I16, height = 250, title = "a broken loop")
view.original = loop
displayAudioBytes(broken, label = "a broken loop")
displayOpen("bytes")
displayOpen("audio")
