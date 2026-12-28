import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import java.nio.*
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
/*supermap*/ class MappedStructure {;     lateinit var tri : IntBuffer; ; }; fun Mesh.set(numVert : Int, numTriangle : Int = 0, builder : MappedStructure.() -> Unit = {}) {;     this.resize(numVert, numTriangle);     val mesh = this;     MappedStructure().apply {;          mesh.t?.mapAndWrite_ints { tri = this ; builder() } ;    }; }
/*graphics-pc-structure:look*/ var Structure.look by Structure.FromStructure<Any>()
/*graphics-pc-binding:look*/ var Mesh.look by Mesh.BoundFromStructure<afield.math.linalg.Vector4f>()
/*graphics-pc-binding-group:look*/ var MeshGroup.look by MeshGroup.BoundFromStructure<afield.math.linalg.Vector4f>()
var Box.flowA by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.flowA by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.flowA by Whying() /*from:flow_resources*/ /**/
var Box.flowB by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.flowB by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.flowB by Whying() /*from:flow_resources*/ /**/
var Box.advected by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.advected by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.advected by Whying() /*from:flow_resources*/ /**/
var Box.divergence by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.divergence by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.divergence by Whying() /*from:flow_resources*/ /**/
var Box.pressureA by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.pressureA by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.pressureA by Whying() /*from:flow_resources*/ /**/
var Box.pressureB by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.pressureB by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.pressureB by Whying() /*from:flow_resources*/ /**/
var Box.particleA by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.particleA by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.particleA by Whying() /*from:flow_resources*/ /**/
var Box.particleB by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.particleB by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.particleB by Whying() /*from:flow_resources*/ /**/
var Box.tileHeaders by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.tileHeaders by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.tileHeaders by Whying() /*from:flow_resources*/ /**/
var Box.cameraHistory by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.cameraHistory by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.cameraHistory by Whying() /*from:flow_resources*/ /**/
var Box.itemHistory by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /*from:flow_resources*/ /**/
val Once.itemHistory by Onceing<FrameBufferGroup>() /*from:flow_resources*/ /**/
val Why.itemHistory by Whying() /*from:flow_resources*/ /**/
var Box.window by Inheritance<Window>() /*from:flow_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:flow_renderer*/ /**/
val Why.window by Whying() /*from:flow_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:flow_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:flow_renderer*/ /**/
val Why.renderer by Whying() /*from:flow_renderer*/ /**/
