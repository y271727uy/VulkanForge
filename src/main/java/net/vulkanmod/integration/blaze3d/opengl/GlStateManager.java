package net.vulkanmod.integration.blaze3d.opengl;

import java.nio.ByteBuffer;
import java.util.List;
import org.lwjgl.system.MemoryUtil;

public final class GlStateManager {
    private GlStateManager() {
    }

    public static void _disableBlend() { com.mojang.blaze3d.platform.GlStateManager._disableBlend(); }
    public static void _enableBlend() { com.mojang.blaze3d.platform.GlStateManager._enableBlend(); }
    public static void _enableDepthTest() { com.mojang.blaze3d.platform.GlStateManager._enableDepthTest(); }
    public static void _disableDepthTest() { com.mojang.blaze3d.platform.GlStateManager._disableDepthTest(); }
    public static void _depthMask(boolean value) { com.mojang.blaze3d.platform.GlStateManager._depthMask(value); }
    public static void _colorMask(boolean r, boolean g, boolean b, boolean a) { com.mojang.blaze3d.platform.GlStateManager._colorMask(r, g, b, a); }
    public static void _disablePolygonOffset() { com.mojang.blaze3d.platform.GlStateManager._disablePolygonOffset(); }
    public static void _enablePolygonOffset() { com.mojang.blaze3d.platform.GlStateManager._enablePolygonOffset(); }
    public static void _polygonOffset(float factor, float units) { com.mojang.blaze3d.platform.GlStateManager._polygonOffset(factor, units); }
    public static void _deleteTexture(int texture) { com.mojang.blaze3d.platform.GlStateManager._deleteTexture(texture); }
    public static int _getInteger(int param) { return com.mojang.blaze3d.platform.GlStateManager._getInteger(param); }
    public static void _texImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, ByteBuffer data) { com.mojang.blaze3d.platform.GlStateManager._texImage2D(target, level, internalFormat, width, height, border, format, type, data == null ? null : data.asIntBuffer()); }
    public static int _getTexLevelParameter(int target, int level, int pname) { return com.mojang.blaze3d.platform.GlStateManager._getTexLevelParameter(target, level, pname); }
    public static int glCreateShader(int type) { return com.mojang.blaze3d.platform.GlStateManager.glCreateShader(type); }
    public static void glShaderSource(int shader, String source) { com.mojang.blaze3d.platform.GlStateManager.glShaderSource(shader, List.of(source)); }
    public static void glCompileShader(int shader) { com.mojang.blaze3d.platform.GlStateManager.glCompileShader(shader); }
    public static int glGetShaderi(int shader, int pname) { return com.mojang.blaze3d.platform.GlStateManager.glGetShaderi(shader, pname); }
    public static String glGetShaderInfoLog(int shader, int maxLength) { return com.mojang.blaze3d.platform.GlStateManager.glGetShaderInfoLog(shader, maxLength); }
    public static int glGenFramebuffers() { return com.mojang.blaze3d.platform.GlStateManager.glGenFramebuffers(); }
    public static void _viewport(int x, int y, int width, int height) { com.mojang.blaze3d.platform.GlStateManager._viewport(x, y, width, height); }
    public static void _disableScissorTest() { com.mojang.blaze3d.platform.GlStateManager._disableScissorTest(); }
    public static void _enableScissorTest() { com.mojang.blaze3d.platform.GlStateManager._enableScissorTest(); }
    public static void _clear(int mask) { com.mojang.blaze3d.platform.GlStateManager._clear(mask, false); }
    public static void _clear(int mask, boolean getError) { com.mojang.blaze3d.platform.GlStateManager._clear(mask, getError); }
    public static void _bindTexture(int texture) { com.mojang.blaze3d.platform.GlStateManager._bindTexture(texture); }
    public static void _pixelStore(int pname, int param) { com.mojang.blaze3d.platform.GlStateManager._pixelStore(pname, param); }
    public static void _texSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, ByteBuffer pixels) { com.mojang.blaze3d.platform.GlStateManager._texSubImage2D(target, level, xOffset, yOffset, width, height, format, type, MemoryUtil.memAddressSafe(pixels)); }
    public static void _scissorBox(int x, int y, int width, int height) { com.mojang.blaze3d.platform.GlStateManager._scissorBox(x, y, width, height); }
    public static void _activeTexture(int texture) { com.mojang.blaze3d.platform.GlStateManager._activeTexture(texture); }
    public static void _texParameter(int target, int pname, int param) { com.mojang.blaze3d.platform.GlStateManager._texParameter(target, pname, param); }
    public static void _depthFunc(int func) { com.mojang.blaze3d.platform.GlStateManager._depthFunc(func); }
    public static void _enableCull() { com.mojang.blaze3d.platform.GlStateManager._enableCull(); }
    public static void _disableCull() { com.mojang.blaze3d.platform.GlStateManager._disableCull(); }
    public static void _blendFunc(int srcFactor, int dstFactor) { com.mojang.blaze3d.platform.GlStateManager._blendFunc(srcFactor, dstFactor); }
    public static void _blendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) { com.mojang.blaze3d.platform.GlStateManager._blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha); }
    public static void _blendEquation(int mode) { com.mojang.blaze3d.platform.GlStateManager._blendEquation(mode); }
    public static void _polygonMode(int face, int mode) { com.mojang.blaze3d.platform.GlStateManager._polygonMode(face, mode); }
    public static void _disableColorLogicOp() { com.mojang.blaze3d.platform.GlStateManager._disableColorLogicOp(); }
    public static void _enableColorLogicOp() { com.mojang.blaze3d.platform.GlStateManager._enableColorLogicOp(); }
    public static void _logicOp(int opcode) { com.mojang.blaze3d.platform.GlStateManager._logicOp(opcode); }
}


