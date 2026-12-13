package net.vulkanmod.gpu.blaze3d.systems;

/** Immutable device metadata; reading it neither allocates GPU resources nor changes rendering state. */
public record GpuDeviceInfo(
        String backendName,
        String vendor,
        String renderer,
        String version,
        String driverVersion,
        String implementationInformation,
        String shadingLanguageVersion,
        int maxTextureSize,
        long uniformOffsetAlignment
) {
}
