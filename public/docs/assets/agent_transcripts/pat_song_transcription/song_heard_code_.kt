val kick = "bd ~ ~ ~ ~ ~ ~ ~ bd ~ bd ~ ~ ~ ~ ~"
val snare = "~ ~ ~ ~ sd ~ ~ ~ ~ ~ ~ ~ sd ~ ~ ~"
val hat = "~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~"
val written = [
    patSongPart("kick", [kick, kick]),
    patSongPart("snare", [snare, snare]),
    patSongPart("hat", [hat, hat]),
    patSongPart("bass", ["43 ~ ~ 43 ~ ~ 46 ~ 48 ~ ~ 48 ~ ~ 46 ~", "41 ~ ~ 41 ~ ~ 45 ~ 48 ~ ~ 48 ~ ~ 45 ~"]),
    patSongPart("chords", ["[60,64,67]", "[65,69,72]"]),
]
// A little silence in front, and no tempo given: the transcriber finds both.
val mix = FloatArray(2205) + patRenderSongParts(written.map { it.pattern to it.voice }, cycles = 2, cps = 0.5)
val song = patTranscribeSong(mix)
println(song.code)
song.warnings.forEach { println("! $it") }
for (w in written) println(patScoreSongPart(w.name, w.events, song.part(w.name).events).describe())
showPatRollOf(
    *song.parts.map { it.name to it.pattern }.toTypedArray(),
    title = "the song as heard",
    cycles = song.bars,
    channel = "heard",
)
val again = patRenderSong(song)
display(
    "played back",
    afield.audio.engine.WavFloatArrayWriter.encodeStereo16(again, again, PatSoundDocs.SR, normalizePeak = 0.9f),
)
