package net.vulkanmod.mixin.screen;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.vulkanmod.integration.render.GuiBufferSourceAccess;
import net.vulkanmod.integration.render.GuiItemRenderState;
import net.vulkanmod.integration.render.RenderStateSnapshot;
import net.vulkanmod.vulkan.VRenderSystem;
import org.spongepowered.asm.mixin.Mixin;

import java.util.List;

@Mixin(GuiGraphics.class)
public class GuiGraphicsM {
    @WrapMethod(method = "flush")
    private void vulkanmod$scopeGuiFlush(Operation<Void> original) {
        RenderStateSnapshot caller = RenderStateSnapshot.capture();
        try {
            VRenderSystem.setGuiRenderPass(true);
            original.call();
        } catch (RuntimeException | Error failure) {
            var source = ((GuiGraphics) (Object) this).bufferSource();
            if (source instanceof GuiBufferSourceAccess access) access.vulkanmod$guiBatches().discardAll();
            throw failure;
        } finally {
            caller.restore();
        }
    }

    @WrapMethod(method = "renderTooltipInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V")
    private void vulkanmod$scopeTooltip(Font font, List<ClientTooltipComponent> lines, int x, int y,
                                       ClientTooltipPositioner positioner, Operation<Void> original) {
        var poses = ((GuiGraphics) (Object) this).pose();
        var callerPose = poses.last();
        try (var tooltip = GuiItemRenderState.beginTooltipOverlay()) {
            try {
                original.call(font, lines, x, y, positioner);
            } catch (RuntimeException | Error failure) {
                tooltip.failed();
                throw failure;
            } finally {
                while (poses.last() != callerPose && !poses.clear()) poses.popPose();
            }
        }
    }
}
