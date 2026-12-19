package net.vulkanmod.integration.mixincompat;

import net.vulkanmod.integration.mixincompat.analysis.MethodQualifier;
import net.vulkanmod.integration.mixincompat.analysis.MethodUpgrader.Upgrade;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;
import org.objectweb.asm.tree.*;
import java.util.*;
import static org.objectweb.asm.Opcodes.*;

/** Adapter MethodUpgrader / ModifyArgsOffsetTransformer (MIT), using an old-signature view. */
final class InvocationUpgrade {
    private static final Type OP = Type.getObjectType("com/llamalad7/mixinextras/injector/wrapoperation/Operation");
    private static final Type ARGS = Type.getObjectType("org/spongepowered/asm/mixin/injection/invoke/arg/Args");
    private static final Type OBJECT = Type.getType(Object.class);
    private static final Type HELPERS = Type.getType(InvocationAdapters.class);
    private static final Type INDICES = Type.getType("[I");

    private static void positions(GeneratorAdapter gen, List<Integer> indices) {
        gen.push(indices.size());
        gen.newArray(Type.INT_TYPE);
        for (int i = 0; i < indices.size(); i++) {
            gen.dup();
            gen.push(i);
            gen.push(indices.get(i));
            gen.arrayStore(Type.INT_TYPE);
        }
    }

    static boolean install(ClassNode owner, MethodNode handler, Upgrade plan, String call, boolean wrap) {
        var code = new MethodNode();
        if (!wrap) {
            Type[] params = Type.getArgumentTypes(handler.desc);
            if (params.length == 0 || !ARGS.equals(params[0]) || !handler.desc.endsWith(")V")) return false;
            var gen = new GeneratorAdapter(code, handler.access, handler.name, handler.desc);
            gen.loadArg(0);
            positions(gen, plan.forward());
            gen.invokeStatic(HELPERS, new Method("arguments", ARGS, new Type[]{ARGS, INDICES}));
            gen.storeArg(0);
            handler.instructions.insert(code.instructions);
            handler.maxStack = Math.max(handler.maxStack, 5);
            return true;
        }

        var before = MethodQualifier.parse(call);
        var expected = new ArrayList<Type>();
        var updated = new ArrayList<Type>();
        var mapping = new ArrayList<Integer>();
        if (plan.instance()) {
            expected.add(Type.getObjectType(before.owner()));
            updated.addAll(expected);
            mapping.add(0);
        }
        for (int i : plan.forward()) mapping.add(i + expected.size());
        expected.addAll(List.of(Type.getArgumentTypes(before.descriptor())));
        expected.add(OP);
        if (!expected.equals(List.of(Type.getArgumentTypes(handler.desc))) ||
                !Type.getReturnType(handler.desc).equals(Type.getReturnType(before.descriptor()))) return false;
        updated.addAll(plan.arguments());
        updated.add(OP);
        var slots = new ArrayList<Integer>();
        int slot = (handler.access & ACC_STATIC) == 0 ? 1 : 0;
        for (var type : updated) {
            slots.add(slot);
            slot += type.getSize();
        }
        var forward = new ArrayList<>(mapping.stream().map(slots::get).toList());
        int last = updated.size() - 1;
        forward.add(slots.get(last));
        if (!ParameterBridge.install(owner, handler, updated, forward)) return false;

        // Adapt the Operation before forwarding. The old handler can call it repeatedly
        // with edited arguments, while inserted arguments keep their actual runtime values.
        var gen = new GeneratorAdapter(code, handler.access, handler.name, handler.desc);
        gen.loadArg(last);
        gen.push(last);
        gen.newArray(OBJECT);
        for (int i = 0; i < last; i++) {
            gen.dup();
            gen.push(i);
            gen.loadArg(i);
            gen.valueOf(updated.get(i));
            gen.arrayStore(OBJECT);
        }
        positions(gen, mapping);
        gen.invokeStatic(HELPERS, new Method("operation", OP, new Type[]{OP, Type.getType(Object[].class), INDICES}));
        gen.storeArg(last);
        handler.instructions.insert(code.instructions);
        handler.maxStack = Math.max(handler.maxStack, 7);
        return true;
    }
}
