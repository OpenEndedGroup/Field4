import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
/*start*/
/*compute-structure-type:Vec4s:Vec4s*/
class Vec4s(
    members: List<Introspected.Member> = Vec4sLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var a by Structure.FromStructure<afield.math.linalg.Vector4f>()
}
fun Vec4sByteSize(): Long = 16L
fun Vec4sLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("a", 0, PrimitiveType.vec4.left(), 16, false),
    )
fun HasBuffer.asVec4s(): Vec4s =
    asStructure(Vec4s(), Vec4sLayoutMembers())
fun BufferParameters.asVec4s(): Vec4s =
    buffer.asVec4s()
/*end*/
/*start*/
/*compute-structure-type:FieldInvocationStateBuffer:FieldInvocationStateBuffer*/
class FieldInvocationStateBuffer(
    members: List<Introspected.Member> = FieldInvocationStateBufferLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var words by Structure.FromStructure<UInt>()
}
fun FieldInvocationStateBufferByteSize(): Long = 4L
fun FieldInvocationStateBufferLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("words", 0, PrimitiveType.uint.left(), 4, false),
    )
fun HasBuffer.asFieldInvocationStateBuffer(): FieldInvocationStateBuffer =
    asStructure(FieldInvocationStateBuffer(), FieldInvocationStateBufferLayoutMembers())
fun BufferParameters.asFieldInvocationStateBuffer(): FieldInvocationStateBuffer =
    buffer.asFieldInvocationStateBuffer()
/*end*/
/*start*/
/*compute-structure-type:FieldInvocationStateStatus:FieldInvocationStateStatus*/
class FieldInvocationStateStatus(
    members: List<Introspected.Member> = FieldInvocationStateStatusLayoutMembers(),
    baseOffset: Int = 0,
    pathPrefix: String = "",
    root: Structure? = null
) : Structure(members, baseOffset, pathPrefix, root) {
    init { setMembers(members) }
    var overflowCount by Structure.FromStructure<UInt>()
    var largestId by Structure.FromStructure<UInt>()
    var spare0 by Structure.FromStructure<UInt>()
    var spare1 by Structure.FromStructure<UInt>()
}
fun FieldInvocationStateStatusByteSize(): Long = 16L
fun FieldInvocationStateStatusLayoutMembers(): List<Introspected.Member> =
    listOf(
        Introspected.Member("overflowCount", 0, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("largestId", 4, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("spare0", 8, PrimitiveType.uint.left(), 0, false),
        Introspected.Member("spare1", 12, PrimitiveType.uint.left(), 0, false),
    )
fun HasBuffer.asFieldInvocationStateStatus(): FieldInvocationStateStatus =
    asStructure(FieldInvocationStateStatus(), FieldInvocationStateStatusLayoutMembers())
fun BufferParameters.asFieldInvocationStateStatus(): FieldInvocationStateStatus =
    buffer.asFieldInvocationStateStatus()
/*end*/
/*compute-pc-structure:particles*/ var Structure.particles by Structure.FromStructure<Any>() // xy position, zw velocity
/*compute-pc-binding:particles*/ var ComputeMesh.particles by ComputeMesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>() // xy position, zw velocity
/*compute-pc-binding-group:particles*/ var ComputeMeshGroup.particles by ComputeMeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>() // xy position, zw velocity
/*compute-pc-structure:speeds*/ var Structure.speeds by Structure.FromStructure<Any>() // the left picture's colours
/*compute-pc-binding:speeds*/ var ComputeMesh.speeds by ComputeMesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>() // the left picture's colours
/*compute-pc-binding-group:speeds*/ var ComputeMeshGroup.speeds by ComputeMeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>() // the left picture's colours
/*compute-pc-structure:colors*/ var Structure.colors by Structure.FromStructure<Any>() // the right picture's
/*compute-pc-binding:colors*/ var ComputeMesh.colors by ComputeMesh.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>() // the right picture's
/*compute-pc-binding-group:colors*/ var ComputeMeshGroup.colors by ComputeMeshGroup.BoundFromStructure<afield.graphics.vulkan.buffers.HasBuffer>() // the right picture's
/*compute-pc-structure:frame*/ var Structure.frame by Structure.FromStructure<Any>()
/*compute-pc-binding:frame*/ var ComputeMesh.frame by ComputeMesh.BoundFromStructure<Any>()
/*compute-pc-binding-group:frame*/ var ComputeMeshGroup.frame by ComputeMeshGroup.BoundFromStructure<Any>()
/*compute-pc-structure:count*/ var Structure.count by Structure.FromStructure<Any>()
/*compute-pc-binding:count*/ var ComputeMesh.count by ComputeMesh.BoundFromStructure<Any>()
/*compute-pc-binding-group:count*/ var ComputeMeshGroup.count by ComputeMeshGroup.BoundFromStructure<Any>()
/*compute-ssbo:FieldInvocationStateBuffer*/ val ComputeModulePointer.FieldInvocationStateBuffer by ComputeMesh.FromUniform()
/*compute-ssbo:FieldInvocationStateStatus*/ val ComputeModulePointer.FieldInvocationStateStatus by ComputeMesh.FromUniform()
var Box.particleBuffer by Inheritance<FrameBufferGroup>() /**/
val Once.particleBuffer by Onceing<FrameBufferGroup>() /**/
val Why.particleBuffer by Whying() /**/
var Box.speedBuffer by Inheritance<FrameBufferGroup>() /**/
val Once.speedBuffer by Onceing<FrameBufferGroup>() /**/
val Why.speedBuffer by Whying() /**/
var Box.colorBuffer by Inheritance<FrameBufferGroup>() /**/
val Once.colorBuffer by Onceing<FrameBufferGroup>() /**/
val Why.colorBuffer by Whying() /**/
var Box.particleCount by Inheritance<Int>() /**/
val Once.particleCount by Onceing<Int>() /**/
val Why.particleCount by Whying() /**/
var Box.window by Inheritance<Window>() /*from:glsl_state_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:glsl_state_renderer*/ /**/
val Why.window by Whying() /*from:glsl_state_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:glsl_state_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:glsl_state_renderer*/ /**/
val Why.renderer by Whying() /*from:glsl_state_renderer*/ /**/
