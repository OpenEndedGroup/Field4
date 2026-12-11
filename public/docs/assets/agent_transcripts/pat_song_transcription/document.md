# Field Document: pat_song_transcription

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 3 · the song changes, the code rewrites itself

<!-- field-box id="song_changes" index="0" -->

```edn [field-box id="song_changes" role="properties"]
{"id" "song_changes" "index" 0 "name" "3 · the song changes, the code rewrites itself" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 · the song changes, the code rewrites itself" "_tombstone" false "frame" #afield/rect [1080.0 40.0 460.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "song_changes_code_.kt" "lines" 13 "characters" 866 "sha256" "35e5f9009741e8064ae9a8bb9248bc54978507929a69ff4a4e890436d3b2be1e"}]}
```

```kotlin [field-property box="song_changes" name="code" path="song_changes_code_.kt"]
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
```

## 2. 1 · a known five-part song, rendered and played

<!-- field-box id="song_known" index="1" -->

```edn [field-box id="song_known" role="properties"]
{"id" "song_known" "index" 1 "name" "1 · a known five-part song, rendered and played" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 · a known five-part song, rendered and played" "_tombstone" false "frame" #afield/rect [40.0 40.0 460.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "song_known_code_.kt" "lines" 19 "characters" 834 "sha256" "c9070b9718e5c44c127847d7341d1fd75705c909324d57c6220e60b329387357"}]}
```

```kotlin [field-property box="song_known" name="code" path="song_known_code_.kt"]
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
```

## 3. 2 · heard back as pat — tempo, drums, bass, chords, key

<!-- field-box id="song_heard" index="2" -->

```edn [field-box id="song_heard" role="properties"]
{"id" "song_heard" "index" 2 "name" "2 · heard back as pat — tempo, drums, bass, chords, key" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 · heard back as pat — tempo, drums, bass, chords, key" "_tombstone" false "frame" #afield/rect [560.0 40.0 460.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "song_heard_code_.kt" "lines" 27 "characters" 1164 "sha256" "1870a142b98cd0b7167d52afc0c7b982a5408f8912c585e0397e642be9f8bcd1"}]}
```

```kotlin [field-property box="song_heard" name="code" path="song_heard_code_.kt"]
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
```

## 4. 4 · a real CC BY track, then its transcription

<!-- field-box id="song_real_track" index="3" -->

```edn [field-box id="song_real_track" role="properties"]
{"id" "song_real_track" "index" 3 "name" "4 · a real CC BY track, then its transcription" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 · a real CC BY track, then its transcription" "_tombstone" false "frame" #afield/rect [1600.0 40.0 460.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "song_real_track_code_.kt" "lines" 22 "characters" 746 "sha256" "573f198e434758806bd5835e5bac84c077cf1c476de8591fe6fb7b9e089f761c"}]}
```

```kotlin [field-property box="song_real_track" name="code" path="song_real_track_code_.kt"]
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
```

