package net.vulkanmod.mixin.compatibility;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.jellysquid.mods.sodium.client.gl.device.RenderDevice;
import org.lwjgl.opengl.GLCapabilities;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.gui.SodiumGameOptionPages", remap = false)
abstract class EmbeddiumVideoOptionsMixin {
    // This mixin only runs on Vulkan, where Embeddium's OpenGL context option does not apply.
    @Inject(method = "supportsNoErrorContext()Z", at = @At("HEAD"), cancellable = true, require = 0)
    private static void vulkanmod$disableNoErrorContextOption(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }

    // The advanced page normally initializes the OpenGL device just to test mapped staging support. Forks may read
    // RenderDevice.INSTANCE more than once there (for example for an OpenGL 4.3 gated option), so only a minimum is
    // enforced; every other use of the null device is neutralised below.
    @Group(name = "mappedStagingOption", min = 2)
    @WrapOperation(method = "advanced", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC, target =
            "Lme/jellysquid/mods/sodium/client/gl/device/RenderDevice;INSTANCE:Lme/jellysquid/mods/sodium/client/gl/device/RenderDevice;"),
            require = 0)
    private static RenderDevice vulkanmod$skipOpenGlDevice(Operation<RenderDevice> original) {
        return null;
    }

    @Group(name = "mappedStagingOption")
    @WrapOperation(method = "advanced", at = @At(value = "INVOKE", target =
            "Lme/jellysquid/mods/sodium/client/gl/arena/staging/MappedStagingBuffer;isSupported(Lme/jellysquid/mods/sodium/client/gl/device/RenderDevice;)Z"),
            require = 0)
    private static boolean vulkanmod$disableMappedStagingOption(RenderDevice unused, Operation<Boolean> original) {
        return false;
    }

    // Options gated on the device's OpenGL capabilities: the device is null here and OpenGL paths do not apply.
    @WrapOperation(method = "advanced", at = @At(value = "INVOKE", target =
            "Lme/jellysquid/mods/sodium/client/gl/device/RenderDevice;getCapabilities()Lorg/lwjgl/opengl/GLCapabilities;"),
            require = 0)
    private static GLCapabilities vulkanmod$skipDeviceCapabilities(RenderDevice unused, Operation<GLCapabilities> original) {
        return null;
    }

    @WrapOperation(method = "advanced", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lorg/lwjgl/opengl/GLCapabilities;OpenGL43:Z"), require = 0)
    private static boolean vulkanmod$disableGlCapabilityOption(GLCapabilities unused, Operation<Boolean> original) {
        return false;
    }
}
