# The LLM registry

One file says which model every job Field gives a model runs on: `~/.afield/llms.json`. The
user-facing page is `public/docs/llms.md`; this note is for changing it.

## Pieces

| Piece | What it does |
| --- | --- |
| `src/commonMain/resources/llms_catalog.json` | The uses (`agent`, `lander.fixer`, `routine.*`, `ai4.chat`, ...), each one's kind (`cli` or `api`) and parent; the CLIs, providers, their efforts and default key sources; the seed registrations; the defaults. Read by both sides. |
| `tools/llms.py` | The reference implementation, stdlib only: load (importing the old settings once), resolve, CLI argv, key lookup, check, edit. Its command line is what `/llms.html` runs. |
| `tools/field_agent.py` | The small interface the Python tools grew up with (`headless_argv`, `describe`, `configured_agent`), now over `llms.py` and taking a `use`. |
| `afield.ai.models.LlmRegistry` | The Field server's reader: resolve, key lookup, CLI flags, and the runtime config AI4 builds a client from. It never writes; `importLegacy` runs `tools/llms.py migrate`. |
| `afield.app.server.llmsPage` | `/api/llms` and `/api/llms/action`, passing `tools/llms.py`'s JSON through, as the Routines page does. |
| `src/commonMain/resources/llms.html` | The page. Welcome's AI panel and the Routines and docs-pass pages pick from the same registrations. |

`tools/test_llms.py` and `LlmRegistryTest` both run `src/jvmTest/resources/llms_resolution_cases.json`,
so the two resolvers cannot drift apart unnoticed. `LlmRegistryTest.everyUseAI4AsksForIsInTheCatalog`
fails when Kotlin names a use the catalog lacks.

The catalog's `providerDefaults` is the only list of built-in model ids. `tools/llms.py` seeds
imported registrations from it, and `Ai4ModelDefaults` reads it for the legacy path (no
`llms.json`, or `AFIELD_AI_PROVIDER` set), so a model rename is one edit to the catalog. Outside
the importers (`llms.py`'s `_migrate*`, `OpenAiCredentials.kt`, `AnthropicCredentials.kt`), tools
ask a use rather than reading `ai-models.properties` and its siblings themselves.

## Resolution

`resolve(use, suggestion)`, first match: `FIELD_LLM_<USE>` then the file's choice, for the use and
each parent below the root; the root's `FIELD_LLM_<ROOT>` (`FIELD_AGENT` for `agent`); the
suggestion (a routine's `runner:`); the file's choice for the root; the catalog default of the
nearest level that has one (`ai4.fast` has its own, so a fresh machine's small jobs do not run on
the flagship). A name that is not registered or is the wrong kind is skipped and reported.

## Adding a use

1. Add it to `llms_catalog.json` with its parent; a root needs a `defaults` entry.
2. Ask for it: Python `field_agent.resolved("<use>")` / `llms.resolve`; Kotlin
   `createLlmBridge(use = "<use>")`, `Ai4ModelDefaults.modelFor("<use>")`,
   `activeAiProviderRuntimeConfig("<use>")`.
3. Add its row to the tables in `public/docs/llms.md`; `tools/test_llms.py` checks every catalog use
   appears there.

## Adding a CLI

`llms.CLIS`, the catalog's `clis` (title, efforts, sign-in line), `llms.model_args` and
`headless_argv` / `interactive_argv`, `LlmRegistry.cliArgs`, `terminal.kt`'s `fieldAgent` set,
`docs_notes.AGENTS`, `routines.RUNNERS` and its session handling (`session_on_disk`, `resume_argv`).
Pi was added this way.

## Before the registry

With no `llms.json` (a Field without its checkout, or a JVM test: the test task sets
`AFIELD_LLMS_FILE` to a missing file and `AFIELD_LLMS_IMPORT=off`), AI4 reads the old files exactly as
before, and Welcome shows the old provider form. `AFIELD_AI_PROVIDER` in the environment selects the
old path for one run, which the capture and eval harnesses use. That path, `saveAiSettings` and
the form can go once no machine depends on them.
