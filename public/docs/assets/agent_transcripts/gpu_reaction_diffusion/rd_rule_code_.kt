/*
One rule from the GPU reaction-diffusion catalogue. Change the first line to another:
RD_GRAY_SCOTT, RD_BRUSSELATOR, RD_BARKLEY, RD_SCHNAKENBERG, RD_GIERER_MEINHARDT,
RD_FITZHUGH_NAGUMO or RD_GINZBURG_LANDAU. Hold the left button over the window to stamp.
*/
val rule = RD_GRAY_SCOTT

rdClear()
val rd = ReactionDiffusionGpu(rule, width = 384, height = 256)
rd.autoSubsteps = true // as many steps a frame as keep the frame rate up
rd.installInto()
rd.followPointer()
rdControls(rd)
prop<ReactionDiffusionGpu>(rdEngine) = rd
println(rule.name + ", parameters " + rule.params.map { it.name } + ", presets " + rule.presets.keys)
