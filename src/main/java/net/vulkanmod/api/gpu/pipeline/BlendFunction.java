package net.vulkanmod.api.gpu.pipeline;

import org.jetbrains.annotations.ApiStatus;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import org.lwjgl.opengl.GL14;

@ApiStatus.Experimental
public record BlendFunction(SourceFactor sourceColor, DestFactor destColor, SourceFactor sourceAlpha, DestFactor destAlpha, Operation operation) {
    public static final BlendFunction TRANSLUCENT = new BlendFunction(
            SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
    public static final BlendFunction ADDITIVE = new BlendFunction(SourceFactor.ONE, DestFactor.ONE);
    public static final BlendFunction LIGHTNING = new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE);

    public BlendFunction(SourceFactor sourceColor, DestFactor destColor, SourceFactor sourceAlpha, DestFactor destAlpha) {
        this(sourceColor, destColor, sourceAlpha, destAlpha, Operation.INHERIT);
    }

    public enum Operation {
        INHERIT(-1), ADD(GL14.GL_FUNC_ADD), SUBTRACT(GL14.GL_FUNC_SUBTRACT),
        REVERSE_SUBTRACT(GL14.GL_FUNC_REVERSE_SUBTRACT), MIN(GL14.GL_MIN), MAX(GL14.GL_MAX);

        private final int glValue;

        Operation(int glValue) {
            this.glValue = glValue;
        }

        public int glValue() {
            return this.glValue;
        }
    }

    public BlendFunction(SourceFactor source, DestFactor dest) {
        this(source, dest, source, dest);
    }
}
