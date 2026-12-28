package afield.geometry.path

import afield.math.linalg.Vec3
import afield.ui.output.PortableFigure
import afield.ui.output.portableFigure
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Inspect several fitted drawings. The portable viewer projects coordinates onto XY. */
fun lobeFigure(drawings: Map<String, CurveLobes>): PortableFigure {
    require(drawings.isNotEmpty())
    val template = checkNotNull(CurveLobes::class.java.getResource("/afield/figures/lobes.html")).readText()
    fun Vec3.coords() = buildJsonArray { add(x); add(y); add(z) }
    val model = buildJsonArray {
        for ((name, drawing) in drawings) add(buildJsonObject {
            put("name", name)
            putJsonArray("source") { drawing.pyramid.tree.sourcePoints().forEach { add(it.coords()) } }
            putJsonArray("cuts") {
                for (cut in drawing.pyramid.cuts) add(buildJsonArray {
                    cut.curve.sample().forEach { add(it.coords()) }
                })
            }
            putJsonArray("lobes") {
                for (lobe in drawing.all) add(buildJsonObject {
                    put("id", lobe.id)
                    put("depth", lobe.depth)
                    put("area", lobe.signedArea)
                    put("start", lobe.start.coarseDistance)
                    put("end", lobe.end.coarseDistance)
                    lobe.parent?.let { put("parent", it.id) }
                    putJsonArray("profile") {
                        lobe.profile.forEach { add(buildJsonArray {
                            add(it.t)
                            add(it.coarse.coords())
                            add(it.fine.coords())
                            add(it.thickness)
                        }) }
                    }
                })
            }
        })
    }
    return portableFigure("Lobe garden", template, model)
}

/** Click a region between cuts, trace its lineage and draw inside its outline. */
fun CurveLobes.figure(): PortableFigure = lobeFigure(mapOf("Stroke" to this))
