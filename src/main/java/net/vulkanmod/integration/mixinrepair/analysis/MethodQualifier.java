package net.vulkanmod.integration.mixinrepair.analysis;

import org.objectweb.asm.tree.MethodInsnNode;

import java.util.regex.Pattern;

/** Strict, fully qualified INVOKE selectors only. Adapted from Adapter (MIT). */
public record MethodQualifier(String owner, String name, String descriptor) {
    private static final String TYPE = "\\[*(?:[ZCBSIFJD]|L[\\w$/]+;)";
    private static final Pattern FULL = Pattern.compile("L([\\w$/]+);([\\w$]+)(\\((?:" + TYPE + ")*\\)(?:V|" + TYPE + "))");

    public static MethodQualifier parse(String value) {
        var m = FULL.matcher(value);
        return m.matches() ? new MethodQualifier(m.group(1), m.group(2), m.group(3)) : null;
    }

    public static boolean validDescriptor(String descriptor) {
        return FULL.matcher("Lowner;method" + descriptor).matches() && descriptor.startsWith("(");
    }

    static MethodQualifier of(MethodInsnNode call) {
        return new MethodQualifier(call.owner, call.name, call.desc);
    }

    @Override public String toString() {
        return "L" + owner + ";" + name + descriptor;
    }
}
