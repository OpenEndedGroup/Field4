package afield.simulation.vehicles

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PacejkaCarTest {
    /** With E = 0 the peak is at tan(π/2C)/B in closed form, and its height is D. */
    @Test
    fun magicFormulaPeakMatchesClosedForm() {
        for ((b, c, d) in listOf(Triple(10.0, 1.3, 1.0), Triple(12.0, 1.65, 1.2), Triple(6.0, 1.9, 0.8))) {
            val mf = MagicFormula(b, c, d, 0.0)
            val closed = tan(PI / (2 * c)) / b
            assertEquals(closed, mf.peakSlip(), 1e-12)
            assertEquals(d, mf(closed), 1e-12)
            // It is a maximum: both neighbours are lower.
            assertTrue(mf(closed * 0.99) < d && mf(closed * 1.01) < d)
        }
    }

    /** With E ≠ 0 the bisected peak satisfies the peak condition, is D high, and is a maximum of a dense sweep. */
    @Test
    fun magicFormulaPeakWithCurvature() {
        val mf = MagicFormula(10.0, 1.3, 1.0, 0.5)
        val xp = mf.peakSlip()
        val bx = mf.b * xp
        assertEquals(tan(PI / (2 * mf.c)), bx - mf.e * (bx - atan(bx)), 1e-9)
        assertEquals(1.0, mf(xp), 1e-12)
        val sweep = (0..20000).map { it * 0.5 / 20000 }
        val best = sweep.maxBy { mf(it) }
        assertEquals(xp, best, 0.5 / 20000 * 2)
        assertEquals(mf.b * mf.c * mf.d, (mf(1e-7) - mf(-1e-7)) / 2e-7, 1e-4)
    }

    /** Pure slip gives back each curve; combined slip stays inside the friction ellipse. */
    @Test
    fun combinedSlipStaysInsideTheEllipse() {
        val t = Tire()
        val fz = 4000.0
        assertEquals(t.fx(0.07, fz), t.force(0.07, 0.0, fz).first, 1e-9)
        assertEquals(t.fy(0.05, fz), t.force(0.0, 0.05, fz).second, 1e-9)
        for (k in listOf(-0.5, -0.1, 0.02, 0.1, 0.4)) for (a in listOf(-0.3, -0.05, 0.03, 0.1, 0.5)) {
            val (fx, fy) = t.force(k, a, fz)
            assertTrue(t.usage(fx, fy, fz) <= 1.0 + 1e-9, "usage at κ=$k α=$a")
        }
        // Spinning up under power costs side grip.
        assertTrue(abs(t.force(0.3, 0.05, fz).second) < 0.6 * abs(t.fy(0.05, fz)))
    }

    /** Load sensitivity: twice the load gives less than twice the peak force. */
    @Test
    fun loadSensitivityIsSublinear() {
        val t = Tire()
        assertTrue(t.maxFy(8000.0) < 2 * t.maxFy(4000.0))
        assertEquals(t.maxFy(8000.0), 8000.0 * (1 - 0.15), 1e-9)
    }

    /** The torque curve is read linearly, flat below idle, and power peaks above the torque peak. */
    @Test
    fun torqueCurve() {
        val e = TorqueCurve()
        assertEquals(290.0, e.torque(2500.0), 1e-9)
        assertEquals(180.0, e.torque(500.0), 1e-9)
        assertEquals(0.0, e.torque(7100.0), 1e-9)
        assertTrue(e.peakPowerRpm() > e.peakTorqueRpm())
    }

    private fun holdSpeed(car: Car, target: Double) {
        car.inputs.throttle = ((target - car.speed) * 0.5 + 0.15).coerceIn(0.0, 1.0)
    }

    /**
     * Steady cornering below the limit: the lateral acceleration the tyres make matches v²/R, with R
     * measured from the path the car actually drove.
     */
    @Test
    fun steadyStateCorneringMatchesVSquaredOverR() {
        val car = Car()
        car.place(speed = 15.0)
        car.inputs.steer = 0.05
        repeat(15000) {
            holdSpeed(car, 15.0)
            car.step()
        }
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        var aySum = 0.0
        var vSum = 0.0
        val n = 8000
        repeat(n) {
            holdSpeed(car, 15.0)
            car.step()
            xs += car.x
            ys += car.y
            aySum += car.ay
            vSum += car.speed
        }
        val (cx, cy, radius) = fitCircle(xs, ys)
        val v = vSum / n
        val ay = aySum / n
        val expected = v * v / radius
        println("steady cornering: v=${"%.3f".format(v)} R=${"%.3f".format(radius)} ay=${"%.4f".format(ay)} v²/R=${"%.4f".format(expected)} centre=(${"%.1f".format(cx)}, ${"%.1f".format(cy)})")
        assertTrue(ay < 0.6 * 9.81, "below the limit: ay=$ay")
        assertEquals(expected, ay, 0.02 * expected)
        // Below the limit no tyre is past its peak.
        val peak = car.params.rearTire.lateral.peakSlip()
        assertTrue(car.wheels.all { abs(it.slipAngle) < peak }, "slip angles under the peak")
        // A left-hand bend loads the right-hand (outside) wheels.
        assertTrue(car.yawRate > 0 && car.wheels[1].load > car.wheels[0].load && car.wheels[3].load > car.wheels[2].load, "outside wheels loaded")
    }

    /**
     * Power oversteer: with full throttle in second gear through a bend, the rear tyres spin up, the
     * rear slip angle passes the lateral peak, and the car yaws faster than its steering asks for.
     */
    @Test
    fun powerOversteerDrifts() {
        val car = Car()
        car.place(speed = 14.0)
        car.autoShift = false
        car.gear = 2
        car.inputs.steer = 0.12
        car.inputs.throttle = 0.15
        repeat(1500) { car.step() }
        car.inputs.throttle = 1.0
        val peak = car.params.rearTire.lateral.peakSlip()
        var maxRear = 0.0
        var maxRatio = 0.0
        var maxSideslip = 0.0
        repeat(1500) {
            car.step()
            maxRear = maxOf(maxRear, abs(car.rearSlipAngle))
            val neutral = car.speed * car.inputs.steer / car.params.wheelbase
            maxRatio = maxOf(maxRatio, car.yawRate / neutral)
            maxSideslip = maxOf(maxSideslip, abs(car.sideslip))
        }
        println("drift: rear slip ${"%.3f".format(maxRear)} rad vs peak ${"%.3f".format(peak)}, yaw/neutral ${"%.2f".format(maxRatio)}, sideslip ${"%.1f".format(maxSideslip * 180 / PI)} deg")
        assertTrue(maxRear > peak, "rear slip angle $maxRear passes the peak $peak")
        assertTrue(maxRatio > 1.3, "yaws faster than the steering asks: $maxRatio")
    }

    /** Runs the page's grip-then-drift script with [driver]; returns front slip angles and drift angles (degrees) over 7-12 s. */
    private fun heldDrift(driver: (Car) -> Unit): Triple<Car, List<Double>, List<Double>> {
        val car = Car()
        car.place(speed = 8.0)
        car.gear = 2
        car.autoShift = false
        val front = ArrayList<Double>()
        val drift = ArrayList<Double>()
        while (car.time < 12.0) {
            val t = car.time
            if (t < 2.0) {
                car.inputs.steer = 0.0
                car.inputs.throttle = 0.5
            } else if (t < 5.0) {
                car.inputs.steer = 0.08
                car.inputs.throttle = ((14.0 - car.speed) * 0.5 + 0.15).coerceIn(0.0, 1.0)
            } else driver(car)
            car.step()
            if (car.time > 7.0) {
                front += car.frontSlipAngle * 180 / PI
                drift += car.sideslip * 180 / PI
            }
        }
        return Triple(car, front, drift)
    }

    private fun sd(x: List<Double>): Double {
        val m = x.average()
        return sqrt(x.sumOf { (it - m) * (it - m) } / x.size)
    }

    /**
     * A held drift with [DriftDriver]: about 30 degrees to the path for five seconds, the rear tyres
     * past their peak throughout, the front wheels at opposite lock, and the front slip angle steady.
     */
    @Test
    fun driftDriverHoldsASteadyDrift() {
        val driver = DriftDriver()
        val (car, front, drift) = heldDrift { c ->
            if (!driver.drifting) {
                c.inputs.steer = 0.15
                c.inputs.throttle = 1.0
            }
            driver.drive(c, c.dt)
        }
        val p2p = front.max() - front.min()
        println("DriftDriver 7-12 s: drift ${"%.1f".format(drift.average())} deg (sd ${"%.2f".format(sd(drift))}), front slip sd ${"%.2f".format(sd(front))} deg, peak-to-peak ${"%.2f".format(p2p)} deg, speed ${"%.1f".format(car.speed)} m/s, steer ${"%.3f".format(car.inputs.steer)}")
        assertTrue(drift.average() < -20 && drift.average() > -40, "drift angle ${drift.average()}")
        assertTrue(sd(drift) < 1.0, "drift angle steady: sd ${sd(drift)}")
        assertTrue(p2p < 2.0, "front slip angle steady: peak-to-peak $p2p deg")
        assertTrue(car.inputs.steer < 0 && car.yawRate > 0, "opposite lock in a left-hand drift")
        assertTrue(abs(car.rearSlipAngle) > car.params.rearTire.lateral.peakSlip(), "rear past the peak")
    }

    /**
     * The driver the page first used, steering only in proportion to the drift-angle error: it holds
     * the drift too, but hunts, sawing the front slip angle through more than 10 degrees.
     */
    @Test
    fun errorOnlyCountersteerHunts() {
        var last = 0.0
        val (_, front, drift) = heldDrift { c ->
            val rate = (c.sideslip - last) / c.dt
            last = c.sideslip
            if (c.sideslip > -0.12 && c.inputs.steer > 0) {
                c.inputs.steer = 0.15
                c.inputs.throttle = 1.0
            } else {
                c.inputs.steer = (-0.1 + 1.5 * (c.sideslip + 0.35) + 0.4 * rate).coerceIn(-0.6, 0.6)
                c.inputs.throttle = (0.95 + 3.0 * (c.sideslip + 0.35) + 0.6 * rate).coerceIn(0.0, 1.0)
            }
        }
        val p2p = front.max() - front.min()
        println("error-only countersteer 7-12 s: drift ${"%.1f".format(drift.average())} deg, front slip sd ${"%.2f".format(sd(front))} deg, peak-to-peak ${"%.2f".format(p2p)} deg")
        assertTrue(p2p > 10.0, "hunts: $p2p")
    }

    /** The same bend at part throttle: understeer, the front slipping more than the rear. */
    @Test
    fun partThrottleUndersteers() {
        val car = Car()
        car.place(speed = 15.0)
        car.inputs.steer = 0.05
        repeat(8000) {
            holdSpeed(car, 15.0)
            car.step()
        }
        assertTrue(abs(car.frontSlipAngle) > abs(car.rearSlipAngle), "front ${car.frontSlipAngle} rear ${car.rearSlipAngle}")
    }

    /** Launching from rest, the car accelerates, shifts up and reaches a plausible speed. */
    @Test
    fun launchesAndShifts() {
        val car = Car()
        car.place()
        car.inputs.throttle = 1.0
        repeat(10000) { car.step() }
        println("launch: ${"%.1f".format(car.speed)} m/s after 10 s in gear ${car.gear}")
        assertTrue(car.speed in 30.0..60.0, "speed ${car.speed}")
        assertTrue(car.gear >= 3)
    }

    private fun fitCircle(xs: List<Double>, ys: List<Double>): Triple<Double, Double, Double> {
        // Kåsa's algebraic fit: solve for the centre by least squares on x² + y² + Dx + Ey + F = 0.
        val mx = xs.average()
        val my = ys.average()
        var suu = 0.0; var svv = 0.0; var suv = 0.0; var suuu = 0.0; var svvv = 0.0; var suvv = 0.0; var svuu = 0.0
        for (i in xs.indices) {
            val u = xs[i] - mx
            val v = ys[i] - my
            suu += u * u; svv += v * v; suv += u * v
            suuu += u * u * u; svvv += v * v * v; suvv += u * v * v; svuu += v * u * u
        }
        val b1 = 0.5 * (suuu + suvv)
        val b2 = 0.5 * (svvv + svuu)
        val det = suu * svv - suv * suv
        val uc = (b1 * svv - b2 * suv) / det
        val vc = (suu * b2 - suv * b1) / det
        val r = sqrt(uc * uc + vc * vc + (suu + svv) / xs.size)
        return Triple(uc + mx, vc + my, r)
    }
}
