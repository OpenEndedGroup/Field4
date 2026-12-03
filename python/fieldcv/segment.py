"""Click-to-track: promptable video segmentation with EdgeTAM or SAM 2.

:class:`Segment` is a :class:`~fieldcv.detectors.Detector` you seed with a point or a box on a
frame. From then on it follows each seeded object frame by frame and returns, per object, a mask,
its outline and its bounding box, under an ID that stays with the object::

    import fieldcv as cv4
    seg = cv4.Segment()                       # EdgeTAM; SAM 2.1 tiny with model="sam2"
    seg.add(point=(0.5, 0.45))                # normalized, like every fieldcv coordinate
    cv4.Pipeline(cv4.sample("serpentine"), seg).show().start()

The models run through Hugging Face ``transformers`` (``EdgeTamVideoModel`` /
``Sam2VideoModel``) in streaming mode: one frame in, masks for every tracked object out, memory
of the past frames kept in an inference session. They need the optional ``track`` dependency
group (``uv sync --inexact --group track``: torch, torchvision, transformers, timm); fieldcv
imports without it, and ``Segment()`` raises an ``ImportError`` that says so.

``backend="classical"`` is *not* a segmentation model. It is a CSRT box tracker with a GrabCut
mask inside the box, kept so the interface works on a machine without torch. Its masks are rough
and it loses objects the models keep.

The streaming wrapper follows tamserve (https://github.com/aryamandarda/tamserve, Apache-2.0),
a small server that does the same for EdgeTAM and SAM 2 behind an HTTP API.
"""

from __future__ import annotations

import threading
import time

import cv2
import numpy as np

from .detectors import Detector, contours_of
from .sources import Frame

MODELS = {
    "edgetam": ("yonigozlan/EdgeTAM-hf", "EdgeTamVideoModel"),
    "sam2": ("facebook/sam2.1-hiera-tiny", "Sam2VideoModel"),
}

# BGR, one per object ID, for draw()
PALETTE = [(60, 220, 255), (255, 120, 60), (90, 255, 90), (255, 80, 220), (80, 160, 255), (255, 255, 80)]


# torch drives MPS through one command stream per process. Two threads using it at once (re-running
# a box builds a new Segment while the old pipeline's thread is still mid-frame) trip a Metal
# assertion that aborts the whole process, and inside Field that process is Field. Every model call
# takes this lock.
_MODEL_LOCK = threading.RLock()


def _device(device: str | None) -> str:
    if device:
        return device
    import torch

    if torch.cuda.is_available():
        return "cuda"
    if torch.backends.mps.is_available():
        return "mps"
    return "cpu"


class _Transformers:
    """EdgeTAM / SAM 2 in streaming mode, through transformers' video session."""

    def __init__(self, model: str, device: str | None):
        try:
            import torch
            import transformers
        except ImportError as e:  # pragma: no cover - exercised by the no-torch test
            raise ImportError(
                "fieldcv.Segment needs torch and transformers: uv sync --inexact --group track "
                "(or Segment(backend='classical') for the CSRT + GrabCut stand-in)") from e
        repo, cls = MODELS.get(model, (model, "EdgeTamVideoModel" if "edgetam" in model.lower() else "Sam2VideoModel"))
        self.torch = torch
        self.device = _device(device)
        # loading prints a config deprecation notice and a progress bar on stderr, which a Field box
        # shows as an error; keep only real errors while loading
        log = transformers.utils.logging
        verbosity = log.get_verbosity()
        log.set_verbosity_error()
        log.disable_progress_bar()
        try:
            with _MODEL_LOCK:
                self.model = getattr(transformers, cls).from_pretrained(repo).to(self.device).eval()
                self.processor = transformers.Sam2VideoProcessor.from_pretrained(repo)
        finally:
            log.set_verbosity(verbosity)
            log.enable_progress_bar()
        self.repo = repo
        self.reset()

    def reset(self) -> None:
        with _MODEL_LOCK:
            self.session = self.processor.init_video_session(inference_device=self.device, dtype=self.torch.float32)
            self.index = 0

    def step(self, rgb: np.ndarray, prompts: list) -> dict[int, np.ndarray]:
        with _MODEL_LOCK:
            return self._step(rgb, prompts)

    def _step(self, rgb: np.ndarray, prompts: list) -> dict[int, np.ndarray]:
        h, w = rgb.shape[:2]
        inputs = self.processor(images=rgb, device=self.device, return_tensors="pt")
        # one call per prompt kind, every object at once: separate calls for objects on the same
        # frame leave the model without memory for the earlier ones
        points: dict[int, list] = {}
        for oid, point, box, label in prompts:
            if point is not None and box is None:
                points.setdefault(oid, []).append((point, label))
        boxes = {oid: box for oid, _, box, _ in prompts if box is not None}
        common = dict(inference_session=self.session, frame_idx=self.index, original_size=inputs.original_sizes[0])
        if points:
            ids = list(points)
            self.processor.add_inputs_to_inference_session(
                obj_ids=ids,
                input_points=[[[[p[0] * w, p[1] * h] for p, _ in points[i]] for i in ids]],
                input_labels=[[[lab for _, lab in points[i]] for i in ids]], **common)
        if boxes:
            ids = list(boxes)
            self.processor.add_inputs_to_inference_session(
                obj_ids=ids, input_boxes=[[[b[0] * w, b[1] * h, b[2] * w, b[3] * h] for b in (boxes[i] for i in ids)]],
                **common)
        if not self.session.obj_ids:
            self.index += 1
            return {}
        with self.torch.inference_mode():
            out = self.model(inference_session=self.session, frame=inputs.pixel_values[0])
        masks = self.processor.post_process_masks([out.pred_masks], original_sizes=inputs.original_sizes,
                                                  binarize=True)[0]
        self.index += 1
        masks = masks.reshape(len(out.object_ids), h, w).to("cpu").numpy()
        return {int(oid): masks[i].astype(np.uint8) for i, oid in enumerate(out.object_ids)}


class _Classical:
    """CSRT box tracking plus GrabCut inside the box. A stand-in, not a segmentation model."""

    repo = "classical (CSRT + GrabCut)"
    device = "cpu"

    def __init__(self, seed_size: float = 0.15):
        self.seed_size = seed_size
        self.reset()

    def reset(self) -> None:
        self.trackers: dict[int, cv2.Tracker] = {}

    @staticmethod
    def _grabcut(bgr: np.ndarray, rect: tuple[int, int, int, int]) -> np.ndarray:
        gc = np.zeros(bgr.shape[:2], np.uint8)
        try:
            cv2.grabCut(bgr, gc, rect, np.zeros((1, 65)), np.zeros((1, 65)), 2, cv2.GC_INIT_WITH_RECT)
        except cv2.error:
            return np.zeros_like(gc)
        return ((gc == cv2.GC_FGD) | (gc == cv2.GC_PR_FGD)).astype(np.uint8)

    def step(self, rgb: np.ndarray, prompts: list) -> dict[int, np.ndarray]:
        h, w = rgb.shape[:2]
        bgr = np.ascontiguousarray(rgb[..., ::-1])
        for oid, point, box, _ in prompts:
            if box is None:
                s = self.seed_size
                box = (point[0] - s / 2, point[1] - s / 2, point[0] + s / 2, point[1] + s / 2)
            x0, y0 = max(0, int(box[0] * w)), max(0, int(box[1] * h))
            x1, y1 = min(w, int(box[2] * w)), min(h, int(box[3] * h))
            tracker = cv2.TrackerCSRT.create()
            tracker.init(bgr, (x0, y0, max(2, x1 - x0), max(2, y1 - y0)))
            self.trackers[oid] = tracker
        out = {}
        for oid, tracker in self.trackers.items():
            ok, (x, y, bw, bh) = tracker.update(bgr)
            mask = np.zeros((h, w), np.uint8)
            if ok and bw > 4 and bh > 4:
                rect = (max(0, int(x)), max(0, int(y)), int(bw), int(bh))
                mask = self._grabcut(bgr, rect)
                if not mask.any():
                    # A tight CSRT box can put some of the target in GrabCut's definite background.
                    pad = max(2, max(bw, bh) // 4)
                    left, top = max(0, x - pad), max(0, y - pad)
                    right, bottom = min(w, x + bw + pad), min(h, y + bh + pad)
                    padded = (left, top, right - left, bottom - top)
                    if padded != rect and padded[2] > 4 and padded[3] > 4 and (padded[2] < w or padded[3] < h):
                        mask = self._grabcut(bgr, padded)
            out[oid] = mask
        return out


class Segment(Detector):
    """Promptable video object segmentation: seed objects with :meth:`add`, get masks every frame.

    Returns ``ids`` (``(N,)`` int64, stable per object), ``masks`` (``(N, H, W)`` uint8, 1 inside,
    at the frame's resolution), ``contours`` (a list, per object, of its outlines as normalized
    ``(n, 2)`` arrays), ``outlines`` (every object's outlines in one list, ready for
    ``field.lines``), ``bboxes`` (``(N, 4)`` normalized ``x0, y0, x1, y1``; zeros when the object
    is lost) and ``areas`` (fraction of the frame). ``seconds`` is the time the model took.
    """

    name = "segment"
    color = PALETTE[0]

    def __init__(self, model: str = "edgetam", device: str | None = None, backend: str = "transformers",
                 min_area: float = 0.0005):
        self.backend = _Classical() if backend == "classical" else _Transformers(model, device)
        self.min_area = min_area
        self._pending: list = []
        self._next_id = 1

    @property
    def description(self) -> str:
        return f"{self.backend.repo} on {self.backend.device}"

    def add(self, point=None, box=None, id: int | None = None, positive: bool = True) -> int:
        """Seed (or refine) an object on the next frame; returns its ID.

        ``point`` is a normalized ``(x, y)``, ``box`` a normalized ``(x0, y0, x1, y1)``. Pass an
        existing ``id`` with ``positive=False`` to tell the model a point is *not* part of it.
        """
        if point is None and box is None:
            raise ValueError("Segment.add needs a point or a box")
        if id is None:
            id, self._next_id = self._next_id, self._next_id + 1
        self._pending.append((int(id), point, box, 1 if positive else 0))
        return int(id)

    def reset(self) -> None:
        """Forget every object and the model's memory."""
        self.backend.reset()
        self._pending = []
        self._next_id = 1

    def __call__(self, frame: Frame) -> dict:
        rgb = np.ascontiguousarray(frame.image[..., ::-1])
        h, w = rgb.shape[:2]
        prompts, self._pending = self._pending, []
        t = time.perf_counter()
        masks = self.backend.step(rgb, prompts)
        seconds = time.perf_counter() - t
        ids = sorted(masks)
        contours, bboxes, areas = [], [], []
        for oid in ids:
            m = masks[oid]
            contours.append(contours_of(m * 255, self.min_area))
            ys, xs = np.nonzero(m)
            if len(xs):
                bboxes.append([xs.min() / w, ys.min() / h, (xs.max() + 1) / w, (ys.max() + 1) / h])
            else:
                bboxes.append([0, 0, 0, 0])
            areas.append(len(xs) / (w * h))
        return dict(
            ids=np.asarray(ids, np.int64),
            masks=np.stack([masks[i] for i in ids]) if ids else np.zeros((0, h, w), np.uint8),
            contours=contours,
            outlines=[c for cs in contours for c in cs],
            bboxes=np.asarray(bboxes, np.float32).reshape(-1, 4),
            areas=np.asarray(areas, np.float32),
            seconds=seconds,
        )

    def draw(self, image: np.ndarray, result: dict) -> np.ndarray:
        h, w = image.shape[:2]
        for oid, mask, cs in zip(result["ids"], result["masks"], result["contours"]):
            color = PALETTE[(int(oid) - 1) % len(PALETTE)]
            if mask.shape == (h, w):
                tint = image[mask > 0].astype(np.float32) * 0.6 + np.float32(color) * 0.4
                image[mask > 0] = tint.astype(np.uint8)
            lines = [np.int32(c * (w, h)) for c in cs]
            cv2.polylines(image, lines, True, color, 2, cv2.LINE_AA)
        return image
