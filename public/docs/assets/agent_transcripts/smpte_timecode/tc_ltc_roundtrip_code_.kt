import afield.io.timecode.*

// Four seconds of 29.97 drop-frame LTC across the one-minute boundary.
val start = Timecode.parse("00:00:58;00")
val ltc = LtcEncoder.render(start, 4.0, sampleRate = 48000)

// Play it back badly: quiet, offset, noisy, and speeding up from 0.9x to 1.1x.
val rng = java.util.Random(1)
val played = ArrayList<Float>()
var p = 0.0
while (p < ltc.size - 1) {
    val k = p.toInt()
    val v = ltc[k] + (ltc[k + 1] - ltc[k]) * (p - k).toFloat()
    played += v * 0.1f + 0.2f + rng.nextGaussian().toFloat() * 0.01f
    p += 0.9 + 0.2 * p / ltc.size
}

val frames = LtcDecoder(48000, TimecodeRate.FPS_2997_DF).decodeAll(played.toFloatArray())

// Decoded frame number, and the speed the decoder measured, against playback time.
val seconds = frames.map { it.sampleStart / 48000 }
showSignals(
    "decoded frame" to frames.map { it.timecode - start },
    x = seconds,
    channel = "frame",
    xTitle = "playback time, s",
    yTitle = "frames after 00:00:58;00",
    width = 1040,
    height = 260,
)
showSignals(
    "measured speed" to frames.map { it.speed },
    x = seconds,
    channel = "speed",
    xTitle = "playback time, s",
    yTitle = "× real time",
    width = 1040,
    height = 260,
)
markdown(
    "info",
    "decoded **${frames.size}** frames, ${frames.first().timecode} … ${frames.last().timecode}; " +
        "consecutive: ${frames.zipWithNext().all { (a, b) -> a.timecode + 1 == b.timecode }}; " +
        "across the minute: ${frames.map { it.timecode.toString() }.filter { it.startsWith("00:00:59;2") || it.startsWith("00:01:00;0") }}",
)
