package net.vulkanmod.integration.mixinrepair;

import com.bawnorton.mixinsquared.reflection.MixinInfoExtension;
import com.bawnorton.mixinsquared.reflection.StateExtension;
import com.bawnorton.mixinsquared.reflection.TargetClassContextExtension;
import com.google.gson.JsonObject;
import net.vulkanmod.integration.mixinrepair.analysis.MethodQualifier;
import net.vulkanmod.integration.mixinrepair.analysis.Hierarchy;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.transformer.ClassInfo;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;
import org.spongepowered.asm.service.MixinService;
import org.spongepowered.asm.util.Annotations;

import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;
import static org.objectweb.asm.Opcodes.*;

/** Class-level migration inspired by Adapter FieldTypeUsageTransformer and RedirectAccessor (MIT). */
final class MemberMappings {
    private static final String ACCESSOR = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
    private static final String INVOKER = "Lorg/spongepowered/asm/mixin/gen/Invoker;";
    private record Key(String owner, String name, String desc) {}
    private record Member(String name, String desc) {}
    private final Map<Key, Member> redirects = new HashMap<>();
    private final Map<String, String> types = new HashMap<>();
    private final Map<String, Optional<ClassNode>> headers = new java.util.concurrent.ConcurrentHashMap<>();
    private final ImpactIndex impact;
    private final StructureMappings structures;
    private final TypeAdapters adapters;
    private final SoftMethodParamsPatch parameters;
    private final MixinExclusions exclusions;
    private final Supplier<List<MixinExclusions.Source>> sources;

    MemberMappings(JsonObject config, MixinExclusions exclusions, Supplier<List<MixinExclusions.Source>> sources) {
        this(config, exclusions, sources, new ImpactIndex(List.of(), config));
    }

    MemberMappings(JsonObject config, MixinExclusions exclusions, Supplier<List<MixinExclusions.Source>> sources,
                   ImpactIndex impact) {
        this.impact = impact;
        this.exclusions = exclusions;
        this.sources = sources;
        structures = new StructureMappings(config);
        adapters = new TypeAdapters(config);
        parameters = new SoftMethodParamsPatch(config, adapters);
        if (config.has("global_types")) config.getAsJsonObject("global_types").entrySet().forEach(e -> {
            var from = fieldType(e.getKey());
            var to = fieldType(e.getValue().getAsString());
            if (from.equals(to)) throw new IllegalArgumentException("Redundant global type " + from);
            adapters.resolve(from, to);
            adapters.resolve(to, from);
            types.put(from.getDescriptor(), to.getDescriptor());
        });
        if (config.has("member_mappings")) for (var entry : config.getAsJsonArray("member_mappings")) {
            var rule = entry.getAsJsonObject();
            String owner = rule.get("target_class").getAsString().replace('.', '/');
            var from = parse(rule.get("from").getAsString());
            var to = parse(rule.get("to").getAsString());
            if (owner.isBlank() || from.equals(to) || from.desc.startsWith("(") != to.desc.startsWith("(") ||
                    redirects.putIfAbsent(new Key(owner, from.name, from.desc), to) != null)
                throw new IllegalArgumentException("Invalid or duplicate member " + entry);
            if (from.desc.startsWith("(")) {
                Type[] a = Type.getArgumentTypes(from.desc), b = Type.getArgumentTypes(to.desc);
                if (a.length != b.length) throw new IllegalArgumentException("Invoker arity " + entry);
                for (int i = 0; i < a.length; i++) adapters.resolve(a[i], b[i]);
                adapters.resolve(Type.getReturnType(to.desc), Type.getReturnType(from.desc));
            } else {
                adapters.resolve(Type.getType(from.desc), Type.getType(to.desc));
                adapters.resolve(Type.getType(to.desc), Type.getType(from.desc));
            }
        }
    }

    private static Type fieldType(String desc) {
        if (desc.equals("V") || !MethodQualifier.validDescriptor("()" + desc))
            throw new IllegalArgumentException("Invalid field type " + desc);
        return Type.getType(desc);
    }

    private static Member parse(String selector) {
        int split = selector.indexOf(':');
        if (split > 0 && selector.substring(0, split).matches("[\\w$]+"))
            return new Member(selector.substring(0, split), fieldType(selector.substring(split + 1)).getDescriptor());
        var call = MethodQualifier.parse("Lowner;" + selector);
        if (call == null) throw new IllegalArgumentException("Invalid member " + selector);
        return new Member(call.name(), call.descriptor());
    }

    /** @param beforeChange runs before the target is modified or a baseline-dependent injection point is installed. */
    void apply(ITargetClassContext context, List<Runnable> restore, Runnable beforeChange) {
        var target = context.getClassNode();
        Map<String, Optional<ClassNode>> owners = new HashMap<>();
        owners.put(target.name, Optional.of(target));
        TargetClassContextExtension.tryAs(context, ext -> ext.getMixins().forEach(info -> {
            boolean split = structures.matches(info.getClassName(), target.name);
            if ((!split && info.getTargetClasses().size() != 1) || exclusions.excludes(info.getClassName(), sources)) return;
            MixinInfoExtension.tryAs(info, view -> {
                var mixin = info.getClassNode(0);
                var bridges = new ArrayList<MethodNode>();
                var descriptors = new HashMap<ClassInfo.Method, String>();
                boolean changed = split;
                if (split && !structures.apply(info.getClassName(), target.name, mixin)) return;
                if (!redirects.isEmpty() || !types.isEmpty() || parameters.hasShadows() || anonymous(target)) {
                    var result = transform(target, mixin, owners, bridges, view::remapClassName);
                    if (result == Migration.REJECTED) return;
                    changed |= result == Migration.CHANGED;
                }
                for (var method : mixin.methods) if (method.visibleAnnotations != null)
                    for (var annotation : method.visibleAnnotations) {
                        if (!ImpactScope.accepts(impact, target.name, annotation, view::remapClassName)) continue;
                        String previous = method.desc;
                        if (parameters.apply(target, mixin, method, annotation, view::remapClassName)) {
                            changed = true;
                            if (!previous.equals(method.desc)) {
                                var cache = ClassInfo.fromCache(mixin.name);
                                if (cache == null || cache.findMethod(method, ClassInfo.INCLUDE_ALL) != null) return;
                                var entry = cache.findMethod(method.name, previous, ClassInfo.INCLUDE_ALL);
                                if (entry == null) return;
                                descriptors.put(entry, method.desc);
                            }
                        }
                        boolean point = InstanceofRepair.prepare(method, annotation);
                        point |= ExtraInjectors.prepare(target, method, annotation, view::remapClassName, (name, desc) -> {
                            var entry = redirects.get(new Key(target.name, name, desc));
                            return entry != null && desc.equals(entry.desc) ? entry.name : null;
                        });
                        if (point) beforeChange.run();
                        changed |= point;
                    }
                if (!changed) return;
                if (!bridges.isEmpty()) beforeChange.run();
                var original = split || !descriptors.isEmpty() ? info.getClassNode(0) : null;
                StateExtension.tryAs(view.getState(), state -> {
                    descriptors.forEach((entry, desc) -> {
                        String previous = entry.getDesc();
                        restore.add(() -> entry.remapTo(previous));
                        entry.remapTo(desc);
                    });
                    if (original != null) restore.add(() -> state.setClassNode(original));
                    state.setClassNode(mixin);
                    target.methods.addAll(bridges);
                });
            });
        }));
    }

    private static Optional<ClassNode> readOwner(String name) {
        try (var stream = MixinService.getService().getResourceAsStream(name + ".class")) {
            if (stream == null) return Optional.empty();
            var owner = new ClassNode();
            new ClassReader(stream).accept(owner, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return Optional.of(owner);
        } catch (IOException | RuntimeException ignored) {
            return Optional.empty();
        }
    }

    private String migrate(String desc) {
        if (!desc.startsWith("(")) return types.getOrDefault(desc, desc);
        Type[] args = Type.getArgumentTypes(desc);
        for (int i = 0; i < args.length; i++) args[i] = Type.getType(migrate(args[i].getDescriptor()));
        return Type.getMethodDescriptor(Type.getType(migrate(Type.getReturnType(desc).getDescriptor())), args);
    }

    private static boolean anonymous(ClassNode owner) {
        return owner.name.matches(".*\\$[0-9]+") || owner.innerClasses.stream()
                .anyMatch(i -> owner.name.equals(i.name) && i.innerName == null);
    }

    private Hierarchy hierarchy() {
        return new Hierarchy(name -> headers.computeIfAbsent(name, MemberMappings::readOwner).orElse(null));
    }

    private Member resolve(ClassNode owner, String name, String desc, boolean isStatic, boolean write, boolean external) {
        var next = redirects.get(new Key(owner.name, name, desc));
        if (next == null) {
            String migrated = migrate(desc);
            if (desc.equals(migrated)) return null;
            if (hierarchy().resolve(owner, name, desc) != null) return null;
            next = new Member(name, migrated);
        }
        var declaration = hierarchy().resolve(owner, next.name, next.desc);
        if (declaration == null) return null;
        int access = declaration.access();
        if (!declaration.owner().equals(owner.name) && (access & (ACC_PUBLIC | ACC_PROTECTED)) == 0) return null;
        if (write && (access & ACC_FINAL) != 0) return null;
        if (((access & ACC_STATIC) != 0) != isStatic || external && (access & ACC_PUBLIC) == 0) return null;
        return next;
    }

    private enum Migration { UNCHANGED, CHANGED, REJECTED }

    private Migration transform(ClassNode target, ClassNode mixin, Map<String, Optional<ClassNode>> owners,
                              List<MethodNode> bridges, java.util.function.UnaryOperator<String> mapper) {
        var shadows = new HashMap<Member, Member>();
        for (var f : mixin.fields) {
            var shadow = Annotations.getVisible(f, org.spongepowered.asm.mixin.Shadow.class);
            if (shadow == null) continue;
            var next = resolve(target, f.name, f.desc, (f.access & ACC_STATIC) != 0, false, false);
            if (next == null && anonymous(target) && !redirects.containsKey(new Key(target.name, f.name, f.desc)) &&
                    target.fields.stream().noneMatch(candidate -> candidate.name.equals(f.name)) &&
                    mixin.fields.stream().filter(other -> other.desc.equals(f.desc) &&
                            Annotations.getVisible(other, org.spongepowered.asm.mixin.Shadow.class) != null).count() == 1) {
                var matches = target.fields.stream().filter(candidate -> candidate.desc.equals(f.desc) &&
                        ((candidate.access ^ f.access) & ACC_STATIC) == 0).toList();
                if (matches.size() == 1) next = new Member(matches.get(0).name, f.desc);
            }
            if (next == null) continue;
            if (Annotations.getVisible(f, org.spongepowered.asm.mixin.Mutable.class) != null) return Migration.REJECTED;
            shadows.put(new Member(f.name, f.desc), next);
        }
        boolean changed = !shadows.isEmpty();
        for (var method : List.copyOf(mixin.methods)) {
            var shadow = Annotations.getVisible(method, org.spongepowered.asm.mixin.Shadow.class);
            if (shadow == null) continue;
            String prefix = Annotations.getValue(shadow, "prefix", "shadow$");
            String name = method.name.startsWith(prefix) ? method.name.substring(prefix.length()) : method.name;
            if (Annotations.getValue(shadow, "remap", Boolean.TRUE)) {
                var mapped = MethodQualifier.parse("L" + target.name + ";" + mapper.apply(name + method.desc));
                if (mapped != null && mapped.descriptor().equals(method.desc)) name = mapped.name();
            }
            boolean stat = (method.access & ACC_STATIC) != 0;
            var rule = parameters.shadow(target.name, name + method.desc);
            var next = rule == null ? resolve(target, name, method.desc, stat, false, false)
                    : new Member(rule.to().name(), rule.to().descriptor());
            if (next == null) continue;
            if (!redirectShadow(target, mixin, method, next, rule, bridges)) return Migration.REJECTED;
            changed = true;
        }
        for (var m : mixin.methods) {
            if (m.visibleAnnotations != null) for (var annotation : m.visibleAnnotations)
                if (ACCESSOR.equals(annotation.desc) || INVOKER.equals(annotation.desc))
                    changed |= accessor(target, m, annotation, bridges);
            for (var n : m.instructions.toArray()) {
                // A field handle also captures the old ABI. Leave the whole mixin unchanged
                // if removing its shadow would strand a handle in a bootstrap argument.
                if (!shadows.isEmpty() && (n instanceof LdcInsnNode ldc && usesShadow(ldc.cst, mixin.name, shadows)
                        || n instanceof InvokeDynamicInsnNode indy && Arrays.stream(indy.bsmArgs)
                                .anyMatch(arg -> usesShadow(arg, mixin.name, shadows)))) return Migration.REJECTED;
                if (!(n instanceof FieldInsnNode f)) continue;
                boolean write = f.getOpcode() == PUTFIELD || f.getOpcode() == PUTSTATIC;
                boolean stat = f.getOpcode() == GETSTATIC || f.getOpcode() == PUTSTATIC;
                boolean self = f.owner.equals(mixin.name);
                String owner = self ? target.name : f.owner;
                var shadow = self ? shadows.get(new Member(f.name, f.desc)) : null;
                if (self && shadow == null) continue;
                if (!self && !redirects.containsKey(new Key(owner, f.name, f.desc)) && !types.containsKey(f.desc)) continue;
                var node = owners.computeIfAbsent(owner, MemberMappings::readOwner).orElse(null);
                var next = self ? shadow : node == null ? null : resolve(node, f.name, f.desc, stat, write, node != target);
                if (self && write) {
                    var declaration = hierarchy().resolve(target, next.name, next.desc);
                    if (declaration == null || (declaration.access() & ACC_FINAL) != 0) return Migration.REJECTED;
                }
                if (next == null) {
                    if (self) return Migration.REJECTED;
                    continue;
                }
                if (!f.desc.equals(next.desc)) {
                    Type old = Type.getType(f.desc), replacement = Type.getType(next.desc);
                    var code = new MethodNode();
                    var gen = new GeneratorAdapter(code, ACC_STATIC, "convert", "()V");
                    if (write) {
                        adapters.resolve(old, replacement).emit(gen);
                        m.instructions.insertBefore(f, code.instructions);
                    } else {
                        adapters.resolve(replacement, old).emit(gen);
                        m.instructions.insert(f, code.instructions);
                    }
                    m.maxStack += 2;
                }
                f.owner = owner;
                f.name = next.name;
                f.desc = next.desc;
                changed = true;
            }
        }
        mixin.fields.removeIf(f -> shadows.containsKey(new Member(f.name, f.desc)));
        return changed ? Migration.CHANGED : Migration.UNCHANGED;
    }

    private boolean redirectShadow(ClassNode target, ClassNode mixin, MethodNode shadow, Member next,
                                   SoftMethodParamsPatch.Rule rule, List<MethodNode> bridges) {
        boolean stat = (shadow.access & ACC_STATIC) != 0;
        var declaration = hierarchy().resolve(target, next.name, next.desc);
        if (declaration == null || (target.access & ACC_INTERFACE) != 0 ||
                ((declaration.access() & ACC_STATIC) != 0) != stat ||
                !target.name.equals(declaration.owner()) && (declaration.access() & (ACC_PUBLIC | ACC_PROTECTED)) == 0)
            return false;
        String name = "vulkanmod$shadow$" + (target.methods.size() + bridges.size());
        if (target.methods.stream().anyMatch(m -> m.name.equals(name))) return false;
        var bridge = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC | (stat ? ACC_STATIC : 0), name, shadow.desc, null, null);
        var gen = new GeneratorAdapter(bridge, bridge.access, name, bridge.desc);
        if (!stat) gen.loadThis();
        var before = Type.getArgumentTypes(shadow.desc);
        var after = Type.getArgumentTypes(next.desc);
        try {
            if (rule == null) {
                for (int i = 0; i < after.length; i++) {
                    gen.loadArg(i);
                    adapters.resolve(before[i], after[i]).emit(gen);
                }
            } else {
                var dest = target.methods.stream().filter(m -> m.name.equals(next.name) && m.desc.equals(next.desc))
                        .findFirst().orElse(null);
                var plan = new ParameterTransform(adapters);
                plan.plan(before, shadow, after, dest, rule.mapping(), i -> false);
                plan.emit(gen);
            }
            int opcode = stat ? INVOKESTATIC : (declaration.access() & ACC_PRIVATE) != 0 ? INVOKESPECIAL : INVOKEVIRTUAL;
            bridge.visitMethodInsn(opcode, target.name, next.name, next.desc, false);
            adapters.resolve(Type.getReturnType(next.desc), Type.getReturnType(shadow.desc)).emit(gen);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        gen.returnValue();
        bridge.maxLocals = Type.getArgumentsAndReturnSizes(shadow.desc) >> 2;
        bridge.maxStack = 4 + (Type.getArgumentsAndReturnSizes(next.desc) >> 2);
        var remapper = new org.objectweb.asm.commons.Remapper() {
            @Override public Object mapValue(Object value) {
                if (value instanceof Handle h && h.getOwner().equals(mixin.name) && h.getName().equals(shadow.name)
                        && h.getDesc().equals(shadow.desc))
                    return new Handle(stat ? H_INVOKESTATIC : H_INVOKEVIRTUAL, target.name, name, shadow.desc, false);
                return super.mapValue(value);
            }
        };
        mixin.methods.remove(shadow);
        for (var method : mixin.methods) for (var insn : method.instructions) {
            if (insn instanceof MethodInsnNode m && m.owner.equals(mixin.name) && m.name.equals(shadow.name)
                    && m.desc.equals(shadow.desc)) {
                m.owner = target.name;
                m.name = name;
                m.itf = false;
                m.setOpcode(stat ? INVOKESTATIC : INVOKESPECIAL);
            } else if (insn instanceof InvokeDynamicInsnNode indy) {
                indy.bsm = (Handle) remapper.mapValue(indy.bsm);
                indy.bsmArgs = indy.bsmArgs.clone();
                for (int i = 0; i < indy.bsmArgs.length; i++) indy.bsmArgs[i] = remapper.mapValue(indy.bsmArgs[i]);
            } else if (insn instanceof LdcInsnNode ldc) ldc.cst = remapper.mapValue(ldc.cst);
        }
        bridges.add(bridge);
        return true;
    }

    private static boolean usesShadow(Object arg, String owner, Map<Member, Member> shadows) {
        if (arg instanceof Handle handle) return handle.getOwner().equals(owner) &&
                shadows.containsKey(new Member(handle.getName(), handle.getDesc()));
        if (arg instanceof ConstantDynamic constant)
            for (int i = 0; i < constant.getBootstrapMethodArgumentCount(); i++)
                if (usesShadow(constant.getBootstrapMethodArgument(i), owner, shadows)) return true;
        return false;
    }

    private boolean accessor(ClassNode owner, MethodNode method, AnnotationNode annotation, List<MethodNode> bridges) {
        boolean invoke = INVOKER.equals(annotation.desc);
        boolean stat = (method.access & ACC_STATIC) != 0;
        var params = Type.getArgumentTypes(method.desc);
        var result = Type.getReturnType(method.desc);
        boolean write = !invoke && result == Type.VOID_TYPE;
        if (!invoke && params.length != (write ? 1 : 0)) return false;
        String name = Annotations.getValue(annotation, "value", "");
        if (name.isEmpty()) {
            String[] prefixes = invoke ? new String[]{"call", "invoke"} : write ? new String[]{"set"} : new String[]{"get", "is"};
            for (String prefix : prefixes) if (method.name.startsWith(prefix) && method.name.length() > prefix.length()) {
                String tail = method.name.substring(prefix.length());
                if (!Character.isUpperCase(tail.charAt(0))) return false;
                name = tail.length() > 1 && tail.equals(tail.toUpperCase(Locale.ROOT)) ? tail :
                        Character.toLowerCase(tail.charAt(0)) + tail.substring(1);
                break;
            }
        }
        String desc = invoke ? method.desc : (write ? params[0] : result).getDescriptor();
        var next = resolve(owner, name, desc, stat, write, false);
        if (next == null) return false;
        String destination = next.name;
        var declaration = hierarchy().resolve(owner, next.name, next.desc);
        if (!next.desc.equals(desc) || !declaration.owner().equals(owner.name)) {
            if ((owner.access & ACC_INTERFACE) != 0) return false;
            destination = "vulkanmod$member$" + (owner.methods.size() + bridges.size());
            for (var existing : owner.methods) if (existing.name.equals(destination)) return false;
            var bridge = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC | (stat ? ACC_STATIC : 0),
                    destination, method.desc, null, null);
            var gen = new GeneratorAdapter(bridge, bridge.access, bridge.name, bridge.desc);
            if (!stat) gen.loadThis();
            if (invoke) {
                var args = Type.getArgumentTypes(next.desc);
                for (int i = 0; i < args.length; i++) {
                    gen.loadArg(i);
                    adapters.resolve(params[i], args[i]).emit(gen);
                }
                int opcode = stat ? INVOKESTATIC : INVOKEVIRTUAL;
                for (var m : owner.methods) if (!stat && m.name.equals(next.name) && m.desc.equals(next.desc)
                        && (m.access & ACC_PRIVATE) != 0) opcode = INVOKESPECIAL;
                bridge.visitMethodInsn(opcode, owner.name, next.name, next.desc, false);
                adapters.resolve(Type.getReturnType(next.desc), result).emit(gen);
            } else {
                Type field = Type.getType(next.desc);
                if (write) {
                    gen.loadArg(0);
                    adapters.resolve(params[0], field).emit(gen);
                }
                bridge.visitFieldInsn(write ? stat ? PUTSTATIC : PUTFIELD : stat ? GETSTATIC : GETFIELD,
                        owner.name, next.name, next.desc);
                if (!write) adapters.resolve(field, result).emit(gen);
            }
            gen.returnValue();
            bridge.maxLocals = Type.getArgumentsAndReturnSizes(method.desc) >> 2;
            bridge.maxStack = 4 + (invoke ? Type.getArgumentsAndReturnSizes(next.desc) >> 2 : 0);
            bridges.add(bridge);
            annotation.desc = INVOKER;
        }
        Annotations.setValue(annotation, "value", destination);
        Annotations.setValue(annotation, "remap", false);
        return true;
    }
}
