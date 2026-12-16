/*
Random search over the rule's first two parameters: each sample restarts the rule, lets the
GPU take 3000 steps, reads it back and scores it from morphology(). Blank, saturated and
exploded fields score zero. The engine is left on the best sample.
*/
val vary = rdEngine.rule.params.take(2).map { it.name }
frames {
    val results = rdSearch(rdEngine, samples = 12, steps = 3000, vary = vary) { n, r -> println("" + n + ": " + r) }
    showImg(
        montage(
            results.take(8).map { r -> ("score " + r.score.f2) to r.field.colormap("magma").upscaleNearest(1) },
            columns = 4,
            cellSide = 200,
        ),
    )
}
