package net.vulkanmod.integration.opengl;

import net.vulkanmod.vulkan.VRenderSystem;

final class GlProviderCallContext {
    private final GlProviderDiagnostics diagnostics;
    private final boolean renderThread;

    GlProviderCallContext(GlProviderDiagnostics diagnostics, boolean renderThread) {
        this.diagnostics = diagnostics;
        this.renderThread = renderThread;
    }

    boolean renderThread() {
        return renderThread;
    }

    int getError() {
        return renderThread ? VRenderSystem.getCompatState().errors().getAndClear() : diagnostics.consumeThreadError();
    }

    void error(int error) {
        if (renderThread) VRenderSystem.getCompatState().errors().record(error);
        else diagnostics.recordThreadError(error);
    }
}
