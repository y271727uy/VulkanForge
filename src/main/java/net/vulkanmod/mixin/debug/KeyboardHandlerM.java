package net.vulkanmod.mixin.debug;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerM {

    @Shadow protected abstract boolean handleChunkDebugKeys(int key);

    @Shadow private boolean handledDebugKey;

    @Inject(method = "keyPress", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/KeyMapping;set(Lcom/mojang/blaze3d/platform/InputConstants$Key;Z)V",
            ordinal = 1))
    private void chunkDebug(long window, int key, int scanCode, int action, int modifiers, CallbackInfo ci) {
        if (action == 0) {
            return;
        }

        long minecraftWindow = Minecraft.getInstance().getWindow().getWindow();
        // GLFW key 296 -> F7. VulkanMod uses F7+<chunk debug key> as a dedicated chunk-debug chord.
        this.handledDebugKey |= InputConstants.isKeyDown(minecraftWindow, 296) && this.handleChunkDebugKeys(key);
    }
}
