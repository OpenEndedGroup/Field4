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

## Findings
- LOCK_BORDER locks the topological border of the *index set passed*, which for a group is exactly its outer
  border; ClusterLodTest checks the border edge set is identical before and after for every group.
- On a 147k-triangle torus: 12 levels; 1 px from 3.6 units draws ~33k triangles, 8 px ~11k.
- Drawing: rebuilding a non-indexed `Mesh` (3 verts / triangle for per-cluster colour) per cut change is fine
  at this size but CPU-bound; it is not a per-frame path for millions of triangles.
- Kotlin compile in a worktree OOMed on the shared Kotlin daemon; `-Pkotlin.daemon.jvmargs="-Xmx11g -D..."` gave a private one.

## Future work
- Task/mesh-shader path (Linux RTX 4090): upload clusters once, cut in a task shader, one meshlet per mesh workgroup.
- Compute-compacted index buffer as a middle step on Macs without mesh shaders.
- Better grouping (METIS-like partition) and a real glTF mesh instead of the torus; normals/attributes in simplification.
