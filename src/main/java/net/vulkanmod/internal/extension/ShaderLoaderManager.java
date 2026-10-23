package net.vulkanmod.internal.extension;

import net.vulkanmod.api.shader.ShaderLoaderAccess;
import net.vulkanmod.api.shader.ShaderLoaderCapability;
import net.vulkanmod.api.shader.ShaderLoaderRegistration;

import java.util.Set;
import java.util.Objects;

/** Core ownership gate; shader loading itself remains outside VulkanMod. */
public final class ShaderLoaderManager {
    private static Registration activeRegistration;
    private static long nextGeneration;

    private ShaderLoaderManager() {
    }

    public static synchronized ShaderLoaderAccess productionAccess(String owner) {
        String normalizedOwner = normalizeOwner(owner);
        return new Access(normalizedOwner);
    }

    public static synchronized void shutdownOwner(String owner) {
        if (activeRegistration != null && Objects.equals(activeRegistration.owner, owner)) {
            activeRegistration.invalidate();
            activeRegistration = null;
        }
    }

    private static String normalizeOwner(String owner) {
        Objects.requireNonNull(owner, "owner cannot be null");
        if (owner.isBlank()) {
            throw new IllegalArgumentException("owner cannot be blank");
        }
        return owner;
    }

    private record Access(String owner) implements ShaderLoaderAccess {
        @Override
        public boolean isAvailable() {
            synchronized (ShaderLoaderManager.class) {
                return activeRegistration == null;
            }
        }

        @Override
        public Set<ShaderLoaderCapability> capabilities() {
            return Set.of(
                    ShaderLoaderCapability.MANAGED_IMAGE_UPLOAD,
                    ShaderLoaderCapability.WORLD_IMAGE_COMPOSITION,
                    ShaderLoaderCapability.FINAL_COMPOSITE_OBSERVATION,
                    ShaderLoaderCapability.OWNER_SCOPED_RENDER_THREAD_LIFECYCLE);
        }

        @Override
        public ShaderLoaderRegistration claim() {
            synchronized (ShaderLoaderManager.class) {
                if (activeRegistration != null) {
                    throw new IllegalStateException("Shader-loader capability is already claimed by an extension");
                }
                Registration registration = new Registration(owner, ++nextGeneration);
                activeRegistration = registration;
                return registration;
            }
        }
    }

    private static final class Registration implements ShaderLoaderRegistration {
        private final String owner;
        private final long generation;
        private boolean active = true;

        private Registration(String owner, long generation) {
            this.owner = owner;
            this.generation = generation;
        }

        @Override
        public boolean isActive() {
            synchronized (ShaderLoaderManager.class) {
                return active && activeRegistration == this
                        && activeRegistration.generation == generation;
            }
        }

        @Override
        public void close() {
            synchronized (ShaderLoaderManager.class) {
                active = false;
                if (activeRegistration == this && activeRegistration.generation == generation) {
                    activeRegistration = null;
                }
            }
        }

        private void invalidate() {
            active = false;
        }
    }
}
