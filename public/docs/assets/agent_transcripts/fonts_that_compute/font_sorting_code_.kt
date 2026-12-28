val sorted = makeFont("Sorted") {
    take(typeface("SansSerif"), " ")
    val letter = take(typeface("SansSerif"), 'a'..'z')
    repeat(12) { pass ->
        step("pass ${pass + 1}") {
            for (n in 0..24) letter[n + 1..25] + letter[n] becomes letter[n] + letter[n + 1..25]
        }
    }
}
val words = "listen silent enlist tinsel"
showText(sorted.typeface(60).layout(words), channel = "typed", title = words, width = 900, height = 110)
showTrace(sorted.trace("listen"), width = 620)
println(sorted)
