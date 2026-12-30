import afield.graphics.texture.HasImageView
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.paint.ShaderPigments
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.Renderer
var Box.rising by Inheritance<HasImageView>() /**/
val Once.rising by Onceing<HasImageView>() /**/
val Why.rising by Whying() /**/
var Box.falling by Inheritance<HasImageView>() /**/
val Once.falling by Onceing<HasImageView>() /**/
val Why.falling by Whying() /**/
var Box.tooth by Inheritance<FrameBufferGroup>() /*from:pigment_paper*/ /**/
val Once.tooth by Onceing<FrameBufferGroup>() /*from:pigment_paper*/ /**/
val Why.tooth by Whying() /*from:pigment_paper*/ /**/
var Box.paint by Inheritance<ShaderPigments>() /*from:pigment_palette*/ /**/
val Once.paint by Onceing<ShaderPigments>() /*from:pigment_palette*/ /**/
val Why.paint by Whying() /*from:pigment_palette*/ /**/
var Box.window by Inheritance<Window>() /*from:pigment_press*/ /**/
val Once.window by Onceing<Window>() /*from:pigment_press*/ /**/
val Why.window by Whying() /*from:pigment_press*/ /**/
var Box.renderer by Inheritance<Renderer>() /*from:pigment_press*/ /**/
val Once.renderer by Onceing<Renderer>() /*from:pigment_press*/ /**/
val Why.renderer by Whying() /*from:pigment_press*/ /**/
