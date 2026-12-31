"""The explorer's expression language, in Python.

The same grammar, functions and NaN rules as `parseExpr`/`evalAst` in static/app.js (tests/test_expr.py runs
both on the same expressions). Expressions are computed over whole columns, one value per image:

    boring < 0.3 && norm.edge > 0.04
    rank(norm.edge) - z(raw.sat)

Three things differ from the browser, where a command line needs them to:
  - `0.1 < boring < 0.3` is a range. (The browser reads it as `(0.1 < boring) < 0.3`, which is never useful.)
  - images are named by path, `d(clip, "ref.jpg")`, since `#id`, `sel` and `lm` belong to an open explorer.
  - a value may be *unknown*: not measured yet. `false && unknown` is false, so an image that fails a cheap
    test is settled before anything expensive is computed for it. `demand` says what is still worth measuring.
"""

import difflib
import math
import re
from dataclasses import dataclass, field

import numpy as np

from .axes import SPACES

CONSTS = {"pi": math.pi, "e": math.e, "nan": math.nan, "inf": math.inf}
DIST_FNS = {"d": "mean", "dmin": "min", "sim": "mean"}
BINARY = {"||": 1, "&&": 2, "==": 3, "!=": 3, "<": 4, ">": 4, "<=": 4, ">=": 4, "+": 5, "-": 5, "*": 6, "/": 6, "%": 6, "^": 7}
ORDER = ("<", ">", "<=", ">=")
_TOKEN = re.compile(r"""\s*(?:(\d+\.?\d*(?:[eE][-+]?\d+)?|\.\d+)|\#(\d+)|`([^`]+)`|"([^"]*)"|'([^']*)'"""
                    r"""|([A-Za-z_≈▢σ][A-Za-z0-9_.\-*≈▢σ]*)|(<=|>=|==|!=|&&|\|\||[-+*/^%<>!(),]))""")


class ExprError(ValueError):
    def __init__(self, message, src="", pos=None):
        super().__init__(message if pos is None else f"{message}\n  {src}\n  {' ' * pos}^")


@dataclass
class Node:
    t: str                      # num str ref name un bin call
    v: object = None            # value, name, operator or function
    kids: list = field(default_factory=list)
    start: int = 0
    end: int = 0
    src: str = ""
    parens: bool = False

    @property
    def text(self):
        return self.src[self.start:self.end].strip()

    def walk(self):
        yield self
        for k in self.kids:
            yield from k.walk()


# ---------------------------------------------------------------- parsing

def _tokens(src, known):
    out, i = [], 0
    while src[i:].strip():
        m = _TOKEN.match(src, i)
        start = i + len(src[i:]) - len(src[i:].lstrip())
        if not m:
            raise ExprError(f"can't read “{src[start:start + 8]}”", src, start)
        num, ref, tick, dq, sq, name, op = m.groups()
        end = m.end()
        if num:
            out.append(("num", float(num), start, end))
        elif ref:
            out.append(("ref", int(ref), start, end))
        elif tick:
            out.append(("name", tick, start, end))
        elif dq is not None or sq is not None:
            out.append(("str", dq if dq is not None else sq, start, end))
        elif name:
            # names may contain - and * (parent.storm-warm): take the longest known prefix
            full = name
            while not known(name) and re.search(r"[-*]", name):
                name = name[:max(name.rfind("-"), name.rfind("*"))]
            end -= len(full) - len(name)
            out.append(("name", name, start, end))
        else:
            out.append(("op", op, start, end))
        i = end
    out.append(("end", None, len(src), len(src)))
    return out


def parse(src: str, names, more_spaces=()) -> Node:
    """names: every axis there is. They tell a name from a subtraction: `parent.storm-warm`, `boring-norm.edge`.
    more_spaces: embedding spaces besides the built-in ones, for d()."""
    spaces = {"stats", *SPACES, *more_spaces}
    tk = _tokens(src, lambda n: n in names or n in FUNCTIONS or n in DIST_FNS or n in CONSTS or n in spaces)
    p = 0

    def take():
        nonlocal p
        p += 1
        return tk[p - 1]

    def expect(op):
        t = take()
        if t[1] != op or t[0] != "op":
            raise ExprError(f"expected {op}", src, t[2])
        return t

    def node(t, v, kids, start, end):
        return Node(t, v, kids, start, end, src)

    def expr(rbp):
        left = prefix(take())
        while tk[p][0] == "op" and BINARY.get(tk[p][1], 0) > rbp:
            op = take()[1]
            right = expr(BINARY[op] - 1 if op == "^" else BINARY[op])
            # lo < x < hi: the comparison just before this one, if they are chained without parentheses
            last = left.kids[1] if left.t == "bin" and left.v == "&&" else left
            if op in ORDER and last.t == "bin" and last.v in ORDER and not left.parens and not last.parens:
                left = node("bin", "&&", [left, node("bin", op, [last.kids[1], right], last.kids[1].start, right.end)], left.start, right.end)
            else:
                left = node("bin", op, [left, right], left.start, right.end)
        return left

    def prefix(t):
        kind, v, start, end = t
        if kind == "end":
            raise ExprError("the expression is incomplete", src, start)
        if kind in ("num", "ref", "str"):
            return node(kind, v, [], start, end)
        if kind == "op" and v in "-!":
            x = expr(6.5)
            return node("un", v, [x], start, x.end)
        if kind == "op" and v == "(":
            x = expr(0)
            end = expect(")")[3]
            return Node(x.t, x.v, x.kids, start, end, src, True)
        if kind == "name":
            if tk[p][1] == "(" and tk[p][0] == "op":
                take()
                args = []
                if tk[p][1] != ")":
                    args.append(expr(0))
                    while tk[p][1] == ",":
                        take()
                        args.append(expr(0))
                end = expect(")")[3]
                return node("call", v, args, start, end)
            return node("name", v, [], start, end)
        raise ExprError(f"unexpected {v}", src, start)

    ast = expr(0)
    if tk[p][0] != "end":
        raise ExprError(f"unexpected {tk[p][1]}", src, tk[p][2])
    _check(ast, names, {*SPACES, *more_spaces})
    return ast


def _check(ast, names, spaces):
    """Name, function and argument mistakes, reported before anything is measured."""
    if ast.t == "ref":
        raise ExprError(f"#{ast.v} is an image in an open explorer; here, name an image by its path: d(clip, \"ref.jpg\")", ast.src, ast.start)
    if ast.t == "str":
        raise ExprError("a quoted path belongs inside d(), dmin() or sim()", ast.src, ast.start)
    if ast.t == "name" and ast.v not in CONSTS and ast.v not in names:
        raise ExprError(f"unknown axis {ast.v}{_closest(ast.v, names)}", ast.src, ast.start)
    if ast.t == "call":
        if ast.v in DIST_FNS:
            if any(a.t == "name" and a.v not in spaces for a in ast.kids) or not any(a.t == "str" for a in ast.kids) or any(a.t not in ("str", "name") for a in ast.kids):
                raise ExprError(f"{ast.v}() takes a space and image paths: {ast.v}(clip, \"ref.jpg\")", ast.src, ast.start)
            return
        if ast.v not in FUNCTIONS:
            raise ExprError(f"unknown function {ast.v}()", ast.src, ast.start)
        lo, hi = FUNCTIONS[ast.v][0]
        if not lo <= len(ast.kids) <= hi:
            raise ExprError(f"{ast.v}() takes {lo if lo == hi else f'at least {lo}'} argument{'s' if lo != 1 else ''}, not {len(ast.kids)}", ast.src, ast.start)
    for k in ast.kids:
        _check(k, names, spaces)


def _closest(name, names):
    hit = difflib.get_close_matches(name, list(names), 3, 0.6)
    return f"; did you mean {' or '.join(hit)}?" if hit else ""


def columns(ast) -> dict:
    """Every measured input: name (or the text of a d() call) -> its node."""
    out = {}
    skip = set()
    for n in ast.walk():
        if n.t == "call" and n.v in DIST_FNS:
            out[n.text] = n
            skip |= {id(k) for k in n.kids}
        elif n.t == "name" and n.v not in CONSTS and id(n) not in skip:
            out[n.v] = n
    return out


# ---------------------------------------------------------------- functions over columns

def _finite(c):
    return c[np.isfinite(c)]


def _quant(c, q):
    v = np.sort(_finite(c))
    return v[min(len(v) - 1, max(0, math.floor(q * (len(v) - 1) + 0.5)))] if len(v) else math.nan


def _rank(c):
    ix = np.flatnonzero(np.isfinite(c))
    ix = ix[np.argsort(c[ix], kind="stable")]
    r = np.full(len(c), np.nan)
    r[ix] = np.arange(len(ix)) / (len(ix) - 1) if len(ix) > 1 else 0.5
    return r


def _z(c):
    v = _finite(c)
    if not len(v):
        return np.full(len(c), np.nan)
    m = v.mean()
    return (c - m) / math.sqrt(max(1e-18, (v * v).mean() - m * m))


def _norm(c):
    lo, hi = _quant(c, 0), _quant(c, 1)
    return (c - lo) / ((hi - lo) or 1)


def _fold(f):
    def g(*a):
        out = a[0]
        for b in a[1:]:
            out = f(out, b)
        return out
    return g


_ANY = 99
# name -> ((fewest, most arguments), function, needs the whole column)
FUNCTIONS = {
    "rank": ((1, 1), _rank, True), "z": ((1, 1), _z, True), "norm": ((1, 1), _norm, True),
    "mean": ((1, 1), lambda c: _finite(c).mean() if len(_finite(c)) else math.nan, True),
    "std": ((1, 1), lambda c: _finite(c).std() if len(_finite(c)) else math.nan, True),
    "pct": ((2, 2), lambda c, q: _quant(c, float(q[0]) / 100), True),
    "abs": ((1, 1), np.abs, False), "log": ((1, 1), np.log, False), "log1p": ((1, 1), np.log1p, False),
    "exp": ((1, 1), np.exp, False), "sqrt": ((1, 1), np.sqrt, False), "sign": ((1, 1), np.sign, False),
    "floor": ((1, 1), np.floor, False), "pow": ((2, 2), np.power, False),
    "min": ((1, _ANY), _fold(np.minimum), False), "max": ((1, _ANY), _fold(np.maximum), False),
    "clip": ((3, 3), lambda x, lo, hi: np.minimum(np.maximum(x, lo), hi), False),
    "if": ((3, 3), None, False),  # evaluated below: only the branch taken has to be known
    "isnan": ((1, 1), lambda x: np.isnan(x).astype(float), False),
    "fill": ((2, 2), lambda x, v: np.where(np.isnan(x), v, x), False),
}
_ARITH = {
    "+": np.add, "-": np.subtract, "*": np.multiply, "/": np.divide, "%": np.fmod, "^": np.power,
    "<": np.less, ">": np.greater, "<=": np.less_equal, ">=": np.greater_equal, "==": np.equal, "!=": np.not_equal,
}


# ---------------------------------------------------------------- evaluation

@dataclass
class Val:
    v: np.ndarray       # values; meaningless where not known
    known: np.ndarray   # bool
    truth: np.ndarray   # 1 true, 0 false, -1 can't tell yet. May be settled where the value is not.


def _val(v, known):
    return Val(v, known, np.where(known, (v != 0) & ~np.isnan(v), -1).astype(np.int8))


def evaluate(ast: Node, cols: dict, n: int) -> dict:
    """Every node's Val, by id(node). cols: column name -> (values, known)."""
    out = {}

    def ev(a):
        r = out[id(a)] = _ev(a)
        return r

    def _ev(a):
        if a.t == "num" or a.t == "name" and a.v in CONSTS:
            return _val(np.full(n, a.v if a.t == "num" else CONSTS[a.v], float), np.ones(n, bool))
        if a.t == "name" or a.t == "call" and a.v in DIST_FNS:
            return _val(*cols[a.v if a.t == "name" else a.text])
        k = [ev(x) for x in a.kids]
        if a.t == "un":
            if a.v == "-":
                return _val(-k[0].v, k[0].known)
            return _val((k[0].truth == 0).astype(float), k[0].truth >= 0)
        if a.t == "bin" and a.v in ("&&", "||"):
            x, y = k
            stop = 0 if a.v == "&&" else 1  # the left truth value that settles it
            left = x.known & (x.truth == stop)
            r = _val(np.where(left, x.v, y.v), left | x.known & y.known)
            either, both = (x.truth == stop) | (y.truth == stop), (x.truth == 1 - stop) & (y.truth == 1 - stop)
            r.truth = np.where(either, stop, np.where(both, 1 - stop, -1)).astype(np.int8)
            return r
        if a.t == "bin":
            return _val(_ARITH[a.v](k[0].v, k[1].v).astype(float), k[0].known & k[1].known)
        if a.v == "if":
            c, x, y = k
            return _val(np.where(c.truth == 1, x.v, y.v), (c.truth == 1) & x.known | (c.truth == 0) & y.known)
        known = np.logical_and.reduce([x.known for x in k])
        _, fn, whole = FUNCTIONS[a.v]
        if whole:
            if not known.all() or not n:
                return _val(np.full(n, np.nan), np.zeros(n, bool))
            return _val(np.broadcast_to(np.asarray(fn(*[x.v for x in k]), float), (n,)).copy(), known)
        return _val(np.asarray(fn(*[x.v for x in k]), float), known)

    with np.errstate(all="ignore"):
        ev(ast)
    return out


def demand(ast: Node, vals: dict, rows: np.ndarray, truth=True) -> dict:
    """Which rows of which columns could still change the answer: column -> bool mask. Empty when all of `rows`
    are settled. truth: only whether the expression holds matters, not its value."""
    out = {}

    def need(a, rows, truth):
        r = vals[id(a)]
        rows = rows & (r.truth < 0 if truth else ~r.known)
        if not rows.any():
            return
        if a.t == "name" or a.t == "call" and a.v in DIST_FNS:
            key = a.v if a.t == "name" else a.text
            out[key] = out.get(key, False) | rows
        elif a.t == "bin" and a.v in ("&&", "||"):
            stop = 0 if a.v == "&&" else 1
            need(a.kids[0], rows, truth)
            need(a.kids[1], rows & (vals[id(a.kids[0])].truth != stop), truth)
        elif a.t == "un" and a.v == "!":
            need(a.kids[0], rows, True)
        elif a.t == "call" and a.v == "if":
            c = vals[id(a.kids[0])].truth
            need(a.kids[0], rows, True)
            need(a.kids[1], rows & (c != 0), truth)
            need(a.kids[2], rows & (c != 1), truth)
        else:
            whole = a.t == "call" and FUNCTIONS[a.v][2]
            for k in a.kids:
                need(k, np.ones(len(rows), bool) if whole else rows, False)

    need(ast, rows, truth)
    return out
