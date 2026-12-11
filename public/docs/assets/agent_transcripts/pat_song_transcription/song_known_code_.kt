val kick = "bd ~ ~ ~ ~ ~ ~ ~ bd ~ bd ~ ~ ~ ~ ~"
val snare = "~ ~ ~ ~ sd ~ ~ ~ ~ ~ ~ ~ sd ~ ~ ~"
val hat = "~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~"
val parts = [
    patSongPart("kick", [kick, kick]),
    patSongPart("snare", [snare, snare]),
    patSongPart("hat", [hat, hat]),
    patSongPart("bass", ["43 ~ ~ 43 ~ ~ 46 ~ 48 ~ ~ 48 ~ ~ 46 ~", "41 ~ ~ 41 ~ ~ 45 ~ 48 ~ ~ 48 ~ ~ 45 ~"]),
    patSongPart("chords", ["[60,64,67]", "[65,69,72]"]),
]
// 120 BPM, one cycle per bar.
val mix = patRenderSongParts(parts.map { it.pattern to it.voice }, cycles = 2, cps = 0.5)
display("mix", afield.audio.engine.WavFloatArrayWriter.encodeStereo16(mix, mix, PatSoundDocs.SR, normalizePeak = 0.9f))
showPatRollOf(
    *parts.map { it.name to it.pattern }.toTypedArray(),
    title = "the song as written",
    cycles = 2,
    channel = "written",
)
