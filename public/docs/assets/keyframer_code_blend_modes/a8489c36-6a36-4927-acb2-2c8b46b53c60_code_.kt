// Two Kotlin keys written in different boxes: every mode steps, and the plan says why.
val scope = KeyframeScope()
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.MIX)
val here = scope.Key("level" to SourceBackedBlock<Any?>(thisBox.id, "2.0f"))
val there = scope.Key("level" to SourceBackedBlock<Any?>("some_other_box", "8.0f"))
val plan = scope.codeBlendPlans(here, there).getValue("level")
markdown("refusal", "~~~\n${plan.describe()}refusal: ${plan.refusal}\n~~~")
