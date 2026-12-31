// Launch for a four-second count of scene submissions, including presentation pacing.
val r = renderer
frames {
    val begin = System.nanoTime()
    val before = r.submittedSceneFrames
    while (System.nanoTime() - begin < 4_000_000_000L)
        if (!frame()) return@frames
    val elapsed = (System.nanoTime() - begin) * 1e-9
    val count = r.submittedSceneFrames - before
    println("$count scenes in ${elapsed.f2} s  ·  ${(count/elapsed).f1} fps  ·  ${r.window.width} × ${r.window.height}")
}
