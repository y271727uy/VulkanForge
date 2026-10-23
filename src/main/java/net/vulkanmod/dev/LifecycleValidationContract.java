package net.vulkanmod.dev;

import java.util.Locale;

/** Pure contracts shared by the opt-in vanilla lifecycle validation harness. */
public final class LifecycleValidationContract {
    public static final long DEFAULT_STAGE_TIMEOUT_NANOS = 45_000_000_000L;
    public static final long WORLD_STAGE_TIMEOUT_NANOS = 60_000_000_000L;
    public static final long RELOAD_STAGE_TIMEOUT_NANOS = 60_000_000_000L;
    public static final long DISCONNECT_STAGE_TIMEOUT_NANOS = 60_000_000_000L;

    private LifecycleValidationContract() {
    }

    public enum Scenario {
        FULL,
        GUI,
        RESIZE,
        RESOURCE_RELOAD,
        RECONNECT,
        DIMENSION
    }

    public enum Stage {
        WAIT_WORLD("wait_world"),
        WORLD_STABLE("world_stable"),
        GUI_INVENTORY("gui_inventory"),
        GUI_CHAT("gui_chat"),
        GUI_PAUSE("gui_pause"),
        GUI_OPTIONS("gui_options"),
        GUI_CLOSE("gui_close"),
        RESIZE_A("resize_a"),
        RESIZE_STABLE_A("resize_stable_a"),
        RESIZE_B("resize_b"),
        RESIZE_STABLE_B("resize_stable_b"),
        RESIZE_RESTORE("resize_restore"),
        RESIZE_STABLE_RESTORE("resize_stable_restore"),
        RESOURCE_RELOAD_REQUEST("resource_reload_request"),
        RESOURCE_RELOAD_WAIT("resource_reload_wait"),
        RESOURCE_RELOAD_STABLE("resource_reload_stable"),
        POST_RELOAD_WORLD("post_reload_world"),
        LEAVE_WORLD_REQUEST("leave_world_request"),
        WAIT_TITLE("wait_title"),
        REENTER_WORLD_REQUEST("reenter_world_request"),
        REENTER_WORLD_WAIT("reenter_world_wait"),
        REENTER_WORLD_STABLE("reenter_world_stable"),
        FINAL_STABLE("final_stable"),
        SHUTDOWN_REQUEST("shutdown_request"),
        COMPLETE("complete"),
        FAILED("failed");

        private final String markerName;

        Stage(String markerName) {
            this.markerName = markerName;
        }

        public String markerName() {
            return markerName;
        }

        public boolean isTerminal() {
            return this == COMPLETE || this == FAILED;
        }
    }

    public enum ScreenExpectation {
        WORLD,
        INVENTORY,
        CHAT,
        PAUSE,
        OPTIONS,
        TITLE
    }

    public static Scenario parseScenario(String value) {
        String normalized = value == null ? "full" : value.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "GUI" -> Scenario.GUI;
            case "RESIZE" -> Scenario.RESIZE;
            case "RESOURCE_RELOAD", "RELOAD" -> Scenario.RESOURCE_RELOAD;
            case "RECONNECT", "LEAVE_REENTER" -> Scenario.RECONNECT;
            case "DIMENSION", "DIMENSION_TRANSITION" -> Scenario.DIMENSION;
            default -> Scenario.FULL;
        };
    }

    public static long timeoutNanos(Stage stage) {
        long overrideMillis = Long.getLong("vulkanmod.devLifecycleStageTimeoutMs", -1L);
        if (overrideMillis > 0L) {
            return overrideMillis * 1_000_000L;
        }
        return switch (stage) {
            case WAIT_WORLD, WORLD_STABLE, REENTER_WORLD_WAIT, REENTER_WORLD_STABLE -> WORLD_STAGE_TIMEOUT_NANOS;
            case RESOURCE_RELOAD_REQUEST, RESOURCE_RELOAD_WAIT, RESOURCE_RELOAD_STABLE -> RELOAD_STAGE_TIMEOUT_NANOS;
            case LEAVE_WORLD_REQUEST, WAIT_TITLE -> DISCONNECT_STAGE_TIMEOUT_NANOS;
            default -> DEFAULT_STAGE_TIMEOUT_NANOS;
        };
    }

    public static boolean frameProgressed(long before, long current, int requiredFrames) {
        return requiredFrames <= 0 || current - before >= requiredFrames;
    }

    public static long frameDelta(long before, long current) {
        return Math.max(0L, current - before);
    }

    /** A completed dimension probe owns shutdown draining, not the stage watchdog. */
    public static boolean dimensionProbeCompletionIsTerminal(boolean dimensionProbe, String stageName) {
        return dimensionProbe && "complete".equals(stageName);
    }

    public static boolean timedOut(long stageStartNanos, long nowNanos, long timeoutNanos) {
        return nowNanos - stageStartNanos >= timeoutNanos;
    }

    public static boolean screenMatches(ScreenExpectation expected, String actualClassName) {
        String actual = actualClassName == null ? "" : actualClassName;
        return switch (expected) {
            case WORLD -> actual.isEmpty() || actual.equals("<none>") || actual.equals("null");
            case INVENTORY -> actual.endsWith("InventoryScreen") || actual.endsWith("CreativeModeInventoryScreen");
            case CHAT -> actual.endsWith("ChatScreen");
            case PAUSE -> actual.endsWith("PauseScreen");
            case OPTIONS -> actual.endsWith("OptionsScreen") || actual.endsWith("VOptionScreen");
            case TITLE -> actual.endsWith("TitleScreen");
        };
    }
}
