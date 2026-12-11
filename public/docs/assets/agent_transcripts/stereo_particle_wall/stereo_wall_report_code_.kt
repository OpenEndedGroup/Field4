/*
Every two seconds: the frame rate, each eye's GPU time on its own card, and each direction of the
link (bytes a frame, the trip's time and bandwidth, and how long the sending card waited for its
snapshot). The composite shows card A's frame minus what it reports as "frames old".
*/
import afield.cuda.GpuLink

leftEye.profileGpu = true
rightEye.profileGpu = true

fun eyeMs(eye: RenderToTexture) = eye.gpuSample?.milliseconds?.let { "%.1f ms".format(it) } ?: "-"
fun leg(link: GpuLink) = link.stats.let {
    "%d MB in %.2f ms (%.1f GB/s), sender waits %.2f ms"
        .format(it.bytesPerCopy / 1_000_000, it.meanCopyMs, it.gigabytesPerSecond, it.meanSnapshotMs)
}

frames {
    while (true) {
        val t0 = System.nanoTime()
        120 { frame() }
        val fps = 120 / ((System.nanoTime() - t0) / 1e9)
        println(
            "%.1f fps; eyes: left (A) ${eyeMs(leftEye)}, right (B) ${eyeMs(rightEye)}; ".format(fps) +
                "A to B ${leg(toB)}; B to A ${leg(toA)}; composite ${toB.framesA - toA.stampSeenByB} frames old",
        )
    }
}
