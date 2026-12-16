# CutTex on the image plane

`src/jvmMain/kotlin/afield/media/image/imaging_cuttex.kt`; user docs in
`public/docs/imaging_examples.md` ("Sharp pictures from a few hundred kernels"); demo
`dev_docs/agents/transcripts/imaging_cuttex.yaml`; measurements in
`src/jvmTest/kotlin/afield/media/image/CutTexTest.kt`.

After CutTex (arXiv:2612.07945, CC BY 4.0), built from the paper's description. Its code
(GitHub lhyfst/CutTex) was not read: its license was unchecked when this was written.

## Model

Kernel `i`: centre, log-scales, rotation, RGB, virtual height `h`, cut normal angle `phi`, offset
`o`. Weight `w = exp(-q/2) * sigmoid((n.d + o)/tau) * exp(h)`; picture `sum(w c)/(sum(w) + 1e-6)`.
Footprint cut off at `q > 18`. `tau` anneals geometrically from 1.5 px to 0.25 px over the fit.
Adam with per-parameter steps (pixels for positions and offsets, radians for angles), log-scales
clamped to `[0.3 px, 4 * grid spacing]`. The gradient is analytic, and `CutTexTest` checks it
against central differences (worst relative error under 1e-4).

This is our formulation, not necessarily the paper's equations: the normalized blend and the
`exp(h)` priority are the simplest reading of "higher kernels hide lower ones".

## Measurements (64x64 test card, N = 128, 600 steps, seed 1)

| variant | PSNR | edge-band PSNR |
| --- | --- | --- |
| no cuts (HKTex-like), lr 0.25 | 24.81 dB | 20.41 dB |
| no cuts, 1800 steps | 23.61 dB | 19.14 dB |
| cuts, lr 0.25 (default) | 37.65 dB | 33.38 dB |
| cuts + learned heights | 33.85 dB | 33.92 dB |

Edge band = pixels within 1 px of a reference pixel whose luma gradient is over a quarter of the
maximum. Step-size sweep (1, 0.5, 0.25, 0.1): 0.25 was best for both variants.

## Traps

- At step size 1 the no-cut fit diverges after ~200 steps (loss rises from 0.0034 to 0.017), which
  made the first comparison flatter cuts by 8 dB. Compare variants each at its best step size.
- A first edge metric (mean gradient magnitude on reference edges) scored the no-cut fit above
  1.0: collapsed kernels leave black holes whose steep gradients count as "sharp". Edge-band
  PSNR does not have that failure.
- No-cut fits leave small black holes at shape corners, where every kernel shrank away and the
  normalized blend divides by almost nothing. A background term would hide them; it is not there.
- Learned heights did not help on this card. Possibly a step-size or initialization issue; not
  investigated further.

## Not done

The mesh-surface version (heat-kernel footprints on a mesh, which is the paper's actual setting)
was not attempted.
