package afield.examples.stacksl

import afield.lang.stacksl.cpu.CpuRaster
import afield.lang.stacksl.cpu.StackSLCpu
import afield.media.image.savePng
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.abs

/**
 * Draws the figure for StackSL's random words on the CPU backend: what changes between two moments a
 * twentieth of a second apart, for `rand`, `Rand`, `hold` and `wander`.
 *
 * Each program is compiled and run exactly as a `stack.auto` slot's GLSL runs on the CPU
 * ([StackSLCpu.renderProgram]), at [TILE] pixels and shown at twice that so a single invocation's draw
 * is visible. The top row is the moment `3.0`, the middle row `3.05`, and the bottom row the difference
 * between them, amplified: noise where every invocation drew again, black where none did.
 *
 * Run it with the jvmMain classpath (`run-jvm-main afield.examples.stacksl.StackSLRandomPreview <dir>`);
 * it writes `stacksl-random-frames.png` to the directory given, by default a temp directory, so it never
 * writes over a committed asset by accident.
 */
object StackSLRandomPreview {

    private const val TILE = 64
    private const val ZOOM = 2
    private const val GAP = 6
    private const val BEFORE = 3.0f
    private const val AFTER = 3.05f

    /** The programs, one per column, each reduced to one lane so a draw reads as a grey. */
    val PROGRAMS = listOf("rand x", "Rand x", "0.5 hold x", "2 wander x")

    private fun render(program: String, time: Float): CpuRaster =
        StackSLCpu.renderProgram(program, StackSLCpu.stillTemplate(time), TILE, TILE, parallel = true)

    private fun grey(v: Float): Int {
        val c = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return (0xFF shl 24) or (c shl 16) or (c shl 8) or c
    }

    /** The share of invocations whose draw changed between [a] and [b]. */
    fun changedShare(a: CpuRaster, b: CpuRaster): Double =
        (0 until a.width * a.height).count { a.rgba[it * 4] != b.rgba[it * 4] }.toDouble() / (a.width * a.height)

    @JvmStatic
    fun main(args: Array<String>) {
        val outDir = File(args.firstOrNull() ?: System.getProperty("java.io.tmpdir"))
        outDir.mkdirs()
        val side = TILE * ZOOM
        val image = BufferedImage(PROGRAMS.size * (side + GAP) - GAP, 3 * (side + GAP) - GAP, BufferedImage.TYPE_INT_ARGB)
        PROGRAMS.forEachIndexed { column, program ->
            val before = render(program, BEFORE)
            val after = render(program, AFTER)
            val rows = listOf<(Int) -> Float>(
                { before.rgba[it * 4] },
                { after.rgba[it * 4] },
                { abs(after.rgba[it * 4] - before.rgba[it * 4]) * 4f }
            )
            rows.forEachIndexed { row, value ->
                for (y in 0 until side) for (x in 0 until side) {
                    val pixel = (y / ZOOM) * TILE + x / ZOOM
                    image.setRGB(column * (side + GAP) + x, row * (side + GAP) + y, grey(value(pixel)))
                }
            }
            println("%-12s %5.1f%% of invocations drew again".format(program, 100.0 * changedShare(before, after)))
        }
        val file = File(outDir, "stacksl-random-frames.png")
        image.savePng(file)
        println("wrote ${file.absolutePath} (${image.width}x${image.height})")
    }
}
