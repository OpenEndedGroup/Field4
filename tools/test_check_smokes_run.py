"""Tests for tools/check_smokes_run.py, including a run over the real tree."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))

import check_smokes_run as checker  # noqa: E402
from check_staged_generated_artifacts import python_tool_modules_for_paths  # noqa: E402
from discover_field_tests import DEFAULT_ROOTS, discover  # noqa: E402

SMOKE = "package a\n\nobject {name} {{\n    @JvmStatic fun main(args: Array<String>) {{\n        {body}\n    }}\n}}\n"


class Fixture(unittest.TestCase):
    """A small source tree, a catalog as plain records, and the problems the checker finds."""

    def setUp(self) -> None:
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.repo = Path(directory.name)

    def problems(self, files: dict[str, str], catalog: list[dict] = [], recorded: list[dict] = []) -> list[str]:
        root = self.repo / "src/jvmMain/kotlin/a"
        root.mkdir(parents=True, exist_ok=True)
        for name, text in files.items():
            (root / f"{name}.kt").write_text(text)
        register = self.repo / checker.REGISTER
        register.parent.mkdir(parents=True, exist_ok=True)
        register.write_text(json.dumps({"version": 1, "entries": recorded}))
        return checker.survey(self.repo, catalog).problems

    @staticmethod
    def annotated(owner: str, **more: object) -> dict:
        return {"id": owner.lower(), "entrypoint": f"a.{owner}", **more}


class Reachability(Fixture):
    def test_an_orphan_is_reported_and_an_annotated_smoke_is_not(self) -> None:
        orphan = {"OrphanSmoke": SMOKE.format(name="OrphanSmoke", body="")}
        self.assertEqual(self.problems(orphan), ["src/jvmMain/kotlin/a/OrphanSmoke.kt: nothing runs a.OrphanSmoke.main"])
        self.assertEqual(self.problems(orphan, [self.annotated("OrphanSmoke")]), [])

    def test_a_call_from_a_smoke_that_runs_is_enough_and_from_one_that_does_not_is_not(self) -> None:
        files = {
            "AuditSmoke": SMOKE.format(name="AuditSmoke", body="InnerSmoke.run(1)"),
            "InnerSmoke": "package a\nobject InnerSmoke {\n    suspend fun run(x: Int) { }\n}\n",
        }
        self.assertEqual(self.problems(files, [self.annotated("AuditSmoke")]), [])
        self.assertEqual(len(self.problems(files)), 2)

    def test_comments_strings_and_borrowed_helpers_are_not_calls(self) -> None:
        inner = {"InnerSmoke": "package a\nobject InnerSmoke {\n    fun run() { }\n    fun read() = 1\n}\n"}
        for body in ("// InnerSmoke.run()", "/* a /* nested */ InnerSmoke.run() */", 'println("InnerSmoke.run()")',
                     'val s = """\nInnerSmoke.run()\n"""', "InnerSmoke.read()"):
            files = inner | {"OuterSmoke": SMOKE.format(name="OuterSmoke", body=body)}
            self.assertEqual(self.problems(files, [self.annotated("OuterSmoke")]),
                             ["src/jvmMain/kotlin/a/InnerSmoke.kt: nothing runs a.InnerSmoke.run"], body)

    def test_a_top_level_main_and_a_companion_main_are_entrypoints(self) -> None:
        files = {"PlainSmoke": "package a\n\nfun main() { }\n",
                 "OldSmokeTest": "package a\nclass OldSmokeTest {\n    companion object {\n        fun main(args: Array<String>) { }\n    }\n}\n"}
        self.assertEqual([p.split("nothing runs ")[1] for p in self.problems(files)], ["a.OldSmokeTest.main", "a.PlainSmokeKt.main"])
        self.assertEqual(self.problems(files, [self.annotated("OldSmokeTest"), self.annotated("PlainSmokeKt")]), [])

    def test_private_nested_and_local_functions_are_not_entrypoints(self) -> None:
        text = ("package a\nobject ASmoke {\n    fun main() { fun runLocal() { } }\n    private fun runHelper() { }\n"
                "    class Rig {\n        fun run() { }\n    }\n}\n")
        self.assertEqual(self.problems({"ASmoke": text}, [self.annotated("ASmoke")]), [])

    def test_a_snippet_runs_what_it_calls(self) -> None:
        files = {"BoxSmoke": "package a\nobject BoxSmoke {\n    fun run() { }\n}\n"}
        self.assertEqual(self.problems(files, [{"id": "box", "snippet": "a.BoxSmoke.run()"}]), [])
        self.assertEqual(len(self.problems(files, [{"id": "box", "snippet": "// a.BoxSmoke.run()"}])), 1)

    def test_assert_is_refused_in_a_smoke(self) -> None:
        files = {"ASmoke": SMOKE.format(name="ASmoke", body="assert(1 == 2) { }")}
        self.assertIn("1 call(s) of `assert`", self.problems(files, [self.annotated("ASmoke")])[0])


class Register(Fixture):
    record = {"entrypoint": "a.OrphanSmoke.main", "kind": "hardware", "reason": "needs a thing", "run": "do it"}
    orphan = {"OrphanSmoke": SMOKE.format(name="OrphanSmoke", body="")}

    def test_a_recorded_reason_is_accepted_until_the_smoke_runs_or_goes(self) -> None:
        self.assertEqual(self.problems(self.orphan, recorded=[self.record]), [])
        self.assertIn("runs it; remove the record", self.problems(self.orphan, [self.annotated("OrphanSmoke")], [self.record])[0])
        gone = self.record | {"entrypoint": "a.GoneSmoke.main"}
        self.assertIn("not a smoke entrypoint any more", self.problems(self.orphan, [self.annotated("OrphanSmoke")], [gone])[0])

    def test_a_record_needs_a_kind_a_reason_and_a_command(self) -> None:
        self.assertEqual(len(self.problems(self.orphan, recorded=[{"entrypoint": "a.OrphanSmoke.main"}])), 3)


class AuditStages(unittest.TestCase):
    source = 'val stages = linkedSetOf("base")\nval extended = setOf("emitters", "medium")\nval byName = setOf("slow")\n'

    def stages(self, *args: list[str], recorded: set[str] = frozenset()) -> list[str]:  # type: ignore[assignment]
        tests = [{"id": str(i), "entrypoint": checker.AUDIT_ENTRYPOINT, "args": a} for i, a in enumerate(args)]
        found = checker.audit_stage_problems(self.source, tests, {f"{checker.AUDIT_ENTRYPOINT}#{r}" for r in recorded})
        return [p.split("stage `")[1].split("`")[0] if "stage `" in p else p for p in found]

    def test_a_stage_behind_a_flag_nobody_passes_is_reported(self) -> None:
        self.assertEqual(self.stages([]), ["emitters", "medium", "slow"])
        self.assertEqual(self.stages(["--all"]), ["slow"])
        self.assertEqual(self.stages([], ["--stage=emitters", "--stage=medium"], recorded={"slow"}), [])

    def test_a_stage_with_a_hyphen_in_its_name_is_seen(self) -> None:
        source = self.source.replace('"slow"', '"picture-sweep"')
        found = checker.audit_stage_problems(source, [{"entrypoint": checker.AUDIT_ENTRYPOINT, "args": ["--all"]}], set())
        self.assertEqual(len(found), 1)
        self.assertIn("`picture-sweep`", found[0])

    def test_a_stale_stage_record_is_reported(self) -> None:
        self.assertIn("remove the record", self.stages(["--all"], recorded={"slow", "medium"})[0])


class AgainstTheRealTree(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.repo = TOOLS.parent
        cls.tests = discover(cls.repo, DEFAULT_ROOTS, warn_stream=None)["tests"]
        cls.report = checker.survey(cls.repo, cls.tests)

    def test_every_smoke_runs_or_says_why_not(self) -> None:
        self.assertEqual(self.report.problems, [])

    def test_the_survey_follows_real_calls(self) -> None:
        """A checker that finds nothing to look at passes vacuously."""
        self.assertGreater(len(self.report.ran_by), 200)
        self.assertIn("via PathTraceGpuSmoke",
                      self.report.ran_by["afield.graphics.scene.fabricated.PathTraceGltfGpuSmoke.run"])

    def test_dropping_one_annotation_leaves_its_smoke_an_orphan(self) -> None:
        without = [t for t in self.tests if t["id"] != "four.field-probe.smoke"]
        self.assertEqual(len(without), len(self.tests) - 1)
        problems = checker.survey(self.repo, without).problems
        self.assertEqual(problems, ["src/jvmMain/kotlin/afield/examples/four/FieldProbeSmokeTest.kt: "
                                    "nothing runs afield.examples.four.FieldProbeSmokeTest.main"])

    def test_a_change_to_a_smoke_selects_this_suite(self) -> None:
        selected = python_tool_modules_for_paths(["src/jvmMain/kotlin/afield/examples/four/FieldProbeSmokeTest.kt"])
        self.assertIn("tools.test_check_smokes_run", selected or [])


if __name__ == "__main__":
    unittest.main()
