package net.vulkanmod.api.scene;

/**
 * Stable semantic categories for extracted geometry.
 *
 * <p>These labels are not Minecraft {@code RenderType} instances and do not
 * promise a renderer pass. Mod-specific geometry should use the closest
 * category; Phase 3C does not expose custom material or shader state.</p>
 */
public enum SceneLayer {
    SOLID,
    CUTOUT_MIPPED,
    CUTOUT,
    TRANSLUCENT,
    WATER,
    TRIPWIRE
}
