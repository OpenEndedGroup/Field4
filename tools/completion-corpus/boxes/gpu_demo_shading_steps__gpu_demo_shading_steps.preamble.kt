import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
/*graphics-input:which*/ val Mesh.which by FromInput()
/*graphics-input:pos*/ val Mesh.pos by FromInput()
/*graphics-input:nor*/ val Mesh.nor by FromInput()
/*graphics-input:uv*/ val Mesh.uv by FromInput()
/*supermap*/ class MappedStructure {;             lateinit var tri : IntBuffer; lateinit var which : FloatBuffer; lateinit var pos : FloatBuffer; lateinit var nor : FloatBuffer; lateinit var uv : FloatBuffer; ;         };         fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;             this.resize(numVert, numTriangle);             val mesh = this;             MappedStructure().apply {;                  mesh.write("uv") { uv = this ; mesh.write("nor") { nor = this ; mesh.write("pos") { pos = this ; mesh.write("which") { which = this ; mesh.t?.mapAndWrite_ints { tri = this ; builder() } } } } } ;            };         }
/*graphics-pc-structure:p*/ var Structure.p by Structure.FromStructure<Any>()
/*graphics-pc-binding:p*/ var Mesh.p by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:p*/ var MeshGroup.p by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:m*/ var Structure.m by Structure.FromStructure<Any>()
/*graphics-pc-binding:m*/ var Mesh.m by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:m*/ var MeshGroup.m by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:eye*/ var Structure.eye by Structure.FromStructure<Any>() // the camera's position, xyz
/*graphics-pc-binding:eye*/ var Mesh.eye by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>() // the camera's position, xyz
/*graphics-pc-binding-group:eye*/ var MeshGroup.eye by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // the camera's position, xyz
/*graphics-pc-structure:step*/ var Structure.step by Structure.FromStructure<Any>() // 0 all six side by side; 1..6 just that one, in the middle
/*graphics-pc-binding:step*/ var Mesh.step by Mesh.BoundFromStructure<Number>() // 0 all six side by side; 1..6 just that one, in the middle
/*graphics-pc-binding-group:step*/ var MeshGroup.step by MeshGroup.BoundFromStructure<Number>() // 0 all six side by side; 1..6 just that one, in the middle
/*graphics-pc-structure:bumps*/ var Structure.bumps by Structure.FromStructure<Any>() // bump height for steps 5 and 6
/*graphics-pc-binding:bumps*/ var Mesh.bumps by Mesh.BoundFromStructure<Number>() // bump height for steps 5 and 6
/*graphics-pc-binding-group:bumps*/ var MeshGroup.bumps by MeshGroup.BoundFromStructure<Number>() // bump height for steps 5 and 6
