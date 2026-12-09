/*
Stereo particles across the wall, one card per eye: the settings every box beneath reads.

Card A (the RTX PRO 6000 at 01:00, which drives the wall) simulates the particles, keeps each one's
recent positions in a ring, draws the left eye and shows both eyes, left above right, in one window
covering the wall. Card B (03:00, which drives nothing) is sent the particles, builds the same rings,
draws the right eye and sends the image back. The particles cross the PCIe link one way and the eye
the other, so each direction carries one of them.

Each value is published with `prop`, so every box beneath reads it by name. particleCount,
historyLength and the eye size size buffers: change one, run this box, then run `link` and every
box after it again. The others are read every frame: change one and run this box.
*/
prop<Int>(particleCount) = 1_000_000
// Each trail: this many points, one every historyEvery steps (strobed by particle).
prop<Int>(historyLength) = 16
prop<Int>(historyEvery) = 14
// Each eye; the wall is 12816x4096 with the eyes over-under.
prop<Int>(eyeWidth) = 12816
prop<Int>(eyeHeight) = 2048

// The particles ring the viewer at this radius; the eyes are ipd apart, in the same units.
prop<Float>(ringRadius) = 5f
prop<Float>(ipd) = -0.264f
// The fraction of the particles teleported each step (their trails restart).
prop<Float>(respawn) = 0.0f
prop<Float>(pointSize) = 1f
prop<Float>(pointBrightness) = 0.15f
prop<Float>(lineBrightness) = 0.01f
