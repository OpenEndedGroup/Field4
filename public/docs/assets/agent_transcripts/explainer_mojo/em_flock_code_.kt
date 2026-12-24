from std.math import sqrt
from std.random import random_float64

comptime N = 300
comptime WIDE: Float32 = 640
comptime HIGH: Float32 = 360

# x, y, vx, vy for each bird. Field owns this, so it survives a recompile.
def birds() -> Buffer:
    return buffer("birds", N * 4)

def update(dt: Float64):
    var b = birds()
    var alignment = Float32(number("alignment", 0.5))

    for i in range(N):
        var me = b.load[4](i * 4)
        var sum = SIMD[DType.float32, 4](0)
        var push = SIMD[DType.float32, 4](0)
        var near: Float32 = 0
        for j in range(N):
            var other = b.load[4](j * 4)
            var d = me - other
            var d2 = d[0] * d[0] + d[1] * d[1]
            if j != i and d2 < 1600:
                sum += other
                near += 1
                if d2 < 150:
                    push += d
        var vx = me[2]
        var vy = me[3]
        if near > 0:
            var mean = sum / near
            vx += (mean[0] - me[0]) * 0.005 + (mean[2] - vx) * 0.1 * alignment + push[0] * 0.025
            vy += (mean[1] - me[1]) * 0.005 + (mean[3] - vy) * 0.1 * alignment + push[1] * 0.025
        var speed = sqrt(vx * vx + vy * vy) + 1e-6
        var wanted = min(max(speed, 1), 2.5)
        vx *= wanted / speed
        vy *= wanted / speed
        b[i * 4] = (me[0] + vx + WIDE) % WIDE
        b[i * 4 + 1] = (me[1] + vy + HIGH) % HIGH
        b[i * 4 + 2] = vx
        b[i * 4 + 3] = vy

    var l = Lines()
    l.color(1.0, 0.75, 0.3)
    l.thickness(2)
    for i in range(N):
        var p = b.load[4](i * 4).cast[DType.float64]()
        l.move_to(p[0], p[1])
        l.line_to(p[0] - p[2] * 4, p[1] - p[3] * 4)
    show(l, w=640, h=360)

_ = slider("alignment", 0, 2, 0.5)

var b = birds()
if b[2] == 0 and b[3] == 0:  # a new buffer is all zeros
    for i in range(N):
        b[i * 4] = WIDE * Float32(random_float64())
        b[i * 4 + 1] = HIGH * Float32(random_float64())
        b[i * 4 + 2] = Float32(random_float64(-2, 2))
        b[i * 4 + 3] = Float32(random_float64(-2, 2))
