package net.vulkanmod.api.gpu.render;

import org.jetbrains.annotations.ApiStatus;

/** Points in a frame where addons may draw into the game's main image; same timing on both backends. */
@ApiStatus.Experimental
public enum GpuRenderStage {
    /** Opaque and cutout terrain, entities and block entities are drawn (Forge {@code AFTER_BLOCK_ENTITIES}). */
    AFTER_SOLID,
    /**
     * Translucent terrain is drawn (Forge {@code AFTER_TRANSLUCENT_BLOCKS}). With Fabulous graphics translucent
     * terrain sits in its own target until the end of the world pass; drawing here still goes to the main image.
     */
    AFTER_TRANSLUCENT,
    /** The world is finished; first-person hand, HUD and screens are not drawn yet (Forge {@code AFTER_LEVEL}). */
    AFTER_WORLD,
    /** The HUD is drawn, before any screen (Forge {@code RenderGuiEvent.Post}); matrices are the GUI's. */
    HUD
}
