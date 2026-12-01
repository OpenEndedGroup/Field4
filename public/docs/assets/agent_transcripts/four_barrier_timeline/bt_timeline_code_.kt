import afield.graphics.vulkan.device.BarrierRecorder
import afield.graphics.vulkan.device.BarrierTimeline

val report = BarrierRecorder.analyze()
println(report.summary())
println("issued per site: ${report.bySite}")

/*
One frame, left to right: a column per barrier call, a square per barrier in it, coloured by
the code that issued it; grey rules are the work between. The strip underneath is a render
graph's schedule, one bar per call it would issue.
*/
lines(BarrierTimeline.lines(), w = 900.0, h = 160.0, fitToSize = true)

val legend =
    BarrierTimeline.siteColors(BarrierRecorder.entries()).entries.joinToString("") { (site, c) ->
        val rgb = "rgb(${(c.x * 255).toInt()},${(c.y * 255).toInt()},${(c.z * 255).toInt()})"
        "<span style='display:inline-block;width:10px;height:10px;background:$rgb;margin:0 4px 0 12px'></span>$site"
    }
display("legend", "<div style='font:12px monospace'>$legend</div>")
