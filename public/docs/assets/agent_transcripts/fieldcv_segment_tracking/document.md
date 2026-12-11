# Field Document: fieldcv_segment_tracking

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 6 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole" "mainLanguage"]}
```

## 1. outlines

<!-- field-box id="seg_outlines" index="0" -->

```edn [field-box id="seg_outlines" role="properties"]
{"id" "seg_outlines" "index" 0 "name" "outlines" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "outlines" "_tombstone" false "frame" #afield/rect [380.0 220.0 280.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "seg_outlines_vertex_.glsl" "lines" 8 "characters" 180 "sha256" "0bd6c935c9fce99edf28a10dc952940e2f089f3f8a99d1b859413d262c04993a"} {"name" "fragment" "language" "glsl" "path" "seg_outlines_fragment_.glsl" "lines" 6 "characters" 128 "sha256" "266a49ce9f7ffbf8e66aba80ea26b4eda2eb0c3ba9e687bc149512c66c04226f"} {"name" "code" "language" "kotlin" "path" "seg_outlines_code_.kt" "lines" 42 "characters" 1636 "sha256" "8e06f300191655aee492427de2890cad34175f08fc11ed00ac016e5703990383"}]}
```

```glsl [field-property box="seg_outlines" name="vertex" path="seg_outlines_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec4 col;
layout(location = 0) out vec4 fcol;
void main() {
    fcol = col;
    gl_Position = vec4(pos, 1);
}
```

```glsl [field-property box="seg_outlines" name="fragment" path="seg_outlines_fragment_.glsl"]
#version 450
layout(location = 0) in vec4 fcol;
layout(location = 0) out vec4 uFragColor;
void main() {
    uFragColor = fcol;
}
```

```kotlin [field-property box="seg_outlines" name="code" path="seg_outlines_code_.kt"]
val outlines = NumpyShared.lines("outlines")

var module = moduleHere {}
var m = Mesh()
module += m named "overlay"
renderer += module

val width = 0.004 // half the line's width, in NDC: about four pixels across a 1000-pixel window

fun segments(l: List<FLine>) = l.flatMap { it.nodes.zipWithNext() }

frames {
    while (frame()) {
        val segs = segments(outlines.lines()).map { it to vec(1.0, 0.85, 0.2, 1.0) }
        if (segs.isEmpty()) {
            // Empty detections must clear the previous frame's overlay.
            m.resize(0, 0)
            continue
        }
        // each segment is a thin quad, two triangles, since GPU lines are a single pixel wide
        m.set(4 * segs.size, 2 * segs.size) {
            for ((i, s) in segs.withIndex()) {
                val (ab, c) = s
                // image (u, v), v down, to Field's y-up NDC (2u - 1, 1 - 2v)
                val ax = 2 * ab.first.to.x - 1
                val ay = 1 - 2 * ab.first.to.y
                val bx = 2 * ab.second.to.x - 1
                val by = 1 - 2 * ab.second.to.y
                val len = maxOf(Math.hypot((bx - ax).toDouble(), (by - ay).toDouble()), 1e-6)
                val nx = -(by - ay) / len * width
                val ny = (bx - ax) / len * width
                pos.add(ax + nx, ay + ny, 0.1)
                pos.add(ax - nx, ay - ny, 0.1)
                pos.add(bx - nx, by - ny, 0.1)
                pos.add(bx + nx, by + ny, 0.1)
                4 { col.add(c.x, c.y, c.z, c.w) }
                tri.add(4 * i, 4 * i + 1, 4 * i + 2)
                tri.add(4 * i, 4 * i + 2, 4 * i + 3)
            }
        }
    }
}
```

## 2. python

<!-- field-box id="seg_python_root" index="1" -->

```edn [field-box id="seg_python_root" role="properties"]
{"id" "seg_python_root" "index" 1 "name" "python" "parents" ["root"] "children" ["seg_source" "seg_add"] "properties" {"children" #{#afield/box "seg_source" #afield/box "seg_add"} "parents" #{#afield/box "root"} "name" "python" "_tombstone" false "frame" #afield/rect [40.0 200.0 200.0 60.0] "mainLanguage" "python"} "blockProperties" []}
```

## 3. click to track

<!-- field-box id="seg_source" index="2" -->

```edn [field-box id="seg_source" role="properties"]
{"id" "seg_source" "index" 2 "name" "click to track" "parents" ["root" "seg_python_root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "seg_python_root"} "name" "click to track" "_tombstone" false "frame" #afield/rect [40.0 300.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "seg_source_code_.kt" "lines" 23 "characters" 828 "sha256" "f7c5b6dd8330b1fcbab44f3a85d4c2b0d3bd8abcc44c6cb8fb20fd6831382bb5"}]}
```

```kotlin [field-property box="seg_source" name="code" path="seg_source_code_.kt"]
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
```

## 4. camera quad

<!-- field-box id="seg_camera_quad" index="3" -->

```edn [field-box id="seg_camera_quad" role="properties"]
{"id" "seg_camera_quad" "index" 3 "name" "camera quad" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "camera quad" "_tombstone" false "frame" #afield/rect [380.0 80.0 280.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "seg_camera_quad_vertex_.glsl" "lines" 8 "characters" 176 "sha256" "dd2d7db69ea2fe8c1252e0afb598cd6fa5a61674c267dbf9b0ac891393037ed2"} {"name" "fragment" "language" "glsl" "path" "seg_camera_quad_fragment_.glsl" "lines" 7 "characters" 213 "sha256" "12c91dc5eb2d2d10c52d778f537a732fa56030a1e04c7a6090e8794054eda5ff"} {"name" "code" "language" "kotlin" "path" "seg_camera_quad_code_.kt" "lines" 13 "characters" 396 "sha256" "a2a9ef72599918bd6679ad479edf18936e8b8d113cb37727ce0f950225c1e61b"}]}
```

```glsl [field-property box="seg_camera_quad" name="vertex" path="seg_camera_quad_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec2 tc;
layout(location = 0) out vec2 ftc;
void main() {
    ftc = tc;
    gl_Position = vec4(pos, 1);
}
```

```glsl [field-property box="seg_camera_quad" name="fragment" path="seg_camera_quad_fragment_.glsl"]
#version 450
layout(location = 0) in vec2 ftc;
layout(location = 0) out vec4 uFragColor;
layout(set = 0, binding = 0) uniform sampler2D camera;
void main() {
    uFragColor = vec4(texture(camera, ftc).rgb, 1.0);
}
```

```kotlin [field-property box="seg_camera_quad" name="code" path="seg_camera_quad_code_.kt"]
prop<LoadedTexture>(camera) = NumpyShared.image("camera").texture()

var module = moduleHere {}
var m = Mesh()
module += m named "camera quad"
renderer += module

// the image fills the window. Field's NDC is y-up, image v is y-down: v = 0 is the top edge
m.set(4, 6) {
    pos.add(-1, -1, 0.9, 1, -1, 0.9, 1, 1, 0.9, -1, 1, 0.9)
    tc.add(0, 1, 1, 1, 1, 0, 0, 0)
    tri.add(0, 1, 2, 0, 2, 3)
}
```

## 5. add an object

<!-- field-box id="seg_add" index="4" -->

```edn [field-box id="seg_add" role="properties"]
{"id" "seg_add" "index" 4 "name" "add an object" "parents" ["root" "seg_python_root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "seg_python_root"} "name" "add an object" "_tombstone" false "frame" #afield/rect [40.0 440.0 300.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "seg_add_code_.kt" "lines" 3 "characters" 181 "sha256" "c8b8cae5f847a7c4660923f12c783c48808d997251a651e6ed8f9a47876e7cf2"}]}
```

```kotlin [field-property box="seg_add" name="code" path="seg_add_code_.kt"]
# a second object, seeded while the pipeline runs: the white block at the right of the stage
box_id = seg.add(point=(0.79, 0.73))
print("tracking", box_id, "with", seg.description)
```

## 6. click to seed

<!-- field-box id="seg_clicks" index="5" -->

### Narrative

From `code`

a left click on the render window seeds a new object in the Python box's Segment

```edn [field-box id="seg_clicks" role="properties"]
{"id" "seg_clicks" "index" 5 "name" "click to seed" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "click to seed" "_tombstone" false "frame" #afield/rect [380.0 360.0 280.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "seg_clicks_code_.kt" "lines" 18 "characters" 661 "sha256" "7c9e1e3b27c24b7216edd1d51c1986c05e1b056e4b6ae2ef087a15dea34b3581"}]}
```

```kotlin [field-property box="seg_clicks" name="code" path="seg_clicks_code_.kt"]
// a left click on the render window seeds a new object in the Python box's Segment
val clicks = NumpyShared.lines("clicks")
val taken = mutableListOf<Vec2>()

MouseEvents(renderer).onDown("left", "seed") { e ->
    // the camera quad fills the window, so the click's place in the window is its place in the image
    taken += e.uv
    clicks.reserve(taken.size, 1)
    val points = clicks.points().data
    for ((i, p) in taken.withIndex()) {
        points.put(2 * i, p.x)
        points.put(2 * i + 1, p.y)
    }
    clicks.counts().data.put(0, taken.size)
    clicks.publish(taken.size, 1)
    println("click ${taken.size} at ${e.uv}")
    DownResult.Keep
}
```

