// In a new file, e.g., ClientMetricsSamplersProviderMixin.java
package net.vulkanmod.mixin.profiling; // Or an appropriate package

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.TimerQuery;
import net.minecraft.client.profiling.ClientMetricsSamplersProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

@Mixin(ClientMetricsSamplersProvider.class)
public class ClientMetricsSamplersProviderMixin {

    @WrapOperation(method = "registerStaticSamplers", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/TimerQuery;getInstance()Ljava/util/Optional;"))
    private Optional<TimerQuery> preventTimerQuery(Operation<Optional<TimerQuery>> original) {
        return Optional.empty();
    }
}