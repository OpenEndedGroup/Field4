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
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*start*/
/*graphics-structure-type:maps_into:Maps_into*/
class Maps_into(
    members: List<Introspected.Member> = Maps_intoLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var k by Structure.FromStructure<Float>()
}
fun Maps_intoByteSize(): Long = 4L
fun Maps_intoLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("k", 0, PrimitiveType.float.left(), 4, false),
    )
fun HasBuffer.asMaps_into(): Maps_into =
    asStructure(Maps_into(), Maps_intoLayoutMembers())
fun BufferParameters.asMaps_into(): Maps_into =
    buffer.asMaps_into()
/*end*/
/*graphics-pc-structure:view*/ var Structure.view by Structure.FromStructure<Any>()
/*graphics-pc-binding:view*/ var Mesh.view by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-pc-binding-group:view*/ var MeshGroup.view by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-pc-structure:ruling*/ var Structure.ruling by Structure.FromStructure<Any>() // pattern, gap, width, and how far the lines have moved, in gaps
/*graphics-pc-binding:ruling*/ var Mesh.ruling by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>() // pattern, gap, width, and how far the lines have moved, in gaps
/*graphics-pc-binding-group:ruling*/ var MeshGroup.ruling by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // pattern, gap, width, and how far the lines have moved, in gaps
/*graphics-ssbo:maps_into*/ val ModulePointer.maps_into by FromUniform()
var Box.shown by Inheritance<Vector4f>() /*from:lip_map*/ /**/
val Once.shown by Onceing<Vector4f>() /*from:lip_map*/ /**/
val Why.shown by Whying() /*from:lip_map*/ /**/
var Box.into by Inheritance<ShaderMap>() /*from:lip_map*/ /**/
val Once.into by Onceing<ShaderMap>() /*from:lip_map*/ /**/
val Why.into by Whying() /*from:lip_map*/ /**/
var Box.window by Inheritance<Window>() /*from:lip_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:lip_renderer*/ /**/
val Why.window by Whying() /*from:lip_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:lip_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:lip_renderer*/ /**/
val Why.renderer by Whying() /*from:lip_renderer*/ /**/
