package net.vulkanmod.dev;

import net.vulkanmod.Initializer;
import net.vulkanmod.integration.render.GuiEntityRenderState;
import net.vulkanmod.integration.render.GuiItemRenderState;
import net.vulkanmod.integration.render.RenderStateSnapshot;

/** Development-only diagnostics for owned GUI render state and deferred scope cleanup. */
public final class RenderStateValidation {
    private static final String PROPERTY = "vulkanmod.devRenderStateValidation";
    private static int stateLeakDetections;
    private static int stackLeakDetections;
    private static long boundaryChecks;

    private RenderStateValidation() {
    }

    public static boolean enabled() {
        return Boolean.getBoolean(PROPERTY);
    }

    public static void checkBoundary(String boundary, RenderStateSnapshot.State expected) {
        if (!enabled()) return;
        boundaryChecks++;
        RenderStateSnapshot.State actual = RenderStateSnapshot.capture().state();
        if (!expected.equals(actual)) {
            stateLeakDetections++;
            Initializer.LOGGER.error("RENDER_STATE_LEAK boundary={} fields={}", boundary, expected.differences(actual));
        }
    }

    public static void checkStacks(String owner) {
        if (!enabled()) return;
        int item = GuiItemRenderState.activeBoundaryDepth() + GuiItemRenderState.pendingDepth();
        int entity = GuiEntityRenderState.activeBoundaryDepth() + GuiEntityRenderState.pendingDepth();
        int tooltip = GuiItemRenderState.tooltipDepth();
        int flush = net.vulkanmod.integration.render.GuiRenderBatchState.totalFlushDepth();
        if (item != 0 || entity != 0 || tooltip != 0 || flush != 0) {
            stackLeakDetections++;
            Initializer.LOGGER.error("RENDER_STATE_STACK_LEAK owner={} itemDepth={} entityDepth={} tooltipDepth={} flushDepth={}",
                    owner, item, entity, tooltip, flush);
        }
    }

    public static void traceBatch(String event, Object source, Object type, int pending, int flushDepth) {
        if (!enabled() || !Boolean.getBoolean("vulkanmod.devGuiBatchTrace")) return;
        Initializer.LOGGER.info("GUI_BATCH event={} source={} type={} pending={} flushDepth={} itemDepth={} entityDepth={} tooltipDepth={}",
                event, Integer.toHexString(System.identityHashCode(source)), type, pending, flushDepth,
                GuiItemRenderState.activeBoundaryDepth(), GuiEntityRenderState.activeBoundaryDepth(), GuiItemRenderState.tooltipDepth());
    }

    public static int stateLeakDetections() { return stateLeakDetections; }
    public static int stackLeakDetections() { return stackLeakDetections; }
    public static long boundaryChecks() { return boundaryChecks; }

    public static void reset() {
        stateLeakDetections = 0;
        stackLeakDetections = 0;
        boundaryChecks = 0;
    }
}
