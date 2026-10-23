package net.vulkanmod.mixin.fix;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.vulkanmod.compat.render.RenderStateSnapshot;
import net.vulkanmod.util.LoadingFontBootstrap;
import net.vulkanmod.vulkan.VRenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Optional;
import java.util.function.Consumer;

@Mixin(LoadingOverlay.class)
public abstract class LoadingOverlayM {
    @Shadow private Minecraft minecraft;
    @Shadow private ReloadInstance reload;
    @Shadow private Consumer<Optional<Throwable>> onFinish;
    @Shadow private boolean fadeIn;
    @Shadow private float currentProgress;
    @Shadow private long fadeOutStart;
    @Shadow private long fadeInStart;

    /**
     * @author
     * @reason Keep resource reload completion intact while bypassing the unstable 1.20.1 loading overlay draw path and avoid clearing the overlay before a real screen exists.
     */
    @Overwrite
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        RenderStateSnapshot previousGuiState = RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ROOT);
        VRenderSystem.setGuiRenderPass(true);
        try {
            this.vulkanmod$render(guiGraphics);
        } finally {
            guiGraphics.flush();
            previousGuiState.restore();
        }
    }

    private void vulkanmod$render(GuiGraphics guiGraphics) {
        this.currentProgress = this.currentProgress * 0.95F + this.reload.getActualProgress() * 0.050000012F;

        int width = guiGraphics.guiWidth();
        int height = guiGraphics.guiHeight();
        int barWidth = Math.min(240, width - 80);
        int barHeight = 8;
        int left = (width - barWidth) / 2;
        int top = height / 2 + 24;
        int progressWidth = Math.max(0, Math.min(barWidth, Math.round(this.currentProgress * (float)barWidth)));

        guiGraphics.fill(0, 0, width, height, 0xFF101010);
        if (LoadingFontBootstrap.ensureDefaultFont(this.minecraft)) {
            guiGraphics.drawCenteredString(this.minecraft.font, Component.literal("Loading resources..."), width / 2, height / 2 - 18, 0xFFFFFFFF);
        }
        guiGraphics.fill(left, top, left + barWidth, top + barHeight, 0xFF303030);
        guiGraphics.fill(left, top, left + progressWidth, top + barHeight, 0xFFFFFFFF);

        if (!this.reload.isDone()) {
            return;
        }

        if (this.fadeOutStart == -1L) {
            this.fadeOutStart = Util.getMillis();

            try {
                this.reload.checkExceptions();
                this.onFinish.accept(Optional.empty());
            } catch (Throwable throwable) {
                this.onFinish.accept(Optional.of(throwable));
            }
        }

        Screen screen = this.minecraft.screen;
        boolean hasActiveWorldTransition = this.minecraft.level != null
                || this.minecraft.getSingleplayerServer() != null
                || this.minecraft.getConnection() != null;

        if (screen instanceof TitleScreen && hasActiveWorldTransition) {
            this.minecraft.setScreen(null);
            screen = null;
        }

        if (screen == null && !hasActiveWorldTransition) {
            screen = new TitleScreen();
            this.minecraft.setScreen(screen);
        }

        this.minecraft.setOverlay(null);
        if (screen != null) {
            screen.init(this.minecraft, width, height);
        }
    }
}
