import afield.audio.modal.drumMesh
import afield.audio.modal.drumMeshFitted

/*
Press Alt+D, draw a closed shape with the pencil, press Alt+D again and run this box: your last
stroke is the body. Until you draw one it is a shape we drew. Its modes are found as Eigendrum
finds a drum's, tuned so the lowest is at 270 Hz, and the strings push it at the bridge.
*/
val stroke = notation.strokes.lastOrNull()?.toFLine()
// More cells across is a finer mesh, and much slower: twice as many take about eight times as long.
val mesh = if (stroke != null) drumMeshFitted(stroke, 32) else drumMesh(BowedDocs.drawnOutline, 1.0 / 32)
val modes = mesh.modes(60)

// A little off centre, where more of the modes move.
val body = BowedBody.drawn(modes, bridgeX = mesh.x.average() + 0.035, bridgeY = mesh.y.average(), lowestHz = 270.0)

lines(modes.modeMesh(3), channel = "body", w = 300.0, h = 300.0, fitToSize = true)
val r = bowedRender(9.0, BowedStrings(body = body)) {
    play(pat("<[g3 b3 d4 g4] [a4 fs4 d4 a3] [b3 d4 g4 b4] g4>"), cycles = 4, cps = 0.5, startFrame = 0)
}
showAudio(r, "sound")
println("${body.hz.size} of ${modes.count} modes move at the bridge")
displayOpen("body")
displayOpen("sound")
