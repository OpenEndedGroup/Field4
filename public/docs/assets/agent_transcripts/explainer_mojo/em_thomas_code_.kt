from std.math import sin, cos, log
from std.random import random_float64

comptime N = 500_000

# Thomas' attractor: each axis is pushed by the sine of the next one round.
def update(dt: Float64):
    var points = buffer("thomas", N * 4)
    var drag = Float32(number("drag", 0.19))
    for i in range(N):
        var p = points.load[4](i * 4)
        var next = p.shuffle[1, 2, 0, 3]()
        points.store[4](i * 4, p + (sin(next) - drag * p) * 0.03)

# Count the points that land on each pixel, seen from an angle.
@export("splat")
def splat(
    points: Pointer[Float32, MutUntrackedOrigin], count: Int,
    picture: Pointer[Float32, MutUntrackedOrigin], w: Int, h: Int, angle: Float32,
) abi(.c):
    for i in range(w * h):
        picture[unsafe_offset=i] = 0
    var c = cos(angle)
    var s = sin(angle)
    for i in range(count):
        var p = points.unsafe_load[width=4](i * 4)
        var scale = Float32(h) * 1.1 / (c * p[2] - s * p[0] + 14)
        var x = Int(Float32(w) / 2 + (c * p[0] + s * p[2]) * scale)
        var y = Int(Float32(h) / 2 + p[1] * scale)
        if x >= 0 and x < w and y >= 0 and y < h:
            picture[unsafe_offset=y * w + x] += 1
    for i in range(w * h):
        picture[unsafe_offset=i] = log(1 + picture[unsafe_offset=i])

_ = slider("drag", 0.05, 0.33, 0.19)

var points = buffer("thomas", N * 4)
for i in range(N * 4):
    points[i] = Float32(random_float64(-3, 3))
