# AI documentation and code search

**Search Documentation & Code** (`Cmd/Ctrl+Shift+D` by default) opens
`/docs-search.html` in the docs iframe. The page sends `docs_search_input` messages over its own
Field WebSocket. The shortcut is rebindable.

## Retrieval and synthesis

[`DocsSearchBridge`](../../src/jvmMain/kotlin/afield/ai/tools/DocsSearchBridge.kt) queries Field's
local [semantic retrieval index](../agents/SEMANTIC_RETRIEVAL.md) without a corpus filter, and
adds locally looked-up GLSL include material for relevant questions. The index covers available
Field source, workspace and documentation corpora. Ranking uses BM25 and symbols, with vectors
when an ONNX embedder is configured. An absent index is rebuilt on demand.

The bridge passes the retrieved excerpts and the question to the selected language-model provider
for synthesis. Retrieval is local; the excerpts included in the prompt do leave the machine when
the selected provider is remote. Provider configuration and any credentials depend on the selected
provider, rather than always requiring an OpenAI key. The prompt asks for grounded answers and file
paths, but generated text is not proof: inspect the cited source.

If no index hits or GLSL context are available, the bridge returns a failure explaining that it
has no answer; it does not ask the model to answer without retrieval context. An empty or failed
provider response is also reported as a failure. `AFIELD_DOCS_SEARCH_MAX_HITS` and
`AFIELD_DOCS_SEARCH_HIT_CHARS` bound context; their defaults and allowed ranges live in the bridge.

## Ownership and behavior

- [`docs-search.html`](../../src/commonMain/resources/docs-search.html) owns the WebSocket session,
  query UI, streaming display and reconnect behavior.
- [`DocsSearchInstaller.kt`](../../src/jvmMain/kotlin/afield/ai/tools/DocsSearchInstaller.kt)
  handles the message, holds a conversation per browser session, sends phase 1 provisional and
  phase 20 terminal responses, and formats the limited Markdown subset.
- [`DocsSearchBridge.kt`](../../src/jvmMain/kotlin/afield/ai/tools/DocsSearchBridge.kt) owns local
  retrieval, prompt assembly, synthesis and provider errors.
- [`SemanticRetrievalService.kt`](../../src/jvmMain/kotlin/afield/ai/retrieval/SemanticRetrievalService.kt)
  owns the index and query semantics; [`GlslIncludeLibraryIndex`](../../src/jvmMain/kotlin/afield/ai/tools/GlslIncludeLibraryIndex.kt)
  supplies shader context.

The installer clears its retained conversations when provider settings change. It has no per-session
eviction or reset message. The formatter supports headings, paragraphs, simple bullets, emphasis,
inline code and fenced blocks with copy buttons; it is not a full Markdown or syntax-highlighting
engine. See the owning code for current details.

## Verification

`./gradlew runDocsSearchRetrievalHarness` prints ranked local hits and GLSL context without calling
a model. It is an inspection harness, not an assertion that ranking is correct. The semantic
retrieval tests cover parts of indexing and ranking. To check the panel end to end, use a configured
provider, inspect streaming and a follow-up in the same session, and check that an empty retrieval
and provider failure are shown as failures; do not infer those UI or provider results from the
retrieval harness alone.
