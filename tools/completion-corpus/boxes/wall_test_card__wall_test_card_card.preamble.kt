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
/*graphics-pc-structure:width*/ var Structure.width by Structure.FromStructure<Any>()
/*graphics-pc-binding:width*/ var Mesh.width by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:width*/ var MeshGroup.width by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:height*/ var Structure.height by Structure.FromStructure<Any>()
/*graphics-pc-binding:height*/ var Mesh.height by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:height*/ var MeshGroup.height by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:outputs*/ var Structure.outputs by Structure.FromStructure<Any>()
/*graphics-pc-binding:outputs*/ var Mesh.outputs by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:outputs*/ var MeshGroup.outputs by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:time*/ var Structure.time by Structure.FromStructure<Any>()
/*graphics-pc-binding:time*/ var Mesh.time by Mesh.BoundFromStructure<Number>()
/*graphics-pc-binding-group:time*/ var MeshGroup.time by MeshGroup.BoundFromStructure<Number>()
/*graphics-pc-structure:frame*/ var Structure.frame by Structure.FromStructure<Any>()
/*graphics-pc-binding:frame*/ var Mesh.frame by Mesh.BoundFromStructure<Any>()
/*graphics-pc-binding-group:frame*/ var MeshGroup.frame by MeshGroup.BoundFromStructure<Any>()
/*graphics-pc-structure:tenBit*/ var Structure.tenBit by Structure.FromStructure<Any>()
/*graphics-pc-binding:tenBit*/ var Mesh.tenBit by Mesh.BoundFromStructure<Any>()
/*graphics-pc-binding-group:tenBit*/ var MeshGroup.tenBit by MeshGroup.BoundFromStructure<Any>()
var Box.window by Inheritance<Window>() /*from:wall_test_card_wall*/ /**/
val Once.window by Onceing<Window>() /*from:wall_test_card_wall*/ /**/
val Why.window by Whying() /*from:wall_test_card_wall*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:wall_test_card_wall*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:wall_test_card_wall*/ /**/
val Why.renderer by Whying() /*from:wall_test_card_wall*/ /**/
