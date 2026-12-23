"""Field's prelude for Mojo boxes: what a box's Mojo can reach in Field.

Every Mojo box is compiled as a module that starts `from field import *`, so these names are in
scope without an import. They call back into the JVM through a table of function pointers that
Field hands to every entry point (`MojoHost.kt` builds it): nothing here runs without Field.

- `print(...)` writes to the box's output, as Kotlin's `println` does, rather than to stdout.
- `display(html)` and `display(channel, html)` set one panel of the box's output.
- `buffer(name, count)` is a Float32 array Field owns, shared by name across the document:
  a Kotlin box reads and writes the same memory through `mojoBuffer(name)`, and it outlives the
  run, so a launched box keeps its state when you change the code and run it again.
- `number(name)`, `set_number(name, v)` and `slider(name, lo, hi, initial)` read and write the
  box's (inherited) numeric properties; a slider is a control in the output that writes one.
- `Lines` builds drawings (`move_to`, `line_to`, `circle`, `color`, ...) and `show(lines)`
  displays them as Field FLines.
- `frame()` is Field's frame counter, `now()` seconds since Field started.

This file is written against Mojo 1.3. `_Global` (the one process-wide slot holding the host
table's address) is a private stdlib API and the first thing to check on a Mojo upgrade.
"""

from std.ffi import _Global
from std.runtime import initialize_runtime

# ── the host table ────────────────────────────────────────────────────────────────────────────
# Slot indices must match MojoHost.SLOTS on the Kotlin side.

comptime _PRINT = 0
comptime _DISPLAY = 1
comptime _BUFFER = 2
comptime _FRAME = 3
comptime _GET_NUMBER = 4
comptime _SET_NUMBER = 5
comptime _SLIDER = 6
comptime _LINES = 7
comptime _NOW = 8
comptime _ERROR = 9
comptime _BUFFER_COUNT = 10

comptime _TextFn = def(Int, Int) thin abi(.c) -> Int
comptime _Text2Fn = def(Int, Int, Int, Int) thin abi(.c) -> Int
comptime _LinesFn = def(Int, Int, Int, Int, Float64, Float64) thin abi(.c) -> Int
comptime _BufferFn = def(Int, Int, Int) thin abi(.c) -> Int
comptime _IntFn = def() thin abi(.c) -> Int
comptime _FloatFn = def() thin abi(.c) -> Float64
comptime _GetNumberFn = def(Int, Int, Float64) thin abi(.c) -> Float64
comptime _SetNumberFn = def(Int, Int, Float64) thin abi(.c) -> Int
comptime _SliderFn = def(Int, Int, Float64, Float64, Float64) thin abi(.c) -> Float64


def _zero() -> Int:
    return 0


comptime _HOST = _Global["_FIELD_MOJO_HOST_TABLE", _zero]


def _field_attach(table: Int):
    """Called by every generated entry point before it runs box code."""
    initialize_runtime()
    try:
        _HOST.get_or_create_ptr()[] = table
    except:
        pass


@always_inline
def _table() -> Int:
    try:
        return _HOST.get_or_create_ptr()[]
    except:
        return 0


@always_inline
def _slot[T: TrivialRegisterPassable](index: Int) -> T:
    var address = Pointer[Int, MutUntrackedOrigin](unsafe_from_address=_table() + 8 * index)[]
    return Pointer(to=address).unsafe_bitcast[T]()[]


@always_inline
def _addr(s: String) -> Int:
    return Int(s.unsafe_ptr())


# ── text out ──────────────────────────────────────────────────────────────────────────────────


def print[
    *Ts: Writable
](*values: *Ts, sep: StringSpan = " ", end: StringSpan = "\n", flush: Bool = False):
    """Print to the box's output (the editor's inline output), as Kotlin's `println` does."""
    comptime assert Ts.all_conforms_to[Writable]()
    var s = String()
    values._write_to(s, sep=sep, end=end)
    if _table() == 0:
        return
    _ = _slot[_TextFn](_PRINT)(_addr(s), s.byte_length())


def display(html: String):
    """Set the box's `output` panel to `html`."""
    display("output", html)


def display(channel: String, html: String):
    """Set the box's output panel `channel` to `html`."""
    _ = _slot[_Text2Fn](_DISPLAY)(_addr(channel), channel.byte_length(), _addr(html), html.byte_length())


def _report_error(message: String):
    _ = _slot[_TextFn](_ERROR)(_addr(message), message.byte_length())


# ── shared memory ─────────────────────────────────────────────────────────────────────────────


@fieldwise_init
struct Buffer(ImplicitlyCopyable, Sized, Writable):
    """A Float32 array owned by Field and shared by name: `buffer("name", count)` makes or finds one.

    Index it like a list (`b[i] = 1.0`), or load and store SIMD vectors with `b.load[8](i)` and
    `b.store(i, v)`. Indexing is not bounds-checked: it is raw memory.
    """

    var address: Int
    var count: Int

    def __len__(self) -> Int:
        return self.count

    @always_inline
    def ptr(self) -> Pointer[Float32, MutUntrackedOrigin]:
        return Pointer[Float32, MutUntrackedOrigin](unsafe_from_address=self.address)

    @always_inline
    def __getitem__(self, i: Int) -> Float32:
        return self.ptr()[unsafe_offset=i]

    @always_inline
    def __setitem__(self, i: Int, value: Float32):
        self.ptr()[unsafe_offset=i] = value

    @always_inline
    def load[width: Int](self, i: Int) -> SIMD[DType.float32, width]:
        return self.ptr().unsafe_load[width=width](i)

    @always_inline
    def store[width: Int](self, i: Int, value: SIMD[DType.float32, width]):
        self.ptr().unsafe_store(i, value)

    def fill(self, value: Float32):
        for i in range(self.count):
            self[i] = value

    def write_to(self, mut writer: Some[Writer]):
        writer.write("Buffer(", self.count, " floats)")


def buffer(name: String, count: Int) -> Buffer:
    """The shared Float32 buffer `name`, made (zeroed) with `count` elements if it is new.

    Asking for a different `count` than the buffer has resizes it, keeping what fits; a `Buffer`
    taken before the resize keeps its old memory, which stays valid but is no longer shared.
    """
    var address = _slot[_BufferFn](_BUFFER)(_addr(name), name.byte_length(), count)
    return Buffer(address, count)


def buffer(name: String) raises -> Buffer:
    """The shared Float32 buffer `name` as something else (a Kotlin box, another Mojo box) made it."""
    var count = _slot[_BufferFn](_BUFFER_COUNT)(_addr(name), name.byte_length(), 0)
    if count < 0:
        raise Error(t"there is no buffer called '{name}' yet")
    return buffer(name, count)


# ── numbers and controls ──────────────────────────────────────────────────────────────────────


def number(name: String, default: Float64 = 0.0) -> Float64:
    """The box's numeric property `name` (looked up through its parents), or `default`."""
    return _slot[_GetNumberFn](_GET_NUMBER)(_addr(name), name.byte_length(), default)


def set_number(name: String, value: Float64):
    """Set the box's numeric property `name`."""
    _ = _slot[_SetNumberFn](_SET_NUMBER)(_addr(name), name.byte_length(), value)


def slider(name: String, lo: Float64 = 0.0, hi: Float64 = 1.0, initial: Float64 = 0.5) -> Float64:
    """A slider in the box's output that writes the property `name`; returns its value now.

    Moving it re-runs the box, unless the box is launched, when `update` reads `number(name)`.
    """
    return _slot[_SliderFn](_SLIDER)(_addr(name), name.byte_length(), lo, hi, initial)


def frame() -> Int:
    """Field's frame counter."""
    return _slot[_IntFn](_FRAME)()


def now() -> Float64:
    """Seconds since Field started."""
    return _slot[_FloatFn](_NOW)()


# ── drawing ───────────────────────────────────────────────────────────────────────────────────

comptime _OP_MOVE = 0
comptime _OP_LINE = 1
comptime _OP_CLOSE = 2
comptime _OP_COLOR = 3
comptime _OP_THICKNESS = 4
comptime _OP_NEW = 5
comptime _OP_FILLED = 6
comptime _OP_CIRCLE = 7
comptime _OP_CUBIC = 8


struct Lines(Movable, Sized):
    """A drawing, shown with `show(lines)`: one or more Field FLines in box coordinates (+y down).

    `move_to` starts a new path inside the current line; `new_line()` starts a separate line,
    which can have its own `color`, `thickness` and `filled`.
    """

    var ops: List[Float32]
    var _n: Int

    def __init__(out self):
        self.ops = List[Float32]()
        self._n = 0

    def __len__(self) -> Int:
        return self._n

    def _op(mut self, op: Int, a: Float64 = 0, b: Float64 = 0, c: Float64 = 0, d: Float64 = 0, e: Float64 = 0, f: Float64 = 0):
        self.ops.append(Float32(op))
        self.ops.append(Float32(a))
        self.ops.append(Float32(b))
        self.ops.append(Float32(c))
        self.ops.append(Float32(d))
        self.ops.append(Float32(e))
        self.ops.append(Float32(f))
        self._n += 1

    def move_to(mut self, x: Float64, y: Float64):
        self._op(_OP_MOVE, x, y)

    def line_to(mut self, x: Float64, y: Float64):
        self._op(_OP_LINE, x, y)

    def cubic_to(mut self, c1x: Float64, c1y: Float64, c2x: Float64, c2y: Float64, x: Float64, y: Float64):
        self._op(_OP_CUBIC, c1x, c1y, c2x, c2y, x, y)

    def close(mut self):
        self._op(_OP_CLOSE)

    def circle(mut self, x: Float64, y: Float64, r: Float64):
        self._op(_OP_CIRCLE, x, y, r)

    def new_line(mut self):
        self._op(_OP_NEW)

    def color(mut self, r: Float64, g: Float64, b: Float64, a: Float64 = 1.0):
        self._op(_OP_COLOR, r, g, b, a)

    def thickness(mut self, t: Float64):
        self._op(_OP_THICKNESS, t)

    def filled(mut self, on: Bool = True):
        self._op(_OP_FILLED, 1.0 if on else 0.0)


def show(lines: Lines, channel: String = "lines", w: Float64 = 0, h: Float64 = 0):
    """Display `lines` in the box's output panel `channel`.

    With `w` and `h` the picture is the rectangle from 0, 0 to w, h, at that size in pixels, wherever
    the lines are in it. Without them the drawing is fitted to the panel.
    """
    _ = _slot[_LinesFn](_LINES)(Int(lines.ops.unsafe_ptr()), len(lines), _addr(channel), channel.byte_length(), w, h)
