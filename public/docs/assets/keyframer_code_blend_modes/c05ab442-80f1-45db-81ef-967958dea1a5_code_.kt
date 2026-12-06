// Two sourceBlock looks: different numbers, and a + that becomes a -. Each mode at t = 0.5.
val scope = KeyframeScope()
val quiet = scope.Key("level" to sourceBlock { 2.0f * 3.0f + 1.0f })
val loud = scope.Key("level" to sourceBlock { 8.0f * 3.0f - 5.0f })
val modes = [CodeBlendMode.STEP, CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val rows = modes.map { mode ->
    scope.codeBlend = CodeBlendOptions(mode = mode)
    val half = scope.interpolate(quiet, loud, 0.5).values["level"] as SourceBackedBlock<*>
    "| `$mode` | ${scope.codeBlendPlans(quiet, loud).getValue("level").effectiveMode} | ${half()} |"
}
markdown("blocks", "| asked | delivered | value at t = 0.5 |\n|---|---|---|\n" + rows.joinToString("\n"))
