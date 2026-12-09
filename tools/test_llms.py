"""tools/llms.py: the LLM registry — the catalog, the import of the old settings, which registration a
use gets and why, and the edits the CLI and the LLMs page make."""

from __future__ import annotations

import json
import os
import stat
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import llms  # noqa: E402


class Catalog(unittest.TestCase):
    def test_every_parent_exists_and_has_the_same_kind(self) -> None:
        cat = llms.catalog()
        specs = {s["use"]: s for s in cat["uses"]}
        for spec in cat["uses"]:
            parent = spec.get("parent")
            if parent:
                self.assertIn(parent, specs, spec["use"])
                self.assertEqual(specs[parent]["kind"], spec["kind"], spec["use"])
        for root in (s["use"] for s in cat["uses"] if not s.get("parent")):
            self.assertIn(root, cat["defaults"], f"a root use ({root}) needs a default")
            self.assertEqual(llms.kind_of(cat["seeds"][cat["defaults"][root]]), specs[root]["kind"])

    def test_seeds_are_valid_registrations(self) -> None:
        for name, seed in llms.catalog()["seeds"].items():
            self.assertTrue(llms.NAME.match(name))
            self.assertEqual(llms.validate(dict(seed)), seed, name)

    def test_the_kotlin_side_reads_the_same_catalog(self) -> None:
        kotlin = (llms.HERE / "src/jvmMain/kotlin/afield/ai/models/LlmRegistry.kt").read_text()
        self.assertIn('"/llms_catalog.json"', kotlin)
        self.assertIn('"FIELD_LLM_"', kotlin)

    def test_every_use_is_on_the_docs_page(self) -> None:
        page = (llms.HERE / "public/docs/llms.md").read_text()
        for spec in llms.catalog()["uses"]:
            shown = "routine.<name>" if spec["use"] == "routine.*" else spec["use"]
            self.assertIn(f"| `{shown}` |", page, f"{shown} has no row in public/docs/llms.md")

    def test_a_routine_use_matches_the_pattern_and_inherits_routines(self) -> None:
        self.assertEqual(llms.use_chain("routine.scout"), ["routine.scout", "routines", "agent"])
        self.assertEqual(llms.use_chain("ai4.box-names"), ["ai4.box-names", "ai4.fast", "ai4.chat"])
        with self.assertRaises(ValueError):
            llms.use_chain("routine.Bad Name")
        self.assertEqual(llms.env_name("routine.self-improve"), "FIELD_LLM_ROUTINE_SELF_IMPROVE")


class SharedCases(unittest.TestCase):
    """The same answers LlmRegistryTest asks of the Field server's reader."""

    def test_resolution_cases(self) -> None:
        cases = json.loads((llms.HERE / "src/jvmTest/resources/llms_resolution_cases.json").read_text())
        for case in cases["cases"]:
            data = {"registrations": cases["registrations"], "uses": case["uses"]}
            found = llms.resolve(case["use"], suggestion=case.get("suggestion", ""), data=data, env=case["env"])
            self.assertEqual((found.name, found.source), (case["name"], case["source"]), case)
            self.assertEqual(found.problems, case.get("problems", []), case)


class Isolated(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.dir = Path(self._tmp.name) / ".afield"
        self.dir.mkdir()
        self.isolation = llms.isolated(self.dir)
        self.isolation.__enter__()

    def tearDown(self) -> None:
        self.isolation.__exit__(None, None, None)
        self._tmp.cleanup()


class Import(Isolated):
    """The first read takes in what the settings files said before llms.json."""

    def legacy(self) -> None:
        (self.dir / "ai-provider.txt").write_text("openai\n")
        (self.dir / "ai-models.properties").write_text(
            "#Field AI settings\n"
            "local.baseUrl=http\\://100.110.104.26\\:8081/v1\n"
            "local.fallbackModel=qwen3.8-27b\nlocal.fastModel=qwen3.8-27b\nlocal.flagshipModel=qwen3.8-27b\n"
            "local.contextTokens=65536\n"
            "openai.flagshipModel=gpt-6.1-sol\nopenai.reasoningEffort=medium\n")
        (self.dir / "routines").mkdir()
        (self.dir / "routines" / "config.json").write_text(json.dumps({"version": 1, "routines": {
            "consolidate": {"enabled": True, "runner": "claude"},
            "docs-voice": {"enabled": True, "runner": "codex"},
            "nightly-ci": {"enabled": True, "model": "claude-opus-5-5", "runner": "claude"},
            "self-improve": {"enabled": True, "model": "claude-opus-5-5", "runner": "claude"},
            "feel-bench": {}}}))

    def test_a_machine_like_this_one(self) -> None:
        self.legacy()
        data = llms.load()
        regs = data["registrations"]
        self.assertEqual(regs["openai"], {"provider": "openai", "model": "gpt-6.1-sol", "effort": "medium"})
        self.assertEqual(regs["local"], {"provider": "local", "baseUrl": "http://100.110.104.26:8081/v1",
                                         "model": "qwen3.8-27b", "contextTokens": 65536},
                         "a provider that is not selected keeps its settings as a registration")
        self.assertNotIn("local-fast", regs, "the same model three times is one registration")
        self.assertEqual(regs["claude-opus-5-5"], {"cli": "claude", "model": "claude-opus-5-5"})
        self.assertEqual(data["uses"], {
            "ai4.chat": "openai", "ai4.fast": "openai-fast", "ai4.fallback": "openai-fallback",
            "routine.consolidate": "claude", "routine.docs-voice": "codex",
            "routine.nightly-ci": "claude-opus-5-5", "routine.self-improve": "claude-opus-5-5"})
        self.assertEqual(set(llms.MIGRATIONS), set(data["migrated"]))
        self.assertTrue({"claude", "codex", "pi", "field"} <= set(regs))

    def test_a_local_provider_with_one_model_serves_all_three_roles(self) -> None:
        (self.dir / "ai-provider.txt").write_text("local\n")
        (self.dir / "ai-models.properties").write_text("local.baseUrl=http\\://gpu\\:8081/v1\nlocal.flagshipModel=qwen\n")
        uses = llms.load()["uses"]
        self.assertEqual((uses["ai4.chat"], uses["ai4.fast"], uses["ai4.fallback"]), ("local", "local", "local"))

    def test_anthropic_keeps_its_ant_profile(self) -> None:
        (self.dir / "ai-provider.txt").write_text("claude\n")
        (self.dir / "anthropic-profile.txt").write_text("work\n")
        data = llms.load()
        self.assertEqual(data["uses"]["ai4.chat"], "anthropic")
        self.assertEqual(data["registrations"]["anthropic"]["model"], "claude-opus-4-8")
        self.assertEqual(data["registrations"]["anthropic"]["key"][-1], {"ant": "work"})
        self.assertEqual(data["uses"]["ai4.fast"], "anthropic-fast")

    def test_legacy_unscoped_models_belong_to_the_saved_provider(self) -> None:
        (self.dir / "ai-provider.txt").write_text("openrouter\n")
        (self.dir / "ai-models.properties").write_text("flagshipModel=openai/gpt-x\nopenRouterBaseUrl=https\\://r.example/api/v1\n")
        reg = llms.load()["registrations"]["openrouter"]
        self.assertEqual((reg["model"], reg["baseUrl"]), ("openai/gpt-x", "https://r.example/api/v1"))

    def test_the_import_runs_once(self) -> None:
        self.legacy()
        llms.load()
        llms.set_use("routine.docs-voice", "")
        (self.dir / "agent").write_text("codex\n")
        data = llms.load()
        self.assertNotIn("routine.docs-voice", data["uses"])
        self.assertNotIn("agent", data["uses"], "the agent file arrived after its import ran")

    def test_nothing_before_is_a_fresh_machine(self) -> None:
        data = llms.load()
        self.assertEqual(data["uses"], {})
        self.assertEqual(llms.resolve("ai4.box-names", data=data).name, "openai-fast")
        self.assertEqual(llms.resolve("routine.scout", data=data).name, "claude")


class Resolution(Isolated):
    def test_order_env_then_file_then_parents_then_default(self) -> None:
        llms.add("pi-sol", {"cli": "pi", "model": "openai/gpt-6.1-sol"})
        self.assertEqual(llms.resolve("lander.fixer").source, "default (inherited from agent)")
        llms.set_use("agent", "codex")
        self.assertEqual(llms.resolve("lander.fixer").name, "codex")
        llms.set_use("lander.fixer", "pi-sol")
        self.assertEqual((llms.resolve("lander.fixer").name, llms.resolve("lander.fixer").source),
                         ("pi-sol", "llms.json: lander.fixer"))
        os.environ["FIELD_LLM_LANDER_FIXER"] = "claude"
        self.assertEqual(llms.resolve("lander.fixer").source, "FIELD_LLM_LANDER_FIXER")
        os.environ["FIELD_AGENT"] = "field"
        self.assertEqual(llms.resolve("lander.ask").name, "field", "FIELD_AGENT is the root's run override")
        self.assertEqual(llms.resolve("lander.fixer").name, "claude", "a more specific choice beats it")

    def test_a_suggestion_sits_between_the_root_override_and_the_root_choice(self) -> None:
        llms.set_use("agent", "claude")
        self.assertEqual(llms.resolve("routine.voice", suggestion="codex").name, "codex")
        llms.set_use("routines", "pi")
        self.assertEqual(llms.resolve("routine.voice", suggestion="codex").name, "pi")
        llms.set_use("routines", "")
        os.environ["FIELD_AGENT"] = "claude"
        self.assertEqual(llms.resolve("routine.voice", suggestion="codex").name, "claude")

    def test_wrong_kind_or_unknown_names_are_skipped_and_said(self) -> None:
        data = llms.load()
        data["uses"]["agent"] = "openai"
        data["uses"]["ai4.fast"] = "gone"
        found = llms.resolve("lander.fixer", data=data)
        self.assertEqual(found.name, "claude")
        self.assertTrue(any("an API registration" in p for p in found.problems))
        self.assertTrue(any("'gone'" in p for p in llms.resolve("ai4.box-names", data=data).problems))
        with self.assertRaises(SystemExit):
            llms.set_use("ai4.chat", "claude")
        with self.assertRaises(SystemExit):
            llms.set_use("lander.fixer", "nobody")

    def test_state_explains_every_use(self) -> None:
        state = llms.state(routines=[{"name": "scout", "title": "Scout", "runner": "codex"}])
        rows = {row["use"]: row for row in state["uses"]}
        self.assertEqual(rows["routine.scout"]["registration"], "codex")
        self.assertEqual(rows["routine.scout"]["source"], "suggested by routine.scout")
        self.assertEqual(rows["ai4.autocomplete"]["source"], "default (inherited from ai4.fast)")
        llms.set_use("ai4.chat", "openai-fallback")
        rows = {row["use"]: row for row in llms.state()["uses"]}
        self.assertEqual(rows["ai4.autocomplete"]["registration"], "openai-fallback",
                         "a choice up the chain beats a default further down")
        self.assertEqual(state["registrations"]["openai"]["keyFound"], "", "~/.afield is the isolated folder")
        self.assertNotIn("key", state["registrations"]["openai"], "keys are described, never shown")


class Editing(Isolated):
    def test_add_change_remove(self) -> None:
        llms.add("gpu", {"provider": "local", "baseUrl": "http://gpu:8081", "model": "qwen"})
        self.assertEqual(llms.load()["registrations"]["gpu"]["baseUrl"], "http://gpu:8081/v1")
        with self.assertRaises(SystemExit):
            llms.add("gpu", {"provider": "local", "model": "other"})
        llms.add("gpu", {"provider": "local", "baseUrl": "http://gpu:8081/v1", "model": "other"}, replace=True)
        llms.set_use("ai4.fast", "gpu")
        with self.assertRaises(SystemExit, msg="an API name in use cannot become a CLI"):
            llms.add("gpu", {"cli": "pi"}, replace=True)
        llms.remove("gpu")
        self.assertNotIn("ai4.fast", llms.load()["uses"], "a use that named it inherits again")

    def test_refusals(self) -> None:
        for fields in ({"cli": "claude", "provider": "openai"}, {}, {"cli": "gemini"}, {"provider": "local"},
                       {"cli": "pi", "baseUrl": "http://x/v1"}, {"provider": "openai", "model": "a b"},
                       {"provider": "openai", "effort": "huge"}, {"provider": "local", "model": "m", "baseUrl": "ftp://x"},
                       {"provider": "openai", "key": [{"shell": "cat x"}]}):
            with self.assertRaises(SystemExit, msg=fields):
                llms.validate(fields)
        with self.assertRaises(SystemExit):
            llms.add("Bad Name", {"cli": "pi"})

    def test_a_removed_seed_stays_removed(self) -> None:
        llms.remove("pi")
        self.assertNotIn("pi", llms.load()["registrations"])

    def test_set_key_is_private_and_comes_first(self) -> None:
        llms.add("router", {"provider": "openrouter", "model": "openai/gpt-x"})
        llms.set_key("router", "sk-or-secret\n")
        path = self.dir / "keys" / "router.txt"
        self.assertEqual(path.read_text(), "sk-or-secret\n")
        self.assertEqual(stat.S_IMODE(path.stat().st_mode), 0o600)
        reg = llms.load()["registrations"]["router"]
        self.assertEqual(llms.read_key(reg), ("sk-or-secret", str(path)))
        self.assertNotIn("sk-or-secret", llms.registry_path().read_text())
        with self.assertRaises(SystemExit):
            llms.set_key("claude", "x")

    def test_a_pasted_key_is_not_a_key_variable(self) -> None:
        with self.assertRaises(SystemExit) as refused:
            llms.add("router", {"provider": "openrouter", "key": [{"env": "sk-or-v1-0123abcd"}]})
        self.assertIn("environment variable", str(refused.exception))
        self.assertNotIn("sk-or-v1-0123abcd", llms.registry_path().read_text() if llms.registry_path().exists() else "")
        llms.add("router", {"provider": "openrouter", "key": [{"env": "MY_ROUTER_KEY"}]})
        self.assertEqual(llms.load()["registrations"]["router"]["key"], [{"env": "MY_ROUTER_KEY"}])

    def test_key_sources_in_order(self) -> None:
        reg = {"provider": "openai", "key": [{"env": "TEST_LLMS_KEY"}, {"file": str(self.dir / "k.txt")}]}
        self.assertIsNone(llms.read_key(reg))
        (self.dir / "k.txt").write_text(" from-file \n")
        self.assertEqual(llms.read_key(reg)[0], "from-file")
        os.environ["TEST_LLMS_KEY"] = "from-env"
        self.assertEqual(llms.read_key(reg), ("from-env", "TEST_LLMS_KEY"))

    def test_cli_registration_names(self) -> None:
        regs = llms.load()["registrations"]
        self.assertEqual(llms.cli_registration(regs, "claude"), "claude")
        self.assertEqual(llms.cli_registration(regs, "claude", "claude-opus-5-5"), "claude-opus-5-5")
        self.assertEqual(llms.cli_registration(regs, "codex", "gpt-6.1-sol", "high"), "codex-gpt-6.1-sol-high")
        regs["pi-high"] = {"provider": "openai", "model": "x"}
        self.assertEqual(llms.cli_registration(regs, "pi", "", "high"), "pi-high-2", "never overwrites another")

    def test_command_line(self) -> None:
        import contextlib
        import io
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            self.assertEqual(llms.main(["add", "pi-sol", "--cli", "pi", "--model", "openai/gpt-6.1-sol", "--arg=--no-extensions"]), 0)
            self.assertEqual(llms.main(["use", "docs.revise", "pi-sol"]), 0)
            self.assertEqual(llms.main(["--json", "which", "docs.revise"]), 0)
        which = json.loads(out.getvalue()[out.getvalue().index("{"):])
        self.assertEqual((which["registration"], which["cli"], which["args"]), ("pi-sol", "pi", ["--no-extensions"]))


if __name__ == "__main__":
    unittest.main()
