# Lambda reduction as sound: verification

[`chain_lambda_sound.md`](../public/docs/chain_lambda_sound.md) maps the reactions in a lambda-term
reduction to a rhythm. `LambdaSoundDocs` records `Reducer.reduceDetailed` reactions, condenses the
beta mask into pattern notation, and renders audio through `patRenderStereo`. Run the owning smoke:

```sh
uv run --project . --group backdoor python tools/run_field_tests.py --id synth.lambda.sound
```

The two scheduler examples use the same term and compare different beta rhythms. Their length,
peak and RMS alone cannot distinguish the rhythms; the smoke requires their waveform correlation to
be below 0.5. Event kinds include scope bookkeeping introduced by Lambdascope. The test also
compares named probes with the normal-order evaluator; its current `DISAGREEING_PROBES` set is
empty. These assertions concern the named cases and do not prove general confluence or correctness.
See [the interaction-net note](INTERACTION_NETS_LAMBDA.md) for the broader property-test limits.

The original 2026-09-20 measurements used an older labelled-fan rule book: its counts, four-event
vocabulary, and three wrong probe results no longer describe the current implementation. The full
method and original evidence remain available in Git:

```sh
git show 369df6e11bf3:dev_docs/CHAIN_LAMBDA_SOUND_MEASUREMENTS.md
```
