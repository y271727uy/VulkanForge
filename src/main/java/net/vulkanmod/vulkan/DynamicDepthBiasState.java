package net.vulkanmod.vulkan;

/** Desired depth bias is independent of its validity in the command buffer. */
final class DynamicDepthBiasState {
    @FunctionalInterface
    interface Command {
        void set(float constant, float slope);
    }

    private final Command command;
    private float constant;
    private float slope;
    private boolean valid;

    DynamicDepthBiasState(Command command) {
        this.command = command;
    }

    /** Preserve Renderer’s existing zero-bias default for each new frame. */
    void reset() {
        set(0.0F, 0.0F);
    }

    void set(float constant, float slope) {
        this.constant = constant;
        this.slope = slope;
        invalidate();
    }

    void invalidate() {
        valid = false;
    }

    void emitIfNeeded() {
        if (!valid) {
            command.set(constant, slope);
            valid = true;
        }
    }
}
