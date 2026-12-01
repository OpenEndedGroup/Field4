# AI4's kept Datalog session (2026-12-01)

`DatalogSessionRequest` (`src/jvmMain/kotlin/afield/ai/tools/DatalogSessionTools.kt`) gives AI4 one
tool with ops assert/retract/query/why/relations/reset. It is built on the existing engine
(`afield.data.query.datalog`). The only engine additions are `Datalog.retract` and `DlRelation.remove`.
Document facts come from `addBoxGraph` plus `ran`/`error` (from `ExecutionReports`). They are
re-read on the owner thread every call. Kept rules and facts are keyed by document filename and
the focused box. "Current" means recomputed per call, not incrementally maintained.

Source: arXiv:2611.29709 (Carneiro Alves de Lima, Cabral Pinheiro).

## Experiment

`.nightly-tmp/exp.sh` drove four follow-up questions through
`field_backdoor.py agent-task --follow-up ...`. The withheld arm adds the new `--withhold
DatalogSessionRequest`. Model: openai gpt-6.1-sol. Results are in `public/docs/datalog.md#a-session-ai4-keeps`.
In summary, the session arm used about 2x the rounds and input tokens of the withheld arm, at
about the same output tokens, on 9- and 60-box documents. The withheld arm answered from a single
`ListBoxesRequest`. Reuse was 12 of 16 later queries naming a kept relation. Answers were identical.

The next thing to try is a document too large for ListBoxes to fit in context (hundreds of boxes
with properties), or making the tool DEFERRED until that size.

The 60-box setup made b16 `error("boom")`, yet both arms reported it as not failed. This was not
investigated (it could be a setup RunBox or ExecutionReports detail).
