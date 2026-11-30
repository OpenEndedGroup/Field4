// The wave's playhead, looping on the audio thread; its height is its pitch.
val wave = StrokePlayheadsDocs.tracks(StrokePlayheadsDocs.readStrokes(thisBox)).first { it.name == "wave" }
val seq = StrokePlayheads([wave], MeetingRule.Crossing(windowBeats = 1.0))
val voice = wave.liveVoice(top = 40.0, bottom = 440.0, bpm = 120.0)
controlGroup {
    checkbox("redrawn") { on ->
        seq.restroke(
            "wave",
            if (on) StrokePlayheadsDocs.redrawnWave() else StrokePlayheadsDocs.strokes().getValue("wave"),
        )
    }
}
audio(voice, gain = 0.5f)
