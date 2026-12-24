from std.math import sin, cos, pi

def grow(rules: Dict[String, String], start: String, times: Int) raises -> String:
    var s = start
    for _ in range(times):
        var grown = String()
        for c in s.codepoint_slices():
            var key = String(c)
            grown += rules[key] if key in rules else key
        s = grown
    return s

@fieldwise_init
struct Turtle(ImplicitlyCopyable):
    var x: Float64
    var y: Float64
    var heading: Float64

def draw(program: String, turn: Float64, step: Float64) -> Lines:
    var l = Lines()
    l.color(0.6, 1.0, 0.5)
    l.thickness(1.5)
    var t = Turtle(360, 410, -pi / 2)
    var stack = List[Turtle]()
    l.move_to(t.x, t.y)
    for c in program.codepoint_slices():
        if c == "F":
            t.x += step * cos(t.heading)
            t.y += step * sin(t.heading)
            l.line_to(t.x, t.y)
        elif c == "+":
            t.heading += turn
        elif c == "-":
            t.heading -= turn
        elif c == "[":
            stack.append(t)
        elif c == "]":
            t = stack.pop()
            l.move_to(t.x, t.y)
    return l^

var angle = slider("angle", 5, 60, 25)
var depth = Int(slider("depth", 1, 6, 5))
var rules: Dict[String, String] = {"X": "F+[[X]-X]-F[-FX]+X", "F": "FF"}
var program = grow(rules, "X", depth)
show(draw(program, angle * pi / 180, 140 / Float64(2 ** depth)), w=640, h=420)
display("readout", String("Depth <b>", depth, "</b>: <b>", program.byte_length(), "</b> symbols"))
