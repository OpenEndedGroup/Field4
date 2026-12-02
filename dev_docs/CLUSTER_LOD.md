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
