import json
import os
import tempfile
import fieldcv as cv4
from fieldcv import vlm

# Each shot's middle frame goes to a vision model with the definitions the rules use. The model is
# the registration the "Film shot namer" use resolves to on Field's LLMs page; name one to compare,
# for instance registration="local". Answers are cached, so a second run asks again only for failures.
registration = None
key = json.load(open(os.path.join(os.path.dirname(cv4.sample_path("charade")), "shot_labels.json")))["films"]
cache = os.path.join(tempfile.gettempdir(), "field_film_shots_vlm.json")

rows = []
for film in ("cemetery", "newsroom", "charade"):
    names = vlm.name_shots(cv4.sample_path(film), registration=registration, cache=cache)
    right = sum(n.size == label for n, label in zip(names, key[film]["size"]))
    rows.append(f"{film}: {right} of {len(names)} sizes match the labels")
    for i, (n, label) in enumerate(zip(names, key[film]["size"])):
        if n.size != label:
            rows.append(f"  shot {i}: model {n.size}, label {label}: {n.subject}; {n.reason}{n.error}")
print(f"asked {names[0].registration} ({names[0].model})")
print("\n".join(rows))
