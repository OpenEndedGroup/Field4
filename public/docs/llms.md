# LLMs and Keys

Field asks models for help in two ways. It starts coding agents: the landing queue's
fixer, the docs revision pass and the overnight routines run Claude Code, Codex, Pi or
Field's own AI4 in a checkout. And AI4 talks to model endpoints itself: OpenAI, OpenRouter,
Anthropic, or a model server of your own. Each of these is a **registration**, made once,
and each job Field does picks a registration. A job with no choice of its own takes the
one above it.

Open **Welcome → AI → LLMs**, or go to `/llms.html`. The left of the page lists every job and
the registration it runs on; the right lists the registrations, with a form for adding one.

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1400x1100" clip-selector="#docs-llms-crop" screenshot="assets/llms/page.png" padding="6" wait="0" timeout="120" embed=true hidden=true name="llms-page" alt="The LLMs page as it opens. On the left, What uses what: Coding agent on its default, the landing queue fixer and questions, the docs revision pass and handoff sessions inheriting it, then the routines, each with its registration and where that came from. On the right, the registrations: Claude Code, claude-opus-5-5, Codex, Field AI4 and Pi, each with the jobs chosen for it and Check, Check with a prompt, Edit and Remove."}
ui.eval(
    """
    document.getElementById("docs-llms-frame")?.remove()
    document.getElementById("docs-llms-crop")?.remove()
    const frame = document.createElement("iframe")
    frame.id = "docs-llms-frame"
    frame.src = "/llms.html?redact"
    frame.style.cssText = "position:fixed;left:0;top:0;width:1400px;height:1100px;border:0;background:#111;z-index:2147483000"
    document.body.appendChild(frame)
    return true""".trimIndent(),
)
var ready = false
for (i in 0 until 120) {
    ui.pause(250)
    ready =
        ui.eval(
                """
                const d = document.getElementById("docs-llms-frame")?.contentDocument
                return !!d && d.querySelectorAll("#registrations .reg").length > 0 && !!d.querySelector("table.uses select") &&
                    /redacted/.test(d.getElementById("file").textContent)""".trimIndent(),
            )
            .toString() == "true"
    if (ready) break
}
check(ready) { "/llms.html?redact did not render" }
ui.pause(1000)
ui.eval(
    """
    const frame = document.getElementById("docs-llms-frame")
    const box = frame.contentDocument.querySelector("main").getBoundingClientRect()
    const outer = frame.getBoundingClientRect()
    const crop = document.createElement("div")
    crop.id = "docs-llms-crop"
    crop.style.cssText = "position:fixed;pointer-events:none;background:transparent;z-index:2147483001;left:" +
        (outer.left + box.left) + "px;top:" + (outer.top + box.top) + "px;width:" + box.width + "px;height:" + Math.min(box.height, 1060 - box.top) + "px"
    document.body.appendChild(crop)
    return true""".trimIndent(),
)
```

`/llms.html?redact` is the same page with home-folder paths and the addresses of private endpoints
masked, for showing it to someone else.

Welcome's **AI** panel shows the three broadest choices, and its **LLMs** button opens the page:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1400x1300" clip-selector="#docs-llms-crop" screenshot="assets/llms/welcome-panel.png" padding="6" wait="0" timeout="120" embed=true hidden=true name="llms-welcome-panel" alt="Welcome's AI section opened, its summary naming the AI4 chat registration, and its LLMs block: pickers for AI4 chat, AI4 small jobs and coding agent, each saying what it inherits, and an LLMs button that opens the page."}
ui.eval(
    """
    document.getElementById("docs-llms-frame")?.remove()
    document.getElementById("docs-llms-crop")?.remove()
    const frame = document.createElement("iframe")
    frame.id = "docs-llms-frame"
    frame.src = "/welcome"
    frame.style.cssText = "position:fixed;left:0;top:0;width:1400px;height:1300px;border:0;background:#111;z-index:2147483000"
    document.body.appendChild(frame)
    return true""".trimIndent(),
)
var ready = false
for (i in 0 until 120) {
    ui.pause(250)
    ready =
        ui.eval(
                """
                const d = document.getElementById("docs-llms-frame")?.contentDocument
                if (!d) return false
                const splash = d.getElementById("splash-screen")
                if (splash && !splash.classList.contains("hidden")) return false
                const panel = d.getElementById("ai-settings-details")
                const llms = d.getElementById("llm-registry-panel")
                if (!panel || !llms || llms.hidden || !d.querySelector("#llm-registry-uses select")) return false
                if (!panel.open) panel.querySelector("summary").click()
                panel.scrollIntoView({block:"start"})
                return panel.open""".trimIndent(),
            )
            .toString() == "true"
    if (ready) break
}
check(ready) { "/welcome did not show what this capture frames" }
ui.pause(1000)
ui.eval(
    """
    const frame = document.getElementById("docs-llms-frame")
    const d = frame.contentDocument
    const outer = frame.getBoundingClientRect()
    // Welcome's AI section from its summary row to the end of the LLMs block.
    const section = d.getElementById("ai-settings-details").getBoundingClientRect()
    const block = d.getElementById("llm-registry-panel").getBoundingClientRect()
    const top = section.top
    const left = section.left
    const width = section.width
    const height = block.bottom - section.top + 4
    const crop = document.createElement("div")
    crop.id = "docs-llms-crop"
    crop.style.cssText = "position:fixed;pointer-events:none;background:transparent;z-index:2147483001;left:" +
        (outer.left + left) + "px;top:" + (outer.top + top) + "px;width:" + width + "px;height:" + height + "px"
    document.body.appendChild(crop)
    return true""".trimIndent(),
)
```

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

Here is the form for a Pi registration that runs OpenAI's `gpt-6.1-sol` through Pi at high
thinking, without Pi's extensions:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1400x1100" clip-selector="#docs-llms-crop" screenshot="assets/llms/register-pi.png" padding="6" wait="0" timeout="120" embed=true hidden=true name="llms-register-pi" alt="The LLMs page's Register an LLM form: name pi-sol, kind CLI: Pi, with the hint that Pi signs itself in with pi auth login and takes a provider/id model, model openai/gpt-6.1-sol, effort high, extra arguments --no-extensions, and Register."}
ui.eval(
    """
    document.getElementById("docs-llms-frame")?.remove()
    document.getElementById("docs-llms-crop")?.remove()
    const frame = document.createElement("iframe")
    frame.id = "docs-llms-frame"
    frame.src = "/llms.html"
    frame.style.cssText = "position:fixed;left:0;top:0;width:1400px;height:1100px;border:0;background:#111;z-index:2147483000"
    document.body.appendChild(frame)
    return true""".trimIndent(),
)
var formReady = false
for (i in 0 until 80) {
    ui.pause(250)
    formReady =
        ui.eval(
                """
                const d = document.getElementById("docs-llms-frame")?.contentDocument
                const kind = d?.getElementById("llm-add-kind")
                if (!kind) return false
                kind.value = "cli:pi"
                kind.dispatchEvent(new Event("change"))
                d.getElementById("llm-add-name").value = "pi-sol"
                d.getElementById("llm-add-model").value = "openai/gpt-6.1-sol"
                d.getElementById("llm-add-effort").value = "high"
                d.getElementById("llm-add-args").value = "--no-extensions"
                d.getElementById("add").scrollIntoView({block:"start"})
                return d.getElementById("llm-add-effort").value === "high" && d.getElementById("llm-add-base-url").closest("div").hidden""".trimIndent(),
            )
            .toString() == "true"
    if (formReady) break
}
check(formReady) { "The LLMs page's form did not load" }
ui.pause(800)
ui.eval(
    """
    const frame = document.getElementById("docs-llms-frame")
    const box = frame.contentDocument.getElementById("add").getBoundingClientRect()
    const outer = frame.getBoundingClientRect()
    const crop = document.createElement("div")
    crop.id = "docs-llms-crop"
    crop.style.cssText = "position:fixed;pointer-events:none;background:transparent;z-index:2147483001;left:" +
        (outer.left + box.left) + "px;top:" + (outer.top + box.top) + "px;width:" + box.width + "px;height:" + (box.height + 4) + "px"
    document.body.appendChild(crop)
    return true""".trimIndent(),
)
```

Choose **Register** and the new registration appears in the list, ready to be chosen for a job.

An **API** registration is an endpoint AI4 talks to: a provider, a model, an effort, and
where its key comes from.

| Provider | Base URL | Key |
| --- | --- | --- |
| OpenAI | `https://api.openai.com/v1` | `OPENAI_PLATFORM_KEY`, `OPENAI_API_KEY`, or a saved key |
| OpenRouter | `https://openrouter.ai/api/v1` | `OPENROUTER_API_KEY`, or a saved key |
| Anthropic | `https://api.anthropic.com` | `ANTHROPIC_API_KEY`, `ANTHROPIC_AUTH_TOKEN`, or your `ant auth login` profile |
| OpenAI-compatible endpoint | yours, ending `/v1` | optional: `AFIELD_LOCAL_AI_API_KEY`, or a saved key |

An OpenRouter registration's effort is sent with every request it makes, and one with no
effort leaves the model at its own default. Many of OpenRouter's fast models think before
answering by default, and can spend a small job's whole answer thinking: autocomplete then
comes back empty. Give a registration for **AI4 small jobs** the effort `off` unless its model
answers well without it.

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
  needs a token that lasts a year; see [Sign-in for scheduled runs](#sign-in-for-scheduled-runs).
- **Codex**: `codex login`.
- **Pi**: `pi auth login <provider>` for each provider whose models you name. `pi auth check
  --model <provider/id>` says whether it is ready.
- **Field AI4**: nothing beyond the key of the registration chosen for **AI4 chat**.

### Sign-in for scheduled runs

A [routine](routines.md) runs with nobody there, so its agent cannot stop to ask you to sign in.
**Sign-in for scheduled runs**, at the top of the right column, lists each CLI that the routines
you turned on use, and whether it can sign in unattended. Claude Code's everyday sign-in lapses
after a few days, and a scheduled run cannot renew it, so a Claude routine needs a token that lasts
a year:

1. In a terminal, run `claude setup-token` and sign in in the browser it opens.
2. Copy the token it prints. The terminal may wrap it onto a second line; copy both lines.
3. Paste it into the Claude Code row and choose **Save and test**.

Field keeps the token in the scheduler's job file, readable only by you, and hands it to every
scheduled run, including one you start with **Run now** on the Routines page. It then asks Claude
Code for one word, the way a scheduled run would. If Claude Code refuses the token, the row turns
red, says when and why, and opens the field for a new one, and it stays that way until a token
passes. Codex signs in with what `codex login` stored. **Test sign-in** asks either agent again
whenever you like; a Codex test is one short request, but Codex sends its whole instructions with
it, about 20,000 tokens.

## What uses what

Each job is a **use**, and each row on the page is one. The coding agents, all inheriting
**Coding agent** until one is given its own:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1400x1300" clip-selector="#docs-llms-crop" screenshot="assets/llms/coding-agents.png" padding="6" wait="0" timeout="120" embed=true hidden=true name="llms-coding-agents" alt="The Coding agents group of What uses what on the LLMs page: Coding agent on its default, and the landing queue fixer, landing queue questions, docs revision pass and handoff sessions each inheriting it, every row saying where its choice came from and the FIELD_LLM variable that overrides it for one run."}
ui.eval(
    """
    document.getElementById("docs-llms-frame")?.remove()
    document.getElementById("docs-llms-crop")?.remove()
    const frame = document.createElement("iframe")
    frame.id = "docs-llms-frame"
    frame.src = "/llms.html"
    frame.style.cssText = "position:fixed;left:0;top:0;width:1400px;height:1300px;border:0;background:#111;z-index:2147483000"
    document.body.appendChild(frame)
    return true""".trimIndent(),
)
var ready = false
for (i in 0 until 120) {
    ui.pause(250)
    ready =
        ui.eval(
                """
                const d = document.getElementById("docs-llms-frame")?.contentDocument
                if (!d) return false
                const heading = [...d.querySelectorAll("#uses h3.group")].find(h => h.textContent === "Coding agents")
                if (!heading || !d.querySelector("table.uses select")) return false
                heading.scrollIntoView({block:"start"})
                d.defaultView.scrollBy(0, -12)
                return true""".trimIndent(),
            )
            .toString() == "true"
    if (ready) break
}
check(ready) { "/llms.html did not show what this capture frames" }
ui.pause(1000)
ui.eval(
    """
    const frame = document.getElementById("docs-llms-frame")
    const d = frame.contentDocument
    const outer = frame.getBoundingClientRect()
    const heading = [...d.querySelectorAll("#uses h3.group")].find(h => h.textContent === "Coding agents")
    const table = heading.nextElementSibling
    const panel = d.getElementById("uses").getBoundingClientRect()
    const top = heading.getBoundingClientRect().top - 8
    const left = panel.left
    const width = panel.width
    const height = table.getBoundingClientRect().bottom - top + 8
    const crop = document.createElement("div")
    crop.id = "docs-llms-crop"
    crop.style.cssText = "position:fixed;pointer-events:none;background:transparent;z-index:2147483001;left:" +
        (outer.left + left) + "px;top:" + (outer.top + top) + "px;width:" + width + "px;height:" + height + "px"
    document.body.appendChild(crop)
    return true""".trimIndent(),
)
```

The coding-agent uses:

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

AI4's uses inherit from **AI4 chat** or **AI4 small jobs**:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1400x1300" clip-selector="#docs-llms-crop" screenshot="assets/llms/ai4-uses.png" padding="6" wait="0" timeout="120" embed=true hidden=true name="llms-ai4" alt="The AI4 group of What uses what on the LLMs page: AI4 chat, small jobs and fallback with their registrations, and docs search, macros, tool-use improvement, box naming, autocomplete, knob names and the StackSL watchmaker inheriting from chat or small jobs."}
ui.eval(
    """
    document.getElementById("docs-llms-frame")?.remove()
    document.getElementById("docs-llms-crop")?.remove()
    const frame = document.createElement("iframe")
    frame.id = "docs-llms-frame"
    frame.src = "/llms.html"
    frame.style.cssText = "position:fixed;left:0;top:0;width:1400px;height:1300px;border:0;background:#111;z-index:2147483000"
    document.body.appendChild(frame)
    return true""".trimIndent(),
)
var ready = false
for (i in 0 until 120) {
    ui.pause(250)
    ready =
        ui.eval(
                """
                const d = document.getElementById("docs-llms-frame")?.contentDocument
                if (!d) return false
                const heading = [...d.querySelectorAll("#uses h3.group")].find(h => h.textContent === "AI4")
                if (!heading || !d.querySelector("table.uses select")) return false
                heading.scrollIntoView({block:"start"})
                d.defaultView.scrollBy(0, -12)
                return true""".trimIndent(),
            )
            .toString() == "true"
    if (ready) break
}
check(ready) { "/llms.html did not show what this capture frames" }
ui.pause(1000)
ui.eval(
    """
    const frame = document.getElementById("docs-llms-frame")
    const d = frame.contentDocument
    const outer = frame.getBoundingClientRect()
    const heading = [...d.querySelectorAll("#uses h3.group")].find(h => h.textContent === "AI4")
    const table = heading.nextElementSibling
    const panel = d.getElementById("uses").getBoundingClientRect()
    const top = heading.getBoundingClientRect().top - 8
    const left = panel.left
    const width = panel.width
    const height = table.getBoundingClientRect().bottom - top + 8
    const crop = document.createElement("div")
    crop.id = "docs-llms-crop"
    crop.style.cssText = "position:fixed;pointer-events:none;background:transparent;z-index:2147483001;left:" +
        (outer.left + left) + "px;top:" + (outer.top + top) + "px;width:" + width + "px;height:" + height + "px"
    document.body.appendChild(crop)
    return true""".trimIndent(),
)
```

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
| `ai4.film-shots` | naming a film still's shot size and angle (`fieldcv.vlm`); needs a model that reads images | `ai4.chat` |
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
