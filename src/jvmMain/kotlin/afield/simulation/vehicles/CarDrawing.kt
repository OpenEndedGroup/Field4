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
 * a tyre was at the edge of its friction ellipse.
 *
 *     val car = Car()
 *     val view = CarView(car)
 *     loop {
 *         car.advance(1 / 60.0)
 *         view.record()
 *         lines(view.lines(), w = 640.0, h = 480.0)
 *     }
 *
 * World metres become [scale] pixels, with world `y` drawn upward.
 */
class CarView(
    /** The car to draw. */
    val car: Car,
    /** Pixels per metre. */
    var scale: Double = 8.0,
    /** How many path points to keep. */
    var trailLength: Int = 3000,
) {
    private val trail = ArrayDeque<Pair<Double, Double>>()
    private val skids = ArrayList<ArrayList<Pair<Double, Double>>>()
    private val openSkid = arrayOfNulls<ArrayList<Pair<Double, Double>>>(4)

    /** Remembers where the car and its sliding tyres are now; call once per drawn frame. */
    fun record() {
        trail.addLast(car.x to car.y)
        while (trail.size > trailLength) trail.removeFirst()
        car.wheels.forEachIndexed { i, w ->
            val sliding = car.tireOf(w).usage(w.fx, w.fy, w.load) > 0.97 &&
                (abs(w.slipAngle) > car.tireOf(w).lateral.peakSlip() || abs(w.slipRatio) > car.tireOf(w).longitudinal.peakSlip())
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

    private fun FLine.to(p: Pair<Double, Double>, first: Boolean) {
        if (first) moveTo(p.first * scale, -p.second * scale) else lineTo(p.first * scale, -p.second * scale)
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
        if (trail.size > 1) out += FLine().apply {
            trail.forEachIndexed { i, p -> to(p, i == 0) }
            color = vec(0.45, 0.75, 1.0, 0.55)
            thickness = 1.2
        }
        for (s in skids) if (s.size > 1) out += FLine().apply {
            s.forEachIndexed { i, p -> to(p, i == 0) }
            color = vec(0.05, 0.05, 0.05, 0.75)
            thickness = 0.2 * scale
        }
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
