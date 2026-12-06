package net.vulkanmod.mixin.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.advancements.AdvancementTab;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.advancements.Advancement;
import net.minecraft.network.chat.Component;
import net.vulkanmod.integration.render.RenderStateSnapshot;
import net.vulkanmod.vulkan.VRenderSystem;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;

@Mixin(AdvancementsScreen.class)
public abstract class AdvancementsScreenM extends Screen {
    @Shadow @Final private ClientAdvancements advancements;
    @Shadow @Final private java.util.Map<Advancement, AdvancementTab> tabs;
    @Shadow private AdvancementTab selectedTab;
    @Shadow public abstract void onAddAdvancementRoot(Advancement advancement);
    @Shadow public abstract void onAddAdvancementTask(Advancement advancement);

    private final Deque<RenderStateSnapshot> vulkanmod$guiStateStack = new ArrayDeque<>();

    protected AdvancementsScreenM(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("RETURN"))
    private void vulkanmod$replayAdvancementsIfListenerReplayWasEmpty(CallbackInfo ci) {
        if (!this.tabs.isEmpty()) {
            this.vulkanmod$selectFirstTabIfNeeded();
            return;
        }

        for (Advancement advancement : this.advancements.getAdvancements().getRoots()) {
            this.onAddAdvancementRoot(advancement);
        }

        for (Advancement advancement : this.advancements.getAdvancements().getAllAdvancements()) {
            if (advancement.getParent() != null) {
                this.onAddAdvancementTask(advancement);
            }
        }

        this.vulkanmod$selectFirstTabIfNeeded();
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void vulkanmod$ensureLiveAdvancementManager(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        this.vulkanmod$guiStateStack.push(RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ROOT));
        VRenderSystem.setGuiRenderPass(true);

        ClientPacketListener connection = this.minecraft != null ? this.minecraft.getConnection() : null;
        if (connection == null) {
            this.vulkanmod$selectFirstTabIfNeeded();
            return;
        }

        ClientAdvancements liveAdvancements = connection.getAdvancements();
        if (liveAdvancements != this.advancements) {
            this.minecraft.setScreen(new AdvancementsScreen(liveAdvancements));
            guiGraphics.flush();
            if (!this.vulkanmod$guiStateStack.isEmpty()) this.vulkanmod$guiStateStack.pop().restore();
            ci.cancel();
            return;
        }

        this.vulkanmod$selectFirstTabIfNeeded();
    }

    private void vulkanmod$selectFirstTabIfNeeded() {
        if (this.selectedTab == null && !this.tabs.isEmpty()) {
            this.selectedTab = this.tabs.values().iterator().next();
            this.advancements.setSelectedTab(this.selectedTab.getAdvancement(), true);
        }
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void vulkanmod$restoreGuiRenderPass(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        guiGraphics.flush();
        if (!this.vulkanmod$guiStateStack.isEmpty()) this.vulkanmod$guiStateStack.pop().restore();
    }
}
