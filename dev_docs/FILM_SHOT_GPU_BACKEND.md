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

## Round 5: occlusion, edge exits, and what the misses are

The size rule read only where the bottom edge cuts the body. Round 5 added, in `FilmShots.kt`
(all additive):

- `occludedHeights`: a hidden joint (visibility under 0.5) outside the frame or within 0.05 of its
  bottom edge is cut by the frame; one well inside is occluded. When the joint under the lowest
  visible one is occluded, the joints below are put on a straight line fitted to the visible feet,
  knees, hips, shoulders and eyes against `BodyLandmark.heightFraction`, and the cut is read from
  that. `nameFrame` uses it whenever it has visibility; `FrameName.occluded` says when it did.
- `frameEdges` / `FrameEdge`: the edges a figure touches or runs past, from the landmarks (a visible
  one within 0.02 of an edge, any one beyond it, the estimated head top above the frame) and a
  detector box when given. `FrameName.edges`; in Python `fieldcv.frame_edges` and
  `ShotPeople.edges`, which also use the YOLO box and SAM mask that `gpu.detector_people` now keeps
  (`ShotPeople.boxes`, `.masks`).
- A forehead cut by the top edge makes the shot at least a close-up.
- `nameFramePeople`: when the largest named figure is cut by a side edge and a smaller one is cut by
  neither, the shot is named by the smaller one (`FrameName.overShoulder`).

The thresholds (0.05, 0.02) were set from the definitions, not fitted; nothing was fitted to *Charade*.

### The misses before the change, by cause

Classified from each shot's pose frame with the landmarks drawn on it (green visible, red hidden),
before any rule changed. The baseline is the round-3 Mac path (MediaPipe, `samples=9`, fallbacks,
visibility cut), 20/31 and 41/50; the YOLO fill-in that the a0 winner adds does not run on the Mac.

| shot | label | named | cause | what the frame shows |
| --- | --- | --- | --- | --- |
| cemetery 0 | MCU | - | detection | man behind a car window; no pose |
| cemetery 1 | F | MW | boundary | feet just under the bottom edge (visible, 7% of the frame below) |
| cemetery 4 | EW | - | detection | figures a few pixels tall |
| cemetery 6 | M | - | detection | man bent double |
| cemetery 8 | M | MW | boundary | bent-over man; standing proportions do not hold, knees marked visible in frame |
| cemetery 9 | W | F | occlusion | figure behind a gravestone; MediaPipe marks the hidden feet *visible* (0.59), so no visibility rule sees the stone |
| cemetery 11 | CU | - | detection | face thrown back |
| cemetery 16 | MW | M | boundary | frame cuts at the hips (0.60); an undetected dark shoulder at the left |
| cemetery 19 | F | MW | side exit | the only figure found is a foreground man cut by the right edge; the framed woman behind is not found, so the over-the-shoulder rule has no one to switch to |
| cemetery 20 | CU | MCU | boundary | cut 0.75 against the close-up line at 0.80 |
| newsroom 5 | MCU | M | boundary | cut 0.64; touches the left edge but is the subject |
| charade 5 | F | M | boundary | the chosen frame shows her at medium size; the label was given on the middle frame |
| charade 20 | F | M | occlusion | legs behind a child and the railing; MediaPipe puts the hidden knees *below* the frame (-0.25), so they read as cut off |
| charade 23 | - | MCU | detection | labelled empty, a hooded child is in the pose frame (label or frame choice) |
| charade 26 | MW | M | side exit | over-the-shoulder: the largest figure is a seated woman, back to camera, in the foreground; the framed man is the second figure. She is not cut by a side edge (x ≤ 0.80) and her eyes are marked visible, so no edge rule fires |
| charade 33, 35, 47 | MCU | M | boundary | cut 0.71, on the M/MCU line |
| charade 48 | - | EW | detection | a false figure at the edge of a parked car |
| charade 49 | F | MW | boundary | feet under the bottom edge; also cut by the right edge |

| cause | tuning (11 misses) | *Charade* (9 misses) |
| --- | --- | --- |
| boundary judgement | 5 | 5 |
| detection (none found, or a false figure) | 4 | 2 |
| occlusion | 1 | 1 |
| side/top exit | 1 | 1 |

### Before and after

Scored with a Python mirror of `nameFrame` / `nameFramePeople` over the cached round-3 poses
(`.nightly-tmp/r3_measure.json`), so detection is identical in every row.

| rules | size, tuning | size, *Charade* (held out) |
| --- | --- | --- |
| round 3 (before) | 20/31 | 41/50 |
| + occlusion (step 1) | 20/31 | 41/50 |
| + edges: top-cut close-up, over-the-shoulder (step 2) | 20/31 | 40/50 |
| both | 20/31 | 40/50 |

- **Occlusion changes no answer.** It fires on two named figures (cemetery 5, newsroom 0, both
  already right) and on second figures that are not the ones named. The two occlusion misses are
  beyond it for the reason in the table: MediaPipe either calls the hidden joint visible or puts it
  outside the frame. A visibility-and-position rule cannot see a desk that MediaPipe hides by
  extrapolating the legs off the bottom. A mask (SAM) that stops at the occluder would; not tried.
- **Edges cost one held-out shot.** *Charade* 6, a medium close-up, became a close-up: the head top,
  placed 1.45 eye-to-mouth heights above the eyes, lands 1.1% of the frame above the top edge, but
  her hat is inside it. Using the face mesh's measured forehead, or a tolerance on the estimate,
  would fix it, but that idea came from looking at a held-out miss, so it was not applied; it needs
  new held-out shots to test. **Round 6 dropped the rule**: `nameFrame` still reports the top edge,
  and no longer turns it into a close-up, which puts *Charade* back at 41/50.
- **The over-the-shoulder rule never fires** on these sets. The one tuning case needs the framed
  figure found; the *Charade* case has a foreground figure not cut by the edge.
- **What is left is boundaries and detection** (10 and 6 of 20 misses). Boundary misses are one
  step apart and include cuts sitting on a threshold; moving thresholds was not done (round 3 found
  the tuning set does not move them, and *Charade* is held out).
- The page's captures `film_shots_found.png` and `film_shots_named.png` are stale; they show round 3.

## Round 6: ask a vision model

Round 5 ended with the rules at 20/31 on the tuning films and 41/50 on *Charade*, with what was left
split between detection and threshold boundaries. The labels themselves came from a Claude agent
looking at each shot's middle frame. If a model can give the answers, it can be the namer.

### What ships

- `python/fieldcv/vlm.py` (`fieldcv.vlm`): `name_frame(image, registration=None)` sends one frame
  with a short prompt: the shot sizes defined by where the frame cuts the body, as in `ShotSize`'s
  KDoc, occlusion versus a frame cut, over-the-shoulder subjects, and the `ShotAngle` names. It
  reads back JSON: `size`, `angle`, `subject`, `reason`, plus seconds, tokens and cost.
  `name_shots(path, registration=None, cache=None)` names every `find_shots` shot from its middle
  frame (the frame the labels were given on). A failure is a name with `size="?"` and an `error`,
  never an exception, so a batch keeps going.
- The model is a registration in the LLM registry, never a hard-coded key or command. The new use
  `ai4.film-shots` (catalog, `public/docs/llms.md`) inherits `ai4.chat`; any registration can be
  named outright. API registrations (`openai`, `openrouter`, `local`) get an OpenAI-style
  `/chat/completions` request with the PNG inline (no Kotlin change: the Python side calls the
  endpoint with `llms.base_url` and `llms.read_key`). A `claude` CLI registration runs through
  `llms.headless_argv` with `--output-format json` (for its cost) and `--allowedTools Read`, and
  reads the frame from a temporary file.
- `tools/test_fieldcv.py` `VisionModelNamer`: parsing, normalising and the registry lookup against
  a fixture `llms.json` and a fixture transport. No test calls a model.
- `film_shot_classifier.yaml` gains an **ask a vision model** Python box, created but not executed by
  the transcript (it would call a paid model on every transcript run).
- The answers measured here, per registration and shot: `dev_docs/film_shots_vlm_round6.json`.

On this machine `ai4.chat`, and so `ai4.film-shots`, resolves to `or_deepseek_v4_pro`, which takes no
images (OpenRouter returns 404 for an image request). Pick an image model for `ai4.film-shots` on the
LLMs page (`openai` or `local` below). The brief for this round said AI4 was on GPT-6.2 Sol; no
registration names 6.2, so the non-Claude cloud model here is the `openai` registration,
`gpt-6.1-sol` direct (and the same model again through OpenRouter, `or_6.1_sol`).

### Models

| registration | family | model | where |
| --- | --- | --- | --- |
| `claude-opus-5-5` | Anthropic | Claude Opus 5.5, through `claude -p` | CLI |
| `openai` | OpenAI | gpt-6.1-sol, effort medium | api.openai.com |
| `or_6.1_sol` | OpenAI | the same model through OpenRouter | a second sample of the same model |
| `local` | Qwen | Qwen3.8-27B Q4_K_M with its F16 vision projector, llama.cpp | a0's RTX 4090 (`~/temp/local/serve.sh`, user service `qwen38-local`) |
| `or_6_luna` | OpenAI | gpt-6-luna, effort low | the cheap tier, for scale |

The local registration's endpoint was down at the start; a0 is the `local` baseUrl's host, and its
existing `qwen38-local` service (llama.cpp with `--mmproj`) accepts images once started. That is the
fully local route step 3 asked for, already on disk; no new model was downloaded (a0 has 56 GB free).
The service was stopped again afterwards, as it was found. `or_deepseek_v4_pro` and
`or_deepseek_v4_flash` take no images.

### Results

Sizes and angles against `shot_labels.json`; "within one step" counts a neighbouring size as right.
The rules row is the round-3 Mac path, which is also round 5 after this round's change (occlusion
changed no answer).

| namer | size, tuning (31) | within one step | size, *Charade* (50) | within one step | angle, tuning (27) | angle, *Charade* (48) |
| --- | --- | --- | --- | --- | --- | --- |
| Claude Opus 5.5 | 17 | 27 | **44** | 48 | 21 | 41 |
| gpt-6.1-sol (`openai`) | 15 | 25 | **44** | 48 | 21 | 30 |
| gpt-6.1-sol (`or_6.1_sol`) | 15 | 24 | 43 | 48 | 19 | 27 |
| Qwen3.8-27B (`local`) | 18 | 25 | 38 | 48 | 23 | 45 |
| gpt-6-luna | 11 | 23 | 22 | 49 | 21 | 27 |
| vote of Claude, `openai`, `local` | 17 | | 44 | | 22 | 41 |
| rules (rounds 3-5) | **20** | 27 | 41 | 46 | 15 | 41 |
| "eye level" every time | | | | | 25 | 47 |

Pairwise size agreement (tuning of 31 / *Charade* of 50):

| | Claude | `openai` | `or_6.1_sol` | `local` | rules |
| --- | --- | --- | --- | --- | --- |
| Claude | | 20 / 48 | 18 / 47 | 21 / 41 | 15 / 42 |
| `openai` | | | 26 / 49 | 17 / 40 | 16 / 42 |
| `or_6.1_sol` | | | | 19 / 41 | 16 / 41 |
| `local` | | | | | 15 / 38 |

Cost and time per shot (9 parallel requests for the cloud models; the local server takes one at a time):

| namer | mean s | input tokens | output tokens | cost per shot | 81 shots |
| --- | --- | --- | --- | --- | --- |
| Claude Opus 5.5 (CLI) | 12.5 | 54,238 | 193 | $0.138 | $11.21 |
| gpt-6.1-sol (`or_6.1_sol`) | 9.4 | 596 | 126 | $0.0024 | $0.20 |
| gpt-6.1-sol (`openai`) | 10.4 | 595 | 136 | not reported; same model and tokens | about $0.20 |
| Qwen3.8-27B (`local`) | 26.4 | 575 | 352 | electricity | 36 min |
| gpt-6-luna | 8.1 | 596 | 243 | $0.0002 | $0.01 |

The Claude CLI run carries Claude Code's own system prompt (about 54k tokens, mostly cached), which
is where its cost is. An Anthropic API registration would send ~600 tokens like the others; none is
registered here, and the Kotlin `AnthropicBridge` does not send user images yet.

OpenRouter returned `402 Payment Required` on five `or_6.1_sol` requests partway through (credit);
they were retried and succeeded. The direct `openai` registration had three read timeouts at 180 s,
retried at 300 s.

### Candidate label errors

Shots where `openai` and `local` (the two non-Claude families) agree with each other and not with the
label. Frames are each shot's middle frame, written by `.nightly-tmp/r6/frames.py` to
`.nightly-tmp/r6/frames/` in this worktree (`fieldcv.find_shots` defaults; frame number in the name).

| shot | frame file | label | non-Claude | Claude | rules | what the models say |
| --- | --- | --- | --- | --- | --- | --- |
| cemetery 1 | `cemetery_01_f120.png` | F | M | MW | MW | head to waist above a car's hood; legs hidden |
| cemetery 5 | `cemetery_05_f1684.png` | F | W | W | F | whole body, under 45% of the frame's height |
| cemetery 12 | `cemetery_12_f3336.png` | - | EW | EW | - | a tiny figure far off in the cemetery |
| cemetery 18 | `cemetery_18_f4827.png` | CU | MCU | MCU | CU | the frame cuts his chest below the tie knot |
| cemetery 19 | `cemetery_19_f5124.png` | F | MW | F | MW | the frame cuts her legs at the knees |
| cemetery 20 | `cemetery_20_f5282.png` | CU | - | - | MCU | only trees and headstones in the middle frame |
| *Charade* 5 | `charade_05_f832.png` | F | MW | MW | M | bottom edge across her thighs (round 5 also flagged this frame) |
| *Charade* 20 | `charade_20_f2054.png` | F | MW | MW | M | bottom edge across her upper thighs |
| *Charade* 49 | `charade_49_f4223.png` | F | MW | MW | MW | cut mid-thigh; the car door only occludes |

All three families agree against the label on six of the nine (cemetery 1 differs only by a step,
cemetery 19 has Claude with the label). Cemetery 20 and 21 look like a shifted label: the middle frame
of 20 has nobody in it and every model says so, and 21 (labelled empty) has the back of a head that
Claude names a close-up. These are Marc's to adjudicate; the label file was not changed.

Leaving those nine out, sizes are: Claude 16/25 and 44/47, `openai` 15/25 and 44/47, `local` 18/25
and 38/47, the vote 17/25 and 44/47, the rules 17/25 and 41/47. On the tuning films the rules' lead
then goes, and the rules' remaining tuning lead was earned by thresholds that were looked at against
those very labels.

### What this says

- **On the held-out film the vision models beat the rules.** Claude and gpt-6.1-sol name 44 of 50
  *Charade* sizes against the rules' 41, and 48 of 50 within one step against 46. Neither was told
  anything about these films. On the tuning films the rules lead (20 against 15-18), but the rules
  were tuned on those labels for five rounds, and six to nine of those labels are in doubt.
- **The circularity concern does not hold up as an explanation.** Claude agrees with the Claude-made
  labels on 17 of 31 tuning shots, no better than Qwen (18). gpt-6.1-sol matches Claude on *Charade*
  (44 each). What the labels and Claude share is not a model's quirks but a reading of the frame
  that the other families mostly share too.
- **The models never miss a figure.** The rules name no one in four shots that have a person (a man
  behind a car window, a face thrown back, figures a few pixels high, a man bent double); every model
  finds a subject in all but one, and that one (cemetery 20) is the suspect label above.
- **Their misses are the same kind as the rules' boundary misses**: one step on the scale, M against
  MCU, F against MW. Within one step every capable model scores 48 of 50 on *Charade*.
- **The same model disagrees with itself.** `openai` and `or_6.1_sol` are the same gpt-6.1-sol and
  agree on 26 of 31 tuning sizes and 49 of 50 *Charade*. Sampling noise is a few shots, about the
  gap between the models.
- **The angle is not solved by anyone.** "Eye level" every time scores 25/27 and 47/48. Qwen is the
  best namer (23, 45), the rules and Claude are at 41 on *Charade*, and gpt-6.1-sol calls 17
  eye-level medium and medium close-up shots "high" (Claude 7, Qwen 2). There are three non-eye-level shots in all; a test of angles needs footage
  that has them.
- **Qwen locally is good and slow.** 18/31 and 38/50 on sizes, the best angles, 26 s a shot on one
  4090, nothing leaving the house. gpt-6-luna is cheap and poor (22/50).
- **Cost.** gpt-6.1-sol is a quarter of a US cent a shot and ten seconds. Claude through the CLI is
  nearly 60 times that, for the CLI's overhead, not the image.

### Recommendation

The vision model is the primary namer: `fieldcv.vlm` with `ai4.film-shots` on gpt-6.1-sol (or Claude
through an API registration once one exists), or `local` where nothing should leave the machine. It
is better on the held-out film, never loses a figure, and says in a sentence who it judged and where
the frame cuts them.

The rules stay, as the explainable cross-check, not the namer. They are the same definitions the
prompt gives, measured: the cut as a number between landmarks, the edges touched, occluded or cut.
When the rules and the model disagree by more than one step, or the rules find a figure the model
says is absent, that shot is worth a look; on these films that flags the suspect labels above. They
are also what runs with no model, no key and no network.

Not done: adjudicating the nine shots (Marc), a larger held-out set with more angles, a CLI-free
Anthropic route (an API registration, and image input in `AnthropicBridge`), and a Kotlin wrapper:
a Kotlin box reaches `fieldcv.vlm` through a Python box today.

### Reproducing

```
uv run --project . --group backdoor --group cv python .nightly-tmp/r6/frames.py      # middle frames
uv run --project . --group backdoor --group cv python .nightly-tmp/r6/batch.py <registration> <workers>
uv run --project . --group backdoor python .nightly-tmp/r6/score.py                  # the tables
```

(`.nightly-tmp/` is this worktree's scratch and is not committed; `batch.py` is a loop over
`fieldcv.vlm.name_frame` writing `.nightly-tmp/r6/answers_<registration>.json`, the same records as
`dev_docs/film_shots_vlm_round6.json`; `score.py` reads those and round 3's cached poses for the rules.)

## Draft: a revised "Naming real frames" for explainer_cameras.md

Superseded by round 6, which rewrote the page's section to lead with the vision model. Kept for the
record. This draft was not applied to the page. The page's captures have to be redone on the Mac first,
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
