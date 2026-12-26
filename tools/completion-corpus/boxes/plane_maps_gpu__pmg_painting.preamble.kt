import afield.graphics.texture.LoadedTexture
import afield.math.linalg.Vector4f
import afield.graphics.closures.ShaderMap
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.photo by Inheritance<LoadedTexture>() /**/
val Once.photo by Onceing<LoadedTexture>() /**/
val Why.photo by Whying() /**/
var Box.shown by Inheritance<Vector4f>() /*from:pmg_map*/ /**/
val Once.shown by Onceing<Vector4f>() /*from:pmg_map*/ /**/
val Why.shown by Whying() /*from:pmg_map*/ /**/
var Box.warp by Inheritance<ShaderMap>() /*from:pmg_map*/ /**/
val Once.warp by Onceing<ShaderMap>() /*from:pmg_map*/ /**/
val Why.warp by Whying() /*from:pmg_map*/ /**/
var Box.window by Inheritance<Window>() /*from:pmg_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:pmg_renderer*/ /**/
val Why.window by Whying() /*from:pmg_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pmg_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pmg_renderer*/ /**/
val Why.renderer by Whying() /*from:pmg_renderer*/ /**/
