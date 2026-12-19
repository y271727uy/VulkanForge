package net.vulkanmod.mixin.screen;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.advancements.FrameType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.integration.render.RenderStateSnapshot;
import net.vulkanmod.vulkan.VRenderSystem;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

@Mixin(AdvancementToast.class)
public abstract class AdvancementToastM {
    @Shadow private Advancement advancement;
    @Shadow private boolean playedSound;

    /**
     * Keep the vanilla advancement toast contents, but submit the icon before the text so Vulkan item rendering cannot obscure the pending font layer.
     */
    @WrapMethod(method = "render")
    private Toast.Visibility vulkanmod$wrapRender(GuiGraphics guiGraphics, ToastComponent toastComponent, long time,
                                                  Operation<Toast.Visibility> original) {
        RenderStateSnapshot previousGuiState = RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ROOT);
        VRenderSystem.setGuiRenderPass(true);
        try {
            return this.vulkanmod$render(guiGraphics, toastComponent, time);
        } finally {
            guiGraphics.flush();
            previousGuiState.restore();
        }
    }

    private Toast.Visibility vulkanmod$render(GuiGraphics guiGraphics, ToastComponent toastComponent, long time) {
        DisplayInfo displayInfo = this.advancement.getDisplay();
        guiGraphics.blit(Toast.TEXTURE, 0, 0, 0, 0, ((Toast)(Object)this).width(), ((Toast)(Object)this).height());

        if (displayInfo == null) {
            return Toast.Visibility.HIDE;
        }

        guiGraphics.renderFakeItem(displayInfo.getIcon(), 8, 8);
        guiGraphics.flush();
        Renderer.clearAttachments(GL11.GL_DEPTH_BUFFER_BIT);

        Font font = toastComponent.getMinecraft().font;
        List<FormattedCharSequence> titleLines = font.split(displayInfo.getTitle(), 125);
        int frameColor = displayInfo.getFrame() == FrameType.CHALLENGE ? 0xFF55FF : 0xFFFF00;

        guiGraphics.pose().pushPose();
        try {
            if (titleLines.size() == 1) {
                this.vulkanmod$drawToastText(guiGraphics, font, displayInfo.getFrame().getDisplayName().getVisualOrderText(), 30, 7, frameColor | 0xFF000000);
                this.vulkanmod$drawToastText(guiGraphics, font, titleLines.get(0), 30, 18, 0xFFFFFFFF);
            } else if (time < 1500L) {
                int alpha = Mth.floor(Mth.clamp((1500.0F - (float)time) / 300.0F, 0.0F, 1.0F) * 255.0F) << 24 | 0x04000000;
                this.vulkanmod$drawToastText(guiGraphics, font, displayInfo.getFrame().getDisplayName().getVisualOrderText(), 30, 11, frameColor | alpha);
            } else {
                int alpha = Mth.floor(Mth.clamp(((float)time - 1500.0F) / 300.0F, 0.0F, 1.0F) * 252.0F) << 24 | 0x04000000;
                int y = ((Toast)(Object)this).height() / 2 - titleLines.size() * 9 / 2;
                for (FormattedCharSequence titleLine : titleLines) {
                    this.vulkanmod$drawToastText(guiGraphics, font, titleLine, 30, y, 0xFFFFFF | alpha);
                    y += 9;
                }
            }
        } finally {
            guiGraphics.pose().popPose();
        }
        guiGraphics.flush();

        if (!this.playedSound && time > 0L) {
            this.playedSound = true;
            if (displayInfo.getFrame() == FrameType.CHALLENGE) {
                toastComponent.getMinecraft().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 1.0F));
            }
        }

        return (double)time >= 5000.0D * toastComponent.getNotificationDisplayTimeMultiplier() ? Toast.Visibility.HIDE : Toast.Visibility.SHOW;
    }

    private void vulkanmod$drawToastText(GuiGraphics guiGraphics, Font font, FormattedCharSequence text, int x, int y, int color) {
        Matrix4f pose = guiGraphics.pose().last().pose();
        font.drawInBatch(text, (float)x, (float)y, color, false, pose, guiGraphics.bufferSource(), Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
    }
}
