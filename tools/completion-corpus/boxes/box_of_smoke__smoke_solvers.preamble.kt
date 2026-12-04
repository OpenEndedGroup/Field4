import afield.simulation.agents.ShaderSmokeSystem
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.smoke by Inheritance<ShaderSmokeSystem>() /*from:smoke_box*/ /**/
val Once.smoke by Onceing<ShaderSmokeSystem>() /*from:smoke_box*/ /**/
val Why.smoke by Whying() /*from:smoke_box*/ /**/
var Box.window by Inheritance<Window>() /*from:smoke_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:smoke_renderer*/ /**/
val Why.window by Whying() /*from:smoke_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:smoke_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:smoke_renderer*/ /**/
val Why.renderer by Whying() /*from:smoke_renderer*/ /**/
