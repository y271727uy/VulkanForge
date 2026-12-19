package net.vulkanmod.integration.mixincompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.vulkanmod.integration.mixincompat.analysis.MethodQualifier;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import java.util.*;
import static org.objectweb.asm.Opcodes.*;

/** Explicit semantic replacements. Never infer equivalence from similar descriptors. */
final class RedirectMappings {
    private record Selector(String owner, String method, String call) {}
    record Endpoint(MethodQualifier call, int opcode, List<Type> args, Type result) {
        static Endpoint read(JsonObject rule, String key, String opcodeKey) {
            var call = MethodQualifier.parse(rule.get(key).getAsString());
            if (call == null) throw new IllegalArgumentException("Invalid redirect " + key);
            int opcode = switch (rule.get(opcodeKey).getAsString()) {
                case "INVOKESTATIC" -> INVOKESTATIC;
                case "INVOKEVIRTUAL" -> INVOKEVIRTUAL;
                case "INVOKEINTERFACE" -> INVOKEINTERFACE;
                default -> throw new IllegalArgumentException("Unsupported " + opcodeKey);
            };
            var args = new ArrayList<Type>();
            if (opcode != INVOKESTATIC) args.add(Type.getObjectType(call.owner()));
            args.addAll(List.of(Type.getArgumentTypes(call.descriptor())));
            return new Endpoint(call, opcode, List.copyOf(args), Type.getReturnType(call.descriptor()));
        }
    }
    record Input(int index, TypeAdapters.Conversion conversion) {}
    record Plan(String bridge, Endpoint old, Endpoint next, List<Input> inbound, List<Input> outbound,
                TypeAdapters.Conversion toOld, TypeAdapters.Conversion toNew) {}

    private final Map<Selector, Plan> rules = new HashMap<>();

    RedirectMappings(JsonObject config) {
        var defaults = new TypeAdapters(config);
        if (!config.has("redirect_mappings")) return;
        for (var item : config.getAsJsonArray("redirect_mappings")) {
            var rule = item.getAsJsonObject();
            var adapters = rule.has("type_adapters") ? new TypeAdapters(rule) : defaults;
            var old = Endpoint.read(rule, "invoke", "invoke_opcode");
            var next = Endpoint.read(rule, "replace_invoke", "replacement_opcode");
            String bridge = rule.has("bridge_method") ? rule.get("bridge_method").getAsString() : null;
            if (bridge != null && !bridge.startsWith("vulkanmod$"))
                throw new IllegalArgumentException("Invalid redirect bridge " + bridge);
            var plan = new Plan(bridge, old, next,
                    inputs(rule.getAsJsonArray("old_from_new"), next, old, adapters, false),
                    inputs(rule.getAsJsonArray("new_from_old"), old, next, adapters, true),
                    adapters.resolve(next.result, old.result), adapters.resolve(old.result, next.result));
            String owner = rule.get("target_class").getAsString().replace('.', '/');
            if (owner.isBlank() || rule.getAsJsonArray("methods").size() == 0)
                throw new IllegalArgumentException("Redirect needs an owner and methods");
            for (var entry : rule.getAsJsonArray("methods")) {
                String method = entry.getAsString();
                int start = method.indexOf('(');
                if (start <= 0 || !MethodQualifier.validDescriptor(method.substring(start)) ||
                        bridge != null && (bridge.indexOf('(') < 0 || !bridge.substring(bridge.indexOf('(')).equals(method.substring(start))) ||
                        rules.putIfAbsent(new Selector(owner, method, old.call.toString()), plan) != null)
                    throw new IllegalArgumentException("Invalid or duplicate redirect selector " + method);
            }
        }
    }

    private static List<Input> inputs(JsonArray map, Endpoint from, Endpoint to, TypeAdapters adapters, boolean preserve) {
        if (map == null || map.size() != to.args.size()) throw new IllegalArgumentException("Wrong arity for " + to.call);
        var values = new ArrayList<Input>();
        for (var entry : map) {
            int index = entry.getAsBigDecimal().intValueExact();
            if (index >= from.args.size() || index < (preserve ? -1 : 0))
                throw new IllegalArgumentException("Invalid operand index for " + to.call);
            values.add(new Input(index, index < 0 ? gen -> {} :
                    adapters.resolve(from.args.get(index), to.args.get(values.size()))));
        }
        return List.copyOf(values);
    }

    Plan match(ClassNode owner, String selectors, String original, RedirectSites sites) {
        if (rules.isEmpty() || selectors.isEmpty()) return null;
        return StaticMixinAdjuster.consistent(selectors, selector -> {
            String prefix = "L" + owner.name + ";";
            if (selector.startsWith(prefix)) selector = selector.substring(prefix.length());
            MethodNode method = null;
            for (var m : owner.methods) if (selector.equals(m.name) || selector.equals(m.name + m.desc)) {
                if (method != null) return null;
                method = m;
            }
            if (method == null) return null;
            var plan = rules.get(new Selector(owner.name, method.name + method.desc, original));
            if (plan == null || sites.calls().get(0).getOpcode() != plan.old.opcode) return null;
            if (plan.bridge != null) {
                var bridge = owner.methods.stream().filter(m -> plan.bridge.equals(m.name + m.desc)).toList();
                if (bridge.size() != 1 || ((method.access ^ bridge.get(0).access) & ACC_STATIC) != 0) return null;
                method = bridge.get(0);
            }
            int matches = 0;
            for (var n : method.instructions) if (n instanceof MethodInsnNode call) {
                var key = new MethodQualifier(call.owner, call.name, call.desc);
                if (key.equals(plan.old.call)) return null;
                if (key.equals(plan.next.call)) {
                    if (call.getOpcode() != plan.next.opcode) return null;
                    matches++;
                }
            }
            return matches == 1 ? plan : null;
        });
    }
}
