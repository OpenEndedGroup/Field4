import afield.runtime.lifecycle.LifecycleLedger

// How many times this box has run, kept on the box between runs.
val runs = ((thisBox.properties["rerun_count"] as? Int) ?: 0) + 1
thisBox.properties["rerun_count"] = runs
controlGroup("look") {
    slider("size", 0.0, 10.0, initialValue = 1.0) {}
}
// Every run arms a fresh recording of the same slider.
val take = recordControl("size", "look")
val recordings = LifecycleLedger.entries().count { it.kind == "control-recording" && it.ownerId == thisBox.id }
markdown("main", "run **$runs**: armed recordings held for this box = **$recordings**, this take armed = ${take.armed}")
