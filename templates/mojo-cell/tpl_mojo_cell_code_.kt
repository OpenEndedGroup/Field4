# A Mojo box: run it and Field compiles it, loads it, and calls it.
# Top-level lines run in order; functions and structs can sit anywhere.
from std.math import sin, cos, pi

def petal(k: Float64, n: Int) -> Lines:
    var l = Lines()
    l.color(0.95, 0.55, 0.2)
    for i in range(n + 1):
        var a = 2 * pi * Float64(i) / Float64(n)
        var r = 120 * cos(k * a)
        if i == 0:
            l.move_to(150 + r * cos(a), 150 + r * sin(a))
        else:
            l.line_to(150 + r * cos(a), 150 + r * sin(a))
    return l^

var k = slider("petals", 1, 9, 4)
show(petal(k, 1000))
print("k =", k)
