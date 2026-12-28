import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.flowA by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.flowA by Onceing<FrameBufferGroup>() /**/
val Why.flowA by Whying() /**/
var Box.flowB by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.flowB by Onceing<FrameBufferGroup>() /**/
val Why.flowB by Whying() /**/
var Box.advected by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.advected by Onceing<FrameBufferGroup>() /**/
val Why.advected by Whying() /**/
var Box.divergence by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.divergence by Onceing<FrameBufferGroup>() /**/
val Why.divergence by Whying() /**/
var Box.pressureA by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.pressureA by Onceing<FrameBufferGroup>() /**/
val Why.pressureA by Whying() /**/
var Box.pressureB by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.pressureB by Onceing<FrameBufferGroup>() /**/
val Why.pressureB by Whying() /**/
var Box.particleA by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.particleA by Onceing<FrameBufferGroup>() /**/
val Why.particleA by Whying() /**/
var Box.particleB by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.particleB by Onceing<FrameBufferGroup>() /**/
val Why.particleB by Whying() /**/
var Box.tileHeaders by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.tileHeaders by Onceing<FrameBufferGroup>() /**/
val Why.tileHeaders by Whying() /**/
var Box.cameraHistory by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.cameraHistory by Onceing<FrameBufferGroup>() /**/
val Why.cameraHistory by Whying() /**/
var Box.itemHistory by ReactiveInheritance<FrameBufferGroup>(Reactive.DOWN) /**/
val Once.itemHistory by Onceing<FrameBufferGroup>() /**/
val Why.itemHistory by Whying() /**/
var Box.window by Inheritance<Window>() /*from:flow_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:flow_renderer*/ /**/
val Why.window by Whying() /*from:flow_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:flow_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:flow_renderer*/ /**/
val Why.renderer by Whying() /*from:flow_renderer*/ /**/
