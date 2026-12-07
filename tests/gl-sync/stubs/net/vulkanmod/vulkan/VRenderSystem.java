package net.vulkanmod.vulkan;

import net.vulkanmod.integration.opengl.GlCompatErrors;

/** Switchable current-state ledger, with no renderer, context, or game. */
public final class VRenderSystem {
    public static final class State {
        private final GlCompatErrors errors = new GlCompatErrors();
        public GlCompatErrors errors() { return errors; }
    }
    public static State current = new State();
    public static State getCompatState() { return current; }
}
