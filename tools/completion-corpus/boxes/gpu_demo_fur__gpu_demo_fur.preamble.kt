import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
/*graphics-input:shell*/ val Mesh.shell by FromInput()
/*graphics-input:pos*/ val Mesh.pos by FromInput()
/*graphics-input:fin*/ val Mesh.fin by FromInput()
/*graphics-input:nor*/ val Mesh.nor by FromInput()
/*graphics-input:uv*/ val Mesh.uv by FromInput()
/*supermap*/ class MappedStructure {;             lateinit var tri : IntBuffer; lateinit var shell : FloatBuffer; lateinit var pos : FloatBuffer; lateinit var fin : FloatBuffer; lateinit var nor : FloatBuffer; lateinit var uv : FloatBuffer; ;         };         fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;             this.resize(numVert, numTriangle);             val mesh = this;             MappedStructure().apply {;                  mesh.write("uv") { uv = this ; mesh.write("nor") { nor = this ; mesh.write("fin") { fin = this ; mesh.write("pos") { pos = this ; mesh.write("shell") { shell = this ; mesh.t?.mapAndWrite_ints { tri = this ; builder() } } } } } } ;            };         }
/*graphics-pc-structure:p*/ var Structure.p by Structure.FromStructure<Any>()
/*graphics-pc-binding:p*/ var Mesh.p by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:p*/ var MeshGroup.p by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:m*/ var Structure.m by Structure.FromStructure<Any>()
/*graphics-pc-binding:m*/ var Mesh.m by Mesh.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-binding-group:m*/ var MeshGroup.m by MeshGroup.BoundFromStructure<afield.math.linalg.Matrix4f>()
/*graphics-pc-structure:eye*/ var Structure.eye by Structure.FromStructure<Any>() // the camera's position, xyz
/*graphics-pc-binding:eye*/ var Mesh.eye by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>() // the camera's position, xyz
/*graphics-pc-binding-group:eye*/ var MeshGroup.eye by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>() // the camera's position, xyz
/*graphics-pc-structure:shells*/ var Structure.shells by Structure.FromStructure<Any>() // how many shells to draw, of the mesh's 64
/*graphics-pc-binding:shells*/ var Mesh.shells by Mesh.BoundFromStructure<Number>() // how many shells to draw, of the mesh's 64
/*graphics-pc-binding-group:shells*/ var MeshGroup.shells by MeshGroup.BoundFromStructure<Number>() // how many shells to draw, of the mesh's 64
/*graphics-pc-structure:furLength*/ var Structure.furLength by Structure.FromStructure<Any>() // distance from the skin to the outermost shell
/*graphics-pc-binding:furLength*/ var Mesh.furLength by Mesh.BoundFromStructure<Number>() // distance from the skin to the outermost shell
/*graphics-pc-binding-group:furLength*/ var MeshGroup.furLength by MeshGroup.BoundFromStructure<Number>() // distance from the skin to the outermost shell
/*graphics-pc-structure:density*/ var Structure.density by Structure.FromStructure<Any>() // strands per unit of uv
/*graphics-pc-binding:density*/ var Mesh.density by Mesh.BoundFromStructure<Number>() // strands per unit of uv
/*graphics-pc-binding-group:density*/ var MeshGroup.density by MeshGroup.BoundFromStructure<Number>() // strands per unit of uv
/*graphics-pc-structure:gravity*/ var Structure.gravity by Structure.FromStructure<Any>() // how far the tips droop
/*graphics-pc-binding:gravity*/ var Mesh.gravity by Mesh.BoundFromStructure<Number>() // how far the tips droop
/*graphics-pc-binding-group:gravity*/ var MeshGroup.gravity by MeshGroup.BoundFromStructure<Number>() // how far the tips droop
/*graphics-pc-structure:fins*/ var Structure.fins by Structure.FromStructure<Any>() // 0 no fins; 1 fins; 2 fins on the right half only, to compare
/*graphics-pc-binding:fins*/ var Mesh.fins by Mesh.BoundFromStructure<Number>() // 0 no fins; 1 fins; 2 fins on the right half only, to compare
/*graphics-pc-binding-group:fins*/ var MeshGroup.fins by MeshGroup.BoundFromStructure<Number>() // 0 no fins; 1 fins; 2 fins on the right half only, to compare
