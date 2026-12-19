package net.vulkanmod.glredirect;

import net.vulkanmod.glredirect.MigrationRules.Member;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.*;
import java.util.*;
import static org.objectweb.asm.Opcodes.*;

/** Keep caller stack and method-handle types unchanged by routing adapted calls through local bridges. */
final class ClassMigration {
    private final MigrationRules rules;
    private final ClassNode caller;
    private final Map<Handle, Handle> handles = new HashMap<>();
    private final List<MethodNode> bridges = new ArrayList<>();
    private final Set<String> names = new HashSet<>();

    private ClassMigration(MigrationRules rules, ClassNode caller) {
        this.rules = rules;
        this.caller = caller;
        caller.methods.forEach(m -> names.add(m.name));
    }

    static ClassNode rewrite(MigrationRules rules, ClassNode input) {
        if (rules.relocations.containsKey(input.name) || GlCandidateScanner.mixinAnnotation(input) != null) return input;
        var copy = new ClassNode();
        input.accept(copy);
        var migration = new ClassMigration(rules, copy);
        for (var method : copy.methods) migration.rewrite(method);
        copy.methods.addAll(migration.bridges);
        if (rules.relocations.isEmpty()) return migration.bridges.isEmpty() ? input : copy;
        var result = new ClassNode();
        copy.accept(new ClassRemapper(result, new Remapper() {
            @Override public String map(String name) { return rules.relocations.getOrDefault(name, name); }
        }));
        var keys = new HashSet<String>();
        for (var m : result.methods) if (!keys.add(m.name + m.desc))
            throw new IllegalArgumentException("Method collision after relocation " + m.name);
        keys.clear();
        for (var f : result.fields) if (!keys.add(f.name + ":" + f.desc))
            throw new IllegalArgumentException("Field collision after relocation " + f.name);
        return result;
    }

    private void rewrite(MethodNode method) {
        for (var n : method.instructions.toArray()) {
            Handle original;
            if (n instanceof FieldInsnNode f)
                original = new Handle(switch (f.getOpcode()) {
                    case GETSTATIC -> H_GETSTATIC;
                    case PUTSTATIC -> H_PUTSTATIC;
                    case GETFIELD -> H_GETFIELD;
                    default -> H_PUTFIELD;
                }, f.owner, f.name, f.desc, false);
            else if (n instanceof MethodInsnNode m && m.getOpcode() != INVOKESPECIAL)
                original = new Handle(switch (m.getOpcode()) {
                    case INVOKESTATIC -> H_INVOKESTATIC;
                    case INVOKEINTERFACE -> H_INVOKEINTERFACE;
                    default -> H_INVOKEVIRTUAL;
                }, m.owner, m.name, m.desc, m.itf);
            else {
                if (n instanceof LdcInsnNode ldc) ldc.cst = constant(ldc.cst);
                if (n instanceof InvokeDynamicInsnNode indy) {
                    indy.bsm = adapt(indy.bsm);
                    indy.bsmArgs = indy.bsmArgs.clone();
                    for (int i = 0; i < indy.bsmArgs.length; i++) indy.bsmArgs[i] = constant(indy.bsmArgs[i]);
                }
                continue;
            }
            var changed = adapt(original);
            if (!changed.equals(original)) method.instructions.set(n, new MethodInsnNode(INVOKESTATIC,
                    changed.getOwner(), changed.getName(), changed.getDesc(), changed.isInterface()));
        }
    }

    private Object constant(Object value) {
        if (value instanceof Handle h) return adapt(h);
        if (!(value instanceof ConstantDynamic c)) return value;
        var args = new Object[c.getBootstrapMethodArgumentCount()];
        for (int i = 0; i < args.length; i++) args[i] = constant(c.getBootstrapMethodArgument(i));
        return new ConstantDynamic(c.getName(), c.getDescriptor(), adapt(c.getBootstrapMethod()), args);
    }

    private Handle adapt(Handle h) {
        int tag = h.getTag();
        if (tag == H_INVOKESPECIAL || tag == H_NEWINVOKESPECIAL || h.getOwner().equals(caller.name)) return h;
        var cached = handles.get(h);
        if (cached != null) return cached;
        boolean stat = tag == H_GETSTATIC || tag == H_PUTSTATIC || tag == H_INVOKESTATIC;
        boolean write = tag == H_PUTFIELD || tag == H_PUTSTATIC;
        var next = rules.replacement(new Member(h.getOwner(), h.getName(), h.getDesc()), stat, write, h.isInterface());
        if (next == null) return h;
        boolean field = tag <= H_PUTSTATIC;
        var params = new ArrayList<Type>();
        if (!stat) params.add(Type.getObjectType(h.getOwner()));
        if (write) params.add(Type.getType(h.getDesc()));
        if (!field) params.addAll(List.of(Type.getArgumentTypes(h.getDesc())));
        Type result = field ? write ? Type.VOID_TYPE : Type.getType(h.getDesc()) : Type.getReturnType(h.getDesc());
        String desc = Type.getMethodDescriptor(result, params.toArray(Type[]::new));
        boolean itf = (caller.access & ACC_INTERFACE) != 0;
        if (itf && (caller.version & 0xffff) < V1_8) return h;
        int suffix = bridges.size();
        String name;
        do name = "vulkanmod$adapt$" + suffix++; while (!names.add(name));
        int visibility = itf && (caller.version & 0xffff) < V9 ? ACC_PUBLIC : ACC_PRIVATE;
        var bridge = new MethodNode(visibility | ACC_STATIC | ACC_SYNTHETIC, name, desc, null, null);
        var gen = new GeneratorAdapter(bridge, bridge.access, name, desc);
        if (!stat) gen.loadArg(0);
        int start = stat ? 0 : 1;
        if (field) {
            if (write) {
                gen.loadArg(start);
                rules.convert(gen, params.get(start), Type.getType(next.desc()));
            }
            int opcode = write ? stat ? PUTSTATIC : PUTFIELD : stat ? GETSTATIC : GETFIELD;
            bridge.visitFieldInsn(opcode, next.owner(), next.name(), next.desc());
            if (!write) rules.convert(gen, Type.getType(next.desc()), result);
        } else {
            var args = Type.getArgumentTypes(next.desc());
            if (args.length + start != params.size()) throw new IllegalArgumentException("Incompatible method " + h);
            for (int i = 0; i < args.length; i++) {
                gen.loadArg(start + i);
                rules.convert(gen, params.get(start + i), args[i]);
            }
            bridge.visitMethodInsn(stat ? INVOKESTATIC : h.isInterface() ? INVOKEINTERFACE : INVOKEVIRTUAL,
                    next.owner(), next.name(), next.desc(), h.isInterface());
            rules.convert(gen, Type.getReturnType(next.desc()), result);
        }
        gen.returnValue();
        bridge.maxLocals = (Type.getArgumentsAndReturnSizes(desc) >> 2) - 1;
        bridge.maxStack = 4 + (field ? 0 : Type.getArgumentsAndReturnSizes(next.desc()) >> 2);
        bridges.add(bridge);
        var replacement = new Handle(H_INVOKESTATIC, caller.name, name, desc, itf);
        handles.put(h, replacement);
        return replacement;
    }
}
