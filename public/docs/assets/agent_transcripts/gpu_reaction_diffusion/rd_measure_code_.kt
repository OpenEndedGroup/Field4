// pauses the GPU for a few frames, reads the state and measures the rule's primary field;
// inside frames { } so the renderer keeps running while this waits for it
frames {
    val s = snapshot(rdEngine)
    println(s.toString() + ", " + rdEngine.substeps + " steps a frame: " + s.morphology())
    showImg(s.field().colormap("magma").upscaleNearest(2))
}
