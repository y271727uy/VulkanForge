package net.vulkanmod.legacy.engine;

import com.mojang.logging.LogUtils;
import java.util.Set;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.vulkanmod.legacy.blaze3d.opengl.GlProgram;
import net.vulkanmod.legacy.blaze3d.opengl.GlShaderModule;
import net.vulkanmod.legacy.blaze3d.opengl.VertexArrayCache;
import org.slf4j.Logger;

@OnlyIn(Dist.CLIENT)
@SuppressWarnings("all")
public class VkDebugLabel {
    private static final Logger LOGGER = LogUtils.getLogger();

    public void applyLabel(VkGpuBuffer glBuffer) {
    }

    public void applyLabel(VkGpuTexture glTexture) {
    }

    public void applyLabel(GlShaderModule glShaderModule) {
    }

    public void applyLabel(GlProgram glProgram) {
    }

    public void applyLabel(VertexArrayCache.VertexArray vertexArray) {
    }

    public static VkDebugLabel create(boolean bl, Set<String> set) {
        return new VkDebugLabel();
    }

    public boolean exists() {
        return true;
    }


}
