import afield.graphics.vulkan.targets.RenderToTexture
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.buffers.*
import afield.document.context.*
import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.shader.*
import arrow.core.left
import arrow.core.right
import afield.cuda.GpuLink
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.leftEye by Inheritance<RenderToTexture>() /*from:stereo_wall_eyes*/ /**/
val Once.leftEye by Onceing<RenderToTexture>() /*from:stereo_wall_eyes*/ /**/
val Why.leftEye by Whying() /*from:stereo_wall_eyes*/ /**/
var Box.rightEye by Inheritance<RenderToTexture>() /*from:stereo_wall_eyes*/ /**/
val Once.rightEye by Onceing<RenderToTexture>() /*from:stereo_wall_eyes*/ /**/
val Why.rightEye by Whying() /*from:stereo_wall_eyes*/ /**/
var Box.historyA by Inheritance<FrameBufferGroup>() /*from:stereo_wall_history*/ /**/
val Once.historyA by Onceing<FrameBufferGroup>() /*from:stereo_wall_history*/ /**/
val Why.historyA by Whying() /*from:stereo_wall_history*/ /**/
var Box.historyB by Inheritance<FrameBufferGroup>() /*from:stereo_wall_history*/ /**/
val Once.historyB by Onceing<FrameBufferGroup>() /*from:stereo_wall_history*/ /**/
val Why.historyB by Whying() /*from:stereo_wall_history*/ /**/
var Box.toB by Inheritance<GpuLink>() /*from:stereo_wall_link*/ /**/
val Once.toB by Onceing<GpuLink>() /*from:stereo_wall_link*/ /**/
val Why.toB by Whying() /*from:stereo_wall_link*/ /**/
var Box.toA by Inheritance<GpuLink>() /*from:stereo_wall_link*/ /**/
val Once.toA by Onceing<GpuLink>() /*from:stereo_wall_link*/ /**/
val Why.toA by Whying() /*from:stereo_wall_link*/ /**/
var Box.particles by Inheritance<GpuLink.Mirror>() /*from:stereo_wall_link*/ /**/
val Once.particles by Onceing<GpuLink.Mirror>() /*from:stereo_wall_link*/ /**/
val Why.particles by Whying() /*from:stereo_wall_link*/ /**/
var Box.rightPixels by Inheritance<GpuLink.Mirror>() /*from:stereo_wall_link*/ /**/
val Once.rightPixels by Onceing<GpuLink.Mirror>() /*from:stereo_wall_link*/ /**/
val Why.rightPixels by Whying() /*from:stereo_wall_link*/ /**/
var Box.wall by Inheritance<Window>() /*from:stereo_wall_card_a*/ /**/
val Once.wall by Onceing<Window>() /*from:stereo_wall_card_a*/ /**/
val Why.wall by Whying() /*from:stereo_wall_card_a*/ /**/
var Box.cardA by Inheritance<Renderer>() /*from:stereo_wall_card_a*/ /**/
val Once.cardA by Onceing<Renderer>() /*from:stereo_wall_card_a*/ /**/
val Why.cardA by Whying() /*from:stereo_wall_card_a*/ /**/
var Box.cardB by Inheritance<Renderer>() /*from:stereo_wall_card_b*/ /**/
val Once.cardB by Onceing<Renderer>() /*from:stereo_wall_card_b*/ /**/
val Why.cardB by Whying() /*from:stereo_wall_card_b*/ /**/
var Box.particleCount by Inheritance<Int>() /*from:stereo_wall_settings*/ /**/
val Once.particleCount by Onceing<Int>() /*from:stereo_wall_settings*/ /**/
val Why.particleCount by Whying() /*from:stereo_wall_settings*/ /**/
var Box.historyLength by Inheritance<Int>() /*from:stereo_wall_settings*/ /**/
val Once.historyLength by Onceing<Int>() /*from:stereo_wall_settings*/ /**/
val Why.historyLength by Whying() /*from:stereo_wall_settings*/ /**/
var Box.historyEvery by Inheritance<Int>() /*from:stereo_wall_settings*/ /**/
val Once.historyEvery by Onceing<Int>() /*from:stereo_wall_settings*/ /**/
val Why.historyEvery by Whying() /*from:stereo_wall_settings*/ /**/
var Box.eyeWidth by Inheritance<Int>() /*from:stereo_wall_settings*/ /**/
val Once.eyeWidth by Onceing<Int>() /*from:stereo_wall_settings*/ /**/
val Why.eyeWidth by Whying() /*from:stereo_wall_settings*/ /**/
var Box.eyeHeight by Inheritance<Int>() /*from:stereo_wall_settings*/ /**/
val Once.eyeHeight by Onceing<Int>() /*from:stereo_wall_settings*/ /**/
val Why.eyeHeight by Whying() /*from:stereo_wall_settings*/ /**/
var Box.ringRadius by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.ringRadius by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.ringRadius by Whying() /*from:stereo_wall_settings*/ /**/
var Box.ipd by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.ipd by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.ipd by Whying() /*from:stereo_wall_settings*/ /**/
var Box.respawn by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.respawn by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.respawn by Whying() /*from:stereo_wall_settings*/ /**/
var Box.pointSize by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.pointSize by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.pointSize by Whying() /*from:stereo_wall_settings*/ /**/
var Box.pointBrightness by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.pointBrightness by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.pointBrightness by Whying() /*from:stereo_wall_settings*/ /**/
var Box.lineBrightness by Inheritance<Float>() /*from:stereo_wall_settings*/ /**/
val Once.lineBrightness by Onceing<Float>() /*from:stereo_wall_settings*/ /**/
val Why.lineBrightness by Whying() /*from:stereo_wall_settings*/ /**/
