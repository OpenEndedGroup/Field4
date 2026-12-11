import afield.audio.engine.WavFloatArrayLoader

// "hiphop1 85BPM C#min" by Jghoffman418, CC BY 4.0: freesound.org/people/Jghoffman418/sounds/710123
val path = "%docs/assets/audio_render_analysis/freesound-710123-hiphop1-85bpm.wav".path
val wav = WavFloatArrayLoader.loadWavToFloatArray(path.toString())
display(
    "track",
    afield.audio.engine.WavFloatArrayWriter.encodeStereo16(
        wav.samples,
        wav.samples,
        wav.sampleRate,
        normalizePeak = 0.9f,
    ),
)

val song = patTranscribeSong(wav.samples, wav.sampleRate)
println(song.code)
val heard = patRenderSong(song)
display(
    "transcription",
    afield.audio.engine.WavFloatArrayWriter.encodeStereo16(heard, heard, PatSoundDocs.SR, normalizePeak = 0.9f),
)
