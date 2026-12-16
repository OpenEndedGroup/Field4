"""An optional GPU backend for naming film shots: YOLO pose, SAM 3 person masks, zero-shot CLIP.

    import fieldcv as cv4
    if cv4.gpu.available():
        people = cv4.gpu.shot_people(cv4.sample_path("charade"), cv4.find_shots(cv4.sample_path("charade")))

Needs the ``cv-gpu`` dependency group and a CUDA GPU. Without them :func:`available` is false and
:func:`fieldcv.shot_people` keeps using mediapipe, so nothing here is required on a Mac.

:func:`shot_people` returns the same :class:`~fieldcv.ShotPeople` as the mediapipe path, so the Kotlin
``nameFrame`` reads it unchanged. The difference is where the poses come from:

* an ultralytics YOLO pose model (COCO's 17 keypoints) run on the frame at its own resolution,
  which finds small, bent and partly hidden people that mediapipe's pose landmarker drops;
* optionally SAM 3, prompted with the word "person", whose mask gives the top of the head;
* the 17 keypoints placed into mediapipe's 33-landmark layout. A keypoint the frame cuts off has
  no position in YOLO's output, so the body's height in the frame is fitted from the keypoints it
  can see (and the mask's top): each body level (feet 0, knees 0.28, hips 0.58, shoulders 0.82,
  eyes 0.935, top of head 1) is a straight-line function of image height, and a level below the
  frame lands below 1. Those landmarks get visibility 0.

:func:`clip_names` is the holistic baseline: CLIP ViT-B/32 asked which shot-size name (and which
angle) best describes the whole frame, with no body model at all.

Model weights: ``FIELDCV_YOLO_POSE`` (default ``yolo11x-pose.pt``, fetched by ultralytics, AGPL-3.0);
``FIELDCV_SAM3`` (a path to Meta's ``sam3.pt``, under the SAM License, gated on Hugging Face; when
unset the hub cache is searched and masks are skipped if it is absent); CLIP's
``laion2b_s34b_b79k`` weights come through open_clip from the Hugging Face hub.
"""

from __future__ import annotations

import os
from functools import lru_cache
from pathlib import Path

import cv2
import numpy as np

from .shots import Shot, ShotPeople, _face, camera_pitch

# Body levels as fractions of standing height, feet 0 to top of head 1 (FilmShots.kt uses the same).
_LEVEL = {"feet": 0.0, "knees": 0.28, "hips": 0.58, "shoulders": 0.82, "nose": 0.90, "eyes": 0.935, "top": 1.0}
# COCO keypoint -> (level, mediapipe landmarks it stands for)
_COCO = {0: ("nose", (0,)), 1: ("eyes", (2, 1, 3)), 2: ("eyes", (5, 4, 6)), 3: ("eyes", (7,)), 4: ("eyes", (8,)),
         5: ("shoulders", (11,)), 6: ("shoulders", (12,)), 11: ("hips", (23,)), 12: ("hips", (24,)),
         13: ("knees", (25,)), 14: ("knees", (26,)), 15: ("feet", (27, 29, 31)), 16: ("feet", (28, 30, 32))}
_MP_LEVEL = {9: 0.87, 10: 0.87, 13: 0.70, 14: 0.70, 15: 0.62, 16: 0.62}


def available() -> bool:
    """True when torch sees a CUDA GPU and ultralytics is installed."""
    try:
        import torch
        import ultralytics  # noqa: F401
    except Exception:
        return False
    return bool(torch.cuda.is_available())


@lru_cache(maxsize=1)
def _yolo():
    from ultralytics import YOLO
    return YOLO(os.environ.get("FIELDCV_YOLO_POSE", "yolo11x-pose.pt"))


def sam3_path() -> str | None:
    """Where Meta's ``sam3.pt`` is: ``FIELDCV_SAM3``, else the Hugging Face hub cache, else None."""
    p = os.environ.get("FIELDCV_SAM3")
    if p and Path(p).exists():
        return p
    hub = Path(os.environ.get("HF_HOME", Path.home() / ".cache" / "huggingface")) / "hub" / "models--facebook--sam3"
    found = sorted(hub.glob("snapshots/*/sam3.pt"))
    return str(found[-1]) if found else None


@lru_cache(maxsize=1)
def _sam3():
    from ultralytics.models.sam import SAM3SemanticPredictor
    path = sam3_path()
    if path is None:
        return None
    return SAM3SemanticPredictor(overrides=dict(conf=0.3, task="segment", mode="predict", model=path,
                                                half=True, save=False, verbose=False))


def detect(image: np.ndarray, conf: float = 0.25):
    """People in a BGR frame: ``(boxes (P,4) xyxy, scores (P,), keypoints (P,17,3))``, all as fractions."""
    h, w = image.shape[:2]
    r = _yolo()(image, conf=conf, classes=[0], verbose=False, imgsz=max(640, (max(h, w) + 31) // 32 * 32))[0]
    if r.boxes is None or len(r.boxes) == 0:
        return np.zeros((0, 4)), np.zeros(0), np.zeros((0, 17, 3))
    boxes = r.boxes.xyxy.cpu().numpy() / [w, h, w, h]
    kp = r.keypoints.data.cpu().numpy().astype(np.float64)
    kp[..., 0] /= w
    kp[..., 1] /= h
    return boxes, r.boxes.conf.cpu().numpy(), kp


def person_masks(image: np.ndarray) -> np.ndarray:
    """SAM 3's masks for the prompt "person", ``(M, H, W)`` booleans; empty without the weights."""
    predictor = _sam3()
    if predictor is None:
        return np.zeros((0,) + image.shape[:2], bool)
    predictor.set_image(image)
    r = predictor(text=["person"])[0]
    if r.masks is None:
        return np.zeros((0,) + image.shape[:2], bool)
    m = r.masks.data.cpu().numpy() > 0.5
    if m.shape[1:] != image.shape[:2]:
        m = np.array([cv2.resize(x.astype(np.uint8), image.shape[1::-1], interpolation=cv2.INTER_NEAREST) > 0 for x in m])
    return m


def mask_for(box: np.ndarray, masks: np.ndarray) -> np.ndarray | None:
    """The mask that overlaps ``box`` (fractions, xyxy) most, or None."""
    if len(masks) == 0:
        return None
    h, w = masks.shape[1:]
    x0, y0, x1, y1 = (box * [w, h, w, h]).astype(int)
    inside = masks[:, max(0, y0):y1 + 1, max(0, x0):x1 + 1].sum((1, 2))
    k = int(np.argmax(inside))
    return masks[k] if inside[k] > 0 else None


def to_mediapipe(box: np.ndarray, kp: np.ndarray, mask: np.ndarray | None = None, seen: float = 0.5):
    """One YOLO person as a mediapipe-layout pose ``(33, 3)`` and visibility ``(33,)`` (see the module notes)."""
    levels, ys = [], []
    for k, (name, _) in _COCO.items():
        if kp[k, 2] >= seen:
            levels.append(_LEVEL[name]); ys.append(kp[k, 1])
    top = box[1]
    if mask is not None and mask.any():
        top = float(np.argmax(mask.any(1))) / mask.shape[0]
    levels.append(1.0); ys.append(top)
    levels, ys = np.array(levels), np.array(ys)
    if np.ptp(levels) < 0.2:
        # Only the head is seen: scale from the head alone, eyes-to-top as 0.065 of standing height.
        eyes = ys[levels == _LEVEL["eyes"]]
        head = (eyes.mean() - top) if len(eyes) else (box[3] - box[1]) / 2
        b = -max(head, 1e-3) / (1.0 - _LEVEL["eyes"])
        a = top - b
    else:
        b, a = np.polyfit(levels, ys, 1)
        b = min(b, -1e-3)
    pose = np.zeros((33, 3))
    vis = np.zeros(33)
    cx = (box[0] + box[2]) / 2
    pose[:, 0] = cx
    for i in range(33):
        pose[i, 1] = a + b * _MP_LEVEL.get(i, 0.5)
    for k, (name, idx) in _COCO.items():
        for i in idx:
            pose[i, 1] = a + b * _LEVEL[name]
            if kp[k, 2] >= seen:
                pose[i, :2] = kp[k, :2]
                vis[i] = float(kp[k, 2])
    for i in (9, 10):
        pose[i, 1] = a + b * _MP_LEVEL[i]
        vis[i] = max(vis[0], 0.0)
    return pose.astype(np.float32), vis.astype(np.float32)


def _landmarker():
    """Mediapipe's heavy pose landmarker, or None when the ``cv`` group is missing."""
    try:
        import mediapipe as mp
        from .models import model_path
    except Exception:
        return None
    v = mp.tasks.vision
    return v.PoseLandmarker.create_from_options(v.PoseLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_path=model_path("pose_heavy")),
        running_mode=v.RunningMode.IMAGE, num_poses=1))


def crop_pose(landmarker, image: np.ndarray, box: np.ndarray, margin: float = 0.25):
    """Mediapipe's pose of the one person in ``box``, run on a crop around it: ``(pose, world, vis)`` or None.

    The crop is the box grown by ``margin`` on each side, clipped to the frame, and scaled so its longer
    side is 512 pixels. The landmarks come back in fractions of the whole frame, so ones mediapipe places
    beyond a cut edge of the frame still lie beyond it.
    """
    from .shots import _poses
    h, w = image.shape[:2]
    bw, bh = box[2] - box[0], box[3] - box[1]
    x0, y0 = max(0.0, box[0] - margin * bw), max(0.0, box[1] - margin * bh)
    x1, y1 = min(1.0, box[2] + margin * bw), min(1.0, box[3] + margin * bh)
    crop = image[int(y0 * h):int(np.ceil(y1 * h)), int(x0 * w):int(np.ceil(x1 * w))]
    if crop.size == 0:
        return None
    scale = 512 / max(crop.shape[:2])
    poses, world, vis = _poses(landmarker, cv2.resize(crop, None, fx=scale, fy=scale, interpolation=cv2.INTER_CUBIC))
    if len(poses) == 0:
        return None
    p = poses[0].copy()
    p[:, 0] = x0 + (x1 - x0) * p[:, 0]
    p[:, 1] = y0 + (y1 - y0) * p[:, 1]
    return p, world[0], vis[0]


def shot_people(path: str, shots: list[Shot], full_res: str | None = None, **kwargs) -> list[ShotPeople]:
    """The mediapipe path (:func:`fieldcv.shot_people`), with YOLO filling in the shots where it finds no one.

    This is the combination that measured best (see ``dev_docs/FILM_SHOT_GPU_BACKEND.md``): replacing
    mediapipe outright with YOLO's pose, or with mediapipe on a YOLO crop, sized shots worse, because
    the size rules lean on mediapipe's guesses for joints the frame cuts off. Where mediapipe finds no
    figure, :func:`detector_people` looks again (on ``full_res``, a larger copy frame for frame, if given).
    """
    from .shots import shot_people as mediapipe_people
    found = mediapipe_people(path, shots, **kwargs)
    missed = [k for k, f in enumerate(found) if len(f.poses) == 0]
    if missed:
        again = detector_people(full_res or path, [found[k].shot for k in missed])
        for k, f in zip(missed, again):
            if len(f.poses):
                face, pitch, lines = found[k].face, found[k].camera_pitch, found[k].pitch_lines
                found[k] = f
                f.face, f.camera_pitch, f.pitch_lines = face or f.face, pitch, lines
    return found


def detector_people(path: str, shots: list[Shot], samples: int = 5, masks: bool = False, max_people: int = 4,
                    pose: str = "crop") -> list[ShotPeople]:
    """For each shot, the people YOLO (and SAM 3) find, in :class:`~fieldcv.ShotPeople` form.

    ``path`` may be a larger copy of the film the shots were cut from, frame for frame. Frames across
    the middle 60% of each shot are tried and the one with the tallest person kept. ``world_poses``
    are zeros (YOLO has no 3D); ``face`` and ``camera_pitch`` are filled as the mediapipe path does
    when its face model is installed.
    """
    faces = _faces()
    landmarker = _landmarker() if pose == "crop" else None
    capture = cv2.VideoCapture(path)
    out = []
    try:
        for shot in shots:
            length = shot.end - shot.start
            picks = sorted({shot.start + int(length * (0.5 + f)) for f in np.linspace(-0.3, 0.3, samples)},
                           key=lambda i: abs(i - (shot.start + length // 2)))
            best = None
            for index in picks:
                capture.set(cv2.CAP_PROP_POS_FRAMES, min(index, shot.end - 1))
                ok, image = capture.read()
                if not ok:
                    continue
                boxes, scores, kp = detect(image)
                tall = float((boxes[:, 3] - boxes[:, 1]).max()) if len(boxes) else -1.0
                if best is None or tall > best[0]:
                    best = (tall, index, image, boxes, scores, kp)
            _, index, image, boxes, scores, kp = best
            order = np.argsort(-(boxes[:, 3] - boxes[:, 1]))[:max_people] if len(boxes) else []
            ms = person_masks(image) if masks and len(order) else None
            poses, worlds, vis, person_boxes, person_masks_ = [], [], [], [], []
            for k in order:
                got = crop_pose(landmarker, image, boxes[k]) if landmarker is not None else None
                if got is None:
                    p, v = to_mediapipe(boxes[k], kp[k], mask_for(boxes[k], ms) if ms is not None else None)
                    got = (p, np.zeros((33, 3), np.float32), v)
                poses.append(got[0]); worlds.append(got[1]); vis.append(got[2])
                person_boxes.append(boxes[k])
                person_masks_.append(mask_for(boxes[k], ms) if ms is not None else None)
            found = ShotPeople(shot, index, image, np.array(poses, np.float32).reshape(-1, 33, 3),
                               np.array(worlds, np.float32).reshape(-1, 33, 3), np.array(vis, np.float32).reshape(-1, 33),
                               boxes=np.array(person_boxes, np.float32).reshape(-1, 4),
                               masks=person_masks_ if ms is not None else None)
            found.camera_pitch, found.pitch_lines = camera_pitch(image)
            if faces is not None:
                found.face = _face(faces, image)
            out.append(found)
    finally:
        capture.release()
        if faces is not None:
            faces.close()
        if landmarker is not None:
            landmarker.close()
    return out


def _faces():
    """Mediapipe's face landmarker for the head's pitch, or None when the ``cv`` group is missing."""
    try:
        import mediapipe as mp
        from .models import model_path
    except Exception:
        return None
    v = mp.tasks.vision
    return v.FaceLandmarker.create_from_options(v.FaceLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_path=model_path("face")),
        running_mode=v.RunningMode.IMAGE, num_faces=4, output_facial_transformation_matrixes=True))


SIZE_PROMPTS = {
    "EW": ["an extreme wide shot, a vast landscape with tiny distant people"],
    "W": ["a wide shot showing people small in their surroundings"],
    "F": ["a full shot showing a person from head to toe"],
    "MW": ["a medium wide shot showing a person from the knees up"],
    "M": ["a medium shot showing a person from the waist up"],
    "MCU": ["a medium close-up showing a person from the chest up"],
    "CU": ["a close-up of a person's face"],
    "ECU": ["an extreme close-up of part of a face"],
    "-": ["a shot with no people in it"],
}
ANGLE_PROMPTS = {
    "High": ["a high angle shot, the camera looking down on the person"],
    "EyeLevel": ["an eye level shot, the camera level with the person's eyes"],
    "Low": ["a low angle shot, the camera looking up at the person"],
}


@lru_cache(maxsize=1)
def _clip():
    import open_clip
    import torch
    model, _, preprocess = open_clip.create_model_and_transforms("ViT-B-32", pretrained="laion2b_s34b_b79k")
    device = "cuda" if torch.cuda.is_available() else "cpu"
    return model.eval().to(device), preprocess, open_clip.get_tokenizer("ViT-B-32"), device


def _text(prompts: dict[str, list[str]]):
    import torch
    model, _, tok, device = _clip()
    names, feats = [], []
    with torch.no_grad():
        for name, ps in prompts.items():
            f = model.encode_text(tok([f"a film still: {p}" for p in ps]).to(device)).float()
            f = f / f.norm(dim=-1, keepdim=True)
            names.append(name); feats.append(f.mean(0))
    t = torch.stack(feats)
    return names, t / t.norm(dim=-1, keepdim=True)


def clip_names(image: np.ndarray) -> tuple[str, str]:
    """CLIP's zero-shot shot size (one of :data:`SIZE_PROMPTS`) and angle for a BGR frame."""
    import torch
    from PIL import Image
    model, preprocess, _, device = _clip()
    x = preprocess(Image.fromarray(cv2.cvtColor(image, cv2.COLOR_BGR2RGB))).unsqueeze(0).to(device)
    with torch.no_grad():
        f = model.encode_image(x).float()
        f = f / f.norm(dim=-1, keepdim=True)
        out = []
        for prompts in (SIZE_PROMPTS, ANGLE_PROMPTS):
            names, t = _text(prompts)
            out.append(names[int((f @ t.T).argmax())])
    return out[0], out[1]
