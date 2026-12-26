# Field Document: heard_words

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 4 - A piano follows the reader

<!-- field-box id="piano" index="0" -->

```edn [field-box id="piano" role="properties"]
{"id" "piano" "index" 0 "name" "4 - A piano follows the reader" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 - A piano follows the reader" "_tombstone" false "frame" #afield/rect [1120.0 660.0 340.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "piano_code_.kt" "lines" 11 "characters" 755 "sha256" "fa643f567124dbf5b3940eff231d28e0b8ae1c297699140cd6160434ba717e9d"}]}
```

```kotlin [field-property box="piano" name="code" path="piano_code_.kt"]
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
```

## 2. 3 - Lettering that follows the player

<!-- field-box id="lettering" index="1" -->

```edn [field-box id="lettering" role="properties"]
{"id" "lettering" "index" 1 "name" "3 - Lettering that follows the player" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - Lettering that follows the player" "_tombstone" false "frame" #afield/rect [60.0 660.0 340.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "lettering_code_.kt" "lines" 69 "characters" 3370 "sha256" "c8d862daa16276a4a8cd0ce376e38ea1ff01c0fca8f607076586b0e40d25233d"}]}
```

```kotlin [field-property box="lettering" name="code" path="lettering_code_.kt"]
val said = hear("public/docs/assets/spectral_examples/jabberwocky_carroll_cs_64kb.mp3")

// The melody of the voice: semitones above its middle pitch, averaged over about a syllable of a word.
val middle = said.words.mapNotNull { said.pitchAt((it.start + it.end) / 2) }.sorted().let { it[it.size / 2] }
fun melody(t: Double, word: SpokenWord): Double {
    val near = (-14..14).map { t + it * 0.01 }.filter { it in word.start..word.end }.mapNotNull { said.pitchAt(it) }
    return if (near.isEmpty()) 0.0 else near.map { 12 * log2(it / middle) }.average().coerceIn(-5.0, 5.0)
}

// One letter: when it is said, and how the voice sets it.
class Letter(val glyph: PlacedGlyph, val at: Double, val x: Double, val y: Double, val turn: Double, val size: Double)
class Stanza(val from: Double, val print: TextLayout, val letters: List<Letter>)

val face = typeface("Serif", 64.0)
val across = 390.0 // units per second
val stanzas =
    said.lines.chunked(4).map { lines ->
        val text = lines.joinToString("\n") { line -> line.joinToString(" ") { it.written } }
        val print = layoutText(text, face, lineSpacing = 2.3)
        val glyphs = print.glyphs.filter { !it.text.isBlank() }.iterator()
        val letters = lines.flatMap { line ->
            line.flatMap { word ->
                val mine = List(word.written.length) { glyphs.next() }
                val width = mine.sumOf { it.glyph.advance }
                val room = word.duration * across * 0.9 // the rest is the space after it
                var along = 0.0
                mine.map { g ->
                    val part = (along + g.glyph.advance / 2) / width
                    along += g.glyph.advance
                    val t = word.start + word.duration * 0.9 * part
                    val size = min(0.55 + 1.6 * said.levelAt(t, 0.12), 1.15 * room / width)
                    val slope = melody(t + 0.05, word) - melody(t - 0.05, word)
                    Letter(g, t, (t - line[0].start) * across, -11 * melody(t, word), -atan(slope / 4), size)
                }
            }
        }
        Stanza(lines[0][0].start, print, letters)
    }

val ink = vec(0.92, 0.92, 0.88, 1.0)
val ember = vec(1.0, 0.6, 0.15, 1.0)

/** The stanza being said at [clock]: printed faintly, each letter flying to its place as it is spoken. */
fun page(clock: Double): List<FLine> {
    val stanza = stanzas.lastOrNull { it.from - 0.6 <= clock } ?: stanzas[0]
    for (l in stanza.letters) with(l.glyph) {
        val since = clock - l.at
        val k = ((since + 0.1) / 0.35).coerceIn(0.0, 1.0).smoothstep()
        val hot = if (since < -0.1) 0.0 else exp(-3 * max(0.0, since))
        val swell = (1 - k) + k * l.size * (1 + 0.5 * hot)
        pivot = vec(glyph.advance / 2, 0.0)
        scale = vec(swell, swell)
        rotation = k * l.turn
        offset = vec(k * (l.x - origin.x - glyph.advance / 2), k * l.y)
        color = (ink * (1 - hot) + ember * hot) * vec(1, 1, 1, 0.2 + 0.8 * k)
    }
    return stanza.print.toFLines(filled = true, stroked = false)
}
val frame = LinesFraming.fixed(-30.0, -105.0, 1320.0, 660.0)

var clock = 0.0
displayAudioSamples(
    said.samples,
    said.sampleRate,
    channel = "voice",
    options = AudioVisualizerOptions(onTime = { clock = it }),
)
displayOpen("voice")
loop { lines(page(clock), channel = "page", w = 1320.0, h = 660.0, framing = frame) }
```

## 3. 2 - One line, six readers

<!-- field-box id="six_readers" index="2" -->

```edn [field-box id="six_readers" role="properties"]
{"id" "six_readers" "index" 2 "name" "2 - One line, six readers" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - One line, six readers" "_tombstone" false "frame" #afield/rect [1120.0 60.0 340.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "six_readers_code_.kt" "lines" 39 "characters" 2010 "sha256" "5c2fa33097d383ea029ba0af40b6409f3ba239222a700e0d279ed4c15bd8280e"}]}
```

```kotlin [field-property box="six_readers" name="code" path="six_readers_code_.kt"]
val face = typeface("Serif", 60.0)
val across = 400.0 // units per second

/** A reading in type: each letter stands where it was said, lifted by the pitch and sized by the level. */
fun setByVoice(said: Speech, baseline: Double, ink: Vector4f): List<FLine> {
    val middle = said.words.mapNotNull { said.pitchAt((it.start + it.end) / 2) }.average()
    return said.words.flatMap { word ->
        // Semitones above the reader's middle pitch, averaged over about a syllable of this word.
        fun melody(t: Double): Double {
            val near = (-14..14).map { t + it * 0.01 }.filter { it in word.start..word.end }
            val hz = near.mapNotNull { said.pitchAt(it) }
            return if (hz.isEmpty()) 0.0 else (12 * log2(hz.average() / middle)).coerceIn(-5.0, 5.0)
        }
        val print = layoutText(word.written, face)
        val room = word.duration * across * 0.9 // the rest is the space after it
        print.eachGlyph {
            val part = (origin.x + glyph.advance / 2) / print.advanceWidth
            val t = word.start + word.duration * 0.9 * part
            val size = min(0.55 + 1.6 * said.levelAt(t, 0.12), 1.15 * room / print.advanceWidth)
            pivot = vec(glyph.advance / 2, 0.0)
            scale = vec(size, size)
            rotation = -atan((melody(t + 0.05) - melody(t - 0.05)) / 4)
            offset = vec((t - said.words[0].start) * across - origin.x - glyph.advance / 2, baseline - 9 * melody(t))
            color = ink
        }
        print.toFLines(filled = true, stroked = false)
    }
}

val inks = [vec(0.92, 0.92, 0.88, 1.0), vec(1.0, 0.65, 0.25, 1.0)]
val readers = ["cs", "gmh", "apc", "add1", "ce", "jcj"]
val specimens = readers.mapIndexed { row, who ->
    val said = hear(
        "public/docs/assets/spectral_examples/jabberwocky_readers/$who.mp3",
        text = "The jaws that bite, the claws that catch!",
    )
    setByVoice(said, row * 180.0, inks[row % 2])
}
lines(specimens.flatten(), w = 1100.0, h = 550.0, fitToSize = true)
```

## 4. 1 - A line and its words

<!-- field-box id="words" index="3" -->

```edn [field-box id="words" role="properties"]
{"id" "words" "index" 3 "name" "1 - A line and its words" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - A line and its words" "_tombstone" false "frame" #afield/rect [60.0 60.0 340.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "words_code_.kt" "lines" 13 "characters" 476 "sha256" "f5a161e5ede307b77582145506768d511984637a3d2be9e159e83ef68c41ebca"}]}
```

```kotlin [field-property box="words" name="code" path="words_code_.kt"]
val said = hear(
    "public/docs/assets/spectral_examples/jabberwocky_readers/cs.mp3",
    text = "The jaws that bite, the claws that catch!",
)
val times = List((said.seconds * 100).toInt()) { it * 0.01 }
showSignals(
    "level" to times.map { said.levelAt(it, 0.02) },
    x = times,
    marks = said.words.map { it.text to it.start },
    channel = "main",
    xTitle = "seconds",
)
said.words.forEach { println("%-6s %.2f to %.2f s".format(it.text, it.start, it.end)) }
```

