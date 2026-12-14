"""Short clips from public-domain films, for trying detectors without a camera.

    cv4.sample("swing")       # a Video source, looping

Each clip is a silent excerpt, re-encoded small. The films and their sources:

* ``swing``, ``machines``, ``kiki`` — *Ballet Mécanique*, Fernand Léger and Dudley Murphy, 1924
  (public domain in the US since 2020, published 1924). Source copy:
  https://archive.org/details/BalletMcanique, a 2005 edition whose page states no licence of its
  own. The excerpts are the 1924 film only: none of the edition's title cards or credits, and no
  sound (the edition's score is its own). ``swing`` is 0:30–0:44 (Katherine Murphy on a garden
  swing), ``machines`` is 2:40–2:56 (turning gears and discs), ``kiki`` is 10:25–10:40 (Kiki de
  Montparnasse).
* ``serpentine`` — *Annabelle Serpentine Dance*, W. K. L. Dickson and William Heise for Edison,
  1895, hand-tinted; 0:22–0:44. Public domain:
  https://commons.wikimedia.org/wiki/File:Serpentine_Dance_(1895)_-_yt.webm
* ``muybridge`` — Eadweard Muybridge, *Animal Locomotion* plate 187, "Woman Dancing (fancy)",
  1887, the plate's frames as a 12 fps loop. Public domain:
  https://commons.wikimedia.org/wiki/File:Eadweard_Muybridge,_Animal_Locomotion,_Woman_Dancing_(fancy),_1887,_plate_187.gif
* ``cemetery`` — *Night of the Living Dead*, George A. Romero, 1968 (public domain: published
  without a copyright notice). 3:20–6:20, the opening in the cemetery. Source copy:
  https://archive.org/details/night_of_the_living_dead_dvd, marked public domain there.
* ``newsroom`` — *His Girl Friday*, Howard Hawks, 1940 (public domain: its copyright was not
  renewed). 4:00–7:00, Hildy comes back to Walter's office. Source copy:
  https://archive.org/details/his_girl_friday_ipod, marked public domain there.
* ``charade`` — *Charade*, Stanley Donen, 1963 (public domain: released without a valid copyright
  notice). 4:20–7:20, Reggie meets Peter on the ski-lodge terrace. Source copy:
  https://archive.org/details/charade_202604, marked with the Public Domain Mark there. 480 pixels
  wide. Its shots were labelled by hand before any detector ran on it, as a held-out test.

``cemetery``, ``newsroom`` and ``charade`` are three minutes each, for :mod:`fieldcv.shots`:
a film cut into many shots and one shot in long takes.
"""

from __future__ import annotations

from pathlib import Path

from .sources import Video

_DIR = Path(__file__).resolve().parent / "samples"

SAMPLES: dict[str, str] = {
    "swing": "ballet_mecanique_swing.mp4",
    "machines": "ballet_mecanique_machines.mp4",
    "kiki": "ballet_mecanique_kiki.mp4",
    "serpentine": "annabelle_serpentine_dance.mp4",
    "muybridge": "muybridge_woman_dancing.mp4",
    "cemetery": "night_of_the_living_dead_cemetery.mp4",
    "newsroom": "his_girl_friday_newsroom.mp4",
    "charade": "charade_terrace.mp4",
}


def sample_path(name: str) -> str:
    try:
        return str(_DIR / SAMPLES[name])
    except KeyError:
        raise KeyError(f"no sample called {name!r}; there are {', '.join(SAMPLES)}") from None


def sample(name: str, loop: bool = True, **kwargs) -> Video:
    """The sample clip ``name`` as a :class:`~fieldcv.sources.Video` (looping by default)."""
    return Video(sample_path(name), loop=loop, **kwargs)
