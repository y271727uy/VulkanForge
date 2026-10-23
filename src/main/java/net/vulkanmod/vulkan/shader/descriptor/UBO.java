package net.vulkanmod.vulkan.shader.descriptor;

import net.vulkanmod.vulkan.memory.buffer.BufferSlice;
import net.vulkanmod.vulkan.shader.layout.AlignedStruct;
import net.vulkanmod.vulkan.shader.layout.Uniform;

import java.util.List;

import static org.lwjgl.vulkan.VK10.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC;
import static org.lwjgl.vulkan.VK10.VK_SHADER_STAGE_COMPUTE_BIT;

public class UBO extends AlignedStruct implements Descriptor {
    public final String name;
    public final int binding;
    public final int stages;
    public final BufferSlice bufferSlice;
    private boolean useGlobalBuffer;
    private boolean update;
    private long uploadedEpoch, uploadedBufferId, uploadedReset, uploadedSuppliers;
    private int uploadedOffset;
    private net.vulkanmod.vulkan.shader.layout.Uniform[] uploadedFields;

    public boolean reuseTerrainUpload(net.vulkanmod.vulkan.memory.buffer.UniformBuffer buffer) {
        long epoch = net.vulkanmod.vulkan.shader.uniform.TerrainUniformScope.uploadEpoch();
        if (epoch == 0 || epoch != uploadedEpoch || uploadedBufferId != buffer.getId()
                || uploadedReset != buffer.resetGeneration() || uploadedSuppliers != net.vulkanmod.vulkan.shader.layout.Uniform.supplierGeneration()
                || uploadedFields == null || uploadedFields.length != uniforms.size()) return false;
        for (int i = 0; i < uploadedFields.length; i++)
            if (uploadedFields[i] != uniforms.get(i) || !uploadedFields[i].terrainStable()) return false;
        return true;
    }
    public int uploadedOffset() { return uploadedOffset; }
    public void recordTerrainUpload(net.vulkanmod.vulkan.memory.buffer.UniformBuffer buffer, int offset) {
        uploadedEpoch = 0;
        long epoch = net.vulkanmod.vulkan.shader.uniform.TerrainUniformScope.uploadEpoch();
        if (epoch == 0 || getClass() != UBO.class || uniforms.isEmpty()) return;
        for (var field : uniforms) if (!field.terrainStable()) return;
        if (uploadedFields == null || uploadedFields.length != uniforms.size())
            uploadedFields = uniforms.toArray(net.vulkanmod.vulkan.shader.layout.Uniform[]::new);
        else for (int i = 0; i < uploadedFields.length; i++) uploadedFields[i] = uniforms.get(i);
        uploadedBufferId = buffer.getId(); uploadedReset = buffer.resetGeneration();
        uploadedSuppliers = net.vulkanmod.vulkan.shader.layout.Uniform.supplierGeneration();
        uploadedOffset = offset; uploadedEpoch = epoch;
    }

    public UBO(String name, int binding, int stages, int size, List<Uniform.Info> infoList) {
        super(infoList, size);
        this.name = name;
        this.binding = binding;
        this.stages = stages;
        this.update = true;

        this.bufferSlice = new BufferSlice();
    }

    @Override
    public String toString() {
        return "UBO{" +
               "name='" + name + '\'' +
               ", binding=" + binding +
               ", useGlobalBuffer=" + useGlobalBuffer +
               '}';
    }

    public int getBinding() {
        return binding;
    }

    @Override
    public int getType() {
        return VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC;
    }

    public int getStages() {
        return stages;
    }

    /** Resolves layout visibility without mutating a UBO shared with graphics pipelines. */
    public int getStages(boolean computePipeline) {
        return getStages() | (computePipeline ? VK_SHADER_STAGE_COMPUTE_BIT : 0);
    }

    public BufferSlice getBufferSlice() {
        return bufferSlice;
    }

    public boolean useGlobalBuffer() {
        return useGlobalBuffer;
    }

    public void setUseGlobalBuffer(boolean useGlobalBuffer) {
        this.useGlobalBuffer = useGlobalBuffer;
    }

    public boolean shouldUpdate() {
        return update;
    }

    public void setUpdate(boolean update) {
        this.update = update;
    }
}
