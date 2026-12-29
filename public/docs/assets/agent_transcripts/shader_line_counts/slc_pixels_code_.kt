import afield.graphics.shader.*

// Light the pixels of "the stones" that reach this line of its shader. Try "inside a stone", or "light +=".
val find = "return GAVE_UP"

val stones = named("the stones")
val line = stones.fragment!!.lines().indexOfFirst { find in it } + 1
val counts = stones.shaderLineCountsHere(highlights = true)
reloadShader(stones)
counts.highlight(line)

loop {
    if (renderer.frameCounter % 30 == 0L) {
        markdown("reached", "`$find` is reached **${counts.count(line)}** times by ${counts.runs()} pixels")
    }
}
