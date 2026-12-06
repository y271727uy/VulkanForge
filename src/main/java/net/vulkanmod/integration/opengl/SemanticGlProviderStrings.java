package net.vulkanmod.integration.opengl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;

/** Stable native strings exposed by one semantic-provider lifetime. */
final class SemanticGlProviderStrings implements GlProviderStrings {
    private final Map<Integer, ByteBuffer> strings = new LinkedHashMap<>();
    private boolean freed;

    SemanticGlProviderStrings() {
        pin(GL11.GL_VENDOR, "VulkanMod");
        pin(GL11.GL_RENDERER, "VulkanMod Vulkan Compatibility Renderer");
        pin(GL11.GL_VERSION, "3.0 VulkanMod Compatibility");
        pin(GL20.GL_SHADING_LANGUAGE_VERSION, "1.50 VulkanMod Compatibility");
        pin(GL11.GL_EXTENSIONS, "");
    }

    private void pin(int name, String value) {
        strings.put(name, MemoryUtil.memUTF8(value));
    }

    @Override
    public long getString(int name, GlProviderCallContext context) {
        ByteBuffer value = strings.get(name);
        if (value == null) {
            context.error(GlCompatErrors.GL_INVALID_ENUM);
            return 0L;
        }
        return MemoryUtil.memAddress(value);
    }

    @Override
    public long getStringi(int name, int index, GlProviderCallContext context) {
        if (name != GL11.GL_EXTENSIONS) {
            context.error(GlCompatErrors.GL_INVALID_ENUM);
            return 0L;
        }
        if (index != 0) {
            context.error(GlCompatErrors.GL_INVALID_VALUE);
            return 0L;
        }
        // The extension count is deliberately zero; no extension string is valid.
        context.error(GlCompatErrors.GL_INVALID_VALUE);
        return 0L;
    }

    int count() {
        return strings.size();
    }

    void free() {
        if (freed) return;
        freed = true;
        for (ByteBuffer value : strings.values()) MemoryUtil.memFree(value);
        strings.clear();
    }
}
