"""Machine-wide load slots (tools/machine_loads.py): weighted jobs share the machine's slots, each with a name."""

import json
import os
import signal
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import machine_loads  # noqa: E402
from testing_waits import wait_until  # noqa: E402

TOOL = Path(__file__).resolve().parent / "machine_loads.py"


class SlotTest(unittest.TestCase):
    def setUp(self):
        self.loads = Path(tempfile.mkdtemp(prefix="loads-test-"))
        self.env = {k: v for k, v in os.environ.items()
                    if k not in ("AFIELD_MACHINE_SLOT_TOKEN", "AFIELD_MACHINE_SLOT", "AFIELD_MACHINE_SLOTS",
                                 "AFIELD_LOAD_PRIORITY", "AFIELD_LOAD_WEIGHT", "FIELD_ROUTINE_NAME")}
        self.env["AFIELD_LOADS_DIR"] = str(self.loads)
        self.saved = dict(os.environ)
        os.environ.clear()
        os.environ.update(self.env)
        self.procs = []

    def tearDown(self):
        for proc in self.procs:
            if proc.poll() is None:
                proc.kill()
            proc.wait()
            for stream in (proc.stdin, proc.stdout):
                if stream and not stream.closed:
                    stream.close()
        os.environ.clear()
        os.environ.update(self.saved)

    def hold(self, label, **env):
        proc = subprocess.Popen([sys.executable, str(TOOL), "hold", "--label", label, "--checkout", str(self.loads)],
                                stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True, env={**self.env, **env})
        self.procs.append(proc)
        return proc

    def acquired(self, proc, timeout=15.0):
        """The token once `proc` holds a slot; lines before it are WAIT reports."""
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            line = proc.stdout.readline()
            if line.startswith("ACQUIRED "):
                return line.split()[1]
            if not line and proc.poll() is not None:
                break
        self.fail(f"{proc.args} never acquired a slot")

    def test_a_second_job_waits_for_the_first_and_says_whose_slot_it_waits_on(self):
        first = self.hold("gradle checkBoxCodeCompiles", FIELD_ROUTINE_NAME="self-improve")
        self.acquired(first)
        second = self.hold("smoke")
        line = second.stdout.readline()
        self.assertTrue(line.startswith("WAIT machine slot"), line)
        self.assertIn("self-improve · gradle checkBoxCodeCompiles", line)
        self.assertEqual([h["label"] for h in machine_loads.holders()], ["gradle checkBoxCodeCompiles"])
        self.assertEqual([w["label"] for w in machine_loads.waiters()], ["smoke"])
        first.stdin.close()
        self.acquired(second)
        self.assertEqual([h["label"] for h in machine_loads.holders()], ["smoke"])

    def test_a_dead_holders_slot_is_free_at_once(self):
        first = self.hold("gradle check")
        self.acquired(first)
        os.kill(first.pid, signal.SIGKILL)
        first.wait()
        self.assertEqual(machine_loads.holders(), [])
        self.acquired(self.hold("gradle jvmTest"))

    def labels_held(self):
        return sorted(h["label"] for h in machine_loads.holders())

    def queued(self, n):
        self.assertTrue(wait_until(lambda: len(machine_loads.waiters()) == n), f"never {n} waiter(s)")
        time.sleep(1.5)  # three polls: long enough for a waiter that could take a slot to take it

    def test_waiters_are_served_by_priority_then_arrival(self):
        self.env["AFIELD_MACHINE_SLOTS"] = "1"
        first = self.hold("gradle check")
        self.acquired(first)
        agent = self.hold("agent guard")
        self.assertTrue(wait_until(lambda: len(machine_loads.waiters()) == 1), "the first waiter never queued")
        lander = self.hold("lander guard", AFIELD_LOAD_PRIORITY="0")
        self.assertTrue(wait_until(lambda: len(machine_loads.waiters()) == 2), "the second waiter never queued")
        self.assertEqual([w["label"] for w in machine_loads.waiters()], ["lander guard", "agent guard"])
        first.stdin.close()
        self.acquired(lander)
        self.assertEqual([w["label"] for w in machine_loads.waiters()], ["agent guard"])
        lander.stdin.close()
        self.acquired(agent)

    def test_a_job_started_inside_a_slot_runs_in_it_and_more_slots_run_side_by_side(self):
        first = self.hold("smoke")
        token = self.acquired(first)
        nested = self.hold("gradle runJvm", AFIELD_MACHINE_SLOT_TOKEN=token)
        self.assertEqual(self.acquired(nested, timeout=5), "-")
        self.assertEqual(len(machine_loads.holders()), 1)
        second = self.hold("docs", AFIELD_MACHINE_SLOTS="2")
        self.acquired(second, timeout=5)
        self.assertEqual(len(machine_loads.holders()), 2)

    def test_off_skips_the_slot(self):
        self.acquired(self.hold("gradle check"))
        os.environ["AFIELD_MACHINE_SLOT"] = "off"
        with machine_loads.slot("mine", self.loads, progress=lambda _m: None) as token:
            self.assertIsNone(token)

    def test_a_holder_is_named_by_routine_branch_and_checkout(self):
        checkout = self.loads / "wt"
        (checkout / ".git").mkdir(parents=True)
        (checkout / ".git" / "HEAD").write_text("ref: refs/heads/nightly/2026-12-03/1-box-of-smoke\n")
        os.environ["FIELD_ROUTINE_NAME"] = "self-improve"
        with machine_loads.slot("gradle checkBoxCodeCompiles", checkout, progress=lambda _m: None):
            [held] = machine_loads.holders()
        self.assertEqual(held["branch"], "nightly/2026-12-03/1-box-of-smoke")
        self.assertTrue(machine_loads.name(held).startswith("self-improve · gradle checkBoxCodeCompiles [2 slots] · nightly/2026-12-03/1-box-of-smoke in "))
        self.assertEqual(machine_loads.holders(), [])
        self.assertIn('"holders": []', json.dumps({"holders": machine_loads.holders()}))

    def test_a_checkout_path_is_matched_whole_not_by_prefix(self):
        trees = [Path("/u/field4"), Path("/u/field4-worktrees/a"), Path("/u/field4/.claude/worktrees/b")]
        self.assertEqual(machine_loads._checkout_of("java -Dx=/u/field4-worktrees/a/libs/l.dylib Main", trees), trees[1])
        self.assertEqual(machine_loads._checkout_of("java -cp /u/field4/.claude/worktrees/b/build/x Main", trees), trees[2])
        self.assertEqual(machine_loads._checkout_of("java -cp /u/field4/build/x Main", trees), trees[0])
        self.assertIsNone(machine_loads._checkout_of("java -cp /elsewhere Main", trees))

    # ---------------------------------------------------------------- two slots, weighted jobs

    def test_the_default_is_two_slots_so_two_ordinary_gates_run_side_by_side(self):
        self.assertEqual(machine_loads.slot_count(), 2)
        self.acquired(self.hold("gradle checkPythonTools"))
        self.acquired(self.hold("gradle jvmTest"), timeout=5)
        self.assertEqual(self.labels_held(), ["gradle checkPythonTools", "gradle jvmTest"])
        third = self.hold("gradle warningGates")  # control: a third finds both slots taken
        self.queued(1)
        self.assertEqual(len(machine_loads.holders()), 2)
        self.assertIsNone(third.poll())

    def test_heavy_jobs_are_weighed_by_label(self):
        for label in ("gradle checkBoxCodeCompiles", "FIELD_TEST smoke catalog", "Zensical docs build (full recapture)"):
            self.assertEqual(machine_loads.weight_for(label), 2, label)
        for label in ("gradle checkPythonTools", "Zensical docs build", "UI regressions", "smoke"):
            self.assertEqual(machine_loads.weight_for(label), 1, label)
        os.environ["AFIELD_LOAD_WEIGHT"] = "2"
        self.assertEqual(machine_loads.weight_for("gradle check"), 2)

    def test_a_heavy_holder_excludes_both_ordinary_gates(self):
        heavy = self.hold("gradle checkBoxCodeCompiles")
        self.acquired(heavy)
        [held] = machine_loads.holders()
        self.assertEqual(sorted(held["slots"]), ["slot-0", "slot-1"])
        self.assertIn("[2 slots]", machine_loads.name(held))
        light = self.hold("gradle checkPythonTools")
        self.queued(1)
        self.assertEqual(self.labels_held(), ["gradle checkBoxCodeCompiles"])
        heavy.stdin.close()
        self.acquired(light)
        # Control: the same light gate beside a light holder does not wait.
        self.acquired(self.hold("gradle jvmTest"), timeout=5)

    def test_a_heavy_job_waits_for_every_ordinary_holder(self):
        light = self.hold("gradle checkPythonTools")
        self.acquired(light)
        heavy = self.hold("FIELD_TEST smoke catalog")
        self.queued(1)  # one slot is free, but it needs two
        self.assertEqual(self.labels_held(), ["gradle checkPythonTools"])
        light.stdin.close()
        self.acquired(heavy)
        self.assertEqual(len(machine_loads.holders()[0]["slots"]), 2)

    def test_later_light_arrivals_never_overtake_a_waiting_heavy_job(self):
        first = self.hold("gradle checkPythonTools")
        self.acquired(first)
        heavy = self.hold("gradle checkBoxCodeCompiles")
        self.queued(1)
        late = self.hold("gradle jvmTest")
        self.queued(2)  # a slot is free, but the heavy job ahead needs it
        self.assertEqual(self.labels_held(), ["gradle checkPythonTools"])
        self.assertEqual([w["label"] for w in machine_loads.waiters()], ["gradle checkBoxCodeCompiles", "gradle jvmTest"])
        first.stdin.close()
        self.acquired(heavy)
        self.assertEqual([w["label"] for w in machine_loads.waiters()], ["gradle jvmTest"])
        heavy.stdin.close()
        self.acquired(late)

    def test_the_lander_goes_ahead_of_a_waiting_heavy_job(self):
        first = self.hold("gradle checkPythonTools")
        self.acquired(first)
        heavy = self.hold("gradle checkBoxCodeCompiles")
        self.queued(1)
        lander = self.hold("lander guard", AFIELD_LOAD_PRIORITY="0")
        self.acquired(lander, timeout=5)  # priority 0 sorts first and takes the free slot
        self.assertEqual(self.labels_held(), ["gradle checkPythonTools", "lander guard"])
        first.stdin.close()
        lander.stdin.close()
        self.acquired(heavy)

    def test_a_weight_above_the_slot_count_takes_every_slot(self):
        self.env["AFIELD_MACHINE_SLOTS"] = "1"
        self.acquired(self.hold("gradle checkBoxCodeCompiles"))
        self.assertEqual(machine_loads.holders()[0]["slots"], ["slot-0"])

    def test_off_is_refused_loudly_under_a_routine(self):
        os.environ["AFIELD_MACHINE_SLOT"] = "off"
        os.environ["FIELD_ROUTINE_NAME"] = "nightly-ci"
        said = []
        with machine_loads.slot("Zensical docs build (full recapture)", self.loads, progress=said.append) as token:
            self.assertIsNotNone(token)
            self.assertEqual(len(machine_loads.holders()[0]["slots"]), 2)
        self.assertTrue(any(m.startswith("REFUSED AFIELD_MACHINE_SLOT=off under routine 'nightly-ci'") for m in said), said)
        del os.environ["FIELD_ROUTINE_NAME"]  # control: by hand, off still skips
        with machine_loads.slot("mine", self.loads, progress=said.append) as token:
            self.assertIsNone(token)

    def test_status_counts_slots_not_holders(self):
        self.acquired(self.hold("gradle checkBoxCodeCompiles"))
        out = subprocess.run([sys.executable, str(TOOL), "status"], capture_output=True, text=True, env=self.env).stdout
        self.assertTrue(out.startswith("2 of 2 machine slot(s) held"), out)


if __name__ == "__main__":
    unittest.main()
