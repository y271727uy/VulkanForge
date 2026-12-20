package net.vulkanmod.integration.opengl;

import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.system.MemoryUtil;

import java.nio.IntBuffer;
import java.util.concurrent.CompletableFuture;

import static net.vulkanmod.integration.opengl.GlCallsiteDispatch.*;
import static org.lwjgl.opengl.GL32.*;

/** Fresh JVM, with a render thread but no window, GL context or Vulkan device. */
public final class EarlyQueryCheck {
    private static void expectRejection(Runnable query) {
        try {
            query.run();
        } catch (IllegalStateException e) {
            if (e.getMessage().contains("GL redirect rejected")) return;
            throw e;
        }
        throw new AssertionError("Unexpected dispatch before renderer initialization");
    }

    public static void main(String[] args) {
        RenderSystem.initRenderThread();
        for (int key : new int[]{GL_VENDOR, GL_RENDERER, GL_VERSION, GL_SHADING_LANGUAGE_VERSION, GL_EXTENSIONS}) {
            String expected = GlCompatStrings.get(key);
            if (!expected.equals(GlCallsiteDispatch.glGetString(key))
                    || !expected.equals(MemoryUtil.memUTF8(GlCallsiteDispatch.nglGetString(key)))) {
                throw new AssertionError("Inconsistent string query " + key);
            }
        }
        int[] count = {-1};
        GlCallsiteDispatch.glGetIntegerv(GL_NUM_EXTENSIONS, count);
        if (count[0] != GlCompatStrings.EXTENSION_NAMES.size()) throw new AssertionError("Extension count");
        for (int i = 0; i < count[0]; i++) {
            if (!GlCallsiteDispatch.glGetStringi(GL_EXTENSIONS, i).equals(
                    MemoryUtil.memUTF8(GlCallsiteDispatch.nglGetStringi(GL_EXTENSIONS, i)))) {
                throw new AssertionError("Extension " + i);
            }
        }
        IntBuffer major = IntBuffer.allocate(1);
        GlCallsiteDispatch.glGetIntegerv(GL_MAJOR_VERSION, major);
        if (major.get(0) != GlCompatQueries.COMPATIBILITY_MAJOR
                || GlCallsiteDispatch.glGetInteger(GL_MINOR_VERSION) != GlCompatQueries.COMPATIBILITY_MINOR
                || GlCallsiteDispatch.glGetInteger(GL_CONTEXT_PROFILE_MASK) != GL_CONTEXT_CORE_PROFILE_BIT
                || GlCallsiteDispatch.glGetInteger(GL_CONTEXT_FLAGS) != 0) throw new AssertionError("Context profile");
        expectRejection(() -> GlCallsiteDispatch.glGetInteger(GL_MAX_TEXTURE_SIZE));
        expectRejection(GlCallsiteDispatch::glCreateProgram);
        CompletableFuture.runAsync(() -> expectRejection(() -> GlCallsiteDispatch.glGetString(GL_VENDOR))).join();
        System.out.println("PASS early GL metadata, thread checks and renderer guards");
    }
}
