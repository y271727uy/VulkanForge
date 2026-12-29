package net.vulkanmod.render.chunk.build.thread;

/** Stand-in for the dispatcher's fixed native allocation. */
public final class ThreadBuilderPack {
    public boolean freed;

    public void freeAll() {
        if (freed) throw new AssertionError("double free of fixed buffers");
        freed = true;
    }
}
