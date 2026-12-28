package afield.graphics.scene.fabricated

import afield.graphics.vulkan.Renderer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Puts deliberate errors into the path tracer's densities and records which convergence checks notice.
 *
 * A convergence check says two estimators agree. That is evidence only if a wrong density would have
 * made them disagree by more than the check allows, which is a property of the check and has to be
 * measured. Each [IntegratorFault] rewrites `trace.comp` in the tracer a check has just built, through
 * [PathTracingRenderer.reloadIntegrator], so the packaged shader never contains one. The result is
 * `RayTracingGpuAudit --stage=sensitivity`; the table is in `dev_docs/emitter_sampling.md`.
 */

/** One wrong integrator: [edits] replace text that must occur exactly once in `trace.comp`. */
internal class IntegratorFault(val name: String, val percent: Int, private val edits: List<Pair<String, String>>) {
    fun applyTo(source: String): String = edits.fold(source) { text, (from, to) ->
        check(text.split(from).size == 2) { "$name: the integrator no longer has exactly one `$from`" }
        text.replace(from, to)
    }

    override fun toString() = "$name +$percent%"
}

/** The fault the convergence smokes' tracers carry, set by [PathTraceSensitivity] and null everywhere else. */
@Volatile
internal var integratorFault: IntegratorFault? = null

/** Give this tracer the active [integratorFault], if there is one. Call before `install`. */
internal fun PathTracingRenderer.injectFault() {
    val fault = integratorFault ?: return
    val reloaded = reloadIntegrator(fault.applyTo(integratorSource()))
    check(reloaded.reloaded) { "$fault was not installed: $reloaded" }
}

/** Runs the convergence checks against wrong integrators. Reached through [RayTracingGpuAudit]. */
internal object PathTraceSensitivity {
    private const val SAMPLED_EMITTER = "s.pdf=entry.x*d2/max(entry.y*cosLight,1e-20);"
    private const val HIT_EMITTER = "return entry.x*dist*dist/max(entry.y*cosLight,1e-20);"
    private const val SAMPLED_LEAF = "float density=ptScene.panels.items[block+3+2*leaf].z;"
    private const val HIT_LEAF = "return ptScene.panels.items[block+3+2*panelLeaf(block,uv)].z;"
    private const val SAMPLED_SKY = "pdf=0.95*ptScene.distribution.items[low].y/max(solidAngle(y),1e-20)+0.05/(4.0*PI);"
    private const val HIT_SKY =
        "return 0.95*ptScene.distribution.items[p.y*frame.scene.y+p.x].y / max(solidAngle(p.y),1e-20) + 0.05/(4.0*PI);"
    private const val WEIGHED_SKY = "powerWeight(previousPdf,environmentPdf(rd))"
    private const val WEIGHED_PHASE = "previousPdf=phase(dot(rd,next),g);"
    private const val MEDIUM_DISTANCE = "float extinction=frame.medium.w;"

    /** `return x;` or `y=x;` with x multiplied by [factor]. */
    private fun scaled(statement: String, factor: String): Pair<String, String> {
        val split = if (statement.startsWith("return ")) "return ".length else statement.indexOf('=') + 1
        return statement to statement.substring(0, split) + "$factor*(" + statement.substring(split).removeSuffix(";") + ");"
    }

    private fun faults(percent: Int): List<IntegratorFault> {
        val k = "%.2f".format(java.util.Locale.ROOT, 1 + percent / 100.0)
        return listOf(
            // The density is wrong wherever it is used: the direct sample is divided by it, and both weights see it.
            IntegratorFault("emitter density", percent, listOf(scaled(SAMPLED_EMITTER, k), scaled(HIT_EMITTER, k))),
            // Only the density that weights a BSDF hit, so the two weights of a direction no longer sum to one.
            IntegratorFault("emitter weight", percent, listOf(scaled(HIT_EMITTER, k))),
            IntegratorFault("leaf density", percent, listOf(scaled(SAMPLED_LEAF, k), scaled(HIT_LEAF, k))),
            IntegratorFault("leaf weight", percent, listOf(scaled(HIT_LEAF, k))),
            IntegratorFault("environment density", percent, listOf(scaled(SAMPLED_SKY, k), scaled(HIT_SKY, k))),
            IntegratorFault("environment weight", percent,
                listOf(WEIGHED_SKY to "powerWeight(previousPdf,$k*environmentPdf(rd))")),
            IntegratorFault("phase weight", percent, listOf(scaled(WEIGHED_PHASE, k))),
            IntegratorFault("medium distance", percent, listOf(scaled(MEDIUM_DISTANCE, k))),
        )
    }

    private class Check(val name: String, val faults: List<String>, val run: suspend (Renderer) -> Unit)

    private val backend = PathTracingRenderer.Backend.COMPUTE_BVH
    private val emitters = listOf("emitter density", "emitter weight")
    private val leaves = listOf("leaf density", "leaf weight")
    private val sky = listOf("environment density", "environment weight")
    private val checks = listOf(
        Check("emitters: white enclosure", emitters + "environment density") { PathTraceEmitterGpuSmoke.enclosureAgainstEnvironment(it, backend) },
        Check("emitters: coloured enclosure", emitters) { PathTraceEmitterGpuSmoke.enclosureComposition(it, backend) },
        Check("emitters: lamp box", emitters) { PathTraceEmitterGpuSmoke.lampBias(it, backend) },
        Check("pictures: dance", emitters + leaves) { PathTracePictureGpuSmoke.agreement(it, backend, "dance") },
        Check("pictures: mirrored panels", emitters + leaves) { PathTracePictureGpuSmoke.agreement(it, backend, "mirrored panels") },
        Check("base: white furnace", sky) { PathTraceGpuSmoke.whiteFurnace(it, backend) },
        Check("base: environment arms", sky) { PathTraceGpuSmoke.environmentArms(it, backend) },
        Check("medium: absorption", listOf("medium distance")) { PathTraceMediumGpuSmoke.absorptionAgainstClosedForm(it) },
        Check("medium: furnace", sky + "phase weight" + "medium distance") { PathTraceMediumGpuSmoke.scatteringFurnace(it) },
        Check("medium: quadrature", sky + "medium distance") { PathTraceMediumGpuSmoke.singleScatteringAgainstQuadrature(it) },
        Check("medium: emitter connection", emitters + "phase weight" + "medium distance") {
            PathTraceMediumGpuSmoke.emitterConnectionIsInvisible(it)
        },
    )

    /**
     * Every check with every fault it could see, at 1, 3 and 10 percent, and once with none. [onlyFaults]
     * and [onlyChecks] narrow the run to names containing any of their entries. The rows are rewritten to
     * `sensitivity.json` under [out] after each one, because a full run is long.
     */
    suspend fun run(renderer: Renderer, out: File, onlyFaults: List<String> = emptyList(), onlyChecks: List<String> = emptyList()): JSONArray {
        out.mkdirs()
        fun wanted(name: String, only: List<String>) = only.isEmpty() || only.any { it in name }
        val rows = JSONArray()
        for (check in checks.filter { wanted(it.name, onlyChecks) }) {
            val trials = listOf<IntegratorFault?>(null) + listOf(1, 3, 10).flatMap(::faults)
                .filter { it.name in check.faults && wanted(it.toString(), onlyFaults) }
            for (fault in trials) {
                val start = System.nanoTime()
                println("SENSITIVITY START ${check.name} | ${fault ?: "no fault"}")
                integratorFault = fault
                val noticed = try {
                    check.run(renderer)
                    null
                } catch (e: IllegalStateException) {
                    e.message ?: e.toString()
                } finally {
                    integratorFault = null
                }
                // A fault that would not compile, or a tracer that timed out, is not a check noticing anything.
                check(noticed == null || listOf("was not installed", "no longer has", "Timed out", "Could not match").none { it in noticed }) { noticed!! }
                check(fault != null || noticed == null) { "${check.name} fails with no fault injected: $noticed" }
                rows.put(JSONObject().put("check", check.name).put("fault", fault?.name ?: "none").put("percent", fault?.percent ?: 0)
                    .put("noticed", noticed != null).put("by", noticed ?: JSONObject.NULL)
                    .put("seconds", (System.nanoTime() - start) / 1e9))
                File(out, "sensitivity.json").writeText(rows.toString(2))
                println("SENSITIVITY ${if (noticed != null) "NOTICED" else "missed"} ${check.name} | ${fault ?: "no fault"}${noticed?.let { ": $it" } ?: ""}")
            }
        }
        return rows
    }
}
