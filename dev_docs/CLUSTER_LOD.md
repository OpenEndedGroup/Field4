# Cluster LOD (Nanite-style DAG)

`afield.geometry.mesh.ClusterLod` (2026-12-01 nightly). Docs: `public/docs/afield_four_graphics.md#cluster-lod`;
transcript `dev_docs/agents/transcripts/nanite_cluster_lod.yaml`; tests `ClusterLodTest`.

## What it is
- meshoptimizer via `org.lwjgl:lwjgl-meshoptimizer` (added to build.gradle.kts, Java + natives).
- `meshopt_buildMeshlets` 128 verts / 128 tris; greedy edge-sharing groups of 4 (no METIS);
  `meshopt_simplify` with `meshopt_SimplifyLockBorder` to 50 %; a group that keeps >85 % stops (its members stay roots).
- All levels index one shared vertex array (simplify never creates vertices).
- Error per group = max(relative error * `meshopt_simplifyScale`, members' errors); group sphere encloses
  members' spheres, so `cutView` (error / (distance - radius) * projScale) is monotone too.

## GPU paths (second pass, 2026-12-02)
- `ClusterLodView` (afield.graphics.render) uploads `ClusterGpu` arrays once (write-once buffers) and binds them,
  the camera, the threshold and a clock to a `Mesh` or `MeshMesh` by push-constant name.
- Vertex path (any Vulkan device; ran on the Mac and on a0): draw 3 verts per triangle of *every* level
  (~2x the original), the vertex shader collapses triangles outside the cut. No CPU work per cut change.
- Task/mesh path (`nanite_cluster_lod_mesh.yaml`, ran on a0, RTX 4090): task workgroup of 32 clusters, cut +
  4-plane frustum test, payload of (cluster, half) entries; mesh workgroup of 64 threads emits up to 64 triangles
  as 192 unshared vertices so the outputs (and fragment shaders) match the vertex path.
- Attach a mesh before `module += ...`: a frame between the two drew an unbound mesh on a0 ("lodVerts has not been
  assigned yet"); `attach` also binds before resizing.
- Hack composition: child boxes with only a `fragment` property inherit the parent's `vertex` (Inheritance).

## Measurements (a0, RTX 4090, 1,048,576-triangle torus -> 16,781 clusters, 2.11 M triangles over 14 levels)
- DAG build 5.8 s after compacting each group's vertices (before: whole-mesh copies per meshopt call, >15 min timeout).
- CPU path: cutView + coloredSoup at 6 px from the hero camera orbit: 1.7 ms per camera position, ~49,500
  triangles drawn of 1.05 M (upload to a Mesh not included).
- GPU frame time could NOT be compared: a0's renderer submitted ~20 frames/s even with nothing drawn (99 frames
  in 5 s; runloop 60 Hz), so both GPU paths sat at the pacing cap. Needs GPU timestamp queries to separate them.
- a0 had another user's job holding ~19 GB of the 24 GB; Field's 8K window then failed with
  VK_ERROR_OUT_OF_DEVICE_MEMORY (-2) intermittently. Measurement used a 1920x1080 window.

## Findings
- LOCK_BORDER locks the topological border of the *index set passed*, which for a group is exactly its outer
  border; ClusterLodTest checks the border edge set is identical before and after for every group.
- On a 147k-triangle torus: 12 levels; 1 px from 3.6 units draws ~33k triangles, 8 px ~11k.
- Kotlin compile in a worktree OOMed on the shared Kotlin daemon; `-Pkotlin.daemon.jvmargs="-Xmx11g -D..."` gave a private one.

## Future work
- GPU timestamp queries for a real per-path frame cost; shared-vertex mesh shader (128 verts / cluster) instead of
  3 unshared verts per triangle; occlusion culling (two-pass HZB) as in Nanite.
- Better grouping (METIS-like partition) and a real glTF mesh instead of the torus; normals/attributes in simplification.

## The "20 fps on a0" cap (third pass, 2026-12-02)
Empty scene (renderer box only), 300 runloop ticks timed, `renderer.submittedSceneFrames` counted,
nvidia-smi logged before each run:

| window | Options.vsync | GPU before | runloop | renderer frames |
| --- | --- | --- | --- | --- |
| 1920x1080 | true  | 100 % (Marc's stylesr job) | 16.9 ms/tick | 100 in 5.07 s (20 fps) |
| 1920x1080 | false | 1 % | 1.15 ms/tick | 300 in 0.35 s (870 fps) |
| 8K default | true  | 2 % (idle) | 16.9 ms/tick | 100 in 5.07 s (20 fps) |
| 8K default | false | 1 % (idle) | 1.18 ms/tick | 300 in 0.35 s (850 fps) |

So the cap is not GPU contention: with vsync on (Linux picks FIFO_RELAXED) the renderer completes one frame
per *three* 60 Hz runloop ticks. `Renderer.run` is a coroutine on the runloop that yields once per frame;
a blocking FIFO present inside `render()` plus the runloop's own 60 Hz tick puts each frame across three
vblanks. Not fixed in the engine (would touch every native window's pacing); the showcase renderer box sets
`Options.vsync = false`, and the frame-rate numbers are measured that way. A proper fix belongs in
Renderer.run / the runloop scheduling (present on its own thread, or let the runloop tick on present).

## Billion-triangle showcase (nanite_cluster_lod_field.yaml), a0, GPU idle (0-13 % before), 1920x1080, vsync off
1,024 instances of ClusterLod.rock(290) (1,009,200 triangles each; 1.03 B source), one DAG.
| setting | ms | fps | triangles/frame | clusters | rocks on screen |
| --- | --- | --- | --- | --- | --- |
| cut 1 px | 3.05 | 327.7 | 29,529,713 | 262,314 | 718 |
| cut 4 px | 1.94 | 516.3 | 6,884,274 | 66,743 | 725 |
| brute, frustum culled | 38.27 | 26.1 | 721,249,145 | 5,635,263 | 735 |
| brute, no culling | 53.35 | 18.7 | 1,033,127,471 | 8,072,012 | 1023 |
Counters: atomics in the task shader into a host-visible buffer, read every frame (unsigned; summing several
frames overflowed int32 in the first attempt). Rocks-on-screen counts are frame-averaged.
Not done: HZB occlusion culling; a hierarchy over clusters (the task shader tests every cluster of every
on-screen instance: 718 x 16,781 tests a frame at 1 px).
