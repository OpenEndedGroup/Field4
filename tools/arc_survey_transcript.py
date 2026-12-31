"""Generate Field's Arc Survey starting point from the same files as the private launcher."""
from pathlib import Path
from textwrap import indent

ROOT = Path(__file__).resolve().parents[1]
ARC = ROOT / 'optional/kosmickrisp-mesh/arc-survey'
TRANSCRIPT = ROOT / 'dev_docs/agents/transcripts/arc_survey.yaml'
BOXES = [
    ('renderer', '1   /   Launch renderer', None, 80, 75),
    ('samples', '2   /   Polyline samples', 'renderer', 80, 235),
    ('draw', '3   /   Fit and draw', 'samples', 80, 395),
    ('report', '4   /   Check GPU fits', 'draw', 80, 555),
    ('meter', '5   /   Measure scene rate', 'draw', 500, 555),
]


def sources(alias):
    props = {'code': ARC / (alias + '.kt')}
    if alias == 'draw':
        props.update({stage: ARC / (stage + '.glsl') for stage in ('task', 'mesh', 'fragment')})
    return props


def transcript():
    text = """# Regenerate with uv run python tools/arc_survey_transcript.py
name: arc_survey
description: >-
  Fit a moving 3D polyline with lines, circular arcs and quadratics on the GPU.
  Start Field with the experimental KosmicKrisp mesh driver on Apple silicon.
  Launch boxes 1, 2 and 3 in order. Select box 3 for the Fit controls.
docs:
  - page: afield_four_graphics.md#arc-survey-on-apple-silicon
    why: "Arc Survey on Apple silicon covers installation, the task shader and the child meshes."
operations:
"""
    for alias, name, parent, x, y in BOXES:
        text += f"""  - create:
      box: {alias}
      name: "{name}"
      frame: {{x: {x}.0, y: {y}.0, w: 360.0, h: 92.0}}
      properties:
"""
        for prop, path in sources(alias).items():
            text += f"        {prop}: |\n" + indent(path.read_text().rstrip() + '\n', ' ' * 10)
        if parent:
            text += f"  - connect: {{parent: {parent}, child: {alias}}}\n"
    for alias in ('renderer', 'samples', 'draw'):
        text += f"  - launch: {{box: {alias}, property: code}}\n  - await: {{wait: pending}}\n"
    return text


if __name__ == '__main__':
    TRANSCRIPT.write_text(transcript())
