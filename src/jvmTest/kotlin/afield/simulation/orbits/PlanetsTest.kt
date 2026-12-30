package afield.simulation.orbits

import kotlin.math.abs
import kotlin.math.acos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The planets against JPL's DE441, from the Horizons service (`horizons_planets.txt`, saved 2026-12-29): fourteen dates, three
 * around AD 130, the rest from 1518 to 2026. Nothing in the reference comes from VSOP87.
 */
class PlanetsTest {
    private val rows = javaClass.getResourceAsStream("/afield/orbits/horizons_planets.txt")!!.bufferedReader().readLines()
        .filter { !it.startsWith("#") }.map { it.split(" ") }

    private fun arcsec(a: Xyz, b: Xyz): Double {
        val u = a * (1 / a.length)
        val v = b * (1 / b.length)
        val d = (u - v).length
        return Math.toDegrees(if (d < 0.1) d else acos(u.x * v.x + u.y * v.y + u.z * v.z)) * 3600
    }

    private fun apart(a: Double, b: Double) = abs((a - b + 540) % 360 - 180)

    @Test
    fun placesRoundTheSunAgreeWithJpl() {
        val planets = rows.filter { it[0] != "SKY" }
        assertEquals(6 * 14, planets.size)
        for (row in planets) {
            val jd = row[1].toDouble()
            val truth = Xyz(row[2].toDouble(), row[3].toDouble(), row[4].toDouble())
            val ours = Planet.valueOf(row[0]).position(jd)
            val limit = if (jd < 2_000_000) 7.0 else 2.0
            assertTrue(arcsec(ours, truth) < limit, "${row[0]} at $jd: ${arcsec(ours, truth)}\"")
            assertTrue(abs(ours.length - truth.length) < 2e-5, "${row[0]} at $jd: distance ${ours.length} against ${truth.length}")
        }
    }

    @Test
    fun marsInTheSkyAgreesWithJplToHalfAMinuteOfArc() {
        val sky = rows.filter { it[0] == "SKY" }
        assertEquals(14, sky.size)
        for ((_, jd, longitude, latitude) in sky) {
            // JPL's longitudes include nutation, up to 17", and ours do not.
            val ours = Ecliptic.ofDate(Planet.MARS.fromEarth(jd.toDouble()), jd.toDouble())
            assertTrue(apart(ours.longitudeDeg, longitude.toDouble()) * 3600 < 25, "$jd: ${ours.longitudeDeg} against $longitude")
            assertTrue(abs(ours.latitudeDeg - latitude.toDouble()) * 3600 < 3, "$jd: ${ours.latitudeDeg} against $latitude")
        }
    }

    @Test
    fun theOppositionOf2025IsOnTheRightDay() {
        // 16 January 2025, 02:39 UT (Astronomical Almanac); 15-16 January to anyone who watched it.
        val found = Planet.MARS.oppositions(Frames.julianDate(2024, 6, 1), Frames.julianDate(2025, 6, 1))
        assertEquals(1, found.size)
        assertEquals(CalendarDate(2025, 1, 16), Frames.calendarDate(found[0]))
        val loop = Planet.MARS.retrogrades(Frames.julianDate(2024, 6, 1), Frames.julianDate(2025, 6, 1)).single()
        assertTrue(found[0] in loop.start..loop.end)
        assertTrue(Planet.VENUS.oppositions(Frames.julianDate(2024, 1, 1), Frames.julianDate(2026, 1, 1)).isEmpty())
    }

    @Test
    fun calendarsAgreeWithTheirAnchors() {
        assertEquals(2299160.5, Frames.oldStyle(1582, 10, 5)) // the day the calendars parted
        assertEquals(CalendarDate(1582, 10, 15), Frames.calendarDate(2299160.5))
        assertEquals(CalendarDate(1582, 10, 4), Frames.calendarDate(2299159.5))
        assertEquals(1448637.5, Frames.oldStyle(-746, 2, 26)) // Ptolemy's epoch, the first year of Nabonassar
        for (jd in listOf(1448637.5, 1768600.5, 2260000.5)) {
            val d = Frames.calendarDate(jd)
            assertEquals(jd, Frames.oldStyle(d.year, d.month, d.day))
        }
        assertEquals("4 March 1590", Frames.calendarDate(Frames.oldStyle(1590, 3, 4), oldStyle = true).toString())
        assertEquals("29 December 2026", Frames.calendarDate(Frames.julianDate(2026, 12, 29) + 0.9).toString())
        assertTrue(Frames.deltaT(Frames.oldStyle(130, 1, 1)) in 9000.0..9700.0)
        assertTrue(Frames.deltaT(Frames.julianDate(2026, 12, 29)) in 68.0..71.0)
    }

    @Test
    fun starsAreWhereTheyShouldBe() {
        assertEquals(1009, Star.bright.size)
        assertEquals("Sirius", Star.bright.first().name)
        val regulus = Star.bright.single { it.name == "Regulus" }.direction()
        assertEquals(149.83, regulus.longitudeDeg, 0.02)
        assertEquals(0.46, regulus.latitudeDeg, 0.02)
        // Back on the equator the catalogue's own numbers come out: Spica, 201.298° and -11.161°.
        val spica = Ecliptic.toEquator(Star.bright.single { it.name == "Spica" }.direction(), 2451545.0)
        assertEquals(201.298, spica.longitudeDeg, 0.001)
        assertEquals(-11.161, spica.latitudeDeg, 0.001)
    }
}
