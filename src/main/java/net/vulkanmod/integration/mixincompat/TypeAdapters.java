package net.vulkanmod.integration.mixincompat;

import com.google.gson.JsonObject;
import net.vulkanmod.integration.mixincompat.analysis.MethodQualifier;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;

import java.util.HashMap;
import java.util.Map;

/** Directional bytecode adapters, based on Sinytra Adapter's TypeAdapter (MIT). */
final class TypeAdapters {
    interface Conversion { void emit(GeneratorAdapter gen); }
    private record Pair(Type from, Type to) {}
    private final Map<Pair, Conversion> registered = new HashMap<>();

    TypeAdapters(JsonObject config) {
        if (!config.has("type_adapters")) return;
        for (var item : config.getAsJsonArray("type_adapters")) {
            var call = MethodQualifier.parse(item.getAsString());
            if (call == null) throw new IllegalArgumentException("Invalid type adapter " + item);
            var args = Type.getArgumentTypes(call.descriptor());
            var result = Type.getReturnType(call.descriptor());
            if (args.length != 1 || result == Type.VOID_TYPE || args[0].equals(result) ||
                    registered.putIfAbsent(new Pair(args[0], result), gen -> gen.invokeStatic(
                            Type.getObjectType(call.owner()), new Method(call.name(), call.descriptor()))) != null)
                throw new IllegalArgumentException("Invalid or duplicate unary static type adapter " + item);
        }
    }

    Conversion resolve(Type from, Type to) {
        if (from.equals(to)) return gen -> {};
        var adapter = registered.get(new Pair(from, to));
        if (adapter != null) return adapter;
        if (box(from).equals(to)) return gen -> gen.valueOf(from);
        if (box(to).equals(from)) return gen -> gen.unbox(to);
        // Only conversions preserving every value are implicit.
        String destinations = switch (from.getSort()) {
            case Type.BYTE -> "SIJFD";
            case Type.SHORT, Type.CHAR -> "IJFD";
            case Type.INT -> "JD";
            case Type.FLOAT -> "D";
            default -> "";
        };
        if (destinations.contains(to.getDescriptor())) return gen -> gen.cast(from, to);
        throw new IllegalArgumentException("Missing type adapter " + from + " -> " + to);
    }

    private static Type box(Type type) {
        return switch (type.getSort()) {
            case Type.BOOLEAN -> Type.getType(Boolean.class);
            case Type.BYTE -> Type.getType(Byte.class);
            case Type.CHAR -> Type.getType(Character.class);
            case Type.SHORT -> Type.getType(Short.class);
            case Type.INT -> Type.getType(Integer.class);
            case Type.LONG -> Type.getType(Long.class);
            case Type.FLOAT -> Type.getType(Float.class);
            case Type.DOUBLE -> Type.getType(Double.class);
            default -> type;
        };
    }
}
