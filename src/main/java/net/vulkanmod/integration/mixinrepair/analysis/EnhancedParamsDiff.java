package net.vulkanmod.integration.mixinrepair.analysis;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.MethodNode;
import java.util.*;
import java.util.function.BiPredicate;
import static org.objectweb.asm.Opcodes.ACC_STATIC;

/** Adapter EnhancedParamsDiff (MIT): compute a parallel assignment, never sequential slot edits. */
public final class EnhancedParamsDiff {
    private EnhancedParamsDiff() {}

    public static List<String> names(MethodNode method, int count) {
        var result = new ArrayList<String>();
        var args = Type.getArgumentTypes(method.desc);
        int slot = (method.access & ACC_STATIC) == 0 ? 1 : 0;
        for (int i = 0; i < count; i++) {
            String name = method.parameters != null && method.parameters.size() > i ? method.parameters.get(i).name : null;
            if (name == null && method.localVariables != null) for (var v : method.localVariables) {
                if (v.index == slot && v.desc.equals(args[i].getDescriptor()) && v.start.getPrevious() == null) {
                    name = v.name;
                    break;
                }
            }
            result.add(name == null || name.matches("(arg|p)\\d+") ? "" : name);
            slot += args[i].getSize();
        }
        return result;
    }

    /** For each required value return the corresponding available argument, or -1 when removed. */
    public static int[] match(Type[] required, List<String> names, Type[] available, List<String> incoming,
                              BiPredicate<Type, Type> compatible) {
        int[] result = new int[required.length];
        Arrays.fill(result, -1);
        boolean[] used = new boolean[available.length];
        for (int phase = 0; phase < 3; phase++) {
            boolean progress;
            do {
                progress = false;
                for (int i = 0; i < required.length; i++) {
                    if (result[i] >= 0) continue;
                    int candidate = -1;
                    for (int j = 0; j < available.length; j++) {
                        if (used[j] || !matches(phase, required[i], names.get(i), available[j], incoming.get(j), compatible)) continue;
                        if (candidate >= 0) { candidate = -1; break; }
                        candidate = j;
                    }
                    if (candidate < 0) continue;
                    boolean unique = true;
                    for (int k = 0; k < required.length; k++) if (k != i && result[k] < 0 &&
                            matches(phase, required[k], names.get(k), available[candidate], incoming.get(candidate), compatible)) {
                        unique = false;
                        break;
                    }
                    if (unique) {
                        result[i] = candidate;
                        used[candidate] = true;
                        progress = true;
                    }
                }
            } while (progress);
        }
        return result;
    }

    private static boolean matches(int phase, Type required, String name, Type available, String incoming,
                                   BiPredicate<Type, Type> compatible) {
        return switch (phase) {
            case 0 -> !name.isEmpty() && name.equals(incoming) && compatible.test(available, required);
            case 1 -> required.equals(available);
            default -> compatible.test(available, required);
        };
    }
}
