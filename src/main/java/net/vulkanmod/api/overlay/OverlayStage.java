package net.vulkanmod.api.overlay;

/** Explicit addon insertion points at the two real Minecraft GUI roots. */
public enum OverlayStage {
    /** After the vanilla in-world HUD has flushed, before any screen root. */
    HUD,
    /** After the active Minecraft screen has rendered and flushed. */
    SCREEN
}
