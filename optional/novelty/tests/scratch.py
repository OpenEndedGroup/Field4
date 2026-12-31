"""A corpus of a test's own: novelty on the CPU, without model weights, in a temporary directory."""
import os
import shutil
import sys
import tempfile
from pathlib import Path

os.environ.setdefault("NOVELTY_DATA", tempfile.gettempdir())  # only until corpus(); test_find.py names one that it keeps
os.environ.update(NOVELTY_DEVICE="cpu", NOVELTY_WORKER="", NOVELTY_SPACES="stats,palette", NOVELTY_PACKS="")
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from novelty import config, db, learned, packs  # noqa: E402
from novelty.store import STORE  # noqa: E402


def corpus(case) -> Path:
    """Point novelty at an empty corpus until the test case class is done."""
    root = Path(tempfile.mkdtemp(prefix="novelty-test-"))
    case.addClassCleanup(shutil.rmtree, root, True)
    old = config.DATA
    for k in ("DATA", "THUMBS", "IMAGES", "EMB", "EXPORTS", "CACHE", "DB_PATH"):
        p = getattr(config, k)
        setattr(config, k, root / p.relative_to(old))
    db._local.c = None
    for name in list(STORE.packs):
        STORE.drop_pack(name)
    STORE.__init__()
    learned._heads.clear()
    packs.FAILED.clear()
    STORE.load()
    return root
