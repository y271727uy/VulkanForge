package net.minecraftforge.coremod.api;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Test-only boundary, never included in the mod's sourceSets. */
public final class ASMAPI {
    public static final Map<String, Object> DATA = new HashMap<>();
    public static final List<String> LOGS = new ArrayList<>();
    public record Event(String level, String template, Object[] arguments) {}
    public static final List<Event> EVENTS = new ArrayList<>();
    private ASMAPI() {}
    // Forge coremods 5.2.4 compatibility semantics, including legacy property indirection.
    public static boolean getSystemPropertyFlag(String name) {
        return Boolean.getBoolean(name) || Boolean.getBoolean("coremod." + name)
                || Boolean.getBoolean(System.getProperty("coremod." + name, "TRUE"));
    }
    public static Object loadData(String path) {
        if (!DATA.containsKey(path)) throw new IllegalArgumentException("Unexpected resource: " + path);
        return DATA.get(path);
    }
    public static void log(String level, String message, Object... arguments) {
        LOGS.add(level + " " + message + " " + java.util.Arrays.toString(arguments));
        EVENTS.add(new Event(level, message, arguments.clone()));
    }
}
