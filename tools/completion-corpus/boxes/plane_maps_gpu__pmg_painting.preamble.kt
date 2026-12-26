import afield.graphics.texture.LoadedTexture
import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.math.linalg.Vector4f
import afield.graphics.closures.ShaderMap
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.photo by Inheritance<LoadedTexture>() /**/
val Once.photo by Onceing<LoadedTexture>() /**/
val Why.photo by Whying() /**/
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*start*/
/*graphics-structure-type:maps_warp:Maps_warp*/
class Maps_warp(
    members: List<Introspected.Member> = Maps_warpLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var k by Structure.FromStructure<Float>()
}
fun Maps_warpByteSize(): Long = 4L
fun Maps_warpLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("k", 0, PrimitiveType.float.left(), 4, false),
    )
fun HasBuffer.asMaps_warp(): Maps_warp =
    asStructure(Maps_warp(), Maps_warpLayoutMembers())
fun BufferParameters.asMaps_warp(): Maps_warp =
    buffer.asMaps_warp()
/*end*/
/*graphics-pc-structure:view*/ var Structure.view by Structure.FromStructure<Any>()
/*graphics-pc-binding:view*/ var Mesh.view by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-pc-binding-group:view*/ var MeshGroup.view by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-ssbo:maps_warp*/ val ModulePointer.maps_warp by FromUniform()
var Box.shown by Inheritance<Vector4f>() /*from:pmg_map*/ /**/
val Once.shown by Onceing<Vector4f>() /*from:pmg_map*/ /**/
val Why.shown by Whying() /*from:pmg_map*/ /**/
var Box.warp by Inheritance<ShaderMap>() /*from:pmg_map*/ /**/
val Once.warp by Onceing<ShaderMap>() /*from:pmg_map*/ /**/
val Why.warp by Whying() /*from:pmg_map*/ /**/
var Box.window by Inheritance<Window>() /*from:pmg_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:pmg_renderer*/ /**/
val Why.window by Whying() /*from:pmg_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pmg_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pmg_renderer*/ /**/
val Why.renderer by Whying() /*from:pmg_renderer*/ /**/
