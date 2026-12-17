val card = cutTexTestCard(64, 64) // barcode, square, disc and a diagonal, 64x64
val opts = CutTexOptions(kernels = 128, iterations = 600)

val plain = card.fitCutTex(opts.copy(cuts = false))
val cut = card.fitCutTex(opts)

showImgGrid(
    "the reference" to cutTexTestCard(256, 256),
    "no cuts ${plain.render().psnr(card).f1} dB" to plain.render(4.0),
    "cuts ${cut.render().psnr(card).f1} dB" to cut.render(4.0),
    "kernels and cuts" to cut.render().drawFLines(cut.kernelFLines(), scale = 4.0, thickness = 1.0),
    columns = 2,
    cellSide = 300,
)
showSignals(
    "no cuts" to plain.losses,
    "cuts" to cut.losses,
    channel = "loss",
    title = "squared error per Adam step",
    xTitle = "step",
    width = 600,
    height = 260,
)
println("edge band: no cuts ${plain.render().edgePsnr(card).f1} dB, cuts ${cut.render().edgePsnr(card).f1} dB")
