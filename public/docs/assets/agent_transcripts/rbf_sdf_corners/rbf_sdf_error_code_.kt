/*
error against grid resolution: marching squares / cubes on the samples, and the RBF
reconstruction from the same samples, for a rectangle, a cube, and the unions of two turned
squares and two turned cubes
*/
fun rectangle(x: Double, y: Double): Double {
    val qx = abs(x - 0.04) - 0.57
    val qy = abs(y - 0.05) - 0.52
    return hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0)
}
val outline =
    (0 until 800).map { k ->
        val t = (k % 200) / 200.0
        when (k / 200) {
            0 -> vec(-0.53 + 1.14 * t, -0.47)
            1 -> vec(0.61, -0.47 + 1.04 * t)
            2 -> vec(0.61 - 1.14 * t, 0.57)
            else -> vec(-0.53, 0.57 - 1.04 * t)
        }
    }
val sizes2 = [8, 12, 16, 24, 32]
val squares = sizes2.map { n ->
    SdfReconstructionError.hausdorff2D(
        generateIsoContours(::rectangle, -1.0, 1.0, -1.0, 1.0, n, n, 0.0),
        ::rectangle,
        outline,
    )
}
val rebuilt2 = sizes2.map { n ->
    val field = rbfSdfReconstruction2D(::rectangle, extent = 1.0, n = n)
    val contours = generateIsoContours({ x, y -> field(x, y) }, -1.0, 1.0, -1.0, 1.0, 8 * n, 8 * n, 0.0)
    SdfReconstructionError.hausdorff2D(contours, ::rectangle, outline)
}

fun cube(x: Double, y: Double, z: Double): Double {
    val qx = abs(x - 0.03) - 0.55
    val qy = abs(y - 0.04) - 0.55
    val qz = abs(z + 0.02) - 0.55
    return sqrt(max(qx, 0.0).pow(2) + max(qy, 0.0).pow(2) + max(qz, 0.0).pow(2)) + min(max(qx, max(qy, qz)), 0.0)
}
// points on the cube's six faces, for the distance from the true surface back to each mesh
val surface =
    (0..2).flatMap { axis ->
        listOf(-1.0, 1.0).flatMap { side ->
            (0..30).flatMap { a ->
                (0..30).map { b ->
                    val p = DoubleArray(3)
                    p[axis] = [0.03, 0.04, -0.02][axis] + side * 0.55
                    p[(axis + 1) % 3] = [0.03, 0.04, -0.02][(axis + 1) % 3] - 0.55 + 1.1 * a / 30
                    p[(axis + 2) % 3] = [0.03, 0.04, -0.02][(axis + 2) % 3] - 0.55 + 1.1 * b / 30
                    p
                }
            }
        }
    }
val bounds = boundsAround(vec(0, 0, 0), 1.0)
val sizes3 = [6, 8, 12, 16]
val cubes = sizes3.map { n ->
    val mesh = marchingCubes({ p -> cube(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }, bounds, n, n, n)
    SdfReconstructionError.mesh(mesh, ::cube, surface).first
}
val rebuilt3 = sizes3.map { n ->
    val field = rbfSdfReconstruction3D(::cube, extent = 1.0, n = n)
    val mesh = marchingCubes(
        { p -> field(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() },
        bounds,
        4 * n,
        4 * n,
        4 * n,
    )
    SdfReconstructionError.mesh(mesh, ::cube, surface).first
}

// a square or cube of half-size `half` at `c`, turned `angle` about z: its distance, and its outline
fun turned(p: DoubleArray, c: DoubleArray, half: Double, angle: Double): Double {
    val dx = p[0] - c[0]
    val dy = p[1] - c[1]
    val local = doubleArrayOf(
        cos(angle) * dx + sin(angle) * dy,
        -sin(angle) * dx + cos(angle) * dy,
        if (p.size > 2) p[2] - c[2] else 0.0,
    )
    val q = DoubleArray(p.size) { abs(local[it]) - half }
    return sqrt(q.sumOf { max(it, 0.0).pow(2) }) + min(q.max(), 0.0)
}
fun toWorld(l: DoubleArray, c: DoubleArray, angle: Double): DoubleArray {
    val xy = doubleArrayOf(c[0] + cos(angle) * l[0] - sin(angle) * l[1], c[1] + sin(angle) * l[0] + cos(angle) * l[1])
    return if (l.size > 2) xy + (c[2] + l[2]) else xy
}

val squareA = doubleArrayOf(-0.22, -0.17)
val squareB = doubleArrayOf(0.27, 0.21)
fun twoSquares(x: Double, y: Double) =
    min(turned(doubleArrayOf(x, y), squareA, 0.42, 0.0), turned(doubleArrayOf(x, y), squareB, 0.38, PI / 7))
val unionOutline =
    listOf(squareA to 0.42 to 0.0, squareB to 0.38 to PI / 7)
        .flatMap { (ch, angle) ->
            val (c, half) = ch
            (0 until 1200).map { k ->
                val t = -half + 2 * half * (k % 300) / 300
                val l = when (k / 300) {
                    0 -> doubleArrayOf(t, -half)
                    1 -> doubleArrayOf(half, t)
                    2 -> doubleArrayOf(-t, half)
                    else -> doubleArrayOf(-half, -t)
                }
                toWorld(l, c, angle)
            }
        }
        .filter { abs(twoSquares(it[0], it[1])) < 1e-7 }
        .map { vec(it[0], it[1]) }
val unionSquares = sizes2.map { n ->
    SdfReconstructionError.hausdorff2D(
        generateIsoContours(::twoSquares, -1.0, 1.0, -1.0, 1.0, n, n, 0.0),
        ::twoSquares,
        unionOutline,
    )
}
val unionRebuilt2 = sizes2.map { n ->
    val field = rbfSdfReconstruction2D(::twoSquares, extent = 1.0, n = n)
    SdfReconstructionError.hausdorff2D(
        generateIsoContours({ x, y -> field(x, y) }, -1.0, 1.0, -1.0, 1.0, 8 * n, 8 * n, 0.0),
        ::twoSquares,
        unionOutline,
    )
}

val cubeA = doubleArrayOf(-0.2, -0.16, -0.08)
val cubeB = doubleArrayOf(0.24, 0.2, 0.12)
fun twoCubes(x: Double, y: Double, z: Double) =
    min(turned(doubleArrayOf(x, y, z), cubeA, 0.4, 0.0), turned(doubleArrayOf(x, y, z), cubeB, 0.36, PI / 7))
val unionSurface =
    listOf(cubeA to 0.4 to 0.0, cubeB to 0.36 to PI / 7)
        .flatMap { (ch, angle) ->
            val (c, half) = ch
            (0..2).flatMap { axis ->
                listOf(-1.0, 1.0).flatMap { side ->
                    (0..30).flatMap { a ->
                        (0..30).map { b ->
                            val l = DoubleArray(3)
                            l[axis] = side * half
                            l[(axis + 1) % 3] = -half + 2 * half * a / 30
                            l[(axis + 2) % 3] = -half + 2 * half * b / 30
                            toWorld(l, c, angle)
                        }
                    }
                }
            }
        }
        .filter { abs(twoCubes(it[0], it[1], it[2])) < 1e-7 }
val unionCubes = sizes3.map { n ->
    val mesh =
        marchingCubes({ p -> twoCubes(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }, bounds, n, n, n)
    SdfReconstructionError.mesh(mesh, ::twoCubes, unionSurface).first
}
val unionRebuilt3 = sizes3.map { n ->
    val field = rbfSdfReconstruction3D(::twoCubes, extent = 1.0, n = n)
    val mesh = marchingCubes(
        { p -> field(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() },
        bounds,
        4 * n,
        4 * n,
        4 * n,
    )
    SdfReconstructionError.mesh(mesh, ::twoCubes, unionSurface).first
}

val single = Chart("one rectangle, one cube: Hausdorff distance", "grid cells per side", "error (log)", null)
single.yKind = ScaleKind.LOG
single.line("marching squares, rectangle", sizes2, squares)
single.line("RBF, rectangle", sizes2, rebuilt2)
single.line("marching cubes, cube", sizes3, cubes)
single.line("RBF, cube", sizes3, rebuilt3)
showChart(single, channel = "single")

val unions = Chart("two squares, two cubes: Hausdorff distance", "grid cells per side", "error (log)", null)
unions.yKind = ScaleKind.LOG
unions.line("marching squares, two squares", sizes2, unionSquares)
unions.line("RBF, two squares", sizes2, unionRebuilt2)
unions.line("marching cubes, two cubes", sizes3, unionCubes)
unions.line("RBF, two cubes", sizes3, unionRebuilt3)
showChart(unions, channel = "unions")
