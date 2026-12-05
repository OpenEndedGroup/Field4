package afield.geometry.railcube

import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.boxMesh
import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.thickness
import afield.graphics.three.ThreeCameraSpec
import afield.graphics.three.ThreeSceneBuilder
import afield.graphics.three.ThreeSurfaceMaterial
import afield.graphics.three.ThreeUpAxis
import afield.math.linalg.vec

/**
 * Drawing a [RailLayout] in a `three { }` scene, in cube units: each cube is 1 across, centred on its
 * integer cell, with +z up.
 *
 * ```kotlin
 * val layout = RailLayout.parse(RailCube.TREFOIL_47)
 * three { railLayout(layout) }
 * ```
 */
object RailCubeDrawing {
    /** Block colours by piece, as RGB 0..1. */
    val PIECE_COLOURS: Map<RailPiece, FloatArray> = mapOf(
        RailPiece.S to floatArrayOf(0.80f, 0.74f, 0.62f),
        RailPiece.L to floatArrayOf(0.45f, 0.68f, 0.90f),
        RailPiece.R to floatArrayOf(0.40f, 0.82f, 0.62f),
        RailPiece.I to floatArrayOf(0.92f, 0.62f, 0.38f),
        RailPiece.O to floatArrayOf(0.78f, 0.52f, 0.86f),
        RailPiece.X to floatArrayOf(0.95f, 0.88f, 0.35f),
    )

    /** [railCamera] as a spec, for `panel(camera = …)` in a contact sheet. */
    fun camera(yaw: Double = 35.0, pitch: Double = 28.0, padding: Double = 1.4) =
        ThreeCameraSpec(yaw, pitch, 2.7, 40.0, padding, ThreeUpAxis.Z, false)

    /** The rail centreline in cube units, through the first [upTo] blocks (closed when it is all of them). */
    fun rail(layout: RailLayout, upTo: Int = layout.placed.size, samplesPerPiece: Int = 12): FLine {
        val pts = RailKnot.centreline(layout, lift = 1.0, samplesPerPiece = samplesPerPiece)
        val n = minOf(upTo, layout.placed.size) * samplesPerPiece
        val line = FLine()
        for (k in 0 until n) {
            val p = pts[k]
            if (k == 0) line.moveTo(p[0] / 20, p[1] / 20, p[2] / 20) else line.lineTo(p[0] / 20, p[1] / 20, p[2] / 20)
        }
        if (n == pts.size && n > 0 && layout.valid) line.lineTo(pts[0][0] / 20, pts[0][1] / 20, pts[0][2] / 20)
        else if (n in 1 until pts.size) line.lineTo(pts[n][0] / 20, pts[n][1] / 20, pts[n][2] / 20) // to the exit of the last block drawn
        return line
    }

    /** A short tick from the rail towards the floor at the middle of each block: which way is down for the train. */
    fun floorTicks(layout: RailLayout, upTo: Int = layout.placed.size, length: Double = 0.38): List<FLine> =
        layout.placed.take(upTo).map { p ->
            val o = p.entry.orientation
            val (f, l, u) = RailKnot.local(p.piece, 0.5)
            // The floor at mid-piece: I and O turn the floor by 45 degrees half way.
            val floor = when (p.piece) {
                RailPiece.I -> doubleArrayOf(0.7071, 0.0, -0.7071)
                RailPiece.O -> doubleArrayOf(-0.7071, 0.0, -0.7071)
                else -> doubleArrayOf(0.0, 0.0, -1.0)
            }
            fun world(a: Double, b: Double, c: Double) = doubleArrayOf(
                a * o.heading.x + b * o.left.x + c * o.up.x,
                a * o.heading.y + b * o.left.y + c * o.up.y,
                a * o.heading.z + b * o.left.z + c * o.up.z,
            )
            val at = world(f / 20, l / 20, u / 20)
            val down = world(floor[0], floor[1], floor[2])
            val x = p.entry.position.x + at[0]; val y = p.entry.position.y + at[1]; val z = p.entry.position.z + at[2]
            FLine().moveTo(x, y, z).lineTo(x + down[0] * length, y + down[1] * length, z + down[2] * length).also {
                it.color = vec(0.45, 0.85, 1.0, 1.0)
            }
        }

    /** One segment per close call, from the train cell to the material it passes face to face. */
    fun closeCallSegments(layout: RailLayout): List<FLine> = layout.closeCalls().map { (cell, near) ->
        FLine().moveTo(cell.x, cell.y, cell.z).lineTo(near.x, near.y, near.z).also {
            it.color = vec(1.0, 0.45, 0.2, 1.0)
            it.thickness = 2.0
        }
    }

    /** The material cubes of the first [upTo] blocks, one mesh per piece type. */
    fun blocks(layout: RailLayout, upTo: Int = layout.placed.size, gap: Double = 0.06): Map<RailPiece, TriMesh> {
        val s = 1.0 - gap
        val cell = boxMesh(s, s, s)
        return layout.placed.take(upTo).groupBy { it.piece }.mapNotNull { (piece, placed) ->
            val cubes = placed.flatMap { it.material }.map { cell.translated(it.x, it.y, it.z) }
            if (cubes.isEmpty()) null else piece to cubes.reduce { a, b -> a + b }
        }.toMap()
    }

    /** The bounding box of the material as twelve edges. */
    fun boundingBox(layout: RailLayout): FLine {
        val cells = layout.placed.flatMap { it.material } + V3i(0, 0, 0)
        val x0 = cells.minOf { it.x } - .5; val x1 = cells.maxOf { it.x } + .5
        val y0 = cells.minOf { it.y } - .5; val y1 = cells.maxOf { it.y } + .5
        val z0 = cells.minOf { it.z } - .5; val z1 = cells.maxOf { it.z } + .5
        val f = FLine()
        for (z in listOf(z0, z1)) f.moveTo(x0, y0, z).lineTo(x1, y0, z).lineTo(x1, y1, z).lineTo(x0, y1, z).lineTo(x0, y0, z)
        for ((x, y) in listOf(x0 to y0, x1 to y0, x1 to y1, x0 to y1)) f.moveTo(x, y, z0).lineTo(x, y, z1)
        f.color = vec(0.6, 0.6, 0.65, 0.5)
        return f
    }
}

/**
 * Draw [layout]: translucent blocks coloured by piece, the rail as a thick line, floor ticks, the
 * bounding box and, when [closeCalls] is on, an orange segment for each close call.
 *
 * @param upTo draw only the first this-many blocks, to scrub through how a layout is built.
 * @param opacity of the blocks.
 */
fun ThreeSceneBuilder.railLayout(
    layout: RailLayout,
    upTo: Int = layout.placed.size,
    closeCalls: Boolean = true,
    floor: Boolean = true,
    opacity: Double = 0.38,
    panel: Int? = null,
) {
    for ((piece, mesh) in RailCubeDrawing.blocks(layout, upTo)) {
        mesh(
            mesh, id = "rail-${piece.name}${panel ?: ""}", wireframe = false, opacity = opacity, panel = panel,
            material = ThreeSurfaceMaterial(color = RailCubeDrawing.PIECE_COLOURS.getValue(piece)),
        )
    }
    val rail = RailCubeDrawing.rail(layout, upTo).also { it.thickness = 3.0; it.color = vec(1.0, 0.97, 0.82, 1.0) }
    val lines = ArrayList<FLine>()
    lines += rail
    lines += RailCubeDrawing.boundingBox(layout)
    if (floor) lines += RailCubeDrawing.floorTicks(layout, upTo)
    if (closeCalls && upTo >= layout.placed.size && layout.valid) lines += RailCubeDrawing.closeCallSegments(layout)
    if (panel == null) lines(lines) else lines(lines, id = "rail-lines-$panel", panel = panel)
}

/** The camera this package's figures use: z up, looking down at the cube from a corner, with room around it. */
fun ThreeSceneBuilder.railCamera(yaw: Double = 35.0, pitch: Double = 28.0, padding: Double = 1.4) =
    camera(yaw = yaw, pitch = pitch, padding = padding, upAxis = ThreeUpAxis.Z)
