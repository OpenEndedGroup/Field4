# Where is Mars? How the page and its planets are checked

`public/docs/explainer_mars.md`, `dev_docs/agents/transcripts/explainer_mars.yaml`,
`src/jvmMain/kotlin/afield/simulation/orbits/Planets.kt`.

The structure follows Erwin Flaming's essay [Mars cannot be observed](https://erwinflaming.ca/mars), which states no licence. The
page takes its order of ideas and its comparison with the Moon, and none of its words, translations or pictures.

## The ephemeris

`Planet` evaluates VSOP87B (heliocentric longitude, latitude and distance, ecliptic and equinox of J2000), from the IMCCE's files
`VSOP87B.mer` to `VSOP87B.sat`. A term is kept if its amplitude, times T^k at T = 2 (the year 0 or 4000), is above 1e-6 rad or
au. That leaves 1,688 of 27,787 terms.

Checked against JPL Horizons (DE441), saved in `src/jvmTest/resources/afield/orbits/horizons_planets.txt`: heliocentric vectors
(centre `500@10`, TDB, ecliptic J2000) for fourteen dates, three in AD 130 to 140 and eleven from 1518 to 2026.

| planet | terms | worst, AD 130-140 | worst, 1518-2026 |
| --- | --- | --- | --- |
| Mercury | 124 | 2.0" | 0.6" |
| Venus | 74 | 1.5" | 1.2" |
| Earth | 86 | 0.9" | 1.1" |
| Mars | 245 | 4.8" | 1.4" |
| Jupiter | 453 | 1.7" | 1.1" |
| Saturn | 706 | 6.1" | 1.7" |

Mars seen from the Earth, in the ecliptic of date, is within 22" of Horizons' apparent longitude, which includes nutation (up to
17") where `Ecliptic.ofDate` does not. Latitudes agree to 1.1".

Uranus and Neptune are left out: at AD 130 VSOP87 itself, uncut, is 33" from DE441.

## The machines

"Fitted" means that `leastSquares` chose the angles (where each wheel stands on 1 January 1580, how fast it turns, which way it is off
centre) to minimise the squared miss in geocentric longitude over 1,096 nights, one in five, from 1 January 1580 to 1595 (Julian
calendar). Lengths are not fitted. The population of every number below is those nights.

| machine | lengths | average miss | worst |
| --- | --- | --- | --- |
| two wheels, no offset (`two wheels`) | 60, 39.5 | 376.1' | 2245' |
| Earth off centre, even about the centre (`off centre`) | 60, 39.5, 12 | 112.0' | 795' |
| Copernicus | 10,000, 1,460, 500, 6,580 | 16.9' | 94' |
| Ptolemy | 60, 39.5, 6, and an equant | 14.5' | 52' |
| the best circles, both with a second point | 1.52, 0.141; 1, 0.0174 | 5.7' | 21' |
| Kepler | 1.5237, e 0.093; 1, e 0.0169 | 0.7' | 3' |

Copernicus converts Ptolemy's lengths to 1,500 and 500 (V.15), then finds 1,460 from his own oppositions of 1512, 1518 and 1523 (V.16). With 1,500
in place of 1,460 and the angles fitted again, his machine misses by 15.4' on average and 63' at worst. That is most of the gap to Ptolemy's 14.5'; the rest is
the epicyclet standing in for the equant.

Fitting the lengths as well over 1580 to 1600 moves Ptolemy's from 14.5' to 14.4', with an epicycle of 60/1.520 = 39.5 and an eccentricity of
5.94. His values are 39½ and 6.

By their own constants, nothing fitted, one night in five for twelve years:

| | years | mean of absolute misses | mean miss | after taking the mean out |
| --- | --- | --- | --- | --- |
| Ptolemy | 128-140 | 65' | -65' | 18' |
| Copernicus | 1518-1530 | 48' | -39' | 34' |

The essay gives 64' and 47' and says it removed Ptolemy's constant of 1.1 degrees. By this calculation 64' is the figure before removing it.
Ptolemy's longitudes are counted from the equinox of date, Copernicus's from the first star of Aries (gamma Arietis, HIP 8832).

Sources, read directly: Toomer's *Almagest* for 3;32, 327;13 and 16;40 Cancer at the epoch of Nabonassar and the daily motions
0;31,26,36,53,51,33 and 0;27,41,40,19,20,58. *De revolutionibus* V.1 for 168;28,30,36 a year, V.16 for the opposition of 22 February
1523 (mean longitude 136;16, parallax 177;4, apogee 119;40, eccentricity 1460, epicyclet 500), V.19 for 6580, III.14 for the Sun's 359;44,49,7,4. The
translation used for Copernicus is a machine one (Source Library, 2026); its worked examples agree with these values, and its misprints were caught
that way.

## Tycho's four nights

Only the longitude of Mars from the Earth is an observation. The Sun's is "from Tycho's calculation", and Mars from the Sun is Kepler's hypothesis of
chapter 16, fitted to oppositions. The readings are from 4 March 1590 (7:10), 23 January 1592 (7:20), 7 December 1593 (8:00) and 25 October 1595 (8:10); Kepler
moves the last three to 20 January 6:45, 7 December 6:15 and 25 October 5:45 with Mars's daily motion, and takes 3' off the first for refraction. The 3600 (3.6%)
that he quotes as Brahe's is in the same chapter; "at least two minutes" for the readings is in chapter 18.

Donahue's translation of the *Astronomia nova*, chapter 26, gives for each night the observed longitude of Mars, Tycho's longitude of
the Sun and the heliocentric longitude of Mars from the hypothesis of chapter 16. The dates are the "reduced" ones of 4 March 1590, 20 January 1592, 7 December 1593 and
25 October 1595, old style. (Chapter 24, and the essay, have the next day in each case; that is an earlier version of the same calculation.)

Against `Planet`, Mars is out by 0.1', 2.0', 2.8' and 0.7', the Sun by 7.8', 5.8', 0.1' and 6.1', and the heliocentric longitude by about 5'. The
Sun-Earth distances that follow are 0.13% to 0.23% of the Sun-Mars distance from the true ones. Kepler's fourth, 67,220, is a slip of his
for 67,171, which Donahue notes; the box calculates it.

The best circle through the four has its centre 2.3% of its radius from the Sun, 4 degrees from the true direction. With calculated directions for
seventeen returns it is 1.6%. The Earth's eccentricity was 1.69%.

## Traps

- A circle whose second point is as far beyond the centre as the Sun is short of it differs from the ellipse with equal areas by e²/4 sin 2m, 7.4' for
  Mars. Fitted to the real Mars it misses by up to 9.1'; Kepler reports 8' from Tycho's oppositions.
- The heliocentric check of an unbisected equant (Kepler's "vicarious hypothesis") gives 2.1' at worst, as he found, with the wrong distances.
- Several figures drawing at once share one connection and drop frames. The films are made from `docs_capture/explainer_mars_still.yaml`.
