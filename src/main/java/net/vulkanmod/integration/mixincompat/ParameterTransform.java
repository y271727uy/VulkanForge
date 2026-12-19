package net.vulkanmod.integration.mixincompat;

import com.google.gson.*;
import net.vulkanmod.integration.mixincompat.analysis.*;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;
import org.objectweb.asm.tree.MethodNode;
import java.util.*;

/** Compile argument moves, copies, substitutions and inline values into a single stack load sequence. */
final class ParameterTransform {
    private final TypeAdapters adapters;
    private static final ClassLookup LOOKUP = new ClassLookup();
    private final List<TypeAdapters.Conversion> loads = new ArrayList<>();

    ParameterTransform(TypeAdapters adapters) { this.adapters = adapters; }

    private TypeAdapters.Conversion convert(Type from, Type to) {
        if (from.getSort() == Type.OBJECT && to.getSort() == Type.OBJECT &&
                (to.equals(Type.getType(Object.class)) || LOOKUP.inherits(from.getInternalName(), to.getInternalName())))
            return gen -> {};
        return adapters.resolve(from, to);
    }

    private boolean compatible(Type from, Type to) {
        try { convert(from, to); return true; }
        catch (IllegalArgumentException e) { return false; }
    }

    void validate(JsonArray mapping, Type[] available, Type[] required, boolean allowUnused) {
        if (mapping == null) return;
        if (mapping.size() != required.length) throw new IllegalArgumentException("Parameter arity");
        for (int i = 0; i < mapping.size(); i++) {
            var entry = mapping.get(i);
            if (entry.isJsonObject()) {
                inline(entry.getAsJsonObject(), required[i]);
            } else {
                if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isNumber())
                    throw new IllegalArgumentException("Expected argument index " + entry);
                int index = Integer.parseInt(entry.getAsString());
                if (index == -1 && allowUnused) continue;
                if (index < 0 || index >= available.length) throw new IllegalArgumentException("Invalid argument index " + index);
                convert(available[index], required[i]);
            }
        }
    }

    void plan(Type[] available, MethodNode inputs, Type[] required, MethodNode outputs,
              JsonArray explicit, java.util.function.IntPredicate unused) {
        if (explicit != null && explicit.size() != required.length) throw new IllegalArgumentException("Parameter arity");
        int[] map = explicit == null ? EnhancedParamsDiff.match(required,
                outputs == null ? Collections.nCopies(required.length, "") : EnhancedParamsDiff.names(outputs, required.length),
                available, EnhancedParamsDiff.names(inputs, available.length), this::compatible) : null;
        for (int i = 0; i < required.length; i++) {
            var type = required[i];
            if (explicit != null && explicit.get(i).isJsonObject()) {
                loads.add(inline(explicit.get(i).getAsJsonObject(), type));
                continue;
            }
            int index = explicit == null ? map[i] : Integer.parseInt(explicit.get(i).getAsString());
            if (index == -1 && unused.test(i)) {
                loads.add(constant(JsonNull.INSTANCE, type, true));
                continue;
            }
            if (index < 0 || index >= available.length) throw new IllegalArgumentException("Unresolved parameter " + i);
            var conversion = convert(available[index], type);
            loads.add(gen -> { gen.loadArg(index); conversion.emit(gen); });
        }
    }

    private TypeAdapters.Conversion inline(JsonObject value, Type type) {
        if (value.size() == 1 && value.has("constant")) return constant(value.get("constant"), type, false);
        if (value.size() == 1 && value.has("factory")) {
            var call = MethodQualifier.parse(value.get("factory").getAsString());
            if (call != null && call.descriptor().startsWith("()")) {
                var result = convert(Type.getReturnType(call.descriptor()), type);
                return gen -> {
                    gen.invokeStatic(Type.getObjectType(call.owner()), new Method(call.name(), call.descriptor()));
                    result.emit(gen);
                };
            }
        }
        throw new IllegalArgumentException("Invalid inline parameter " + value);
    }

    private static TypeAdapters.Conversion constant(JsonElement value, Type type, boolean unused) {
        if (value.isJsonNull() && type.getSort() >= Type.ARRAY) return gen -> gen.visitInsn(org.objectweb.asm.Opcodes.ACONST_NULL);
        if (unused) value = type.equals(Type.BOOLEAN_TYPE) ? new JsonPrimitive(false) : new JsonPrimitive(0);
        if (!value.isJsonPrimitive()) throw new IllegalArgumentException("Invalid constant");
        var v = value.getAsJsonPrimitive();
        return switch (type.getSort()) {
            case Type.BOOLEAN -> {
                if (!v.isBoolean()) throw new IllegalArgumentException("Expected boolean");
                boolean b = v.getAsBoolean();
                yield gen -> gen.push(b);
            }
            case Type.CHAR, Type.BYTE, Type.SHORT, Type.INT -> {
                int n = Integer.parseInt(v.getAsString());
                if (type.equals(Type.CHAR_TYPE) && (char)n != n || type.equals(Type.BYTE_TYPE) && (byte)n != n ||
                        type.equals(Type.SHORT_TYPE) && (short)n != n) throw new IllegalArgumentException("Constant out of range");
                yield gen -> gen.push(n);
            }
            case Type.LONG -> { long n = Long.parseLong(v.getAsString()); yield gen -> gen.push(n); }
            case Type.FLOAT -> { float n = v.getAsFloat(); yield gen -> gen.push(n); }
            case Type.DOUBLE -> { double n = v.getAsDouble(); yield gen -> gen.push(n); }
            default -> {
                if (!type.equals(Type.getType(String.class)) || !v.isString()) throw new IllegalArgumentException("Expected String");
                yield gen -> gen.push(v.getAsString());
            }
        };
    }

    void emit(GeneratorAdapter gen) { loads.forEach(load -> load.emit(gen)); }
}
