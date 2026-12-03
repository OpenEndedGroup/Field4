import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
/*graphics-input:nor*/ val Mesh.nor by FromInput()
/*graphics-input:uv*/ val Mesh.uv by FromInput()
/*graphics-input:pos*/ val Mesh.pos by FromInput()
/*supermap*/ class MappedStructure {;             lateinit var tri : IntBuffer; lateinit var nor : FloatBuffer; lateinit var uv : FloatBuffer; lateinit var pos : FloatBuffer; ;         };         fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;             this.resize(numVert, numTriangle);             val mesh = this;             MappedStructure().apply {;                  mesh.write("pos") { pos = this ; mesh.write("uv") { uv = this ; mesh.write("nor") { nor = this ; mesh.t?.mapAndWrite_ints { tri = this ; builder() } } } } ;            };         }
/*graphics-pc-structure:p*/ var Structure.p by Structure.FromStructure<Any>()
/*graphics-pc-binding:p*/ var Mesh.p by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:p*/ var MeshGroup.p by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:m*/ var Structure.m by Structure.FromStructure<Any>()
/*graphics-pc-binding:m*/ var Mesh.m by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:m*/ var MeshGroup.m by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:spacing*/ var Structure.spacing by Structure.FromStructure<Any>() // stroke rows per unit of uv
/*graphics-pc-binding:spacing*/ var Mesh.spacing by Mesh.BoundFromStructure<Number>() // stroke rows per unit of uv
/*graphics-pc-binding-group:spacing*/ var MeshGroup.spacing by MeshGroup.BoundFromStructure<Number>() // stroke rows per unit of uv
/*graphics-pc-structure:strokeWidth*/ var Structure.strokeWidth by Structure.FromStructure<Any>() // stroke width in window pixels
/*graphics-pc-binding:strokeWidth*/ var Mesh.strokeWidth by Mesh.BoundFromStructure<Number>() // stroke width in window pixels
/*graphics-pc-binding-group:strokeWidth*/ var MeshGroup.strokeWidth by MeshGroup.BoundFromStructure<Number>() // stroke width in window pixels
/*graphics-pc-structure:lightAngle*/ var Structure.lightAngle by Structure.FromStructure<Any>() // the light's direction around the vertical, radians
/*graphics-pc-binding:lightAngle*/ var Mesh.lightAngle by Mesh.BoundFromStructure<Number>() // the light's direction around the vertical, radians
/*graphics-pc-binding-group:lightAngle*/ var MeshGroup.lightAngle by MeshGroup.BoundFromStructure<Number>() // the light's direction around the vertical, radians
/*graphics-pc-structure:gamma*/ var Structure.gamma by Structure.FromStructure<Any>() // tone curve: above 1 darkens the midtones
/*graphics-pc-binding:gamma*/ var Mesh.gamma by Mesh.BoundFromStructure<Number>() // tone curve: above 1 darkens the midtones
/*graphics-pc-binding-group:gamma*/ var MeshGroup.gamma by MeshGroup.BoundFromStructure<Number>() // tone curve: above 1 darkens the midtones
