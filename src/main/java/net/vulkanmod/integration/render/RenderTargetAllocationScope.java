package net.vulkanmod.integration.render;

/** Render-thread lifecycle guard; deliberately independent of optional-mod static fields. */
public final class RenderTargetAllocationScope {
    private static final ThreadLocal<State> STATE = ThreadLocal.withInitial(State::new);
    private RenderTargetAllocationScope() { }

    public static void enter() { STATE.get().depth++; }

    public static void exit() {
        State state = STATE.get();
        if (state.depth == 0) throw new IllegalStateException("Unbalanced render-target allocation scope");
        state.depth--;
        // Never drain here: a TextureTarget constructor may return before its caller's putstatic.
    }

    public static boolean isAllocating() { return STATE.get().depth != 0; }

    public static void requestResize(Runnable notification) {
        if (notification == null) throw new NullPointerException("resize notification");
        STATE.get().pending = notification;
        drainPendingResize();
    }

    /** Call from an ordinary outer frame boundary, not a target constructor's finally. */
    public static boolean drainPendingResize() {
        State state = STATE.get();
        if (state.depth != 0 || state.notifying || state.pending == null) return false;
        Runnable notification = state.pending;
        state.pending = null;
        state.notifying = true;
        try {
            notification.run();
            return true;
        } catch (RuntimeException | Error failure) {
            if (state.pending == null) state.pending = notification;
            throw failure;
        } finally {
            state.notifying = false;
        }
    }

    public static boolean hasPendingResize() { return STATE.get().pending != null; }

    private static final class State {
        int depth;
        boolean notifying;
        Runnable pending;
    }
}
