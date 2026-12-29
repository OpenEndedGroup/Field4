import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*graphics-pc-structure:angle*/ var Structure.angle by Structure.FromStructure<Any>() // of the camera around the ring, in radians
/*graphics-pc-binding:angle*/ var Mesh.angle by Mesh.BoundFromStructure<Number>() // of the camera around the ring, in radians
/*graphics-pc-binding-group:angle*/ var MeshGroup.angle by MeshGroup.BoundFromStructure<Number>() // of the camera around the ring, in radians
/*graphics-pc-structure:aspect*/ var Structure.aspect by Structure.FromStructure<Any>()
/*graphics-pc-binding:aspect*/ var Mesh.aspect by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:aspect*/ var MeshGroup.aspect by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:steps*/ var Structure.steps by Structure.FromStructure<Any>() // the most a ray may take
/*graphics-pc-binding:steps*/ var Mesh.steps by Mesh.BoundFromStructure<Int>() // the most a ray may take
/*graphics-pc-binding-group:steps*/ var MeshGroup.steps by MeshGroup.BoundFromStructure<Int>() // the most a ray may take
var Box.window by Inheritance<Window>() /*from:slc_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:slc_renderer*/ /**/
val Why.window by Whying() /*from:slc_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:slc_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:slc_renderer*/ /**/
val Why.renderer by Whying() /*from:slc_renderer*/ /**/
