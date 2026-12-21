package net.vulkanmod.integration.mixinrepair;

import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;
import java.util.function.Function;

/**
 * Matching a third-party injector against the changes VulkanMod made to its target method. Shared by the
 * adjust-time manual replay (StaticMixinAdjuster), the live injection points (RepairPoints) and RedirectMappings.
 */
final class ChangeMatch {
    private static final String CALLBACK = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo";

    private ChangeMatch() {}

    /** The single answer every comma-separated selector agrees on, or null. */
    static <T> T consistent(String selectors, Function<String, T> resolve) {
        T result = null;
        for (String selector : selectors.split(",", -1)) {
            T candidate = resolve.apply(selector);
            if (candidate == null || result != null && !result.equals(candidate)) return null;
            result = candidate;
        }
        return result;
    }

    static boolean callbackShape(MethodNode handler, String descriptor) {
        String suffix = CALLBACK + (descriptor.endsWith(")V") ? ";)V" : "Returnable;)V");
        String fullHandler = descriptor.substring(0, descriptor.indexOf(')')) + suffix;
        return (handler.access & Opcodes.ACC_STATIC) == 0 &&
                (handler.desc.equals(fullHandler) || handler.desc.equals("(" + suffix));
    }

    static Integer movedOrdinal(List<DynamicPatches.Change> changes, String call, int ordinal, Handler kind,
                                MethodNode handler) {
        for (var change : changes)
            if (change.kind() == DynamicPatches.Kind.ORDINAL && change.target().equals(call) &&
                    change.ordinal() == ordinal && kind.accepts(handler, change)) return change.newOrdinal();
        return null;
    }

    enum Handler {
        CALLBACK_INJECT, ARGUMENT, STATIC_WRAP, INSTANCE_WRAP;

        boolean accepts(MethodNode handler, DynamicPatches.Change change) {
            if (this == CALLBACK_INJECT)
                return callbackShape(handler, change.method().substring(change.method().indexOf('(')));
            if (change.kind() != DynamicPatches.Kind.ORDINAL) return false;
            return switch (change.opcode()) {
                case Opcodes.INVOKESTATIC -> this != INSTANCE_WRAP;
                case Opcodes.INVOKEVIRTUAL, Opcodes.INVOKEINTERFACE -> this != STATIC_WRAP;
                default -> false;
            };
        }
    }
}
