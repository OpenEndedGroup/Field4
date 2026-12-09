"""`./gradlew --stop` stops this checkout's JVMs only (tools/gradle_stop_here.py)."""

import os
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import gradle_stop_here as stop  # noqa: E402

REPO = Path(__file__).resolve().parent.parent


class OwnershipTest(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.main = self.tmp / "field4"
        self.nested = self.main / ".claude" / "worktrees" / "x"
        self.sibling = self.tmp / "field4-worktrees" / "y"
        for d in (self.main, self.nested, self.sibling):
            d.mkdir(parents=True)
        self.trees = [self.main, self.nested, self.sibling]

    def test_a_path_belongs_to_the_deepest_worktree_and_a_prefix_name_is_not_inside(self):
        self.assertEqual(stop.owner(str(self.nested / "build"), self.trees), self.nested)
        self.assertEqual(stop.owner(str(self.main / "build"), self.trees), self.main)
        # field4-worktrees starts with "field4" but is not inside it.
        self.assertEqual(stop.owner(str(self.sibling / "libs"), self.trees), self.sibling)
        self.assertIsNone(stop.owner("/elsewhere", self.trees))

    def test_only_this_checkouts_jvms_are_stopped(self):
        daemon = "/jdk/bin/java -cp gradle-daemon-main.jar org.gradle.launcher.daemon.bootstrap.GradleDaemon 9.5.1"
        self.assertTrue(stop.classify(self.main, self.trees, daemon, str(self.main), [])[0])
        self.assertFalse(stop.classify(self.main, self.trees, daemon, str(self.nested), [])[0])
        self.assertFalse(stop.classify(self.main, self.trees, daemon, str(self.sibling), [])[0])
        field = f"/jdk/bin/java -Dableton.link.library={self.sibling}/libs/x.dylib afield.examples.BoxCodeCompileGuard"
        self.assertFalse(stop.classify(self.main, self.trees, field, "/", [])[0])
        self.assertTrue(stop.classify(self.sibling, self.trees, field, "/", [])[0])

    def test_a_daemon_now_building_another_worktree_and_the_kotlin_daemon_are_left_alone(self):
        daemon = "/jdk/bin/java org.gradle.launcher.daemon.bootstrap.GradleDaemon 9.5.1"
        stopped, why = stop.classify(self.main, self.trees, daemon, str(self.main), [str(self.sibling / ".gradle" / "x.lock")])
        self.assertFalse(stopped)
        self.assertIn(str(self.sibling), why)
        kotlin = f"/jdk/bin/java -cp kotlin-daemon.jar org.jetbrains.kotlin.daemon.KotlinCompileDaemon --daemon-runFilesPath {self.main}/x"
        self.assertEqual(stop.classify(self.main, self.trees, kotlin, str(self.main), []), (False, "shared by every checkout"))


class GradlewTest(unittest.TestCase):
    def test_gradlew_stop_runs_the_checkout_stop_unless_asked_for_gradles(self):
        bin_dir = Path(tempfile.mkdtemp())
        seen = bin_dir / "seen"
        fake = bin_dir / "python3"
        fake.write_text(f"#!/bin/sh\necho \"$@\" > {seen}\n")
        fake.chmod(0o755)
        env = dict(os.environ, PATH=f"{bin_dir}{os.pathsep}{os.environ.get('PATH', '')}")
        env.pop("AFIELD_GRADLE_STOP_ALL", None)
        # The lander runs this with its own GRADLE_USER_HOME, which takes Gradle's own stop instead.
        env.pop("GRADLE_USER_HOME", None)
        subprocess.run([str(REPO / "gradlew"), "--stop"], env=env, check=True, timeout=60, capture_output=True)
        self.assertEqual(seen.read_text().split(), [str(REPO / "tools" / "gradle_stop_here.py"), "--checkout", str(REPO)])

    def test_a_private_gradle_home_gets_gradles_own_stop(self):
        with tempfile.TemporaryDirectory() as tmp:
            home = Path(tmp)
            bin_dir = home / "bin"
            bin_dir.mkdir()
            helper = bin_dir / "python3"
            helper.write_text("#!/bin/sh\nexit 99\n")
            helper.chmod(0o755)

            # Run the real wrapper with a stand-in for its provisioned JVM. Testing
            # delegation to Gradle does not require a Gradle distribution.
            wrapper = REPO / "gradlew"
            targets = re.findall(r"JVM_URL=(\S+)\s+JVM_TARGET_DIR=\$BUILD_DIR/(\S+)", wrapper.read_text())
            self.assertTrue(targets)
            for url, directory in targets:
                jdk = home / ".field4" / "gradle-jvm" / directory
                java = jdk / "bin" / "java"
                java.parent.mkdir(parents=True)
                java.write_text("#!/bin/sh\nprintf '%s\\n' \"$@\"\n")
                java.chmod(0o755)
                (jdk / ".flag").write_text(url + "\n")

            env = dict(os.environ, HOME=str(home),
                       PATH=f"{bin_dir}{os.pathsep}{os.environ.get('PATH', '')}",
                       GRADLE_USER_HOME=str(home / "private-gradle-home"))
            env.pop("AFIELD_GRADLE_STOP_ALL", None)
            result = subprocess.run([str(wrapper), "--stop"], env=env, check=True,
                                    timeout=10, capture_output=True, text=True)
            self.assertIn(str(REPO / "gradle" / "wrapper" / "gradle-wrapper.jar"), result.stdout.splitlines())
            self.assertEqual(result.stdout.splitlines()[-1], "--stop")


if __name__ == "__main__":
    unittest.main()
