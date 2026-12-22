package net.vulkanmod.integration.opengl;

import java.nio.ByteBuffer;

import static org.lwjgl.vulkan.VK10.*;

/** GL 3.3 pixel packing (4.3.1) and unpacking: texels of a Vulkan format to and from any client format and type. Buffers are in native order. */
public final class GlPixelTransfer {
    public static final int STENCIL_INDEX = 0x1901, DEPTH_COMPONENT = 0x1902, DEPTH_STENCIL = 0x84F9;
    private static final int INVALID_ENUM = 0x500, INVALID_OPERATION = 0x502;
    private static final int UNORM = 0, SNORM = 1, UINT = 4, SINT = 5, FLOAT = 6;

    private GlPixelTransfer() {}

    // --- client side --------------------------------------------------------------------------------------------------

    /** Which of R, G, B, A a colour format takes, in order; null if it is not one. */
    private static int[] components(int format) {
        return switch (format) {
            case 0x1903, 0x8D94 -> new int[]{0};
            case 0x1904, 0x8D95 -> new int[]{1};
            case 0x1905, 0x8D96 -> new int[]{2};
            case 0x1906 -> new int[]{3};
            case 0x8227, 0x8228 -> new int[]{0, 1};
            case 0x1907, 0x8D98 -> new int[]{0, 1, 2};
            case 0x80E0, 0x8D9A -> new int[]{2, 1, 0};
            case 0x1908, 0x8D99 -> new int[]{0, 1, 2, 3};
            case 0x80E1, 0x8D9B -> new int[]{2, 1, 0, 3};
            default -> null;
        };
    }

    private static boolean integer(int format) { return format >= 0x8D94 && format <= 0x8D9B || format == 0x8228; }

    /** Bits of each component of a packed type, first component first; null for plain types. */
    private static int[] packedBits(int type) {
        return switch (type) {
            case 0x8032, 0x8362 -> new int[]{3, 3, 2};
            case 0x8363, 0x8364 -> new int[]{5, 6, 5};
            case 0x8033, 0x8365 -> new int[]{4, 4, 4, 4};
            case 0x8034, 0x8366 -> new int[]{5, 5, 5, 1};
            case 0x8035, 0x8367 -> new int[]{8, 8, 8, 8};
            case 0x8036, 0x8368 -> new int[]{10, 10, 10, 2};
            default -> null;
        };
    }
    /** The _REV types put the first component into the least significant bits. */
    private static boolean reversed(int type) { return type == 0x8362 || type >= 0x8364 && type <= 0x8368; }

    /** Bytes of one element of a plain type, or 0. */
    private static int elementBytes(int type) {
        return switch (type) { case 0x1400, 0x1401 -> 1; case 0x1402, 0x1403, 0x140B -> 2; case 0x1404, 0x1405, 0x1406 -> 4; default -> 0; };
    }
    private static int packedBytes(int type) {
        return switch (type) {
            case 0x8032, 0x8362 -> 1;
            case 0x8363, 0x8364, 0x8033, 0x8365, 0x8034, 0x8366 -> 2;
            case 0x8035, 0x8367, 0x8036, 0x8368, 0x8C3B, 0x8C3E, 0x84FA -> 4;
            case 0x8DAD -> 8;
            default -> 0;
        };
    }

    /** Unit an offset into a pixel buffer must be a multiple of. */
    static int alignment(int type) { return elementBytes(type) != 0 ? elementBytes(type) : Math.min(4, packedBytes(type)); }

    /** The GL error for a format and type that do not go together, or 0. */
    static int error(int format, int type) {
        int[] components = components(format);
        if (components == null && format != DEPTH_COMPONENT && format != STENCIL_INDEX && format != DEPTH_STENCIL) return INVALID_ENUM;
        if (elementBytes(type) == 0 && packedBytes(type) == 0) return INVALID_ENUM;
        boolean depthStencilType = type == 0x84FA || type == 0x8DAD;
        if (format == DEPTH_STENCIL) return depthStencilType ? 0 : INVALID_ENUM;
        if (depthStencilType) return INVALID_OPERATION;
        if (elementBytes(type) != 0) return components != null && integer(format) && (type == 0x1406 || type == 0x140B) ? INVALID_OPERATION : 0;
        if (components == null) return INVALID_OPERATION;
        int[] bits = packedBits(type);
        if (bits == null) return format == 0x1907 ? 0 : INVALID_OPERATION; // the two shared/small float types are RGB only
        if (bits.length == 3) return format == 0x1907 || format == 0x8D98 ? 0 : INVALID_OPERATION;
        return components.length == 4 ? 0 : INVALID_OPERATION;
    }

    /** As {@link #error} for reading texels of a colour format. */
    public static int colorError(int texelFormat, int format, int type) {
        int error = error(format, type);
        return error != 0 ? error : components(format) == null || texelBytes(texelFormat) == 0 || integerTexels(texelFormat) != integer(format) ? INVALID_OPERATION : 0;
    }

    /** Bytes of one pixel, or 0 for a format and type that do not go together. */
    public static int clientBytes(int format, int type) { return error(format, type) == 0 ? pixelBytes(format, type) : 0; }

    /** Bytes of one pixel; call only when {@link #error} is 0. */
    static int pixelBytes(int format, int type) {
        if (packedBytes(type) != 0) return packedBytes(type);
        int[] components = components(format);
        return (components == null ? 1 : components.length) * elementBytes(type);
    }

    // --- image side ---------------------------------------------------------------------------------------------------

    /** {kind, channels, bits, 1 if BGR order} of a format with byte-aligned channels; null for any other. */
    private static int[] plain(int format) {
        if (format >= VK_FORMAT_R8_UNORM && format <= VK_FORMAT_B8G8R8A8_SRGB) {
            int family = (format - VK_FORMAT_R8_UNORM) / 7, kind = (format - VK_FORMAT_R8_UNORM) % 7;
            if (kind == 2 || kind == 3) return null; // scaled formats are for vertices
            // Reading an sRGB buffer returns the stored values.
            return new int[]{kind == 6 ? UNORM : kind, new int[]{1, 2, 3, 3, 4, 4}[family], 8, family == 3 || family == 5 ? 1 : 0};
        }
        if (format >= VK_FORMAT_R16_UNORM && format <= VK_FORMAT_R16G16B16A16_SFLOAT) {
            int kind = (format - VK_FORMAT_R16_UNORM) % 7;
            return kind == 2 || kind == 3 ? null : new int[]{kind, (format - VK_FORMAT_R16_UNORM) / 7 + 1, 16, 0};
        }
        if (format >= VK_FORMAT_R32_UINT && format <= VK_FORMAT_R32G32B32A32_SFLOAT)
            return new int[]{UINT + (format - VK_FORMAT_R32_UINT) % 3, (format - VK_FORMAT_R32_UINT) / 3 + 1, 32, 0};
        return null;
    }
    /** {component, bits} pairs from the most significant bit down; null for any other format. */
    private static int[] packed(int format) {
        return switch (format) {
            case VK_FORMAT_R5G6B5_UNORM_PACK16 -> new int[]{0, 5, 1, 6, 2, 5};
            case VK_FORMAT_B5G6R5_UNORM_PACK16 -> new int[]{2, 5, 1, 6, 0, 5};
            case VK_FORMAT_R4G4B4A4_UNORM_PACK16 -> new int[]{0, 4, 1, 4, 2, 4, 3, 4};
            case VK_FORMAT_B4G4R4A4_UNORM_PACK16 -> new int[]{2, 4, 1, 4, 0, 4, 3, 4};
            case VK_FORMAT_R5G5B5A1_UNORM_PACK16 -> new int[]{0, 5, 1, 5, 2, 5, 3, 1};
            case VK_FORMAT_B5G5R5A1_UNORM_PACK16 -> new int[]{2, 5, 1, 5, 0, 5, 3, 1};
            case VK_FORMAT_A1R5G5B5_UNORM_PACK16 -> new int[]{3, 1, 0, 5, 1, 5, 2, 5};
            case VK_FORMAT_A2R10G10B10_UNORM_PACK32, VK_FORMAT_A2R10G10B10_UINT_PACK32 -> new int[]{3, 2, 0, 10, 1, 10, 2, 10};
            case VK_FORMAT_A2B10G10R10_UNORM_PACK32, VK_FORMAT_A2B10G10R10_UINT_PACK32 -> new int[]{3, 2, 2, 10, 1, 10, 0, 10};
            default -> null;
        };
    }
    private static boolean packedInteger(int format) { return format == VK_FORMAT_A2R10G10B10_UINT_PACK32 || format == VK_FORMAT_A2B10G10R10_UINT_PACK32; }

    /** Bytes of one colour texel, or 0 when the format cannot be converted. */
    public static int texelBytes(int format) {
        int[] plain = plain(format);
        if (plain != null) return plain[1] * plain[2] / 8;
        if (format == VK_FORMAT_B10G11R11_UFLOAT_PACK32) return 4;
        int[] packed = packed(format);
        if (packed == null) return 0;
        int bits = 0;
        for (int i = 1; i < packed.length; i += 2) bits += packed[i];
        return bits / 8;
    }
    /** Whether colour texels hold integers, which only the _INTEGER client formats may read. */
    public static boolean integerTexels(int format) {
        int[] plain = plain(format);
        return plain != null ? plain[0] == UINT || plain[0] == SINT : packedInteger(format);
    }

    private static void texel(ByteBuffer source, int at, int format, double[] out) {
        out[0] = out[1] = out[2] = 0;
        out[3] = 1;
        int[] plain = plain(format);
        if (plain != null) {
            for (int i = 0; i < plain[1]; i++) {
                int bits = plain[2], raw = bits == 8 ? source.get(at + i) : bits == 16 ? source.getShort(at + 2 * i) : source.getInt(at + 4 * i);
                long unsigned = bits == 32 ? raw & 0xFFFFFFFFL : raw & (1 << bits) - 1;
                out[plain[3] != 0 && i < 3 ? 2 - i : i] = switch (plain[0]) {
                    case UNORM -> unsigned / (double) ((1 << bits) - 1);
                    case SNORM -> Math.max(-1, raw / (double) ((1 << bits - 1) - 1));
                    case UINT -> unsigned;
                    case SINT -> raw;
                    default -> bits == 16 ? halfToFloat(raw) : Float.intBitsToFloat(raw);
                };
            }
            return;
        }
        if (format == VK_FORMAT_B10G11R11_UFLOAT_PACK32) {
            int raw = source.getInt(at);
            out[0] = halfToFloat((raw & 0x7FF) << 4);
            out[1] = halfToFloat((raw >>> 11 & 0x7FF) << 4);
            out[2] = halfToFloat((raw >>> 22) << 5);
            return;
        }
        int[] packed = packed(format);
        int shift = texelBytes(format) * 8, raw = shift == 16 ? source.getShort(at) & 0xFFFF : source.getInt(at);
        for (int i = 0; i < packed.length; i += 2) {
            shift -= packed[i + 1];
            int most = (1 << packed[i + 1]) - 1, value = raw >>> shift & most;
            out[packed[i]] = packedInteger(format) ? value : value / (double) most;
        }
    }

    // --- conversion ---------------------------------------------------------------------------------------------------

    /** Converts {@code count} colour texels; the format, type and integer-ness have been checked. */
    public static void color(ByteBuffer source, int sourceAt, int texelFormat, ByteBuffer out, int outAt, int count, int format, int type, boolean clamp) {
        color(source, sourceAt, texelFormat, null, out, outAt, count, format, type, clamp);
    }
    /** {@code channels}: which of R, G, B, A each stored channel holds, or null for the first ones in order. */
    public static void color(ByteBuffer source, int sourceAt, int texelFormat, int[] channels, ByteBuffer out, int outAt, int count, int format, int type, boolean clamp) {
        int[] components = components(format), bits = packedBits(type);
        int step = texelBytes(texelFormat), pixel = pixelBytes(format, type), element = elementBytes(type);
        boolean integer = integerTexels(texelFormat);
        double[] rgba = new double[4], raw = new double[4];
        for (int n = 0; n < count; n++, sourceAt += step, outAt += pixel) {
            texel(source, sourceAt, texelFormat, channels == null ? rgba : raw);
            if (channels != null) {
                rgba[0] = rgba[1] = rgba[2] = 0;
                rgba[3] = 1;
                for (int i = 0; i < channels.length; i++) if (channels[i] >= 0) rgba[channels[i]] = raw[i];
            }
            if (clamp && !integer) for (int i = 0; i < 4; i++) rgba[i] = Math.min(1, Math.max(0, rgba[i]));
            if (element != 0) {
                for (int i = 0; i < components.length; i++) element(out, outAt + i * element, type, rgba[components[i]], integer);
            } else if (bits != null) {
                int value = 0, shift = reversed(type) ? 0 : pixel * 8;
                for (int i = 0; i < components.length; i++) {
                    int most = (1 << bits[i]) - 1;
                    double v = rgba[components[i]];
                    int stored = (int) (integer ? Math.min(most, Math.max(0, v)) : Math.rint(Math.min(1, Math.max(0, v)) * most));
                    if (reversed(type)) { value |= stored << shift; shift += bits[i]; } else { shift -= bits[i]; value |= stored << shift; }
                }
                if (pixel == 1) out.put(outAt, (byte) value); else if (pixel == 2) out.putShort(outAt, (short) value); else out.putInt(outAt, value);
            } else {
                out.putInt(outAt, type == 0x8C3B ? smallFloat(rgba[0], 6) | smallFloat(rgba[1], 6) << 11 | smallFloat(rgba[2], 5) << 22
                        : sharedExponent(rgba[0], rgba[1], rgba[2]));
            }
        }
    }

    // --- uploads (GL 3.3 3.8.1) ---------------------------------------------------------------------------------------

    /** As {@link #components}, with the legacy luminance formats, which are not read back. */
    private static int[] uploadComponents(int format) {
        return format == 0x1909 ? new int[]{0} : format == 0x190A ? new int[]{0, 3} : components(format);
    }
    private static boolean luminance(int format) { return format == 0x1909 || format == 0x190A; }

    /** The GL error for client pixels that a texture of this kind cannot take, or 0. */
    public static int uploadError(int format, int type, boolean depth, boolean integers) {
        int error = luminance(format) ? elementBytes(type) == 0 ? packedBytes(type) == 0 ? INVALID_ENUM : INVALID_OPERATION : 0 : error(format, type);
        if (error != 0) return error;
        if (depth) return format == DEPTH_COMPONENT || format == DEPTH_STENCIL ? 0 : INVALID_OPERATION;
        return uploadComponents(format) == null || integer(format) != integers ? INVALID_OPERATION : 0;
    }
    /** Bytes of one client pixel, or 0 for a format and type that do not go together. */
    public static int uploadBytes(int format, int type) {
        return luminance(format) ? elementBytes(type) * uploadComponents(format).length : clientBytes(format, type);
    }

    /** Whether client pixels already are the texels of {@code texelFormat}, whose channels hold {@code channels}. */
    static boolean sameLayout(int format, int type, int texelFormat, int[] channels) {
        int[] components = uploadComponents(format), plain = plain(texelFormat);
        if (components == null || components.length > channels.length) return false;
        for (int i = 0; i < components.length; i++) if (components[i] != channels[i]) return false;
        if (type == 0x8C3B) return texelFormat == VK_FORMAT_B10G11R11_UFLOAT_PACK32;
        if (components.length != channels.length) return false;
        if (type == 0x8368) return texelFormat == VK_FORMAT_A2B10G10R10_UNORM_PACK32 || texelFormat == VK_FORMAT_A2B10G10R10_UINT_PACK32;
        if (plain == null || plain[1] != components.length || plain[3] != 0 || elementBytes(type) * 8 != plain[2]) return false;
        return switch (plain[0]) {
            case UNORM, UINT -> type == 0x1401 || type == 0x1403 || type == 0x1405;
            case SNORM, SINT -> type == 0x1400 || type == 0x1402 || type == 0x1404;
            default -> type == 0x140B || type == 0x1406;
        };
    }

    /** Tightly packed client pixels to texels whose channels hold R, G, B, A as {@code channels} says (-1: one). */
    public static void upload(ByteBuffer source, int count, int format, int type, ByteBuffer out, int texelFormat, int[] channels) {
        int step = uploadBytes(format, type), texel = texelBytes(texelFormat);
        if (sameLayout(format, type, texelFormat, channels)) {
            org.lwjgl.system.MemoryUtil.memCopy(source.duplicate().limit(source.position() + count * step), out.duplicate());
            return;
        }
        int[] components = uploadComponents(format), plain = plain(texelFormat);
        boolean bytes = type == 0x1401 || components.length == 4 && (type == 0x8035 || type == 0x8367);
        if (bytes && plain != null && plain[2] == 8 && (plain[0] == UNORM || plain[0] == UINT)) {
            // Where each stored byte comes from: a client byte, or a constant when negative.
            int[] from = new int[plain[1]];
            for (int i = 0; i < from.length; i++) {
                int channel = plain[3] != 0 && i < 3 ? 2 - i : i, wanted = channel < channels.length ? channels[channel] : -1;
                if (luminance(format) && (wanted == 1 || wanted == 2)) wanted = 0;
                int found = wanted == -1 || wanted == 3 ? -1 : -2;
                for (int c = 0; c < components.length; c++) if (components[c] == wanted) found = type == 0x8035 ? 3 - c : c;
                from[i] = found;
            }
            byte one = (byte) (plain[0] == UNORM ? 0xFF : 1);
            for (int n = 0, in = 0, to = 0; n < count; n++, in += step, to += texel)
                for (int i = 0; i < from.length; i++) out.put(to + i, from[i] >= 0 ? source.get(in + from[i]) : from[i] == -1 ? one : 0);
            return;
        }
        boolean integer = integerTexels(texelFormat);
        double[] rgba = new double[4], stored = new double[4];
        for (int n = 0; n < count; n++) {
            client(source, n * step, format, type, components, integer, rgba);
            for (int i = 0; i < 4; i++) stored[i] = i >= channels.length || channels[i] < 0 ? 1 : rgba[channels[i]];
            store(out, n * texel, texelFormat, stored);
        }
    }

    /** One texel of a colour image to one of another format, for copies Vulkan has no command for. */
    public static void convert(ByteBuffer source, int sourceAt, int sourceFormat, ByteBuffer out, int outAt, int texelFormat, int[] channels, int count) {
        int from = texelBytes(sourceFormat), to = texelBytes(texelFormat);
        double[] rgba = new double[4], stored = new double[4];
        for (int n = 0; n < count; n++) {
            texel(source, sourceAt + n * from, sourceFormat, rgba);
            for (int i = 0; i < 4; i++) stored[i] = i >= channels.length || channels[i] < 0 ? 1 : rgba[channels[i]];
            store(out, outAt + n * to, texelFormat, stored);
        }
    }

    private static double element(ByteBuffer source, int at, int type, boolean integer) {
        return switch (type) {
            case 0x1406 -> source.getFloat(at);
            case 0x140B -> halfToFloat(source.getShort(at) & 0xFFFF);
            case 0x1400 -> integer ? source.get(at) : Math.max(-1, source.get(at) / 127.0);
            case 0x1401 -> integer ? source.get(at) & 0xFF : (source.get(at) & 0xFF) / 255.0;
            case 0x1402 -> integer ? source.getShort(at) : Math.max(-1, source.getShort(at) / 32767.0);
            case 0x1403 -> integer ? source.getShort(at) & 0xFFFF : (source.getShort(at) & 0xFFFF) / 65535.0;
            case 0x1404 -> integer ? source.getInt(at) : Math.max(-1, source.getInt(at) / 2147483647.0);
            default -> integer ? source.getInt(at) & 0xFFFFFFFFL : (source.getInt(at) & 0xFFFFFFFFL) / 4294967295.0;
        };
    }

    private static void client(ByteBuffer source, int at, int format, int type, int[] components, boolean integer, double[] rgba) {
        rgba[0] = rgba[1] = rgba[2] = 0;
        rgba[3] = 1;
        int element = elementBytes(type);
        int[] bits = packedBits(type);
        if (element != 0) {
            for (int i = 0; i < components.length; i++) rgba[components[i]] = element(source, at + i * element, type, integer);
            if (luminance(format)) rgba[1] = rgba[2] = rgba[0];
        } else if (bits != null) {
            int size = packedBytes(type), raw = size == 1 ? source.get(at) & 0xFF : size == 2 ? source.getShort(at) & 0xFFFF : source.getInt(at);
            int shift = reversed(type) ? 0 : size * 8;
            for (int i = 0; i < components.length; i++) {
                int most = (1 << bits[i]) - 1;
                if (!reversed(type)) shift -= bits[i];
                int value = raw >>> shift & most;
                if (reversed(type)) shift += bits[i];
                rgba[components[i]] = integer ? value : value / (double) most;
            }
        } else {
            int raw = source.getInt(at);
            if (type == 0x8C3B) {
                rgba[0] = halfToFloat((raw & 0x7FF) << 4);
                rgba[1] = halfToFloat((raw >>> 11 & 0x7FF) << 4);
                rgba[2] = halfToFloat((raw >>> 22) << 5);
            } else for (int i = 0; i < 3; i++) rgba[i] = Math.scalb((double) (raw >>> 9 * i & 511), (raw >>> 27) - 24);
        }
    }

    /** Inverse of {@link #texel}; {@code values} are in channel order and get clamped to what the format holds. */
    private static void store(ByteBuffer out, int at, int format, double[] values) {
        int[] plain = plain(format);
        if (plain != null) {
            int size = plain[2] / 8;
            int type = switch (plain[0]) {
                case UNORM, UINT -> size == 1 ? 0x1401 : size == 2 ? 0x1403 : 0x1405;
                case SNORM, SINT -> size == 1 ? 0x1400 : size == 2 ? 0x1402 : 0x1404;
                default -> size == 2 ? 0x140B : 0x1406;
            };
            boolean integer = plain[0] == UINT || plain[0] == SINT;
            for (int i = 0; i < plain[1]; i++) element(out, at + i * size, type, values[plain[3] != 0 && i < 3 ? 2 - i : i], integer);
            return;
        }
        if (format == VK_FORMAT_B10G11R11_UFLOAT_PACK32) {
            out.putInt(at, smallFloat(values[0], 6) | smallFloat(values[1], 6) << 11 | smallFloat(values[2], 5) << 22);
            return;
        }
        int[] packed = packed(format);
        int shift = texelBytes(format) * 8, value = 0;
        for (int i = 0; i < packed.length; i += 2) {
            shift -= packed[i + 1];
            int most = (1 << packed[i + 1]) - 1;
            double v = values[packed[i]];
            value |= (int) (packedInteger(format) ? Math.min(most, Math.max(0, v)) : Math.rint(Math.min(1, Math.max(0, v)) * most)) << shift;
        }
        if (texelBytes(format) == 2) out.putShort(at, (short) value); else out.putInt(at, value);
    }

    /** Client depth (or depth/stencil) pixels to one aspect of a depth image, laid out as in a buffer copy. */
    public static void uploadDepth(ByteBuffer source, int count, int format, int type, ByteBuffer out, int texelFormat, boolean stencil) {
        int step = uploadBytes(format, type);
        for (int n = 0; n < count; n++) {
            int at = n * step;
            if (stencil) out.put(n, (byte) source.getInt(type == 0x8DAD ? at + 4 : at));
            else storeDepth(out, n, texelFormat, type == 0x84FA ? (source.getInt(at) >>> 8) / 16777215.0 : type == 0x8DAD ? source.getFloat(at) : element(source, at, type, false));
        }
    }
    /** Depth texel {@code index} of a depth-aspect copy; inverse of {@link GlDepthReadback#depth}. */
    public static void storeDepth(ByteBuffer out, int index, int texelFormat, double depth) {
        double clamped = Math.min(1, Math.max(0, depth));
        switch (texelFormat) {
            case VK_FORMAT_D16_UNORM -> out.putShort(index * 2, (short) Math.rint(clamped * 65535));
            case VK_FORMAT_D24_UNORM_S8_UINT, VK_FORMAT_X8_D24_UNORM_PACK32 -> out.putInt(index * 4, (int) Math.rint(clamped * 16777215));
            default -> out.putFloat(index * 4, (float) clamped);
        }
    }

    /** Bits of channel {@code index} of a colour format; 0 when it has none. */
    public static int channelBits(int format, int index) {
        int[] plain = plain(format), packed = packed(format);
        if (plain != null) return index < plain[1] ? plain[2] : 0;
        if (format == VK_FORMAT_B10G11R11_UFLOAT_PACK32) return index < 2 ? 11 : index == 2 ? 10 : 0;
        if (packed != null) for (int i = 0; i < packed.length; i += 2) if (packed[i] == index) return packed[i + 1];
        return 0;
    }
    /** GL_TEXTURE_RED_TYPE and friends for a colour format. */
    public static int channelType(int format) {
        int[] plain = plain(format);
        if (plain == null) return format == VK_FORMAT_B10G11R11_UFLOAT_PACK32 ? 0x1406 : packedInteger(format) ? 0x1405 : 0x8C17;
        return switch (plain[0]) { case UNORM -> 0x8C17; case SNORM -> 0x8F9C; case UINT -> 0x1405; case SINT -> 0x1404; default -> 0x1406; };
    }

    public static void depth(ByteBuffer out, int at, int type, double depth, int stencil) {
        if (type == 0x84FA) out.putInt(at, (int) Math.rint(Math.min(1, Math.max(0, depth)) * 0xFFFFFF) << 8 | stencil);
        else if (type == 0x8DAD) out.putFloat(at, (float) depth).putInt(at + 4, stencil);
        else element(out, at, type, depth, false);
    }

    static void element(ByteBuffer out, int at, int type, double value, boolean integer) {
        switch (type) {
            case 0x1406 -> out.putFloat(at, (float) value);
            case 0x140B -> out.putShort(at, (short) floatToHalf((float) value));
            default -> {
                boolean signed = type == 0x1400 || type == 0x1402 || type == 0x1404;
                int bytes = elementBytes(type), bits = bytes * 8 - (signed ? 1 : 0);
                double most = Math.pow(2, bits) - 1, least = signed ? -most - 1 : 0;
                double scaled = integer ? value : Math.rint(Math.min(1, Math.max(signed ? -1 : 0, value)) * most);
                long stored = (long) Math.min(most, Math.max(least, scaled));
                if (bytes == 1) out.put(at, (byte) stored); else if (bytes == 2) out.putShort(at, (short) stored); else out.putInt(at, (int) stored);
            }
        }
    }

    static float halfToFloat(int half) {
        int exponent = half >>> 10 & 31, mantissa = half & 1023;
        float value = exponent == 0 ? mantissa * 0x1p-24f : exponent == 31 ? mantissa == 0 ? Float.POSITIVE_INFINITY : Float.NaN
                : Math.scalb(1 + mantissa / 1024f, exponent - 15);
        return (half & 0x8000) != 0 ? -value : value;
    }

    static int floatToHalf(float value) {
        int bits = Float.floatToRawIntBits(value), sign = bits >>> 16 & 0x8000;
        if (Float.isNaN(value)) return sign | 0x7E00;
        float magnitude = Math.abs(value);
        if (magnitude >= 65520f) return sign | 0x7C00;
        if (magnitude < 0x1p-14f) return sign | (int) Math.rint(magnitude * 0x1p24); // may round up into the first normal
        int exponent = Math.getExponent(magnitude), mantissa = (int) Math.rint((Math.scalb((double) magnitude, -exponent) - 1) * 1024);
        return sign | (exponent + 15 << 10) + mantissa; // a mantissa of 1024 carries into the exponent
    }

    /** Unsigned float with 5 exponent bits and {@code mantissaBits}. */
    private static int smallFloat(double value, int mantissaBits) {
        if (Double.isNaN(value)) return 31 << mantissaBits | 1;
        if (value <= 0) return 0;
        int half = floatToHalf((float) value);
        return half == 0x7C00 ? value == Double.POSITIVE_INFINITY ? 31 << mantissaBits : (31 << mantissaBits) - 1 : half >>> 10 - mantissaBits;
    }

    /** RGB9_E5, GL 3.3 p129. */
    private static int sharedExponent(double r, double g, double b) {
        double[] rgb = {r, g, b};
        double most = 0;
        for (int i = 0; i < 3; i++) {
            rgb[i] = rgb[i] > 0 ? Math.min(rgb[i], 65408.0) : 0; // NaN becomes 0
            most = Math.max(most, rgb[i]);
        }
        int exponent = Math.max(-16, most == 0 ? -16 : Math.getExponent(most)) + 16;
        if (Math.floor(most / Math.scalb(1.0, exponent - 24) + 0.5) == 512) exponent++;
        double scale = Math.scalb(1.0, exponent - 24);
        int result = exponent << 27;
        for (int i = 0; i < 3; i++) result |= (int) Math.floor(rgb[i] / scale + 0.5) << 9 * i;
        return result;
    }
}
