"""Exercise the editor's StackSL stack analysis through the Monaco context API."""
import subprocess
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from verification_runtime import field_node  # noqa: E402


class StackSLFlowLensTest(unittest.TestCase):
    def test_random_draw_is_one_vector(self):
        node, why = field_node(ROOT)
        if node is None:
            self.skipTest(why)
        result = subprocess.run([node, "-e", r"""
const assert = require('node:assert/strict');
const window = {};
const languages = new Proxy({}, {get: () => () => {}});
const define = (name, deps, init) => init(null, {languages});
eval(require('node:fs').readFileSync(process.argv[1], 'utf8'));
function context(source, word) {
    const model = {getValue: () => source, getLanguageId: () => 'stacksl',
        getOffsetAt: () => source.lastIndexOf(word) + 1, getVersionId: () => 1};
    return window.buildStackSLContextPayload({getModel: () => model, getPosition: () => ({})}).html;
}
const hit = 'input ?sparseTarget disc >point 0 <point x <point y 0.01 vec4 mix';
assert.match(context(hit, 'disc'), /0-&gt;1 random draw.*after depth 4.*unit disc/);
assert.match(context(hit, 'mix'), /after depth 2/); // implicit input and result
for (const word of ['rand', 'Jitter', 'Gauss', 'expo', 'sphere', 'ball', 'Disc@2']) {
    assert.match(context(word, word), /0-&gt;1 random draw.*after depth 2/);
}
assert.match(context('Disc', 'Disc'), /Fixed per invocation/);
assert.doesNotMatch(context(': disc 2 * ; disc', 'disc'), /random draw/);
assert.doesNotMatch(context('1 >disc disc', 'disc'), /random draw/);
""", str(ROOT / "src/commonMain/resources/stacksl.js")], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
