import os
import json
import shlex
import subprocess
import sys
import tempfile
import unittest
import zipfile
from unittest.mock import patch
from pathlib import Path

from tools.verification_runtime import NODE_MINIMUM_MAJOR, field_node, MissingJdkError, field_instance_problem, field_java, run_with_watchdog, verification_lock, waive_execution_verdict


@unittest.skipIf(os.name == "nt", "POSIX wrapper selection; Windows uses the PowerShell helper")
class WrapperToolchainTests(unittest.TestCase):
    def select(self, root, args):
        wrapper = (Path(__file__).resolve().parent.parent / "gradlew").read_text()
        block = wrapper.split("# FIELD TOOLCHAIN SELECTION START\n", 1)[1].split(
            "# FIELD TOOLCHAIN SELECTION END", 1)[0]
        result = subprocess.run(
            ["sh", "-c", block + '\nprintf "%s\\0" "$@"', "gradlew", *args],
            env={**os.environ, "APP_HOME": str(root), "HOME": str(root)},
            capture_output=True, timeout=5, check=True,
        )
        return result.stdout.decode().rstrip("\0").split("\0")

    def test_cached_exact_pin_preserves_spaces_and_arguments(self):
        with tempfile.TemporaryDirectory(prefix="field toolchain ") as directory:
            root = Path(directory)
            (root / "build.gradle.kts").write_text('val graalvmVersion = "25.4.4.1.1"\n')
            cache = root / ".field4/toolchains"
            for name, version in (("a-25.4.4.1.1-corrupt", "25.0.2"),
                                  ("z-25.4.4.1.1", "25.4.4.1.1")):
                home = cache / ("graalvm-community-" + name) / "Contents/Home"
                (home / "bin").mkdir(parents=True)
                (home / "bin/java").write_text("#!/bin/sh\n")
                (home / "bin/java").chmod(0o755)
                (home / "release").write_text(f'GRAALVM_VERSION="{version}"\n')
            args = ["verifyFieldToolchain", "--args=one two"]
            self.assertEqual(self.select(root, args),
                             [f"-Porg.gradle.java.installations.paths={home}", *args])

    def test_no_cached_pin_leaves_selection_to_the_build_guard(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "build.gradle.kts").write_text('val graalvmVersion = "25.4.4.1.1"\n')
            self.assertEqual(self.select(root, ["help"]), ["help"])


class WatchdogOutputTests(unittest.TestCase):
    def test_completion_polling_preserves_chunked_json_and_child_file_offset(self) -> None:
        expected = json.dumps({"ok": True, "stdout": "x" * 20000})
        script = (
            "import sys,time\n"
            f"text = {expected!r}\n"
            "sys.stdout.write(text[:1]); sys.stdout.flush(); time.sleep(0.4)\n"
            "sys.stdout.write(text[1:10000]); sys.stdout.flush(); time.sleep(0.4)\n"
            "sys.stdout.write(text[10000:]); sys.stdout.flush()\n"
        )
        real_popen = subprocess.Popen
        snapshots = []

        def start(*args, **kwargs):
            output = kwargs["stdout"]
            process = real_popen(*args, **kwargs)
            original_seek = output.seek

            def seek(*seek_args, **seek_kwargs):
                self.assertIsNotNone(process.poll(), "reader moved a live child's stdout offset")
                return original_seek(*seek_args, **seek_kwargs)

            output.seek = seek
            return process

        def complete(text):
            snapshots.append(text)
            return text == expected

        with patch("tools.verification_runtime.subprocess.Popen", side_effect=start):
            result, _, timed_out = run_with_watchdog(
                [sys.executable, "-c", script], cwd=Path.cwd(), timeout=5,
                completion_probe=complete,
            )
        self.assertFalse(timed_out)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout, expected)
        self.assertTrue(any(0 < len(text) < len(expected) for text in snapshots))


class VerificationLockTests(unittest.TestCase):
    def test_direct_child_reuses_its_parents_lock(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            script = (
                "from pathlib import Path\n"
                "from tools.verification_runtime import verification_lock\n"
                f"with verification_lock(Path({str(root)!r}), label='child'):\n"
                "    pass\n"
            )
            with verification_lock(root, label="parent"):
                child = subprocess.run(
                    [sys.executable, "-c", script], cwd=Path(__file__).resolve().parent.parent,
                    env=os.environ.copy(), capture_output=True, text=True, timeout=5,
                )
                self.assertEqual(child.returncode, 0, child.stderr)


class FieldInstanceIdentityTests(unittest.TestCase):
    def test_missing_identity_is_never_safe_to_reuse(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            problem = field_instance_problem(None, Path(directory))
        self.assertIn("does not expose checkout identity", problem or "")

    def test_foreign_checkout_is_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as ours, tempfile.TemporaryDirectory() as foreign:
            problem = field_instance_problem(
                {"repoRoot": foreign, "startedAtEpochMs": 10_000},
                Path(ours),
            )
        self.assertIn("belongs to", problem or "")

    def test_unchanged_checkout_is_safe_to_reuse(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "src" / "Example.kt"
            source.parent.mkdir()
            source.write_text("class Example\n", encoding="utf-8")
            os.utime(source, ns=(1_000_000_000, 1_000_000_000))
            problem = field_instance_problem(
                {"repoRoot": str(root), "startedAtEpochMs": 2_000},
                root,
            )
        self.assertIsNone(problem)

    def test_source_edited_after_boot_is_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "src" / "Example.kt"
            source.parent.mkdir()
            source.write_text("class Example\n", encoding="utf-8")
            os.utime(source, ns=(3_000_000_000, 3_000_000_000))
            problem = field_instance_problem(
                {"repoRoot": str(root), "startedAtEpochMs": 2_000},
                root,
            )
        self.assertIn("changed after the server started", problem or "")

    def test_macos_metadata_touched_after_boot_is_not_staleness(self) -> None:
        """Finder recreating ``.DS_Store`` must not cost a caller a Field restart."""
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "src" / "jvmMain" / "Example.kt"
            source.parent.mkdir(parents=True)
            source.write_text("class Example\n", encoding="utf-8")
            os.utime(source, ns=(1_000_000_000, 1_000_000_000))
            for junk in (
                root / "src" / ".DS_Store",
                root / "src" / "jvmMain" / ".DS_Store",
                root / "src" / "jvmMain" / ".Example.kt.swp",
                root / "src" / "jvmMain" / "Example.kt~",
            ):
                junk.write_bytes(b"junk")
                os.utime(junk, ns=(3_000_000_000, 3_000_000_000))
            problem = field_instance_problem(
                {"repoRoot": str(root), "startedAtEpochMs": 2_000},
                root,
            )
        self.assertIsNone(problem)

    def test_metadata_noise_does_not_mask_a_real_source_edit(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "src" / "Example.kt"
            source.parent.mkdir()
            source.write_text("class Example\n", encoding="utf-8")
            os.utime(source, ns=(3_000_000_000, 3_000_000_000))
            junk = root / "src" / ".DS_Store"
            junk.write_bytes(b"junk")
            os.utime(junk, ns=(4_000_000_000, 4_000_000_000))
            problem = field_instance_problem(
                {"repoRoot": str(root), "startedAtEpochMs": 2_000},
                root,
            )
        self.assertEqual(problem, "src/Example.kt changed after the server started")

    def test_git_bookkeeping_is_not_staleness(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            index = root / "src" / ".git" / "index"
            index.parent.mkdir(parents=True)
            index.write_bytes(b"junk")
            os.utime(index, ns=(3_000_000_000, 3_000_000_000))
            problem = field_instance_problem(
                {"repoRoot": str(root), "startedAtEpochMs": 2_000},
                root,
            )
        self.assertIsNone(problem)

    def test_explicit_live_attachment_can_ignore_source_freshness(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "src" / "Example.kt"
            source.parent.mkdir()
            source.write_text("class Example\n", encoding="utf-8")
            os.utime(source, ns=(3_000_000_000, 3_000_000_000))
            problem = field_instance_problem(
                {"repoRoot": str(root), "startedAtEpochMs": 2_000},
                root,
                allow_stale_source=True,
            )
        self.assertIsNone(problem)

    def test_explicit_live_attachment_still_rejects_a_foreign_checkout(self) -> None:
        with tempfile.TemporaryDirectory() as ours, tempfile.TemporaryDirectory() as foreign:
            problem = field_instance_problem(
                {"repoRoot": foreign, "startedAtEpochMs": 10_000},
                Path(ours),
                allow_stale_source=True,
            )
        self.assertIn("belongs to", problem or "")


class WaiveExecutionVerdictTests(unittest.TestCase):
    """One spelling of `--no-fail-on-error`, shared by the two harnesses that need it."""

    def test_an_execution_verb_gains_the_flag(self) -> None:
        self.assertEqual(
            waive_execution_verdict("run @last --property code --timeout 60"),
            "run @last --property code --timeout 60 --no-fail-on-error",
        )

    def test_every_execution_verb_is_covered(self) -> None:
        for verb in ("run", "launch", "continue", "launch-batch"):
            self.assertIn("--no-fail-on-error", waive_execution_verdict(f"{verb} @last"))

    def test_a_non_execution_verb_is_left_exactly_alone(self) -> None:
        """A screenshot or a stop must keep failing loudly; only the box's own code is waived."""
        for line in (
            "screenshot-box @last /tmp/out.png --timeout 60",
            "stop @last --timeout 60",
            "wait-output @last --kind all",
            "new-box --name Example",
            "sleep 2",
        ):
            self.assertEqual(waive_execution_verdict(line), line)

    def test_it_is_idempotent(self) -> None:
        once = waive_execution_verdict("run @last")
        self.assertEqual(waive_execution_verdict(once), once)

    def test_an_empty_line_does_not_crash(self) -> None:
        self.assertEqual(waive_execution_verdict(""), "")

    def test_quoting_survives_the_round_trip(self) -> None:
        line = waive_execution_verdict("run @last --file '/tmp/a path/snippet.kt'")
        self.assertEqual(
            shlex.split(line),
            ["run", "@last", "--file", "/tmp/a path/snippet.kt", "--no-fail-on-error"],
        )


def _fake_jdk(home: Path, java_version: str, graalvm_version: str | None = None) -> Path:
    """A JDK directory whose `java` prints only the version it claims; never a real JVM."""
    (home / "bin").mkdir(parents=True)
    java = home / "bin" / "java"
    java.write_text(f"#!/bin/sh\necho '    java.specification.version = {java_version.split('.')[0]}' >&2\n")
    java.chmod(0o755)
    release = f'JAVA_VERSION="{java_version}"\n'
    if graalvm_version:
        release += f'GRAALVM_VERSION="{graalvm_version}"\n'
    (home / "release").write_text(release)
    return java


@unittest.skipIf(os.name == "nt", "POSIX launcher layout")
class FieldJavaSelectionTests(unittest.TestCase):
    """2026-11-10: with no JAVA_HOME and a JDK 22 first on PATH, the refactor engine (built for 25)
    died with UnsupportedClassVersionError and failed 31 checkPythonTools tests."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory(prefix="field java ")
        self.root = Path(self.tmp.name)
        self.home = self.root / "home"
        self.repo = self.root / "repo"
        self.repo.mkdir()
        (self.repo / "build.gradle.kts").write_text('val graalvmVersion = "25.4.4.1.1"\n')
        self.path_dir = self.root / "path"
        self.path_dir.mkdir()
        _fake_jdk(self.root / "jdk22", "22.0.1")
        (self.path_dir / "java").symlink_to(self.root / "jdk22" / "bin" / "java")
        environment = {"HOME": str(self.home), "PATH": f"{self.path_dir}{os.pathsep}/usr/bin:/bin"}
        self.env = patch.dict(os.environ, environment)
        self.env.start()
        os.environ.pop("JAVA_HOME", None)

    def tearDown(self):
        self.env.stop()
        self.tmp.cleanup()

    def graal(self, name="graalvm-community-25.4.4.1.1", java="25.0.4.1.1", graal="25.4.4.1.1"):
        return _fake_jdk(self.home / ".field4/toolchains" / name / "Contents/Home", java, graal)

    def test_toolchain_graalvm_beats_an_older_java_on_path(self):
        graal = self.graal()
        self.assertEqual(field_java(self.repo, 25), str(graal))

    def test_toolchain_graalvm_beats_a_java_home_that_also_qualifies(self):
        graal = self.graal()
        _fake_jdk(self.root / "jdk26", "26")
        os.environ["JAVA_HOME"] = str(self.root / "jdk26")
        self.assertEqual(field_java(self.repo, 25), str(graal))

    def test_a_toolchain_directory_whose_release_disagrees_is_skipped(self):
        self.graal("graalvm-community-25.4.4.1.1-corrupt", "25.0.2", "25.0.2")
        wrapper = _fake_jdk(self.home / ".field4/gradle-jvm/amazon-corretto-25-aarch64-macos-jdk-70895b"
                            / "amazon-corretto-25.jdk/Contents/Home", "25.0.1")
        self.assertEqual(field_java(self.repo, 25), str(wrapper))

    def test_older_jdks_everywhere_fail_with_the_required_version(self):
        _fake_jdk(self.home / ".field4/gradle-jvm/amazon-corretto-17-aarch64-macos-jdk/Contents/Home", "17.0.9")
        with self.assertRaises(MissingJdkError) as raised:
            field_java(self.repo, 25, "the standalone refactor engine")
        message = str(raised.exception)
        self.assertIn("the standalone refactor engine needs Java 25 or newer", message)
        self.assertIn("Java 22", message)
        self.assertIn("Java 17", message)

    def test_path_java_is_used_when_it_is_new_enough_and_nothing_else_exists(self):
        self.assertEqual(field_java(self.repo, 22), str(self.path_dir / "java"))

    def test_refactor_engine_runs_on_the_toolchain_jdk_not_path_java(self):
        from tools.refactoring.core import engine_environment, engine_java_major

        graal = self.graal()
        install = self.root / "engine"
        (install / "bin").mkdir(parents=True)
        (install / "lib").mkdir()
        executable = install / "bin" / "field-refactor-engine"
        executable.write_text("#!/bin/sh\n")
        with zipfile.ZipFile(install / "lib" / "field-refactor-engine.jar", "w") as jar:
            jar.writestr("afield/tools/refactor/MainKt.class", b"\xca\xfe\xba\xbe\x00\x00\x00\x45")
        self.assertEqual(engine_java_major(executable), 25)
        with patch("tools.refactoring.core.REPO_ROOT", self.repo):
            env = engine_environment(executable)
        self.assertEqual(env["JAVA_HOME"], str(graal.parent.parent))


@unittest.skipIf(os.name == "nt", "fake nodes are shell scripts")
class FieldNodeSelectionTests(unittest.TestCase):
    """`field_node` skips an old or broken Node and names the floor when nothing qualifies."""

    def setUp(self):
        homebrew = patch("tools.verification_runtime.HOMEBREW_NODES", ())
        homebrew.start()
        self.addCleanup(homebrew.stop)

    def fake(self, root: Path, where: str, script: str) -> Path:
        node = root / where / "node"
        node.parent.mkdir(parents=True, exist_ok=True)
        node.write_text(f"#!/bin/sh\n{script}\n")
        node.chmod(0o755)
        return node

    def env(self, root: Path, *path: Path) -> dict:
        return {"PATH": os.pathsep.join(str(p.parent) for p in path), "HOME": str(root),
                "NVM_DIR": str(root / "nvm"), "GRADLE_USER_HOME": str(root / "gradle")}

    def test_old_node_first_on_path_is_rejected_for_a_newer_nvm_one(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            old = self.fake(root, "old/bin", "echo v10.8.0")
            new = self.fake(root, "nvm/versions/node/v22.8.0/bin", "echo v22.8.0")
            self.fake(root, "nvm/versions/node/v9.0.0/bin", "echo v9.0.0")
            with patch.dict(os.environ, self.env(root, old), clear=True):
                self.assertEqual(field_node(root / "repo"), (str(new), ""))

    def test_negative_control_only_old_and_broken_nodes_give_none_naming_the_floor(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            old = self.fake(root, "old/bin", "echo v10.8.0")
            broken = self.fake(root, "broken/bin", "echo dyld: Library not loaded >&2; exit 6")
            with patch.dict(os.environ, self.env(root, old, broken), clear=True):
                node, why = field_node(root / "repo")
            self.assertIsNone(node)
            self.assertIn(f"needs Node {NODE_MINIMUM_MAJOR}+", why)
            self.assertIn("v10.8.0", why)
            self.assertIn("dyld", why)

    def test_gradle_download_is_found_under_a_minimal_path(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            managed = self.fake(root, "repo/.gradle/nodejs/node-v24.0.0-darwin-arm64/bin", "echo v24.0.0")
            with patch.dict(os.environ, {"PATH": "", "HOME": str(root), "NVM_DIR": str(root / "nvm"),
                                         "GRADLE_USER_HOME": str(root / "gradle")}, clear=True):
                self.assertEqual(field_node(root / "repo")[0], str(managed))

    def test_explicit_override_is_honoured_verbatim(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            old = self.fake(root, "old/bin", "echo v10.8.0")
            env = {**self.env(root), "AFIELD_NODE": str(old)}
            with patch.dict(os.environ, env, clear=True):
                self.assertEqual(field_node(root / "repo")[0], str(old))


class NodeFloorAgreementTests(unittest.TestCase):
    def test_python_and_jvm_node_floors_are_one_number(self) -> None:
        """`NODE_MINIMUM_MAJOR` and `NodeTool.DEFAULT_MIN_MAJOR` are the same floor, stated twice.

        They disagreed (16 vs 14) until 2026-12-01: a Node 14 passed the JVM's lookup and then
        failed the tools' harnesses. Parsing the Kotlin constant keeps the two from drifting again.
        """
        import re
        kotlin = Path(__file__).resolve().parents[1] / "src/jvmMain/kotlin/afield/media/image/util/NodeTool.kt"
        match = re.search(r"const val DEFAULT_MIN_MAJOR: Int = (\d+)", kotlin.read_text())
        self.assertIsNotNone(match, f"no DEFAULT_MIN_MAJOR constant found in {kotlin}")
        self.assertEqual(
            NODE_MINIMUM_MAJOR, int(match.group(1)),
            "tools/verification_runtime.py NODE_MINIMUM_MAJOR and NodeTool.DEFAULT_MIN_MAJOR disagree; "
            "change both to the one floor every caller needs")


class LoadScaledBudgets(unittest.TestCase):
    """A hang guard sized on an idle machine stretches with load, up to MAX_LOAD_FACTOR."""

    def factor(self, load, cpus=10):
        import tools.verification_runtime as vr
        with patch('os.getloadavg', return_value=(load, 0.0, 0.0)), patch('os.cpu_count', return_value=cpus):
            return vr.load_factor()

    def test_an_idle_machine_keeps_the_budget(self):
        self.assertEqual(self.factor(2.0), 1.0)

    def test_a_busy_machine_stretches_it_up_to_the_cap(self):
        import tools.verification_runtime as vr
        self.assertAlmostEqual(self.factor(25.0), 2.5)
        self.assertEqual(self.factor(104.7), vr.MAX_LOAD_FACTOR)

    def test_an_explicit_value_is_taken_as_given(self):
        import tools.verification_runtime as vr
        with patch('os.getloadavg', return_value=(100.0, 0.0, 0.0)), patch('os.cpu_count', return_value=10):
            with patch.dict(os.environ, {vr.MANAGED_JVM_START_TIMEOUT_ENV: '90'}):
                self.assertEqual(vr.load_scaled_seconds(vr.MANAGED_JVM_START_TIMEOUT_ENV, 120.0), 90.0)
            with patch.dict(os.environ, {}, clear=False):
                os.environ.pop(vr.MANAGED_JVM_START_TIMEOUT_ENV, None)
                self.assertEqual(vr.load_scaled_seconds(vr.MANAGED_JVM_START_TIMEOUT_ENV, 120.0), 480.0)


if __name__ == "__main__":
    unittest.main()
