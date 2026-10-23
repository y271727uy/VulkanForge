package net.vulkanmod.api.render;

/** Read-only description of the render data available at a hook. */
public interface RenderCapabilities {
    boolean supportsStage(RenderStage stage);

    boolean hasCameraMatrices();

    boolean hasWorldInfo();

    boolean hasRenderTargetInfo();

    /** Conservative capability object used by compatibility implementations. */
    static RenderCapabilities unavailable() {
        return new RenderCapabilities() {
            @Override
            public boolean supportsStage(RenderStage stage) {
                return false;
            }

            @Override
            public boolean hasCameraMatrices() {
                return false;
            }

            @Override
            public boolean hasWorldInfo() {
                return false;
            }

            @Override
            public boolean hasRenderTargetInfo() {
                return false;
            }
        };
    }
}
