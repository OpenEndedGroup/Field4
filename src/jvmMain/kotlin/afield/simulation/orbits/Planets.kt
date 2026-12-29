@file:afield.runtime.completion.CompletionCategory("Simulation")

/**
 * Where the naked-eye planets are, for any date from about 0 to 4000, and the stars behind them.
 *
 * [Planet.position] is a planet's place round the Sun and [Planet.fromEarth] its place as seen from the Earth. Both
 * are in astronomical units on the axes of the ecliptic of J2000: x towards the equinox, z towards the ecliptic's north.
 * [longitudeDeg] and [latitudeDeg] turn either into angles.
 *
 *     import afield.simulation.orbits.*
 *     import java.time.*
 *
 *     val now = Frames.julianOf(Instant.now())
 *     val mars = Planet.MARS.fromEarth(now)
 *     println("${mars.longitudeDeg.f1}° along the ecliptic, ${mars.length.f2} times as far as the Sun")
 *
 * Positions come from VSOP87 (Bretagnon and Francou, 1988), cut to its 1,688 largest terms. Against JPL's DE441 they
 * are within 2 seconds of arc from 1500 to 2030 and within 7 around AD 130. Dates are Julian dates; make one with
 * [Frames.julianOf], [Frames.julianDate] or, for a date in the Julian calendar, [Frames.oldStyle].
 */

package afield.simulation.orbits

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

private const val DEG = PI / 180.0
private const val J2000 = 2451545.0

/** Days light takes to cross one astronomical unit. */
private const val LIGHT_DAYS_PER_AU = 0.0057755183

/** One of the six planets known before the telescope. */
enum class Planet {
    MERCURY, VENUS, EARTH, MARS, JUPITER, SATURN;

    private class Series(val variable: Int, val power: Int, val terms: DoubleArray)

    private val series: List<Series> by lazy { tables.getValue(name) }

    /** Where the planet is at [julian], from the Sun's centre: au, ecliptic and equinox of J2000. */
    fun position(julian: Double): Xyz {
        val t = (julian - J2000) / 365250.0
        val sums = DoubleArray(3)
        for (s in series) {
            var sum = 0.0
            for (i in s.terms.indices step 3) sum += s.terms[i] * cos(s.terms[i + 1] + s.terms[i + 2] * t)
            sums[s.variable] += sum * t.pow(s.power)
        }
        val (l, b, r) = sums
        return Xyz(r * cos(b) * cos(l), r * cos(b) * sin(l), r * sin(b))
    }

    /**
     * Where the planet is seen from the Earth's centre at [julian]: au, ecliptic and equinox of J2000.
     *
     * The light left it some minutes earlier, and the Earth is moving, so both are taken at the moment it left. That
     * covers the light's travel and the aberration together.
     */
    fun fromEarth(julian: Double): Xyz {
        require(this != EARTH) { "the Earth has no place in its own sky" }
        val left = julian - LIGHT_DAYS_PER_AU * (position(julian) - EARTH.position(julian)).length
        return position(left) - EARTH.position(left)
    }

    /**
     * The times between [from] and [to] at which the planet moves backwards through the stars, east to west: one interval
     * for each loop, between the two nights when its longitude stands still.
     */
    fun retrogrades(from: Double, to: Double): List<Retrograde> {
        fun speed(t: Double) = turn(fromEarth(t + 0.05).longitudeDeg - fromEarth(t - 0.05).longitudeDeg)
        val out = ArrayList<Retrograde>()
        var start: Double? = null
        var t = from
        while (t < to) {
            val n = minOf(t + 2.0, to)
            if (speed(t) >= 0 && speed(n) < 0) start = crossing(t, n, ::speed)
            if (speed(t) < 0 && speed(n) >= 0 && start != null) {
                out += Retrograde(this, start, crossing(t, n, ::speed))
                start = null
            }
            t = n
        }
        return out
    }

    /** The moments between [from] and [to] at which the planet is opposite the Sun in the sky. None for Mercury and Venus. */
    fun oppositions(from: Double, to: Double): List<Double> {
        fun past(t: Double) = turn(fromEarth(t).longitudeDeg - Ecliptic.sunFromEarth(t).longitudeDeg - 180.0)
        val out = ArrayList<Double>()
        var t = from
        while (t < to) {
            val n = minOf(t + 5.0, to)
            val a = past(t); val b = past(n)
            if (a > 0 && b <= 0 && a - b < 90) out += crossing(t, n, ::past)
            t = n
        }
        return out
    }

    private companion object {
        /** An angle in degrees brought into (-180, 180]. */
        fun turn(deg: Double): Double = deg - 360.0 * floor((deg + 180.0) / 360.0)

        /** Where [f] changes sign between [a0] and [b0], to about a second. */
        fun crossing(a0: Double, b0: Double, f: (Double) -> Double): Double {
            var a = a0
            var b = b0
            val atA = f(a) >= 0
            while (abs(b - a) > 1e-5) {
                val m = (a + b) / 2
                if ((f(m) >= 0) == atA) a = m else b = m
            }
            return (a + b) / 2
        }

        val tables: Map<String, List<Series>> by lazy {
            val lines = Planet::class.java.getResourceAsStream("/afield/orbits/vsop87b_naked_eye.txt")!!.bufferedReader()
                .readLines().filter { !it.startsWith("#") }
            val out = HashMap<String, MutableList<Series>>()
            var i = 0
            while (i < lines.size) {
                val (planet, variable, power, count) = lines[i].split(" ")
                val terms = lines.subList(i + 1, i + 1 + count.toInt()).flatMap { it.split(" ") }.map { it.toDouble() }.toDoubleArray()
                out.getOrPut(planet) { ArrayList() } += Series(variable.toInt(), power.toInt(), terms)
                i += 1 + count.toInt()
            }
            out
        }
    }
}

/**
 * One backward loop of a planet, from [Planet.retrogrades].
 *
 * @param planet whose loop it is.
 * @param start when it stops and turns back, a Julian date.
 * @param end when it stops again and goes on.
 */
data class Retrograde(val planet: Planet, val start: Double, val end: Double) {
    /** How far back the planet goes, in degrees of longitude. */
    val widthDeg: Double get() = (planet.fromEarth(start).longitudeDeg - planet.fromEarth(end).longitudeDeg + 360.0) % 360.0
}

/** The angle of this point round the z axis from x, 0 to 360 degrees: the longitude of an ecliptic position. */
val Xyz.longitudeDeg: Double get() = (atan2(y, x) / DEG + 360.0) % 360.0

/** The angle of this point above the xy plane, -90 to 90 degrees: the latitude of an ecliptic position. */
val Xyz.latitudeDeg: Double get() = asin((z / length).coerceIn(-1.0, 1.0)) / DEG

/** The ecliptic, the plane of the Earth's path, as a frame for positions; see [Planet]. */
object Ecliptic {
    /** Where the Sun is seen from the Earth's centre at [julian]: au, ecliptic and equinox of J2000. */
    fun sunFromEarth(julian: Double): Xyz = Planet.EARTH.position(julian - LIGHT_DAYS_PER_AU) * -1.0

    /**
     * Turns a position from the ecliptic and equinox of J2000 to those of [julian].
     *
     * The equinox slides backwards through the stars by a degree in 72 years, so the longitudes in old tables, counted from
     * the equinox of their own day, need this before they can be compared.
     */
    fun ofDate(v: Xyz, julian: Double): Xyz {
        val t = (julian - J2000) / 36525.0
        val tilt = (47.0029 * t - 0.03302 * t * t + 0.00006 * t * t * t) / 3600 * DEG
        val node = (174.876384 - (869.8089 * t - 0.03536 * t * t) / 3600) * DEG
        val slide = (5029.0966 * t + 1.11113 * t * t - 0.000006 * t * t * t) / 3600 * DEG
        val a = cos(node) * v.x + sin(node) * v.y
        val b = -sin(node) * v.x + cos(node) * v.y
        val c = cos(tilt) * b + sin(tilt) * v.z
        val z = -sin(tilt) * b + cos(tilt) * v.z
        val q = node + slide
        return Xyz(cos(q) * a - sin(q) * c, sin(q) * a + cos(q) * c, z)
    }

    /**
     * Turns a position from the ecliptic of J2000 to the equator and equinox of [julian], the axes [Frames.temeToEcef] and
     * [Observer.look] take.
     */
    fun toEquator(v: Xyz, julian: Double): Xyz {
        val d = ofDate(v, julian)
        val t = (julian - J2000) / 36525.0
        val e = (23.4392911 - 0.0130042 * t - 1.64e-7 * t * t + 5.04e-7 * t * t * t) * DEG
        return Xyz(d.x, cos(e) * d.y - sin(e) * d.z, sin(e) * d.y + cos(e) * d.z)
    }
}

/**
 * A star of the bundled catalogue.
 *
 * @param hip its number in the Hipparcos catalogue.
 * @param magnitude its brightness: about -1.5 for Sirius, larger for fainter stars.
 * @param colorIndex B - V: about 0 for a white star, 1.5 for a red one.
 * @param name its proper name, or an empty string; the brightest stars near the ecliptic have one.
 */
class Star internal constructor(
    val hip: Int, val magnitude: Double, val colorIndex: Double, val name: String,
    private val raDeg: Double, private val decDeg: Double, private val pmRaMas: Double, private val pmDecMas: Double,
) {
    /** The direction of the star at [julian], a unit vector on the ecliptic and equinox of J2000, with its own slow motion included. */
    fun direction(julian: Double = J2000): Xyz {
        val years = (julian - 2448349.0625) / 365.25 // the catalogue is for 1991.25
        val dec = (decDeg + pmDecMas * years / 3.6e6) * DEG
        val ra = (raDeg + pmRaMas * years / 3.6e6 / cos(decDeg * DEG)) * DEG
        val y = cos(dec) * sin(ra)
        val z = sin(dec)
        val e = 23.4392911 * DEG
        return Xyz(cos(dec) * cos(ra), cos(e) * y + sin(e) * z, -sin(e) * y + cos(e) * z)
    }

    companion object {
        /** The 1,009 stars brighter than magnitude 4.6, brightest first, from the Hipparcos catalogue (ESA, 1997). */
        val bright: List<Star> by lazy {
            Star::class.java.getResourceAsStream("/afield/orbits/hipparcos_bright.csv")!!.bufferedReader().readLines().drop(2).map {
                val c = it.split(",")
                Star(c[0].toInt(), c[1].toDouble(), c[2].toDouble(), c[7], c[3].toDouble(), c[4].toDouble(), c[5].toDouble(), c[6].toDouble())
            }
        }
    }
}

/**
 * A day in a calendar, from [Frames.calendarDate]. Prints as `4 March 1590`.
 *
 * @param year the year, with 0 for 1 BC.
 * @param month 1 to 12.
 * @param day the day of the month.
 */
data class CalendarDate(val year: Int, val month: Int, val day: Int) {
    /** The month's English name. */
    val monthName: String get() = MONTHS[month - 1]

    override fun toString(): String = "$day $monthName $year"

    private companion object {
        val MONTHS = listOf(
            "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December",
        )
    }
}
