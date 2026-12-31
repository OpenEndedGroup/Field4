// Optional. Launch after drawing. The same shader pair sends the fitted tree
// to an RGBA32F target instead of projecting it into the window.
import afield.geometry.path.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.vulkan.buffers.*
import afield.graphics.vulkan.targets.RenderToTexture
import afield.math.linalg.Vector4f
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.lwjgl.vulkan.VK10.*

val r = renderer
val base = surveyModule.current.parameters
val opts = surveySettings()
val raw = surveySnapshot()
val n = raw[0].toInt()
val rt = RenderToTexture(r) {
    width = 128
    height = 4 * n
    useDepth = false
    format = VK_FORMAT_R32G32B32A32_SFLOAT
    clearColor = Vector4f(0f, 0f, 0f, 0f)
}
val probe = MeshModule(
    parameters(r) {
        task = base.task
        mesh = base.mesh
        fragment = base.fragment
        +rt
        depthTest = false
        depthWrite = false
        srcColor = VK_BLEND_FACTOR_ONE
        dstColor = VK_BLEND_FACTOR_ZERO
        srcAlpha = VK_BLEND_FACTOR_ONE
        dstAlpha = VK_BLEND_FACTOR_ZERO
        ssboResolver = { it }
        ssboSizer = { raw.size * 4 }
    },
).pointer()
check(probe.current.valid)
probe.current.liveUniformStructures.values.single().mapAndWrite { put(raw) }
val checkWork = MeshMesh(r, probe)
checkWork.x = n
checkWork.push.setMembers(probe.current.ti.pushConstants.single().members)
checkWork.push.setPushConstant("fit", opts) { error("fit") }
checkWork.push.setPushConstant("camera", Vector4f(0f, 1f, 0f, 1f)) { error("camera") }
checkWork.push.setPushConstant("batch", Vector4f(0f, n.toFloat(), raw.size / 4f, n.toFloat())) { error("batch") }
probe += "nodes" to checkWork
rt += "diagnostics" to probe
frames {
    r.renderList.preTargets["survey check"] = rt
    try {
        repeat(4) { if (!frame()) return@frames }
        val done = rt.readPixelsAsync()
        val start = System.nanoTime()
        while (!done.isDone) {
            check(System.nanoTime() - start < 10_000_000_000L) { "Readback timeout" }
            if (!frame()) return@frames
        }
        val b = ByteBuffer.wrap(done.get()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        fun read(s: Int, i: Int, j: Int) = b[((4 * n - 1 - 4 * s - j / 4) * 128 + i) * 4 + j % 4]
        fun num(s: Int, i: Int, j: Int) = read(s, i, j).roundToInt()
        val cases = n - 7
        val counts = IntArray(4)
        var nodes = 0
        for (s in 0 until n) {
            val first = raw[s * 4].toInt()
            val last = first + raw[s * 4 + 1].toInt() - 1
            val active = (0..126).filter { num(s, it, 2) != 0 }
            if (last <= first || raw[4 * last + 3] == 0f) {
                check(active.isEmpty())
                continue
            }
            check(0 in active && num(s, 0, 0) == first && num(s, 0, 1) == last) { "missing path $s" }
            for (i in active) {
                val a = num(s, i, 0)
                val z = num(s, i, 1)
                val kind = num(s, i, 2)
                val split = num(s, i, 3)
                val err = read(s, i, 8)
                check(a in first until z && z <= last && kind in 1..3 && err.isFinite() && err >= 0)
                check((4..7).all { read(s, i, it).isFinite() })
                check((0..3).all { abs(read(s, i, it + 12) - raw[4 * a + it]) < 0.002f })
                check(num(s, i, 9) == active.size && num(s, i, 10) == s && num(s, i, 11) == active.size)
                if (i > 0) check(num(s, (i - 1) / 2, 3) != 0)
                if (split != 0) {
                    check(split in (a + 1) until z && err > opts.x)
                    val l = 2 * i + 1
                    check(l in active && l + 1 in active)
                    check(
                        num(s, l, 0) == a &&
                            num(s, l, 1) == split &&
                            num(s, l + 1, 0) == split &&
                            num(s, l + 1, 1) == z,
                    )
                }
                nodes++
            }
        }
        check(num(cases, 0, 2) == 1 && num(cases + 4, 0, 2) == 3)
        for (k in 1..2) {
            check(num(cases + k, 0, 2) == 2)
            check(abs(read(cases + k, 0, 7) - (if (k == 1) PI / 2 else 1.5 * PI)) < 0.003)
        }
        if (abs(opts.x - 1.5) < 0.01 && abs(opts.y - 1.35) < 0.01) check(num(cases + 3, 0, 2) == 3)
        println("Tilted circular sweeps · ${(read(cases+1,0,7)*180/PI).f2}° and ${(read(cases+2,0,7)*180/PI).f2}°")
        println("Verified $nodes nodes, shared endpoints and child counts across $n inputs.")
        val names = listOf("empty", "line", "arc", "parabola")
        val pieces = (0..126).filter { num(1, it, 2) > 0 && num(1, it, 3) == 0 }.sortedBy { num(1, it, 0) }
        println("Spatial stroke at capture · " + pieces.joinToString(" → ") { names[num(1, it, 2)] })
        println("Four cuts reference")
        // Only for comparison. The display never consumes this CPU tree.
        val p = raw[0].toInt()
        val points =
            List(raw[1].toInt()) { i ->
                val j = 4 * (p + i)
                vec(raw[j], raw[j + 1], raw[j + 2])
            }
        val cpu = points.fitCurveTree(
            CurveFit(tolerance = opts.x.toDouble(), costs = CurveCosts(quadratic = opts.y.toDouble())),
        )
        for (row in 0..3) {
            val d = min(2 * row, opts.z.toInt())
            val cut =
                (0 until (2 shl d) - 1).filter { num(0, it, 2) > 0 && (num(0, it, 3) == 0 || it >= (1 shl d) - 1) }
            counts.fill(0)
            cut.forEach { counts[num(0, it, 2)]++ }
            val error = cut.maxOf { read(0, it, 8).toDouble() }
            println(
                "Depth $d · GPU ${cut.size} (L ${counts[1]} A ${counts[2]} Q ${counts[3]}) · peak ${error.f2} · Field ${cpu.cut(depth=d, blendFraction=0.0).nodes.size}",
            )
        }
        println("Arc Survey GPU checks passed")
    } finally {
        r.renderList.preTargets.remove("survey check")
        probe.current.cleanup()
    }
}
