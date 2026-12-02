/*
Counters for the rock field above: read back from the task shader every frame, shown in this box's
panel and printed in the corner of the render window by a fullscreen pass. The pass draws text from
a buffer of glyphs, each a 3 x 5 bitmap in one int (top row in the high bits); the font is below.
*/
val view = fromContext<ClusterLodView>()
val pass = moduleHere {
    depthTest = false
    depthWrite = false
    blend = true
}
val quad = fullscreenTriangle(pass)
pass += "counters" to quad
renderer += "rock-field-counters" to pass

val columns = 34
val rows = 5
val text = defaultBuffer {
    perFrame = true
    size = (columns * rows).ints
}.buffer
quad.viewport = { vec(window.width.toFloat(), window.height.toFloat(), columns.toFloat(), rows.toFloat()) }
quad.text = { text }

val font = mapOf(
    '0' to 0b111_101_101_101_111,
    '1' to 0b010_110_010_010_111,
    '2' to 0b111_001_111_100_111,
    '3' to 0b111_001_111_001_111,
    '4' to 0b101_101_111_001_001,
    '5' to 0b111_100_111_001_111,
    '6' to 0b111_100_111_101_111,
    '7' to 0b111_001_001_001_001,
    '8' to 0b111_101_111_101_111,
    '9' to 0b111_101_111_001_111,
    'A' to 0b111_101_111_101_101,
    'B' to 0b110_101_110_101_110,
    'C' to 0b111_100_100_100_111,
    'D' to 0b110_101_101_101_110,
    'E' to 0b111_100_110_100_111,
    'F' to 0b111_100_110_100_100,
    'G' to 0b111_100_101_101_111,
    'I' to 0b111_010_010_010_111,
    'K' to 0b101_101_110_101_101,
    'L' to 0b100_100_100_100_111,
    'M' to 0b101_111_111_101_101,
    'N' to 0b110_101_101_101_101,
    'O' to 0b111_101_101_101_111,
    'P' to 0b111_101_111_100_100,
    'R' to 0b110_101_110_101_101,
    'S' to 0b111_100_111_001_111,
    'T' to 0b111_010_010_010_010,
    'U' to 0b101_101_101_101_111,
    'W' to 0b101_101_111_111_101,
    'X' to 0b101_101_010_101_101,
    ',' to 0b000_000_000_010_100,
    '.' to 0b000_000_000_000_010,
)
// the glyph bits for each character, carried in float slots (the buffer's bulk write is for floats)
fun glyphs(lines: List<String>) =
    FloatArray(columns * rows) { k ->
        java.lang.Float.intBitsToFloat(
            font[lines.getOrElse(k / columns) { "" }.getOrElse(k % columns) { ' ' }.uppercaseChar()] ?: 0,
        )
    }

var shown = glyphs([])
val sums = LongArray(16)
var lastRead = System.nanoTime()
var lastFrames = renderer.submittedSceneFrames
loop {
    // a read zeroes the counters, so read every frame and add up
    val read = view.readStats()
    for (k in 0 until 16) sums[k] += read[k]
    val now = System.nanoTime()
    if (now - lastRead > 500_000_000L) {
        val frames = maxOf(1L, sums[0])
        val fps = (renderer.submittedSceneFrames - lastFrames) / ((now - lastRead) / 1e9)
        val source = view.dag.indices.size / 3L * view.instanceCount
        val lines = [
            if (view.pixels == 0.0) "BRUTE FORCE, FULL DETAIL" else "CLUSTER CUT ${view.pixels.f1} PX",
            "SOURCE TRIANGLES ${"%,14d".format(source)}",
            "TRIANGLES DRAWN  ${"%,14d".format(sums[2] / frames)}",
            "CLUSTERS DRAWN   ${"%,14d".format(sums[1] / frames)}",
            "FPS ${fps.f1}   ${(1000 / fps).f2} MS",
        ]
        shown = glyphs(lines)
        display("counters", "<pre>" + lines.joinToString("\n") + "</pre>")
        sums.fill(0)
        lastRead = now
        lastFrames = renderer.submittedSceneFrames
    }
    text.write { put(shown) }
    true
}
