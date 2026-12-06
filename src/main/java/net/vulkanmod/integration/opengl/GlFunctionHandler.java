package net.vulkanmod.integration.opengl;

@FunctionalInterface
interface GlFunctionHandler {
    void invoke(GlProviderCallContext context, long args, long ret);
}
