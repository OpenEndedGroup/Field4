# `provideDelegate` and the K2 REPL

*Investigated 2026-08-25. Base commit `4c235bbeb`.*
*Updated later the same day: Defect A is **FIXED** in the vendored fork — see
[Defect A, fixed](#defect-a-fixed) — and the five rungs it was masking now show Defect B. The
`by keyCamera(...)` idiom works again.*
*Updated 2026-10-04: Defect B is **FIXED** in Field's build of the Wither plugin, with Wither still
on — see [Defect B](#defect-b--local--class-member-by-providedelegate-fields-wither-wiring-fixable).
Every `provideDelegate` rung now evaluates, and its trigger turned out to be much wider than
`provideDelegate`: any call, as a statement, to a local function.*

## TL;DR

The investigation below records failures observed before both fixes; its failure tables,
blast-radius claims, and proposed workaround describe that earlier build, not current behavior.
`operator fun provideDelegate` **did not compile in Field's K2 REPL**. Consequently the box idiom
documented at `public/docs/afield_four_graphics.md:787` —

```kotlin
var kc by keyCamera(camera=camera)
```

— **did not work in a box** when this was written. Observed in a real box in a real Field, not
inferred. The box reported a compiler exception and the following line never ran.

**It works again as of the 2.4.20 fork uplift.** Defect A, the fork-side half, was root-caused and
patched; `cross-snippet-provideDelegate` — the `by keyCamera(...)` shape, provider AOT-compiled
outside the snippet — is now a *working* rung of `kotlin.repl.provide-delegate`. Since 2026-10-04
every other rung works too (Defect B), and that test asserts it.

In the original investigation, ordinary `by` delegation worked; the failing boundary included
`provideDelegate`. Defect B was subsequently found to have a wider trigger.

There were **two independent causes**, both now fixed. One was Field's (a compiler plugin on the app
classpath, fixed in that plugin on 2026-10-04); the other was in the vendored Kotlin compiler fork and
was fixed there on 2026-08-25.

## The boundary between working and failing

Measured through the real `KotlinInterface2` engine before the fixes. Every row was observed;
the failing rows now pass.

| box code | uses `provideDelegate`? | result |
|---|---|---|
| `val a = 40 + 2` | no | ✅ `42` |
| `val a: Int by lazy { 42 }` | no | ✅ `42` |
| `val a: Int by Holder()`, `Holder : ReadWriteProperty` | no | ✅ `42` |
| `var abcd: Int by Provider()` — script top level | **yes** | ❌ defect A |
| `var abcd: Int by provider()` — via factory fn, top level | **yes** | ❌ defect A |
| `var abcd: Int by Provider()` — local, inside a `fun` | **yes** | ❌ defect B |
| `class Owner { var abcd: Int by Provider() }` | **yes** | ❌ defect B |

The two delegate forms that work are the ones the compiler resolves to a `getValue` directly. The
moment a *delegate provider* is involved, the compile crashes.

## Defect A — top-level `by provideDelegate`. In the vendored fork. FIXED 2026-08-25. {#defect-a-fixed}

> **Fixed.** Root cause, and the patch, are at the end of this section. The diagnosis below — the
> stack, the isolation runs, the conclusion that it is fork-side — was all correct; only the
> "not fixable here" reading was wrong, and it was wrong about *scope* rather than about placement:
> it is not fixable from Field's Kotlin source, and it was entirely fixable in the fork we vendor.

This is the one that breaks `by keyCamera(...)`, because a box's `var kc by …` is a script
top-level property.

```
Kotlin compiler exception: org.jetbrains.kotlin.util.FileAnalysisException:
  Somewhere in file <box-uid>__code_$2.kts:
  org.jetbrains.kotlin.utils.exceptions.KotlinIllegalArgumentExceptionWithAttachments:
  Exception was thrown during transformation of class
  org.jetbrains.kotlin.fir.expressions.impl.FirFunctionCallImpl
Caused by: java.lang.IllegalStateException: IrPropertySymbolImpl is unbound. Signature: null
    at org.jetbrains.kotlin.fir.backend.Fir2IrConverter.runSourcesConversion(Fir2IrConverter.kt:633)
    at org.jetbrains.kotlin.fir.pipeline.Fir2IrPipeline.runFir2IrConversion(convertToIr.kt:193)
    at org.jetbrains.kotlin.scripting.compiler.plugin.impl.K2ReplCompilerKt.compileImpl(K2ReplCompiler.kt:377)
```

Between `K2ReplCompiler.compileImpl` and the throw there is **no `afield` frame and no
compiler-plugin frame**. It is core Fir2Ir lowering of the script property, inside the vendored
compiler.

**Isolation.** It reproduces unchanged in a configuration where nothing of Field's is in the
compile pipeline: both `-Xplugin` args suppressed (`compilerPluginArgs = []`) *and*
`implementation(files("libs/wither-plugin.jar"))` (`build.gradle.kts:943`) commented out — a run in
which the string `kyay10` appears **0 times** in the entire log. Field's snippet lowering is also
ruled out by the same run, since in it the *local* and *class-member* rungs compile and evaluate
correctly while this one still fails (reproducer: `ProvideDelegateReplSmokeTest.kt#fun main(args: Array<String>)`).

## Defect B — local / class-member `by provideDelegate`. Field's Wither wiring. Fixable.

> **Fixed 2026-10-04**, in Field's build of Wither (`~/temp/wither`, branch
> `field/kotlin-2.5.0-beta1`; the jar is `libs/wither-plugin.jar`). Wither's IR pass finds its own
> `with(...)` / `context(...)` calls by reading the `callableId` of **every call that stands as a
> statement**, and `IrFunction.callableId` throws for a function whose parent is neither a package
> nor a class with a `ClassId`: a local function, or a member of a local or anonymous class. The pass
> now checks the callee's name and parent first; for every call where the old check did not throw,
> the new check gives the same answer.
>
> That explains the table below. The anonymous `ReadWriteProperty`'s `setValue` body, `v = value`,
> is a call to the setter of `v`, a member of an anonymous class, standing as a statement.
> `ReadOnlyProperty` has no `setValue`, so its rungs never wrote a property and never tripped it; an
> anonymous `ReadOnlyProperty` whose `getValue` assigns its own `var` failed the same way
> (`ReplSnippetDeclarationsSmokeTest` case LF9, measured against the old jar). The far commoner
> trigger in box code is a local function called for its effect — `run { fun bump() { … }; bump() }`
> — reported as found by the in-box agent on 2026-10-04 and in a 2026-09-16 note; cases LF1–LF9 and
> the backdoor-box test `kotlin.repl-local-fun-statements.box` cover those. A local function whose
> call is the *value* of its block (`run { fun f() = 1; f() }`) never failed, because that call is
> a `return`, not a statement.
>
> What follows is the investigation as it stood before the fix.

```
org.jetbrains.kotlin.fir.pipeline.IrGenerationExtensionException:
  org.jetbrains.kotlin.ir.declarations.impl.IrFunctionImpl@… has no callableId
    at org.jetbrains.kotlin.fir.pipeline.Fir2IrPipeline.applyIrGenerationExtensions(convertToIr.kt:579)
    at io.github.kyay10.wither.ir.WitherReceiverTransformer.visitStatementContainer(WitherIrGenerationExtension.kt:55)
    at io.github.kyay10.wither.ir.WitherReceiverTransformer.visitBlockBody(WitherIrGenerationExtension.kt:71)
    at io.github.kyay10.wither.ir.WitherIrGenerationExtension.generate(WitherIrGenerationExtension.kt:30)
```

**Correction, and how it was found.** My first write-up of this said Wither "chokes on the synthetic
accessor that a *local* delegated property generates". That was a plausible-sounding mechanism and
it was **wrong**; I only caught it because the committed smoke's prior-snippet guard fired, showing
that `PROVIDER_DECL` fails to compile *on its own*, never using `by` at all.

The trigger is **an anonymous object implementing `kotlin.properties.ReadWriteProperty` created
inside a function body**. It has nothing to do with `provideDelegate`, delegation, or local-ness —
the idiomatic `provideDelegate` body just happens to be exactly that shape.

Falsified along the way, each by a measured rung, so no-one repeats them:

| hypothesis | verdict |
|---|---|
| anonymous objects in a function body, generally | ❌ 7 rungs pass (expression body, block body, top level, in a lambda, in a member fun, named-class control, SAM control) |
| a *property* declared inside the anonymous object | ❌ 6 rungs pass (`var`, `val`, top level, capturing a local, no-property control, named-class control) |
| the enclosing function being `operator fun` | ❌ passes (anon object inside `operator fun invoke`) |
| implementing an interface with `operator` members | ❌ passes (snippet-declared `interface Op { operator fun getValue(...) }`) |
| a captured local in the object's initialiser | ❌ fails with *and* without the capture |
| the function being named `provideDelegate` | ❌ fails with an ordinary function name too |
| any *precompiled* interface | ❌ `Runnable`, `Comparator`, `Iterator`, `CharSequence` all pass — **and so does `ReadOnlyProperty`** |

`ReadWriteProperty` is the **only** interface of those tested that fails. The remaining difference
between it and `ReadOnlyProperty` is the `setValue` half, i.e. the mutable accessor pair — but I did
**not** get to a rung that discriminates "the `ReadWriteProperty` type specifically" from "any
two-member get/set shape", so *why* Wither singles it out is **still open**. I am flagging that
rather than inventing a fourth mechanism to sound finished.

**Blast radius of defect B, restated:** any box code that creates an anonymous `ReadWriteProperty`
inside a function — which is the canonical "custom delegate" idiom from the Kotlin documentation —
fails to compile, whether or not `provideDelegate` or `by` is anywhere in sight. Named-class
delegates are unaffected, and that is also the workaround.

**Counterfactual, measured.** With the single line `build.gradle.kts:943` commented out, the local
rung returns **`4`** and the class-member rung returns **`4`** — and `4` is the meaningful value,
not merely the absence of an error, because the test delegate yields `property.name.length` and the
property is named `abcd`. So the delegate genuinely ran.

### How Wither actually reaches the compiler — the comment in the build file is wrong

`build.gradle.kts:940-941` says the plugin jar "is located on java.class.path at runtime and passed
to the REPL compiler via `-Xplugin`". That is **not the operative mechanism.** With both `-Xplugin`
arguments suppressed so that `KotlinInterface2.compilerPluginArgs == []`, the run still produced 10
`io.github.kyay10.wither…` frames. `libs/wither-plugin.jar` is an `implementation` dependency, and
it ships

```
META-INF/services/org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
  -> io.github.kyay10.wither.WitherPluginComponentRegistrar
```

so the embedded compiler discovers it by **ServiceLoader**, whether or not `-Xplugin` is passed.

This has a practical consequence worth recording: **there is no runtime flag that can disable
Wither.** I wrote a `-Dafield.witherPlugin=false` gate mirroring the existing
`-Dafield.dataframePlugin=false`, measured it, found it removed the `-Xplugin` argument and changed
nothing, and **withdrew it** rather than ship a false affordance. Disabling Wither requires a
build-graph change.

## Ruled out, each with the run that ruled it out

Every row below was established by running the matrix, not by reasoning about it (reproducer: `ProvideDelegateReplSmokeTest.kt#fun main(args: Array<String>)`).
The column is labelled *eliminated by* rather than *ruled out by* because a table header is a
label and cannot carry its own evidence — see `dev_docs/impossibility_claims.md`.

| candidate | eliminated by |
|---|---|
| DataFrame compiler plugin | Run with `-Dafield.dataframePlugin=false`, logging `compilerPluginArgs = [-Xplugin=…/wither-plugin.jar]`. Both defects reproduced identically. |
| `-Xplugin` as Wither's load route | Run with `compilerPluginArgs = []` still showed 10 `kyay10` frames. Falsified; ServiceLoader is the route. |
| Field's snippet lowering / `KotlinInterface2` | Wither jar off the classpath: local + class-member rungs **pass**. And defect A's stack has no `afield` frame after `K2ReplCompiler.compileImpl`. |
| Wither as the cause of defect A | Same wither-off-classpath run: `kyay10` count 0 in the whole log, defect A unchanged. |
| Disk/ENOSPC masquerading as the defect | The three non-`provideDelegate` control rungs returned exactly `42` in *every* run; the two signatures are stable and syntax-correlated; reproduced in two separate processes. |

## Blast radius — structurally, not by a count

A bare count would be misleading here, so the structural statement:

The crash is triggered by **applying `by` to any expression whose type declares
`operator fun provideDelegate`**. That is not a fixed list, because box code can declare its own
provider — so the radius is *unbounded from Field's side* and includes user code.

Within Field's own published API the enumeration is complete and small. `operator fun
provideDelegate` is declared by exactly two production types:

- `KeyCameraDelegateProvider` — `src/jvmMain/kotlin/afield/graphics/vulkan/util/KeyCamera.kt:331`
- `OrbitControlsDelegateProvider` — `src/jvmMain/kotlin/afield/graphics/vulkan/util/OrbitControls.kt:306`

Each is reachable through exactly one factory, and I checked explicitly for the wrapper trap that
has bitten this project before — there is **no** `inline`, `reified`, or `typealias` wrapper around
either (`grep -rn "keyCamera\|orbitControls" src/ | grep -i "inline\|reified\|typealias"` is empty):

- `fun keyCamera(...): KeyCameraDelegateProvider` — `KeyCamera.kt:350`
- `fun orbitControls(...): OrbitControlsDelegateProvider` — `OrbitControls.kt:329`

Both exist *solely* to support the `by` idiom. Since that idiom is what crashes, **both delegate
providers are currently dead API** — there is no working way to reach them.

Note also that `val cam by KeyCamera(...)` — the spelling one might guess — was never the idiom and
never worked: `KeyCamera` itself declares no `getValue`/`provideDelegate`, so that spelling is an
ordinary "missing `getValue`" resolution error, not this crash.

## The workaround, verified in a real box

Construct the object directly and skip the delegate. Observed output:
`REACHED-RUNTIME workaround kc=KeyCamera name=kc_workaround`.

```kotlin
val camera = Camera()
val kc = KeyCamera(camera = camera, name = "kc_workaround")   // renderer comes from context
```

The one behaviour you give up is the automatic naming: the delegate provider names the instance
`property.name + "__" + box.id`, so when writing it by hand pick a name that is unique per box —
otherwise two boxes sharing a name will collide in the renderer's registry.

**Since 2026-08-25 this workaround is no longer forced** — Defect A is fixed and
`var kc by keyCamera(...)` compiles again. The five published sites this branch rewrote were left on
the explicit form rather than reverted: it is correct, it is *more* explicit about the instance name,
and re-editing published box code means re-capturing the pages. Reverting them is a free choice now,
not a repair. What you must NOT do is write `var kc = keyCamera(...)` — assigning the provider
without `by` compiles and silently does nothing, which is the second of the two bugs those five sites
turned out to have.

The same applies to `orbitControls()`: use
`OrbitControls(camera = camera, mouseEvents = MouseEvents(renderer, name = "…__mouse__"), name = "…")`.

## The refusal, and its resolution

**As written:** *"Defect A is not fixable from Field's own source. Fixing it means changing Fir2Ir's
handling of a script-level delegated property in the vendored compiler fork, and building that fork
was explicitly out of scope tonight (disk). I did not attempt a partial patch."*

That refusal was right to decline a blind patch, and its prediction of where the fix would have to
go was exactly right: Fir2Ir's handling of a script-level delegated property, in the fork.

**Resolved 2026-08-25**, in the same session that uplifted the fork to 2.4.20-RC2 (so the fork was
being built anyway, which is what changed the cost). The root cause is one step below where the
stack trace stops:

A REPL-level delegated property is resolved through a **disposable FIR copy** of itself
(`replSnippetDelegatedPropertyCopies` — upstream needs the copy because the Analysis API forbids
resolving a sibling member mid-resolution), and the resolved delegate expression is then installed
into the real property. With `provideDelegate` that expression carries a `::x` callable reference
**resolved against the copy**, and the copy is not a member of the snippet class, so it never gets
IR — hence `IrPropertySymbolImpl is unbound`. The patch records the original on the copy and maps
back to it in `Fir2IrDeclarationStorage.prepareProperty`, beside the synthetic-property
canonicalisation already there. Upstream has no REPL test for `provideDelegate` at all, which is why
this survived; the one `provideDelegate` codegen test is a *script* test on a class member.

Consequences worth knowing, because they were measured, not predicted:

- `cross-snippet-provideDelegate` moved from failing to working. That is the `by keyCamera(...)`
  shape, so the documented idiom compiles again.
- The five rungs previously characterized as Defect A now fail with **Defect B**. They all embed
  `PROVIDER_DECL`, whose anonymous `ReadWriteProperty` trips B on its own; A was simply failing
  first. This document already predicted that coupling — see the note on `NAMED_PROVIDER_DECL` —
  and it is why the cross-snippet rung had to use the named provider.
- Defect B is therefore now the *whole* of what remains, and the recommendation below stands
  unchanged.

**Superseded 2026-10-04:** Defect B is fixed in Wither itself, with Wither still on, so the tradeoff
below no longer arises. The observation that Wither cannot be turned off at runtime still holds.
The two paragraphs below also assume `kotlin.wither-plugin.smoke` was green. It was not: it was red,
and registered as an accepted failure, from 2026-08-25 until 2026-10-04. The cause was Wither's IR
pass never matching its own `with(...)` call. The callee sits under the file facade class `WithKt`,
not the package, so the `<with holder>` error call reached codegen. Wither face220 fixed that, and
the smoke is green; the details are in the `WitherSmokeTest` KDoc.

**Defect B is fixable, but the fix is a product decision I did not take unilaterally.** Removing
`implementation(files("libs/wither-plugin.jar"))` from `build.gradle.kts:943` demonstrably fixes it,
but it would disable the deliberate Wither experiment (`build.gradle.kts:937` labels it
`EXPERIMENT`) and would turn `kotlin.wither-plugin.smoke` red. The tradeoff — an experiment that is
on by default versus a documented idiom that is broken — belongs to a human.

**Recommendation:** make Wither opt-*in*. Move `libs/wither-plugin.jar` off the app classpath and
pass it only via `-Xplugin`, exactly as `libs/dataframe-plugin.jar` is already handled and
documented in `KotlinInterface2.compilerPluginArgs`. That makes a `-Dafield.witherPlugin=false`
gate actually work, and it keeps `WitherSmokeTest` green by leaving the default on. I did not land
this because it needs its own verification pass (does Wither still function via `-Xplugin` alone,
given `wither-annotations.jar` stays on the classpath?), and tonight's disk budget did not allow
adding a second behaviour change on top of the deliverable. *(The claim that it would work via
`-Xplugin` alone is a **conjecture, 2026-08-25** — untested.)*

## Reproducers

Committed. Until 2026-10-04 the jvm-main smoke characterized the broken behaviour; since both
defects are fixed it asserts that every rung evaluates:

```
python3 tools/run_field_tests.py --refresh-catalog --id kotlin.repl.provide-delegate
```

`src/jvmMain/kotlin/afield/examples/ProvideDelegateReplSmokeTest.kt` asserts its own premise first
(the three non-`provideDelegate` rungs must each return exactly `42`, so a wholly broken REPL fails
loudly instead of making the crash assertions vacuous), pins each failure to *its own* signature so
a different crash cannot satisfy it, and keeps a bidirectional ledger over the rung sets.

It was designed to go red when either defect was fixed, and it did, twice: on 2026-08-25 for
Defect A and on 2026-10-04 for Defect B, when its nine failing rungs moved to the working ledger.

Its teeth were verified by counterfactual: with `build.gradle.kts:943` commented out, the smoke
fails with
`rung 'local-provideDelegate' now EVALUATES (got res0: kotlin.Int = 42)` — so it is not inert.

### The box-level reproducer, and the catalog test for it

The production-path reproducer below is not a `FIELD_TEST`. On 2026-08-25 this section doubted that a green
box-level test for a box that is *supposed* to fail was expressible. That doubt is withdrawn: it
is, through `expect.allowExecutionErrors`.

The 2026-08-25 attempt (`runner: backdoor-box`,
`expect.outputContains: ["IrPropertySymbolImpl is unbound"]`, no flag) reported

```
[1/2] FAIL dev-docs.provide-delegate.box-repro (4102 ms)
  run @last … line 16: Kotlin compiler exception: … IrPropertySymbolImpl is unbound. Signature: null
```

It reproduced the defect and failed anyway, because
`tools/run_field_tests.py:1731#def collect_execution_problems` turns any `output` / `peer-output` event
with `kind=error` into a test failure. `evaluate_expectations` now calls it only when
`allowExecutionErrors` is absent, and the flag also appends `--no-fail-on-error` to the generated
`run` (`tools/verification_runtime.py:57#def waive_execution_verdict`), because a box that fails to
compile makes `run` itself not-ok and `field_backdoor.py` stops at the first not-ok command. The
flag is documented in `dev_docs/agents/FIELD_BACKDOOR.md`. Waiving the verdict keeps the evidence:
`data.errors` is still filled in. On 2026-09-18 a scratch `backdoor-box` annotation over the snippet
below, with `allowExecutionErrors: true` and `outputContains: ["has no callableId"]` (Defect B's
signature at the time), passed. Both defects are fixed now, so the snippet runs and there is no
failure left for such a test to pin.

Two details of the old account were also wrong:

- **The ordering.** `outputContains` and the execution problems are both appended to one `failures`
  list in `evaluate_expectations`, so neither is consulted "before" the other. An un-waived error
  event fails the test whatever `outputContains` says.
- **`outputContains` / `outputNotContains` match a rendering of *every* event, not just printed
  output.** A `run` command's events include the `set-string` that carries the box's own `code`. A
  version of the scratch test with `outputNotContains: ["REACHED-RUNTIME"]` failed with
  `output unexpectedly contained: REACHED-RUNTIME` against a box that had not run a line: the string
  was in its source. To assert that a box printed nothing, use a check that separates printed output
  from source.

What still holds: `dev_docs/testing/expected_test_failures.json` does not cover catalog tests,
because `tools/check_expected_test_failures.py` reads **Gradle JUnit XML**. The catalog's register,
`dev_docs/testing/expected_smoke_failures.json`, is for a FIELD_TEST expected to fail *as a test*,
which a test that passes because its box failed is not.

Run it by hand (this is the exact invocation I used, and its output is quoted under Defect A):

```
python3 tools/field_backdoor.py --scratch --port 9482 \
  --command "new-box --name repro --x 0 --y 0 --w 200 --h 60 --timeout 300" \
  --command "run @last --property code --file /tmp/repro.kt --timeout 300" \
  --command "output @last"
```

`/tmp/repro.kt`:

```kotlin
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class Provider {
    operator fun provideDelegate(thisRef: Any?, property: KProperty<*>): ReadWriteProperty<Any?, Int> {
        return object : ReadWriteProperty<Any?, Int> {
            private var v = property.name.length
            override fun getValue(thisRef: Any?, property: KProperty<*>): Int = v
            override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) { v = value }
        }
    }
}

// Top-level delegated property — the same shape as `var kc by keyCamera(...)`.
var abcd: Int by Provider()
println("REACHED-RUNTIME abcd=" + abcd)
```

## Demo document

The historical `provide_delegate_defect` document was archived with the retired example store
in October 2026. Its original manual procedure was to run its
three boxes top to bottom. They show, side by side, the broken idiom, the working control, and the
workaround. The document predates both fixes: box 1 now compiles and runs, so its comments are stale.
