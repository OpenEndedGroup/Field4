# How the 8087 Takes a Logarithm

The Intel 8087 floating-point coprocessor (1980) computes a logarithm without multiplying. It
multiplies its argument by factors of the form 1 + 2^-k, each of which is a shift and an add, until
the product reaches 1, and adds up a stored table of ln(1 + 2^-k) as it goes. Henry Briggs used
the same idea to build his tables of logarithms in 1617. Ken Shirriff's
[The Intel 8087 chip: logarithm algorithms](http://www.righto.com/2026/12/intel-8087-logarithm-microcode.html)
reads the method out of the chip's microcode, and has the
[die photos](http://www.righto.com/2026/12/intel-8087-logarithm-microcode.html) that show the
constant ROM holding the table.

`afield.lang.emu` has the method as [`Briggs8087`](reference/index.md). It is written in the
arithmetic the chip uses: integers with 64 fractional bits, the width of the 8087's significand.
`trace(x, stages)` runs it on one argument and keeps every step. `staircase()` draws the run,
`errorCurve()` measures it against a 60-digit reference, and `rotation()` runs the same loop as a
CORDIC rotation for sine and cosine.

## Shift, add, and look up

Take m = 0.73. Multiplying by 1 + 2^-1 = 1.5 gives 1.095, which is past 1, so that factor is
skipped. 1 + 2^-2 gives 0.9125, which is still below 1, so the factor is used and ln 1.25 goes
into the sum. Then k = 3, 4, and so on. Each multiplication is `product + (product >> k)`, and
each stage either uses its factor or skips it, which makes one quotient bit. When the product gets
to 1, the sum of the table entries is −ln 0.73.

The figure plots both quantities on a log scale of the distance each still has to go. The wide
amber staircase is the product, the cyan one on top of it is the sum, and the row of lamps shows
which factors were used. The two gaps stay almost equal all the way, because ln(1 − e) is close
to −e. A stage that uses its factor closes the gap by about a bit or more; a stage that skips it
leaves the gap where it was, which is the long flat step from k = 6 to 10 for 0.73. Drag
`stages shown` to step through the run:

```diffstatic_runner {data-lang=kotlin screenshot="assets/intel_8087_logarithm/staircase.png" capture="box" open-outputs="true" wait="4.0" padding="20" embed=true alt="Two staircases on a dark background climbing from lower left to upper right, a wide amber one for the product approaching 1 and a thin cyan one on top of it for the sum of table logarithms approaching minus ln 0.73, bright for the first ten stages and faint for the rest. Beneath them is a row of sixteen green lamps, lit where a factor one plus two to the minus k was used, with a slider labelled stages shown"}
:::static
import afield.lang.emu.*

val x = 0.73
val run = Briggs8087.trace(x, stages = 16)

println("factors used, k = 1..16: " + run.factors)
println("table sum alone   " + run.cordicOnly + "   (remainder e = " + run.remainder + ")")
println("with correction   " + run.corrected)
println("kotlin ln         " + ln(x))
println("64-bit result     0x" + run.correctedFixed.toString(16))

fun draw(shown: Int) = lines(run.staircase(shown), w = 620.0, h = 380.0)

controlGroup("Pseudo-division") {
    slider("stages shown", min = 0.0, max = 16.0, initialValue = 10.0) { draw(it.toInt()) }
}
displayOpen("Pseudo-division")
draw(10)
```

The sum stops short by the remainder. After 16 stages the product is 1 − e, with e below
2^-15, so the table sum alone is good to about 15 bits, which is what Shirriff's worked example
gets for 0.73.

## The table

Each stage needs one constant, ln(1 + 2^-k). The 8087 keeps fourteen of them (as base-2
logarithms) in its constant ROM. Briggs computed his by taking repeated square roots by hand.
From about k = 20 onwards, ln(1 + 2^-k) is so close to 2^-k that a table hardly needs the entry:

```diffstatic_runner {data-lang=kotlin screenshot="assets/intel_8087_logarithm/table.png" capture="box" open-outputs="true" wait="3.0" padding="20" embed=true alt="A Markdown table with columns k, factor, ln of one plus two to the minus k, and the ratio of that logarithm to two to the minus k, which starts at 0.81 for k equals 1 and approaches 1 as k grows"}
:::static
import afield.lang.emu.*

val rows = (1..16).joinToString("\n") { k ->
    val factor = 1.0 + Math.scalb(1.0, -k)
    val entry = Briggs8087.tableValue(k)
    "| $k | $factor | ${"%.17f".format(entry)} | ${"%.6f".format(entry / Math.scalb(1.0, -k))} |"
}
markdown("table", "| k | 1 + 2^-k | ln(1 + 2^-k) | ln(1 + 2^-k) / 2^-k |\n|---|---|---|---|\n" + rows)
```

## The rational step

The 8087 does not run 64 stages. It stops after about sixteen, while the remainder e is still
small, and computes ln(1 − e) with a rational function. When e is below 2^-16 a low-order
rational is already exact to the last bit. Here that is −2·atanh(z), with z = e / (2 − e) and
atanh z ≈ z(15 − 4z²) / (15 − 9z²), all in the same 64-bit fixed point. The figure takes the worst
error over 40 arguments across [0.5, 1) and plots it against the number of stages. The table sum
alone (amber) gains one bit a stage. With the correction (cyan) the error falls about seven times
as fast, and reaches the last few bits of the mantissa, near 2^-64, after about eight stages:

```diffstatic_runner {data-lang=kotlin screenshot="assets/intel_8087_logarithm/error.png" capture="box" open-outputs="true" wait="6.0" padding="20" embed=true alt="Error on a log scale from 2 to the 0 at the top to 2 to the minus 68 at the bottom against stages 1 to 24. The amber line for the table sum alone falls in a straight diagonal of one bit per stage; the cyan line with the rational correction falls steeply and flattens at the bottom near 2 to the minus 64 after about eight stages"}
:::static
import afield.lang.emu.*

lines(Briggs8087.errorCurve(maxStages = 24, samples = 40), w = 620.0, h = 320.0)

for (stages in [4, 8, 16]) {
    val raw = Briggs8087.errorUlps(0.61, stages, correct = false)
    val corrected = Briggs8087.errorUlps(0.61, stages, correct = true)
    println("ln 0.61, $stages stages: sum alone off by $raw, corrected off by $corrected units of 2^-64")
}
```

Arguments outside [0.5, 1) are split into m · 2^n first, and n · ln 2 is added at the end. The
8087 handles the exponent separately in the same way. `Briggs8087Test` checks the corrected
result against Kotlin's `ln` and against the 60-digit reference: over 200 arguments and the edge
cases (1, 2, 10^±30) the worst error is a few units of 2^-64.

## The same loop, turned sideways

Jack Volder's CORDIC (1959) uses the same shift-and-add stage to rotate a vector. Turning
(x, y) by ±atan(2^-k) is `x − d·(y >> k)`, `y + d·(x >> k)` up to a constant scale, and the
table holds atan(2^-k) instead of ln(1 + 2^-k). Each stage turns towards the target angle, so the
vector closes in on it from alternate sides. Start at length 1/K, which cancels the scale every
stage adds, and the vector finishes as (cos θ, sin θ). Drag `stage` to watch it close in:

```diffstatic_runner {data-lang=kotlin screenshot="assets/intel_8087_logarithm/rotation.png" capture="box" open-outputs="true" wait="4.0" padding="20" embed=true alt="A unit circle on a dark background with a thin grey line at the target angle of one radian and a fan of amber vectors from the centre, faint for early stages, swinging back and forth across the target, with the latest vector bright and almost on it; text gives the angle still to go and the current cosine and sine"}
:::static
import afield.lang.emu.*

val theta = 1.0

fun draw(shown: Int) = lines(Briggs8087.rotationDrawing(theta, shown = shown, stages = 24), w = 380.0, h = 380.0)

controlGroup("CORDIC rotation") {
    slider("stage", min = 0.0, max = 24.0, initialValue = 6.0) { draw(it.toInt()) }
}
displayOpen("CORDIC rotation")
draw(6)

val (s, c) = Briggs8087.sinCos(theta, stages = 50)
println("50 stages: sin " + s + " (error " + (s - sin(theta)) + "), cos " + c + " (error " + (c - cos(theta)) + ")")
```

The 8087's trigonometric functions are said to use CORDIC. Its logarithm does not use the
original hyperbolic CORDIC; it uses the Briggs and Meggitt method shown above.

??? aside "Briggs, Meggitt and Feynman"
    Briggs published the 1617 table *Logarithmorum chilias prima*, and the radix method behind it
    in *Arithmetica Logarithmica* (1624). J. E. Meggitt's 1962 IBM paper on pseudo-division
    generalised it, using factors 1 + 10^-n for decimal machines. The 8087 uses the binary form.
    A story told by Danny Hillis in 1989 credits Richard Feynman with inventing the method at Los
    Alamos. Shirriff argues that this is unlikely, and suggests "Briggs' algorithm" as the
    better name. This page reimplements the textbook algorithm. The text and photographs of
    Shirriff's post are CC BY-SA and none of them are copied here.

## Where to go next

* Open the [intel_8087_logarithm](agent_transcripts.md#intel_8087_logarithm) starting point for
  the staircase, the error curve and the rotating vector with their sliders.
* [The Manchester Baby](manchester_baby.md) for a whole 1948 computer, and an 8080, in a box.
* Ken Shirriff's [8087 logarithm post](http://www.righto.com/2026/12/intel-8087-logarithm-microcode.html)
  for the microcode, the constant ROM and the die.
