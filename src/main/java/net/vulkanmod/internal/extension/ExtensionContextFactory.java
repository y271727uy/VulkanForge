package net.vulkanmod.internal.extension;

import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;

import java.nio.file.Path;

@FunctionalInterface
interface ExtensionContextFactory {
    ExtensionContext create(ExtensionMetadata metadata, VulkanModEventsImpl events, Path configDirectory);
}
