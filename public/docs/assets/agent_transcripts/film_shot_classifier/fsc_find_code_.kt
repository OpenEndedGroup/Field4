import base64, json, os, tempfile
import cv2
import fieldcv as cv4

# Two three-minute public-domain excerpts that come with fieldcv: a horror film cut into many
# shots, and a comedy staged in long takes.
films = [
    ("cemetery", "Night of the Living Dead (George A. Romero, 1968), 3:20 to 6:20"),
    ("newsroom", "His Girl Friday (Howard Hawks, 1940), 4:00 to 7:00"),
]

out = []
summary = []
for name, title in films:
    path = cv4.sample_path(name)
    shots = cv4.find_shots(path)              # split at hard cuts
    found = cv4.shot_people(path, shots)      # pose landmarks for everyone, largest first
    rows = []
    for f in found:
        thumb = cv2.resize(f.image, (240, 180), interpolation=cv2.INTER_AREA)
        jpeg = base64.b64encode(cv2.imencode(".jpg", thumb, [cv2.IMWRITE_JPEG_QUALITY, 80])[1]).decode()
        rows.append(dict(
            start=f.shot.start_seconds, seconds=f.shot.seconds, thumb=jpeg,
            people=[dict(pose=p[:, :2].tolist(), world=w.tolist()) for p, w in zip(f.poses, f.world_poses)],
        ))
    out.append(dict(name=name, title=title, shots=rows))
    summary.append(f"{title}: {len(shots)} shots, a person found in {sum(1 for r in rows if r['people'])}")

# The Kotlin box beside this one reads the shots from here.
with open(os.path.join(tempfile.gettempdir(), "field_film_shots.json"), "w") as file:
    json.dump(out, file)
print("\n".join(summary))
