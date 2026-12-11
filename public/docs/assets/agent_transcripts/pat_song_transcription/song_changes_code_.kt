fun song(kick: String, chord: String): List<PatSongPart> = [
    patSongPart("kick", [kick]),
    patSongPart("snare", ["~ ~ ~ ~ sd ~ ~ ~ ~ ~ ~ ~ sd ~ ~ ~"]),
    patSongPart("hat", ["~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~"]),
    patSongPart("bass", ["43 ~ ~ 43 ~ ~ 46 ~ 48 ~ ~ 48 ~ ~ 46 ~"]),
    patSongPart("chords", [chord]),
]
fun render(parts: List<PatSongPart>) = patRenderSongParts(parts.map { it.pattern to it.voice }, cycles = 2, cps = 0.5)
val first = render(song("bd ~ ~ ~ ~ ~ ~ ~ bd ~ bd ~ ~ ~ ~ ~", "[60,64,67]"))
val second = render(song("bd ~ bd ~ bd ~ bd ~ bd ~ bd ~ bd ~ bd ~", "[69,72,76]"))
// Four seconds a window: each window is transcribed on its own, as a live listener would.
val windows = patTranscribeSongWindows(first + second, windowSeconds = 4.0, bpm = 120.0)
for ((i, w) in windows.withIndex()) println("── window ${i + 1}\n${w.code}")
