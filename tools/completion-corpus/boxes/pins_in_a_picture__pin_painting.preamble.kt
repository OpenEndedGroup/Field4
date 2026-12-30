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
/*graphics-structure-type:maps_bend:Maps_bend*/
class Maps_bend(
    members: List<Introspected.Member> = Maps_bendLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var k by Structure.FromStructure<Float>()
}
fun Maps_bendByteSize(): Long = 4L
fun Maps_bendLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("k", 0, PrimitiveType.float.left(), 4, false),
    )
fun HasBuffer.asMaps_bend(): Maps_bend =
    asStructure(Maps_bend(), Maps_bendLayoutMembers())
fun BufferParameters.asMaps_bend(): Maps_bend =
    buffer.asMaps_bend()
/*end*/
/*graphics-pc-structure:view*/ var Structure.view by Structure.FromStructure<Any>()
/*graphics-pc-binding:view*/ var Mesh.view by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-pc-binding-group:view*/ var MeshGroup.view by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-ssbo:maps_bend*/ val ModulePointer.maps_bend by FromUniform()
var Box.shown by Inheritance<Vector4f>() /*from:pin_pins*/ /**/
val Once.shown by Onceing<Vector4f>() /*from:pin_pins*/ /**/
val Why.shown by Whying() /*from:pin_pins*/ /**/
var Box.bend by Inheritance<ShaderMap>() /*from:pin_pins*/ /**/
val Once.bend by Onceing<ShaderMap>() /*from:pin_pins*/ /**/
val Why.bend by Whying() /*from:pin_pins*/ /**/
var Box.traced by Inheritance<MutableList<FLine>>() /*from:pin_pins*/ /**/
val Once.traced by Onceing<MutableList<FLine>>() /*from:pin_pins*/ /**/
val Why.traced by Whying() /*from:pin_pins*/ /**/
var Box.window by Inheritance<Window>() /*from:pin_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:pin_renderer*/ /**/
val Why.window by Whying() /*from:pin_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pin_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pin_renderer*/ /**/
val Why.renderer by Whying() /*from:pin_renderer*/ /**/
