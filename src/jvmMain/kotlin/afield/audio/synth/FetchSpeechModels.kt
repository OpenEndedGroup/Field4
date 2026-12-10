package afield.audio.synth

/**
 * Fetches the tiny-voca model and its phonemizer's data files into the ONNX model cache, so a
 * docs build has them before `spectral_examples.md`'s speech clips run.
 *
 * `speak(...)` fetches the same files on first use; this is that fetch without the speaking, for
 * `./gradlew fetchDocsSpeechModels`. Already-present files are left alone.
 */
object FetchSpeechModels {
    @JvmStatic
    fun main(args: Array<String>) {
        for (model in listOf(TinyVoca.MODEL) + SpeechPhonemizer.FILES) {
            val present = model.isPresent
            val path = model.ensureLocal()
            println("${model.id}: ${if (present) "present" else "fetched"} at $path")
        }
    }
}
