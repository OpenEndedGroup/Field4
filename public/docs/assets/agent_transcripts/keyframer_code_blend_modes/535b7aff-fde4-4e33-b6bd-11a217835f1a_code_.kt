// Two StackSL looks: different numbers, and fbm against noise. What each mode makes of them.
val warm = "uv 3.0 * fbm 0.15 +"
val cool = "uv 8.0 * noise 0.45 +"
val modes = [CodeBlendMode.STEP, CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val text =
    modes.joinToString("\n") { mode ->
        val plan = planStackSLCodeBlend(warm, cool, CodeBlendOptions(mode = mode))
        val program = when (plan.effectiveMode) {
            CodeBlendMode.STEP -> warm
            CodeBlendMode.STATIC -> plan.bake(0.5)
            else -> plan.runtimeSource
        }
        "${plan.describe()}  program at t = 0.5: $program\n"
    }
markdown("stacksl", "~~~\n$text~~~")
