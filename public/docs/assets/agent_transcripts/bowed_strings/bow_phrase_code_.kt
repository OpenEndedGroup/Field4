// A stroke to a note, down-bow and up-bow by turns, with a little vibrato from the left hand.
val tune = pat("<[g3 b3 d4 g4] [a4 fs4 d4 a3] [b3 d4 g4 b4] g4>")
val vibrato = Param(0f).modulate(SineOsc(freq = Param(5.5f)) * 0.18f)
val r = bowedRender(9.0, BowedStrings(pitch = vibrato)) { play(tune, cycles = 4, cps = 0.5, startFrame = 0) }
showAudio(r, "phrase")
displayOpen("phrase")
