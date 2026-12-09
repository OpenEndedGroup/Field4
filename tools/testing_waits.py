"""Condition waits shared by the tools/test_*.py suites (named outside the test_*.py glob so
run_python_tests.py does not run it as a suite).

A test that sleeps a fixed window, or asserts a wall-clock bound, races process start-up: the
lander and nightly runs share a host at load 25+, where a Python child can take seconds to start.
Poll for the state the test needs instead; an idle run returns as soon as it holds.
"""

from __future__ import annotations

import time
from typing import Callable

__all__ = ["wait_until"]


def wait_until(condition: Callable[[], object], timeout: float = 60.0, interval: float = 0.05) -> bool:
    """Poll *condition* until it is truthy or *timeout* wall-clock seconds pass; return whether it
    held. Always checks once more at the deadline, so a slow host never loses a last good look."""
    deadline = time.monotonic() + timeout
    while True:
        if condition():
            return True
        if time.monotonic() >= deadline:
            return False
        time.sleep(interval)
