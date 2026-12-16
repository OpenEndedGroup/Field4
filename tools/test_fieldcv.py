"""Unit tests for `python/fieldcv`, the optional computer vision package for Python boxes.

Every test builds its own synthetic frames, so the expected answers are known exactly and no camera,
movie or network is involved. The suite needs the optional `cv` dependency group and skips, saying
so, without it:

    uv run --project . --group cv python -m unittest tools/test_fieldcv.py

The mediapipe tests also need the model files; they run only when those are already cached (see
`fieldcv.models`), because a unit test must not download 30 MB.
"""

from __future__ import annotations

import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "python"))

try:
    import cv2
    import numpy as np
    import fieldcv as cv4
    from fieldcv import models
except ImportError as e:  # the cv group is optional
    MISSING = f"fieldcv needs the optional cv dependency group ({e}); `uv sync --inexact --group cv`"
else:
    MISSING = None

W, H = 320, 240


def frames(images):
    return [cv4.Frame(img, i, i * 20) for i, img in enumerate(images)]


def textured(seed=1):
    rng = np.random.default_rng(seed)
    noise = rng.integers(0, 255, (H // 8, W // 8), np.uint8)
    return cv2.cvtColor(cv2.resize(noise, (W, H), interpolation=cv2.INTER_CUBIC), cv2.COLOR_GRAY2BGR)


def blank(value=200):
    return np.full((H, W, 3), value, np.uint8)


@unittest.skipIf(MISSING, MISSING or "")
class Foreground(unittest.TestCase):
    def test_luma_key_centroid_and_contour_are_normalized(self):
        img = blank()
        cv2.rectangle(img, (80, 60), (159, 119), (0, 0, 0), -1)  # 80x60 dark block
        out = cv4.LumaKey(contours=True)(frames([img])[0])
        np.testing.assert_allclose(out["centroid"], [119.5 / W, 89.5 / H], atol=1e-3)
        self.assertAlmostEqual(out["coverage"], 80 * 60 / (W * H), places=4)
        self.assertEqual(len(out["contours"]), 1)
        xs, ys = out["contours"][0][:, 0], out["contours"][0][:, 1]
        self.assertAlmostEqual(xs.min(), 80 / W, places=3)
        self.assertAlmostEqual(ys.max(), 119 / H, places=3)

    def test_empty_mask_gives_none_not_nan(self):
        out = cv4.LumaKey(contours=True)(frames([blank()])[0])
        self.assertIsNone(out["centroid"])
        self.assertEqual(out["contours"], [])
        self.assertNotIn("NaN", json.dumps(cv4.jsonable(out)))

    def test_min_area_is_a_fraction_of_the_frame(self):
        img = blank()
        cv2.rectangle(img, (10, 10), (13, 13), (0, 0, 0), -1)  # 16 px, 0.02% of the frame
        cv2.rectangle(img, (100, 100), (199, 199), (0, 0, 0), -1)
        self.assertEqual(len(cv4.LumaKey(contours=True, min_area=0.001)(frames([img])[0])["contours"]), 1)

    def test_background_finds_what_arrives(self):
        bg = cv4.Background("MOG2", contours=True)
        still = textured()
        for f in frames([still] * 30):
            bg(f)
        moved = still.copy()
        cv2.rectangle(moved, (200, 40), (279, 119), (255, 255, 255), -1)
        out = bg(cv4.Frame(moved, 30, 600))
        np.testing.assert_allclose(out["centroid"], [239.5 / W, 79.5 / H], atol=0.03)
        self.assertGreater(out["coverage"], 0.05)


@unittest.skipIf(MISSING, MISSING or "")
class Motion(unittest.TestCase):
    def shifted(self, n=6, dx=3):
        base = textured()
        m = lambda k: np.float32([[1, 0, k * dx], [0, 1, 0]])
        return frames([cv2.warpAffine(base, m(k), (W, H), borderMode=cv2.BORDER_REFLECT) for k in range(n)])

    def test_flow_sees_rightward_motion(self):
        flow = cv4.Flow()
        for f in self.shifted():
            out = flow(f)
        self.assertEqual(out["flow"].shape, (H, W, 2))
        self.assertAlmostEqual(out["mean_motion"][0] * W, 3.0, delta=0.6)
        self.assertAlmostEqual(out["mean_motion"][1] * H, 0.0, delta=0.4)

    def test_tracks_follow_the_motion_and_keep_ids(self):
        tracks = cv4.Tracks(length=4)
        first = tracks(self.shifted()[0])
        self.assertGreater(len(first["tracks"]), 10)
        for f in self.shifted()[1:]:
            out = tracks(f)
        long = [t for t in out["tracks"] if len(t) == 4]
        self.assertGreater(len(long), 10)
        dx = np.median([(t[-1, 0] - t[0, 0]) * W for t in long])
        self.assertAlmostEqual(dx, 9.0, delta=1.0)  # three steps of 3 px
        self.assertEqual(len(out["ids"]), len(set(out["ids"].tolist())))
        self.assertTrue(set(first["ids"].tolist()) & set(out["ids"].tolist()))


@unittest.skipIf(MISSING, MISSING or "")
class Shapes(unittest.TestCase):
    def test_lines_find_a_drawn_segment(self):
        img = blank(0)
        cv2.line(img, (40, 200), (280, 40), (255, 255, 255), 3)
        seg = cv4.Lines()(frames([img])[0])["segments"]
        self.assertGreaterEqual(len(seg), 1)
        longest = max(seg, key=lambda s: np.hypot(*((s[1] - s[0]) * (W, H))))
        ends = sorted(map(tuple, np.round(longest * (W, H))))
        np.testing.assert_allclose(ends, [(40, 200), (280, 40)], atol=6)

    def test_circles_find_a_drawn_circle(self):
        img = blank(0)
        cv2.circle(img, (160, 120), 30, (255, 255, 255), 3)
        c = cv4.Circles()(frames([img])[0])["circles"]
        self.assertGreaterEqual(len(c), 1)
        np.testing.assert_allclose(c[0] * (W, H, W), [160, 120, 30], atol=3)


@unittest.skipIf(MISSING, MISSING or "")
class Shots(unittest.TestCase):
    def test_cuts_are_found_and_a_pan_is_not_one(self):
        """Three shots of 30 frames: a pan across stripes, then a jump to a dark frame, then a bright one."""
        rng = np.random.default_rng(1)
        stripes = np.tile((np.arange(4 * W) // 32 % 2 * 200 + 20).astype(np.uint8), (H, 1))
        frames = [cv2.cvtColor(stripes[:, 2 * i:2 * i + W], cv2.COLOR_GRAY2BGR) for i in range(30)]
        frames += [np.full((H, W, 3), 40, np.uint8) + rng.integers(0, 6, (H, W, 3), dtype=np.uint8) for _ in range(30)]
        frames += [np.full((H, W, 3), 210, np.uint8) + rng.integers(0, 6, (H, W, 3), dtype=np.uint8) for _ in range(30)]
        with tempfile.TemporaryDirectory() as d:
            path = f"{d}/three.avi"
            writer = cv2.VideoWriter(path, cv2.VideoWriter_fourcc(*"MJPG"), 24, (W, H))
            for f in frames:
                writer.write(f)
            writer.release()
            shots = cv4.find_shots(path)
        self.assertEqual([s.start for s in shots], [0, 30, 60])
        self.assertAlmostEqual(shots[1].seconds, 30 / 24, places=3)


@unittest.skipIf(MISSING, MISSING or "")
class Gpu(unittest.TestCase):
    def test_a_seated_figure_cut_at_the_hips_is_placed_by_its_visible_joints(self):
        """YOLO keypoints from the head to the hips, the knees off the frame: the fitted knees fall below it."""
        from fieldcv import gpu
        kp = np.zeros((17, 3))
        for k, y in {0: 0.30, 1: 0.27, 2: 0.27, 5: 0.45, 6: 0.45, 11: 0.85, 12: 0.85}.items():
            kp[k] = (0.5, y, 0.9)
        pose, vis = gpu.to_mediapipe(np.array([0.3, 0.2, 0.7, 1.0]), kp)
        self.assertAlmostEqual(float(pose[23, 1]), 0.85, places=5)  # a seen hip keeps YOLO's position
        self.assertGreater(float(pose[25, 1]), 1.0)                 # the knees are below the frame
        self.assertEqual(float(vis[25]), 0.0)
        self.assertLess(float(pose[11, 1]), float(pose[23, 1]))      # shoulders above hips

    def test_frame_edges_from_landmarks_box_and_mask(self):
        """A head-and-shoulders figure off the right edge: right and bottom, and a box or mask adds the rest."""
        pose = np.full((33, 3), 0.5)
        pose[:, 0] = 0.8
        pose[[2, 5], 1] = 0.30
        pose[[9, 10], 1] = 0.38
        pose[[11, 12], 1] = 0.6
        pose[12, 0] = 1.1                       # one shoulder past the right edge
        pose[23:, 1] = 1.3                      # hips and below under the frame
        vis = np.ones(33)
        self.assertEqual(cv4.frame_edges(pose, vis), {"right", "bottom"})
        pose[[2, 5], 1] = 0.08                  # eyes high: the head's top is cut
        pose[[9, 10], 1] = 0.16
        self.assertIn("top", cv4.frame_edges(pose, vis))
        self.assertIn("left", cv4.frame_edges(pose, vis, box=np.array([0.0, 0.2, 0.9, 1.0])))
        mask = np.zeros((10, 10), bool)
        mask[4, 0] = True
        self.assertIn("left", cv4.frame_edges(pose, vis, mask=mask))
        people = cv4.ShotPeople(cv4.Shot(0, 0, 1, 24.0), 0, np.zeros((4, 4, 3), np.uint8),
                                pose[None].astype(np.float32), np.zeros((1, 33, 3), np.float32), vis[None])
        self.assertEqual(people.edges, [cv4.frame_edges(pose, vis)])

    def test_the_answer_key_matches_the_shot_counts(self):
        import json, os
        key = json.load(open(os.path.join(os.path.dirname(cv4.sample_path("charade")), "shot_labels.json")))
        self.assertEqual({f: len(v["size"]) for f, v in key["films"].items()}, {"cemetery": 22, "newsroom": 9, "charade": 50})


@unittest.skipIf(MISSING, MISSING or "")
class VisionModelNamer(unittest.TestCase):
    """fieldcv.vlm without a live model: the transport is a fixture."""

    def setUp(self):
        import os
        self.folder = tempfile.TemporaryDirectory()
        path = Path(self.folder.name) / "llms.json"
        path.write_text(json.dumps({"version": 1, "registrations": {
            "fixture": {"provider": "local", "model": "fixture-vl", "baseUrl": "http://127.0.0.1:9/v1"}},
            "uses": {"ai4.film-shots": "fixture"}}))
        self.old = os.environ.get("AFIELD_LLMS_FILE")
        os.environ["AFIELD_LLMS_FILE"] = str(path)

    def tearDown(self):
        import os
        if self.old is None:
            os.environ.pop("AFIELD_LLMS_FILE", None)
        else:
            os.environ["AFIELD_LLMS_FILE"] = self.old
        self.folder.cleanup()

    def test_parse_answer_reads_fenced_json_and_normalises_names(self):
        from fieldcv import vlm
        got = vlm.parse_answer('Here:\n```json\n{"size": "ms", "angle": "eye level", "subject": "a man", "reason": "waist"}\n```')
        self.assertEqual((got["size"], got["angle"]), ("M", "EyeLevel"))
        self.assertEqual(vlm.parse_answer('{"size": "-", "angle": "Low"}')["angle"], "-")
        with self.assertRaises(ValueError):
            vlm.parse_answer('{"size": "huge"}')
        with self.assertRaises(ValueError):
            vlm.parse_answer("no idea")

    def test_name_frame_resolves_the_use_and_sends_one_png(self):
        from fieldcv import vlm
        seen = {}

        def ask(name, reg, png, timeout):
            seen.update(name=name, model=reg["model"], png=png[:8])
            return vlm.VlmShotName("", "", registration=name, raw='{"size": "MCU", "angle": "High", "subject": "her", "reason": "chest"}')

        got = vlm.name_frame(blank(), ask=ask)
        self.assertEqual((got.size, got.angle, got.registration), ("MCU", "High", "fixture"))
        self.assertEqual(seen["png"], b"\x89PNG\r\n\x1a\n")

    def test_a_failed_or_unreadable_answer_is_a_question_mark_not_an_exception(self):
        from fieldcv import vlm

        def broken(*_):
            raise OSError("refused")

        self.assertEqual(vlm.name_frame(blank(), ask=broken).size, "?")
        self.assertIn("refused", vlm.name_frame(blank(), ask=broken).error)
        prose = vlm.name_frame(blank(), ask=lambda n, *_: vlm.VlmShotName("", "", registration=n, raw="a medium shot"))
        self.assertEqual((prose.size, prose.raw), ("?", "a medium shot"))
        with self.assertRaises(KeyError):
            vlm.name_frame(blank(), registration="nobody")


@unittest.skipIf(MISSING, MISSING or "")
class Sources(unittest.TestCase):
    def test_images_are_sorted_and_timed_by_fps(self):
        with tempfile.TemporaryDirectory() as d:
            for i in (2, 0, 1):
                cv2.imwrite(f"{d}/f_{i}.png", blank(i * 50))
            got = list(cv4.Images(f"{d}/f_*.png", fps=25, shrink=0.5))
        self.assertEqual([f.image[0, 0, 0] for f in got], [0, 50, 100])
        self.assertEqual([f.time_ms for f in got], [0, 40, 80])
        self.assertEqual(got[0].image.shape, (H // 2, W // 2, 3))

    def test_cli_writes_one_json_object_per_frame(self):
        with tempfile.TemporaryDirectory() as d:
            for i in range(3):
                img = blank()
                cv2.rectangle(img, (20 + 10 * i, 20), (60 + 10 * i, 60), (0, 0, 0), -1)
                cv2.imwrite(f"{d}/f_{i}.png", img)
            run = subprocess.run([sys.executable, "-m", "fieldcv", "--source", f"{d}/f_*.png", "--shrink", "1",
                                  "--luma", "--contours", "--tracks"], cwd=ROOT / "python",
                                 capture_output=True, text=True, check=True)
        rows = [json.loads(line) for line in run.stdout.splitlines()]
        self.assertEqual([r["index"] for r in rows], [0, 1, 2])
        self.assertEqual(len(rows[2]["contours"]), 1)
        self.assertIn("tracks", rows[0])
        self.assertNotIn("mask", rows[0])


@unittest.skipIf(MISSING, MISSING or "")
class Samples(unittest.TestCase):
    def test_every_sample_decodes_and_loops(self):
        for name in cv4.SAMPLES:
            with self.subTest(name):
                src = cv4.sample(name)
                frames_seen = [next(src) for _ in range(12)]  # muybridge has 9 frames, so this loops
                self.assertEqual(frames_seen[0].image.ndim, 3)
                self.assertEqual([f.index for f in frames_seen], list(range(12)))
                src.close()

    def test_pipeline_draw_paints_every_detector(self):
        p = cv4.Pipeline(cv4.sample("machines"), cv4.Tracks(), cv4.Flow())
        p.step()
        r = p.step()
        drawn = p.draw(r)
        self.assertEqual(drawn.shape, r["frame"].image.shape)
        self.assertGreater(int(np.abs(drawn.astype(int) - r["frame"].image).sum()), 0)
        p.close()


def _cached(key):
    return MISSING is None and (models.model_dir() / models.MODELS[key].filename).exists()


@unittest.skipIf(MISSING, MISSING or "")
class Landmarks(unittest.TestCase):
    """mediapipe on frames with nobody in them: the shapes of "nothing found" are part of the API."""

    @unittest.skipUnless(_cached("hand") if not MISSING else False, "hand model not cached")
    def test_no_hands_is_an_empty_but_shaped_array(self):
        # Close it here: a landmarker left to the garbage collector runs mediapipe's close() from
        # __del__ on whatever thread collects it, and that close can wait forever on its own
        # dispatcher — it hung checkPythonTools inside tools.test_refactor on 2026-10-21.
        h = cv4.Hands()
        self.addCleanup(h.close)
        out = h(frames([blank()])[0])
        self.assertEqual(out["hands"].shape, (0, 21, 3))
        self.assertEqual(out["handedness"], [])

    @unittest.skipUnless(_cached("pose_lite") if not MISSING else False, "pose model not cached")
    def test_no_pose_is_an_empty_but_shaped_array(self):
        p = cv4.Pose(model="lite")
        out = p(frames([blank()])[0])
        self.assertEqual(out["poses"].shape, (0, 33, 3))
        self.assertEqual(out["visibility"].shape, (0, 33))
        p.close()

    def test_edges_pairs_points_by_connection(self):
        pts = np.arange(2 * 4 * 3, dtype=np.float32).reshape(2, 4, 3)
        e = cv4.edges(pts, np.array([[0, 1], [2, 3]]))
        self.assertEqual(len(e), 4)
        np.testing.assert_array_equal(e[1], pts[0, [2, 3], :2])


def square_on_texture(x, y, size=60):
    img = textured(3)
    cv2.rectangle(img, (x, y), (x + size, y + size), (30, 200, 240), -1)
    return img


def check_segment_contract(test, seg, seeded_ids):
    """Every Segment backend returns the same shapes, with the seeded IDs on every frame."""
    for i in range(6):
        x = 60 + 8 * i
        r = seg(cv4.Frame(square_on_texture(x, 80), i, i * 40))
        test.assertEqual(r["ids"].dtype, np.int64)
        test.assertEqual(r["ids"].tolist(), seeded_ids)
        test.assertEqual(r["masks"].shape, (len(seeded_ids), H, W))
        test.assertEqual(r["bboxes"].shape, (len(seeded_ids), 4))
        test.assertEqual(len(r["contours"]), len(seeded_ids))
        test.assertTrue(all(c.dtype == np.float32 and c.shape[1] == 2 for c in r["outlines"]))
    return r, x


@unittest.skipIf(MISSING, MISSING or "")
class SegmentWithoutTorch(unittest.TestCase):
    def test_fieldcv_imports_and_segment_explains_itself_without_torch(self):
        code = ("import sys; sys.modules['torch'] = None; sys.modules['transformers'] = None; "
                f"sys.path.insert(0, {str(ROOT / 'python')!r}); import fieldcv as cv4\n"
                "try:\n    cv4.Segment()\nexcept ImportError as e:\n    print('IMPORTERROR', e)")
        out = subprocess.run([sys.executable, "-c", code], capture_output=True, text=True, timeout=120)
        self.assertEqual(out.returncode, 0, out.stderr)
        self.assertIn("IMPORTERROR", out.stdout)
        self.assertIn("--group track", out.stdout)

    def test_classical_stand_in_keeps_the_contract(self):
        seg = cv4.Segment(backend="classical")
        seg.add(box=(60 / W, 80 / H, 120 / W, 140 / H))
        r, x = check_segment_contract(self, seg, [1])
        x0, y0, x1, y1 = r["bboxes"][0]
        self.assertAlmostEqual((x0 + x1) / 2 * W, x + 30, delta=25)

    def test_add_hands_out_stable_ids(self):
        seg = cv4.Segment(backend="classical")
        self.assertEqual([seg.add(point=(0.2, 0.2)), seg.add(point=(0.6, 0.6))], [1, 2])
        self.assertEqual(seg.add(point=(0.3, 0.3), id=1, positive=False), 1)
        with self.assertRaises(ValueError):
            seg.add()


def _cached_edgetam(device="cpu"):
    """EdgeTAM, only when torch, transformers and the weights are already here: no downloads."""
    import os
    os.environ.setdefault("HF_HUB_OFFLINE", "1")
    try:
        return cv4.Segment(device=device)
    except Exception:  # noqa: BLE001 - any missing piece means skip
        return None


@unittest.skipIf(MISSING, MISSING or "")
class SegmentModel(unittest.TestCase):
    def test_edgetam_follows_a_clicked_square(self):
        seg = _cached_edgetam()
        if seg is None:
            self.skipTest("EdgeTAM needs the track group and cached weights (yonigozlan/EdgeTAM-hf)")
        seg.add(point=(90 / W, 110 / H))
        r, x = check_segment_contract(self, seg, [1])
        x0, y0, x1, y1 = r["bboxes"][0]
        self.assertAlmostEqual((x0 + x1) / 2 * W, x + 30, delta=12)
        self.assertAlmostEqual(r["areas"][0], 60 * 60 / (W * H), delta=0.03)


    def test_two_segments_on_two_threads_do_not_abort_the_process(self):
        # Re-running a Field box builds a new Segment while the old pipeline's thread is mid-frame.
        # On MPS that used to abort the process (a Metal command-buffer assertion), taking Field
        # with it. Two models stepping at once, on the default device, must simply both finish.
        import threading
        first = _cached_edgetam(device=None)
        if first is None:
            self.skipTest("EdgeTAM needs the track group and cached weights (yonigozlan/EdgeTAM-hf)")
        segments = [first, _cached_edgetam(device=None)]
        done, errors = [], []

        def run(seg):
            try:
                seg.add(point=(90 / W, 110 / H))
                for i in range(4):
                    seg(cv4.Frame(square_on_texture(60 + 8 * i, 80), i, i * 40))
                done.append(seg)
            except Exception as e:  # noqa: BLE001 - reported below
                errors.append(e)

        threads = [threading.Thread(target=run, args=(s,)) for s in segments]
        for t in threads:
            t.start()
        for t in threads:
            t.join(300)
        self.assertEqual(errors, [])
        self.assertEqual(len(done), 2)


if __name__ == "__main__":
    unittest.main()
