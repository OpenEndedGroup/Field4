import afield.geometry.path.*

val quill =
    (0..480).map { i ->
        val t = i / 480.0
        val a = t * 6.2831853
        vec(460 * t + 45 * sin(3 * a), 70 * sin(a) + 36 * sin(3 * a + 0.45) + 9 * sin(8 * a), 0)
    }
val scroll =
    (0..540).map { i ->
        val t = i / 540.0
        val a = t * 14.0
        val r = 108 * (1 - t) + 13 + 4 * sin(7 * a)
        vec(r * cos(a), r * sin(a), 0)
    }
val ink =
    (0..360).map { i ->
        val t = i / 360.0
        vec(i, 32 * sin(10 * t) + 12 * sin(27 * t) + 2 * sin(91 * t), 0)
    }

propUpDown<Map<String, List<Vec3>>>(strokes) = mapOf("Quill" to quill, "Scroll" to scroll, "Stroke" to ink)
