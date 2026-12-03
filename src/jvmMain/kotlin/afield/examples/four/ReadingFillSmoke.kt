package afield.examples.four

import afield.geometry.path.FLine
import afield.graphics.scene.reading.*
import afield.graphics.text.Typefaces
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.targets.MultiviewStereoTarget
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.math.linalg.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.reading.fill
runner: jvm-main
entrypoint: afield.examples.four.ReadingFillSmoke
requiresDisplay: true
tags: [smoke, vulkan, stereo, reading]
timeoutSec: 180
expect:
  exitCode: 0
  stdoutContains:
    - "Reading fill PASSED"
  stdoutNotContains:
    - "VUID-"
    - "Validation Error"
  stderrNotContains:
    - "VUID-"
    - "Validation Error"
*/
/**
 * Production fill and frost shaders on the real GPU: fill level and soft edges, both winding rules,
 * a frosted path over a grating, coplanar panes sharing one capture exactly, and least-visible drops.
 */
object ReadingFillSmoke {
    private fun square(cx: Float, cy: Float, r: Float, z: Float = 0f, clockwise: Boolean = false) = FLine().apply {
        val xs = if (clockwise) listOf(-1f, -1f, 1f, 1f) else listOf(-1f, 1f, 1f, -1f)
        val ys = if (clockwise) listOf(-1f, 1f, 1f, -1f) else listOf(-1f, -1f, 1f, 1f)
        moveTo(cx + xs[0] * r, cy + ys[0] * r, z)
        for (i in 1..3) lineTo(cx + xs[i] * r, cy + ys[i] * r, z)
        close()
    }

    private fun circle(cx: Float, cy: Float, r: Float, z: Float = 0f) = FLine().apply {
        moveTo(cx + r, cy, z)
        for (i in 1 until 96) {
            val a = i * 2 * Math.PI.toFloat() / 96
            lineTo(cx + r * cos(a), cy + r * sin(a), z)
        }
        close()
    }

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        Options.enableHDR = false
        Options.validate = true
        val window = Window("Reading fill regression")
        val renderer = Renderer(window)
        val stereo = MultiviewStereoTarget(renderer, 640, 480, withDepth = false)
        stereo.stereoCamera.base.at = Vector3f(0f, 0f, 2.35f)
        stereo.stereoCamera.base.target = Vector3f()
        val panes = ArrayList<DiagramPath>()
        lateinit var glass: DiagramPath
        lateinit var sliver: DiagramPath
        val graph = readingDiagram {
            point("p", 0, 0, pinned = true)
            glass = path("glass", shape = { circle(0f, .1f, .35f) }) { color = Vector4f(1f, 1f, 1f, 0f) }
            sliver = path("sliver", shape = {
                if (sliverHeight < 0f) FLine()
                // In a tilted plane, so float noise could tilt the fitted plane of a collapsed outline.
                else FLine().moveTo(-.3f, .1f, 0f).lineTo(.3f, .1f, 0f).lineTo(.3f, .1f + sliverHeight, 0f)
                    .lineTo(-.3f, .1f + sliverHeight, 0f).close()
                    .transform { Matrix4f().rotateX(.7f).rotateY(.45f).transformPosition(Vector3f(it)) }
            }) { color = Vector4f(1f, 1f, 1f, 0f) }
            // Ten panes of decreasing size: in one plane, or each at its own depth.
            for (i in 0 until 10) {
                val size = .09f - i * .006f
                val x = -.75f + (i % 5) * .37f
                val y = if (i < 5) .35f else -.25f
                panes.add(path("pane-$i", shape = { square(x, y, size, depthOf(i)) }) { color = Vector4f(1f, 1f, 1f, 0f) })
            }
        }
        val player = ReadingDiagramPlayer.prepare(
            graph,
            Typefaces.named("Serif", 100),
            File(args.firstOrNull() ?: "native/field-slug/build/field-slug"),
            diagramScore(graph, 10.0) {},
        )
        player.playback.playing = false
        var fills: List<Triple<FLine, Float, Boolean>> = emptyList() // line, feather, evenOdd
        var grating = false
        val scene = object : ReadingScene by player {
            override fun update(elapsedSeconds: Double) {
                player.update(0.0)
                if (grating) for (i in -35..35) {
                    val x = i * .024f
                    geometry.stroke(
                        FLine().moveTo(x, -.8f, -.3f).lineTo(x, .8f, -.3f),
                        DiagramInk(width = .0018f, color = Vector4f(1f, 1f, 1f, .5f)),
                    )
                }
                for ((line, feather, evenOdd) in fills) geometry.fill(line, Vector4f(1f, 1f, 1f, .5f), feather, evenOdd)
            }
        }
        val drawing = StereoDiagramRenderer(renderer, stereo, scene)
        drawing.followReader = false
        val width = drawing.compositor.sharp.width
        val height = drawing.compositor.sharp.height
        fun frame() {
            val previous = renderer.frameCounter
            val deadline = System.nanoTime() + 5_000_000_000L
            do {
                window.pollEvents()
                renderer.render()
                check(renderer.lastRenderFailure == null) { renderer.lastRenderFailure.toString() }
            } while (renderer.frameCounter == previous && System.nanoTime() < deadline)
            check(renderer.frameCounter > previous) { "No frame submitted" }
        }
        fun read(): FloatArray {
            repeat(2) { frame() }
            val request = drawing.compositor.sharp.readPixelsAsync()
            val end = System.nanoTime() + 15_000_000_000L
            while (!request.isDone && System.nanoTime() < end) frame()
            check(request.isDone) { "Fill readback timed out" }
            val data = ByteBuffer.wrap(request.get()).order(ByteOrder.LITTLE_ENDIAN)
            return FloatArray(data.remaining() / 2) { java.lang.Float.float16ToFloat(data.getShort(it * 2)) }
        }
        fun save(name: String) {
            val path = File(System.getProperty("java.io.tmpdir"), "reading-fill-$name.jpg")
            val request = drawing.compositor.sharp.saveJpgAsync(path.absolutePath)
            val end = System.nanoTime() + 15_000_000_000L
            while (!request.isDone && System.nanoTime() < end) frame()
            check(request.isDone) { "Fill image save timed out" }
            request.get()
            println("saved ${path.absolutePath}")
        }
        // First layer (left eye), red channel.
        fun red(image: FloatArray, x: Int, y: Int) = image[(y * width + x) * 4]
        fun row(image: FloatArray, y: Int) = FloatArray(width) { red(image, it, y) }
        try {
            repeat(4) { frame() }
            check(red(read(), width / 2, height / 2) == 0f) { "Fixture is not empty" }

            // Fill level, no double counting at shared triangle edges, and the colour encoding.
            fills = listOf(Triple(square(0f, .1f, .3f), 0f, false))
            val crisp = read()
            save("crisp")
            val centre = red(crisp, width / 2, height / 2)
            check(abs(centre - .5f) < 4e-3f) { "Fill level $centre, expected .5" }
            check(crisp.indices.filter { it % 4 == 0 }.all { crisp[it] <= .5f + 4e-3f }) { "Fill overlapped itself" }
            check(crisp.indices.filter { it % 4 == 0 }.all { abs(crisp[it + 1] - crisp[it]) < 4e-3f && abs(crisp[it + 3] - crisp[it]) < 4e-3f }) {
                "Fill broke green control data or the neutral palette position"
            }
            check(red(crisp, 2, 2) == 0f) { "Fill leaked outside its square" }
            val crispRamp = row(crisp, height / 2).count { it > .02f && it < .48f }
            check(crispRamp in 1..8) { "Crisp edge should be about a pixel per side: $crispRamp ramp pixels" }

            // A feather softens the edge symmetrically and monotonically, keeping the inside level.
            fills = listOf(Triple(square(0f, .1f, .3f), .08f, false))
            val soft = read()
            save("feather")
            val softRow = row(soft, height / 2)
            check(abs(red(soft, width / 2, height / 2) - .5f) < 4e-3f) { "Feather changed the inside level" }
            val softRamp = softRow.count { it > .02f && it < .48f }
            check(softRamp > crispRamp * 5) { "Feather did not soften: $softRamp vs $crispRamp ramp pixels" }
            for (x in width / 2 until width - 1) check(softRow[x + 1] <= softRow[x] + 1e-3f) { "Feather is not monotone at $x" }

            // Two same-winding squares: non-zero keeps the middle, even-odd punches it out;
            // an opposite-winding inner square is a hole under either rule.
            val nested = FLine().apply { this += square(0f, .1f, .3f); this += square(0f, .1f, .12f) }
            fills = listOf(Triple(nested, 0f, false))
            check(red(read(), width / 2, height / 2) > .49f) { "Non-zero rule lost the middle" }
            fills = listOf(Triple(nested, 0f, true))
            val evenOdd = read()
            save("even-odd")
            check(red(evenOdd, width / 2, height / 2) < 1e-3f) { "Even-odd rule kept the middle" }
            check(row(evenOdd, height / 2).count { it > .49f } > 20) { "Even-odd rule lost the ring" }
            val holed = FLine().apply { this += square(0f, .1f, .3f); this += square(0f, .1f, .12f, clockwise = true) }
            fills = listOf(Triple(holed, 0f, false))
            check(red(read(), width / 2, height / 2) < 1e-3f) { "Opposite winding did not make a hole" }
            fills = emptyList()

            // A frosted circle over a grating: smooth inside, untouched outside.
            grating = true
            val plain = read()
            glass.frost.enabled = true
            glass.frost.blurPixels = 7f
            glass.frost.brightness = 1f
            val frosted = read()
            save("frosted-path")
            check(drawing.frost.activeSurfaces == 1) { "Frosted path did not render" }
            fun ripple(image: FloatArray, from: Int, to: Int) = (from until to).sumOf { abs(red(image, it + 1, height / 2) - red(image, it, height / 2)).toDouble() }
            val inside = ripple(plain, width / 2 - 20, width / 2 + 20) to ripple(frosted, width / 2 - 20, width / 2 + 20)
            check(inside.second < inside.first * .25) { "Frost did not smooth the grating inside the circle: $inside" }
            val outside = (0 until 30).maxOf { x -> abs(red(plain, x, height / 2) - red(frosted, x, height / 2)) }
            check(outside == 0f) { "Frost changed the image outside the circle: $outside" }
            glass.frost.enabled = false

            // A frosted outline that is empty or has collapsed to a line must frost nothing, never a screen-sized pane.
            sliver.frost.enabled = true
            sliver.frost.blurPixels = 7f
            sliver.frost.brightness = 1f
            for (h in listOf(-1f, 0f, 1e-7f, 1e-5f)) {
                sliverHeight = h
                val image = read()
                // Lit grating rows well below the sliver (which sits just above the middle), and the dark top rows.
                val rows = (height * 62 / 100 until height * 68 / 100) + (0 until 10)
                check(rows.sumOf { y -> (0 until width).sumOf { x -> red(plain, x, y).toDouble() } } > 10.0) { "Probe rows are dark" }
                val far = rows.maxOf { y -> (0 until width).maxOf { x -> abs(red(image, x, y) - red(plain, x, y)) } }
                check(far == 0f) { "A degenerate frosted outline (height $h m) changed distant pixels: $far" }
            }
            sliverHeight = -1f
            sliver.frost.enabled = false

            // Ten coplanar panes share one capture, and sharing is exact against one capture each.
            for (p in panes) {
                p.frost.enabled = true
                p.frost.blurPixels = 5f
            }
            val shared = read()
            save("coplanar")
            check(drawing.frost.activeSurfaces == 10 && drawing.frost.activeCaptures == 1) {
                "Coplanar panes: ${drawing.frost.activeSurfaces} panes in ${drawing.frost.activeCaptures} captures"
            }
            drawing.frost.shareCoplanar = false
            drawing.frost.maximumSurfaces = 10
            val separate = read()
            check(drawing.frost.activeCaptures == 10) { "Unshared panes used ${drawing.frost.activeCaptures} captures" }
            val sharingError = shared.indices.maxOf { abs(shared[it] - separate[it]) }
            check(sharingError == 0f) { "A shared capture differs from separate ones: $sharingError" }
            drawing.frost.shareCoplanar = true

            // At ten depths no pane can share; with three captures the three largest are drawn.
            depths = true
            drawing.frost.maximumSurfaces = 3
            val dropped = read()
            save("dropped")
            check(drawing.frost.activeCaptures == 3 && drawing.frost.activeSurfaces == 3 && drawing.frost.omittedSurfaces == 7) {
                "Drops: ${drawing.frost.activeSurfaces} drawn, ${drawing.frost.omittedSurfaces} omitted"
            }
            depths = false
            drawing.frost.maximumSurfaces = 8
            check(red(dropped, 2, 2) == red(shared, 2, 2))
            println(
                "Reading fill PASSED: fill level $centre, crisp edge $crispRamp px, feather $softRamp px, " +
                    "both winding rules, frosted path ripple ${"%.3f".format(inside.first)} -> ${"%.3f".format(inside.second)}, " +
                    "10 coplanar panes in 1 capture (exact), least-visible drops",
            )
        } finally {
            drawing.close()
            repeat(40) { frame() }
            renderer.renderList.preTargets.remove("stereo-multiview", stereo)
            renderer.cleanup()
        }
        exitProcess(0)
    }

    @Volatile private var sliverHeight = -1f
    @Volatile private var depths = false
    private fun depthOf(i: Int) = if (depths) -.05f * i else 0f
}
