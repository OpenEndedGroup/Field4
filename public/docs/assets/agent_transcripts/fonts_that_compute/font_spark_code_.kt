val face = typeface("SansSerif")
val spark = makeFont("Spark") {
    take(face, ' '..'~')
    val digit = anyOf('0'..'9')
    val letter = anyOf('a'..'z') or anyOf('A'..'Z')

    fun height(n: Int) = -60.0 - n * 75

    // A bar for each digit. The start and stop glyphs take the place of the brackets.
    val start = blank("start", advance = 60)
    val stop = blank("stop", advance = 60)
    val bar =
        glyphs("bar", 10, advance = 130) { n ->
            fline { data("m l+", [vec(15, 0), vec(115, 0), vec(115, height(n)), vec(15, height(n))]) }
        }
    step("bars") {
        // The bracket of x[12] belongs to the x.
        leave(anyOf("[")) after letter
        anyOf("[") becomes start before digit
        digit becomes bar after (start or bar)
        anyOf("]") becomes stop after bar
    }

    // A line needs to know where it is going: one glyph for every pair of neighbouring digits.
    val begin = blank("begin", advance = 90)
    val end = blank("end", advance = 60)
    val link =
        glyphs("link", 100, advance = 150) { n ->
            fline {
                moveTo(0, height(n / 10))
                lineTo(150, height(n % 10))
                thickness = 44.0
            }
        }
    val last = glyphs("last", 10, advance = 60) { n -> textCircle(62, vec(0, height(n))) }
    step("lines") {
        anyOf("{") becomes begin before digit
        for (n in digit.indices) digit becomes link[n..99 step 10] after (begin or link) before digit[n]
        digit becomes last after (begin or link)
        anyOf("}") becomes end after last
    }
}

val note =
    """
    Rain in the last fortnight [02590431000276], and
    the tide at the bridge {135788754210124578875}.
    An array is still an array: x[12] = 7, {a: 1}""".trimIndent()
showFigure(typeTester(spark to note, size = 40), channel = "type here", width = 1000, height = 235)
println(spark)
