from std.math import log2

# Halve an even number, triple an odd one and add one. How many steps until it reaches 1?
def collatz(start: Int) -> Int:
    var n = start
    var steps = 0
    while n != 1:
        n = n // 2 if n % 2 == 0 else 3 * n + 1
        steps += 1
    return steps

# Try every start up to the limit, and keep the one that takes longest.
var limit = Int(slider("starts to try", 10, 100_000, 100_000))
var best = 1
var longest = 0
for i in range(1, limit + 1):
    var steps = collatz(i)
    if steps > longest:
        best = i
        longest = steps

# Draw its journey: steps across, height on a log scale.
var path = Lines()
path.color(0.4, 0.9, 1.0)
path.thickness(2)
var n = best
path.move_to(0, 300 - 9 * log2(Float64(n)))
for step in range(1, longest + 1):
    n = n // 2 if n % 2 == 0 else 3 * n + 1
    path.line_to(640 * Float64(step) / Float64(longest), 300 - 9 * log2(Float64(n)))
show(path)

display("readout", String("Up to ", limit, ", <b>", best, "</b> takes the longest: <b>", longest, "</b> steps to reach 1"))
