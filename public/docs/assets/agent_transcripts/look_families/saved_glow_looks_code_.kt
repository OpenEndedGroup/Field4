val glow = Structure()
val glowLooks = "glow-family-looks".path
@exported
val keyframeScope = KeyframeScope(schemaVersion = 1)
listOf("radius", "intensity", "falloff").forEach { keyframeScope.target("glow@$it", glow) }

val samples = linkedMapOf(
    "soft" to listOf(3f, 0.20f, 1.5f),
    "hot" to listOf(3f, 0.80f, 1.5f),
    "warm-low" to listOf(5f, 0.35f, 1.2f),
    "warm-mid" to listOf(6f, 0.52f, 1.1f),
    "warm-high" to listOf(7f, 0.68f, 0.8f),
    "wide" to listOf(12f, 0.30f, 2.2f),
    "pin" to listOf(1f, 0.54f, 0.6f),
    "halo" to listOf(9f, 0.61f, 1.7f),
)
samples.forEach { (name, v) ->
    glow.bind("radius") { v[0] }
    glow.bind("intensity") { v[1] }
    glow.bind("falloff") { v[2] }
    keyframeScope.capture().save(glowLooks.resolve("$name.json"), name)
}
println("saved ${samples.size} looks in $glowLooks")
