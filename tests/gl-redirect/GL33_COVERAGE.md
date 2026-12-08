# GL redirect per-class coverage comparison

Bytecode conversion only, not GL semantics or in-game acceptance. Duplicate occurrences preserved; jar identity is not supplied by the source detail format.

| Metric | Before | After | Delta |
|---|---:|---:|---:|
| candidates | 88 | 88 | 0 |
| convert | 72 | 76 | 4 |
| incomplete | 16 | 12 | -4 |
| mappings | 208 | 790 | 582 |

| Class / occurrence | Before | After | Change | Remaining blocking signatures |
|---|---|---|---|---|
| `com.lowdragmc.lowdraglib.client.scene.FBOWorldSceneRenderer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.scene.ImmediateWorldSceneRenderer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.scene.WorldSceneRenderer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.shader.Shaders` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.shader.management.Shader` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.shader.management.Shader$ShaderType` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.shader.management.ShaderProgram` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.shader.management.ShaderSSBO` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.shader.management.ShaderUBO` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.shader.uniform.UniformCache` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.utils.RenderUtils` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.utils.ShaderUtils` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.utils.glu.Project` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `com.lowdragmc.lowdraglib.client.utils.glu.Util` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `guideme.internal.screen.DocumentScreen` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `guideme.internal.siteexport.SiteExporter` / 1 | INCOMPLETE | REWRITTEN | conversion changed | `` |
| `icyllis.arc3d.opengl.GLCaps_GL` / 1 | INCOMPLETE | INCOMPLETE | blocking signatures changed | `[org/lwjgl/opengl/GL42C.glGetInternalformati(III)I, org/lwjgl/opengl/GL42C.glGetInternalformativ(IIILjava/nio/IntBuffer;)V, org/lwjgl/opengl/GL41C.glShaderBinary(Ljava/nio/IntBuffer;ILjava/nio/ByteBuffer;)V, org/lwjgl/opengl/GL42C.glDrawArraysInstancedBaseInstance(IIIII)V, org/lwjgl/opengl/GL42C.nglDrawElementsInstancedBaseVertexBaseInstance(IIIJIII)V, org/lwjgl/opengl/GL42C.glTexStorage2D(IIIII)V, org/lwjgl/opengl/GL43C.glInvalidateBufferSubData(IJJ)V, org/lwjgl/opengl/GL43C.glInvalidateFramebuffer(ILjava/nio/IntBuffer;)V, org/lwjgl/opengl/GL43C.glCopyImageSubData(IIIIIIIIIIIIIII)V, org/lwjgl/opengl/GL43C.nglObjectLabel(IIIJ)V, org/lwjgl/opengl/GL43C.glObjectLabel(IILjava/lang/CharSequence;)V, org/lwjgl/opengl/GL43C.glBindVertexBuffer(IIJI)V, org/lwjgl/opengl/GL43C.glVertexAttribFormat(IIIZI)V, org/lwjgl/opengl/GL43C.glVertexAttribIFormat(IIII)V, org/lwjgl/opengl/GL43C.glVertexAttribBinding(II)V, org/lwjgl/opengl/GL43C.glVertexBindingDivisor(II)V, org/lwjgl/opengl/GL44C.nglBufferStorage(IJJI)V, org/lwjgl/opengl/NVTextureBarrier.glTextureBarrierNV()V, org/lwjgl/opengl/GL45C.glTextureBarrier()V, org/lwjgl/opengl/GL45C.nglNamedBufferData(IJJI)V, org/lwjgl/opengl/GL45C.nglNamedBufferSubData(IJJJ)V, org/lwjgl/opengl/GL45C.nglMapNamedBufferRange(IJJI)J, org/lwjgl/opengl/GL45C.glUnmapNamedBuffer(I)Z, org/lwjgl/opengl/GL45C.nglNamedBufferStorage(IJJI)V, org/lwjgl/opengl/GL45C.glCopyNamedBufferSubData(IIJJJ)V, org/lwjgl/opengl/GL45C.glCreateTextures(I)I, org/lwjgl/opengl/GL45C.glTextureParameteri(III)V, org/lwjgl/opengl/GL45C.glTextureParameteriv(IILjava/nio/IntBuffer;)V, org/lwjgl/opengl/GL45C.glTextureSubImage2D(IIIIIIIIJ)V, org/lwjgl/opengl/GL45C.glTextureStorage2D(IIIII)V, org/lwjgl/opengl/GL45C.glCreateVertexArrays()I, org/lwjgl/opengl/GL45C.glEnableVertexArrayAttrib(II)V]` |
| `icyllis.arc3d.opengl.GLDevice` / 1 | INCOMPLETE | INCOMPLETE | unchanged | `[org/lwjgl/opengl/GL45C.glGenerateTextureMipmap(I)V]` |
| `icyllis.arc3d.opengl.GLUniformBuffer` / 1 | INCOMPLETE | INCOMPLETE | unchanged | `[org/lwjgl/opengl/GL45C.glNamedBufferStorage(IJI)V]` |
| `icyllis.arc3d.opengl.GLUniformDataManager` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.arc3d.opengl.GLUtil` / 1 | INCOMPLETE | INCOMPLETE | unchanged | `[org/lwjgl/opengl/GL.createCapabilities()Lorg/lwjgl/opengl/GLCapabilities;]` |
| `icyllis.modernui.ModernUI` / 1 | INCOMPLETE | INCOMPLETE | unchanged | `[org/lwjgl/opengl/GL.getFunctionProvider()Lorg/lwjgl/system/FunctionProvider;]` |
| `icyllis.modernui.ModernUI$ViewRootImpl` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.core.Core` / 1 | INCOMPLETE | INCOMPLETE | unchanged | `[org/lwjgl/opengl/GL43C.glGetPointer(I)J, org/lwjgl/opengl/ARBDebugOutput.glDebugMessageCallbackARB(Lorg/lwjgl/opengl/GLDebugMessageARBCallbackI;J)V, org/lwjgl/opengl/AMDDebugOutput.glDebugMessageCallbackAMD(Lorg/lwjgl/opengl/GLDebugMessageAMDCallbackI;J)V, org/lwjgl/opengl/GLDebugMessageCallback.getMessage(IJ)Ljava/lang/String;]` |
| `icyllis.modernui.core.Core$2` / 1 | INCOMPLETE | INCOMPLETE | unchanged | `[org/lwjgl/opengl/GLDebugMessageARBCallback.<init>()V, org/lwjgl/opengl/GLDebugMessageARBCallback.getMessage(IJ)Ljava/lang/String;]` |
| `icyllis.modernui.core.Core$3` / 1 | INCOMPLETE | INCOMPLETE | unchanged | `[org/lwjgl/opengl/GLDebugMessageAMDCallback.<init>()V, org/lwjgl/opengl/GLDebugMessageAMDCallback.getMessage(IJ)Ljava/lang/String;]` |
| `icyllis.modernui.graphics.GLSurface` / 1 | INCOMPLETE | REWRITTEN | conversion changed | `` |
| `icyllis.modernui.mc.UIManager` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.forge.UIManagerForge` / 1 | INCOMPLETE | INCOMPLETE | blocking signatures changed | `[org/lwjgl/opengl/GL45C.glGetTextureLevelParameteri(III)I, org/lwjgl/opengl/GL45C.glGetTextureParameteri(II)I]` |
| `icyllis.modernui.mc.testforge.shader.GLProgram` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.program.ArcProgram` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.program.ArcProgram$Fill` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.program.ArcProgram$Stroke` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.program.CircleProgram` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.program.CircleProgram$Fill` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.program.CircleProgram$Stroke` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.program.RectProgram$Feathered` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.program.RoundRectProgram` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.program.RoundRectProgram$Fill` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.program.RoundRectProgram$Stroke` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.uniform.UniformFloat` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.shader.uniform.UniformVec4` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.testforge.trash.GLVertexAttrib` / 1 | INCOMPLETE | INCOMPLETE | unchanged | `[org/lwjgl/opengl/GL45C.glEnableVertexArrayAttrib(II)V, org/lwjgl/opengl/GL45C.glVertexArrayAttribFormat(IIIIZI)V, org/lwjgl/opengl/GL45C.glVertexArrayAttribBinding(III)V]` |
| `icyllis.modernui.mc.testforge.trash.GLVertexFormat` / 1 | INCOMPLETE | INCOMPLETE | unchanged | `[org/lwjgl/opengl/GL45C.glCreateVertexArrays()I, org/lwjgl/opengl/GL45C.glVertexArrayVertexBuffer(IIIJI)V, org/lwjgl/opengl/GL45C.glVertexArrayBindingDivisor(III)V, org/lwjgl/opengl/GL45C.glVertexArrayElementBuffer(II)V]` |
| `icyllis.modernui.mc.text.BitmapFont` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.text.EffectRenderType` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `icyllis.modernui.mc.text.GLFontAtlas` / 1 | INCOMPLETE | INCOMPLETE | unchanged | `[org/lwjgl/opengl/GL45C.glGetTextureImage(IIIIIJ)V]` |
| `icyllis.modernui.mc.text.TextRenderType` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `net.createmod.catnip.gui.element.StencilElement` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `net.sixik.sdm_core.modules.imgui.ImGuiExtension` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.common.exception.OpenGLException` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.common.graphics.ImprovedFramebuffer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.common.graphics.PixelBuffers` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.common.icon.XaeroIconAtlas$Builder` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.common.minimap.region.MinimapChunk` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.common.minimap.render.MinimapFBORenderer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.common.minimap.render.MinimapRenderer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.common.minimap.render.MinimapRendererHelper` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.common.minimap.write.MinimapWriter` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.common.mods.SupportXaeroWorldmap` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.hud.minimap.radar.icon.RadarIconManager` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.hud.minimap.radar.icon.creator.RadarIconCreator` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.hud.minimap.radar.icon.creator.render.form.model.part.RadarIconModelPartPrerenderer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.hud.minimap.radar.icon.creator.render.form.sprite.RadarIconSpriteFormPrerenderer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.hud.minimap.radar.icon.creator.render.trace.EntityRenderTracer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.hud.render.HudRenderer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.lib.client.gui.widget.online.loader.ImageWidgetLoader` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.lib.client.gui.widget.online.loader.ImageWidgetLoader` / 2 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.MapLimiter` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.MapProcessor` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.element.MapElementRenderHandler` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.exception.OpenGLException` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.file.export.PNGExporter` / 1 | INCOMPLETE | REWRITTEN | conversion changed | `` |
| `xaero.map.graphics.GLObjectDeleter` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.graphics.ImprovedFramebuffer` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.graphics.PixelBuffers` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.graphics.TextureUpload$BranchDownload` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.graphics.TextureUpload$BranchUpdate` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.graphics.TextureUpload$Compressed` / 1 | INCOMPLETE | REWRITTEN | conversion changed | `` |
| `xaero.map.graphics.TextureUpload$Normal` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.graphics.TextureUpload$SubsequentNormal` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.graphics.TextureUploadBenchmark` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.graphics.TextureUploader` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.gui.GuiMap` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.icon.XaeroIconAtlas$Builder` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.misc.Misc` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.region.texture.LeafRegionTexture` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
| `xaero.map.region.texture.RegionTexture` / 1 | REWRITTEN | REWRITTEN | unchanged | `` |
