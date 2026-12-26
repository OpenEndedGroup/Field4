val said = hear("public/docs/assets/spectral_examples/jabberwocky_carroll_cs_64kb.mp3")
val verse = said.clip(said.lines[4][0].start - 0.2, said.lines[7].last().end + 1.2)
val tune = verse.pattern { word ->
    // The middle pitch of the word as a note number, or a rest when it has none.
    val hz = (0..20).mapNotNull { verse.pitchAt(word.start + word.duration * it / 20) }.sorted()
    if (hz.isEmpty()) "~" else patHzToMidi(hz[hz.size / 2]).roundToInt().toString()
}
val piano = pianoRender(verse.seconds) { play(tune, cps = 1 / verse.seconds, startFrame = 0) }.mono
val voice = verse.resampled(44_100)
val mix = (voice.size) { voice[it] + piano.getOrElse(it) { 0f } }.toFloatArray()
displayAudioSamples(mix, 44_100, label = "a voice and its piano")
