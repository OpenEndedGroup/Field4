import base64, json, os, tempfile
import cv2
import fieldcv as cv4

# Three three-minute public-domain excerpts that come with fieldcv. I named the shots of the first
# two while building the classifier; Charade I named before anything ran on it, to test on.
films = [
    ("cemetery", "Night of the Living Dead (George A. Romero, 1968), 3:20 to 6:20"),
    ("newsroom", "His Girl Friday (Howard Hawks, 1940), 4:00 to 7:00"),
    ("charade", "Charade (Stanley Donen, 1963), 4:20 to 7:20"),
]


def people(found):
    return [dict(pose=p[:, :2].tolist(), world=w.tolist(), visibility=v.tolist())
            for p, w, v in zip(found.poses, found.world_poses, found.visibility)]


out = []
summary = []
for name, title in films:
    path = cv4.sample_path(name)
    shots = cv4.find_shots(path)                                         # split at hard cuts
    first = cv4.shot_people(path, shots, samples=5, fallbacks=False)    # the first version
    if cv4.gpu.available():  # an NVIDIA GPU and the cv-gpu group: YOLO looks again where mediapipe finds no one
        found = cv4.gpu.shot_people(path, shots)
    else:
        found = cv4.shot_people(path, shots)                             # more frames, tiles, face, lines
    rows = []
    for f, before in zip(found, first):
        thumb = cv2.resize(f.image, (160, 120), interpolation=cv2.INTER_AREA)
        jpeg = base64.b64encode(cv2.imencode(".jpg", thumb, [cv2.IMWRITE_JPEG_QUALITY, 75])[1]).decode()
        still = cv2.resize(f.image, (480, round(480 * f.image.shape[0] / f.image.shape[1])), interpolation=cv2.INTER_AREA)
        frame = base64.b64encode(cv2.imencode(".jpg", still, [cv2.IMWRITE_JPEG_QUALITY, 85])[1]).decode()
        rows.append(dict(
            start=f.shot.start_seconds, seconds=f.shot.seconds, thumb=jpeg, frame=frame,
            before=people(before), people=people(f), tiled=f.tiled,
            # Angle cues: the camera's tilt only when six or more upright lines agreed on it.
            camera=f.camera_pitch if f.pitch_lines >= 6 else None,
            head=f.face[2] if f.face else None,
        ))
    out.append(dict(name=name, title=title, shots=rows))
    summary.append(f"{title}: {len(shots)} shots, a person found in {sum(1 for r in rows if r['people'])}"
                   f" (first version {sum(1 for r in rows if r['before'])})")
summary.append("people found with " + ("mediapipe, and YOLO on the GPU where it finds no one" if cv4.gpu.available() else "mediapipe"))

# The Kotlin box beside this one reads the shots from here.
# The labelling box saves your names for the shots beside the films, in shot_labels_mine.json.
labels = os.path.join(os.path.dirname(cv4.sample_path("charade")), "shot_labels_mine.json")
with open(os.path.join(tempfile.gettempdir(), "field_film_shots.json"), "w") as file:
    json.dump(dict(films=out, labels=labels), file)
print("\n".join(summary))
