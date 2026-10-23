package net.vulkanmod.internal.extension;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.api.resources.ResourceAccess;
import net.vulkanmod.api.resources.ResourceId;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

final class ResourceAccessImpl implements ResourceAccess {
    @Override
    public boolean exists(ResourceId resource) {
        return Minecraft.getInstance().getResourceManager()
                .getResource(toLocation(resource)).isPresent();
    }

    @Override
    public Optional<InputStream> open(ResourceId resource) throws IOException {
        Optional<net.minecraft.server.packs.resources.Resource> found = Minecraft.getInstance()
                .getResourceManager().getResource(toLocation(resource));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(found.get().open());
    }

    private static ResourceLocation toLocation(ResourceId resource) {
        return ResourceLocation.fromNamespaceAndPath(resource.namespace(), resource.path());
    }
}
