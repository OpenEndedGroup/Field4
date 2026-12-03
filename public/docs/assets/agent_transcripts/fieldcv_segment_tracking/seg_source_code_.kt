import numpy as np
import fieldcv as cv4
from fieldcv import field

# EdgeTAM on the GPU (MPS) when it can; needs the optional track group: uv sync --inexact --group track
seg = cv4.Segment()
dancer = seg.add(point=(0.5, 0.5))  # seed: the dancer, at the middle of the first frame
camera = field.image("camera", 360, 480)
outlines = field.lines("outlines")


clicks = field.clicks("clicks")  # filled by the "click to seed" box: click the render window


def publish(r):
    for point in clicks.new():  # each click seeds a new object on the next frame
        seg.add(point=point)
    camera.write(r["frame"].image)
    # close each outline, so the overlay draws its last edge too
    outlines.publish([np.vstack([c, c[:1]]) for c in r["outlines"]])


p = cv4.Pipeline(cv4.sample("serpentine"), seg, on_result=publish).start()
