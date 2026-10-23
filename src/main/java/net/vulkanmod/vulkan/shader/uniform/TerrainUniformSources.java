package net.vulkanmod.vulkan.shader.uniform;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Identifies renderer-owned stable uniform suppliers for the stock cache. */
public final class TerrainUniformSources {
    private static final Set<Object> STABLE = Collections.newSetFromMap(new IdentityHashMap<>());

    private TerrainUniformSources() {
    }

    public static void builtin(Object supplier) {
        if (supplier != null) {
            STABLE.add(supplier);
        }
    }

    public static boolean stable(Object supplier) {
        return supplier != null && STABLE.contains(supplier);
    }
}
