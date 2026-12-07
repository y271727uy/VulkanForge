package net.vulkanmod.integration.opengl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.util.Arrays;

/**
 * Render-thread-owned semantic state for the covered Vulkan-backed GL contract.
 * Backend fields may cache translated values, but compatibility reads come from this object.
 */
public final class GlCompatState {
    private static final int MAX_TEXTURE_UNITS = 32;

    private final GlCompatErrors errors = new GlCompatErrors();
    private final int[] textureBindings = new int[MAX_TEXTURE_UNITS];

    private boolean blendEnabled;
    private int blendSrcRgb;
    private int blendDstRgb;
    private int blendSrcAlpha;
    private int blendDstAlpha;
    private int blendEquationRgb;
    private int blendEquationAlpha;

    private boolean depthTestEnabled;
    private boolean depthWriteMask;
    private int depthCompareFunction;
    private float clearDepth;

    private boolean stencilTestEnabled;
    private StencilFaceState frontStencil;
    private StencilFaceState backStencil;
    private int clearStencil;
    private float clearColorRed;
    private float clearColorGreen;
    private float clearColorBlue;
    private float clearColorAlpha;

    private boolean cullEnabled;
    private int cullFace;
    private int frontFace;
    private int polygonMode;
    private boolean polygonOffsetEnabled;
    private boolean logicOpEnabled;
    private int logicOpFunction;

    private boolean colorMaskRed;
    private boolean colorMaskGreen;
    private boolean colorMaskBlue;
    private boolean colorMaskAlpha;
    private int viewportX;
    private int viewportY;
    private int viewportWidth;
    private int viewportHeight;
    private boolean scissorEnabled;
    private int scissorX;
    private int scissorY;
    private int scissorWidth;
    private int scissorHeight;

    private int activeTexture;
    private int arrayBuffer;
    private int elementArrayBuffer;
    private int vertexArray;
    private int drawFramebuffer;
    private int readFramebuffer;
    private int renderbuffer;
    private int currentProgram;

    private int packAlignment;
    private int unpackAlignment;
    private int packRowLength;
    private int unpackRowLength;
    private int packSkipPixels;
    private int unpackSkipPixels;
    private int packSkipRows;
    private int unpackSkipRows;

    public GlCompatState() {
        reset();
    }

    /** Restores the renderer's verified initial state, including its pre-existing blend default. */
    public void reset() {
        errors.clear();
        Arrays.fill(textureBindings, 0);

        blendEnabled = true;
        blendSrcRgb = GL11.GL_SRC_ALPHA;
        blendDstRgb = GL11.GL_ONE_MINUS_SRC_ALPHA;
        blendSrcAlpha = GL11.GL_ONE;
        blendDstAlpha = GL11.GL_ZERO;
        blendEquationRgb = GL14.GL_FUNC_ADD;
        blendEquationAlpha = GL14.GL_FUNC_ADD;

        depthTestEnabled = true;
        depthWriteMask = true;
        depthCompareFunction = GL11.GL_LEQUAL;
        clearDepth = 1.0f;

        stencilTestEnabled = false;
        frontStencil = StencilFaceState.defaults();
        backStencil = StencilFaceState.defaults();
        clearStencil = 0;
        clearColorRed = clearColorGreen = clearColorBlue = 0.0f;
        clearColorAlpha = 0.0f;

        cullEnabled = true;
        cullFace = GL11.GL_BACK;
        frontFace = GL11.GL_CCW;
        polygonMode = GL11.GL_FILL;
        polygonOffsetEnabled = false;
        logicOpEnabled = false;
        logicOpFunction = GL11.GL_COPY;

        colorMaskRed = true;
        colorMaskGreen = true;
        colorMaskBlue = true;
        colorMaskAlpha = true;
        viewportX = viewportY = viewportWidth = viewportHeight = 0;
        scissorEnabled = false;
        scissorX = scissorY = scissorWidth = scissorHeight = 0;

        activeTexture = GL13.GL_TEXTURE0;
        arrayBuffer = elementArrayBuffer = vertexArray = 0;
        drawFramebuffer = readFramebuffer = renderbuffer = currentProgram = 0;

        packAlignment = unpackAlignment = 4;
        packRowLength = unpackRowLength = 0;
        packSkipPixels = unpackSkipPixels = 0;
        packSkipRows = unpackSkipRows = 0;
    }

    public GlCompatErrors errors() {
        return errors;
    }

    public boolean enable(int cap) {
        return setCapability(cap, true);
    }

    public boolean disable(int cap) {
        return setCapability(cap, false);
    }

    public boolean isEnabled(int cap) {
        return switch (cap) {
            case GL11.GL_BLEND -> blendEnabled;
            case GL11.GL_DEPTH_TEST -> depthTestEnabled;
            case GL11.GL_STENCIL_TEST -> stencilTestEnabled;
            case GL11.GL_CULL_FACE -> cullEnabled;
            case GL11.GL_SCISSOR_TEST -> scissorEnabled;
            case GL11.GL_POLYGON_OFFSET_FILL -> polygonOffsetEnabled;
            case GL11.GL_COLOR_LOGIC_OP -> logicOpEnabled;
            default -> unsupportedBoolean(cap);
        };
    }

    private boolean setCapability(int cap, boolean enabled) {
        switch (cap) {
            case GL11.GL_BLEND -> blendEnabled = enabled;
            case GL11.GL_DEPTH_TEST -> depthTestEnabled = enabled;
            case GL11.GL_STENCIL_TEST -> stencilTestEnabled = enabled;
            case GL11.GL_CULL_FACE -> cullEnabled = enabled;
            case GL11.GL_SCISSOR_TEST -> scissorEnabled = enabled;
            case GL11.GL_POLYGON_OFFSET_FILL -> polygonOffsetEnabled = enabled;
            case GL11.GL_COLOR_LOGIC_OP -> logicOpEnabled = enabled;
            default -> {
                errors.record(GlCompatErrors.GL_INVALID_ENUM);
                return false;
            }
        }
        return true;
    }

    private boolean unsupportedBoolean(int value) {
        errors.record(GlCompatErrors.GL_INVALID_ENUM);
        return false;
    }

    public boolean setBlendFunc(int src, int dst) {
        return setBlendFuncSeparate(src, dst, src, dst);
    }

    public boolean setBlendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        if (!isBlendFactor(srcRgb) || !isBlendFactor(dstRgb)
                || !isBlendFactor(srcAlpha) || !isBlendFactor(dstAlpha)) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return false;
        }
        blendSrcRgb = srcRgb;
        blendDstRgb = dstRgb;
        blendSrcAlpha = srcAlpha;
        blendDstAlpha = dstAlpha;
        return true;
    }

    public boolean setBlendEquation(int rgb, int alpha) {
        if (!isBlendEquation(rgb) || !isBlendEquation(alpha)) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return false;
        }
        blendEquationRgb = rgb;
        blendEquationAlpha = alpha;
        return true;
    }

    public boolean setDepthFunc(int function) {
        if (!isCompareFunction(function)) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return false;
        }
        depthCompareFunction = function;
        return true;
    }

    public void setDepthMask(boolean enabled) {
        depthWriteMask = enabled;
    }

    public boolean setClearDepth(double depth) {
        if (Double.isNaN(depth) || depth < 0.0 || depth > 1.0) {
            errors.record(GlCompatErrors.GL_INVALID_VALUE);
            return false;
        }
        clearDepth = (float) depth;
        return true;
    }

    public void setStencilFunc(int function, int reference, int mask) {
        setStencilFuncSeparate(GL11.GL_FRONT_AND_BACK, function, reference, mask);
    }

    public void setStencilFuncSeparate(int face, int function, int reference, int mask) {
        if (!isCompareFunction(function)) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (!validStencilFace(face)) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (face == GL11.GL_FRONT || face == GL11.GL_FRONT_AND_BACK) {
            frontStencil = frontStencil.withFunction(function, reference, mask);
        }
        if (face == GL11.GL_BACK || face == GL11.GL_FRONT_AND_BACK) {
            backStencil = backStencil.withFunction(function, reference, mask);
        }
    }

    public void setStencilMask(int mask) {
        setStencilMaskSeparate(GL11.GL_FRONT_AND_BACK, mask);
    }

    public void setStencilMaskSeparate(int face, int mask) {
        if (!validStencilFace(face)) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (face == GL11.GL_FRONT || face == GL11.GL_FRONT_AND_BACK) {
            frontStencil = frontStencil.withWriteMask(mask);
        }
        if (face == GL11.GL_BACK || face == GL11.GL_FRONT_AND_BACK) {
            backStencil = backStencil.withWriteMask(mask);
        }
    }

    public void setStencilOp(int fail, int depthFail, int pass) {
        setStencilOpSeparate(GL11.GL_FRONT_AND_BACK, fail, depthFail, pass);
    }

    public void setStencilOpSeparate(int face, int fail, int depthFail, int pass) {
        if (!isStencilOperation(fail) || !isStencilOperation(depthFail) || !isStencilOperation(pass)) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (!validStencilFace(face)) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        if (face == GL11.GL_FRONT || face == GL11.GL_FRONT_AND_BACK) {
            frontStencil = frontStencil.withOperations(fail, depthFail, pass);
        }
        if (face == GL11.GL_BACK || face == GL11.GL_FRONT_AND_BACK) {
            backStencil = backStencil.withOperations(fail, depthFail, pass);
        }
    }

    public void setClearStencil(int value) {
        clearStencil = value;
    }

    public void setClearColor(float red, float green, float blue, float alpha) {
        clearColorRed = red;
        clearColorGreen = green;
        clearColorBlue = blue;
        clearColorAlpha = alpha;
    }

    public boolean setLogicOp(int operation) {
        if (!isLogicOperation(operation)) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return false;
        }
        logicOpFunction = operation;
        return true;
    }

    public void setCullFace(int face) {
        if (face != GL11.GL_FRONT && face != GL11.GL_BACK && face != GL11.GL_FRONT_AND_BACK) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        cullFace = face;
    }

    public void setFrontFace(int face) {
        if (face != GL11.GL_CW && face != GL11.GL_CCW) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        frontFace = face;
    }

    public boolean setPolygonMode(int mode) {
        if (mode != GL11.GL_POINT && mode != GL11.GL_LINE && mode != GL11.GL_FILL) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return false;
        }
        polygonMode = mode;
        return true;
    }

    public void setColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        colorMaskRed = red;
        colorMaskGreen = green;
        colorMaskBlue = blue;
        colorMaskAlpha = alpha;
    }

    public void setViewport(int x, int y, int width, int height) {
        if (width < 0 || height < 0) {
            errors.record(GlCompatErrors.GL_INVALID_VALUE);
            return;
        }
        viewportX = x;
        viewportY = y;
        viewportWidth = width;
        viewportHeight = height;
    }

    public void setScissorBox(int x, int y, int width, int height) {
        if (width < 0 || height < 0) {
            errors.record(GlCompatErrors.GL_INVALID_VALUE);
            return;
        }
        scissorX = x;
        scissorY = y;
        scissorWidth = width;
        scissorHeight = height;
    }

    public void activeTexture(int texture) {
        if (texture < GL13.GL_TEXTURE0 || texture >= GL13.GL_TEXTURE0 + MAX_TEXTURE_UNITS) {
            errors.record(GlCompatErrors.GL_INVALID_ENUM);
            return;
        }
        activeTexture = texture;
    }

    public void bindTexture2D(int texture) {
        textureBindings[activeTexture - GL13.GL_TEXTURE0] = texture;
    }

    public void bindArrayBuffer(int buffer) {
        arrayBuffer = validBinding(buffer) ? buffer : arrayBuffer;
    }

    public void bindElementArrayBuffer(int buffer) {
        elementArrayBuffer = validBinding(buffer) ? buffer : elementArrayBuffer;
    }

    public void bindVertexArray(int array) {
        vertexArray = validBinding(array) ? array : vertexArray;
    }

    public void bindDrawFramebuffer(int framebuffer) {
        drawFramebuffer = validBinding(framebuffer) ? framebuffer : drawFramebuffer;
    }

    public void bindReadFramebuffer(int framebuffer) {
        readFramebuffer = validBinding(framebuffer) ? framebuffer : readFramebuffer;
    }

    public void bindRenderbuffer(int buffer) {
        renderbuffer = validBinding(buffer) ? buffer : renderbuffer;
    }

    public void useProgram(int program) {
        currentProgram = validBinding(program) ? program : currentProgram;
    }

    private boolean validBinding(int id) {
        if (id < 0) {
            errors.record(GlCompatErrors.GL_INVALID_VALUE);
            return false;
        }
        return true;
    }

    public void pixelStore(int pname, int value) {
        if (value < 0) {
            errors.record(GlCompatErrors.GL_INVALID_VALUE);
            return;
        }
        switch (pname) {
            case GL11.GL_PACK_ALIGNMENT -> {
                if (!validAlignment(value)) return;
                packAlignment = value;
            }
            case GL11.GL_UNPACK_ALIGNMENT -> {
                if (!validAlignment(value)) return;
                unpackAlignment = value;
            }
            case GL12.GL_PACK_ROW_LENGTH -> packRowLength = value;
            case GL12.GL_UNPACK_ROW_LENGTH -> unpackRowLength = value;
            case GL12.GL_PACK_SKIP_PIXELS -> packSkipPixels = value;
            case GL12.GL_UNPACK_SKIP_PIXELS -> unpackSkipPixels = value;
            case GL12.GL_PACK_SKIP_ROWS -> packSkipRows = value;
            case GL12.GL_UNPACK_SKIP_ROWS -> unpackSkipRows = value;
            default -> errors.record(GlCompatErrors.GL_INVALID_ENUM);
        }
    }

    private boolean validAlignment(int value) {
        if (value != 1 && value != 2 && value != 4 && value != 8) {
            errors.record(GlCompatErrors.GL_INVALID_VALUE);
            return false;
        }
        return true;
    }

    public int getInteger(int pname) {
        return switch (pname) {
            case GL13.GL_ACTIVE_TEXTURE -> activeTexture;
            case GL11.GL_TEXTURE_BINDING_2D -> textureBindings[activeTexture - GL13.GL_TEXTURE0];
            case GL15.GL_ARRAY_BUFFER_BINDING -> arrayBuffer;
            case GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING -> elementArrayBuffer;
            case GL30.GL_VERTEX_ARRAY_BINDING -> vertexArray;
            case GL30.GL_DRAW_FRAMEBUFFER_BINDING -> drawFramebuffer;
            case GL30.GL_READ_FRAMEBUFFER_BINDING -> readFramebuffer;
            case GL30.GL_RENDERBUFFER_BINDING -> renderbuffer;
            case GL20.GL_CURRENT_PROGRAM -> currentProgram;
            case GL11.GL_DEPTH_FUNC -> depthCompareFunction;
            case GL11.GL_DEPTH_WRITEMASK -> depthWriteMask ? 1 : 0;
            case GL14.GL_BLEND_SRC_RGB -> blendSrcRgb;
            case GL14.GL_BLEND_DST_RGB -> blendDstRgb;
            case GL14.GL_BLEND_SRC_ALPHA -> blendSrcAlpha;
            case GL14.GL_BLEND_DST_ALPHA -> blendDstAlpha;
            case GL20.GL_BLEND_EQUATION_RGB -> blendEquationRgb;
            case GL20.GL_BLEND_EQUATION_ALPHA -> blendEquationAlpha;
            case GL11.GL_STENCIL_FUNC -> frontStencil.compareFunction;
            case GL11.GL_STENCIL_REF -> frontStencil.reference;
            case GL11.GL_STENCIL_VALUE_MASK -> frontStencil.compareMask;
            case GL11.GL_STENCIL_WRITEMASK -> frontStencil.writeMask;
            case GL20.GL_STENCIL_BACK_FUNC -> backStencil.compareFunction;
            case GL20.GL_STENCIL_BACK_REF -> backStencil.reference;
            case GL20.GL_STENCIL_BACK_VALUE_MASK -> backStencil.compareMask;
            case GL20.GL_STENCIL_BACK_WRITEMASK -> backStencil.writeMask;
            case GL11.GL_CULL_FACE_MODE -> cullFace;
            case GL11.GL_FRONT_FACE -> frontFace;
            case GL11.GL_STENCIL_CLEAR_VALUE -> clearStencil;
            case GL11.GL_PACK_ALIGNMENT -> packAlignment;
            case GL11.GL_UNPACK_ALIGNMENT -> unpackAlignment;
            case GL12.GL_PACK_ROW_LENGTH -> packRowLength;
            case GL12.GL_UNPACK_ROW_LENGTH -> unpackRowLength;
            case GL12.GL_PACK_SKIP_PIXELS -> packSkipPixels;
            case GL12.GL_UNPACK_SKIP_PIXELS -> unpackSkipPixels;
            case GL12.GL_PACK_SKIP_ROWS -> packSkipRows;
            case GL12.GL_UNPACK_SKIP_ROWS -> unpackSkipRows;
            default -> unsupportedInteger(pname);
        };
    }

    private int unsupportedInteger(int pname) {
        errors.record(GlCompatErrors.GL_INVALID_ENUM);
        return 0;
    }

    private static boolean validStencilFace(int face) {
        return face == GL11.GL_FRONT || face == GL11.GL_BACK || face == GL11.GL_FRONT_AND_BACK;
    }

    private static boolean isCompareFunction(int value) {
        return value >= GL11.GL_NEVER && value <= GL11.GL_ALWAYS;
    }

    private static boolean isBlendEquation(int value) {
        return value == GL14.GL_FUNC_ADD || value == GL14.GL_MIN || value == GL14.GL_MAX
                || value == GL14.GL_FUNC_SUBTRACT || value == GL14.GL_FUNC_REVERSE_SUBTRACT;
    }

    private static boolean isBlendFactor(int value) {
        return value == GL11.GL_ZERO || value == GL11.GL_ONE
                || value == GL11.GL_SRC_COLOR || value == GL11.GL_ONE_MINUS_SRC_COLOR
                || value == GL11.GL_DST_COLOR || value == GL11.GL_ONE_MINUS_DST_COLOR
                || value == GL11.GL_SRC_ALPHA || value == GL11.GL_ONE_MINUS_SRC_ALPHA
                || value == GL11.GL_DST_ALPHA || value == GL11.GL_ONE_MINUS_DST_ALPHA
                || value == GL14.GL_CONSTANT_COLOR || value == GL14.GL_ONE_MINUS_CONSTANT_COLOR
                || value == GL14.GL_CONSTANT_ALPHA || value == GL14.GL_ONE_MINUS_CONSTANT_ALPHA
                || value == GL14.GL_SRC_ALPHA_SATURATE;
    }

    private static boolean isStencilOperation(int value) {
        return value == GL11.GL_KEEP || value == GL11.GL_ZERO || value == GL11.GL_REPLACE
                || value == GL11.GL_INCR || value == GL11.GL_DECR || value == GL11.GL_INVERT
                || value == GL14.GL_INCR_WRAP || value == GL14.GL_DECR_WRAP;
    }

    private static boolean isLogicOperation(int value) {
        return value == GL11.GL_CLEAR || value == GL11.GL_SET || value == GL11.GL_COPY
                || value == GL11.GL_COPY_INVERTED || value == GL11.GL_NOOP || value == GL11.GL_INVERT
                || value == GL11.GL_AND || value == GL11.GL_NAND || value == GL11.GL_OR
                || value == GL11.GL_NOR || value == GL11.GL_XOR || value == GL11.GL_EQUIV
                || value == GL11.GL_AND_REVERSE || value == GL11.GL_AND_INVERTED
                || value == GL11.GL_OR_REVERSE || value == GL11.GL_OR_INVERTED;
    }

    public boolean blendEnabled() { return blendEnabled; }
    public int blendSrcRgb() { return blendSrcRgb; }
    public int blendDstRgb() { return blendDstRgb; }
    public int blendSrcAlpha() { return blendSrcAlpha; }
    public int blendDstAlpha() { return blendDstAlpha; }
    public int blendEquationRgb() { return blendEquationRgb; }
    public int blendEquationAlpha() { return blendEquationAlpha; }
    public boolean depthTestEnabled() { return depthTestEnabled; }
    public boolean depthWriteMask() { return depthWriteMask; }
    public int depthCompareFunction() { return depthCompareFunction; }
    public float clearDepth() { return clearDepth; }
    public boolean stencilTestEnabled() { return stencilTestEnabled; }
    public StencilFaceState frontStencil() { return frontStencil; }
    public StencilFaceState backStencil() { return backStencil; }
    public int clearStencil() { return clearStencil; }
    public float clearColorRed() { return clearColorRed; }
    public float clearColorGreen() { return clearColorGreen; }
    public float clearColorBlue() { return clearColorBlue; }
    public float clearColorAlpha() { return clearColorAlpha; }
    public boolean cullEnabled() { return cullEnabled; }
    public int cullFace() { return cullFace; }
    public int frontFace() { return frontFace; }
    public int polygonMode() { return polygonMode; }
    public boolean polygonOffsetEnabled() { return polygonOffsetEnabled; }
    public boolean logicOpEnabled() { return logicOpEnabled; }
    public int logicOpFunction() { return logicOpFunction; }
    public boolean colorMaskRed() { return colorMaskRed; }
    public boolean colorMaskGreen() { return colorMaskGreen; }
    public boolean colorMaskBlue() { return colorMaskBlue; }
    public boolean colorMaskAlpha() { return colorMaskAlpha; }
    public boolean scissorEnabled() { return scissorEnabled; }
    public int scissorX() { return scissorX; }
    public int scissorY() { return scissorY; }
    public int scissorWidth() { return scissorWidth; }
    public int scissorHeight() { return scissorHeight; }
    public int viewportX() { return viewportX; }
    public int viewportY() { return viewportY; }
    public int viewportWidth() { return viewportWidth; }
    public int viewportHeight() { return viewportHeight; }
    public int activeTexture() { return activeTexture; }
    public int textureBinding2D() { return textureBindings[activeTexture - GL13.GL_TEXTURE0]; }
    public int textureBinding2D(int unit) { return textureBindings[unit]; }
    public int arrayBuffer() { return arrayBuffer; }
    public int elementArrayBuffer() { return elementArrayBuffer; }
    public int vertexArray() { return vertexArray; }
    public int drawFramebuffer() { return drawFramebuffer; }
    public int readFramebuffer() { return readFramebuffer; }
    public int renderbuffer() { return renderbuffer; }
    public int currentProgram() { return currentProgram; }
    public int packAlignment() { return packAlignment; }
    public int unpackAlignment() { return unpackAlignment; }
    public int unpackRowLength() { return unpackRowLength; }
    public int unpackSkipPixels() { return unpackSkipPixels; }
    public int unpackSkipRows() { return unpackSkipRows; }

    public record StencilFaceState(int compareFunction, int reference, int compareMask, int writeMask,
                                   int failOperation, int depthFailOperation, int passOperation) {
        static StencilFaceState defaults() {
            return new StencilFaceState(GL11.GL_ALWAYS, 0, ~0, ~0,
                    GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
        }

        StencilFaceState withFunction(int function, int reference, int mask) {
            return new StencilFaceState(function, reference, mask, writeMask,
                    failOperation, depthFailOperation, passOperation);
        }

        StencilFaceState withWriteMask(int mask) {
            return new StencilFaceState(compareFunction, reference, compareMask, mask,
                    failOperation, depthFailOperation, passOperation);
        }

        StencilFaceState withOperations(int fail, int depthFail, int pass) {
            return new StencilFaceState(compareFunction, reference, compareMask, writeMask,
                    fail, depthFail, pass);
        }
    }
}
