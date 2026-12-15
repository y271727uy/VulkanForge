package net.vulkanmod.render.vertex;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GL reads vertex attributes from the submitted buffer's own format. Vanilla binds a ShaderInstance attribute to
 * the location of its position in the shader JSON and the buffer's element i to location i, so a target attribute
 * takes the same-named source element, else the source element at its own position when that element has the same
 * shape (POSITION_TEX_COLOR's UV0 feeds BLIT_SCREEN's UV). An attribute the buffer lacks reads the generic default
 * (0,0,0,1). A Vulkan pipeline bakes one stride and
 * layout, so when a buffer's format differs from the pipeline's (a mod registering a POSITION_COLOR shader
 * with POSITION_COLOR_TEX, then drawing POSITION_COLOR data) the bytes are repacked to the pipeline format.
 */
public final class VertexFormatRepack {
    private record Key(VertexFormat source, VertexFormat target) {}

    /** Per target attribute: source offset (or -1 for default fill), target offset, byte size, default pattern. */
    private record Plan(int sourceStride, int targetStride, int[] sourceOffsets, int[] targetOffsets, int[] sizes,
                        byte[][] defaults) {}

    private static final Map<Key, Plan> PLANS = new ConcurrentHashMap<>();

    private VertexFormatRepack() {}

    public static boolean needed(VertexFormat source, VertexFormat target) {
        return source != null && target != null && source != target && !source.equals(target)
                && !target.getElements().isEmpty();
    }

    /** Caller owns the returned native allocation. */
    public static ByteBuffer repack(ByteBuffer source, VertexFormat sourceFormat, VertexFormat targetFormat, int vertexCount) {
        Plan plan = PLANS.computeIfAbsent(new Key(sourceFormat, targetFormat), VertexFormatRepack::plan);
        ByteBuffer out = MemoryUtil.memCalloc(Math.max(1, vertexCount * plan.targetStride));
        long src = MemoryUtil.memAddress(source);
        long dst = MemoryUtil.memAddress(out);
        int attributes = plan.sizes.length;
        for (int v = 0; v < vertexCount; v++) {
            long s = src + (long) v * plan.sourceStride;
            long d = dst + (long) v * plan.targetStride;
            for (int a = 0; a < attributes; a++) {
                if (plan.sourceOffsets[a] >= 0) {
                    MemoryUtil.memCopy(s + plan.sourceOffsets[a], d + plan.targetOffsets[a], plan.sizes[a]);
                } else if (plan.defaults[a] != null) {
                    byte[] pattern = plan.defaults[a];
                    for (int i = 0; i < pattern.length; i++) MemoryUtil.memPutByte(d + plan.targetOffsets[a] + i, pattern[i]);
                }
            }
        }
        return out;
    }

    private static Plan plan(Key key) {
        List<VertexFormatElement> targetElements = key.target.getElements();
        List<String> targetNames = key.target.getElementAttributeNames();
        List<VertexFormatElement> sourceElements = key.source.getElements();
        List<String> sourceNames = key.source.getElementAttributeNames();

        int n = targetElements.size();
        int[] sourceOffsets = new int[n];
        int[] targetOffsets = new int[n];
        int[] sizes = new int[n];
        byte[][] defaults = new byte[n][];

        int targetOffset = 0;
        for (int t = 0; t < n; t++) {
            VertexFormatElement element = targetElements.get(t);
            targetOffsets[t] = targetOffset;
            sizes[t] = element.getByteSize();
            sourceOffsets[t] = -1;
            if (element.getUsage() != VertexFormatElement.Usage.PADDING) {
                int sourceOffset = 0;
                for (int s = 0; s < sourceElements.size(); s++) {
                    VertexFormatElement candidate = sourceElements.get(s);
                    if (sourceNames.get(s).equals(targetNames.get(t)) && candidate.getType() == element.getType()
                            && candidate.getCount() == element.getCount()) {
                        sourceOffsets[t] = sourceOffset;
                        break;
                    }
                    sourceOffset += candidate.getByteSize();
                }
                if (sourceOffsets[t] < 0 && t < sourceElements.size()) {
                    VertexFormatElement positional = sourceElements.get(t);
                    if (positional.getUsage() != VertexFormatElement.Usage.PADDING && positional.getType() == element.getType()
                            && positional.getCount() == element.getCount() && !targetNames.contains(sourceNames.get(t))) {
                        int positionalOffset = 0;
                        for (int s = 0; s < t; s++) positionalOffset += sourceElements.get(s).getByteSize();
                        sourceOffsets[t] = positionalOffset;
                    }
                }
                if (sourceOffsets[t] < 0) defaults[t] = genericDefault(element);
            }
            targetOffset += sizes[t];
        }
        return new Plan(key.source.getVertexSize(), key.target.getVertexSize(), sourceOffsets, targetOffsets, sizes, defaults);
    }

    /** The GL generic attribute default (0,0,0,1); zero-filled memory already supplies the zeros. */
    private static byte[] genericDefault(VertexFormatElement element) {
        if (element.getCount() != 4) return null;
        VertexFormatElement.Type type = element.getType();
        int size = type.getSize();
        byte[] pattern = new byte[size * 4];
        int w = size * 3;
        switch (type) {
            case FLOAT -> {
                int bits = Float.floatToRawIntBits(1.0f);
                for (int i = 0; i < 4; i++) pattern[w + i] = (byte) (bits >>> (8 * i));
            }
            case UBYTE -> pattern[w] = (byte) 0xFF;
            case BYTE -> pattern[w] = 0x7F;
            case USHORT -> { pattern[w] = (byte) 0xFF; pattern[w + 1] = (byte) 0xFF; }
            case SHORT -> { pattern[w] = (byte) 0xFF; pattern[w + 1] = 0x7F; }
            default -> { return null; }
        }
        return pattern;
    }
}
