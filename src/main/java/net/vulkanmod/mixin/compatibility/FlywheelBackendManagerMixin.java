package net.vulkanmod.mixin.compatibility;

import net.vulkanmod.integration.flywheel.FlywheelCompatAdapter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional, version-gated enforcement at Flywheel's exact backend choice boundary. */
@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.impl.BackendManagerImpl", remap = false)
public abstract class FlywheelBackendManagerMixin {
    @Inject(method = "chooseBackend", at = @At("RETURN"), remap = false)
    private static void vulkanmod$enforceSafeBackend(CallbackInfo callbackInfo) {
        FlywheelCompatAdapter.enforceSelectedBackend();
    }
}
