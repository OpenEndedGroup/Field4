package afield.media.reconstruction

import afield.document.graph.Box
import afield.graphics.vulkan.Renderer
import afield.graphics.shader.learning.LearnedShader
import afield.graphics.shader.learning.LearnedShaderSmoke
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.neural-tools.fallback
runner: jvm-main
entrypoint: afield.media.reconstruction.NeuralToolsFallbackSmoke
requiresDisplay: true
tags: [smoke, four, gpu, neural, fallback]
timeoutSec: 180
expect:
  exitCode: 0
  stdoutContains:
    - "NEURAL TOOLS FALLBACK CHECK DONE"
  stdoutNotContains: ["VUID-"]
  stderrNotContains: ["VUID-"]
*/
/** Exercises the same renderer with every newly optional native/hardware feature disabled. */
object NeuralToolsFallbackSmoke {
    @JvmStatic fun main(args: Array<String>) {
        System.setProperty("afield.ngx.disabled","true")
        System.setProperty("afield.opticalFlow.disabled","true")
        System.setProperty("afield.cooperativeVector.disabled","true")
        Options.enableVR=false;Options.enableHDR=false;Options.enableRayTracing=false;Options.doVulkanSDK()
        val window=Window("Field neural tools fallback");val renderer=Renderer(window);val box=Box("fallback")
        box.setPropertyRaw("renderer",renderer,doResync=false)
        try {Box.withBoxContextNow(box){
            check(!renderer.device.supportsOpticalFlow && !renderer.device.supportsCooperativeVector)
            check(NgxSupport.availability(renderer.device).isFailure && NgxSupport.rayReconstructionAvailability(renderer.device).isFailure)
            fun pump(){val end=renderer.frameCounter+8;while(renderer.frameCounter<end){window.pollEvents();renderer.render()}}
            ReconstructionDemo(renderer,null,ReconstructionSize(960,540)).use {demo->pump()
                check(ReconstructionCapture.read(renderer,demo.output).any { it>.2f })}
            if(LearnedShaderSmoke.arithmeticBuilt())LearnedShader(renderer,960,540,cooperative=false).use {demo->pump()
                check(ReconstructionCapture.read(renderer,demo.output).all { it.isFinite() })}
        }} finally {renderer.cleanup();window.cleanup()}
        println("NEURAL TOOLS FALLBACK CHECK DONE");exitProcess(0)
    }
}
