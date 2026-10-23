package net.vulkanmod.api.extension;

/** Minimal identity and compatibility metadata for an addon. */
public interface ExtensionMetadata {
    String id();

    String name();

    String version();

    String apiVersion();

    static ExtensionMetadata of(String id, String name, String version, String apiVersion) {
        return new BasicExtensionMetadata(id, name, version, apiVersion);
    }
}
