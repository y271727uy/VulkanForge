package net.vulkanmod.integration.render;

import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.opengl.GL11;

import java.util.ArrayDeque;
import java.util.Deque;

/** Render-thread GUI item boundary with explicit deferred BufferSource ownership. */
public final class GuiItemRenderState {
    private static final ThreadLocal<Deque<Boundary>> ACTIVE = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Deque<Pending>> PENDING = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Integer> TOOLTIP_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<Integer> FLUSH_DEPTH = ThreadLocal.withInitial(() -> 0);

    private GuiItemRenderState() {
    }

    public static Boundary begin(boolean gui3dPreview) {
        RenderStateSnapshot caller = RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ITEM);
        prepare(gui3dPreview);
        RenderStateSnapshot prepared = RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ITEM);
        Boundary boundary = new Boundary(caller, prepared);
        ACTIVE.get().push(boundary);
        return boundary;
    }

    private static void prepare(boolean gui3dPreview) {
        VRenderSystem.setGuiRenderPass(true);
        VRenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        VRenderSystem.colorMask(true, true, true, true);
        if (isTooltipOverlayActive()) {
            VRenderSystem.disableDepthTest();
            VRenderSystem.depthMask(false);
            VRenderSystem.disableCull();
        } else {
            VRenderSystem.enableDepthTest();
            VRenderSystem.depthMask(true);
            if (gui3dPreview) VRenderSystem.disableCull(); else VRenderSystem.enableCull();
        }
        VRenderSystem.enableBlend();
        VRenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ZERO);
        VRenderSystem.setPolygonModeGL(GL11.GL_FILL);
    }

    public static boolean hasDeferredDrawState() {
        return !PENDING.get().isEmpty();
    }

    /** Applies the merged prepared state immediately before BufferSource performs its draw. */
    public static boolean prepareDeferredDraw() {
        Pending pending = PENDING.get().peek();
        if (pending == null) return false;
        pending.prepared.restore();
        return true;
    }

    /** Restores the first caller state after a deferred draw interval. */
    public static void restoreDeferredDrawState() {
        Pending pending = PENDING.get().poll();
        if (pending != null) pending.caller.restore();
    }

    /** A standalone typed flush may be followed by another typed flush for the same batch. */
    public static void restoreTypedFlushState() {
        Pending pending = PENDING.get().peek();
        if (pending != null) pending.caller.restore();
    }

    public static void finishBatch() {
        Pending pending = PENDING.get().poll();
        if (pending != null) pending.caller.restore();
        clearEmptyThreadLocals();
    }

    public static boolean beginFullFlush() {
        if (FLUSH_DEPTH.get() != 0) return false;
        FLUSH_DEPTH.set(1);
        prepareDeferredDraw();
        return true;
    }

    public static boolean beginTypedFlush() {
        if (FLUSH_DEPTH.get() != 0) return false;
        FLUSH_DEPTH.set(1);
        prepareDeferredDraw();
        return true;
    }

    public static void endFullFlush(boolean owner) {
        if (!owner) return;
        FLUSH_DEPTH.remove();
        restoreDeferredDrawState();
    }

    public static void endTypedFlush(boolean owner) {
        if (!owner) return;
        FLUSH_DEPTH.remove();
        restoreTypedFlushState();
    }

    public static void beginTooltipOverlay() {
        TOOLTIP_DEPTH.set(TOOLTIP_DEPTH.get() + 1);
    }

    public static void endTooltipOverlay() {
        int depth = TOOLTIP_DEPTH.get();
        if (depth <= 1) TOOLTIP_DEPTH.remove(); else TOOLTIP_DEPTH.set(depth - 1);
    }

    public static boolean isTooltipOverlayActive() {
        return TOOLTIP_DEPTH.get() > 0;
    }

    public static int activeBoundaryDepth() {
        return ACTIVE.get().size();
    }

    public static int pendingDepth() {
        return PENDING.get().size();
    }

    public static void abortAll() {
        ACTIVE.remove();
        PENDING.remove();
        TOOLTIP_DEPTH.remove();
        FLUSH_DEPTH.remove();
    }

    private static void finish(Boundary boundary) {
        Deque<Boundary> active = ACTIVE.get();
        if (active.peek() != boundary) {
            throw new IllegalStateException("GUI item boundary nesting violation");
        }
        active.pop();

        RenderStateSnapshot.State prepared = boundary.prepared.state();
        Pending existing = PENDING.get().peek();
        if (existing == null) {
            PENDING.get().push(new Pending(boundary.caller, boundary.prepared));
        } else {
            existing.prepared = mergePrepared(existing.prepared.state(), prepared);
        }
        boundary.caller.restore();
        net.vulkanmod.dev.RenderStateValidation.checkBoundary("GUI_ITEM", boundary.caller.state());
        clearEmptyThreadLocals();
    }

    private static RenderStateSnapshot mergePrepared(RenderStateSnapshot.State first,
                                                     RenderStateSnapshot.State second) {
        // A shared BufferSource can contain several GUI items. Conservative merge rules retain
        // the safe state whenever one nested draw requires it; all other fields use the latest
        // prepared profile, which is identical for vanilla item paths.
        return RenderStateSnapshot.capture(second.toBuilder()
                .cullEnabled(first.cullEnabled() && second.cullEnabled())
                .depthTestEnabled(first.depthTestEnabled() && second.depthTestEnabled())
                .depthWriteMask(first.depthWriteMask() && second.depthWriteMask())
                .build());
    }

    private static void clearEmptyThreadLocals() {
        if (ACTIVE.get().isEmpty()) ACTIVE.remove();
        if (PENDING.get().isEmpty()) PENDING.remove();
    }

    public static final class Boundary implements AutoCloseable {
        private final RenderStateSnapshot caller;
        private final RenderStateSnapshot prepared;
        private boolean closed;

        private Boundary(RenderStateSnapshot caller, RenderStateSnapshot prepared) {
            this.caller = caller;
            this.prepared = prepared;
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            finish(this);
        }
    }

    private static final class Pending {
        private final RenderStateSnapshot caller;
        private RenderStateSnapshot prepared;

        private Pending(RenderStateSnapshot caller, RenderStateSnapshot prepared) {
            this.caller = caller;
            this.prepared = prepared;
        }
    }
}
