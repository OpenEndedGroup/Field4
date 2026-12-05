# Lambda calculus on interaction nets

`afield.lang.lambda.LambdaTerms` parses and compiles lambda terms to interaction nets, reduces them,
and reads terms back. The current rule book in `afield.data.graph.interactionnets.kt` uses
Lambdascope levels and scope delimiters. Consult the source KDoc for its current semantics.

## Verification and limits

- `LambdaTermsSmokeTest` checks the named closed-term corpus against a separate normal-order
  substitution evaluator and exercises the rule book. A net reaction can be beta reduction,
  duplication, erasure or scope bookkeeping; it is not comparable one-for-one with a beta step.
- `LambdaPropertyOracleTest` generates typed terms and untyped duplicator cases, compares readback
  with the oracle under several schedulers, and pins its ledger in both directions. The current
  ledger records 16 marked disagreements, two scheduler disagreements and zero unmarked
  disagreements for its fixed population. These are bounded test results, not a proof for all terms.
- `Run.finished` means the net did not exhaust its reaction budget; inspect `LambdaTerms.marksOf`
  separately for readback failures. Resource budgets and the JVM stack also limit deep examples.
- The three previously reported regressions `dup-of-an-erasing-abstraction`,
  `two-applied-to-two-unwalkable` and `compose-self-apply-scope-leak` were fixed by the
  Lambdascope change and remain named in the property test.

The published walkthrough is [`interaction_nets_examples.md`](../public/docs/interaction_nets_examples.md).
`LambdaNetFigure` generates its reduction figure from the actual net; the 2026-11-21 figure shows
`(λx. x x) (λy. y)` in ten reactions. The runnable demo is in
[`agents/demos/interaction_nets_lambda/`](agents/demos/interaction_nets_lambda/).

The September 2026 labelled-fan design, counterexamples, measurements and diagnosis are historical;
they were superseded by Lambdascope in October. They remain available in Git:

```sh
git show 369df6e11bf3:dev_docs/INTERACTION_NETS_LAMBDA.md
```
