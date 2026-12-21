package net.vulkanmod.integration.mixinrepair;

import com.google.gson.*;
import net.vulkanmod.integration.mixinrepair.analysis.MethodQualifier;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.util.Annotations;
import java.util.*;
import java.util.function.UnaryOperator;
import static org.objectweb.asm.Opcodes.*;

/** Adapt the target-argument prefix of @Inject without moving the handler's original local variables. */
final class SoftMethodParamsPatch {
    record Key(String owner, String method) {}
    record Rule(MethodQualifier to, JsonArray mapping) {}
    private final Map<Key, Rule> injections = new HashMap<>();
    private final Map<Key, Rule> calls = new HashMap<>();
    private final TypeAdapters adapters;

    SoftMethodParamsPatch(JsonObject config, TypeAdapters adapters) {
        this.adapters = adapters;
        if (!config.has("parameter_mappings")) return;
        for (var item : config.getAsJsonArray("parameter_mappings")) {
            var json = item.getAsJsonObject();
            String owner = json.get("target_class").getAsString().replace('.', '/');
            String from = json.get("from").getAsString();
            var old = MethodQualifier.parse("L" + owner + ";" + from);
            var to = MethodQualifier.parse("L" + owner + ";" + json.get("to").getAsString());
            boolean call = switch (json.get("kind").getAsString()) {
                case "shadow" -> true;
                case "inject" -> false;
                default -> throw new IllegalArgumentException("Unknown parameter mapping " + item);
            };
            var mapping = json.getAsJsonArray("arguments");
            if (old == null || to == null || old.equals(to) && mapping == null ||
                    !call && !Type.getReturnType(old.descriptor()).equals(Type.getReturnType(to.descriptor())) ||
                    mapping != null && mapping.size() != Type.getArgumentTypes(call ? to.descriptor() : old.descriptor()).length ||
                    (call ? calls : injections).putIfAbsent(new Key(owner, from), new Rule(to, mapping)) != null)
                throw new IllegalArgumentException("Invalid parameter mapping " + item);
            if (call) adapters.resolve(Type.getReturnType(to.descriptor()), Type.getReturnType(old.descriptor()));
            new ParameterTransform(adapters).validate(mapping,
                    Type.getArgumentTypes(call ? old.descriptor() : to.descriptor()),
                    Type.getArgumentTypes(call ? to.descriptor() : old.descriptor()), !call);
        }
    }

    Rule shadow(String owner, String method) { return calls.get(new Key(owner, method)); }
    boolean hasShadows() { return !calls.isEmpty(); }

    boolean apply(ClassNode target, ClassNode mixin, MethodNode handler, AnnotationNode annotation, UnaryOperator<String> mapper) {
        if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;") ||
                (handler.access & (ACC_PRIVATE | ACC_ABSTRACT | ACC_NATIVE)) != ACC_PRIVATE ||
                handler.visibleParameterAnnotations != null || handler.invisibleParameterAnnotations != null ||
                handler.visibleTypeAnnotations != null || handler.invisibleTypeAnnotations != null ||
                Annotations.getValue(annotation, "target") != null) return false;
        List<String> methods = Annotations.getValue(annotation, "method", true);
        if (methods.size() != 1) return false;
        String selector = methods.get(0);
        if (Annotations.getValue(annotation, "remap", Boolean.TRUE)) selector = mapper.apply(selector);
        String prefix = "L" + target.name + ";";
        if (selector.startsWith(prefix)) selector = selector.substring(prefix.length());
        var rule = injections.get(new Key(target.name, selector));
        var old = MethodQualifier.parse(prefix + selector);
        if (old == null) return false;
        // No guessing across different names, return types or competing overloads.
        boolean automatic = rule == null;
        if (automatic) {
            for (var m : target.methods) {
                if (!m.name.equals(old.name())) continue;
                if (m.desc.equals(old.descriptor())) return false;
                if (((handler.access ^ m.access) & ACC_STATIC) != 0 ||
                        !Type.getReturnType(m.desc).equals(Type.getReturnType(old.descriptor()))) continue;
                if (rule != null) return false;
                rule = new Rule(new MethodQualifier(target.name, m.name, m.desc), null);
            }
            if (rule == null) return false;
        }
        String next = rule.to.name() + rule.to.descriptor();
        var destination = target.methods.stream().filter(m -> next.equals(m.name + m.desc)).findFirst().orElse(null);
        if (destination == null || ((destination.access ^ handler.access) & ACC_STATIC) != 0) return false;
        var args = Type.getArgumentTypes(handler.desc);
        var before = Type.getArgumentTypes(old.descriptor());
        var after = Type.getArgumentTypes(destination.desc);
        String callback = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo" +
                (Type.getReturnType(destination.desc) == Type.VOID_TYPE ? "" : "Returnable");
        var ci = Type.getObjectType(callback);
        if (automatic && (before.length == 0 || args.length == 1)) return false;
        if (args.length == 1 && args[0].equals(ci)) {
            Annotations.setValue(annotation, "method", new ArrayList<>(List.of(next)));
            return true;
        }
        if (args.length != before.length + 1 || !args[before.length].equals(ci) ||
                !Arrays.equals(before, Arrays.copyOf(args, before.length))) return false;
        int base = (handler.access & ACC_STATIC) == 0 ? 1 : 0;
        int[] slots = new int[args.length];
        int end = base;
        for (int i = 0; i < args.length; i++) { slots[i] = end; end += args[i].getSize(); }
        var plan = new ParameterTransform(adapters);
        try {
            plan.plan(after, destination, before, handler, rule.mapping, i -> !automatic && unused(handler, slots[i]));
        } catch (IllegalArgumentException e) {
            return false;
        }
        Type[] updated = Arrays.copyOf(after, after.length + 1);
        updated[after.length] = ci;
        String desc = Type.getMethodDescriptor(Type.VOID_TYPE, updated);
        int locals = (Type.getArgumentsAndReturnSizes(desc) >> 2) - 1 + base;
        if (locals > 255 || !handler.desc.equals(desc) && referenced(mixin, handler)) return false;
        // Read all new arguments before overwriting even one slot. This also handles long/double swaps.
        var code = new MethodNode();
        var gen = new GeneratorAdapter(code, handler.access, handler.name, desc);
        plan.emit(gen);
        gen.loadArg(after.length);
        for (int i = args.length - 1; i >= 0; i--)
            code.visitVarInsn(args[i].getOpcode(ISTORE), slots[i]);
        expandFrames(mixin.name, handler);
        handler.instructions.insert(code.instructions);
        handler.desc = desc;
        handler.parameters = null;
        handler.signature = null;
        handler.maxStack = Math.max(handler.maxStack, end + 2);
        handler.maxLocals = Math.max(handler.maxLocals, locals);
        Annotations.setValue(annotation, "method", new ArrayList<>(List.of(next)));
        return true;
    }

    // Direct and bootstrap references would still call the old handler ABI.
    private static boolean referenced(ClassNode mixin, MethodNode handler) {
        class References extends org.objectweb.asm.commons.Remapper {
            boolean found;
            @Override public String mapMethodName(String owner, String name, String desc) {
                if (mixin.name.equals(owner) && handler.name.equals(name) && handler.desc.equals(desc)) found = true;
                return name;
            }
        }
        var refs = new References();
        for (var method : mixin.methods) for (var n : method.instructions) {
            if (n instanceof MethodInsnNode call) refs.mapMethodName(call.owner, call.name, call.desc);
            if (n instanceof LdcInsnNode ldc) refs.mapValue(ldc.cst);
            if (n instanceof InvokeDynamicInsnNode indy) {
                refs.mapValue(indy.bsm);
                for (var value : indy.bsmArgs) refs.mapValue(value);
            }
            if (refs.found) return true;
        }
        return false;
    }

    // Compressed SAME/APPEND frames are relative to the old descriptor's initial locals.
    private static void expandFrames(String owner, MethodNode handler) {
        for (var insn : handler.instructions) if (insn instanceof FrameNode frame && frame.type != F_NEW) {
            var writer = new ClassWriter(0);
            writer.visit(V17, ACC_PUBLIC, owner, null, "java/lang/Object", null);
            handler.accept(writer);
            var copy = new ClassNode();
            new ClassReader(writer.toByteArray()).accept(copy, ClassReader.EXPAND_FRAMES);
            var body = copy.methods.get(0);
            handler.instructions = body.instructions;
            handler.tryCatchBlocks = body.tryCatchBlocks;
            handler.localVariables = body.localVariables;
            handler.visibleLocalVariableAnnotations = body.visibleLocalVariableAnnotations;
            handler.invisibleLocalVariableAnnotations = body.invisibleLocalVariableAnnotations;
            break;
        }
    }

    private static boolean unused(MethodNode handler, int slot) {
        for (var n : handler.instructions) {
            if (n instanceof VarInsnNode v && v.var == slot || n instanceof IincInsnNode inc && inc.var == slot) return false;
        }
        return true;
    }
}
