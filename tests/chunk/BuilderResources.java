package net.vulkanmod.render.chunk.build.thread;

import java.util.concurrent.atomic.AtomicInteger;

/** The real constructor requires a live Minecraft world and allocates native buffers. */
public final class BuilderResources {
    public static final AtomicInteger live = new AtomicInteger();
    public static int failAt = -1;
    public volatile boolean freed;

    public BuilderResources() {
        if (live.get() == failAt) throw new IllegalStateException("simulated allocation failure");
        live.incrementAndGet();
    }

    public void free() {
        if (freed) throw new AssertionError("double free of builder");
        freed = true;
        live.decrementAndGet();
    }
}
