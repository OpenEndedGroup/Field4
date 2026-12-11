/*
The test card: four outputs side by side and two eyes over-under (left eye on top), drawn by the
`wall` box's renderer.

Each output shows its number (1-4) in both eyes and the eye ("L" top, "r" bottom, tinted apart), a
256/1024-pixel grid, a 1-pixel border at every output and eye edge, a circle (round = square
pixels), two grey ramps, colour bars, and a centre cross shifted left and right in the two eyes
(stereo pairing). A white bar sweeps across all four outputs every four seconds and a counter
shows the frame number: the bar should cross output edges without a break or a tear.

The second ramp is a tenth of the first, from mid grey up, stretched across the panel: an 8-bit
path shows about 26 steps in it, a 10-bit one about 102.

Below the ramps, in each eye, the ring: one dark grey ramp rising and falling once round all four
outputs, turning once a minute, in two stripes. The upper one, marked 8, is rounded to 8 bits in the
shader; the lower, marked 10, is sent as it is. On the wall at depth 30 the upper shows bands about
100 pixels wide and the lower bands a quarter of that; on an 8-bit path they look the same.

The card is this box's `fragment` property (open it with the editor's property switcher, `f1` or
`ctrl-P`); edit it and reload (`alt-r`).
*/
val start = System.nanoTime()

renderer += moduleHere {
    depthTest = false
    +Mesh("card") {
        // Three vertices and no index buffer: the vertex shader makes them one triangle over the window.
        set(3, 0) {}
        width = { window.width.toFloat() }
        height = { window.height.toFloat() }
        outputs = { 4f }
        time = { ((System.nanoTime() - start) / 1e9).toFloat() }
        frame = { renderer.frameCounter.toInt() }
        // A 10-bit swapchain takes the card's values as they are; an sRGB one is given them decoded.
        tenBit = { if (renderer.swapChain.tenBit) 1 else 0 }
    }
}
