// The reference stroke from "A tree of lines, arcs and quadratics" and its spatial relative.
// Each path is just a list of xyz positions. Edit these and rerun boxes 2 and 3.
import afield.math.linalg.Vec3
import kotlin.math.*

val strokes = mutableListOf<List<Vec3>>()
fun wave(t: Double) = 32 * sin(10 * t) + 12 * sin(27 * t) + 2 * sin(91 * t)

strokes.add((0..360).map { i -> vec(i, wave(i / 360.0), 0) })
strokes.add(
    (0..360).map { i ->
        val t = i / 360.0
        vec(i, wave(t), 46 * cos(13 * t + 0.6) + 9 * sin(28 * t) + 4 * sin(56 * t))
    },
)

// A bundle of spatial polylines. Uneven point counts and nonuniform sample spacing.
// These use the reference signal to bend a pleated ribbon in three dimensions.
val layers = 64
for (j in 0 until layers) {
    val u = j.toDouble() / (layers - 1)
    val n = 112 + (j % 7) * 5
    strokes.add(
        (0..n).map { i ->
            val s = i.toDouble() / n
            val t = s + 0.026 * sin(2 * PI * s)
            val angle = 11 * t + 1.6 * sin(5 * t) + 1.25 * u
            val w = (u - 0.5) * (58 + 35 * sin(9 * t + 1))
            vec(
                360 * t + 9 * sin(2 * angle) * sin(PI * t),
                1.37 * wave(t) + w * cos(angle),
                38 * sin(13 * t) + w * sin(angle),
            )
        },
    )
}

// Known cases for the readback box. The circle lies in a tilted plane.
fun circle(turn: Double) =
    (0..90).map { i ->
        val a = turn * i / 90
        vec(12 + 50 * cos(a), 8 + 30 * sin(a), 3 + 40 * sin(a))
    }
strokes.add((0..40).map { i -> vec(i, 2 * i, 3 * i) })
strokes.add(circle(PI / 2))
strokes.add(circle(-1.5 * PI))
strokes.add(
    (0..80).map { i ->
        val t = i / 80.0
        vec(100 * t, 180 * t * (1 - t), 60 * t * (1 - t))
    },
)
strokes.add(listOf(vec(0, 0, 0), vec(10, 10, 10), vec(0, 0, 0)))
strokes.add(List(6) { vec(2, 2, 2) })
strokes.add(emptyList())

// std430 vec4 headers hold offset and count. Each sample is xyz and running
// distance. No control points, split locations or primitive tags go to the GPU.
val packed = FloatArray(4 * (strokes.size + strokes.sumOf { it.size }))
var cursor = strokes.size
for ((id, path) in strokes.withIndex()) {
    require(path.size <= 1025)
    packed[4 * id] = cursor.toFloat()
    packed[4 * id + 1] = path.size.toFloat()
    var distance = 0.0
    for ((i, p) in path.withIndex()) {
        require(p.isFinite())
        if (i > 0) distance += p.distance(path[i - 1])
        packed[4 * cursor] = p.x
        packed[4 * cursor + 1] = p.y
        packed[4 * cursor + 2] = p.z
        packed[4 * cursor + 3] = distance.toFloat()
        cursor++
    }
}
prop<FloatArray>(surveyData) = packed
prop<Int>(surveyLayers) = layers
println("${strokes.size} paths · ${cursor-strokes.size} points · ${packed.size*4} bytes")
