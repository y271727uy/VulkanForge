package net.vulkanmod.integration.mixinrepair;

import net.vulkanmod.integration.mixinrepair.analysis.LocalVariablePatch;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.injection.struct.InjectionPointData;
import org.spongepowered.asm.util.Annotations;

import java.util.function.Supplier;

/** VM_LOCAL: a @ModifyVariable whose ordinal or index moved because VulkanMod changed the target's locals. */
final class LocalRepair {
    private static final Logger LOG = LogManager.getLogger("VulkanModMixinCompat");
    private static final String MODIFY_VARIABLE = "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;";

    private LocalRepair() {}

    static void resolve(InjectionPointData data, ClassNode target, Supplier<ClassNode> baseline) {
        var parent = data.getParent();
        if (parent == null || !MODIFY_VARIABLE.equals(parent.desc)) return;
        String method = data.get("vmMethod", "");
        int ordinal = Annotations.getValue(parent, "ordinal", -1);
        int index = Annotations.getValue(parent, "index", -1);
        if ((ordinal >= 0) == (index >= 0)) return;
        String key = ordinal >= 0 ? "ordinal" : "index";
        var change = ChangeMatch.consistent(method, m -> LocalVariablePatch.compare(baseline.get(), target, m,
                data.getMethodReturnType().getDescriptor(), ordinal >= 0, Math.max(ordinal, index)));
        if (change == null) return;
        Annotations.setValue(parent, key, change.after());
        LOG.info("VULKANMOD_MIXIN_REPAIR mode=live owner={} method={} mixin={} {}={}",
                target.name, method, data.getMixin().getClassRef(), key, change);
        CompatReport.event(target, data, "REPAIR local method=" + method + " " + key + "=" + change);
    }
}
