package net.vulkanmod.integration.flywheel;

import dev.engine_room.flywheel.api.backend.BackendManager;

/** Standalone regression cases for our reflection boundary, not a Flywheel implementation. */
public final class FlywheelBackendAccessTest {
    enum Backend { OFF, GL }
    static final class Known {
        static final Backend OFF_BACKEND = Backend.OFF;
        private static Backend backend = Backend.GL;
    }
    static final class Renamed {
        private static Backend selected = Backend.GL;
    }
    static final class Ambiguous {
        private static Backend first = Backend.GL;
        private static Backend second = Backend.GL;
    }
    static final class ConstantsOnly {
        static final Backend backend = Backend.GL;
    }
    static final class ObjectSlot {
        static Object backend = Backend.GL;
    }
    static final class ApiOnly {
        private static Runnable selected = () -> {};
    }

    public static void main(String[] args) throws Exception {
        ClassLoader loader = FlywheelBackendAccessTest.class.getClassLoader();
        Object off = FlywheelBackendAccess.offBackend(Known.class, loader);
        check(off == Backend.OFF, "known off constant");
        FlywheelBackendAccess.forceOff(Known.class, off);
        check(Known.backend == Backend.OFF, "known backend forced off");
        Known.backend = Backend.GL;
        FlywheelBackendAccess.forceOff(Known.class, off);
        check(Known.backend == Backend.OFF, "reselection forced off");
        FlywheelBackendAccess.forceOff(Renamed.class, off);
        check(Renamed.selected == Backend.OFF, "renamed unique typed slot");
        reject(Ambiguous.class, off);
        check(Ambiguous.first == Backend.GL && Ambiguous.second == Backend.GL, "ambiguous state untouched");
        reject(ConstantsOnly.class, off);
        reject(ObjectSlot.class, off);
        check(ObjectSlot.backend == Backend.GL, "Object state untouched");
        Object apiOff = FlywheelBackendAccess.offBackend(ApiOnly.class, loader);
        check(apiOff == BackendManager.offBackend(), "public API off fallback");
        FlywheelBackendAccess.forceOff(ApiOnly.class, apiOff);
        check(ApiOnly.selected == apiOff, "public API fallback applied");
        System.out.println("FlywheelBackendAccessTest PASS (known, reselection, renamed, ambiguous, final, Object, API fallback)");
        FlywheelCompatAdapterTest.main(args);
    }

    private static void reject(Class<?> type, Object off) throws Exception {
        try {
            FlywheelBackendAccess.forceOff(type, off);
            throw new AssertionError("Expected unsupported layout: " + type.getName());
        } catch (NoSuchFieldException expected) {
            // Fail explicitly instead of guessing at unrelated state.
        }
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
