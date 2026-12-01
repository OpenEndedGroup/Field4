"""Registry of running computations, polled by the client to draw progress bars.
total == 0 means indeterminate."""

import itertools
import threading
import time
from contextlib import contextmanager

_lock = threading.Lock()
_ids = itertools.count(1)
TASKS: dict[int, "Task"] = {}


class Task:
    def __init__(self, label, total=0):
        self.id = next(_ids)
        self.label = label
        self.done = 0
        self.total = total
        self.t0 = time.time()

    def update(self, done, total=None):
        self.done = done
        if total is not None:
            self.total = total

    def step(self, n=1):
        self.done += n


@contextmanager
def task(label, total=0):
    t = Task(label, total)
    with _lock:
        TASKS[t.id] = t
    try:
        yield t
    finally:
        with _lock:
            TASKS.pop(t.id, None)


def snapshot(min_age=0.25):
    now = time.time()
    with _lock:
        return [{"id": t.id, "label": t.label, "done": t.done, "total": t.total, "elapsed": round(now - t.t0, 1)}
                for t in TASKS.values() if now - t.t0 >= min_age]
