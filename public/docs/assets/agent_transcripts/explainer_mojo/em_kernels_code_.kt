from std.algorithm import vectorize

comptime Floats = Pointer[Float32, MutUntrackedOrigin]

def react(u: Floats, v: Floats, u2: Floats, v2: Floats, w: Int, h: Int, feed: Float32, kill: Float32):
    for y in range(1, h - 1):
        var row = y * w + 1

        def cells[width: Int](x: Int) {var u, var v, var u2, var v2, var row, var w, var feed, var kill}:
            var i = row + x
            var a = u.unsafe_load[width=width](i)
            var b = v.unsafe_load[width=width](i)
            var spread_a = u.unsafe_load[width=width](i - 1) + u.unsafe_load[width=width](i + 1)
                + u.unsafe_load[width=width](i - w) + u.unsafe_load[width=width](i + w) - 4 * a
            var spread_b = v.unsafe_load[width=width](i - 1) + v.unsafe_load[width=width](i + 1)
                + v.unsafe_load[width=width](i - w) + v.unsafe_load[width=width](i + w) - 4 * b
            var reaction = a * b * b
            u2.unsafe_store(i, a + 0.2 * spread_a - reaction + feed * (1 - a))
            v2.unsafe_store(i, b + 0.1 * spread_b + reaction - (feed + kill) * b)

        vectorize[8](w - 2, cells)

@export("gray_scott")
def gray_scott(
    u: Pointer[Float32, MutUntrackedOrigin], v: Pointer[Float32, MutUntrackedOrigin],
    u2: Pointer[Float32, MutUntrackedOrigin], v2: Pointer[Float32, MutUntrackedOrigin],
    w: Int, h: Int, steps: Int, feed: Float32, kill: Float32,
) abi(.c):
    for _ in range(steps // 2):
        react(u, v, u2, v2, w, h, feed, kill)
        react(u2, v2, u, v, w, h, feed, kill)
