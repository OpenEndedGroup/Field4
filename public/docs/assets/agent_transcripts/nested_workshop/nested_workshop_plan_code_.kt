// Read the nesting back: nested is what a box holds, nestedIn what holds it.
val workshop = thisBox.named("Workshop")
val bench = workshop.nested.single()
val sketches = bench.nested.map { it.name }.sorted()
markdown(
    """
    | box | nested in | holds |
    | --- | --- | --- |
    | Workshop | ${workshop.nestedIn?.name ?: "the canvas"} | ${workshop.nested.joinToString { it.name }} |
    | Bench | ${bench.nestedIn?.name} | ${sketches.joinToString()} |
    """.trimIndent(),
)
check(bench.name == "Bench" && bench.nestedIn == workshop) { "Bench should be nested in Workshop" }
check(sketches == ["Sketch A", "Sketch B"]) { "Bench should hold the two sketches, holds $sketches" }
check(workshop.layers == "default,show") { "Workshop should be on default and show, is on ${workshop.layers}" }
