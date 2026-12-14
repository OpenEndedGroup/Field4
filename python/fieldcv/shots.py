"""Cut a film into shots, and find the people in each.

    import fieldcv as cv4
    shots = cv4.find_shots(cv4.sample_path("cemetery"))
    people = cv4.shot_people(cv4.sample_path("cemetery"), shots)

:func:`find_shots` finds hard cuts. For each pair of neighbouring frames, shrunk to 64 × 48 grey
pixels, it adds the change in the brightness histogram (half the summed absolute difference of a
32-bin histogram, 0 to 1) to the mean absolute pixel difference (0 to 1). Within a shot that sum
stays small even when the camera moves: below 0.25 on the bundled films. A cut makes it jump to 0.3
or more, so a frame starts a new shot when its score is over ``threshold`` and the largest within
half a second. Dissolves and fades are not found; they change too slowly for any one pair of
frames to stand out.

:func:`shot_people` runs mediapipe's pose landmarker on a few frames spread across the middle of each
shot and keeps the frame where it found the most of a person, so a shot whose middle frame is blurred
or turned away still gets a figure if any of its frames shows one.
"""

from __future__ import annotations

from dataclasses import dataclass, field

import cv2
import numpy as np


@dataclass
class Shot:
    """One shot: frames ``start`` (inclusive) to ``end`` (exclusive) of a film running at ``fps``."""

    index: int
    start: int
    end: int
    fps: float

    @property
    def start_seconds(self) -> float:
        return self.start / self.fps

    @property
    def seconds(self) -> float:
        """The shot's length."""
        return (self.end - self.start) / self.fps


def cut_scores(path: str) -> tuple[np.ndarray, float]:
    """The change from each frame to the next (0 for the first frame), and the film's frame rate."""
    capture = cv2.VideoCapture(path)
    fps = capture.get(cv2.CAP_PROP_FPS) or 24.0
    scores = [0.0]
    previous = None
    previous_hist = None
    while True:
        ok, image = capture.read()
        if not ok:
            break
        grey = cv2.resize(cv2.cvtColor(image, cv2.COLOR_BGR2GRAY), (64, 48), interpolation=cv2.INTER_AREA).astype(np.float32)
        hist = np.histogram(grey, 32, (0, 256))[0] / grey.size
        if previous is not None:
            scores.append(0.5 * float(np.abs(hist - previous_hist).sum()) + float(np.abs(grey - previous).mean()) / 255)
        previous, previous_hist = grey, hist
    capture.release()
    return np.array(scores[: max(1, len(scores))]), fps


def find_shots(path: str, threshold: float = 0.3, min_seconds: float = 0.3) -> list[Shot]:
    """The film at ``path`` as a list of shots, split at hard cuts (see the module notes)."""
    scores, fps = cut_scores(path)
    half = max(1, int(round(fps / 2)))
    gap = max(1, int(round(min_seconds * fps)))
    starts = [0]
    for i in range(1, len(scores)):
        window = scores[max(0, i - half): i + half + 1]
        if scores[i] > threshold and scores[i] == window.max() and i - starts[-1] >= gap:
            starts.append(i)
    ends = starts[1:] + [len(scores)]
    return [Shot(k, a, b, fps) for k, (a, b) in enumerate(zip(starts, ends))]


def read_frame(path: str, index: int) -> np.ndarray:
    """Frame ``index`` of the film at ``path``, as BGR."""
    capture = cv2.VideoCapture(path)
    capture.set(cv2.CAP_PROP_POS_FRAMES, index)
    ok, image = capture.read()
    capture.release()
    if not ok:
        raise IndexError(f"no frame {index} in {path}")
    return image


@dataclass
class ShotPeople:
    """What :func:`shot_people` found in one shot: the frame it chose, and everyone in it, largest first.

    ``poses`` and ``world_poses`` are as :class:`~fieldcv.Pose` reports them, ``(P, 33, 3)``, sorted by
    how tall each person stands in the frame (top of the head to the lowest landmark).
    """

    shot: Shot
    frame: int
    image: np.ndarray
    poses: np.ndarray
    world_poses: np.ndarray
    visibility: np.ndarray = field(default_factory=lambda: np.zeros((0, 33), np.float32))


def _extent(pose: np.ndarray) -> float:
    return float(pose[:, 1].max() - pose[:, 1].min())


def shot_people(path: str, shots: list[Shot], samples: int = 5, max_people: int = 4, model: str = "heavy") -> list[ShotPeople]:
    """For each shot, the people mediapipe finds in it (see the module notes)."""
    import mediapipe as mp
    from .models import model_path
    v = mp.tasks.vision
    landmarker = v.PoseLandmarker.create_from_options(v.PoseLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_path=model_path(f"pose_{model}")),
        running_mode=v.RunningMode.IMAGE, num_poses=max_people))
    capture = cv2.VideoCapture(path)
    out = []
    try:
        for shot in shots:
            # Frames across the middle 60% of the shot, the middle one first, so a tie keeps the middle.
            length = shot.end - shot.start
            picks = sorted({shot.start + int(length * (0.5 + f)) for f in np.linspace(-0.3, 0.3, samples)},
                           key=lambda i: abs(i - (shot.start + length // 2)))
            best = None
            for index in picks:
                capture.set(cv2.CAP_PROP_POS_FRAMES, min(index, shot.end - 1))
                ok, image = capture.read()
                if not ok:
                    continue
                result = landmarker.detect(mp.Image(image_format=mp.ImageFormat.SRGB, data=cv2.cvtColor(image, cv2.COLOR_BGR2RGB)))
                poses = np.array([[(p.x, p.y, p.z) for p in g] for g in result.pose_landmarks], np.float32).reshape(-1, 33, 3)
                world = np.array([[(p.x, p.y, p.z) for p in g] for g in result.pose_world_landmarks], np.float32).reshape(-1, 33, 3)
                vis = np.array([[p.visibility or 0.0 for p in g] for g in result.pose_landmarks], np.float32).reshape(-1, 33)
                order = sorted(range(len(poses)), key=lambda k: -_extent(poses[k]))
                found = ShotPeople(shot, index, image, poses[order], world[order], vis[order])
                score = _extent(poses[order[0]]) if order else -1.0
                if best is None or score > best[0]:
                    best = (score, found)
            out.append(best[1])
    finally:
        capture.release()
        landmarker.close()
    return out
