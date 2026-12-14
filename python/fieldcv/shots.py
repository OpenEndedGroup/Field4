"""Cut a film into shots, and find the people in each.

    import fieldcv as cv4
    shots = cv4.find_shots(cv4.sample_path("cemetery"))
    people = cv4.shot_people(cv4.sample_path("cemetery"), shots)

:func:`find_shots` finds hard cuts. For each pair of neighbouring frames, shrunk to 64 × 48 grey
pixels, it adds the change in the brightness histogram (half the summed absolute difference of a
32-bin histogram, 0 to 1) to the mean absolute pixel difference (0 to 1). Within a shot that sum
stays small even when the camera moves: about 0.2 at most on the bundled films. A cut makes it jump
to about 0.3 or more, so a frame starts a new shot when its score is over ``threshold`` (0.25) and the
largest within half a second. The threshold sits in the middle of the gap: one cut in *His Girl
Friday* scores 0.306 with OpenCV 5.0's decoder and 0.292 with 5.1's, so a threshold of 0.3 found a
different number of shots on two machines; anywhere from 0.22 to 0.27 finds the same ones on both. Dissolves and fades are not found; they change too slowly for any one pair of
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


def find_shots(path: str, threshold: float = 0.25, min_seconds: float = 0.3) -> list[Shot]:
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
    how tall each person stands in the frame (top of the head to the lowest landmark); ``visibility``
    is mediapipe's ``(P, 33)`` guess that each landmark is in view rather than hidden or off the frame.
    ``tiled`` is true when the poses came from the upscaled tiles, not the whole frame.

    For the angle: ``face`` is ``(top, bottom, pitch)`` of the largest face
    the face landmarker finds, forehead and chin as fractions of the frame height from the top, and
    the head's pitch in degrees (positive: the face is seen from above). ``camera_pitch`` is the
    camera's tilt in degrees (positive: looking down) read from how the frame's near-vertical lines
    converge, with ``pitch_lines`` the number of lines that agreed; ``None`` when too few did.

    ``boxes`` is a detector's ``(P, 4)`` person box ``[x0, y0, x1, y1]`` as fractions of the frame, and
    ``masks`` its person masks, when the poses came from one (:mod:`fieldcv.gpu`); empty otherwise.
    :attr:`edges` lists, for each person, the frame edges they touch or run past (:func:`frame_edges`).
    """

    shot: Shot
    frame: int
    image: np.ndarray
    poses: np.ndarray
    world_poses: np.ndarray
    visibility: np.ndarray = field(default_factory=lambda: np.zeros((0, 33), np.float32))
    tiled: bool = False
    face: tuple[float, float, float] | None = None
    camera_pitch: float | None = None
    pitch_lines: int = 0
    boxes: np.ndarray = field(default_factory=lambda: np.zeros((0, 4), np.float32))
    masks: list | None = None

    @property
    def edges(self) -> list[set[str]]:
        """For each person, the frame edges they touch or are cut by: ``left``, ``right``, ``top``, ``bottom``."""
        out = []
        for k, pose in enumerate(self.poses):
            vis = self.visibility[k] if k < len(self.visibility) else None
            box = self.boxes[k] if k < len(self.boxes) else None
            mask = self.masks[k] if self.masks is not None and k < len(self.masks) else None
            out.append(frame_edges(pose, vis, box, mask))
        return out


def frame_edges(pose: np.ndarray, visibility: np.ndarray | None = None, box: np.ndarray | None = None,
                mask: np.ndarray | None = None, margin: float = 0.02) -> set[str]:
    """The frame edges one person touches or runs past, as ``FilmShots.kt``'s ``frameEdges`` reads them.

    ``pose`` is mediapipe's ``(33, 2+)`` landmarks, ``x`` and ``y`` as fractions of the frame, ``y`` from
    the top. A landmark beyond an edge is cut by it; a visible one (``visibility`` 0.5 or more) within
    ``margin`` of an edge touches it. The top of the head is placed 1.45 eye-to-mouth heights above the
    eyes, so a forehead the frame cuts counts as ``top``. A detector ``box`` within ``margin`` of an edge,
    or a ``mask`` with pixels in the frame's outermost row or column, touches that edge.
    """
    pose = np.asarray(pose, np.float64)
    edges = set()
    for i, (x, y) in enumerate(pose[:, :2]):
        near = margin if visibility is not None and visibility[i] >= 0.5 else 0.0
        if x < near:
            edges.add("left")
        if x > 1 - near:
            edges.add("right")
        if y < near:
            edges.add("top")
        if y > 1 - near:
            edges.add("bottom")
    eyes = (pose[2, 1] + pose[5, 1]) / 2
    mouth = (pose[9, 1] + pose[10, 1]) / 2
    if eyes - 1.45 * (mouth - eyes) < 0:
        edges.add("top")
    if box is not None and len(box) >= 4:
        x0, y0, x1, y1 = box[:4]
        if x0 <= margin:
            edges.add("left")
        if y0 <= margin:
            edges.add("top")
        if x1 >= 1 - margin:
            edges.add("right")
        if y1 >= 1 - margin:
            edges.add("bottom")
    if mask is not None and np.asarray(mask).any():
        m = np.asarray(mask, bool)
        for name, strip in (("left", m[:, 0]), ("right", m[:, -1]), ("top", m[0]), ("bottom", m[-1])):
            if strip.any():
                edges.add(name)
    return edges


def _extent(pose: np.ndarray) -> float:
    return float(pose[:, 1].max() - pose[:, 1].min())


def _rgb(image: np.ndarray):
    import mediapipe as mp
    return mp.Image(image_format=mp.ImageFormat.SRGB, data=np.ascontiguousarray(cv2.cvtColor(image, cv2.COLOR_BGR2RGB)))


def _poses(landmarker, image: np.ndarray):
    result = landmarker.detect(_rgb(image))
    poses = np.array([[(p.x, p.y, p.z) for p in g] for g in result.pose_landmarks], np.float32).reshape(-1, 33, 3)
    world = np.array([[(p.x, p.y, p.z) for p in g] for g in result.pose_world_landmarks], np.float32).reshape(-1, 33, 3)
    vis = np.array([[p.visibility or 0.0 for p in g] for g in result.pose_landmarks], np.float32).reshape(-1, 33)
    return poses, world, vis


def _tiled_poses(landmarker, image: np.ndarray):
    """Pose on four overlapping quarters of the frame, each upscaled twice, mapped back to the frame.

    Mediapipe looks for people in a small copy of the whole frame, so a figure a few dozen pixels tall
    vanishes; in an upscaled quarter it is four times the area.
    """
    h, w = image.shape[:2]
    found = ([], [], [])
    for x0 in (0.0, 0.4):
        for y0 in (0.0, 0.4):
            tile = image[int(y0 * h):int((y0 + 0.6) * h), int(x0 * w):int((x0 + 0.6) * w)]
            poses, world, vis = _poses(landmarker, cv2.resize(tile, None, fx=2, fy=2, interpolation=cv2.INTER_CUBIC))
            for p, wp, v in zip(poses, world, vis):
                p = p.copy()
                p[:, 0] = x0 + 0.6 * p[:, 0]
                p[:, 1] = y0 + 0.6 * p[:, 1]
                found[0].append(p); found[1].append(wp); found[2].append(v)
    if not found[0]:
        return np.zeros((0, 33, 3), np.float32), np.zeros((0, 33, 3), np.float32), np.zeros((0, 33), np.float32)
    return np.array(found[0]), np.array(found[1]), np.array(found[2])


def _face(landmarker, image: np.ndarray):
    """The largest face: forehead and chin heights in the frame, and its pitch from the face mesh."""
    result = landmarker.detect(_rgb(image))
    best = None
    for k, g in enumerate(result.face_landmarks):
        top, bottom = g[10].y, g[152].y
        if best is None or bottom - top > best[1] - best[0]:
            m = np.array(result.facial_transformation_matrixes[k]) if result.facial_transformation_matrixes else None
            # The mesh's forward axis, in camera space (y down): tipped up towards the lens means seen from above.
            pitch = float(np.degrees(np.arcsin(np.clip(m[1, 2], -1, 1)))) if m is not None else 0.0
            best = (float(top), float(bottom), pitch)
    return best


def camera_pitch(image: np.ndarray, min_lines: int = 4):
    """The camera's tilt from how near-vertical lines converge, or ``(None, n)`` with too few lines.

    A camera tilted down by θ sends upright edges towards a vanishing point below the frame, so each
    line's lean ``dx/dy`` grows with its distance from the centre: ``dx/dy ≈ -(x - cx) tan θ / f``. The
    focal length ``f`` is taken as the frame width, a 53° lens; a fit of the leans against ``x - cx``
    gives ``tan θ``. Returns degrees (positive: looking down) and how many lines it used.
    """
    h, w = image.shape[:2]
    fld = cv2.ximgproc.createFastLineDetector(length_threshold=int(h / 8), do_merge=True)
    segments = fld.detect(cv2.cvtColor(image, cv2.COLOR_BGR2GRAY))
    if segments is None:
        return None, 0
    xs, leans = [], []
    for x1, y1, x2, y2 in segments.reshape(-1, 4):
        dy = y2 - y1
        if abs(dy) < 1e-3:
            continue
        lean = (x2 - x1) / dy
        if abs(lean) < 0.25:  # within 14° of vertical
            xs.append((x1 + x2) / 2 - w / 2); leans.append(lean)
    if len(xs) < min_lines:
        return None, len(xs)
    xs, leans = np.array(xs), np.array(leans)
    k = float((xs * leans).sum() / max((xs * xs).sum(), 1e-6))
    return float(np.degrees(np.arctan(-k * w))), len(xs)


def shot_people(path: str, shots: list[Shot], samples: int = 9, max_people: int = 4, model: str = "heavy",
                fallbacks: bool = True) -> list[ShotPeople]:
    """For each shot, the people mediapipe finds in it (see the module notes).

    With ``fallbacks`` (the default), a shot where no frame gives a pose is tried again on upscaled
    tiles of its middle frame, and every shot gets its largest ``face`` and a ``camera_pitch`` from
    its lines. ``fallbacks=False, samples=5`` is the first
    version, kept so the two can be compared.
    """
    import mediapipe as mp
    from .models import model_path
    v = mp.tasks.vision
    landmarker = v.PoseLandmarker.create_from_options(v.PoseLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_path=model_path(f"pose_{model}")),
        running_mode=v.RunningMode.IMAGE, num_poses=max_people))
    faces = v.FaceLandmarker.create_from_options(v.FaceLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_path=model_path("face")),
        running_mode=v.RunningMode.IMAGE, num_faces=4, output_facial_transformation_matrixes=True)) if fallbacks else None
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
                poses, world, vis = _poses(landmarker, image)
                order = sorted(range(len(poses)), key=lambda k: -_extent(poses[k]))
                found = ShotPeople(shot, index, image, poses[order], world[order], vis[order])
                score = _extent(poses[order[0]]) if order else -1.0
                if best is None or score > best[0]:
                    best = (score, found)
            found = best[1]
            if fallbacks:
                if len(found.poses) == 0:
                    poses, world, vis = _tiled_poses(landmarker, found.image)
                    if len(poses):
                        order = sorted(range(len(poses)), key=lambda k: -_extent(poses[k]))
                        found.poses, found.world_poses, found.visibility = poses[order], world[order], vis[order]
                        found.tiled = True
                found.face = _face(faces, found.image)
                found.camera_pitch, found.pitch_lines = camera_pitch(found.image)
            out.append(found)
    finally:
        capture.release()
        landmarker.close()
        if faces is not None:
            faces.close()
    return out
