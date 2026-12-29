package net.vulkanmod.render.chunk.build.task;

/** Only exercise ownership handoff. No GPU is present in this test. */
final class CompileResult {
    final net.vulkanmod.render.chunk.RenderSection renderSection = null;
    boolean released;

    boolean isSectionStateValid() {
        throw new IllegalStateException("simulated upload failure");
    }

    void release() {
        if (released) throw new AssertionError("double release");
        released = true;
    }
}
