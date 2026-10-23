package net.vulkanmod.mixin.screen;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** DEV observer only: Forge replaces Gui.render and therefore needs its own trace boundary. */
@Mixin(value=ForgeGui.class)
public abstract class ForgeGuiAuditM {
    @Inject(method="render",at=@At("HEAD"))
    private void vulkanmod$auditHudBegin(GuiGraphics graphics,float tick,CallbackInfo ci){net.vulkanmod.dev.GuiFinalAudit.trace("hud_begin");}
    @Inject(method="render",at=@At("RETURN"))
    private void vulkanmod$auditHudEnd(GuiGraphics graphics,float tick,CallbackInfo ci){net.vulkanmod.dev.GuiFinalAudit.trace("hud_end");}
}
