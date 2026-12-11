import afield.cuda.GpuLink
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.toB by Inheritance<GpuLink>() /**/
val Once.toB by Onceing<GpuLink>() /**/
val Why.toB by Whying() /**/
var Box.toA by Inheritance<GpuLink>() /**/
val Once.toA by Onceing<GpuLink>() /**/
val Why.toA by Whying() /**/
var Box.particles by Inheritance<GpuLink.Mirror>() /**/
val Once.particles by Onceing<GpuLink.Mirror>() /**/
val Why.particles by Whying() /**/
var Box.rightPixels by Inheritance<GpuLink.Mirror>() /**/
val Once.rightPixels by Onceing<GpuLink.Mirror>() /**/
val Why.rightPixels by Whying() /**/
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
