val sorted = makeFont("Sorted") {
    take(typeface("SansSerif"), " ")
    val letter = take(typeface("SansSerif"), 'a'..'z')
    repeat(12) { pass ->
        step("pass ${pass + 1}") {
            for (n in 0..24) letter[n + 1..25] + letter[n] becomes letter[n] + letter[n + 1..25]
        }
    }
}
showFigure(
    typeTester(sorted to "listen silent enlist tinsel", size = 56),
    channel = "type here",
    width = 900,
    height = 160,
)
showTrace(sorted.trace("listen"), width = 620)
println(sorted)
