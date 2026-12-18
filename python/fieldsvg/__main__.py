"""``python -m fieldsvg IMAGE [MAX_TOKENS]``: stream the SVG as JSON lines ``[seconds, "text"]``.

The last line is ``{"stats": {...}}``. A Field box reads this from a subprocess (the model's
pinned environment conflicts with Field's own Python) and feeds each text into ``SvgStream``.
"""

import json
import sys
import time

from . import load, stream

if __name__ == "__main__":
    t0 = time.time()
    stats = {}
    load()
    stats["load_s"] = time.time() - t0
    limit = int(sys.argv[2]) if len(sys.argv) > 2 else 30000
    for chunk in stream(sys.argv[1], max_new_tokens=limit, stats=stats):
        if chunk:
            print(json.dumps([round(time.time() - t0, 3), chunk]), flush=True)
    print(json.dumps({"stats": stats}), flush=True)
