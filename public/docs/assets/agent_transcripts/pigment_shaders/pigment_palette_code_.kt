// The shaders beneath this box paint with these three. Change them while a sheet is running.
prop(palette) = [Gouaches.turquoise, Gouaches.naplesYellow, Gouaches.coral]
prop<ShaderPigments>(paint) = pigmentsHere("paint") { palette }

// What they paint on. Gouache is opaque and shows on either; watercolour needs the paper's light behind it.
val black = Vec4(0f, 0f, 0f, 1f)
val paper = Vec4(0.97f, 0.95f, 0.91f, 1f)
prop(ground) = black

// How much paint there is, in µg/mm², where a simulation says 1, and how much of it gathers in the paper's hollows.
prop(strength) = 1.0
prop(grain) = 0.25

// The same calculation in Kotlin. Each pigment gets stronger from left to right, then glazes over the next one.
fun swatches() {
    val drawn = mutableListOf(
        fline {
            rect(-8, -8, 278, 104)
            filled = true
            stroked = false
            color = ground
        },
    )
    for (row in 0..2) for (column in 0..5) {
        val amounts = DoubleArray(3) { if (it == row) 0.06 * 2.2.pow(column) else 0.0 }
        val under =
            if (column < 3) ground else paint.over(ground, *DoubleArray(3) { if (it == (row + 1) % 3) 0.6 else 0.0 })
        drawn += fline {
            rect(column * 44, row * 30, 42, 28)
            filled = true
            stroked = false
            color = paint.over(under, *amounts)
        }
    }
    lines(drawn, channel = "swatches")
}

fun paintWith(vararg pigments: WaterPigment) {
    palette = pigments.toList()
    swatches()
}

fun paintOn(sheet: Vec4) {
    ground = sheet
    swatches()
}

controlGroup("pigments") {
    button("on black") { down -> if (down) paintOn(black) }
    button("on paper") { down -> if (down) paintOn(paper) }
    slider("strength", 0.0, 4.0, step = 0.01, initialValue = strength) { strength = it }
    slider("grain", 0.0, 0.6, step = 0.01, initialValue = grain) { grain = it }
    button("gouache: turquoise, yellow, coral") { down ->
        if (down) paintWith(Gouaches.turquoise, Gouaches.naplesYellow, Gouaches.coral)
    }
    button("gouache: cerulean, white, orange") { down ->
        if (down) paintWith(Gouaches.cerulean, Gouaches.titaniumWhite, Gouaches.cadmiumOrange)
    }
    button("watercolour: ultramarine, cadmium, rose") { down ->
        if (down) paintWith(Watercolors.ultramarine, Watercolors.cadmiumYellow, Watercolors.quinacridoneRose)
    }
    button("watercolour: viridian, sienna, ultramarine") { down ->
        if (down) paintWith(Watercolors.viridian, Watercolors.burntSienna, Watercolors.ultramarine)
    }
    val offered = Vector4f(0.66f, 0.42f, 0.95f, 1f)
    colorPicker("my own first pigment", offered) {
        // The picker reports the colour it opens with too, and that isn't a choice.
        if (it.distance(offered) > 0.01f) paintWith(Gouaches.of("mine", Vec4(it)), palette[1], palette[2])
    }
}
swatches()
