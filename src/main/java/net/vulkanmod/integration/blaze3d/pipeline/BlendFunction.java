package net.vulkanmod.integration.blaze3d.pipeline;

public record BlendFunction(SourceFactor sourceColor, DestFactor destColor, SourceFactor sourceAlpha, DestFactor destAlpha) {
    public static final BlendFunction TRANSLUCENT = new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);

    public enum SourceFactor {
        ZERO,
        ONE,
        SRC_ALPHA
    }

    public enum DestFactor {
        ZERO,
        ONE,
        ONE_MINUS_SRC_ALPHA
    }
}


