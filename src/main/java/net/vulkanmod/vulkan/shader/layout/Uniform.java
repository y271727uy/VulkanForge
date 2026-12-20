package net.vulkanmod.vulkan.shader.layout;

import net.vulkanmod.vulkan.shader.Uniforms;
import net.vulkanmod.vulkan.util.MappedBuffer;
import org.lwjgl.system.MemoryUtil;

import java.util.function.Supplier;

public class Uniform {
    protected Supplier<MappedBuffer> values;

    Info info;
    protected long offset;
    protected int size;
    protected boolean terrainStable;
    private static long supplierGeneration;
    public static long supplierGeneration() { return supplierGeneration; }
    public boolean terrainStable() { return terrainStable; }
    protected void supplierChanged(Object supplier) {
        supplierGeneration++;
        terrainStable = net.vulkanmod.vulkan.shader.uniform.TerrainUniformSources.stable(supplier);
    }

    Uniform(Info info) {
        this.info = info;
        this.offset = info.offset * 4L;
        this.size = info.size * 4;

        this.setupSupplier();
    }

    protected void setupSupplier() {
        this.values = this.info.bufferSupplier;
        supplierChanged(this.values);
    }

    public void setSupplier(Supplier<MappedBuffer> supplier) {
        this.values = supplier;
        supplierChanged(supplier);
    }

    public String getName() {
        return this.info.name;
    }

    void update(long ptr) {
        if (this.values == null) {
            return;
        }

        MappedBuffer src = values.get();
        long copyStart = net.vulkanmod.dev.PerformanceProbe.start(net.vulkanmod.dev.PerformanceProbe.Cpu.UNIFORM_COPY);
        try {
        MemoryUtil.memCopy(src.ptr, ptr + this.offset, this.size);
        } finally { net.vulkanmod.dev.PerformanceProbe.stop(net.vulkanmod.dev.PerformanceProbe.Cpu.UNIFORM_COPY, copyStart); }
    }

    public static Uniform createField(Info info) {
        if (info.paddedColumns > 0) {
            return new PaddedColumns(info);
        }
        return switch (info.type) {
            case "mat4", "vec3", "vec4", "vec2", "ivec4", "ivec3", "ivec2" -> new Uniform(info);
            case "mat3" -> new Mat3(info);
            case "float" -> new Vec1f(info);
            case "int" -> new Vec1i(info);
            default -> throw new RuntimeException("not admitted type: " + info.type);
        };
    }

    public int getOffset() {
        return info.offset;
    }

    public int getSize() { return info.size; }

    public Info getInfo() {
        return info;
    }

    public String toString() {
        return String.format("%s: %s offset: %d", info.type, info.name, info.offset);
    }

    public static Info createUniformInfo(String type, String name, int count) {
        return switch (type) {
            case "matrix4x4" -> new Info("mat4", name, 4, 16);
            case "matrix3x3" -> new Info("mat3", name, 4, 12);
            case "float" -> switch (count) {
                case 4 -> new Info("vec4", name, 4, 4);
                case 3 -> new Info("vec3", name, 4, 3);
                case 2 -> new Info("vec2", name, 2, 2);
                case 1 -> new Info("float", name, 1, 1);

                default -> throw new IllegalStateException("Unexpected value: " + count);
            };
            case "int" -> switch (count) {
                case 4 -> new Info("ivec4", name, 4, 4);
                case 3 -> new Info("ivec3", name, 4, 3);
                case 2 -> new Info("ivec2", name, 2, 2);
                case 1 -> new Info("int", name, 1, 1);

                default -> throw new IllegalStateException("Unexpected value: " + count);
            };
            default -> throw new RuntimeException("not admitted type..");
        };
    }

    /**
     * GLSL booleans in a uniform block are 4-byte values in std140 (non-zero is true), the same storage as int.
     * The shader keeps its {@code bool} declaration; layout and value upload treat it as the matching int type,
     * which is also what GL accepts ({@code glUniform1i}) and how ShaderInstance JSON declares such uniforms.
     */
    static String storageType(String type) {
        return switch (type) {
            case "bool" -> "int";
            case "bvec2" -> "ivec2";
            case "bvec3" -> "ivec3";
            case "bvec4" -> "ivec4";
            default -> type;
        };
    }

    public static Info createUniformInfo(String type, String name) {
        type = storageType(type);
        return switch (type) {
            case "mat4" -> new Info(type, name, 4, 16);
            case "mat3" -> new Info(type, name, 4, 12);

            case "vec4", "ivec4" -> new Info(type, name, 4, 4);
            case "vec3", "ivec3" -> new Info(type, name, 4, 3);
            case "vec2", "ivec2" -> new Info(type, name, 2, 2);

            case "float", "int" -> new Info(type, name, 1, 1);

            // std140: each mat2 column is a vec2 padded to 16 bytes.
            case "mat2" -> paddedColumns(type, name, 0, 2, 2);

            default -> throw new RuntimeException("not admitted type: " + type);
        };
    }

    /**
     * std140 array of scalars, vectors or square matrices. Every array element (and every matrix column)
     * starts on a 16-byte boundary, while the MC {@code Uniform} source stays tightly packed, so the
     * field is copied column by column.
     */
    public static Info createArrayUniformInfo(String type, String name, int length) {
        if (length <= 0) {
            throw new IllegalArgumentException("Uniform array " + name + " must have a positive length, got " + length);
        }
        type = storageType(type);
        int[] shape = switch (type) {
            case "float", "int" -> new int[]{1, 1};
            case "vec2", "ivec2" -> new int[]{1, 2};
            case "vec3", "ivec3" -> new int[]{1, 3};
            case "vec4", "ivec4" -> new int[]{1, 4};
            case "mat2" -> new int[]{2, 2};
            case "mat3" -> new int[]{3, 3};
            case "mat4" -> new int[]{4, 4};
            default -> throw new RuntimeException("not admitted array type: " + type);
        };
        return paddedColumns(type, name, length, shape[0], shape[1]);
    }

    private static Info paddedColumns(String type, String name, int arrayLength, int columnsPerElement, int rows) {
        int columns = Math.max(arrayLength, 1) * columnsPerElement;
        Info info = new Info(type, name, 4, columns * 4);
        info.arrayLength = arrayLength;
        info.paddedColumns = columns;
        info.paddedRows = rows;
        return info;
    }

    public static class Info {
        public final String type;
        public final String name;
        public final int align;
        public final int size;
        int offset;
        /** 0 for a non-array field. */
        int arrayLength;
        /** Number of 16-byte std140 columns copied from a tightly packed source; 0 for plain fields. */
        int paddedColumns;
        /** 4-byte components per column in the tightly packed source. */
        int paddedRows;

        public int arrayLength() { return this.arrayLength; }

        Supplier<MappedBuffer> bufferSupplier;
        Supplier<Integer> intSupplier;
        Supplier<Float> floatSupplier;

        Info(String type, String name, int align, int size) {
            this.type = type;
            this.name = name;
            this.align = align;
            this.size = size;
        }

        int getSizeBytes() { return 4 * this.size; }

        int computeAlignmentOffset(int builderOffset) {
            return this.offset = builderOffset + ((align - (builderOffset % align)) % align);
        }

        public void setupSupplier() {
            switch (this.type) {
                case "float" -> this.floatSupplier = Uniforms.vec1f_uniformMap.get(this.name);
                case "int" -> this.intSupplier = Uniforms.vec1i_uniformMap.get(this.name);
                default -> this.bufferSupplier = Uniforms.getUniformSupplier(this.type, this.name);
            }
        }

        public boolean hasSupplier() {
            return switch (this.type) {
                case "float" -> this.floatSupplier != null || this.bufferSupplier != null;
                case "int" -> this.intSupplier != null || this.bufferSupplier != null;
                default -> this.bufferSupplier != null;
            };
        }

        public void setBufferSupplier(Supplier<MappedBuffer> supplier) {
            this.bufferSupplier = supplier;
        }

    }
}
