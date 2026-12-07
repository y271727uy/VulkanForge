package net.vulkanmod.integration.flywheel;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Optional-mod reflection only; no Minecraft, LWJGL or Flywheel linkage. */
final class FlywheelBackendAccess {
    private FlywheelBackendAccess() {
    }

    static Object offBackend(Class<?> manager, ClassLoader loader) throws ReflectiveOperationException {
        try {
            Field off = manager.getDeclaredField("OFF_BACKEND");
            off.setAccessible(true);
            Object value = off.get(null);
            if (value != null) return value;
        } catch (NoSuchFieldException ignored) {
            // Prefer the public API when an implementation no longer exports this field.
        }
        Class<?> api = Class.forName("dev.engine_room.flywheel.api.backend.BackendManager", true, loader);
        Object off = api.getMethod("offBackend").invoke(null);
        if (off == null) throw new IllegalStateException("Flywheel offBackend() returned null");
        return off;
    }

    static Field selectedField(Class<?> manager, Object off) throws ReflectiveOperationException {
        try {
            Field named = manager.getDeclaredField("backend");
            if (writableBackend(named, off)) {
                named.setAccessible(true);
                return named;
            }
        } catch (NoSuchFieldException ignored) {
            // Accept a renamed slot only if its backend type is unambiguous.
        }
        Field candidate = null;
        for (Field field : manager.getDeclaredFields()) {
            if (!writableBackend(field, off)) continue;
            if (candidate != null) throw new NoSuchFieldException("Ambiguous Flywheel backend slots");
            candidate = field;
        }
        if (candidate == null) throw new NoSuchFieldException("No writable Flywheel backend slot");
        candidate.setAccessible(true);
        return candidate;
    }

    static void forceOff(Class<?> manager, Object off) throws ReflectiveOperationException {
        Field selected = selectedField(manager, off);
        selected.set(null, off);
        if (selected.get(null) != off) throw new IllegalStateException("Flywheel backend did not retain off");
    }

    private static boolean writableBackend(Field field, Object off) {
        int modifiers = field.getModifiers();
        // Do not guess at Object-typed global state or mutate constants.
        return Modifier.isStatic(modifiers) && !Modifier.isFinal(modifiers)
                && field.getType() != Object.class && field.getType().isInstance(off);
    }
}
