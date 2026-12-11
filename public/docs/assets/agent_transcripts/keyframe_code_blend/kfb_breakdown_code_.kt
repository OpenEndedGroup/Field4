/*
A code keyframe is a program. Two of them have no midpoint in general — half a program
is not a program — so a keyframe blend steps them. Unless they differ only in numbers,
which is the case worth finding, because that is the case a person authoring two looks
for one patch keeps producing.
*/
val warm = "uv 3.0 * fbm 0.15 + [1.0,0.55,0.2] *"
val cool = "uv 8.0 * fbm 0.45 + [0.2,0.5,1.0] *"

val plan = planStackSLCodeBlend(warm, cool, CodeBlendOptions(mode = CodeBlendMode.RUNTIME))
println(plan.describe())
println("blendable=" + plan.blendable + "  runtimeCapable=" + plan.runtimeCapable)
println()

/*
One program, for every t. Each moving literal became a push of both endpoints, a read of
the blend push constant, and `mix` — which leaves one value on the stack, exactly as the
literal it replaced did, so the surrounding stack arithmetic is untouched.
*/
println("the one program a runtime blend runs:")
println(plan.runtimeSource)
println()

/*
A changed word. `elsewhere` swaps one token, `noise` for `fbm`: that is a different op,
not a moving literal. The blend forks it: both words run on the same input (`dup` and
`swap` give each a copy) and `mix` blends what they return. The compiler checks the
fork reproduces each look exactly before the plan accepts it.
*/
val elsewhere = "uv 3.0 * noise 0.15 + [1.0,0.55,0.2] *"
val forked = planStackSLCodeBlend(warm, elsewhere, CodeBlendOptions(mode = CodeBlendMode.RUNTIME))
println(forked.describe())
println(forked.runtimeSource)
println()

/*
And the refusal. Inside a `: definition ;` there is no fork, so the same change steps
from one program to the other instead of interpolating.
*/
val defined = planStackSLCodeBlend(
    ": tone uv 3.0 * fbm ; tone",
    ": tone uv 3.0 * noise ; tone",
    CodeBlendOptions(mode = CodeBlendMode.RUNTIME),
)
println(defined.describe())

display(plan)
