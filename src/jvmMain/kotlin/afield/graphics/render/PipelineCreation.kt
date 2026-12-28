/**
 * The pipeline construction [Module], [MeshModule] and [ComputeModule] have in common: shader stages,
 * the pipeline layout, and the fixed-function state of a rasterising pipeline.
 *
 * Every struct is allocated on the caller's [MemoryStack] frame and consumed by the Vulkan call made
 * here, so nothing returned points into it except [shaderStages]' buffer, which the caller's frame owns.
 */

package afield.graphics.render

import afield.app.diagnostics.LatencySpans
import afield.graphics.vulkan.device.DescriptorSetLayout.SimpleDescriptorSetLayout
import afield.graphics.vulkan.device.nameObject
import afield.graphics.vulkan.util.vkCheck
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK13.*

/** One `main` entry point per `(stage bit, shader module)` pair, allocated on [stack]. */
internal fun shaderStages(stack: MemoryStack, vararg stages: Pair<Int, Long>): VkPipelineShaderStageCreateInfo.Buffer {
    val infos = VkPipelineShaderStageCreateInfo.calloc(stages.size, stack)
    stages.forEachIndexed { i, (stage, module) ->
        infos[i].sType(VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO)
            .stage(stage).pName(stack.UTF8("main")).module(module)
    }
    return infos
}

/**
 * Create and name a module's pipeline layout: [layouts] as sets 0 upwards, which must be contiguous,
 * and one push constant range visible to [pushConstantStages] when [pushConstantSize] is positive.
 */
internal fun createModulePipelineLayout(
    stack: MemoryStack,
    parameters: Parameters,
    layouts: Map<Int, SimpleDescriptorSetLayout>,
    pushConstantStages: Int,
    pushConstantSize: Int
): Long {
    var vpcr: VkPushConstantRange.Buffer? = null
    if (pushConstantSize > 0) {
        vpcr = VkPushConstantRange.calloc(1, stack)
            .stageFlags(pushConstantStages).offset(0).size(pushConstantSize)
    }

    val highestSet = layouts.keys.maxOrNull() ?: -1
    val ppLayout = if (highestSet >= 0) stack.callocLong(highestSet + 1) else null
    ppLayout?.let { buf ->
        for (s in 0..highestSet) {
            val layout = layouts[s] ?: throw IllegalArgumentException(
                "Pipeline layout is missing descriptor set $s. Make sets contiguous starting at set=0."
            )
            buf.put(s, layout.vkDescriptorLayout)
        }
    }

    val pli = VkPipelineLayoutCreateInfo.calloc(stack).sType(VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO)
    ppLayout?.let { pli.pSetLayouts(it) }
    vpcr?.let { pli.pPushConstantRanges(it) }

    val lp = stack.mallocLong(1)
    vkCheck(
        vkCreatePipelineLayout(parameters.renderer.device.vkDevice, pli, null, lp),
        "Failed to create pipeline layout"
    )
    parameters.renderer.device.nameObject(
        lp[0], VK_OBJECT_TYPE_PIPELINE_LAYOUT, "${parameters.name} PipelineLayout"
    )
    return lp[0]
}

/**
 * Create a dynamic-rendering graphics pipeline from [parameters] and return its handle, which the
 * caller owns and names.
 *
 * A null [vertexInput] means a mesh pipeline: it has no vertex input or input assembly state, the
 * primitive topology is not dynamic, and [Parameters.viewportSwizzles] apply.
 *
 * [update] marks a hot-reload build, which may run off the main runloop and so holds the pipeline
 * cache's monitor. [layout] is asked for only once the fixed state has been accepted, so a rejected
 * setting does not first create a pipeline layout.
 */
internal fun createGraphicsPipeline(
    stack: MemoryStack,
    parameters: Parameters,
    stages: VkPipelineShaderStageCreateInfo.Buffer,
    vertexInput: VkPipelineVertexInputStateCreateInfo?,
    update: Boolean = false,
    layout: () -> Long
): Long {
    val ia = vertexInput?.let {
        val ia = VkPipelineInputAssemblyStateCreateInfo.calloc(stack)
            .sType(VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO)
            .topology(parameters.primitiveType)
        when (parameters.primitiveType) {
            VK_PRIMITIVE_TOPOLOGY_TRIANGLE_FAN,
            VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP,
            VK_PRIMITIVE_TOPOLOGY_LINE_STRIP,
            VK_PRIMITIVE_TOPOLOGY_LINE_STRIP_WITH_ADJACENCY,
            VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP_WITH_ADJACENCY -> ia.primitiveRestartEnable(true)
        }
        ia
    }

    val dynamicViewportCount = parameters.viewportCount.coerceAtLeast(1)
    val vp = VkPipelineViewportStateCreateInfo.calloc(stack)
        .sType(VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO)
        .viewportCount(dynamicViewportCount)
        .scissorCount(dynamicViewportCount)
    if (vertexInput == null) vp.attachSwizzles(parameters, stack)

    val rs = VkPipelineRasterizationStateCreateInfo.calloc(stack)
        .sType(VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO).polygonMode(parameters.fillMode)
        .cullMode(VK_CULL_MODE_NONE).frontFace(VK_FRONT_FACE_CLOCKWISE).lineWidth(1.0f)

    val ms = VkPipelineMultisampleStateCreateInfo.calloc(stack)
        .sType(VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO)
        .rasterizationSamples(VK_SAMPLE_COUNT_1_BIT)

    var ds: VkPipelineDepthStencilStateCreateInfo? = null
    if (parameters.depth > 0) {
        ds = VkPipelineDepthStencilStateCreateInfo.calloc(stack)
            .sType(VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO).depthTestEnable(true)
            .depthWriteEnable(parameters.depthWrite).depthCompareOp(parameters.depthCompareOp).depthBoundsTestEnable(false)
            .stencilTestEnable(false)
    }

    val colorFormats = if (parameters.colorFormats.isNotEmpty()) parameters.colorFormats
    else List(parameters.color) { parameters.imageFormat }
    require(colorFormats.isNotEmpty()) { "Must specify at least one color attachment" }
    val colorCount = colorFormats.size

    val blendAtt = VkPipelineColorBlendAttachmentState.calloc(colorCount, stack)
    for (i in 0 until colorCount) {
        val attachmentBlend = parameters.blend &&
            parameters.renderer.formatSupportsColorAttachmentBlend(colorFormats[i])
        blendAtt[i].colorWriteMask(
            (if (parameters.colorMask[0]) VK_COLOR_COMPONENT_R_BIT else 0) or
                (if (parameters.colorMask[1]) VK_COLOR_COMPONENT_G_BIT else 0) or
                (if (parameters.colorMask[2]) VK_COLOR_COMPONENT_B_BIT else 0) or
                (if (parameters.colorMask[3]) VK_COLOR_COMPONENT_A_BIT else 0)
        ).blendEnable(attachmentBlend).srcColorBlendFactor(parameters.srcColor)
            .dstColorBlendFactor(parameters.dstColor).colorBlendOp(parameters.colorBlendOp)
            .srcAlphaBlendFactor(parameters.srcAlpha).dstAlphaBlendFactor(parameters.dstAlpha)
            .alphaBlendOp(parameters.alphaBlendOp)
    }
    val cb = VkPipelineColorBlendStateCreateInfo.calloc(stack)
        .sType(VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO).pAttachments(blendAtt)

    val dynList = mutableListOf(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR)
    val device = parameters.renderer.device
    forEachDrawState(vertexInput != null, device.supportsExtendedDynamicState, device.supportsExtendedDynamicState3) {
        dynList.add(it)
    }
    val dynStates = stack.ints(*dynList.toIntArray())

    val dyn = VkPipelineDynamicStateCreateInfo.calloc(stack)
        .sType(VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO).pDynamicStates(dynStates)

    val pipelineLayout = layout()

    val renderInfo = VkPipelineRenderingCreateInfoKHR.calloc(1, stack)
        .sType(KHRDynamicRendering.VK_STRUCTURE_TYPE_PIPELINE_RENDERING_CREATE_INFO_KHR)

    val colorAttachmentFormats = stack.callocInt(colorCount)
    colorFormats.forEach { colorAttachmentFormats.put(it) }
    colorAttachmentFormats.flip()

    renderInfo.colorAttachmentCount(colorCount).pColorAttachmentFormats(colorAttachmentFormats)
        .depthAttachmentFormat(parameters.pipelineDepthFormat)
        .stencilAttachmentFormat(0)
        .viewMask(parameters.viewMask)

    val gp = VkGraphicsPipelineCreateInfo.calloc(1, stack).sType(VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO)
        .pStages(stages)
        .pViewportState(vp).pRasterizationState(rs).pMultisampleState(ms).pColorBlendState(cb)
        .pDynamicState(dyn).layout(pipelineLayout).renderPass(0).pNext(renderInfo.address())

    vertexInput?.let { gp.pVertexInputState(it) }
    ia?.let { gp.pInputAssemblyState(it) }
    ds?.let { gp.pDepthStencilState(it) }

    val lp = stack.mallocLong(1)
    fun build() = LatencySpans.time(if (update) "pipeline.update" else "pipeline.create", detail = "graphics") {
        vkCheck(
            vkCreateGraphicsPipelines(
                parameters.renderer.device.vkDevice,
                parameters.renderer.pipelineCache.vkPipelineCache,
                gp, null, lp
            ),
            if (update) "Error creating graphics pipeline update" else "Error creating graphics pipeline"
        )
    }
    if (update) synchronized(parameters.renderer.pipelineCache) { build() } else build()
    return lp[0]
}

/** Pipeline declarations and draw commands must agree. Mesh shaders supply their own topology. */
internal inline fun forEachDrawState(
    hasVertexInput: Boolean, extended: Boolean, extended3: Boolean, emit: (Int) -> Unit
) {
    emit(VK_DYNAMIC_STATE_DEPTH_TEST_ENABLE)
    if (extended) {
        if (hasVertexInput) emit(VK_DYNAMIC_STATE_PRIMITIVE_TOPOLOGY)
        emit(VK_DYNAMIC_STATE_CULL_MODE)
        emit(VK_DYNAMIC_STATE_FRONT_FACE)
    }
    if (extended3) emit(EXTExtendedDynamicState3.VK_DYNAMIC_STATE_DEPTH_CLAMP_ENABLE_EXT)
}

internal fun setDrawStates(cmd: VkCommandBuffer, parameters: Parameters, hasVertexInput: Boolean) {
    val device = parameters.renderer.device
    forEachDrawState(hasVertexInput, device.supportsExtendedDynamicState, device.supportsExtendedDynamicState3) { state ->
        when (state) {
            VK_DYNAMIC_STATE_DEPTH_TEST_ENABLE -> vkCmdSetDepthTestEnable(cmd, parameters.depth != 0 && parameters.depthTest)
            VK_DYNAMIC_STATE_PRIMITIVE_TOPOLOGY -> vkCmdSetPrimitiveTopology(cmd, parameters.primitiveType)
            VK_DYNAMIC_STATE_CULL_MODE -> vkCmdSetCullMode(cmd, VK_CULL_MODE_NONE)
            VK_DYNAMIC_STATE_FRONT_FACE -> vkCmdSetFrontFace(cmd, VK_FRONT_FACE_CLOCKWISE)
            EXTExtendedDynamicState3.VK_DYNAMIC_STATE_DEPTH_CLAMP_ENABLE_EXT ->
                EXTExtendedDynamicState3.vkCmdSetDepthClampEnableEXT(cmd, false)
            else -> error("Unhandled dynamic state $state")
        }
    }
}
