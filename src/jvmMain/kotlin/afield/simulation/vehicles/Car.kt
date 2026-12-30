package afield.simulation.vehicles

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sign
import kotlin.math.sin

/**
 * An engine's full-throttle torque as a function of speed: a piecewise-linear curve through
 * `(rpm, newton-metres)` points, with an idle speed below which it is read flat and a redline above
 * which it makes nothing (the rev limiter).
 *
 *     val engine = TorqueCurve([1000.0 to 180.0, 4500.0 to 360.0, 7000.0 to 260.0])
 *     println(engine.torque(3000.0))          // N·m at 3000 rpm
 *     println(engine.power(3000.0) / 1000)    // kW at 3000 rpm
 *
 * Power is torque times angular speed, `P = T · rpm · 2π / 60`, so the power peak always sits at a
 * higher speed than the torque peak.
 */
data class TorqueCurve(
    /** `(rpm, N·m)` points in increasing rpm. */
    val points: List<Pair<Double, Double>> = DEFAULT_POINTS,
    /** The lowest speed the engine turns at; below it the torque is read here. */
    val idleRpm: Double = 1000.0,
    /** Above this speed the engine makes no torque. */
    val redlineRpm: Double = 7000.0,
) {
    init {
        require(points.size >= 2) { "a torque curve needs at least two points, got ${points.size}" }
        require(points.zipWithNext().all { (a, b) -> b.first > a.first }) { "torque curve rpm must increase: $points" }
    }

    /** Full-throttle torque in N·m at [rpm]. */
    fun torque(rpm: Double): Double {
        if (rpm > redlineRpm) return 0.0
        val r = max(rpm, idleRpm)
        if (r <= points.first().first) return points.first().second
        if (r >= points.last().first) return points.last().second
        val i = points.indexOfFirst { it.first >= r }
        val (r0, t0) = points[i - 1]
        val (r1, t1) = points[i]
        return t0 + (t1 - t0) * (r - r0) / (r1 - r0)
    }

    /** Full-throttle power in watts at [rpm]. */
    fun power(rpm: Double): Double = torque(rpm) * max(rpm, idleRpm) * 2 * PI / 60

    /** The rpm, sampled every 10 rpm from idle to redline, of the most torque. */
    fun peakTorqueRpm(): Double = sweep().maxBy { torque(it) }

    /** The rpm, sampled every 10 rpm from idle to redline, of the most power. */
    fun peakPowerRpm(): Double = sweep().maxBy { power(it) }

    private fun sweep() = generateSequence(idleRpm) { it + 10.0 }.takeWhile { it <= redlineRpm }

    companion object {
        /** A 2-litre petrol engine's shape: 360 N·m at 4500 rpm, about 200 kW near 6000. */
        val DEFAULT_POINTS = [
            1000.0 to 180.0, 2000.0 to 260.0, 3000.0 to 320.0, 4500.0 to 360.0,
            5500.0 to 350.0, 6500.0 to 300.0, 7000.0 to 260.0,
        ]
    }
}

/** Which wheels the engine drives. */
enum class Drive { REAR, FRONT, ALL }

/**
 * Everything about a [Car] that does not change while it drives: masses, lengths, the engine, the
 * gearbox and the tyres. All SI units: kilograms, metres, newtons, seconds, radians.
 */
data class CarParams(
    /** Total mass, kg. */
    val mass: Double = 1300.0,
    /** Yaw moment of inertia about the centre of mass, kg·m². */
    val yawInertia: Double = 2000.0,
    /** Centre of mass to front axle, m. */
    val cgToFront: Double = 1.2,
    /** Centre of mass to rear axle, m. */
    val cgToRear: Double = 1.4,
    /** Distance between left and right contact patches, m. */
    val track: Double = 1.55,
    /** Height of the centre of mass, m: the lever for load transfer. */
    val cgHeight: Double = 0.5,
    /** Rolling radius of every wheel, m. */
    val wheelRadius: Double = 0.32,
    /** Spin inertia of one wheel with its share of the drivetrain, kg·m². */
    val wheelInertia: Double = 1.2,
    /** The engine. */
    val engine: TorqueCurve = TorqueCurve(),
    /** Forward gear ratios, first gear first. */
    val gears: List<Double> = [3.2, 2.1, 1.5, 1.15, 0.92, 0.75],
    /** Reverse gear ratio, used when [Car.gear] is `-1`. */
    val reverseGear: Double = 3.0,
    /** Final-drive ratio, multiplied into every gear. */
    val finalDrive: Double = 3.7,
    /** Fraction of engine torque that reaches the wheels. */
    val drivetrainEfficiency: Double = 0.9,
    /** Engine braking at the redline with the throttle shut, N·m at the crank. */
    val engineBraking: Double = 40.0,
    /** Which wheels are driven. Torque is split equally between them, as through open differentials. */
    val drive: Drive = Drive.REAR,
    /** Brake torque per front wheel at full pedal, N·m. */
    val frontBrakeTorque: Double = 2400.0,
    /** Brake torque per rear wheel at full pedal, N·m. */
    val rearBrakeTorque: Double = 1400.0,
    /** Handbrake torque per rear wheel, N·m. */
    val handbrakeTorque: Double = 3000.0,
    /**
     * Time constant, s, with which load transfer follows the accelerations: the suspension's roll and
     * pitch take time, and an instantaneous transfer feeds a step's force straight back into the next
     * step's loads, which flips the front tyres' loads back and forth when they near zero slip.
     */
    val loadTransferLag: Double = 0.08,
    /** Aerodynamic drag, `F = dragCoefficient · v²`, N·s²/m². */
    val dragCoefficient: Double = 0.4,
    /** Front tyres. */
    val frontTire: Tire = Tire(),
    /** Rear tyres. */
    val rearTire: Tire = Tire(),
    /** Shift up above this rpm when [Car.autoShift] is on. */
    val shiftUpRpm: Double = 6500.0,
    /** Shift down below this rpm when [Car.autoShift] is on. */
    val shiftDownRpm: Double = 2500.0,
) {
    /** Wheelbase, m. */
    val wheelbase: Double get() = cgToFront + cgToRear
}

/** What the driver is doing: pedals from 0 to 1, steering in radians at the front wheels. */
data class CarInputs(
    /** Accelerator, 0..1. */
    var throttle: Double = 0.0,
    /** Brake pedal, 0..1. */
    var brake: Double = 0.0,
    /** Front-wheel steering angle, radians, positive to the left. */
    var steer: Double = 0.0,
    /** Handbrake on the rear wheels, 0..1. */
    var handbrake: Double = 0.0,
)

/** One wheel's state and the last step's tyre quantities, read for drawing and for tests. */
class Wheel(
    /** Position of the contact patch relative to the centre of mass, car frame, m (x forward, y left). */
    val px: Double,
    /** See [px]. */
    val py: Double,
    /** Whether this is a front (steered) wheel. */
    val front: Boolean,
) {
    /** Spin rate, rad/s; positive rolls the car forward. */
    var omega = 0.0

    /** Slip ratio at the last step. */
    var slipRatio = 0.0

    /** Slip angle at the last step, radians. */
    var slipAngle = 0.0

    /** Vertical load at the last step, N. */
    var load = 0.0

    /** Longitudinal tyre force at the last step, wheel frame, N. */
    var fx = 0.0

    /** Lateral tyre force at the last step, wheel frame, N. */
    var fy = 0.0

    /** Drive torque delivered to this wheel at the last step, N·m. */
    var driveTorque = 0.0
}

/**
 * A four-wheeled car on flat ground, seen from above: an engine, a gearbox, four wheels with their
 * own spin, a [Tire] at each corner and a rigid chassis with three degrees of freedom (two of
 * translation and yaw). [step] advances it by a fixed [dt].
 *
 *     val car = Car()
 *     car.vx = 15.0
 *     car.inputs.throttle = 1.0
 *     car.inputs.steer = 0.15
 *     repeat(3000) { car.step() }
 *     println(car.yawRate)
 *
 * #### One step
 *
 * 1. **Load.** Each wheel carries its static share of the weight, shifted rearward by the
 *    forward acceleration (`ΔFz = m·ax·h / L`) and outward by its sideways acceleration
 *    (`ΔFz = m·ay·h / track`, split between the axles by weight distribution), both followed with
 *    the lag [CarParams.loadTransferLag] the suspension adds.
 * 2. **Slip.** The velocity of each contact patch, rotated into the wheel's frame, gives a slip ratio
 *    `κ = (ω·R − vx) / |vx|` against the wheel's spin and a slip angle `α = −atan(vy / |vx|)`.
 *    Both use a floor of 1 m/s under `|vx|` so a car at rest does not divide by zero.
 * 3. **Force.** [Tire.force] turns slip and load into a force inside the friction ellipse.
 * 4. **Wheels.** Engine torque, through gear, final drive and efficiency, is split between the
 *    driven wheels; the brakes oppose spin. Each wheel's spin is integrated against the reaction
 *    torque `Fx·R`, implicitly in that reaction, since the tyre is far stiffer than the wheel is heavy.
 * 5. **Chassis.** The tyre forces, rotated into the car's frame, and drag give a forward and
 *    sideways acceleration and a yaw moment, integrated by semi-implicit Euler.
 */
class Car(
    /** The car's fixed parameters; replace with `copy(...)` to change one while it drives. */
    var params: CarParams = CarParams(),
) {
    /** Fixed time step, s. Stable to about 1/500. */
    var dt: Double = 1.0 / 1000

    /** World position of the centre of mass, m. */
    var x = 0.0

    /** See [x]. */
    var y = 0.0

    /** Heading, radians, anticlockwise from the world x axis. */
    var heading = 0.0

    /** Forward speed in the car's frame, m/s. */
    var vx = 0.0

    /** Leftward speed in the car's frame, m/s. */
    var vy = 0.0

    /** Yaw rate, rad/s, positive turning left. */
    var yawRate = 0.0

    /** Forward acceleration felt in the car at the last step, m/s². */
    var ax = 0.0
        private set

    /** Leftward acceleration felt in the car at the last step, m/s²: the lateral acceleration. */
    var ay = 0.0
        private set

    private var axLoad = 0.0
    private var ayLoad = 0.0

    /** Current gear: 1.. forward, 0 neutral, −1 reverse. */
    var gear = 1

    /** Shift between [CarParams.shiftDownRpm] and [CarParams.shiftUpRpm] by itself. */
    var autoShift = true

    /** The driver. */
    val inputs = CarInputs()

    /** Engine speed at the last step, rpm. */
    var rpm = 0.0
        private set

    /** Simulated time, s. */
    var time = 0.0
        private set

    /** The wheels: front left, front right, rear left, rear right. */
    val wheels: List<Wheel> = run {
        val p = params
        [
            Wheel(p.cgToFront, p.track / 2, true),
            Wheel(p.cgToFront, -p.track / 2, true),
            Wheel(-p.cgToRear, p.track / 2, false),
            Wheel(-p.cgToRear, -p.track / 2, false),
        ]
    }

    /** Ground speed, m/s. */
    val speed: Double get() = hypot(vx, vy)

    /** The angle between where the car points and where it goes, radians: the drift angle. */
    val sideslip: Double get() = if (speed < 0.5) 0.0 else atan2(vy, abs(vx))

    /** Mean slip angle of the front tyres, radians. */
    val frontSlipAngle: Double get() = (wheels[0].slipAngle + wheels[1].slipAngle) / 2

    /** Mean slip angle of the rear tyres, radians. */
    val rearSlipAngle: Double get() = (wheels[2].slipAngle + wheels[3].slipAngle) / 2

    /** The tyre for [wheel]. */
    fun tireOf(wheel: Wheel): Tire = if (wheel.front) params.frontTire else params.rearTire

    /** Puts the car at rest at `(x, y)` facing [heading], rolling forward at [speed] with its wheels matched. */
    fun place(x: Double = 0.0, y: Double = 0.0, heading: Double = 0.0, speed: Double = 0.0) {
        this.x = x
        this.y = y
        this.heading = heading
        vx = speed
        vy = 0.0
        yawRate = 0.0
        ax = 0.0
        ay = 0.0
        axLoad = 0.0
        ayLoad = 0.0
        time = 0.0
        for (w in wheels) w.omega = speed / params.wheelRadius
    }

    private fun isDriven(w: Wheel) = when (params.drive) {
        Drive.REAR -> !w.front
        Drive.FRONT -> w.front
        Drive.ALL -> true
    }

    private fun ratio(): Double = when {
        gear > 0 -> params.gears[(gear - 1).coerceAtMost(params.gears.size - 1)]
        gear < 0 -> -params.reverseGear
        else -> 0.0
    } * params.finalDrive

    /** Advances by [seconds], in steps of [dt]. */
    fun advance(seconds: Double) {
        var left = seconds
        while (left > 1e-12) {
            step()
            left -= dt
        }
    }

    /** Advances by one [dt]. */
    fun step() {
        val p = params
        val m = p.mass
        val g = 9.81
        val l = p.wheelbase
        val delta = inputs.steer
        val cd = cos(delta)
        val sd = sin(delta)

        // 1. Load, from the accelerations, lagged by the suspension.
        val follow = if (p.loadTransferLag > 0) dt / (p.loadTransferLag + dt) else 1.0
        axLoad += (ax - axLoad) * follow
        ayLoad += (ay - ayLoad) * follow
        val frontStatic = m * g * p.cgToRear / l / 2
        val rearStatic = m * g * p.cgToFront / l / 2
        val longShift = m * axLoad * p.cgHeight / l / 2
        val latShift = m * ayLoad * p.cgHeight / p.track
        val latFront = latShift * p.cgToRear / l
        val latRear = latShift * p.cgToFront / l
        wheels[0].load = max(0.0, frontStatic - longShift - latFront)
        wheels[1].load = max(0.0, frontStatic - longShift + latFront)
        wheels[2].load = max(0.0, rearStatic + longShift - latRear)
        wheels[3].load = max(0.0, rearStatic + longShift + latRear)

        // 4a. Engine speed and drive torque, from the driven wheels' spin.
        val driven = wheels.filter { isDriven(it) }
        val ratio = ratio()
        val wheelOmega = driven.sumOf { it.omega } / driven.size
        val engineRpm = abs(wheelOmega * ratio) * 60 / (2 * PI)
        if (autoShift && gear > 0) {
            if (engineRpm > p.shiftUpRpm && gear < p.gears.size) gear++
            else if (engineRpm < p.shiftDownRpm && gear > 1) gear--
        }
        val r2 = ratio()
        rpm = max(p.engine.idleRpm, abs(wheelOmega * r2) * 60 / (2 * PI))
        val crank = inputs.throttle.coerceIn(0.0, 1.0) * p.engine.torque(rpm) -
            (1 - inputs.throttle.coerceIn(0.0, 1.0)) * p.engineBraking * (rpm / p.engine.redlineRpm) * sign(wheelOmega * r2)
        val totalDrive = crank * r2 * p.drivetrainEfficiency

        var fxBody = 0.0
        var fyBody = 0.0
        var moment = 0.0
        for (w in wheels) {
            val tire = tireOf(w)
            // 2. Slip, in the wheel's frame.
            val cvx = vx - yawRate * w.py
            val cvy = vy + yawRate * w.px
            val c = if (w.front) cd else 1.0
            val s = if (w.front) sd else 0.0
            val wvx = c * cvx + s * cvy
            val wvy = -s * cvx + c * cvy
            val denom = max(abs(wvx), 1.0)
            val kappa = (w.omega * p.wheelRadius - wvx) / denom
            val alpha = atan2(-wvy, denom)
            // 3. Force.
            val (fx, fy) = tire.force(kappa, alpha, w.load)
            w.slipRatio = kappa
            w.slipAngle = alpha
            w.fx = fx
            w.fy = fy

            // 4b. Spin, implicit in the tyre's reaction: k bounds dFx/dω from above.
            w.driveTorque = if (isDriven(w)) totalDrive / driven.size else 0.0
            val k = w.load * tire.loadScale(w.load) * tire.longitudinal.stiffness * p.wheelRadius / denom
            val inertia = p.wheelInertia + dt * p.wheelRadius * k
            val free = w.omega + dt * (w.driveTorque - p.wheelRadius * fx) / inertia
            val brake = inputs.brake.coerceIn(0.0, 1.0) * (if (w.front) p.frontBrakeTorque else p.rearBrakeTorque) +
                (if (w.front) 0.0 else inputs.handbrake.coerceIn(0.0, 1.0) * p.handbrakeTorque)
            val dBrake = dt * brake / inertia
            w.omega = if (abs(free) <= dBrake) 0.0 else free - sign(free) * dBrake

            // 5a. Into the car's frame.
            val bx = c * fx - s * fy
            val by = s * fx + c * fy
            fxBody += bx
            fyBody += by
            moment += w.px * by - w.py * bx
        }

        // 5b. Drag, against the velocity.
        val v = speed
        if (v > 1e-9) {
            fxBody -= p.dragCoefficient * v * vx
            fyBody -= p.dragCoefficient * v * vy
        }

        ax = fxBody / m
        ay = fyBody / m
        vx += (ax + yawRate * vy) * dt
        vy += (ay - yawRate * vx) * dt
        yawRate += moment / p.yawInertia * dt
        heading += yawRate * dt
        val ch = cos(heading)
        val sh = sin(heading)
        x += (vx * ch - vy * sh) * dt
        y += (vx * sh + vy * ch) * dt
        time += dt
    }
}

/**
 * A scripted driver that catches a rear-driven car's slide and holds it. Once the car is at more
 * than [trigger] radians to its path it points the front wheels along the front axle's own
 * direction of travel, plus [frontSlip] of slip for grip — which in a drift is opposite lock, or
 * countersteer — and corrects the drift angle with small steering and throttle terms in its error
 * from [target] and its rate.
 *
 *     val driver = DriftDriver()
 *     car.inputs.throttle = 1.0
 *     car.inputs.steer = 0.15
 *     loop { driver.drive(car, 1 / 60.0); car.advance(1 / 60.0) }
 *
 * Until the car slides [drive] leaves the inputs alone, so the script around it decides how the
 * slide starts. Steering by the front axle's velocity is what keeps the front tyres steady: a driver
 * that instead steers in proportion to the drift-angle error alone chases each twitch of the tail,
 * and its front slip angle saws between 0 and 17 degrees (the tests pin the difference). The drift
 * angle's rate is low-passed over [rateSmoothing] seconds, and the steering and throttle move at
 * most [steerRate] rad/s and [throttleRate] per second. Negative angles are a left-hand drift.
 */
class DriftDriver(
    /** The drift angle to hold, radians; negative for a left-hand bend. */
    var target: Double = -0.35,
    /** The drift angle at which the driver takes over, radians, same sign as [target]. */
    var trigger: Double = -0.12,
    /** Steering per radian of drift-angle error. */
    var steerGain: Double = 0.3,
    /** Steering per rad/s of drift-angle rate. */
    var steerDamping: Double = 0.2,
    /** Throttle per radian of drift-angle error. */
    var throttleGain: Double = 3.0,
    /** Throttle per rad/s of drift-angle rate. */
    var throttleDamping: Double = 0.6,
    /** Throttle with the drift angle on target. */
    var baseThrottle: Double = 0.95,
    /** Slip angle, radians, the front tyres are given beyond the front axle's direction of travel. */
    var frontSlip: Double = 0.1,
    /** Time constant of the low-pass on the drift angle's rate, s. */
    var rateSmoothing: Double = 0.05,
    /** Fastest the steering may move, rad/s. */
    var steerRate: Double = 10.0,
    /** Fastest the throttle may move, per second. */
    var throttleRate: Double = 20.0,
) {
    /** Whether the slide has been caught. */
    var drifting = false
        private set

    private var lastSideslip = Double.NaN
    private var rate = 0.0

    /** Forget the slide, for a fresh run. */
    fun reset() {
        drifting = false
        lastSideslip = Double.NaN
        rate = 0.0
    }

    /** Looks at [car] and, once it slides, sets its steering and throttle for the next [dt] seconds. */
    fun drive(car: Car, dt: Double) {
        val beta = car.sideslip
        if (!lastSideslip.isNaN() && dt > 0) {
            val raw = (beta - lastSideslip) / dt
            rate += (raw - rate) * (dt / (rateSmoothing + dt))
        }
        lastSideslip = beta
        if (!drifting && beta * sign(target) > abs(trigger)) drifting = true
        if (!drifting) return
        val error = beta - target
        // Point the front wheels along the front axle's own velocity, plus a little slip for grip,
        // and correct the drift angle on top of that.
        val along = atan2(car.vy + car.yawRate * car.params.cgToFront, max(abs(car.vx), 1.0))
        val steer = (along + frontSlip + steerGain * error + steerDamping * rate).coerceIn(-0.6, 0.6)
        val throttle = (baseThrottle + throttleGain * error + throttleDamping * rate).coerceIn(0.0, 1.0)
        val ds = steerRate * dt
        val dth = throttleRate * dt
        car.inputs.steer += (steer - car.inputs.steer).coerceIn(-ds, ds)
        car.inputs.throttle += (throttle - car.inputs.throttle).coerceIn(-dth, dth)
    }
}
