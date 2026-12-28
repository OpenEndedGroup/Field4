package afield.audio.synth

import afield.ai.models.PythonWorker
import java.io.File
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.*

/**
 * [hear] against a stand-in word timer: a short Python script that speaks `word_worker.py`'s protocol and
 * gives every word a quarter of a second. No model runs here, so this pins what Field does with the
 * times (words, lines, pattern, saved files, errors), not how good they are; `dev_docs/HEAR_WORD_TIMES.md`
 * has that, measured with the real model.
 */
class HearTest {
    private val dir = Files.createTempDirectory("hear-test").toFile()
    private val savedCommand = WordTimer.workerCommand

    @AfterTest fun tearDown() {
        WordTimer.stop()
        WordTimer.workerCommand = savedCommand
        dir.deleteRecursively()
    }

    private fun standIn(body: String) {
        val script = File(dir, "worker.py").apply { writeText("import json, sys\n$body\n") }
        WordTimer.stop()
        WordTimer.workerCommand = { listOf(if (File("/usr/bin/python3").canExecute()) "/usr/bin/python3" else "python3", "-u", script.path) }
    }

    /** Quarter-second words of the given text, or of "what was said". */
    private fun quarterSecondWords() = standIn("""
        print(json.dumps({"ready": True, "backend": "stand-in"}))
        for line in sys.stdin:
            r = json.loads(line)
            text = r["text"] or "what was said"
            words = [{"text": w, "start": i * 0.25, "end": i * 0.25 + 0.2} for i, w in enumerate(text.split())]
            print(json.dumps({"id": r["id"], "ok": True, "text": text, "words": words, "note": "", "backend": "stand-in"}))
    """.trimIndent())

    /** Three seconds of a 220 Hz tone that is silent in its second second. */
    private fun tone(rate: Int = 22_050) = FloatArray(3 * rate) { i ->
        if (i / rate == 1) 0f else (0.5 * sin(2 * PI * 220 * i / rate)).toFloat()
    }

    private fun recording(name: String = "poem.wav", rate: Int = 22_050) = File(dir, name).apply {
        writeBytes(Speech("", "", tone(rate), rate, emptyList(), emptyList(), 0.0).wav())
    }

    private val poem = "\n  \"Beware the Jabberwock,\nmy son!\n\n  He ran -- "

    @Test
    fun `a given text comes back word for word, with its lines`() {
        quarterSecondWords()
        // Not English, so that no pronouncing dictionary is fetched.
        val said = hear(recording().path, text = poem.replace(" -- ", ""), language = "de")
        assertEquals(listOf("Beware", "the", "Jabberwock", "my", "son", "He", "ran"), said.words.map { it.text })
        assertEquals(listOf("\"Beware", "the", "Jabberwock,", "my", "son!", "He", "ran"), said.words.map { it.written })
        assertEquals(listOf(3, 2, 2), said.lines.map { it.size })
        assertEquals(0.5, said.words[2].start, 1e-9)
        assertEquals(22_050, said.sampleRate)
        assertEquals(3.0, said.seconds, 0.05)
        assertEquals("poem", said.voice)
        val onsets = said.pattern().events(PatArc(PatQ.ZERO, PatQ.ONE)).filter { it.hasOnset }
        assertEquals(said.words.map { it.text }, onsets.map { it.value })
    }

    @Test
    fun `without a text it says what was said`() {
        quarterSecondWords()
        assertEquals(listOf("what", "was", "said"), hear(recording().path, language = "de").words.map { it.text })
        assertEquals("what was said", hear(tone(), 22_050, language = "de").text)
    }

    @Test
    fun `kept times are read back without the model, for that recording and text only`() {
        quarterSecondWords()
        val file = recording()
        hear(file.path, text = "one two three", language = "de", keep = true)
        val saved = File(dir, "poem.words.json")
        assertTrue(saved.isFile)
        // A time corrected by hand.
        saved.writeText(saved.readText().replaceFirst("0.25", "0.3"))

        standIn("print(json.dumps({'ready': False, 'error': 'the model ran'}))")
        assertEquals(0.3, hear(file.path, text = " one\n two three", language = "de").words[1].start, 1e-9)
        assertEquals("one two three", hear(file.path, language = "de").text)
        assertFailsWith<IllegalStateException> { hear(file.path, text = "four five", language = "de") }
        file.appendBytes(ByteArray(2))
        val changed = assertFailsWith<IllegalStateException> { hear(file.path, text = "one two three", language = "de") }
        assertTrue("the model ran" in changed.message.orEmpty(), changed.message)
    }

    @Test
    fun `missing packages and a wrong text are said plainly`() {
        // The real worker, on a Python whose torch cannot be imported.
        val stubs = File(dir, "stubs").apply { mkdirs() }
        File(stubs, "numpy.py").writeText("")
        File(stubs, "torch.py").writeText("raise ImportError(\"No module named 'torch'\")\n")
        val worker = PythonWorker.script("word_worker.py").absolutePath
        WordTimer.stop()
        WordTimer.workerCommand = { listOf("/usr/bin/env", "PYTHONPATH=$stubs", "python3", "-u", worker) }
        val missing = assertFailsWith<IllegalStateException> { hear(recording().path, language = "de") }.message.orEmpty()
        assertTrue("Words cannot be timed" in missing && "uv sync --inexact --group hear" in missing, missing)

        standIn("""
            print(json.dumps({"ready": True, "backend": "stand-in"}))
            for line in sys.stdin:
                print(json.dumps({"id": json.loads(line)["id"], "ok": False, "error": "the text does not match the recording"}))
        """.trimIndent())
        val wrong = assertFailsWith<IllegalStateException> { hear(recording().path, text = "no", language = "de") }
        assertEquals("the text does not match the recording", wrong.message)
        assertFailsWith<IllegalArgumentException> { hear(File(dir, "absent.wav").path) }
    }

    @Test
    fun `level, pitch and a clip read the recording`() {
        quarterSecondWords()
        val said = hear(recording().path, text = "a b c d e f g h i j", language = "de")
        assertTrue(said.levelAt(0.5) > 0.9, "${said.levelAt(0.5)}")
        assertTrue(said.levelAt(1.5) < 0.01, "${said.levelAt(1.5)}")
        assertEquals(220.0, said.pitchAt(0.5)!!, 2.0)
        assertNull(said.pitchAt(1.5))
        val part = said.clip(1.0, 2.0)
        assertEquals(1.0, part.seconds, 0.01)
        assertEquals(listOf("e", "f", "g", "h"), part.words.map { it.text })
        assertEquals(0.0, part.words[0].start, 1e-3)
        assertEquals(listOf(0, 1, 2, 3), part.words.map { it.index })
    }

    @Test
    fun `a mono recording decodes at its own rate`() {
        // 16-bit PCM needs no conversion at all, and an MP3 decodes to planar floats at the rate asked for.
        val (pcm, rate) = decodeMono(recording(rate = 16_000), null)
        assertEquals(16_000, rate)
        val expected = tone(16_000)
        assertTrue(pcm.indices.all { abs(pcm[it] - expected[it]) < 1e-3 })
        val (voice, own) = decodeMono(File("public/docs/assets/spectral_examples/jabberwocky_readers/ce.mp3"), null)
        assertEquals(22_050, own)
        assertEquals(5.5, voice.size.toDouble() / own, 0.2)
        assertTrue(voice.maxOf { abs(it) } in 0.05f..1f)
    }
}
