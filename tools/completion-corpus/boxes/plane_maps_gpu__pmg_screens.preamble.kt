import afield.graphics.closures.ShaderMap
import afield.graphics.texture.video.VideoTexture
import afield.graphics.vulkan.targets.RenderToTexture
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
var Box.spiral by Inheritance<ShaderMap>() /*from:pmg_inside*/ /**/
val Once.spiral by Onceing<ShaderMap>() /*from:pmg_inside*/ /**/
val Why.spiral by Whying() /*from:pmg_inside*/ /**/
var Box.film by Inheritance<VideoTexture>() /*from:pmg_film*/ /**/
val Once.film by Onceing<VideoTexture>() /*from:pmg_film*/ /**/
val Why.film by Whying() /*from:pmg_film*/ /**/
var Box.screen by Inheritance<RenderToTexture>() /*from:pmg_film*/ /**/
val Once.screen by Onceing<RenderToTexture>() /*from:pmg_film*/ /**/
val Why.screen by Whying() /*from:pmg_film*/ /**/
var Box.window by Inheritance<Window>() /*from:pmg_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:pmg_renderer*/ /**/
val Why.window by Whying() /*from:pmg_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pmg_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pmg_renderer*/ /**/
val Why.renderer by Whying() /*from:pmg_renderer*/ /**/
