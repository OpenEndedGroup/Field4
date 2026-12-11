# Documentation links and the published path prefix

The documentation site is published under `/field4/`, not at a host root. The current
`site_url` and navigation live in [`public/zensical.yml`](../public/zensical.yml). A link that
works when a local preview serves the site at `/` can still escape the published prefix.

This page combines two September 2026 investigations. The original measurements, negative
controls and failure analyses are preserved in Git:

```bash
git show 369df6e11bf3:dev_docs/DOCS_SITE_PREFIX_REFS.md
git show 369df6e11bf3:dev_docs/DOCS_REFERENCE_FAILURE_MODES.md
```

## Writing references

Zensical rebases Markdown links and raw HTML `href`/`src` from the source page to its published
URL. For a top-level page, use a docs-root-relative source such as `assets/example.png`; do not
pre-add `../` to an HTML `src` or `href`. The build can normalize some over-climbing references,
but fix the source instead of depending on the repair. `poster` is an exception: Zensical does
not rebase it like `src`; see `normalize_over_climbing_refs` in
[`build_zensical_docs.py`](../tools/build_zensical_docs.py) before changing mixed video tags.

The offline viewer has a separate path in its query string. Use a viewer-relative `file` value,
for example `offline.html?file=assets/agent_transcripts/NAME/metadata.edn`, without a leading slash.
The browser's link and the viewer's later fetch are separate paths to validate.

A code sample is not rendered markup. A literal `src="..."` inside a fenced block is displayed,
not fetched by the browser. Likewise, a Field-only route needs prose describing when it is available;
a static site cannot make an application endpoint exist. Preserve code indentation in KDoc so
Markdown does not turn a sample such as `[bd cp](3,8)` into a link.

## Checks and boundaries

- [`check_doc_site_links.py`](../tools/check_doc_site_links.py) examines **built HTML** for paths
  escaping the configured prefix, missing local targets and missing fragments. It masks displayed
  code and reports whether the generated source mirror was present. A build without that mirror
  checks a smaller population. External links and the copied/vendored asset tree are excluded by
  default.
- [`check_doc_offline_links.py`](../tools/check_doc_offline_links.py) checks the source convention
  for the viewer link **and its `file` query**, which the general HTML path resolver strips.
- [`check_doc_source_anchors.py`](../tools/check_doc_source_anchors.py) checks `page.md#anchor`
  links into public docs written in Markdown and Kotlin source without a site build. It checks
  fragments when the target page exists; missing pages need another check.
- [`check_doc_assets.py`](../tools/check_doc_assets.py) checks source asset ownership and budgets;
  it is not a substitute for checking browser-resolved URLs in the built site.

Run the [docs build](agents/DOCS_WRITING_RULES.md) to check rendered links. Use the source-anchor
check for a quick local check, but do not claim it proves every local path, external URL or rendered
page resolves. See each guard's help and tests for its current scope and exceptions.
