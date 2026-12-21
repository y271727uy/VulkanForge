package net.vulkanmod.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import com.mojang.blaze3d.shaders.Program;
import net.vulkanmod.render.shader.ProgramSources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.io.InputStream;
import java.util.List;

/** Records the final source of every vanilla shader stage; see {@link ProgramSources}. */
@Mixin(Program.class)
abstract class ProgramSourceM {
    @WrapOperation(method = "compileShaderInternal",
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/GlStateManager;glShaderSource(ILjava/util/List;)V"))
    private static void vulkanmod$recordSource(int shader, List<String> lines, Operation<Void> original,
                                               Program.Type type, String name, InputStream stream, String sourceName,
                                               GlslPreprocessor preprocessor) {
        ProgramSources.record(type, name, lines);
        original.call(shader, lines);
    }
}
