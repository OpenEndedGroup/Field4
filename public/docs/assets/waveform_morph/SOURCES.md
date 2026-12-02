# Waveform morph study inputs

The instrument recordings come from [Versilian Studios' VSCO 2 Community Edition](https://versilian-studios.com/vsco-community/), released under [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/). The original files are in [VSCO-2-CE at 4403009](https://github.com/sgossner/VSCO-2-CE/tree/440300901dfe9275fd84e0b7763af1f8443ae62e).

| Excerpt | Original path |
| --- | --- |
| [Flute](flute-source.wav) | `Woodwinds/Flute/expvib/LDFlute_expvib_C4_v1_1.wav` |
| [Cello section](cello-source.wav) | `Strings/Cello Section/susvib/susvib_D4_v1_1.wav` |
| [Trumpet](trumpet-source.wav) | `Brass/Trumpet/sus/Sum_SHTrumpet_sus_D4_v1_rr1.wav` |
| [Clarinet](clarinet-source.wav) | `Woodwinds/Clarinet/susLong/DCClar_susLong_D4_v2_rr1_sum.wav` |

Each excerpt starts at the beginning of its recording. They were mixed down to mono and
resampled to 22,050 Hz PCM16 with FFmpeg. The flute excerpt is 4.4 seconds, the others
2.6 seconds. Each has a 50 ms fade at the end.

The sung vowels use Field's `LpcDocs.vowelVoice` formant graph with a glottal pitch of 174.614 Hz.
The piano recordings use Field's physical piano model. The synthetic recovery, topology
and octave studies generate their own cycles.
