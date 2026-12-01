import afield.graphics.scene.fabricated.FabricateBuiltChain
import afield.graphics.scene.fabricated.StandardRenderer
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.chain by Inheritance<FabricateBuiltChain>() /**/
val Once.chain by Onceing<FabricateBuiltChain>() /**/
val Why.chain by Whying() /**/
var Box.bundle by Inheritance<StandardRenderer.Bundle>() /*from:bt_scene*/ /**/
val Once.bundle by Onceing<StandardRenderer.Bundle>() /*from:bt_scene*/ /**/
val Why.bundle by Whying() /*from:bt_scene*/ /**/
var Box.window by Inheritance<Window>() /*from:bt_renderer*/ /**/
val Once.window by Onceing<Window>() /*from:bt_renderer*/ /**/
val Why.window by Whying() /*from:bt_renderer*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:bt_renderer*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:bt_renderer*/ /**/
val Why.renderer by Whying() /*from:bt_renderer*/ /**/
