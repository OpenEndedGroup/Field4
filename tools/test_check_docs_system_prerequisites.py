"""Tests for check_docs_system_prerequisites.py: what counts as present, and the install line."""

from __future__ import annotations

import unittest
from unittest import mock

import check_docs_system_prerequisites as prereq


def which_only(*commands: str):
    return lambda name: f"/usr/bin/{name}" if name in commands else None


class InstallCommand(unittest.TestCase):
    def test_apt_line_names_each_package_once_sorted(self):
        missing = [r for r in prereq.REQUIREMENTS if r.name in ("flex", "bison", "OpenCV", "Boost")]
        with mock.patch("shutil.which", which_only("apt-get")):
            self.assertEqual(prereq.install_command(missing),
                             "sudo apt install bison flex libboost-dev libopencv-dev")

    def test_dnf_when_there_is_no_apt(self):
        missing = [r for r in prereq.REQUIREMENTS if r.name == "cargo (Rust)"]
        with mock.patch("shutil.which", which_only("dnf")):
            self.assertEqual(prereq.install_command(missing), "sudo dnf install cargo")

    def test_no_known_package_manager(self):
        missing = [r for r in prereq.REQUIREMENTS if r.name == "flex"]
        with mock.patch("shutil.which", which_only()):
            self.assertIn("package manager", prereq.install_command(missing))


class Present(unittest.TestCase):
    def test_a_command_on_path(self):
        flex = next(r for r in prereq.REQUIREMENTS if r.name == "flex")
        with mock.patch("shutil.which", which_only("flex")):
            self.assertTrue(prereq.present(flex))
        with mock.patch("shutil.which", which_only()):
            self.assertFalse(prereq.present(flex))

    def test_every_requirement_can_be_installed_by_each_manager(self):
        for r in prereq.REQUIREMENTS:
            self.assertTrue(r.apt and r.dnf and r.pacman, r.name)
            self.assertTrue(r.command or r.pkg_config or r.header, r.name)


if __name__ == "__main__":
    unittest.main()
