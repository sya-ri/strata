package dev.s7a.strata.integration.minecraft.fabric

import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL13
import org.lwjgl.opengl.GL14
import org.lwjgl.opengl.GL15
import org.lwjgl.opengl.GL20
import org.lwjgl.opengl.GL21
import org.lwjgl.opengl.GL30
import org.lwjgl.opengl.GL31
import org.lwjgl.opengl.GL32
import org.lwjgl.opengl.GL33
import org.lwjgl.system.MemoryStack

/**
 * Restores OpenGL state touched by an isolated standard GUI render and texture readback.
 * Capture and close are confined to the current render thread and context; the snapshot owns no game or GPU resource.
 */
internal class MinecraftNativeFontGlState private constructor() : AutoCloseable {
    private val drawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)
    private val readFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
    private val viewport = integers(GL11.GL_VIEWPORT)
    private val scissor = integers(GL11.GL_SCISSOR_BOX)
    private val scissorEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
    private val depthEnabled = GL11.glIsEnabled(GL11.GL_DEPTH_TEST)
    private val depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC)
    private val depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK)
    private val blendEnabled = GL11.glIsEnabled(GL11.GL_BLEND)
    private val blendSourceRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB)
    private val blendDestinationRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB)
    private val blendSourceAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA)
    private val blendDestinationAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA)
    private val blendEquationRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB)
    private val blendEquationAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA)
    private val cullEnabled = GL11.glIsEnabled(GL11.GL_CULL_FACE)
    private val colorMask = integers(GL11.GL_COLOR_WRITEMASK).foldIndexed(0) { index, mask, component -> mask or (component shl index) }
    private val program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM)
    private val vertexArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING)
    private val arrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING)
    private val elementBuffer = GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING)
    private val uniformBuffer = GL11.glGetInteger(GL31.GL_UNIFORM_BUFFER_BINDING)
    private val pixelPackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING)
    private val pixelUnpackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING)
    private val packAlignment = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT)
    private val unpackAlignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT)
    private val activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE)
    private val textures = textureBindings()
    private val uniforms = uniformBindings()

    override fun close() {
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer)
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFramebuffer)
        GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
        GL11.glScissor(scissor[0], scissor[1], scissor[2], scissor[3])
        if (scissorEnabled) GL11.glEnable(GL11.GL_SCISSOR_TEST) else GL11.glDisable(GL11.GL_SCISSOR_TEST)
        if (depthEnabled) GL11.glEnable(GL11.GL_DEPTH_TEST) else GL11.glDisable(GL11.GL_DEPTH_TEST)
        GL11.glDepthFunc(depthFunction)
        GL11.glDepthMask(depthMask)
        if (blendEnabled) GL30.glEnablei(GL11.GL_BLEND, 0) else GL30.glDisablei(GL11.GL_BLEND, 0)
        GL14.glBlendFuncSeparate(blendSourceRgb, blendDestinationRgb, blendSourceAlpha, blendDestinationAlpha)
        GL20.glBlendEquationSeparate(blendEquationRgb, blendEquationAlpha)
        if (cullEnabled) GL11.glEnable(GL11.GL_CULL_FACE) else GL11.glDisable(GL11.GL_CULL_FACE)
        GL30.glColorMaski(0, colorMask and 1 != 0, colorMask and 2 != 0, colorMask and 4 != 0, colorMask and 8 != 0)
        GL20.glUseProgram(program)
        GL30.glBindVertexArray(vertexArray)
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, arrayBuffer)
        GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, elementBuffer)
        uniforms.forEachIndexed { index, binding ->
            if (binding.buffer == 0 || binding.length == 0L) {
                GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, index, binding.buffer)
            } else {
                GL30.glBindBufferRange(GL31.GL_UNIFORM_BUFFER, index, binding.buffer, binding.start, binding.length)
            }
        }
        GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, uniformBuffer)
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pixelPackBuffer)
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, pixelUnpackBuffer)
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, packAlignment)
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, unpackAlignment)
        textures.forEachIndexed { index, binding ->
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + index)
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, binding.texture)
            GL33.glBindSampler(index, binding.sampler)
        }
        GL13.glActiveTexture(activeTexture)
    }

    private fun textureBindings(): List<TextureBinding> =
        try {
            // Standard GUI TextureSetup exposes three samplers; other units are untouched by this scene.
            List(3) { index ->
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + index)
                TextureBinding(GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D), GL30.glGetIntegeri(GL33.GL_SAMPLER_BINDING, index))
            }
        } finally {
            GL13.glActiveTexture(activeTexture)
        }

    private fun uniformBindings(): List<UniformBinding> =
        List(GL11.glGetInteger(GL31.GL_MAX_UNIFORM_BUFFER_BINDINGS)) { index ->
            UniformBinding(
                GL30.glGetIntegeri(GL31.GL_UNIFORM_BUFFER_BINDING, index),
                GL32.glGetInteger64i(GL31.GL_UNIFORM_BUFFER_START, index),
                GL32.glGetInteger64i(GL31.GL_UNIFORM_BUFFER_SIZE, index),
            )
        }

    private fun integers(parameter: Int): IntArray =
        MemoryStack.stackPush().use { stack ->
            val result = stack.mallocInt(4)
            GL11.glGetIntegerv(parameter, result)
            IntArray(4) { result[it] }
        }

    private data class TextureBinding(
        val texture: Int,
        val sampler: Int,
    )

    private data class UniformBinding(
        val buffer: Int,
        val start: Long,
        val length: Long,
    )

    /**
     * Creates a context-bound snapshot before the isolated native GUI render begins.
     */
    companion object {
        /**
         * Returns a snapshot that the caller must close on the same render thread in finally or use.
         */
        fun capture(): MinecraftNativeFontGlState = MinecraftNativeFontGlState()
    }
}
