package net.vulkanmod.mixin.compatibility.flywheel;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.engine.uniform.LevelUniforms", remap = false)
public abstract class LevelUniformsMixin {
    // Flywheel 1.0.5 level.glsl has four vec4s and thirteen scalars. The last
    // scalar (flw_dimension) starts at byte 112, beyond the original allocation.
    @ModifyArg(method = "<clinit>", index = 1, require = 0, at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/backend/engine/uniform/UniformBuffer;<init>(II)V"))
    private static int vulkanmod$levelUniformSize(int bytes) {
        return bytes == 112 ? 128 : bytes;
    }
}
