"""The expression language: the same answers as the explorer's own evaluator, and lazy evaluation."""

import json
import math
import shutil
import subprocess
import sys
import unittest
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from novelty import expr  # noqa: E402

NAN, INF = math.nan, math.inf
COLS = {
    "a": [0.1, 0.5, NAN, -2.0, 3.0, 0.5, 0.0, INF],
    "b.c": [1.0, 0.0, 2.0, NAN, -1.5, 0.25, 0.0, 4.0],
    "parent.storm-warm": [0.0, 1.0, 1.0, 0.5, NAN, 2.0, -3.0, 7.0],
}
SAME = """a < 0.3 && b.c > 0.04
a || b.c
a && b.c
!a
!a + 1
!(a > 0.2 || b.c < 1)
-a ^ 2
2 ^ 3 ^ 2
2 ^ -1
a - b.c * 2 + 1 / b.c
(a - b.c) * 2 % 3
-7 % 3
a == 0.5
a != a
a<=0.5==1
parent.storm-warm - a
parent.storm-warm-a
b.c-parent.storm-warm
`parent.storm-warm` * 2
rank(a)
rank(b.c) * (1 - a)
z(a)
z(b.c)
norm(b.c)
norm(a)
mean(b.c) + std(b.c)
pct(b.c, 50)
pct(b.c, 90) > b.c
abs(a)
log(a)
log1p(b.c)
exp(b.c)
sqrt(b.c)
sign(b.c)
floor(b.c)
pow(b.c, 3)
pow(b.c, 0.5)
min(a, b.c)
max(a, b.c, 0.3)
clip(b.c, -1, 1)
if(a > 0.3 && b.c < 0.5, rank(b.c), nan)
if(a, 1, 2)
isnan(a) + isnan(b.c)
fill(a, 9)
fill(a, b.c)
a > 0.3 == b.c > 0.3
1e-1 + .5 + 2.
pi * e
inf - a""".splitlines()


def evaluate(src, cols=COLS, known=None):
    n = len(next(iter(cols.values())))
    ast = expr.parse(src, set(cols))
    c = {k: (np.array(v, float), np.array((known or {}).get(k, [True] * n), bool)) for k, v in cols.items()}
    return ast, expr.evaluate(ast, c, n)


def value(src):
    ast, vals = evaluate(src)
    assert vals[id(ast)].known.all()
    return vals[id(ast)].v


class SameAsTheBrowser(unittest.TestCase):
    @unittest.skipUnless(shutil.which("node"), "needs node to run static/app.js")
    def test_every_expression_agrees(self):
        js = (ROOT / "novelty/static/app.js").read_text()
        lang = js[js.index("function rankCol("):js.index("function splitName(")]
        enc = lambda v: "NaN" if v != v else "Infinity" if v == INF else repr(v)
        cols = ",".join(f"{json.dumps(k)}:Float64Array.from([{','.join(map(enc, v))}])" for k, v in COLS.items())
        prog = f"""const S={{n:8,num:{{{cols}}},spaces:['clip','dino_norm']}};const col=k=>S.num[k];
{lang}
const out={json.dumps(SAME)}.map(s=>{{try{{return [...asCol(evalAst(parseExpr(s)))].map(String)}}catch(e){{return 'error: '+e.message}}}});
console.log(JSON.stringify(out));"""
        r = subprocess.run(["node", "-e", prog], capture_output=True, text=True, timeout=60)
        self.assertEqual(r.returncode, 0, r.stderr)
        for src, want in zip(SAME, json.loads(r.stdout), strict=True):
            with self.subTest(src):
                self.assertIsInstance(want, list, want)
                np.testing.assert_allclose(value(src), [float(x.replace("Infinity", "inf")) for x in want], rtol=1e-12, atol=1e-12)


class CommandLineOnly(unittest.TestCase):
    def test_a_chain_is_a_range(self):
        np.testing.assert_array_equal(value("0 < b.c <= 1"), value("0 < b.c && b.c <= 1"))
        np.testing.assert_array_equal(value("(0 < b.c) < 1"), np.less((np.array(COLS["b.c"]) > 0).astype(float), 1))
        np.testing.assert_array_equal(value("0 < b.c < 2 && a > 0"), value("0 < b.c && b.c < 2 && a > 0"))

    def test_mistakes_are_named_before_anything_is_measured(self):
        for src, says in {"a <": "incomplete", "q < 1": "unknown axis q", "foo(a)": "unknown function", "a b": "unexpected b",
                          "#12 > 1": "by its path", "rank()": "takes 1 argument", "d(clip)": "image paths", "(a": r"expected \)",
                          "d(clap, 'x.jpg')": "image paths", "if(a, 1)": "3 arguments", "$": "can't read"}.items():
            with self.subTest(src), self.assertRaisesRegex(expr.ExprError, says):
                expr.parse(src, set(COLS))


class Lazy(unittest.TestCase):
    """What is unknown is only asked for where it could still change the answer."""

    def want(self, src, truth=True, **known):
        known = {k.replace("_", "."): v for k, v in known.items()}
        ast, vals = evaluate(src, {"a": [0, 1, 1, NAN], "b.c": [1, 0, 1, 1]}, known)
        d = expr.demand(ast, vals, np.ones(4, bool), truth)
        return {k: np.flatnonzero(v).tolist() for k, v in d.items()}

    def test_a_known_failure_settles_an_and_from_either_side(self):
        no = [False] * 4
        self.assertEqual(self.want("a > 0 && b.c > 0", b_c=no), {"b.c": [1, 2]})
        self.assertEqual(self.want("b.c > 0 && a > 0", b_c=no), {"b.c": [1, 2]})
        self.assertEqual(self.want("a > 0 || b.c > 0", b_c=no), {"b.c": [0, 3]})
        self.assertEqual(self.want("!(a > 0 && b.c > 0)", b_c=no), {"b.c": [1, 2]})
        self.assertEqual(self.want("if(a > 0, b.c, 0)", b_c=no), {"b.c": [1, 2]})

    def test_whole_column_functions_need_every_image(self):
        self.assertEqual(self.want("a > 0 && rank(b.c) > 0.5", b_c=[True, True, False, False]), {"b.c": [2, 3]})  # 3 fails a > 0
        self.assertEqual(self.want("a > 5 && rank(b.c) > 0.5", b_c=[False] * 4), {})


if __name__ == "__main__":
    unittest.main()
