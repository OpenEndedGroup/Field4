package afield.examples.four

import afield.app.protocol.Rect
import afield.geometry.path.FLine
import afield.graphics.lighting.LightField
import afield.graphics.lighting.LightScene
import afield.graphics.lighting.LitDrawing
import afield.graphics.lighting.SWEEP_BLOCK
import afield.graphics.lighting.SweepDirections
import afield.graphics.lighting.sweepLight
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.math.linalg.vec
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.lit-drawing.smoke
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.LitDrawingSmoke
tags: [smoke, four, gpu, compute, lighting]
timeoutSec: 300
expect:
  exitCode: 0
  stdoutContains:
    - "lit drawing tests PASSED"
*/
/**
 * That [LitDrawing] on the GPU is [sweepLight] on the CPU, cell by cell and bin by bin.
 *
 * The CPU sweep is itself checked against brute-force rays and a ruler in `DrawnLightTest`, so
 * agreement here carries those results over to the shader. Each size, wide and tall, is compared
 * with the blur, the packed directions and a bounce switched on, and with 1 to 8 frames averaged. Two controls have to fail: a
 * shader with its two interpolation weights swapped, and one that reads its neighbour from the
 * wrong side.
 *
 * With `--time` it runs without validation and also times a sweep at several sizes.
 */
object LitDrawingSmoke {

    private var failures = 0

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        // validation checks every dispatch on the CPU, which would be timed with the rest
        if ("--time" in args) Options.validate = false
        val window = Window("Lit drawing smoke", initialDimensions = Rect(60.0, 60.0, 600.0, 400.0))
        val renderer = Renderer(window)
        try {
            for ((w, h) in listOf(200 to 200, 333 to 190, 190 to 333, 640 to 512)) for (k in listOf(3, 8, 16)) {
                val worst = compare(renderer, window, w, h, k, bounces = if (k == 8) 1 else 0)
                expect(worst < 0.02, "$w x $h, $k directions: the GPU's light is the CPU's (rms $worst of the mean)")
            }
            for (n in listOf(1, 2, 3, 8)) {
                val worst = compare(renderer, window, 200, 200, 8, frames = n)
                expect(worst < 0.02, "$n frames averaged: the GPU's light is the CPU's (rms $worst of the mean)")
            }
            val good = LitDrawing.sweepShader(8)
            val swapped = good.replace("mix(straight, aside, d.x)", "mix(aside, straight, d.x)")
            val turned = good.replace("side == 0 ? lane - 1 : lane + 1", "side == 0 ? lane + 1 : lane - 1")
            check(swapped != good && turned != good)
            for ((what, shader) in listOf("swapped weights" to swapped, "the wrong neighbour" to turned)) {
                val worst = compare(renderer, window, 200, 200, 8, shader = shader)
                expect(worst > 0.1, "a shader with $what is caught (rms $worst)")
            }
            sameAgain(renderer, window)
            if ("--time" in args) times(renderer, window)
        } finally {
            renderer.device.waitIdle()
            renderer.cleanup()
            window.cleanup()
        }
        println(if (failures == 0) "lit drawing tests PASSED" else "lit drawing tests FAILED ($failures)")
        exitProcess(if (failures == 0) 0 else 1)
    }

    private fun expect(ok: Boolean, what: String) {
        println((if (ok) "ok    " else "FAIL  ") + what)
        if (!ok) failures++
    }

    private fun LightScene.room() {
        fun line(x0: Double, y0: Double, x1: Double, y1: Double) = FLine().moveTo(x0, y0).lineTo(x1, y1)
        ambient = vec(0.02, 0.03, 0.05)
        lamp(25, 40, radius = 5, brightness = 20, color = vec(1.0, 0.7, 0.4))
        lamp(line(70.0, 85.0, 90.0, 85.0), vec(0.4, 0.6, 1.0), brightness = 8, thickness = 3)
        wall(line(50.0, 10.0, 50.0, 45.0), thickness = 4)
        wall(line(60.0, 70.0, 40.0, 90.0), thickness = 4)
        filter(line(50.0, 48.0, 50.0, 66.0), vec(1.0, 0.3, 0.2), thickness = 4)
    }

    private fun pump(renderer: Renderer, window: Window, until: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (!until()) {
            check(System.nanoTime() < deadline) { "the GPU never answered" }
            window.pollEvents()
            renderer.render()
        }
    }

    private fun compare(renderer: Renderer, window: Window, w: Int, h: Int, k: Int, bounces: Int = 0, frames: Int = 4, shader: String = LitDrawing.sweepShader(k)): Double {
        val lit = LitDrawing(w, h, Rect(0.0, 0.0, 100.0, 100.0 * h / w), k, renderer, "smoke", shader = shader)
        lit.installInto()
        lit.bounces = bounces
        lit.frames = frames
        lit.softness = 2.0
        lit.refinement = 0.5
        lit.draw { room() }
        val answer = lit.snapshot()
        pump(renderer, window) { answer.isDone }
        val gpu: LightField = answer.get()
        val cpu = sweepLight(lit.scene, SweepDirections(k, lit.refinement), lit.softness, bounces, frames)
        var sum = 0.0; var mean = 0.0
        for (i in cpu.bins.indices) {
            val e = (gpu.bins[i] - cpu.bins[i]).toDouble()
            sum += e * e; mean += cpu.bins[i]
        }
        // at() reads a cell of every four; ask where one was kept, clear of the shapes
        pump(renderer, window) { lit.sweeps > 0 }
        var worst = 0f
        val packed = lit.scene.packed()
        for (gy in 2 until h / 4 - 1 step 7) for (gx in 2 until w / 4 - 1 step 7) {
            val x = (gx * 4 + 2.5) * 100 / w
            val y = (gy * 4 + 2.5) * 100 / w
            if (packed[(gy * 4 + 2) * w + gx * 4 + 2] != 0) continue
            val a = lit.at(x, y)
            val b = cpu.at(x, y)
            worst = max(worst, max(abs(a.level - b.level), max(abs(a.toward.x - b.toward.x), abs(a.toward.y - b.toward.y))))
        }
        val rms = sqrt(sum / cpu.bins.size) / (mean / cpu.bins.size)
        if (shader == LitDrawing.sweepShader(k)) expect(worst < 0.02f, "$w x $h, $k directions: at() reads the same light (worst $worst)")
        return rms
    }

    /** A drawing made again just as it was is not swept; one that differs, or a new setting, is. */
    private fun sameAgain(renderer: Renderer, window: Window) {
        val lit = LitDrawing(200, 200, Rect(0.0, 0.0, 100.0, 100.0), 8, renderer, "smoke")
        lit.installInto()
        fun sweepsIn(frames: Int, each: () -> Unit): Long {
            val before = lit.sweeps
            repeat(frames) { each(); window.pollEvents(); renderer.render() }
            // a sweep is counted when its frame has finished
            repeat(6) { window.pollEvents(); renderer.render() }
            return lit.sweeps - before
        }
        val all = lit.frames.toLong()
        sweepsIn(10) { lit.draw { room() } }
        val same = sweepsIn(20) { lit.draw { room() } }
        expect(same == 0L, "20 frames of the same drawing are not swept again ($same)")
        var x = 20.0
        val moving = sweepsIn(20) { x += 1; lit.draw { room(); lamp(x, 80, radius = 3) } }
        expect(moving == 20 + all - 1, "20 frames of a moving lamp are 20 sweeps, and ${all - 1} more to settle ($moving)")
        val back = sweepsIn(20) { lit.draw { room() } }
        expect(back == all, "going back to the first drawing is $all, one a frame ($back)")
        val brighter = sweepsIn(20) { lit.draw { room(); ambient = vec(0.2, 0.2, 0.2) } }
        expect(brighter == all, "a new ambient light is $all ($brighter)")
        // at() after the averaging has run its course, one sweep a frame, against the whole answer at once
        val places = (0 until 60).map { 4.0 + it * 1.5 to 60.0 }
        val slowly = places.map { (x, y) -> lit.at(x, y).level }
        val answer = lit.snapshot()
        pump(renderer, window) { answer.isDone }
        repeat(6) { window.pollEvents(); renderer.render() }
        val off = places.indices.maxOf { abs(slowly[it] - lit.at(places[it].first, places[it].second).level) }
        expect(off < 1e-3f, "a drawing left alone settles on the average of all $all sweeps (off by $off)")
        lit.frames = 1
        val single = sweepsIn(20) { lit.draw { room(); ambient = vec(0.2, 0.2, 0.2) } }
        expect(single == 1L, "with averaging turned off, a change is one sweep ($single)")
    }

    /**
     * Milliseconds for one sweep: frames that light the drawing 2k times against frames that light it k times,
     * with k large enough that the frame waits for the GPU. KosmicKrisp's timestamps read zero around compute work.
     */
    private fun times(renderer: Renderer, window: Window) {
        println("cells          directions  columns/dispatch  ms a sweep (median of 5)")
        val plans = listOf(
            Triple(512 to 512, 8, SWEEP_BLOCK), Triple(900 to 600, 8, SWEEP_BLOCK), Triple(1024 to 1024, 8, SWEEP_BLOCK), Triple(1920 to 1080, 8, SWEEP_BLOCK),
            Triple(900 to 600, 3, SWEEP_BLOCK), Triple(900 to 600, 16, SWEEP_BLOCK),
            Triple(900 to 600, 8, 1), Triple(900 to 600, 8, 4), Triple(900 to 600, 8, 8), Triple(900 to 600, 8, 32),
        )
        for ((size, k, block) in plans) {
            val lit = LitDrawing(size.first, size.second, Rect(0.0, 0.0, 100.0, 100.0 * size.second / size.first), k, renderer, "smoke", block)
            lit.installInto()
            lit.always = true
            lit.draw { room() }
            fun frames(times: Int): Double {
                lit.repeats = times
                repeat(4) { window.pollEvents(); renderer.render() }
                val from = System.nanoTime()
                repeat(5) { window.pollEvents(); renderer.render() }
                return (System.nanoTime() - from) / 5e6
            }
            var n = 1
            while (n < 64 && frames(n) < 40) n *= 2
            val ms = List(5) { (frames(2 * n) - frames(n)) / n }.sorted()
            lit.repeats = 1
            repeat(20) { lit.draw { room() } }
            val drawn = System.nanoTime()
            repeat(20) { lit.draw { room() } }
            val cpu = (System.nanoTime() - drawn) / 20e6
            println("%4d x %4d    %10d  %16d  %.2f (%.2f to %.2f, x%d)   drawing the scene, CPU ms %.2f".format(size.first, size.second, k, block, ms[2], ms[0], ms[4], n, cpu))
        }
    }
}
