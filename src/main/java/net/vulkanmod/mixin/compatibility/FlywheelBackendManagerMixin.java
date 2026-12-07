package net.vulkanmod.mixin.compatibility;

import net.vulkanmod.integration.flywheel.FlywheelCompatAdapter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vulkan-only, version-independent interception of Flywheel backend reselection. */
@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.impl.BackendManagerImpl", remap = false)
public abstract class FlywheelBackendManagerMixin {
    @Inject(method = "chooseBackend()V", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void vulkanmod$selectOffBackend(CallbackInfo callbackInfo) {
        if (FlywheelCompatAdapter.enforceSelectedBackend()) {
            callbackInfo.cancel();
        }
    }

    @Inject(method = "chooseBackend()V", at = @At("RETURN"), require = 0, remap = false)
    private static void vulkanmod$enforceSafeBackend(CallbackInfo callbackInfo) {
        FlywheelCompatAdapter.enforceSelectedBackend();
    }
}
