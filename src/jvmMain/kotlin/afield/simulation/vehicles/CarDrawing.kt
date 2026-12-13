package afield.simulation.vehicles

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws a [Car] from above as FLines for `lines(...)`: the body, four wheels coloured by how much of
 * their friction budget they use, the path the centre of mass has driven, and dark skid marks where
 * a tyre was sliding, past the peak of its slip-angle or slip-ratio curve.
 *
 *     val car = Car()
 *     val view = CarView(car)
 *     loop {
 *         car.advance(1 / 60.0)
 *         view.record()
 *         lines(view.lines())
 *     }
 *
 * World metres become [scale] pixels, with world `y` drawn upward. With [follow] on (the default)
 * the drawing is a [width] by [height] pixel window that keeps the car in its middle, with a grid
 * of marks every [gridSpacing] metres on the ground, so the road moves under a car that stays put;
 * with it off, the whole path is drawn and `lines` fits it.
 */
class CarView(
    /** The car to draw. */
    val car: Car,
    /** Pixels per metre. */
    var scale: Double = 8.0,
    /** How many path points to keep. */
    var trailLength: Int = 3000,
    /** Keep the car in the middle of a fixed window, rather than drawing everything. */
    var follow: Boolean = true,
    /** Window width, pixels, when following. */
    var width: Double = 640.0,
    /** Window height, pixels, when following. */
    var height: Double = 400.0,
    /** Spacing of the ground marks, metres, when following; 0 for none. */
    var gridSpacing: Double = 5.0,
) {
    private val trail = ArrayDeque<Pair<Double, Double>>()
    private val skids = ArrayList<ArrayList<Pair<Double, Double>>>()
    private val openSkid = arrayOfNulls<ArrayList<Pair<Double, Double>>>(4)

    /** Remembers where the car and its sliding tyres are now; call once per drawn frame. */
    fun record() {
        trail.addLast(car.x to car.y)
        while (trail.size > trailLength) trail.removeFirst()
        car.wheels.forEachIndexed { i, w ->
            val tire = car.tireOf(w)
            val sliding = abs(w.slipAngle) > tire.lateral.peakSlip() || abs(w.slipRatio) > tire.longitudinal.peakSlip()
            if (sliding) {
                val p = worldOf(w.px, w.py)
                val mark = openSkid[i] ?: ArrayList<Pair<Double, Double>>().also {
                    skids += it
                    openSkid[i] = it
                }
                mark += p
            } else openSkid[i] = null
        }
        while (skids.size > 400) skids.removeAt(0)
    }

    /** Forgets the path and the skid marks. */
    fun clear() {
        trail.clear()
        skids.clear()
        openSkid.fill(null)
    }

    private fun worldOf(px: Double, py: Double): Pair<Double, Double> {
        val c = cos(car.heading)
        val s = sin(car.heading)
        return (car.x + c * px - s * py) to (car.y + s * px + c * py)
    }

    private fun sx(x: Double) = (x - if (follow) car.x else 0.0) * scale
    private fun sy(y: Double) = -(y - if (follow) car.y else 0.0) * scale
    private fun inside(p: Pair<Double, Double>) = !follow || (abs(sx(p.first)) <= width / 2 && abs(sy(p.second)) <= height / 2)

    private fun FLine.to(p: Pair<Double, Double>, first: Boolean) {
        if (first) moveTo(sx(p.first), sy(p.second)) else lineTo(sx(p.first), sy(p.second))
    }

    /** A polyline through [points], broken where it leaves the window. */
    private fun path(points: Collection<Pair<Double, Double>>, rgba: Vec4, t: Double): FLine? {
        val line = FLine()
        var pen = false
        for (p in points) {
            if (!inside(p)) {
                pen = false
                continue
            }
            line.to(p, !pen)
            pen = true
        }
        if (line.nodes.size < 2) return null
        line.color = rgba
        line.thickness = t
        return line
    }

    private fun box(cx: Double, cy: Double, angle: Double, length: Double, width: Double): List<Pair<Double, Double>> {
        val c = cos(angle)
        val s = sin(angle)
        return [1.0 to 1.0, -1.0 to 1.0, -1.0 to -1.0, 1.0 to -1.0].map { (u, v) ->
            val lx = u * length / 2
            val ly = v * width / 2
            worldOf(cx + c * lx - s * ly, cy + s * lx + c * ly)
        }
    }

    private fun polygon(points: List<Pair<Double, Double>>, rgba: Vec4, fill: Boolean): FLine = FLine().apply {
        points.forEachIndexed { i, p -> to(p, i == 0) }
        to(points[0], false)
        color = rgba
        filled = fill
        stroked = !fill
        thickness = 1.5
    }

    /** The path, skid marks, body and wheels, in drawing order. */
    fun lines(): List<FLine> {
        val out = ArrayList<FLine>()
        if (follow) {
            // An invisible frame the size of the window, so the fit, and so the scale, never changes.
            out += FLine().apply {
                moveTo(-width / 2, -height / 2)
                lineTo(width / 2, -height / 2)
                lineTo(width / 2, height / 2)
                lineTo(-width / 2, height / 2)
                lineTo(-width / 2, -height / 2)
                color = vec(1.0, 1.0, 1.0, 0.08)
                thickness = 1.0
            }
            if (gridSpacing > 0) {
                val g = gridSpacing
                val nx = (width / 2 / scale / g).toInt() + 1
                val ny = (height / 2 / scale / g).toInt() + 1
                val gx = Math.floor(car.x / g) * g
                val gy = Math.floor(car.y / g) * g
                for (i in -nx..nx + 1) for (j in -ny..ny + 1) {
                    val p = (gx + i * g) to (gy + j * g)
                    if (!inside(p)) continue
                    out += FLine().apply {
                        moveTo(sx(p.first) - 2, sy(p.second))
                        lineTo(sx(p.first) + 2, sy(p.second))
                        color = vec(1.0, 1.0, 1.0, 0.25)
                        thickness = 1.0
                    }
                }
            }
        }
        path(trail, vec(0.45, 0.75, 1.0, 0.55), 1.2)?.let { out += it }
        for (mark in skids) path(mark, vec(0.75, 0.62, 0.5, 0.55), 0.22 * scale)?.let { out += it }
        val p = car.params
        out += polygon(box((p.cgToFront - p.cgToRear) / 2, 0.0, 0.0, p.wheelbase + 1.5, p.track + 0.3), vec(0.85, 0.88, 0.92, 1.0), true)
        out += polygon(box(p.cgToFront + 0.15, 0.0, 0.0, 0.5, p.track - 0.1), vec(0.3, 0.35, 0.42, 1.0), true)
        for (w in car.wheels) {
            val angle = if (w.front) car.inputs.steer else 0.0
            out += polygon(box(w.px, w.py, angle, 2 * p.wheelRadius, 0.24), usageColor(car.tireOf(w).usage(w.fx, w.fy, w.load)), true)
        }
        return out
    }

    companion object {
        /** Green at rest, through yellow, to red at the edge of the friction ellipse. */
        fun usageColor(usage: Double): Vec4 {
            val u = usage.coerceIn(0.0, 1.0)
            return if (u < 0.5) vec(0.2 + 1.6 * u, 0.85, 0.3, 1.0) else vec(1.0, 0.85 - 1.5 * (u - 0.5), 0.3 - 0.4 * (u - 0.5), 1.0)
        }
    }
}

/**
 * The friction ellipse of each tyre, laid out as the tyres sit on the car (front at the top), with
 * the force each one is making as a dot and a spoke from the centre.
 *
 * Each ellipse's half-width is the most lateral force the tyre can make at its present load and its
 * half-height the most longitudinal force, so the ellipses grow and shrink as load moves between
 * the tyres. The faint circle is the same tyre at its static load. Forward force is drawn up and
 * leftward force left, as if looking down on the car. [radius] pixels is a static-load peak force.
 */
fun Car.frictionCircleLines(radius: Double = 50.0, gap: Double = 30.0): List<FLine> {
    val out = ArrayList<FLine>()
    val g = 9.81
    val staticLoads = [
        params.mass * g * params.cgToRear / params.wheelbase / 2,
        params.mass * g * params.cgToFront / params.wheelbase / 2,
    ]
    wheels.forEachIndexed { i, w ->
        val tire = tireOf(w)
        val static = staticLoads[if (w.front) 0 else 1]
        val ref = tire.maxFy(static)
        val cx = (if (w.py > 0) -1 else 1) * (radius + gap / 2)
        val cy = (if (w.front) -1 else 1) * (radius * 1.25 + gap / 2)
        fun ellipse(rx: Double, ry: Double, rgba: Vec4, t: Double) = FLine().apply {
            for (k in 0..64) {
                val a = k * 2 * Math.PI / 64
                if (k == 0) moveTo(cx + rx * cos(a), cy + ry * sin(a)) else lineTo(cx + rx * cos(a), cy + ry * sin(a))
            }
            color = rgba
            thickness = t
        }
        out += ellipse(radius, radius * tire.maxFx(static) / ref, vec(1.0, 1.0, 1.0, 0.25), 1.0)
        val usage = tire.usage(w.fx, w.fy, w.load)
        out += ellipse(radius * tire.maxFy(w.load) / ref, radius * tire.maxFx(w.load) / ref, CarView.usageColor(usage), 2.0)
        val dx = cx - radius * w.fy / ref
        val dy = cy - radius * w.fx / ref
        out += FLine().apply {
            moveTo(cx, cy)
            lineTo(dx, dy)
            color = vec(1.0, 1.0, 1.0, 0.8)
            thickness = 1.5
        }
        out += FLine().apply {
            for (k in 0..16) {
                val a = k * 2 * Math.PI / 16
                if (k == 0) moveTo(dx + 5 * cos(a), dy + 5 * sin(a)) else lineTo(dx + 5 * cos(a), dy + 5 * sin(a))
            }
            color = CarView.usageColor(usage)
            filled = true
            stroked = false
        }
    }
    return out
}
