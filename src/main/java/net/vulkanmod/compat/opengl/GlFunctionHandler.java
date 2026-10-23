package net.vulkanmod.compat.opengl;

@FunctionalInterface
interface GlFunctionHandler {
    void invoke(GlProviderCallContext context, long args, long ret);
}
