@fieldwise_init
struct Complex(ImplicitlyCopyable):
    var re: Float64
    var im: Float64

    def __add__(self, o: Self) -> Self:
        return Self(self.re + o.re, self.im + o.im)

    def __mul__(self, o: Self) -> Self:
        return Self(self.re * o.re - self.im * o.im, self.re * o.im + self.im * o.re)

    def norm2(self) -> Float64:
        return self.re * self.re + self.im * self.im

def escape(c: Complex, limit: Int) -> Int:
    var z = Complex(0, 0)
    for i in range(limit):
        if z.norm2() > 4:
            return i
        z = z * z + c
    return limit

# Zoom 0 shows the whole set. Each step after that doubles the size.
var zoom = slider("zoom", 0, 12, 0)
var limit = Int(slider("most steps", 8, 400, 64))
var scale = 0.04 / 2.0 ** zoom
var close = 1 - scale / 0.04  # 0 when zoomed out, towards 1 as you go in
var middle = Complex(-0.6 - 0.1436 * close, 0.1318 * close)

var shades: List[String] = [".", ",", ":", "-", "=", "+", "*", "%", "@"]
var picture = String()
for row in range(30):
    for column in range(76):
        var offset = Complex(Float64(column - 38) * scale, Float64(2 * row - 30) * scale)
        picture += shades[escape(middle + offset, limit) * (len(shades) - 1) // limit]
    picture += "\n"
display("picture", "<pre style='line-height:1'>" + picture + "</pre>")
