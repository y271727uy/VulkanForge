package net.vulkanmod.api.gpu.device;

import org.jetbrains.annotations.ApiStatus;

/** Immutable device metadata; reading it neither allocates GPU resources nor changes rendering state. */
@ApiStatus.Experimental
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
