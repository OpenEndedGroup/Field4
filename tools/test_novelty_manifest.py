"""novelty's pack.toml format (optional/novelty/tests/test_manifest.py), under Field's Python guard.

The rest of optional/novelty/tests needs novelty's own Torch environment; tools/prepare_novelty.py runs it.
"""
import importlib.util
from pathlib import Path

_PATH = Path(__file__).resolve().parents[1] / "optional" / "novelty" / "tests" / "test_manifest.py"
_SPEC = importlib.util.spec_from_file_location("novelty_test_manifest", _PATH)
_MODULE = importlib.util.module_from_spec(_SPEC)
_SPEC.loader.exec_module(_MODULE)

Manifest = _MODULE.Manifest
