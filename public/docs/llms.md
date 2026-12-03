# LLMs and Keys

Field asks models for help in two ways. It starts coding agents: the landing queue's
fixer, the docs revision pass and the overnight routines run Claude Code, Codex, Pi or
Field's own AI4 in a checkout. And AI4 talks to model endpoints itself: OpenAI, OpenRouter,
Anthropic, or a model server of your own. Each of these is a **registration**, made once,
and each job Field does picks a registration. A job with no choice of its own takes the
one above it.

Open **Welcome → AI → LLMs**, or go to `/llms.html`. The left of the page lists every job and
the registration it runs on; the right lists the registrations, with a form for adding one.

## The common case

A fresh machine already has a registration for each CLI (`claude`, `codex`, `pi`, `field`)
and three for OpenAI (`openai`, `openai-fast`, `openai-fallback`). Coding agents default to
Claude Code, and AI4 to OpenAI. To change that:

1. Sign each CLI you want to use in, in a terminal, the way it asks (see
   [Signing in](#signing-in)).
2. Under **What uses what**, pick a registration for **Coding agent** and for **AI4 chat**.
   Everything below them follows unless you pick something else for it too.
3. Press **Check** on a registration to see that it works: a CLI is asked whether it is signed in, and an
   endpoint is asked for its model list with the key Field would send. **Check with a prompt**
   sends a CLI a one-line prompt, which is the only test of a sign-in some CLIs do not lie about.

A choice takes effect on the next request; nothing needs a restart.

## Registering a model

**Register an LLM** takes a name and a kind.

A **CLI** registration is a coding agent Field shells out to, with an optional model, effort and
extra arguments:

| CLI | Model | Effort |
| --- | --- | --- |
| Claude Code (`claude`) | `claude-opus-5-5`, ... | `low` to `max` |
| Codex (`codex`) | `gpt-6.1-sol`, ... | `low` to `xhigh` (`max` runs as `xhigh`) |
| Pi (`pi`) | Pi's `provider/id`, such as `openai/gpt-6.1-sol` (`pi --list-models`) | `off` to `max` (`--thinking`) |
| Field AI4 (`field`) | none: it runs on the registration chosen for **AI4 chat** | none |

Register the same CLI more than once to keep two settings at hand: `claude` and
`claude-opus-5-5`, or `pi` and `pi-sol-high`. A routine that suggests a model and effort uses
them when the registration it runs on names none.

An **API** registration is an endpoint AI4 talks to: a provider, a model, an effort, and
where its key comes from.

| Provider | Base URL | Key |
| --- | --- | --- |
| OpenAI | `https://api.openai.com/v1` | `OPENAI_PLATFORM_KEY`, `OPENAI_API_KEY`, or a saved key |
| OpenRouter | `https://openrouter.ai/api/v1` | `OPENROUTER_API_KEY`, or a saved key |
| Anthropic | `https://api.anthropic.com` | `ANTHROPIC_API_KEY`, `ANTHROPIC_AUTH_TOKEN`, or your `ant auth login` profile |
| OpenAI-compatible endpoint | yours, ending `/v1` | optional: `AFIELD_LOCAL_AI_API_KEY`, or a saved key |

[Local AI](local_ai.md) covers running a model server of your own and registering it.

### Keys

A registration's card says which key it found, or where it looked. Paste a key into its
card and press **Save key**: Field writes it to `~/.afield/keys/<name>.txt`, readable only by
you, and reads that file first from then on. A key is never stored in a document, and the page
never shows one back.

The keys saved before this page (`~/.afield/openai-platform-key.txt`,
`openrouter-api-key.txt`, `local-ai-api-key.txt`) stay where they are, and the registrations
read them.

### Signing in

A CLI signs itself in, and Field uses whatever it stored:

- **Claude Code**: run `claude` in a terminal and sign in. A routine that runs with nobody there
  needs a token that lasts a year: `claude setup-token`, then paste it into the Routines page's
  [This machine](routines.md#this-machine) section.
- **Codex**: `codex login`.
- **Pi**: `pi auth login <provider>` for each provider whose models you name. `pi auth check
  --model <provider/id>` says whether it is ready.
- **Field AI4**: nothing beyond the key of the registration chosen for **AI4 chat**.

## What uses what

Each job is a **use**. Coding agents:

| Use | What it is | Inherits |
| --- | --- | --- |
| `agent` | every coding agent with no choice below | |
| `lander.fixer` | repairs a red round in the [landing queue](landing_queue.md#the-fixer) | `agent` |
| `lander.ask` | answers `huh?` and `bouncy?` about a bounce, read-only | `agent` |
| `docs.revise` | the docs revision pass (`tools/docs_notes.py`, `/docs-pass.html`) | `agent` |
| `handoff` | the interactive agent a docs-pass handoff or a routine's **Continue** opens in a terminal | `agent` |
| `routines` | every [routine](routines.md) with no choice of its own | `agent` |
| `routine.<name>` | one routine | `routines` |

A routine's own definition may suggest a runner. The suggestion beats **Coding agent**, but not
a choice for **Routines** or for the routine itself.

AI4, and the tools that talk to an endpoint:

| Use | What it is | Inherits |
| --- | --- | --- |
| `ai4.chat` | box and document chat, agent tasks, the repo agent | |
| `ai4.fast` | small, cheap requests with no choice below | `ai4.chat` |
| `ai4.fallback` | what AI4 retries with | `ai4.chat` |
| `ai4.docs-search` | questions over Field's documentation | `ai4.chat` |
| `ai4.macro` | box-code macros that write code | `ai4.chat` |
| `ai4.tool-use` | the offline study of AI4's tool calls | `ai4.chat` |
| `ai4.box-names` | naming a new box from its code | `ai4.fast` |
| `ai4.autocomplete` | Kotlin, GLSL and chat completion in the editor | `ai4.fast` |
| `ai4.knob-names` | naming a study card's knobs | `ai4.fast` |
| `ai4.watchmaker` | StackSL variations | `ai4.fast` |
| `tools.cold-reader` | `tools/cold_reader_naked.py` | `ai4.chat` |

A use can run on a different provider from the one it inherits from. Box naming can run on a
model server of your own while chat stays on OpenAI.

Each row on the page says why it got what it got, such as `llms.json: ai4.fast (inherited from ai4.fast)`.
A name that is no longer registered, or is the wrong kind (an endpoint where a CLI is needed), is
skipped, and the row says so in red.

## From a terminal

`tools/llms.py` reads and writes the same file as the page, `~/.afield/llms.json`:

```diffstatic {data-lang=bash}
:::static
uv run python tools/llms.py                                  # every use, its registration, and why
uv run python tools/llms.py list                             # the registrations
uv run python tools/llms.py add pi-sol --cli pi --model openai/gpt-6.1-sol --effort high
uv run python tools/llms.py use lander.fixer pi-sol
uv run python tools/llms.py use routine.scout --clear        # inherit again
uv run python tools/llms.py set-key openai < key.txt
uv run python tools/llms.py check pi-sol --deep
```

For one run, `FIELD_LLM_<USE>=<registration>` overrides one use: `FIELD_LLM_LANDER_FIXER=codex`,
`FIELD_LLM_ROUTINE_SCOUT=pi`, `FIELD_LLM_AI4_CHAT=local`. `FIELD_AGENT=<registration>` is the
older name for `FIELD_LLM_AGENT`.

!!! note "Pi asks no permissions"
    Claude Code and Codex are given narrow permissions by each job. Pi has no permission system:
    a job that edits gets Pi's default tools (read, bash, edit, write), and a read-only one
    (`lander.ask`) only `read,grep,find,ls`. Pi loads the extensions in your Pi settings; add
    `--no-extensions` as an extra argument to a registration that should run without them.

## Settings from before the registry

The first time Field or `tools/llms.py` reads the registry, it imports what came before:
`~/.afield/agent` becomes **Coding agent**; the AI4 provider and models from the old
**Welcome → AI** form (`ai-provider.txt`, `ai-models.properties`, `anthropic-profile.txt`) become
registrations, chosen for **AI4 chat**, **AI4 small jobs** and **AI4 fallback**; and each
routine's runner, model and effort on the Routines page becomes a registration chosen for that
routine. After that only `~/.afield/llms.json` is read.

`AFIELD_AI_PROVIDER` (with `AFIELD_AI_BASE_URL`, `AFIELD_LOCAL_AI_BASE_URL`, `AFIELD_AI_MODEL`, ...)
still makes AI4 use the old settings for one run, which is how the test harnesses point it at an
endpoint without touching the registry. `AFIELD_AI_MODEL`, `AFIELD_AI_FAST_MODEL` and
`AFIELD_AI_FALLBACK_MODEL` override the model of AI4 chat, small jobs and fallback, and of any use
running on the same registration.

## Where to go next

- [Local AI](local_ai.md): run a model on a machine of your own and register it.
- [Overnight Routines](routines.md): the routines, and the token an unattended Claude Code run needs.
- [Landing on main](landing_queue.md): the fixer and the questions the landing queue asks an agent.
- [AI Overview](aiFeatures.md): what AI4 does with the models it is given.
