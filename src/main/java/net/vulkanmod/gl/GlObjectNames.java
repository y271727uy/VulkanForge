package net.vulkanmod.gl;

import java.util.concurrent.atomic.AtomicInteger;

/** Process-wide shader/program names. Never recycled across legacy and generic registries. */
public final class GlObjectNames {
    private static final AtomicInteger NEXT = new AtomicInteger(1);
    private GlObjectNames() { }
    public static int allocate() {
        int name = NEXT.getAndIncrement();
        if (name <= 0) throw new IllegalStateException("Shader/program name space exhausted");
        return name;
    }
}
