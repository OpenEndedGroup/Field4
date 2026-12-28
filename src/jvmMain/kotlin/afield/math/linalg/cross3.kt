package afield.math.linalg

/** The cross product `a × b` of two 3-vectors held in the first three entries of a `DoubleArray`, as a new array. */
internal fun cross3(a: DoubleArray, b: DoubleArray): DoubleArray =
    doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
