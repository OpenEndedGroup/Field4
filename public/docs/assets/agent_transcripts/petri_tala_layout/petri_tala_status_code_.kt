import afield.simulation.petri.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun philosophers(count: Int = 5): PetriNet = petri {
    for (index in 0 until count) place("fork.$index", tokens = 1)
    for (index in 0 until count) {
        val right = (index + 1) % count
        place("think.$index", tokens = 1)
        place("eat.$index")
        t("take.$index") {
            from("think.$index")
            from("fork.$index")
            from("fork.$right")
            to("eat.$index")
        }
        t("drop.$index") {
            from("eat.$index")
            to("think.$index")
            to("fork.$index")
            to("fork.$right")
        }
    }
}

val net = philosophers()

val headline =
    if (D2Layout.available) "helper present — d2 ${D2Layout.version}"
    else "helper absent — boxes 1 and 2 are the same drawing"

/*
Timing each layout once, in order, is the obvious thing and it lies: the first one pays
for JVM warmup and the second does not. Both are warmed, then measured three times from
a cleared cache, and the minimum kept — the reading least polluted by whatever else the
machine is doing.
*/
fun best(layout: PetriLayout): Long {
    net.frame(layout)
    var bestNs = Long.MAX_VALUE
    repeat(3) {
        // BOTH caches. `clearPetriLayoutCache` alone leaves D2Layout's own request
        // cache warm, and TALA then times at 0 ms because it is a map lookup.
        clearPetriLayoutCache()
        D2Layout.clearCache()
        val at = System.nanoTime()
        net.frame(layout)
        bestNs = minOf(bestNs, System.nanoTime() - at)
    }
    return bestNs / 1_000_000
}

// Eight solves of a dense net is many seconds of work, too long to hold the canvas still for:
// it runs on a worker, and the table appears when it is done.
display("main", "<div style=\"font:13px ui-monospace,monospace;color:#8a8a8a\">timing FORCE and TALA…</div>")
go {
    val (forceMs, talaMs, differ) = withContext(Dispatchers.Default) {
        val forceMs = best(PetriLayout.FORCE)
        // Without the helper TALA runs FORCE again; reuse its measured fallback instead of
        // running a second identical benchmark.
        val talaMs = if (D2Layout.available) best(PetriLayout.TALA) else forceMs
        val force = net.frame(PetriLayout.FORCE)
        val tala = net.frame(PetriLayout.TALA)
        Triple(forceMs, talaMs, net.placeNames.any { force.position(it) != tala.position(it) })
    }

    val detail =
        if (D2Layout.available)
            "The two drawings differ: **$differ**. False here would mean TALA fell back silently."
        else
            "differ = **$differ**, which is the fallback working. Build it with " +
                "`(cd native/field-d2-layout && go build -o build/field-d2-layout .)` — " +
                "Field prints that line itself, with an install hint when `go` is not on PATH."
    val talaHow = if (D2Layout.available) "subprocess, 3 seeds, best kept" else "FORCE fallback; same measurement"

    // Rendered rather than returned as a string, so the demo is something to look at.
    markdown(
        "main",
        """
        |### $headline
        |
        |$detail
        |
        || layout | best of 3 | how |
        ||:---|---:|:---|
        || FORCE | $forceMs ms | 48 seeded restarts, scored |
        || TALA | $talaMs ms | $talaHow |
        |
        |Best of 3, both warmed first: timing them once each in order flatters whichever runs second.
        |TALA is never chosen by `PetriLayout.AUTO`, so nothing already drawn changes.
        """.trimMargin(),
    )
}

headline
