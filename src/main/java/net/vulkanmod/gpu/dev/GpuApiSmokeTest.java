package net.vulkanmod.gpu.dev;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.vulkanmod.gpu.BlendFunction;
import net.vulkanmod.gpu.CommandEncoder;
import net.vulkanmod.gpu.DepthTestFunction;
import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuDevice;
import net.vulkanmod.gpu.IndexedDraw;
import net.vulkanmod.gpu.RenderPass;
import net.vulkanmod.gpu.RenderPipeline;
import net.vulkanmod.gpu.DynamicTransforms;
import net.vulkanmod.gpu.FilterMode;
import net.vulkanmod.gpu.GpuTexture;
import net.vulkanmod.gpu.GpuTextureView;
import net.vulkanmod.gpu.TextureFormat;
import net.vulkanmod.gpu.UniformType;
import net.vulkanmod.gpu.UniformValue;
import org.joml.Matrix4f;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.zip.CRC32;

/**
 * Dev check for the GPU API ({@code -Dvulkanmod.devGpuApiTest=true}), through {@link GpuDevice} only so both
 * backends can be compared on screen. In the title screen's top-left corner it draws a colour triangle directly,
 * next to it a 64x64 texture the same triangle was rendered into (cleared to dark blue first), and further right
 * the triangle again through per-pass values (moved by its model-view matrix, half transparent), then a quad drawn
 * with an index buffer from a vertex buffer rewritten each frame (its corner colours cycle).
 * <p>
 * Second row, textures: an uploaded 8x8 gradient (red grows to the right, green downwards, a white 2x2 block
 * written separately near the top-left) drawn with nearest filtering, the same with linear filtering, and a
 * texture cleared to grey whose right half is a copy of the left half of the offscreen texture.
 * Third row: a clipped green quad and an unclipped corner, the async readback of that texture, then
 * a depth-tested quad with its left half masked by copied depth. Fourth row: moving stripes and a tinted
 * copy of the nearest-filtered test texture, both drawn with custom GLSL pipelines. The final group draws
 * three transformed quads in one indexed call followed by automatic mip selection, a mip 1 view,
 * a single-channel upload and a floating-point render target.
 */
public final class GpuApiSmokeTest {
    private static final RenderPipeline PIPELINE = RenderPipeline.builder(new ResourceLocation("vulkanmod", "dev/smoke_triangle"))
            .withShader("position_color")
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .build();

    private static final RenderPipeline BLIT = RenderPipeline.builder(new ResourceLocation("vulkanmod", "dev/smoke_blit"))
            .withShader("position_tex")
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS)
            .withBlend(BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .build();
    private static final RenderPipeline CHECK_COLOR = checkPipeline("scissor", DepthTestFunction.NO_DEPTH_TEST);
    private static final RenderPipeline CHECK_DEPTH = checkPipeline("depth_copy", DepthTestFunction.LESS_DEPTH_TEST);
    private static final RenderPipeline SMOKE_WAVE = customPipeline("smoke_wave", DefaultVertexFormat.POSITION_COLOR)
            .withUniform("Time", UniformType.FLOAT)
            .withUniform("Tint", UniformType.VEC4)
            .build();
    private static final RenderPipeline SMOKE_TINT_TEX = customPipeline("smoke_tint_tex", DefaultVertexFormat.POSITION_TEX)
            .withUniform("Tint", UniformType.VEC4)
            .withSampler("Sampler0")
            .build();
    private static final int TARGET_SIZE = 64;
    private static final int CHECK_SIZE = 32;
    private static final int READBACK_WIDTH = 28;
    private static final int READBACK_HEIGHT = 26;
    private static final int READBACK_OFFSET = 4;
    private static final int RED = 0xFF902030;
    private static final int GREEN = 0xFF30E070;

    private static GpuBuffer vertices;
    private static GpuBuffer quad;
    private static GpuTextureView target;
    private static GpuBuffer animatedQuad;
    private static GpuBuffer quadIndices;
    private static GpuTextureView patternNearest;
    private static GpuTextureView patternLinear;
    private static GpuTextureView copyTarget;
    private static GpuBuffer patternNearestQuad;
    private static GpuBuffer patternLinearQuad;
    private static GpuBuffer copyQuad;
    private static GpuTextureView scissorTarget;
    private static GpuTextureView depthCopyTarget;
    private static GpuTextureView readbackTarget;
    private static GpuBuffer scissorQuad;
    private static GpuBuffer depthCopyQuad;
    private static GpuBuffer readbackQuad;
    private static ByteBuffer readbackPixels;
    private static boolean readbackUploaded;
    private static GpuBuffer waveQuad;
    private static GpuBuffer tintQuad;
    private static boolean customShadersLogged;
    private static ExtendedChecks extendedChecks;

    private GpuApiSmokeTest() {
    }

    public static void register() {
        if (Boolean.getBoolean("vulkanmod.devGpuApiTest")) {
            MinecraftForge.EVENT_BUS.addListener(GpuApiSmokeTest::onScreenRender);
        }
    }

    private static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof TitleScreen)) {
            return;
        }
        event.getGuiGraphics().flush();
        GpuDevice device = GpuDevice.get();
        if (vertices == null) {
            vertices = createVertices(device);
            quad = createQuad(device, 100, 10, 100 + TARGET_SIZE, 10 + TARGET_SIZE, true);
            GpuTexture texture = device.createTexture("vulkanmod smoke target",
                    GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC,
                    TextureFormat.RGBA8, TARGET_SIZE, TARGET_SIZE);
            target = device.createTextureView(texture);
            CommandEncoder setup = device.createCommandEncoder();
            patternNearest = device.createTextureView(createPattern(device, setup));
            GpuTexture linear = createPattern(device, setup);
            linear.setTextureFilter(FilterMode.LINEAR, FilterMode.LINEAR);
            patternLinear = device.createTextureView(linear);
            copyTarget = device.createTextureView(device.createTexture("vulkanmod smoke copy",
                    GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                    TextureFormat.RGBA8, TARGET_SIZE, TARGET_SIZE));
            patternNearestQuad = createQuad(device, 10, 100, 58, 148, false);
            patternLinearQuad = createQuad(device, 66, 100, 114, 148, false);
            copyQuad = createQuad(device, 122, 100, 170, 148, true);
            animatedQuad = device.createBuffer(() -> "vulkanmod smoke animated quad",
                    GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, 4 * DefaultVertexFormat.POSITION_COLOR.getVertexSize());
            quadIndices = createQuadIndices(device);
            waveQuad = createWaveQuad(device);
            tintQuad = createQuad(device, 98, 212, 146, 236, false);
            LogManager.getLogger("VulkanMod").info("GPU API smoke test drawing through the {} backend", device.getBackendName());
        }

        CommandEncoder encoder = device.createCommandEncoder();
        try (RenderPass pass = encoder.createRenderPass(() -> "vulkanmod smoke triangle")) {
            pass.setPipeline(PIPELINE);
            pass.setVertexBuffer(vertices);
            pass.draw(0, 3);
        }

        if (Boolean.getBoolean("vulkanmod.devGpuApiTest.triangleOnly")) {
            restoreDefaults();
            return;
        }

        // Per-pass values: the same triangle again, moved right by its model-view matrix and half transparent
        // through the colour modulator. Nothing here touches RenderSystem.
        try (RenderPass pass = encoder.createRenderPass(() -> "vulkanmod smoke transforms")) {
            pass.setPipeline(PIPELINE);
            pass.setTransforms(DynamicTransforms.of(new Matrix4f(RenderSystem.getModelViewMatrix()).translate(180.0F, 0.0F, 0.0F))
                    .withColorModulator(1.0F, 1.0F, 1.0F, 0.5F));
            pass.setVertexBuffer(vertices);
            pass.draw(0, 3);
        }

        // Indexed draw from a buffer rewritten every frame: a quad (two triangles) whose corner colours cycle.
        writeAnimatedQuad(encoder, 290, 10, 370, 90);
        try (RenderPass pass = encoder.createRenderPass(() -> "vulkanmod smoke indexed")) {
            pass.setPipeline(PIPELINE);
            pass.setVertexBuffer(animatedQuad);
            pass.setIndexBuffer(quadIndices, VertexFormat.IndexType.SHORT);
            pass.drawIndexed(0, 0, 6);
        }

        // Offscreen: the same triangle into the texture, with a projection covering the texture.
        try (RenderPass pass = encoder.createRenderPass(() -> "vulkanmod smoke offscreen", target, OptionalInt.of(0xFF202048))) {
            pass.setPipeline(PIPELINE);
            pass.setProjection(new Matrix4f().setOrtho(0, 100, 100, 0, -1000, 1000));
            pass.setTransforms(DynamicTransforms.of(new Matrix4f()));
            pass.setVertexBuffer(vertices);
            pass.draw(0, 3);
        }

        if (Boolean.getBoolean("vulkanmod.devGpuApiTest.noBlit")) {
            restoreDefaults();
            return;
        }
        try (RenderPass pass = encoder.createRenderPass(() -> "vulkanmod smoke blit")) {
            pass.setPipeline(BLIT);
            pass.bindTexture("Sampler0", target);
            pass.setVertexBuffer(quad);
            pass.draw(0, 4);
        }

        // Copy: clear to grey, then the left half of the offscreen texture into the right half.
        try (RenderPass ignored = encoder.createRenderPass(() -> "vulkanmod smoke copy clear", copyTarget, OptionalInt.of(0xFF404040))) {
        }
        encoder.copyTextureToTexture(target.texture(), copyTarget.texture(), 0, 0, TARGET_SIZE / 2, 0, TARGET_SIZE / 2, TARGET_SIZE);

        try (RenderPass pass = encoder.createRenderPass(() -> "vulkanmod smoke textures")) {
            pass.setPipeline(BLIT);
            pass.bindTexture("Sampler0", patternNearest);
            pass.setVertexBuffer(patternNearestQuad);
            pass.draw(0, 4);
            pass.bindTexture("Sampler0", patternLinear);
            pass.setVertexBuffer(patternLinearQuad);
            pass.draw(0, 4);
            pass.bindTexture("Sampler0", copyTarget);
            pass.setVertexBuffer(copyQuad);
            pass.draw(0, 4);
        }
        if (scissorTarget == null) {
            runTransferChecks(device, encoder);
        }
        if (readbackPixels != null) {
            encoder.writeToTexture(readbackTarget.texture(), readbackPixels, 0, 0, READBACK_WIDTH, READBACK_HEIGHT);
            readbackPixels = null;
            readbackUploaded = true;
        }
        try (RenderPass pass = encoder.createRenderPass(() -> "vulkanmod smoke transfer results")) {
            pass.setPipeline(BLIT);
            pass.bindTexture("Sampler0", scissorTarget);
            pass.setVertexBuffer(scissorQuad);
            pass.draw(0, 4);
            if (readbackUploaded) {
                pass.bindTexture("Sampler0", readbackTarget);
                pass.setVertexBuffer(readbackQuad);
                pass.draw(0, 4);
            }
            pass.bindTexture("Sampler0", depthCopyTarget);
            pass.setVertexBuffer(depthCopyQuad);
            pass.draw(0, 4);
        }
        drawCustomShaders(device, encoder);
        drawExtendedChecks(device, encoder);
        restoreDefaults();
    }

    private static RenderPipeline.Builder customPipeline(String name, VertexFormat format) {
        ResourceLocation shader = new ResourceLocation("vulkanmod", "dev/" + name);
        return RenderPipeline.builder(shader)
                .withVertexShader(shader)
                .withFragmentShader(shader)
                .withVertexFormat(format, VertexFormat.Mode.QUADS)
                .withUniform("ProjMat", UniformType.MAT4)
                .withUniform("ModelViewMat", UniformType.MAT4)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withCull(false);
    }

    private static void drawCustomShaders(GpuDevice device, CommandEncoder encoder) {
        try (RenderPass pass = encoder.createRenderPass(() -> "vulkanmod smoke custom shaders")) {
            pass.setPipeline(SMOKE_WAVE);
            pass.setUniform("Time", (System.nanoTime() % 4_000_000_000L) / 4_000_000_000.0F);
            pass.setUniform("Tint", 0.35F, 0.85F, 1.0F, 1.0F);
            pass.setVertexBuffer(waveQuad);
            pass.setIndexBuffer(quadIndices, VertexFormat.IndexType.SHORT);
            pass.drawIndexed(0, 0, 6);

            pass.setPipeline(SMOKE_TINT_TEX);
            pass.setUniform("Tint", 0.45F, 0.85F, 1.0F, 1.0F);
            pass.bindTexture("Sampler0", patternNearest);
            pass.setVertexBuffer(tintQuad);
            pass.draw(0, 4);
        }
        if (!customShadersLogged) {
            LogManager.getLogger("VulkanMod").info("GPU API smoke test compiled and drew smoke_wave and smoke_tint_tex through the {} backend",
                    device.getBackendName());
            customShadersLogged = true;
        }
    }

    private static void drawExtendedChecks(GpuDevice device, CommandEncoder encoder) {
        encoder.pushDebugGroup(() -> "GPU API smoke extended");
        try {
            if (extendedChecks == null) {
                extendedChecks = createExtendedChecks(device, encoder);
                LogManager.getLogger("VulkanMod").info("GPU API smoke {} debug groups supported={}",
                        device.getBackendName(), device.supportsDebugGroups());
            }
            ExtendedChecks checks = extendedChecks;
            int guiHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
            float x = guiHeight >= 267 ? 10 : 154;
            float y = guiHeight >= 267 ? 245 : 212;
            Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix()).translate(x, y, 0);
            try (RenderPass pass = encoder.createRenderPass(() -> "GPU API smoke multi-draw and mip views")) {
                pass.pushDebugGroup(() -> "Indexed batch");
                try {
                    pass.setPipeline(SMOKE_WAVE);
                    pass.setUniform("Time", 0.0F);
                    pass.drawMultipleIndexed(List.of(
                            batchQuad(checks.square(), modelView, 0, 1.0F, 0.4F, 0.3F),
                            batchQuad(checks.square(), modelView, 14, 0.4F, 1.0F, 0.4F),
                            batchQuad(checks.square(), modelView, 28, 0.35F, 0.65F, 1.0F)));
                } finally {
                    pass.popDebugGroup();
                }
                pass.pushDebugGroup(() -> "Mip and format samples");
                try {
                    pass.setPipeline(BLIT);
                    pass.setTransforms(DynamicTransforms.of(modelView));
                    pass.setVertexBuffer(checks.minifiedQuad());
                    pass.bindTexture("Sampler0", checks.mips());
                    pass.draw(0, 4);
                    pass.setVertexBuffer(checks.mipViewQuad());
                    pass.bindTexture("Sampler0", checks.mipOne());
                    pass.draw(0, 4);
                    pass.setVertexBuffer(checks.redQuad());
                    pass.bindTexture("Sampler0", checks.red());
                    pass.draw(0, 4);
                    pass.setVertexBuffer(checks.hdrQuad());
                    pass.bindTexture("Sampler0", checks.hdr());
                    pass.draw(0, 4);
                } finally {
                    pass.popDebugGroup();
                }
            }
        } finally {
            encoder.popDebugGroup();
        }
    }

    private static IndexedDraw batchQuad(GpuBuffer vertices, Matrix4f modelView, float x, float r, float g, float b) {
        Matrix4f transform = new Matrix4f(modelView).translate(x, 4, 0);
        return new IndexedDraw(vertices, quadIndices, VertexFormat.IndexType.SHORT, 0, 0, 6,
                DynamicTransforms.of(transform), Map.of("Tint", UniformValue.of(r, g, b, 1.0F)));
    }

    private static ExtendedChecks createExtendedChecks(GpuDevice device, CommandEncoder encoder) {
        int uploadAndSample = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
        int copyBoth = GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST;
        GpuTexture mips = device.createTexture("smoke mip colors", uploadAndSample | GpuTexture.USAGE_COPY_SRC,
                TextureFormat.RGBA8, 64, 64, 4);
        mips.setTextureFilter(FilterMode.NEAREST, FilterMode.NEAREST, true);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int[] colors = {0xF05030, 0x30E080, 0x3090F0, 0xE0BD20};
            ByteBuffer data = stack.malloc(64 * 64 * 4);
            for (int level = 0; level < colors.length; level++) {
                int width = mips.width(level);
                int height = mips.height(level);
                int rgb = colors[level];
                data.clear();
                for (int pixel = 0; pixel < width * height; pixel++) {
                    data.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb).put((byte) 255);
                }
                data.flip();
                encoder.writeToTexture(mips, data, level, 0, 0, width, height);
            }
        }
        try (GpuTexture copy = device.createTexture("smoke mip copy", copyBoth, TextureFormat.RGBA8, 4, 4)) {
            encoder.copyTextureToTexture(mips, copy, 1, 0, 0, 0, 0, 0, 4, 4);
            queueFormatCheck(device, encoder, copy, "mip1 copy", 0, 4, 4, 0xFF80E030);
        }

        GpuTexture red = device.createTexture("smoke RED8 copy", uploadAndSample | GpuTexture.USAGE_COPY_SRC,
                TextureFormat.RED8, 5, 5);
        try (GpuTexture source = device.createTexture("smoke RED8 upload", copyBoth, TextureFormat.RED8, 5, 5)) {
            ByteBuffer data = ByteBuffer.allocate(25);
            for (int y = 0; y < 5; y++) {
                for (int x = 0; x < 5; x++) {
                    data.put((byte) (48 + x * 40));
                }
            }
            data.flip();
            encoder.writeToTexture(source, data, 0, 0, 5, 5);
            encoder.copyTextureToTexture(source, red, 0, 0, 0, 0, 5, 5);
        }
        queueFormatCheck(device, encoder, red, "RED8", 0, 5, 5, 48);

        GpuTexture hdr = device.createTexture("smoke RGBA16F target", uploadAndSample
                | GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC, TextureFormat.RGBA16F, 16, 16, 2);
        GpuTextureView hdrMip = device.createTextureView(hdr, 1, 1);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(8 * 8 * 8);
            // Half floats: (0.25, 0.125, 0.75, 1.0).
            for (int i = 0; i < 64; i++) {
                data.putShort((short) 0x3400).putShort((short) 0x3000)
                        .putShort((short) 0x3A00).putShort((short) 0x3C00);
            }
            data.flip();
            encoder.writeToTexture(hdr, data, 1, 0, 0, 8, 8);
        }
        try (GpuBuffer quad = createColorQuad(device, 2, 2, 6, 6, 0xFFFFFF00);
             RenderPass pass = encoder.createRenderPass(() -> "GPU API smoke RGBA16F mip target", hdrMip, OptionalInt.empty())) {
            pass.setPipeline(CHECK_COLOR);
            pass.setProjection(new Matrix4f().setOrtho(0, 8, 8, 0, -1, 1));
            pass.setTransforms(DynamicTransforms.of(new Matrix4f()));
            pass.setVertexBuffer(quad);
            pass.draw(0, 4);
        }
        queueFormatCheck(device, encoder, hdr, "RGBA16F mip1", 1, 8, 8, 0x30003400);
        try (GpuTexture copy = device.createTexture("smoke RGBA16F copy", copyBoth, TextureFormat.RGBA16F, 8, 8)) {
            encoder.copyTextureToTexture(hdr, copy, 1, 0, 0, 0, 0, 0, 8, 8);
            queueFormatCheck(device, encoder, copy, "RGBA16F copy", 0, 8, 8, 0x30003400);
        }

        return new ExtendedChecks(device.createTextureView(mips), device.createTextureView(mips, 1, 1),
                device.createTextureView(red), hdrMip, createColorQuad(device, 0, 0, 12, 12, 0xFFFFFFFF),
                createQuad(device, 46, 8, 54, 16, false), createQuad(device, 59, 2, 79, 22, false),
                createQuad(device, 84, 2, 109, 22, false), createQuad(device, 114, 2, 139, 22, true));
    }

    private static void queueFormatCheck(GpuDevice device, CommandEncoder encoder, GpuTexture texture,
                                         String label, int level, int width, int height, int expectedFirst) {
        int bytes = width * height * texture.format().bytesPerPixel();
        GpuBuffer buffer = device.createBuffer(() -> "GPU API smoke " + label,
                GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, bytes);
        encoder.copyTextureToBuffer(texture, buffer, 0, () -> {
            try (buffer) {
                ByteBuffer pixels = ByteBuffer.allocate(bytes).order(ByteOrder.nativeOrder());
                buffer.read(0, pixels);
                int first = texture.format() == TextureFormat.RED8 ? Byte.toUnsignedInt(pixels.get(0)) : pixels.getInt(0);
                boolean matches = first == expectedFirst;
                if (texture.format() == TextureFormat.RGBA16F) {
                    int center = (width * (height / 2) + width / 2) * texture.format().bytesPerPixel();
                    matches &= pixels.getLong(center) == 0x3C0000003C003C00L;
                }
                CRC32 crc = new CRC32();
                crc.update(pixels.duplicate());
                LogManager.getLogger("VulkanMod").info("GPU API smoke {} {} {} crc32={}", device.getBackendName(),
                        label, matches ? "PASS" : "FAIL", Long.toHexString(crc.getValue()));
            }
        }, level, 0, 0, width, height);
    }

    private static GpuBuffer createColorQuad(GpuDevice device, float x0, float y0, float x1, float y1, int color) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(4 * DefaultVertexFormat.POSITION_COLOR.getVertexSize());
            putVertex(data, x0, y0, color);
            putVertex(data, x0, y1, color);
            putVertex(data, x1, y1, color);
            putVertex(data, x1, y0, color);
            data.flip();
            return device.createBuffer(() -> "GPU API smoke color quad", GpuBuffer.USAGE_VERTEX, data);
        }
    }

    private record ExtendedChecks(GpuTextureView mips, GpuTextureView mipOne, GpuTextureView red,
                                  GpuTextureView hdr, GpuBuffer square, GpuBuffer minifiedQuad,
                                  GpuBuffer mipViewQuad, GpuBuffer redQuad, GpuBuffer hdrQuad) {
    }

    private static GpuBuffer createWaveQuad(GpuDevice device) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(4 * DefaultVertexFormat.POSITION_COLOR.getVertexSize());
            putVertex(data, 10, 212, 0xFFFFFFFF);
            putVertex(data, 10, 236, 0xFFFFFFFF);
            putVertex(data, 90, 236, 0xFFFFFFFF);
            putVertex(data, 90, 212, 0xFFFFFFFF);
            data.flip();
            return device.createBuffer(() -> "vulkanmod smoke wave quad", GpuBuffer.USAGE_VERTEX, data);
        }
    }

    private static RenderPipeline checkPipeline(String name, DepthTestFunction depthTest) {
        return RenderPipeline.builder(new ResourceLocation("vulkanmod", "dev/smoke_" + name))
                .withShader("position_color")
                .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
                .withDepthTestFunction(depthTest)
                .withDepthWrite(false)
                .withCull(false)
                .build();
    }

    private static void runTransferChecks(GpuDevice device, CommandEncoder encoder) {
        int displayUsage = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;
        scissorTarget = checkTexture(device, "scissor", TextureFormat.RGBA8, displayUsage | GpuTexture.USAGE_COPY_SRC);
        depthCopyTarget = checkTexture(device, "depth copy color", TextureFormat.RGBA8, displayUsage);
        readbackTarget = device.createTextureView(device.createTexture("vulkanmod smoke readback result",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                TextureFormat.RGBA8, READBACK_WIDTH, READBACK_HEIGHT));
        scissorQuad = createQuad(device, 10, 156, 58, 204, true);
        readbackQuad = createQuad(device, 66, 156, 114, 204, true);
        depthCopyQuad = createQuad(device, 122, 156, 170, 204, true);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(4 * DefaultVertexFormat.POSITION_COLOR.getVertexSize());
            putVertex(data, 0, 0, GREEN);
            putVertex(data, 0, CHECK_SIZE, GREEN);
            putVertex(data, CHECK_SIZE, CHECK_SIZE, GREEN);
            putVertex(data, CHECK_SIZE, 0, GREEN);
            data.flip();
            try (GpuBuffer fill = device.createBuffer(() -> "vulkanmod smoke green quad", GpuBuffer.USAGE_VERTEX, data)) {
                Matrix4f projection = new Matrix4f().setOrtho(0, CHECK_SIZE, CHECK_SIZE, 0, -1, 1);
                try (RenderPass pass = encoder.createRenderPass(() -> "vulkanmod smoke scissor",
                        scissorTarget, OptionalInt.of(RED))) {
                    pass.setPipeline(CHECK_COLOR);
                    pass.setVertexBuffer(fill);
                    pass.setProjection(projection);
                    pass.setTransforms(DynamicTransforms.of(new Matrix4f()));
                    pass.enableScissor(6, 6, 13, 10);
                    pass.draw(0, 4);
                    pass.disableScissor();
                    pass.setTransforms(DynamicTransforms.of(new Matrix4f().translation(24, 2, 0).scale(0.125F, 0.125F, 1)));
                    pass.draw(0, 4);
                }
                queueColorCheck(device, encoder);

                GpuTextureView sourceColor = checkTexture(device, "depth source color", TextureFormat.RGBA8,
                        GpuTexture.USAGE_RENDER_ATTACHMENT);
                GpuTextureView sourceDepth = checkTexture(device, "depth source", TextureFormat.DEPTH32F,
                        GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC);
                GpuTextureView copiedDepth = checkTexture(device, "depth copy", TextureFormat.DEPTH32F,
                        GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC);
                try (GpuTexture sourceColorTexture = sourceColor.texture();
                     GpuTexture sourceDepthTexture = sourceDepth.texture();
                     GpuTexture copiedDepthTexture = copiedDepth.texture()) {
                    try (RenderPass ignored = encoder.createRenderPass(() -> "vulkanmod smoke source depth",
                            sourceColor, OptionalInt.of(RED), sourceDepth, OptionalDouble.of(0.25))) {
                    }
                    try (RenderPass ignored = encoder.createRenderPass(() -> "vulkanmod smoke destination depth",
                            depthCopyTarget, OptionalInt.of(RED), copiedDepth, OptionalDouble.of(0.75))) {
                    }
                    encoder.copyTextureToTexture(sourceDepthTexture, copiedDepthTexture, 0, 0, 0, 0, CHECK_SIZE / 2, CHECK_SIZE);
                    try (RenderPass pass = encoder.createRenderPass(() -> "vulkanmod smoke depth-tested draw",
                            depthCopyTarget, OptionalInt.empty(), copiedDepth, OptionalDouble.empty())) {
                        pass.setPipeline(CHECK_DEPTH);
                        pass.setVertexBuffer(fill);
                        pass.setProjection(projection);
                        // Clip depth 0.4 falls between the two clear values in both clip-space conventions.
                        pass.setTransforms(DynamicTransforms.of(new Matrix4f().translation(0, 0, -0.4F)));
                        pass.draw(0, 4);
                    }
                    queueDepthCheck(device, encoder, copiedDepthTexture);
                }
            }
        }
    }

    private static GpuTextureView checkTexture(GpuDevice device, String name, TextureFormat format, int usage) {
        return device.createTextureView(device.createTexture("vulkanmod smoke " + name, usage, format, CHECK_SIZE, CHECK_SIZE));
    }

    private static void queueColorCheck(GpuDevice device, CommandEncoder encoder) {
        int bytes = READBACK_WIDTH * READBACK_HEIGHT * Integer.BYTES;
        GpuBuffer buffer = device.createBuffer(() -> "vulkanmod smoke color readback",
                GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, READBACK_OFFSET + bytes);
        encoder.copyTextureToBuffer(scissorTarget.texture(), buffer, READBACK_OFFSET, () -> {
            try (buffer) {
                ByteBuffer pixels = ByteBuffer.allocateDirect(bytes);
                buffer.read(READBACK_OFFSET, pixels);
                int inside = pixels.getInt((3 * READBACK_WIDTH + 4) * Integer.BYTES);
                int outside = pixels.getInt((3 * READBACK_WIDTH + 3) * Integer.BYTES);
                int corner = pixels.getInt((23 * READBACK_WIDTH + 22) * Integer.BYTES);
                boolean matches = inside == 0x30E070FF && outside == 0x902030FF && corner == 0x30E070FF;
                CRC32 checksum = new CRC32();
                checksum.update(pixels.duplicate());
                LogManager.getLogger("VulkanMod").info(
                        "GPU API smoke {} readback/scissor {} RGBA inside={} outside={} unclipped={} crc32={}",
                        device.getBackendName(), matches ? "PASS" : "FAIL", Integer.toHexString(inside),
                        Integer.toHexString(outside), Integer.toHexString(corner), Long.toHexString(checksum.getValue()));
                readbackPixels = pixels;
            }
        }, 2, 3, READBACK_WIDTH, READBACK_HEIGHT);
    }

    private static void queueDepthCheck(GpuDevice device, CommandEncoder encoder, GpuTexture depth) {
        GpuBuffer buffer = device.createBuffer(() -> "vulkanmod smoke depth readback",
                GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, 2 * Float.BYTES);
        encoder.copyTextureToBuffer(depth, buffer, 0, () -> {
            try (buffer) {
                ByteBuffer values = ByteBuffer.allocate(2 * Float.BYTES).order(ByteOrder.nativeOrder());
                buffer.read(0, values);
                float copied = values.getFloat(0);
                float untouched = values.getFloat(Float.BYTES);
                boolean matches = copied == 0.25F && untouched == 0.75F;
                LogManager.getLogger("VulkanMod").info("GPU API smoke {} depth copy {} copied={} untouched={}",
                        device.getBackendName(), matches ? "PASS" : "FAIL", copied, untouched);
            }
        }, CHECK_SIZE / 2 - 1, CHECK_SIZE / 2, 2, 1);
    }

    /** Legacy GUI code after this assumes vanilla's default state. */
    private static void restoreDefaults() {
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static GpuBuffer createVertices(GpuDevice device) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(3 * DefaultVertexFormat.POSITION_COLOR.getVertexSize());
            putVertex(data, 10, 10, 0xFFFF4040);
            putVertex(data, 10, 90, 0xFF40FF40);
            putVertex(data, 90, 10, 0xFF4040FF);
            data.flip();
            return device.createBuffer(() -> "vulkanmod smoke triangle", GpuBuffer.USAGE_VERTEX, data);
        }
    }

    private static GpuBuffer createQuadIndices(GpuDevice device) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(6 * 2);
            data.putShort((short) 0).putShort((short) 1).putShort((short) 2);
            data.putShort((short) 2).putShort((short) 3).putShort((short) 0);
            data.flip();
            return device.createBuffer(() -> "vulkanmod smoke quad indices", GpuBuffer.USAGE_INDEX, data);
        }
    }

    private static void writeAnimatedQuad(CommandEncoder encoder, float x0, float y0, float x1, float y1) {
        double t = (System.currentTimeMillis() % 4000L) / 4000.0 * Math.PI * 2.0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(4 * DefaultVertexFormat.POSITION_COLOR.getVertexSize());
            putVertex(data, x0, y0, cycle(t));
            putVertex(data, x0, y1, cycle(t + Math.PI * 0.5));
            putVertex(data, x1, y1, cycle(t + Math.PI));
            putVertex(data, x1, y0, cycle(t + Math.PI * 1.5));
            data.flip();
            encoder.writeToBuffer(animatedQuad, 0, data);
        }
    }

    private static int cycle(double phase) {
        int r = (int) (127.5 + 127.5 * Math.sin(phase));
        int g = (int) (127.5 + 127.5 * Math.sin(phase + Math.PI * 2.0 / 3.0));
        int b = (int) (127.5 + 127.5 * Math.sin(phase + Math.PI * 4.0 / 3.0));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** 8x8 gradient, then a 2x2 white block written as a second, partial upload. */
    private static GpuTexture createPattern(GpuDevice device, CommandEncoder encoder) {
        GpuTexture texture = device.createTexture("vulkanmod smoke pattern",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, 8, 8);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer pixels = stack.malloc(8 * 8 * 4);
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    pixels.put((byte) (x * 32 + 16)).put((byte) (y * 32 + 16)).put((byte) 64).put((byte) 255);
                }
            }
            pixels.flip();
            encoder.writeToTexture(texture, pixels, 0, 0, 8, 8);

            ByteBuffer white = stack.malloc(2 * 2 * 4);
            for (int i = 0; i < 2 * 2 * 4; i++) {
                white.put((byte) 255);
            }
            white.flip();
            encoder.writeToTexture(texture, white, 1, 1, 2, 2);
        }
        return texture;
    }

    /**
     * Screen quad for a texture. Uploaded images have row 0 at the top; render targets (flipV) have it at the
     * bottom, as in vanilla's target blits.
     */
    private static GpuBuffer createQuad(GpuDevice device, float x0, float y0, float x1, float y1, boolean flipV) {
        float top = flipV ? 1.0F : 0.0F;
        float bottom = 1.0F - top;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(4 * DefaultVertexFormat.POSITION_TEX.getVertexSize());
            data.putFloat(x0).putFloat(y1).putFloat(0.0F).putFloat(0.0F).putFloat(bottom);
            data.putFloat(x1).putFloat(y1).putFloat(0.0F).putFloat(1.0F).putFloat(bottom);
            data.putFloat(x1).putFloat(y0).putFloat(0.0F).putFloat(1.0F).putFloat(top);
            data.putFloat(x0).putFloat(y0).putFloat(0.0F).putFloat(0.0F).putFloat(top);
            data.flip();
            return device.createBuffer(() -> "vulkanmod smoke quad", GpuBuffer.USAGE_VERTEX, data);
        }
    }

    private static void putVertex(ByteBuffer data, float x, float y, int argb) {
        data.putFloat(x).putFloat(y).putFloat(0.0F);
        data.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
    }
}
