import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
/*start*/
/*mesh-structure-type:lodVerts:LodVerts*/
class LodVerts(
    members: List<Introspected.Member> = LodVertsLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var v by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun LodVertsByteSize(): Long = 16L
fun LodVertsLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("v", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asLodVerts(): LodVerts =
    asStructure(LodVerts(), LodVertsLayoutMembers())
fun BufferParameters.asLodVerts(): LodVerts =
    buffer.asLodVerts()
/*end*/
/*start*/
/*mesh-structure-type:lodClusters:LodClusters*/
class LodClusters(
    members: List<Introspected.Member> = LodClustersLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var c by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun LodClustersByteSize(): Long = 16L
fun LodClustersLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("c", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asLodClusters(): LodClusters =
    asStructure(LodClusters(), LodClustersLayoutMembers())
fun BufferParameters.asLodClusters(): LodClusters =
    buffer.asLodClusters()
/*end*/
/*start*/
/*mesh-structure-type:lodTris:LodTris*/
class LodTris(
    members: List<Introspected.Member> = LodTrisLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var t by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun LodTrisByteSize(): Long = 16L
fun LodTrisLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("t", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asLodTris(): LodTris =
    asStructure(LodTris(), LodTrisLayoutMembers())
fun BufferParameters.asLodTris(): LodTris =
    buffer.asLodTris()
/*end*/
/*mesh-pc-structure:p*/ var Structure.p by Structure.FromStructure<Any>()
/*mesh-pc-binding:p*/ var MeshMesh.p by MeshMesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*mesh-pc-binding-group:p*/ var MeshMeshGroup.p by MeshMeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*mesh-pc-structure:m*/ var Structure.m by Structure.FromStructure<Any>()
/*mesh-pc-binding:m*/ var MeshMesh.m by MeshMesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*mesh-pc-binding-group:m*/ var MeshMeshGroup.m by MeshMeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*mesh-pc-structure:eye*/ var Structure.eye by Structure.FromStructure<Any>() // camera position; w = pixels per unit at distance 1
/*mesh-pc-binding:eye*/ var MeshMesh.eye by MeshMesh.BoundFromStructure<afield.math.linalg.Vector4f>() // camera position; w = pixels per unit at distance 1
/*mesh-pc-binding-group:eye*/ var MeshMeshGroup.eye by MeshMeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // camera position; w = pixels per unit at distance 1
/*mesh-pc-structure:lod*/ var Structure.lod by Structure.FromStructure<Any>() // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
/*mesh-pc-binding:lod*/ var MeshMesh.lod by MeshMesh.BoundFromStructure<afield.math.linalg.Vector4f>() // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
/*mesh-pc-binding-group:lod*/ var MeshMeshGroup.lod by MeshMeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // x = error threshold in pixels, y = seconds, z = clusters, w = triangles
/*mesh-pc-structure:place*/ var Structure.place by Structure.FromStructure<Any>() // where this copy is drawn: xyz = position, w = turn about y in radians
/*mesh-pc-binding:place*/ var MeshMesh.place by MeshMesh.BoundFromStructure<afield.math.linalg.Vector4f>() // where this copy is drawn: xyz = position, w = turn about y in radians
/*mesh-pc-binding-group:place*/ var MeshMeshGroup.place by MeshMeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // where this copy is drawn: xyz = position, w = turn about y in radians
/*mesh-pc-structure:lodVerts*/ var Structure.lodVerts by Structure.FromStructure<Any>()
/*mesh-pc-binding:lodVerts*/ var MeshMesh.lodVerts by MeshMesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*mesh-pc-binding-group:lodVerts*/ var MeshMeshGroup.lodVerts by MeshMeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*mesh-pc-structure:lodClusters*/ var Structure.lodClusters by Structure.FromStructure<Any>()
/*mesh-pc-binding:lodClusters*/ var MeshMesh.lodClusters by MeshMesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*mesh-pc-binding-group:lodClusters*/ var MeshMeshGroup.lodClusters by MeshMeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*mesh-pc-structure:lodTris*/ var Structure.lodTris by Structure.FromStructure<Any>()
/*mesh-pc-binding:lodTris*/ var MeshMesh.lodTris by MeshMesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
/*mesh-pc-binding-group:lodTris*/ var MeshMeshGroup.lodTris by MeshMeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>()
var Box.window by Inheritance<Window>() /*from:agent_graphics_context*/ /**/
val Once.window by Onceing<Window>() /*from:agent_graphics_context*/ /**/
val Why.window by Whying() /*from:agent_graphics_context*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:agent_graphics_context*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:agent_graphics_context*/ /**/
val Why.renderer by Whying() /*from:agent_graphics_context*/ /**/
