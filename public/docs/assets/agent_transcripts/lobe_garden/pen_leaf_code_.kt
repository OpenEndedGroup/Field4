// One lap of a leaf. x travels towards the tip, y reaches out from the spine,
// z separates the two sides. Change the sine, then run just this box.
val width = 0.41
val blade =
    (0..48).map { i ->
        val u = 1.0 - abs(i - 24) / 24.0
        val side = if (i < 24) -1 else 1
        vec(u * u, u, side * width * sin(PI * u))
    }
propUpDown<List<Vec3>>(leafShape) = blade
