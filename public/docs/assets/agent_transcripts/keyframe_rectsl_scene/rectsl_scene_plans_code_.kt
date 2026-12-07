// Two scenes that differ only in numbers and colours, and a third with one more rect.
fun scene(x: Double, w: Double, colour: String, count: Int) =
    "#rectsl\n->wall 16 9 meters\n\"bar\" rect\n  $x 0 ->xy\n  $w 4 ->wh\n  $colour solid ->fill\n;\n" +
        "$count '(\n  \"bar\" ->select clone\n    i 1.5 * $x + 0 ->xy\n) repeat\n"
val narrow = scene(-7.0, 0.4, "0xff3010", 3)
val wide = scene(-6.0, 1.2, "0x1060ff", 7)
val moon = wide + "\"moon\" rect 5 3 ->xy 1 ->square ;\n"

val modes = [CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val text = [Triple("narrow / wide", narrow, wide), Triple("narrow / wide + moon", narrow, moon)].joinToString("\n") {
    (label, a, b) ->
    label +
        "\n" +
        modes.joinToString("") { mode ->
            val plan = planRectSLCodeBlend(a, b, CodeBlendOptions(mode = mode))
            "  " +
                plan.describe().lines().first() +
                "\n" +
                (if (plan.downgraded) "    " + plan.downgradeReason + "\n" else "")
        }
}
val half = planRectSLCodeBlend(narrow, wide, CodeBlendOptions(mode = CodeBlendMode.STATIC)).bake(0.5)
markdown("plans", "~~~\n$text~~~\n\nthe STATIC scene at t = 0.5:\n\n~~~\n$half~~~")
