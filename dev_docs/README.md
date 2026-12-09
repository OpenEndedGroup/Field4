# Developer documentation

Start with [`AGENTS.md`](../AGENTS.md) for repository rules, commands and architecture. This
index routes you to the maintained guide for a task; it is not a catalog of every file.
Search filenames and source with `rg` when the topic is not listed here. Field’s native semantic
retrieval indexes `public/docs/` for documentation, not this `dev_docs/` tree.

## Start with the task

| Task | Start here |
| --- | --- |
| Build, run, test, or land a change | [Repository guide](../AGENTS.md), [testing strategy](testing/TESTING_STRATEGY.md), [landing queue](../public/docs/landing_queue.md) |
| Drive Field, run box code, or capture output | [Agent automation map](agents/README.md), [backdoor reference](agents/FIELD_BACKDOOR.md), [box-code house style](agents/BOX_CODE_HOUSE_STYLE.md) |
| Build or edit a Field document programmatically | [Operation transcripts](agents/OPERATION_TRANSCRIPT.md), [runnable transcripts](agents/transcripts/README.md) |
| Write graphics box code | [Graphics lessons](../public/docs/assets/canonical_graphics/LESSONS.md), [graphics guide](../public/docs/afield_four_graphics.md) |
| Author docs or make captures | [Docs writing rules](agents/DOCS_WRITING_RULES.md), [GPU captures](DOCS_RUNNER_GPU_CAPTURES.md), [GPU probes](GPU_PROBE.md), [capture freshness](docs_capture_staleness.md) |
| Understand the build and automation machinery | [Build infrastructure](BUILD_INFRASTRUCTURE.md) |
| Inspect persistence and external edits | [Workspace ownership](workspace/ARCHITECTURE_COMPLETE.md), [file watcher and manual checks](FileWatchManager.md) |
| Work on search and completion | [Completion engine](COMPLETION_ENGINE.md), [completion UI](completion_popup_cover.md), [agent semantic retrieval](agents/SEMANTIC_RETRIEVAL.md), [AI docs-search panel](ai/DOCS_SEARCH_FEATURE.md) |
| Change output panels | [Panel sizing and coverage](OUTPUT_PANEL_SIZING.md), [value visualizer](VALUE_VISUALIZER.md) |
| Investigate documentation or KDoc checks | [Citation contracts](citation_contracts.md), [KDoc reference contract](kdoc_reference_contract.md), [generated KDoc worklist](kdoc_worklist.md) |
| Work on offline viewing | [Offline viewer](OFFLINE_VIEWER.md), [deployment](OFFLINE_DEPLOYMENT.md) |
| Work on slideshows or guides | [Slideshow](SLIDESHOW_FEATURE.md), [annotations](SLIDESHOW_ANNOTATIONS.md), [images](SLIDESHOW_IMAGES.md), [interactive guides](INTERACTIVE_GUIDES.md) |
| Review docs notes and larger requests | [Docs notes](../public/docs/docs_notes.md), [handoff queue](handoffs/README.md) |

## What lives here

- **Guides and contracts:** `agents/`, `testing/`, `workspace/` and topical notes throughout this
  directory. Prefer a current owning source or test when a note disagrees with it.
- **Working material:** dated plans, measurements, audits and handoffs record a point in time;
  they are evidence and proposals, not automatically current instructions. Use the handoff queue
  command to distinguish open work from completed work.
- **Executable inputs and evidence:** `agents/transcripts/`, `agents/demos/`, assets, fixtures and
  measurement data are used by tools and tests. They are not just prose and should not be moved
  or deleted without checking their consumers.
- **Generated material:** for example, `kdoc_worklist.md` is produced by
  `generateCodebaseReference`; change its source and regenerate it, rather than editing it.

Public explanations and examples belong in [`public/docs/`](../public/docs/). Implementation
facts belong next to their source where possible; use a developer note for cross-cutting ownership,
operational instructions, or evidence that does not fit there. Extend the existing topic's guide
instead of adding another near-duplicate, and date snapshots and proposals so they are not mistaken
for current behavior.
