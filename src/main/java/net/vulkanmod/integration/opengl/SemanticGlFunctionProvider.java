package net.vulkanmod.integration.opengl;

import org.lwjgl.system.FunctionProvider;
import org.lwjgl.system.NativeResource;

import java.nio.ByteBuffer;

/** LWJGL provider exposing only the audited semantic Vulkan compatibility surface. */
public final class SemanticGlFunctionProvider implements FunctionProvider, NativeResource {
    private final GlProviderDiagnostics diagnostics;
    private final SemanticGlProviderStrings strings;
    private final GlFunctionRegistry registry;
    private boolean freed;

    public SemanticGlFunctionProvider() {
        diagnostics = new GlProviderDiagnostics();
        strings = new SemanticGlProviderStrings();
        registry = new GlFunctionRegistry(diagnostics, strings);
    }

    @Override
    public long getFunctionAddress(CharSequence functionName) {
        return registry.getFunctionAddress(functionName);
    }

    @Override
    public long getFunctionAddress(ByteBuffer functionName) {
        return registry.getFunctionAddress(functionName);
    }

    public GlProviderDiagnostics diagnostics() {
        return diagnostics;
    }

    public GlFunctionRegistry registry() {
        return registry;
    }

    public int pinnedStringCount() {
        return strings.count();
    }

    @Override
    public void free() {
        if (freed) return;
        freed = true;
        registry.shutdown();
        strings.free();
    }
}
