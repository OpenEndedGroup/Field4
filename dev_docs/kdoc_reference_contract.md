# The KDoc → reference contract

The generated reference and parts of the editor's API documentation draw on the `/** … */` blocks
in `src/`; authored guides and other completion sources also exist. A KDoc that fails to *attach* to the right
declaration is published as another symbol's description, silently.

This note is the contract: what the extractor can and cannot see, what the guard enforces, and how
to write a block that will actually land where you meant.

The source-root expansion and file-count investigations below are historical. The current generator
scans all of `src/jvmMain/kotlin`, including implementation and harness files, which it marks rather
than excludes. Consult `StdlibReferenceGenerator.kt` for the current classification and inputs.

## The pipeline

```
src/**/*.kt
  └─ KDocExtractor.extractKDocs            (afield/tools/docs/index/KDocExtractor.kt)
       └─ KotlinSourceIndex.parseTopLevelDefinitions   — kdoc joined to declaration BY LINE NUMBER
            ├─ the completion documentation panel + semantic index (in-app)
            └─ StdlibReferenceGenerator    → public/docs/reference/*.md   (committed, drift-guarded)
                                           → dev_docs/kdoc_worklist.md
```

Two Gradle tasks guard it, both wired into `check`, neither needing a Field server, a GPU or a
network:

| task | fails when |
| --- | --- |
| `checkCodebaseReference` | `public/docs/reference/` is not byte-for-byte what the current KDoc produces. Fix with `./gradlew generateCodebaseReference`. |
| `checkKDocAttachment` | a KDoc block in `src/` does not attach to the declaration it sits above. Fix by moving the block (or teaching the parser). |

## How attachment actually works

`extractKDocs` is a **line scanner**, not a parser. For each block it walks *forward* from the
closing marker and asks `parseDeclaration(line)` about each line in turn:

- blank lines are skipped;
- a line beginning with `@` is read past its annotations (nested arguments and use-site targets
  like `@get:JvmName("x")` included): if a declaration follows on the same line it wins, otherwise
  the line is skipped (this is how annotations on their own line are tolerated);
- a line it cannot read is **skipped, not stopped at**;
- the first line that parses wins, and the block is attached to it;
- a second `/**` ends the walk, and the block is dropped.

The third rule is the dangerous one. A KDoc above something the parser cannot see does not merely
disappear — it **slides down onto whatever parses next**, and that symbol is then published with a
description of something else. That shipped on 2026-07-26: a `seg(...)` row on the graphics reference
page captioned with `FLine.hoverColor`'s description, because the delegated property between them
parsed as nothing.

### What `parseDeclaration` can see

After stripping modifiers (`public`, `private`, `internal`, `protected`, `open`, `final`, `abstract`,
`sealed`, `data`, `enum`, `annotation`, `value`, `inline`, `suspend`, `tailrec`, `operator`, `infix`,
`external`, `override`, `const`, `lateinit`, `companion`, `inner`, `actual`, `expect`) it recognises:

`class` · `interface` · `object` · `fun` (including `fun interface`) · `val` · `var` · `typealias` ·
`constructor`

…with a receiver and generics allowed, backticked names unwrapped, and a delegated property's `by`
clause cut before the type annotation (`var FLine.color by Delegation<Vector4f> { … }` parses).

### What it cannot see, and what happens instead

| Written above… | Result |
| --- | --- |
| a property accessor — `get() = …` / `set(v) { … }` | slides onto the next declaration. Put the block above the property. |
| an `init { }` block | slides. `init` documents nothing; use a line comment, or document the function it calls. |
| a statement inside a function body | slides onto the next declaration. Use `//`. |
| a line inside a block comment that happens to look like a declaration | attaches to the comment. (`playlist_example.kt` had a whole example's `val box1 = …` captured this way.) |
| another `/** … */` block | this block is dropped entirely. See "stacked blocks" below. |
| nothing (end of file) | dropped. |

### What the guard is *not* — its one structural blind spot

`checkKDocAttachment` proves that a block **attaches to some declaration**. It cannot prove the block
describes *that* declaration, and there is a recurring shape where those two come apart: a `//`-style
section heading gets written as `/** … */`, and a later commit inserts a declaration underneath it. The
heading is now legally attached, so the guard is silent, and the block confidently documents something
several declarations away.

Two live examples were found in `shaders.kt` on 2026-07-28, both dating to 2025-11-06:

- `private data class CompileResult(…)` — an inert two-field result holder — carried
  *"Unified compile/introspect helper that: runs the GLSL/spirv compilation for a stage; reports errors
  via box.error…"*, which describes `compileStage`.
- `private val preamblePrefixRegex = Regex(…)` — a one-line marker regex — carried
  *"Applies an Insert's preamble(s) into the target box."*

Both passed the guard. Neither published anything, because both are `private` and the reference only
walks public symbols — which is also why nobody noticed for eight months.

No automated check is proposed for this: any heuristic strong enough to catch it (does the prose's verb
match the declaration's kind?) fires on far too many legitimately-worded blocks to be worth 6768 false
positives. **The mitigation is a review habit:** when a block reads like a section heading, make it a
`//` comment so a future insertion cannot adopt it.

## Stacked blocks

Two KDoc blocks with no declaration between them means the first documents nothing. The usual causes
are a stale duplicate, a lone `@param` block that someone appended above rather than inside, and a
block that was left behind when its function moved. The guard reports all of them.

The one benign case is a **file overview**, and it has a precise shape:

```kotlin
@file:afield.CompletionCategory("Math")

package afield.stdlib

/**
 * What this file is, in one paragraph, then as much prose as it deserves.
 */
                        // ← this blank line is load-bearing
/**
 * The first declaration's own KDoc.
 */
fun interface RbfKernel { … }
```

`StdlibReferenceGenerator.fileOverview` finds the first block itself — first KDoc in the file, ending
before the first declaration, **separated from what follows by at least one blank or `//` line** —
and prints it as the section prose on the category page and as the "What it is" cell on the reference
index. `extractKDocs` drops it, which costs nothing because a file is not a symbol.

Remove that blank line and the meaning changes: the generator treats the block as the *following
declaration's* summary. If that declaration is `internal`, or a kind the reference does not emit, the
prose is published nowhere and the file's index row goes blank. `imaging_simd.kt` shipped in exactly
that state — a good essay in the source, an empty cell on the page — until a blank line was added on
2026-07-28.

Trailing block tags (`@see`, `@param`, …) are stripped from a file overview, because unlike a symbol
summary it is printed whole rather than first-paragraph-only.

## Enum constants

A KDoc on an enum constant is *unused* rather than misplaced: `parseDeclaration` does not recognise
`HANN,`, and the reference reads an enum's constants out of the class body itself
(`StdlibReferenceGenerator.enumConstantsAt`). Write them if they help a reader of the source; they
will not reach the page. The guard treats them as benign, annotated or not.

## Writing a block that lands

1. Put it **immediately above the declaration**, with nothing between except annotations
   (on their own lines or on the declaration's line — `@Volatile var x` attaches).
2. First sentence first: only the first paragraph becomes the summary on the reference page and the
   completion card. Write it as a claim about behaviour, not a restatement of the name.
3. Never write `/**` or `*/` inside a KDoc. Kotlin block comments **nest**, so an inner `/**` needs a
   matching close, and an inner `*/` ends the block early — a `"**/*.wav"` glob quoted in a comment
   broke a build on 2026-07-27. Say "the opening marker" instead.
4. If you touch KDoc or another reference input, run `./gradlew generateCodebaseReference` and
   inspect the regenerated pages. Public-page code spans are also inputs, as described below.

### The reference also depends on every public docs page

This is the part that surprises people, and it has already caused one confident misattribution. The
generated pages carry `Used in:` back-links, and those are *derived from the docs pages themselves*,
not from KDoc. `StdlibReferenceGenerator.buildEvidenceIndex` (`StdlibReferenceGenerator.kt:1559#private fun buildEvidenceIndex`)
lists **every** `public/docs/*.md` except the nine in `EVIDENCE_PAGE_BLOCKLIST`
(`StdlibReferenceGenerator.kt:625#EVIDENCE_PAGE_BLOCKLIST`), reduces each to its *code* text only — fenced blocks plus
inline code spans, with bare filename spans dropped (`codeTextOf`, `:1091`) — and links a page to
a source file when at least `MIN_EVIDENCE_HITS` = 2 (`:94`) tokens that are **uniquely owned** by
that one file (ownership built at `:1038-1040`, applied at `:1049`) match in it.

Three consequences, in increasing order of nastiness:

- **Editing a public page's code spans can change `public/docs/reference/`.** A page that starts
  naming an API starts being linked from it. That is by design.
- **The drift is not always additive.** Only `MAX_EVIDENCE_LINKS` = 3 pages are kept per source file
  (`:97`, applied by the `.take(...)` at `:915`), ranked by hit count then filename. So a new page
  with a higher count can **displace** an existing link, and `checkCodebaseReference` then reports a
  removed line on a page nobody touched.
- **Uniqueness is corpus-global.** Adding a public declaration whose *name* an already-documented
  file also defines makes that token ambiguous and it stops counting for **both**
  (`tokenOwners[it]?.size == 1`, `:906`), so links can vanish from a file you did not edit.

Practically: if you are editing a public docs page and want to leave the reference alone, keep the
edit **prose-only** — correct numbers, alt text and sentences, but do not add or remove backticks or
fenced blocks. If you change code spans, `./gradlew generateCodebaseReference` shows the resulting
reference changes locally. The landing queue regenerates the reference on the integrated tree.

Adding a page that names stdlib symbols in code spans can change the evidence index. Concurrent
branches can also change the ranked `Used in:` links because they are computed over the whole
corpus. Follow [the landing procedure](../AGENTS.md#landing-on-main): commit normally, run the
precheck, and enqueue; the lander regenerates generated artifacts against the integrated tree.
Investigate a failing reference check rather than bypassing hooks or treating the failure as
automatically expected.
5. Check your claims against the implementation. The reference is only as trustworthy as its worst
   row, and `afield.tools.testing.DocumentedBehaviourTest` exists because several of those rows were wrong
   in ways only reading the code could reveal.

## A KDoc `[Symbol]` reference, and what a *qualified* one means

Only **top-level** types get an anchor on these pages, so a nested type has none. That leaves
`[Outer.Nested]` with nothing to resolve to, and until 2026-09 `linkify` fell back to the last
segment alone — which is a false link waiting for a name collision anywhere in the corpus.

Adding the simulation roots supplied one, and it is a good illustration of how far this drift
reaches. `afield.stdlib/tuio.kt` documents `[TuioReceiver.Frame]`; `TuioReceiver.Frame` is a nested
`data class` with no anchor; `afield.four.physics/CSVReader.kt` declares a top-level `Frame` for
motion-capture samples. The moment the physics root was published, a sentence on `data.md` about a
TUIO cursor frame acquired a link into the physics page — on a page nobody had edited, from a change
in a different package, and it would have shipped had the diff not been read.

`TypeAnchors.resolveReference` is the narrowest rule that closes it: **when a reference is qualified
and this reference knows the qualifier, the match has to live in the same source file the qualifier
does**, because a nested type cannot live anywhere else. An unknown qualifier — a package name, a
JDK type — still falls back to the last segment, so `[java.nio.ByteBuffer]` behaves exactly as
before. Measured over the whole corpus at the time it landed: it changed nothing except that one
line, and `data.md` went back to byte-identical with base.

## Which page a file lands on, and the one label that is not an annotation

A generated page is a **completion category**, and a file's category is normally the
`@file:CompletionCategory("…")` it carries. `StdlibReferenceGenerator.fileCategory` reads exactly
that annotation and nothing else; a file under a source root with no annotation falls through to
`inferredCategory`, and a file that reaches `Uncategorised` is a **build failure** rather than a page
(`StdlibReferenceGenerator.kt:439#UNCATEGORISED` says why: the drift guard certifies faithfulness, not
correctness, so once an `uncategorised.md` is committed every guard goes green while the site ships a
page named after the fact that nobody categorised it).

That leaves a question with a sharp answer. Field's ten small-language packages carry **no**
`@file:CompletionCategory` at all, and the whole point of publishing them was that the reference did
not know they existed. The obvious move — annotate them — is the one move that is not available.

### Why annotating is not a documentation-only change

`@file:CompletionCategory` is not inert. Three facts compose:

| fact | site |
| --- | --- |
| one spelling, `Internal`, makes completion **drop the candidate from the popup** | `src/jvmMain/kotlin/afield/runtime/completion/KotlinCompletionSupport.kt:403#fun isHiddenCompletionCategory` |
| `KotlinSourceIndex` files **every** declaration in an annotated file under that file's label, with no visibility filter | `src/jvmMain/kotlin/afield/runtime/completion/KotlinSourceIndex.kt:766#private fun fileCompletionCategory` |
| the symbol lookup ends in a **name-only** first-wins | `src/jvmMain/kotlin/afield/runtime/completion/KotlinSourceIndex.kt:302#fun getCompletionCategoryForSymbol` |

So a `@file:` line added to publish a page can change — or delete — rows in a working programmer's
autocomplete, and can do it for a declaration in a different package that merely shares a name.
The complete JVM catalog therefore includes these files without changing their annotations.
Documentation-only classification in
`src/jvmMain/kotlin/afield/tools/docs/StdlibReferenceGenerator.kt:1054#internal fun isImplementation`
dims recognizable implementation and verification helpers while retaining their links and source
pages. It has no effect on completion visibility.

The `Simulation` page was measured the same way in 2026-09, and the numbers are worth keeping
because they say something the synth ones did not. Population: the **18** of that page's 26 files
that carry no annotation today, which is exactly what an "annotate instead" route would have had to
annotate. Counted with the real parser (`KotlinSourceIndex.scanDefinitions`, no visibility filter,
simple names) against the whole index corpus of 45618 declarations / 26468 distinct simple names:

| | count | denominator |
| --- | --- | --- |
| declarations in the 18 files | 916 | — |
| distinct names they would newly file under one label | **670** | 916 declarations |
| …also declared elsewhere in the tree | **190** | 670 names |
| …*and* appearing in real box code | **157** | 190 names |

The box-code population is 247 sources — 95 transcript yaml, 36 corpus preambles, 116 published
pages reduced to their code text. On the headline ratio this is *milder* than the synth case
(157/670 = 23% against 235/574 = 41%), and on composition it is worse: the 157 include `Box`,
`lines`, `add`, `get`, `size`, `copy`, `close`, `start`, `state`, `step`, `time`, `update`, `x`, `y`
and `z`. `Box` is the type every box has in scope and `lines` is how anything gets drawn.

One difference from the synth case is worth stating precisely rather than dramatised. `Internal`
*hides*; `Simulation` does not, so the counterfactual harm here is 157 names at risk of having a
name-only first-wins lookup answer "Simulation" for them in the popup's category header, not 235
names at risk of vanishing. Different severity, same mechanism, same conclusion — and the realised
cost of doing it by path instead is zero lines changed under any of the three roots, which `git
diff` can be asked rather than believed.

### The mechanism actually used

`CATEGORY_BY_PATH` (`src/jvmMain/kotlin/afield/tools/docs/StdlibReferenceGenerator.kt:366#private val CATEGORY_BY_PATH`)
maps a repo-relative path prefix to a page label, first match wins, and is read by the generator and
by nothing else. It is not new machinery: the `afield/visualization/` entry in it *is* the hardcoded
`if` it generalises, which has assigned a category by path since the reference shipped.

Two properties make it safe, and both are checked rather than argued:

- **A file's own annotation always wins.** The code is literally
  `fileCategory(text) ?: inferredCategory(rel)`, so the path map only ever fills in for a file that
  has no label. Nothing is ever moved out of the category its own source chose.
- **`Languages` never enters the completion vocabulary.**
  `src/jvmTest/kotlin/afield/tools/docs/LanguagesCategoryTest.kt` rebuilds the vocabulary the popup can
  see — every `CompletionCategory("…")` literal in `src/`, plus the fixed set inside
  `KotlinCompletionSupport` — and fails if `Languages` appears in it, if any file under a
  path-labelled prefix grows an annotation, if the label ever becomes a hidden category, or if a
  path-labelled category has no page blurb. It also checks that every committed reference page is
  listed in `public/zensical.yml`, because a page that is generated, committed and drift-guarded is
  still not *published* until something links to it.

**The plural in `Languages` is load-bearing.** `normalizedCompletionCategory` maps the singular
`"language"` onto `"Kotlin"`, so a rename to the tidier-looking `Language` would file the page under
an existing, unrelated category the moment anything normalised it. The test pins both directions.

### The same mechanism, used for a label that is not reference-only

`Simulation` (added 2026-09) is the second thing `CATEGORY_BY_PATH` files, and it is a weaker case
than `Languages` in one way that matters. `Languages` is a label that exists nowhere but that map.
`Simulation` is a real completion category **eight files already carry** — six in `afield.simulation.kratos`,
two in `afield.geometry.mesh.tetgen` — so the two prefixes are not inventing a label, they are extending one the
source chose to the eighteen files beside it that never got annotated.

That makes two of `LanguagesCategoryTest`'s assertions inapplicable rather than violated, and the
test says so itself: the "never enters the completion vocabulary" check `continue`s for anything
that is not `Languages`, and the "no file under a path prefix carries its own annotation" check runs
only over the prefixes filed under `Languages`. Both are right to. A file's own annotation always
wins, so a `Simulation`-annotated file under a `Simulation` prefix is not a conflict — it is the map
agreeing with the source. The three checks that *do* apply to it all pass: the label is not hidden
from completion, its prefixes are real directories inside `SOURCE_ROOTS`, and it has a page blurb.

`afield.geometry.mesh.tetgen` deliberately has **no** prefix even though it is a source root, because every file
it has annotates itself. A prefix there would label nothing today, and if a fourth file lands
unannotated the `Uncategorised` build failure telling its author to add the annotation its siblings
carry is correct advice in that package. In `afield.simulation.kratos` it would not be — two of its published
files have never had one.

### The second reference-only label: `Renderers`, and the word that could not be used

`Renderers` (added 2026-09-11, for `afield.graphics.scene.fabricated`) is the third thing `CATEGORY_BY_PATH`
files and the second that is *reference-only* in the `Languages` sense: no source file anywhere in
`src/` carries the label, and no file under the prefix carries a category annotation of any kind.
That makes it the strong case rather than the `Simulation` case — there is no existing category
being extended, so there is nothing to get wrong about which page a file "already" belongs on.

The root qualified by the argument recorded on `SOURCE_ROOTS` for `afield.simulation.physics`, with every
term larger: 35 files, 14735 lines, no annotation anywhere, and **three** prose pages written about
symbols the reference did not know existed (`fabricate_renderer.md`, `path_tracing.md`,
`afield_four_graphics.md`) where physics had one. It is worth being precise about why it appeared in
neither gap recorded above: the 26 files are files that *chose* a category and are not read, and
these 35 never chose one, so no census of annotated files could ever have found them. The predicate
that finds this kind of gap is "is this directory inside `SOURCE_ROOTS`", not "does this file carry
an annotation".

**The label's spelling is load-bearing, and for a different reason than `Languages`'.**
`normalizedCompletionCategory` maps `"rendering"` onto `"Graphics"`
(`src/jvmMain/kotlin/afield/runtime/completion/KotlinCompletionSupport.kt:488`), so a page called `Rendering` would be
filed under an existing, unrelated category the moment anything normalised it — the
`Language` → `Kotlin` trap through a different word. The same `when` branch takes `"shader"`,
`"shaders"`, `"drawing"`, `"geometry"` and `"vulkan"`, so most of the obvious names for this page
are unavailable. `"renderers"` matches no branch and titlecases to itself.
`LanguagesCategoryTest` pins `Renderers` normalising to itself and five of the near misses still
collapsing onto `Graphics`.

Two things follow that are easy to get backwards:

- **Completion already answers `Graphics` for these files, and this change does not alter that.**
  `categoryFromPath` in `KotlinCompletionSupport` (`:506`) maps any path containing `/afield/four/`
  to `Graphics`. That inference is completion's, runs on the path rather than on an annotation, and
  is untouched here. The reference and the popup therefore disagree about the label for these 23
  files, on purpose: the popup is answering "what kind of thing is this symbol" and the page is
  answering "what is this body of code". Annotating to make them agree is the move that is not
  available, for the reason the rest of this section gives.
- **The existing `Graphics` page was the other candidate and is the wrong home.** Not because the
  subject is unrelated, but on size and on promise: the kept half of the root is 9207 lines, which
  would nearly triple `graphics.md` (3582 lines, already the second largest), and the `Graphics`
  blurb describes "everything that ends up as an `FLine`, a colour or a shader", which does not
  describe a deferred renderer, a path tracer and a splat renderer.

Because two of the three `LanguagesCategoryTest` assertions that make a reference-only label safe
were written against `Languages` by name, adding a second one meant deriving their population
instead: a path-assigned category is reference-only exactly when `declaredCompletionCategories()`
does not contain it. `Renderers` joined both guards without being named in either, and a third will
too. The derivation can go vacuous in one way — a file growing
`@file:CompletionCategory("Renderers")` takes the label *out* of the reference-only set and the
checks stop applying — so both labels are asserted to be in that set first, with a message saying
to fix the annotation rather than the assertion.

### Which packages are on the Languages page, and which are not

Membership is derived, not curated: a package is there because it is on one of the two language
integration routes that `dev_docs/small_language_anatomy.md` documents — it calls
`registerMainLanguageRuntime` (Route B, the language a *box* is written in) or it registers a
browser-side editor extension with a Kotlin compiler behind it (Route A). That gives `clojure`,
`datalog`, `forth`, `ml`, `morpho`, `nano`, `python`, `rectsl`, `remotejs` and `stacksl`.

Four packages that pass that test are deliberately **not** there, and one fails it:

| package | why not |
| --- | --- |
| `petri` | labels its own files `Visualization`/`Audio`. Re-labelling would *move* symbols between completion categories, which is the change this whole design exists to avoid. |
| `solidsl` | labels its own files `Graphics`, and the `Graphics` blurb already claims "the small shading languages' host side". |
| `brief` | labels its own files `Solvers`. The closest call on the list. |
| `macros` | labels `RewriteDsl.kt` `Workspace`, and the `Function` blurb already covers user-authored rewrite patterns. |
| `graphquery` | fails the route test: a query notation over the reflective object graph, with no `BoxExecution` and no editor extension. |

The rule underneath all five rows is the same one: **a file's own label wins**, so a package that has
already chosen a category has already answered this question. Adding one to the Languages page means
editing its annotations, which means changing completion, which means it is not a documentation task.

### Choosing a page is not the same as appearing on one — 26 files, measured

The four rows above used to end "so each is already published under a category its own source chose",
and that sentence was **false**, in a way that hid a real gap for as long as it stood. A file's label
decides *which* page it belongs on. `SOURCE_ROOTS` decides *whether the file is read at all*. A file
can have answered the first question and still be invisible, and 26 of them are.

Measured 2026-09-10 over all 18 committed pages read whole, with the exact section heading the
generator emits (`## <basename> { #`) as the predicate:

| package | files | label they chose |
| --- | --- | --- |
| `afield.lang.solidsl` | 9 | `Graphics` |
| `afield.simulation.petri` | 6 | `Visualization` (5), `Audio` (1) |
| `afield.ai.inference.onnx` | 4 | `Machine learning` |
| `afield.lang.brief` | 2 | `Solvers` |
| `afield.geometry.solid.manifold` | 2 | `Graphics` |
| `afield.graphics` | 2 | `Graphics` |
| `afield.runtime.macros` | 1 | `Workspace` |

Denominator: 248 files in `src/jvmMain` carry a file-level `@file:CompletionCategory`; 219 sit inside
a source root and are published; 28 do not, of which 2 say `Internal` and are correctly absent
(`ManifoldNative.kt` and `StdlibReferenceGenerator.kt` itself), leaving these 26.

Two of them are worth naming. `Solid.kt` and `Section.kt` say `Graphics`, and `Solid` is the type
`manifold.md`, `tetgen.md`, `mesh_examples.md` and `solid_notation.md` are all written about. And the
`Graphics` blurb's claim to cover "the small shading languages' host side" is, today, a promise the
page does not keep: every `solidsl` file that phrase refers to is one of the 26.

Nothing here is fixed by the change that measured it, deliberately — six more roots is a different
diff, and the `Used in:` links are corpus-global, so it wants a night of its own. But the false
sentence is gone, and the number has a denominator now.

#### Re-measured over 19 pages — the list holds, the predicate sentence does not

Re-running that census on 2026-09-11 (same population: every `.kt` under `src/jvmMain` carrying a
file-level `@file:CompletionCategory`; same predicate: the basename appears as no
`## <basename> { #` heading on any committed page, now 19 of them) confirms the **list** exactly —
9 `solidsl`, 6 `petri`, 4 `onnx`, 2 each `brief`, `manifold` and `afield.graphics`, 1 `macros`, 26
files. Publishing `afield.graphics.scene.fabricated` changed none of it: those files sit outside
`SOURCE_ROOTS` and this root contained none of them.

Two numbers above are wrong, though, and both were wrong when written:

- **The stated predicate does not select 26. It selects 22.** The sentence says "naming a category
  that has a page", and 4 of the 26 — all of `afield.ai.inference.onnx` — name `Machine learning`, which has no
  page. They belong in the list, because a file with nowhere to appear is the gap whether or not its
  label has a page; it is the qualifier that does not belong. Counted strictly as written the answer
  is 22: `solidsl` (9), `petri` (6), `manifold` (2), `brief` (2), `afield.graphics` (2), `macros` (1).
- **Nine files say `Internal` and are absent, not two.** The two named — `ManifoldNative.kt` and
  `StdlibReferenceGenerator.kt` — are absent because they sit outside every source root. The other
  seven (`afield/stdlib/PrettyStrings.kt`, `SourceBackedBlock.kt`, `actors.kt`, `binding.kt`,
  `ceres/FfmCeresBackend.kt`, `extensions.kt`, `scratch.kt`) are *inside* `afield/stdlib` and are
  kept out by `EXCLUDE_CATEGORIES` instead. All nine are correctly absent, by two different
  mechanisms, and the difference matters to anyone auditing the list: a file absent by category is
  published by deleting one line, a file absent by root is not.

The denominators, measured the same day and reconciled: **248** files carry a file-level annotation
(unchanged). **28** sit outside every entry in `SOURCE_ROOTS`, which is exactly the 28 reported
above, so that number is solid. The other **220** sit inside a root, and of those **213** are
published while **7** are the `Internal` ones held out by `EXCLUDE_CATEGORIES`. So "219 sit inside a
source root and are published" is two measurements written as one: today they are 220 and 213, and
no single count is equal to both.

None of this moved because of `afield.graphics.scene.fabricated`, and that is the useful part. The 23 files
that root contributed carry no annotation, so they sit outside this census's population altogether
while raising the published total from 307 to 330 — which is as plainly as it can be shown that
"annotated" and "published" are independent, and why a census built on the annotation could never
have found this gap. The predicate that finds it is `SOURCE_ROOTS` membership.

### Adding a source root to the reference: historical procedure

The procedure below describes the former selective-root catalog. The current JVM source root is
already included wholesale; consult the generator before applying these steps to another source set.

Written for the language packages and generalised when `afield.simulation.physics`,
`afield.simulation.kratos`, `afield.geometry.mesh.tetgen` and `afield.graphics.scene.fabricated` went through the same seven steps.

1. Add the root to `SOURCE_ROOTS`. `SourcePageGenerator` reads the same list, so its "read the
   source" pages follow automatically — that coupling exists because the reference emits those links
   from each file's own partition and would otherwise link to pages nobody rendered.
2. Add a `CATEGORY_BY_PATH` prefix for it *only if* its files carry no annotation of their own. If
   they do, they are already on a page; leave them there.
3. **Run the label past `normalizedCompletionCategory` before writing it anywhere.** That `when`
   collapses whole families of the obvious names — `rendering`, `shader`, `drawing`, `geometry` and
   `vulkan` all become `Graphics`, `language` becomes `Kotlin`, `viz` and `plot` become
   `Visualization` — so a label that reads perfectly on the page can name a different category the
   moment anything normalises it. Add the pin to `LanguagesCategoryTest` in both directions, as
   `Languages` and `Renderers` both have.
4. Keep harnesses out via `EXCLUDE_PREFIXES` — a FIELD_TEST runner or a docs-figure generator, and
   nothing more. The bar is deliberately low otherwise: on a page about languages a lexer, a parser
   and a bytecode VM *are* the subject. Judge a file by what calls it and not by its name: in
   `afield.graphics.scene.fabricated` two files whose names end `GpuSmoke` and `Demo` are imported by
   committed operation transcripts, and excluding them would have left a reader following those
   transcripts with nowhere to look the call up.
5. `./gradlew generateCodebaseReference`, then read the diff on the pages you did not expect to
   change. Widening the corpus changes cross-file `[Symbol]` resolution and the `Used in:` evidence
   links, both of which are corpus-global. It does not always drift them — adding
   `afield.graphics.scene.fabricated`'s 459 public symbols left all 18 pre-existing pages byte-identical — but
   that is a result to check rather than to expect.
6. Add the page to `public/zensical.yml`, or `LanguagesCategoryTest` will tell you that you didn't.
7. Write the floors, never pins. `LanguagesCategoryTest` holds a published-file count, a root count
   and a page count, and all three are `>=` because several branches regenerate this corpus
   independently: a derived count can break across two branches whose file sets are *disjoint*, one
   owning the page that states the number and the other owning the code it measures, which neither
   `git merge-tree` nor a path intersection can see coming.

## If the guard fires and the parser is the problem

Sometimes the right fix is to teach `KDocExtractor.parseDeclaration` the form it cannot read — that
is how `fun interface`, delegated properties, `typealias`, `actual`/`expect` and `constructor` all
got in, each of them after a real block had slid somewhere wrong. Two rules if you do:

- `parseDeclaration` is the *definition* of attachment, so the guard calls it directly. Keep them
  agreeing; do not special-case a form in one and not the other.
- Extraction feeds the committed reference, so a parser change usually moves summaries onto symbols
  that had none. Run `./gradlew generateCodebaseReference` and read the diff — it is the evidence
  that the change did what you thought.
