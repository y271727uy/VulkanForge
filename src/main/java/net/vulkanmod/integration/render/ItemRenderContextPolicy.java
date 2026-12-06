package net.vulkanmod.integration.render;

import net.minecraft.world.item.ItemDisplayContext;

/** Separates GUI-only renderer state from contexts that only share GUI model selection rules. */
public final class ItemRenderContextPolicy {
    private ItemRenderContextPolicy() {
    }

    /** Only an actual inventory/menu item draw may enable the GUI render pass. */
    public static boolean usesGuiRenderState(ItemDisplayContext context) {
        return context == ItemDisplayContext.GUI;
    }

    /** Vanilla's special-model selection rules also apply to world item contexts. */
    public static boolean isGuiLikeForModelSelection(ItemDisplayContext context) {
        return context == ItemDisplayContext.GUI
                || context == ItemDisplayContext.GROUND
                || context == ItemDisplayContext.FIXED;
    }
}
