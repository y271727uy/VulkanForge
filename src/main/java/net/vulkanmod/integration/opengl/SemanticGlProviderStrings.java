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
        for (int name : new int[]{GL11.GL_VENDOR, GL11.GL_RENDERER, GL11.GL_VERSION, GL20.GL_SHADING_LANGUAGE_VERSION, GL11.GL_EXTENSIONS}) {
            pin(name, GlCompatStrings.get(name));
        }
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
        long address = GlCompatStrings.extensionAddress(index);
        if (address == 0L) context.error(GlCompatErrors.GL_INVALID_VALUE);
        return address;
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
