/*
Smoke rising in a closed box. Every frame the velocity is carried along by itself,
pushed up by heat and down by the smoke's weight, and then made divergence-free by
a pressure solve: the Jacobi sweeps find the pressure whose gradient cancels every
cell's net inflow or outflow. Turn the sweeps down to 0 and the smoke stops
behaving like a fluid: nothing pushes back, so it piles up instead of rolling.
The grid is 256 x 384 cells, half the window's pixels on each side.
*/
prop<ShaderSmokeSystem>(smoke) = ShaderSmokeSystem() {
    width = 256
    height = 384
    pressureIterations = 40
}

// this installs the editable velocity step in this box's fragment tab
smoke.installInto()

slider("pressure sweeps", min = 0.0, max = 200.0, step = 1.0, initialValue = 40.0) {
    smoke.settings.pressureIterations = it.toInt()
}
// 0 Jacobi sweeps, 1 multigrid V-cycles (two per frame by default)
slider("pressure solver", min = 0.0, max = 1.0, step = 1.0, initialValue = 0.0) {
    smoke.settings.pressureSolver = SmokePressureSolver.entries[it.toInt()]
}
slider("buoyancy", min = 0.0, max = 0.05, step = 0.001, initialValue = 0.012) {
    smoke.settings.buoyancy = it.toFloat()
}
slider("vorticity confinement", min = 0.0, max = 1.0, step = 0.01, initialValue = 0.25) {
    smoke.settings.vorticity = it.toFloat()
}
// 0 smoke, 1 density, 2 temperature, 3 velocity, 4 pressure, 5 divergence, 6 curl
slider("view", min = 0.0, max = 6.0, step = 1.0, initialValue = 0.0) {
    smoke.settings.view = SmokeView.entries[it.toInt()]
}
