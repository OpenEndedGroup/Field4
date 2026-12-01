# AI4's kept Datalog session (2026-12-01)

`DatalogSessionRequest` (`src/jvmMain/kotlin/afield/ai/tools/DatalogSessionTools.kt`) gives AI4 one
tool with ops assert/retract/query/why/relations/reset. It is built on the existing engine
(`afield.data.query.datalog`). The only engine additions are `Datalog.retract` and `DlRelation.remove`.
Document facts come from `addBoxGraph` plus `ran`/`error` (from `ExecutionReports`). They are
re-read on the owner thread every call. Kept rules and facts are keyed by document filename and
the focused box. "Current" means recomputed per call, not incrementally maintained.

Source: arXiv:2611.29709 (Carneiro Alves de Lima, Cabral Pinheiro).

## Experiment

`.nightly-tmp/exp400.sh <on|off> <rep> <N> <cut>` drove four follow-up questions through
`field_backdoor.py agent-task --follow-up ...`. The withheld arm adds `--withhold DatalogSessionRequest`.
The model was openai gpt-6.1-sol. The table is in `public/docs/datalog.md#a-session-ai4-keeps`.

- From 9 to 400 boxes, the session arm took about 1.3 to 2x the input tokens of the withheld arm.
  The withheld arm used ListBoxes, plus a JavaScript tool program from 60 boxes on.
- At 1000 boxes the session arm used 254k and 209k input tokens, against 701k and 238k withheld.
  It was cheaper in both pairs, but the clear gap was in one pair only.
- No clear crossover was seen. The tool was made DEFERRED.
- Every answer was graded against ground truth computed in Python from the setup, and all were correct.

Large documents use CreateTextNoteRequest frames for most boxes, because each code box starts a K2
REPL and about 250 of them exhausted the 8 GB heap.

## The b16 "not failed" (fixed)

`agent-task`'s scripted setup ran with `maxToolRounds = 64`, so a 64-plus-step setup silently
dropped its tail. RunBox b16 was step 65. The ran/error facts were correct. The cap is now one
round per step (`AgentTask.kt`), and `DatalogSessionToolsTest.ranAndErrorComeFromEachBoxsLastRun`
covers the facts.
