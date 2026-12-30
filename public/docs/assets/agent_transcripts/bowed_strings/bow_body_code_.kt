import afield.audio.modal.drumMesh

/*
The body is whatever you draw. Change the outline and run: its modes are found as Eigendrum
finds a drum's, tuned so the lowest is at 270 Hz, and the strings push it at the bridge.
*/
val outline = BowedDocs.violinOutline
val modes = drumMesh(outline, 0.05).modes(60)
val body = BowedBody.drawn(modes, bridgeX = 0.28, bridgeY = 0.45, lowestHz = 270.0)

lines(modes.modeMesh(3), channel = "body", w = 300.0, h = 300.0, fitToSize = true)
val r = bowedRender(9.0, BowedStrings(body = body)) {
    play(pat("<[g3 b3 d4 g4] [a4 fs4 d4 a3] [b3 d4 g4 b4] g4>"), cycles = 4, cps = 0.5, startFrame = 0)
}
showAudio(r, "sound")
println("${body.hz.size} of ${modes.count} modes move at the bridge")
displayOpen("body")
displayOpen("sound")
