package net.vulkanmod.mixin.fix;

import net.vulkanmod.Initializer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraftforge.client.loading.ForgeLoadingOverlay;
import net.minecraftforge.fml.earlydisplay.DisplayWindow;
import net.minecraftforge.fml.loading.progress.ProgressMeter;
import net.vulkanmod.util.LoadingFontBootstrap;
import net.vulkanmod.compat.render.RenderStateSnapshot;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.function.Consumer;

@Mixin(value = ForgeLoadingOverlay.class, remap = false)
public abstract class ForgeLoadingOverlayM {
    @Shadow(remap = false) @Final private Minecraft minecraft;
    @Shadow(remap = false) @Final private DisplayWindow displayWindow;
    @Shadow(remap = false) @Final private ReloadInstance reload;
    @Shadow(remap = false) @Final private Consumer<Optional<Throwable>> onFinish;
    @Shadow(remap = false) @Final private ProgressMeter progress;
    @Shadow(remap = false) private long fadeOutStart;

    private boolean vulkanmod$earlyDisplayHidden;

    @Inject(method = {"render", "m_88315_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void vulkanmod$renderWithoutEarlyDisplayGl(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        ci.cancel();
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
        this.vulkanmod$hideEarlyDisplayWindow();

        float actualProgress = this.reload.getActualProgress();
        this.progress.setAbsolute(Math.max(0, Math.min(100, (int)(actualProgress * 100.0F))));

        int width = guiGraphics.guiWidth();
        int height = guiGraphics.guiHeight();
        int barWidth = Math.min(240, width - 80);
        int barHeight = 8;
        int left = (width - barWidth) / 2;
        int top = height / 2 + 24;
        int progressWidth = Math.max(0, Math.min(barWidth, Math.round(actualProgress * (float)barWidth)));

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
            this.progress.complete();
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

    private void vulkanmod$hideEarlyDisplayWindow() {
        if (this.vulkanmod$earlyDisplayHidden) {
            return;
        }

        this.vulkanmod$earlyDisplayHidden = true;

        try {
            Field windowField = DisplayWindow.class.getDeclaredField("window");
            windowField.setAccessible(true);
            long window = windowField.getLong(this.displayWindow);

            if (window != 0L) {
                GLFW.glfwHideWindow(window);
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            Initializer.LOGGER.warn("Unable to hide Forge early display window", exception);
        }
    }
}
