val hammock = ArrayList<Double>()
val cord = ArrayList<Double>()

// The last ten seconds of both, in newtons.
loop {
    hammock += notation.tension(notation.named("hammock")!!)
    cord += notation.tension(notation.named("cord")!!)
    if (hammock.size > 600) {
        hammock.removeFirst()
        cord.removeFirst()
    }
    showSignals("hammock" to hammock, "cord" to cord, yTitle = "newtons", width = 700, height = 260)
}
