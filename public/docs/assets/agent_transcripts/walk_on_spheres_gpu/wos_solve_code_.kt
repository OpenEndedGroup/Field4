/*
Walk on Spheres on the GPU: every pixel of a 768 x 768 float target runs a few random walks a
frame and adds them to what the previous frames found, so the Laplace solution sharpens while
you watch. Red channel holds the running sum, alpha the walk count; `wos_view` divides them.
Run this beneath the renderer box.
*/
import org.lwjgl.vulkan.VK10.*

prop<PingPongRenderToTexture>(wosTarget) = PingPongRenderToTexture {
    width = 768
    height = 768
    format = VK_FORMAT_R32G32B32A32_SFLOAT
    clearFirst = false
    useDepth = false
}

// last frame's sums, read by this box's fragment shader as `sampler2D wosPrevious`
prop<HasImageView>(wosPrevious) = wosTarget.otherImageView
renderer.renderList += "wosTarget" to wosTarget

val module = moduleHere {
    +wosTarget
    // alpha holds the walk count, not coverage, so write it straight through
    blend = false
}
val mesh = Mesh()
module += "wosMesh" to mesh
wosTarget += "wos" to module

// The movable boundary: a hot disk at (x, y) with radius r. Change it and the sums restart.
var diskX = 0.35
var diskY = -0.2
val diskR = 0.28
val walksPerFrame = 4

// the frame the current sums began on, set by the first draw so that draw starts from zero
var startedAt = -1L
var seen = diskX to diskY
mesh.state = {
    if (startedAt < 0 || seen != diskX to diskY) {
        seen = diskX to diskY
        startedAt = renderer.frameCounter.toLong()
    }
    vec(renderer.frameCounter - startedAt, walksPerFrame, 0, 0)
}
mesh.disk = { vec(diskX, diskY, diskR, 1.0) }

// one triangle covering the target
mesh.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
