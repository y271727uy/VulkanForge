package net.vulkanmod.backend;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;

/** Once the title screen is up in an automatic-fallback session, explains why OpenGL is in use. */
public final class BackendFallbackNotice {
    private static boolean shown;

    private BackendFallbackNotice() {
    }

    public static void register() {
        if (BackendSelection.fellBackToOpenGl() || BackendSelection.embeddiumNeedsRestart()) {
            MinecraftForge.EVENT_BUS.addListener(BackendFallbackNotice::onScreenInit);
        }
    }

    private static void onScreenInit(ScreenEvent.Init.Post event) {
        if (shown || !(event.getScreen() instanceof TitleScreen)) {
            return;
        }
        shown = true;
        Minecraft minecraft = Minecraft.getInstance();
        String key = BackendSelection.embeddiumNeedsRestart() ? "vulkanmod.backend.embeddium.toast"
                : "vulkanmod.backend.fallback.toast";
        minecraft.getToasts().addToast(SystemToast.multiline(minecraft, SystemToast.SystemToastIds.PERIODIC_NOTIFICATION,
                Component.translatable(key + ".title"), Component.translatable(key)));
    }
}
