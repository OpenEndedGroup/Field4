val card = cutTexTestCard(64, 64)
card.fitCutTex(CutTexOptions(kernels = 128, iterations = 600)) { step, fit ->
    if (step % 25 == 0 || step == fit.options.iterations - 1) {
        showImgGrid(
            "step $step: ${fit.render().psnr(card).f1} dB" to fit.render(4.0),
            "kernels" to fit.render().drawFLines(fit.kernelFLines(), scale = 4.0, thickness = 1.0),
            columns = 2,
            cellSide = 300,
        )
    }
    true
}
