# The hand-built transformer: numbers, checks and traps

Notes behind [A language model built by hand](../public/docs/explainer_transformer.md) and its document,
`dev_docs/agents/transcripts/explainer_transformer.yaml`. The idea and the four tricks are from Geby Jaff,
[A Language Model Built by Hand](https://www.vals.ai/research/hand-built-language-model), Vals AI, 21 December 2026. Nothing is copied
from it but the number 2^124.

## Where things are

- `hand_transformer` (shared declarations): `Wire`, `Weights`, `Lane`, `Head`, `Neurons`, `Transformer`. A matrix is the list of its non-zero
  numbers. Everything is a `Float`; the eraser depends on that.
- `hand_circuits` (shared declarations): `Circuits.copying`, `counting`, `erasing`, `adding`. The figures ask these for a model and run
  it, so a number changed there changes every figure.
- `hand_checks`: each circuit against an answer worked out another way. Throws at the first miss.

## The one trick used three times

A score has to be a product of something the asker knows and something the answerer knows, summed. −(a − b)² is not, but
2ab − b² is, and it differs from the square only by a² which is the same for every b, so softmax drops it. Look-back uses it over
places, the count's unembedding over 1/m, and the adder's unembedding over remainders.

## Measured (December 2026, `hand_checks`, seed 7)

| Circuit | Numbers written | Checked |
| --- | --- | --- |
| Copy | 663 | 14,357 bets on 300 made-up pages, against a search through the text |
| Count | 166 | all 65 lengths, 0 to 64, each with a chance over 0.999 |
| Erase | | 2,000 random numbers and powers 2^11 to 2^127, against rounding to the last place |
| Add | 11,036 | 500 random sums, each with a chance over 0.999 |

Default line (63 letters): 282 bits with no bet, 260 with a bet of 10, 277 with 16. *ozravell* costs 41.4 bits, then 3.8. Matching one
letter costs 473 for the line; matching three, 261, with 12.7 for the second *ozravell*. Look-back sharpness 1 is not enough: the second *ozravell* is back at 41.4.

37.625 through a power of two: 2^12 gives 37.625, 2^26 gives 40, 2^28 gives 32, 2^29 gives 64, 2^30 and above 0.

## Traps

- The last three letters may stand in two places before. The shares then split and the best bet can go to either, so the check asks
  for the right letter only when one place scores best.
- The count stops at 64 only because no line was written for 65. The same formula in 32-bit floats still counts every length up to 400
  correctly, the longest tried.
- With one dial of the adder, each fitting answer has a chance of 1/77. Count the answers that fit relative to the best chance, not against
  a fixed threshold.
- A figure that redraws only when something changed has to compare what it drew with an immutable snapshot. Callbacks run on another
  thread than the loop, so `hand_copy` and `hand_count` build a `Page` and swap it in.
- A text field reports a finished edit. A figure that follows typing asks for `text("…", everyKey = true)`.
