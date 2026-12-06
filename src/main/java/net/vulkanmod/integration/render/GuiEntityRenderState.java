package net.vulkanmod.integration.render;

import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.opengl.GL11;

import java.util.ArrayDeque;
import java.util.Deque;

/** Render-thread GUI entity-preview boundary, including deferred model draws. */
public final class GuiEntityRenderState {
    private static final ThreadLocal<Deque<Boundary>> ACTIVE = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Pending> PENDING = new ThreadLocal<>();
    private static final ThreadLocal<Integer> FLUSH_DEPTH = ThreadLocal.withInitial(() -> 0);

    private GuiEntityRenderState() {
    }

    public static void begin() {
        RenderStateSnapshot caller = RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ENTITY);
        VRenderSystem.setGuiRenderPass(true);
        VRenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        VRenderSystem.colorMask(true, true, true, true);
        VRenderSystem.enableDepthTest();
        VRenderSystem.depthMask(true);
        VRenderSystem.enableBlend();
        VRenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ZERO);
        VRenderSystem.disableCull();
        VRenderSystem.setPolygonModeGL(GL11.GL_FILL);
        RenderStateSnapshot prepared = RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ENTITY);
        ACTIVE.get().push(new Boundary(caller, prepared));
    }

    public static void end() {
        Deque<Boundary> active = ACTIVE.get();
        Boundary boundary = active.poll();
        if (boundary == null) throw new IllegalStateException("GUI entity boundary underflow");
        Pending pending = PENDING.get();
        if (pending == null) PENDING.set(new Pending(boundary.caller, boundary.prepared));
        else pending.prepared = boundary.prepared;
        boundary.caller.restore();
        net.vulkanmod.dev.RenderStateValidation.checkBoundary("GUI_ENTITY", boundary.caller.state());
        clearEmptyThreadLocals();
    }

    public static boolean hasDeferredDrawState() {
        return PENDING.get() != null;
    }

    public static boolean prepareDeferredDraw() {
        Pending pending = PENDING.get();
        if (pending == null) return false;
        pending.prepared.restore();
        return true;
    }

    public static void restoreDeferredDrawState() {
        Pending pending = PENDING.get();
        PENDING.remove();
        if (pending != null) pending.caller.restore();
    }

    public static void restoreTypedFlushState() {
        Pending pending = PENDING.get();
        if (pending != null) pending.caller.restore();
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

    public static int activeBoundaryDepth() {
        return ACTIVE.get().size();
    }

    public static int pendingDepth() {
        return PENDING.get() == null ? 0 : 1;
    }

    public static void abortAll() {
        ACTIVE.remove();
        PENDING.remove();
        FLUSH_DEPTH.remove();
    }

    private static void clearEmptyThreadLocals() {
        if (ACTIVE.get().isEmpty()) ACTIVE.remove();
    }

    private static final class Boundary {
        private final RenderStateSnapshot caller;
        private final RenderStateSnapshot prepared;

        private Boundary(RenderStateSnapshot caller, RenderStateSnapshot prepared) {
            this.caller = caller;
            this.prepared = prepared;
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
