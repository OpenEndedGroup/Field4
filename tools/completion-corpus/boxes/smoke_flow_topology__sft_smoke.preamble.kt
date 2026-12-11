import afield.simulation.agents.ShaderSmokeSystem
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.smoke by Inheritance<ShaderSmokeSystem>() /**/
val Once.smoke by Onceing<ShaderSmokeSystem>() /**/
val Why.smoke by Whying() /**/
var Box.window by Inheritance<Window>() /*from:sft_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:sft_renderer*/ /**/
val Why.window by Whying() /*from:sft_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:sft_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:sft_renderer*/ /**/
val Why.renderer by Whying() /*from:sft_renderer*/ /**/
