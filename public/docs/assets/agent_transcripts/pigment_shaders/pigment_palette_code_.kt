// The shaders beneath this box paint with these three. Change them while a sheet is running.
prop(palette) = [Watercolors.ultramarine, Watercolors.cadmiumYellow, Watercolors.quinacridoneRose]
prop<ShaderPigments>(paint) = pigmentsHere("paint") { palette }

// How much paint there is, in µg/mm², where a simulation says 1, and how much of it gathers in the paper's hollows.
prop(strength) = 1.0
prop(grain) = 0.25

// The same calculation in Kotlin. Each pigment gets stronger from left to right, then glazes over the next one.
fun swatches() {
    val paper = Vec4(0.97f, 0.95f, 0.91f, 1f)
    val drawn = mutableListOf<FLine>()
    for (row in 0..2) for (column in 0..5) {
        val amounts = DoubleArray(3) { if (it == row) 0.06 * 2.2.pow(column) else 0.0 }
        val under =
            if (column < 3) paper else paint.over(paper, *DoubleArray(3) { if (it == (row + 1) % 3) 0.6 else 0.0 })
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

controlGroup("pigments") {
    slider("strength", 0.0, 4.0, step = 0.01, initialValue = strength) { strength = it }
    slider("grain", 0.0, 0.6, step = 0.01, initialValue = grain) { grain = it }
    button("ultramarine, cadmium, rose") { down ->
        if (down) paintWith(Watercolors.ultramarine, Watercolors.cadmiumYellow, Watercolors.quinacridoneRose)
    }
    button("viridian, sienna, ultramarine") { down ->
        if (down) paintWith(Watercolors.viridian, Watercolors.burntSienna, Watercolors.ultramarine)
    }
    button("sumi, sienna, rose") { down ->
        if (down) paintWith(Watercolors.sumi, Watercolors.burntSienna, Watercolors.quinacridoneRose)
    }
    colorPicker("my own first pigment", Vector4f(0.1f, 0.45f, 0.5f, 1f)) {
        paintWith(WaterPigment.of("mine", Vec4(it)), palette[1], palette[2])
    }
}
swatches()
