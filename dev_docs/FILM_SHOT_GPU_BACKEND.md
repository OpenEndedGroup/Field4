# Film shot naming: the GPU backend, measured

Round 4 of the film-shot work (branch `nightly/2026-12-14/3-film-shot-language`), run on a0
(Linux, RTX 4090). The question: do stronger detectors (YOLO, SAM 3, CLIP) name shots better than
the CPU rules on MediaPipe pose? Short answer: they find every figure, but they do not size shots
better. The size rules are the limit, not the detector, and CLIP zero-shot is far worse than the rules.

## What ships

- `cv-gpu` dependency group (`pyproject.toml`): torch, torchvision, ultralytics, open-clip-torch.
  Install with `uv sync --inexact --group cv --group cv-gpu`. Optional. The Mac never needs it.
- `python/fieldcv/gpu.py`:
  - `available()`: true when torch sees CUDA and ultralytics is installed.
  - `shot_people(path, shots, full_res=None)`: the winning combination. It runs the MediaPipe path
    unchanged; where MediaPipe finds no figure, YOLO finds the person and MediaPipe pose runs on a
    crop around them, with YOLO's own keypoints as the last resort.
  - `detector_people(...)`: the pure detector variants (`pose="yolo"` or `"crop"`, `masks=True`
    for SAM 3), kept so the comparison can be rerun.
  - `clip_names(image)`: zero-shot CLIP ViT-B/32 size and angle.
- `film_shot_classifier.yaml`: the Python box uses `cv4.gpu.shot_people` when `cv4.gpu.available()`.
  A new `label shots` Kotlin box shows each shot's frame with a button per size and per angle, and
  saves every click to `python/fieldcv/samples/shot_labels_mine.json`.
- `python/fieldcv/samples/shot_labels.json`: the answer key used below, written out from round 3
  (it used to exist only in temporary files). One labeller, a Claude agent. Nobody has checked it.
- `find_shots` threshold 0.3 → 0.25. One cut in *His Girl Friday* scores 0.306 with OpenCV 5.0
  (the Mac) and 0.292 with OpenCV 5.1 (a0), so the two machines found 9 and 8 shots. Every threshold
  from 0.22 to 0.27 finds the same shots on both machines.

## Models, weights, licences

| component | weights | size | licence |
| --- | --- | --- | --- |
| ultralytics 8.4.238 | `yolo11x-pose.pt` (`FIELDCV_YOLO_POSE`) | 113 MB | AGPL-3.0, the same licence as Field |
| SAM 3 (Meta) | `sam3.pt`, already in a0's HF cache (`facebook/sam3`, gated) | 3.3 GB | SAM License |
| CLIP ViT-B/32 (open_clip) | `laion2b_s34b_b79k`, already cached | 578 MB | MIT code, weights from LAION |

SAM 3.1 exists: Meta released "SAM 3.1 Object Multiplex" on 2026-03-27 as `facebook/sam3.1`
(`sam3.1_multiplex.pt`, also gated). ultralytics accepts it for image prediction. It was not used.
Its download would be about another 3.5 GB on a disk with 6–7 GB free, and SAM 3 already gave
almost nothing here (below).

## Footage

The shots are the indices `find_shots` gives on the bundled samples (360 px, 360 px, 480 px). The
detectors read the same frame numbers from larger copies. They line up exactly: the copies give the
same cuts, every one within a frame.

- *Night of the Living Dead*: `Night.mp4`, 640×480, archive.org/details/night_of_the_living_dead_dvd.
- *His Girl Friday*: `his_girl_friday.mp4`, 640×480, archive.org/details/his_girl_friday_ipod.
- *Charade*: `Charade.ia.mp4`, 888×480, archive.org/details/charade_202604 (Public Domain Mark). The
  item also has a 3840×2076 master (38.6 GB). Seeking a 3-minute range over HTTP fetched 660 frames
  in 10 minutes, so it was dropped.

These copies stay in `.nightly-tmp/hires` on a0 and are not committed.

## Results

Size and figure-found are counted over every shot; angle over the shots that have a figure, with
"none" meaning the method declined to say. Tuning set: the 31 cemetery and newsroom shots, which
the rules were built on. Held out: the 50 *Charade* shots, which nothing was tuned on. The
combinations were chosen on the tuning set only.

| backend | size, tuning | size, Charade | figure found, tuning | figure found, Charade | angle, tuning | angle, Charade |
| --- | --- | --- | --- | --- | --- | --- |
| rules + MediaPipe, 360–480 px (round 3, Mac) | 20/31 | 41/50 | 23/27 | 48/48 | 15/16 (+11 none) | 41/45 (+3) |
| rules + MediaPipe on the full-resolution copies | 17/31 | 40/50 | 24/27 | 48/48 | 10/14 (+13) | 42/46 (+2) |
| rules + YOLO pose, full res | 15/31 | 39/50 | 27/27 | 48/48 | 12/15 (+12) | 41/47 (+1) |
| rules + YOLO pose + SAM 3 head-top | 16/31 | 40/50 | 27/27 | 48/48 | 12/15 (+12) | 41/47 (+1) |
| rules + YOLO box, MediaPipe on the crop | 19/31 | 34/50 | 27/27 | 48/48 | 12/15 (+12) | 41/47 (+1) |
| **MediaPipe, YOLO + crop where it finds no one** (round-3 rows) | **20/31** | **41/50** | **27/27** | **48/48** | 16/17 (+10) | 41/45 (+3) |
| the same, end to end on a0 (`gpu.shot_people`, as shipped) | 18–19/31 | 40/50 | 27/27 | 48/48 | 15/16 (+11) | 40/42 (+6) |
| CLIP ViT-B/32 zero-shot | 10/31 | 8/50 | 23/27 | 46/48 | 16/27 | 27/48 |
| ensemble: YOLO+SAM rules, CLIP's size when no figure | 14/31 | 40/50 | 27/27 | 48/48 | 12/15 | 41/47 |
| "MCU" and "eye level" every time | 2/31 | 32/50 | — | — | 25/27 | 47/48 |

Empty shots wrongly given a figure: round 3 had 0 on the tuning set and 2 on *Charade*. The YOLO
variants have 1–2 on each. CLIP has 3 and 1.

Confusions, as label→prediction:

- Winner, tuning: F→MW 2, EW→W 1, M→F 1, M→MW 1, W→F 1, MW→M 1, CU→MCU 1, and one empty grave
  shot called F.
- Winner, *Charade*: MCU→M 3, F→M 2, MW→M 1, F→MW 1, and two empty shots given a figure.
- CLIP, *Charade*: MCU→M 14, MCU→F 12, M→MW 4, MW→M 4, MW→W 3. It almost never says
  "medium close-up", the size of most of this film.
- YOLO pose, tuning: MW→M 4, CU→MCU 2. Seated newsroom figures, whose knees are out of frame.

## What this says

- **Detection was not the bottleneck.** YOLO finds all 27 figures in the tuning set (MediaPipe
  found 23), including the bent-over man, the face thrown back and the tiny figure in the
  extreme-wide grave shot. But the shots MediaPipe missed come back as near misses, one size off
  (EW→W, CU→MCU), so the size score does not move.
- **Replacing MediaPipe makes sizes worse.** The size rule asks where the frame's edge cuts the body.
  MediaPipe answers by guessing where the off-frame joints are. YOLO gives no position for a joint it
  cannot see, so the cut has to be fitted from the joints it can (`to_mediapipe`), and that fit puts
  seated figures one size too close. MediaPipe on a YOLO crop does worse on *Charade*, because the
  rules' thresholds were set on MediaPipe run over the whole frame.
- **SAM 3's mask added one shot on each set.** It only moves the top of the head, and the head was
  rarely the problem. It also costs about 2 s a shot.
- **Full resolution did not help MediaPipe.** It lost 3 shots on tuning and 1 on *Charade*.
- **CLIP zero-shot is the answer to "why automate what you can see"**: a general vision model asked
  for the shot-size name gets 8 of 50 *Charade* shots right, fewer than saying "MCU" every time
  (32/50). It has no idea where the frame cuts the body. The rules, with an explicit body model, get
  41/50. A bigger CLIP or SigLIP was not tried (disk).
- **Machines disagree by 1–2 shots.** The same code on a0 (MediaPipe 0.10.35, OpenCV 5.1) scores
  18–19/31 and 40/50, against 20/31 and 41/50 on the Mac. Any difference smaller than that is noise.
- **Angle:** nothing here beats "eye level every time". The three non-level *Charade* shots and two
  cemetery low angles are still not caught, and CLIP's angle is near chance.

## Not done, and why

- RTMPose / ViTPose: not installed. YOLO pose already found every figure. The loss is in sizing
  from partial bodies, which a stronger 2D keypoint model would not fix without a size rule built
  for it.
- Captures: none on a0. The page's captures are Mac runner captures, to be redone on AC power.
- Labels from Marc: the `label shots` box is shipped. `shot_labels_mine.json` does not exist until
  someone clicks.

## Reproducing

On a0: `uv sync --inexact --group cv --group cv-gpu`, then from `~/Field4`,
`FIELDCV_YOLO_POSE=… .venv/bin/python .nightly-tmp/r4/measure.py <keys>` and
`python3 .nightly-tmp/r4/score.py`. Those scripts are kept in the Mac worktree's `.nightly-tmp/r4/`.
Field's JEP on a0 needs `LD_LIBRARY_PATH=~/.local/share/uv/python/cpython-3.13-linux-x86_64-gnu/lib`
(`libpython3.13.so.1.0` is not found without it); that is a0's setup, not this branch.

## Draft: a revised "Naming real frames" for explainer_cameras.md

This draft has not been applied to the page. The page's captures have to be redone on the Mac first,
and the method that won is still the page's MediaPipe rules, so the page's code barely changes.

> The classifier needs a person's landmarks, and a pose detector finds those in a frame: `fieldcv`
> runs MediaPipe's, which reports 33 landmarks per person and guesses where the ones off the frame
> would be. `nameFrame` reads where the frame's edge cuts that body.
>
> On a machine with an NVIDIA GPU, `fieldcv.gpu.shot_people` adds a second look: where MediaPipe
> finds no one, a YOLO person detector does, and MediaPipe runs again on a crop around them. On
> the shots I named, that finds every figure (27 of 27, against 23), including a man bent double
> and a figure a few pixels tall in a wide grave shot. It does not name more shots correctly: the
> ones it rescues come back one size off. Replacing MediaPipe with YOLO's pose outright, or adding
> SAM 3's person mask, does worse or no better.
>
> Why not ask a vision model directly? CLIP, asked which shot-size name fits each *Charade* frame,
> is right 8 times in 50, fewer than answering "medium close-up" every time (32). The rules get 41.
> A general model has no notion of where the frame cuts a body; that is the one thing the rules
> measure.
>
> The labels are mine, one labeller. The `label shots` box lets you name the shots yourself, and
> its file can replace mine as the answer key.
>
> *(figure: the shots still named wrongly, from the name shots box: Charade MCU→M ×3, F→M ×2, and
> an empty cemetery shot in which YOLO finds a figure that is not there)*
