package net.vulkanmod.integration.mixincompat;

import com.bawnorton.mixinsquared.adjuster.tools.AdjustableAnnotationNode;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableModifyArgNode;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableWrapOperationNode;
import net.vulkanmod.integration.mixincompat.analysis.MethodQualifier;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Both call opcodes must be declared. A method descriptor alone cannot identify a receiver. */
record InvocationShape(MethodQualifier source, MethodQualifier destination, String opcode) {
    private static final Type OPERATION = Type.getObjectType("com/llamalad7/mixinextras/injector/wrapoperation/Operation");

    InvocationShape {
        if (source == null || destination == null || !source.descriptor().equals(destination.descriptor()) ||
                !Set.of("INVOKESTATIC", "INVOKEVIRTUAL", "INVOKEINTERFACE").contains(opcode)) {
            throw new IllegalArgumentException("Incompatible invocation descriptors or opcode");
        }
    }

    boolean accepts(AdjustableAnnotationNode node, MethodNode handler) {
        Type[] args = Type.getArgumentTypes(source.descriptor());
        Type[] params = Type.getArgumentTypes(handler.desc);
        Type result = Type.getReturnType(handler.desc);
        if (node instanceof AdjustableModifyArgNode modify) {
            int index = modify.getIndex();
            if (index == -1) {
                for (int i = 0; i < args.length; i++) {
                    if (!args[i].equals(result)) continue;
                    if (index != -1) return false;
                    index = i;
                }
            }
            return index >= 0 && index < args.length && result.equals(args[index]) &&
                    ((params.length == 1 && params[0].equals(result)) || Arrays.equals(params, args));
        }
        if (!(node instanceof AdjustableWrapOperationNode) ||
                !result.equals(Type.getReturnType(source.descriptor()))) return false;
        var expected = new ArrayList<Type>();
        if (!opcode.equals("INVOKESTATIC")) {
            if (!source.owner().equals(destination.owner())) return false;
            expected.add(Type.getObjectType(source.owner()));
        }
        expected.addAll(List.of(args));
        expected.add(OPERATION);
        return expected.equals(List.of(params));
    }
}
