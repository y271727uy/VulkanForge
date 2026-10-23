package net.vulkanmod.vulkan.memory.mesh;

/** Explicit identity-equality key for resource-owned model objects. */
public final class IdentityKey<T> {
    private final T value;
    private final int hash;

    public IdentityKey(T value) {
        if (value == null) {
            throw new IllegalArgumentException("identity key value must not be null");
        }
        this.value = value;
        this.hash = System.identityHashCode(value);
    }

    public T value() {
        return value;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof IdentityKey<?> key && key.value == value;
    }

    @Override
    public int hashCode() {
        return hash;
    }
}
