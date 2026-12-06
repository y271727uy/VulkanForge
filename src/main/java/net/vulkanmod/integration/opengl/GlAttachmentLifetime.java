package net.vulkanmod.integration.opengl;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Identity-based lifetime tracker for GL names and framebuffer attachment
 * references. A retired name is released only after its last FBO reference
 * disappears.
 */
public final class GlAttachmentLifetime<T> {
    private final Consumer<T> releaser;
    private final Map<T, Integer> references = new IdentityHashMap<>();
    private final Set<T> pendingDeletion = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<T> released = Collections.newSetFromMap(new IdentityHashMap<>());

    public GlAttachmentLifetime(Consumer<T> releaser) {
        this.releaser = releaser;
    }

    public void attach(T resource) {
        if (resource == null) {
            return;
        }
        if (released.contains(resource)) {
            throw new IllegalStateException("Cannot attach an already released resource");
        }
        references.merge(resource, 1, Integer::sum);
    }

    public void detach(T resource) {
        if (resource == null) {
            return;
        }
        Integer count = references.get(resource);
        if (count == null) {
            throw new IllegalStateException("Detaching an untracked resource");
        }
        if (count == 1) {
            references.remove(resource);
            releaseIfRetired(resource);
        } else {
            references.put(resource, count - 1);
        }
    }

    /** Retires a GL name or replaced storage while preserving FBO references. */
    public void retire(T resource) {
        if (resource == null || released.contains(resource)) {
            return;
        }
        pendingDeletion.add(resource);
        releaseIfRetired(resource);
    }

    public int referenceCount(T resource) {
        return references.getOrDefault(resource, 0);
    }

    public boolean pending(T resource) {
        return pendingDeletion.contains(resource);
    }

    public boolean released(T resource) {
        return released.contains(resource);
    }

    private void releaseIfRetired(T resource) {
        if (pendingDeletion.contains(resource) && !references.containsKey(resource)
                && released.add(resource)) {
            pendingDeletion.remove(resource);
            releaser.accept(resource);
        }
    }
}
