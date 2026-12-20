package net.vulkanmod.integration.mixincompat;

import com.google.gson.JsonObject;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.refmap.IReferenceMapper;
import org.spongepowered.asm.mixin.extensibility.*;
import org.spongepowered.asm.mixin.transformer.Config;
import org.spongepowered.asm.service.*;
import org.spongepowered.asm.util.Annotations;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;
import static org.objectweb.asm.Opcodes.*;

/** Mixin 0.8.5 calls the plugin after prepare and before validating companion mixins. */
final class GeneratedMixins {
    private record Rule(String source, String target, Set<String> methods, Map<String, String> selectors) {}
    private final List<Rule> rules = new ArrayList<>();
    private final MixinExclusions exclusions;
    private final Supplier<List<MixinExclusions.Source>> sources;

    GeneratedMixins(JsonObject config, MixinExclusions exclusions, Supplier<List<MixinExclusions.Source>> sources) {
        this.exclusions = exclusions;
        this.sources = sources;
        if (!config.has("generated_mixins")) return;
        var pairs = new HashSet<String>();
        for (var entry : config.getAsJsonArray("generated_mixins")) {
            var json = entry.getAsJsonObject();
            String source = json.get("mixin").getAsString().replace('/', '.');
            String target = json.get("target_class").getAsString().replace('/', '.');
            var methods = new LinkedHashSet<String>();
            for (var item : json.getAsJsonArray("include_methods")) {
                String method = item.getAsString();
                if (method.startsWith("<") || method.indexOf('(') < 1 || !methods.add(method))
                    throw new IllegalArgumentException("Invalid generated method " + method);
            }
            // The impact index always contains generated_mixins owners. Do not query it here: it must not be
            // built before the plugin's onLoad has finished.
            if (!target.matches("[\\w$]+(\\.[\\w$]+)+") ||
                    methods.isEmpty() || !pairs.add(source + ":" + target))
                throw new IllegalArgumentException("Invalid generated mixin " + entry);
            var selectors = new HashMap<String, String>();
            if (json.has("target_methods")) json.getAsJsonObject("target_methods").entrySet().forEach(e -> {
                String to = e.getValue().getAsString();
                if (to.indexOf('(') < 1 || to.startsWith("<"))
                    throw new IllegalArgumentException("Invalid destination method " + to);
                selectors.put(e.getKey(), to);
            });
            rules.add(new Rule(source, target, methods, selectors));
        }
    }

    private static Object field(Object instance, String name) throws ReflectiveOperationException {
        var field = (instance == null ? Config.class : instance.getClass()).getDeclaredField(name);
        field.setAccessible(true);
        return field.get(instance);
    }

    List<String> register(IMixinConfigPlugin plugin) {
        if (rules.isEmpty()) return List.of();
        var log = LogManager.getLogger("VulkanModMixinCompat");
        try {
            // Inspect only already selected configs. Never initialise an absent mod's config.
            var configs = (Map<?, ?>) field(null, "allConfigs");
            IMixinConfig host = null;
            Map<String, IMixinInfo> active = new HashMap<>();
            for (Object value : configs.values()) {
                var config = ((Config) value).getConfig();
                // allConfigs also contains parent and other-phase configs without a PluginHandle.
                if (field(config, "plugin") == null) continue;
                if (config.getPlugin() == plugin) host = config;
                for (Object item : (List<?>) field(config, "mixins")) {
                    var info = (IMixinInfo) item;
                    active.put(info.getClassName(), info);
                }
            }
            if (host == null) throw new IllegalStateException("Companion config not selected");
            var serviceField = host.getClass().getDeclaredField("service");
            serviceField.setAccessible(true);
            var service = (IMixinService) serviceField.get(host);
            var mapperField = host.getClass().getDeclaredField("refMapper");
            mapperField.setAccessible(true);
            var hostMapper = (IReferenceMapper) mapperField.get(host);
            var getMapper = host.getClass().getDeclaredMethod("getReferenceMapper");
            getMapper.setAccessible(true);
            var origins = new HashMap<String, CompanionRefmap.Origin>();
            var generated = new LinkedHashMap<String, byte[]>();
            String prefix = host.getMixinPackage();
            if (!prefix.endsWith(".")) prefix += ".";
            var names = new ArrayList<String>();
            for (Rule rule : rules) {
                var source = active.get(rule.source);
                if (source == null || exclusions.excludes(rule.source, sources) ||
                        source.getTargetClasses().stream().anyMatch(t -> t.replace('/', '.').equals(rule.target))) continue;
                try {
                    var tracker = service.getClassTracker();
                    if (tracker != null && tracker.isClassLoaded(rule.target)) continue;
                    var target = service.getBytecodeProvider().getClassNode(rule.target, false);
                    if (!target.name.equals(rule.target.replace('.', '/')) || (target.access & ACC_INTERFACE) != 0) continue;
                    String relative = "generated.Split_" + UUID.nameUUIDFromBytes(
                            (rule.source + ":" + rule.target).getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
                    String name = prefix + relative;
                    for (String selector : rule.selectors.values())
                        if (target.methods.stream().noneMatch(m -> selector.equals(m.name + m.desc)))
                            throw new IllegalArgumentException("Missing target method " + selector);
                    byte[] bytes = generate(source, rule, name.replace('.', '/'));
                    // Use MixinConfig's getter so DISABLE_REFMAP and the source environment are honoured.
                    var mapper = (IReferenceMapper) getMapper.invoke(source.getConfig());
                    origins.put(name.replace('.', '/'), new CompanionRefmap.Origin(
                            source.getClassRef(), mapper, Set.copyOf(rule.selectors.values())));
                    generated.put(name, bytes);
                    names.add(relative);
                } catch (ReflectiveOperationException | IOException | RuntimeException e) {
                    log.warn("Skipping generated mixin {} -> {}", rule.source, rule.target, e);
                }
            }
            if (!generated.isEmpty()) {
                var provider = overlay(service, Map.copyOf(generated));
                mapperField.set(host, new CompanionRefmap(hostMapper, origins));
                try {
                    serviceField.set(host, provider);
                } catch (IllegalAccessException | RuntimeException e) {
                    mapperField.set(host, hostMapper);
                    throw e;
                }
            }
            return names;
        } catch (ReflectiveOperationException | RuntimeException e) {
            log.warn("Generated Mixin registration unavailable", e);
            return List.of();
        }
    }

    // Delegate every other lookup to the original service. No global service or classloader mutation.
    private static IMixinService overlay(IMixinService service, Map<String, byte[]> classes) {
        var delegate = service.getBytecodeProvider();
        IClassBytecodeProvider provider = new IClassBytecodeProvider() {
            public ClassNode getClassNode(String name) throws IOException, ClassNotFoundException {
                return getClassNode(name, true);
            }
            public ClassNode getClassNode(String name, boolean transform) throws IOException, ClassNotFoundException {
                byte[] bytes = classes.get(name.replace('/', '.'));
                if (bytes == null) return delegate.getClassNode(name, transform);
                var node = new ClassNode();
                new ClassReader(bytes).accept(node, 0);
                return node;
            }
        };
        return (IMixinService) Proxy.newProxyInstance(IMixinService.class.getClassLoader(),
                new Class<?>[]{IMixinService.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getBytecodeProvider")) return provider;
                    try {
                        return method.invoke(service, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    private static byte[] generate(IMixinInfo source, Rule rule, String name) {
        var node = source.getClassNode(0);
        if (!"java/lang/Object".equals(node.superName) || !node.interfaces.isEmpty() ||
                node.nestHostClass != null || node.nestMembers != null || node.outerClass != null ||
                (node.access & ACC_INTERFACE) != 0)
            throw new IllegalArgumentException("Unsupported mixin hierarchy");
        // Walk method handles as well as ordinary instructions, including lambda bootstrap arguments.
        var methods = new HashMap<String, MethodNode>();
        for (var m : node.methods) methods.put(m.name + m.desc, m);
        var pending = new ArrayDeque<>(rule.methods);
        var retained = new HashSet<String>();
        var fields = new HashSet<String>();
        var references = new Remapper() {
            @Override public String mapMethodName(String owner, String method, String desc) {
                if (owner.equals(node.name)) pending.add(method + desc);
                return method;
            }
            @Override public String mapFieldName(String owner, String field, String desc) {
                if (owner.equals(node.name)) fields.add(field + ":" + desc);
                return field;
            }
        };
        while (!pending.isEmpty()) {
            String key = pending.remove();
            if (!retained.add(key)) continue;
            var method = methods.get(key);
            if (method == null || key.startsWith("<")) throw new IllegalArgumentException("Unresolved " + key);
            method.accept(new MethodRemapper(new MethodNode(), references));
        }
        node.methods.removeIf(m -> !retained.contains(m.name + m.desc));
        node.fields.removeIf(f -> !fields.remove(f.name + ":" + f.desc));
        if (!fields.isEmpty()) throw new IllegalArgumentException("Missing fields " + fields);
        for (var f : node.fields) if (Annotations.getVisible(f, org.spongepowered.asm.mixin.Shadow.class) == null
                && f.value == null) throw new IllegalArgumentException("Field needs initialisation " + f.name);
        var unused = new HashSet<>(rule.selectors.keySet());
        for (var method : node.methods) {
            if (method.visibleAnnotations == null || rule.selectors.isEmpty()) continue;
            for (var annotation : method.visibleAnnotations) {
                if (!annotation.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/") &&
                        !annotation.desc.startsWith("Lcom/llamalad7/mixinextras/injector/")) continue;
                List<String> old = Annotations.getValue(annotation, "method", true);
                if (old.isEmpty()) continue;
                var updated = new ArrayList<String>();
                for (String selector : old) {
                    unused.remove(selector);
                    updated.add(rule.selectors.getOrDefault(selector, selector));
                }
                Annotations.setValue(annotation, "method", updated);
            }
        }
        if (!unused.isEmpty()) throw new IllegalArgumentException("Unknown injection selectors " + unused);
        var mixin = Annotations.getInvisible(node, Mixin.class);
        if (mixin == null) throw new IllegalArgumentException("Missing @Mixin");
        mixin.values = null;
        mixin.visit("priority", source.getPriority());
        mixin.visitArray("value").visit(null, Type.getObjectType(rule.target.replace('.', '/')));
        var out = new ClassWriter(0);
        node.accept(new ClassRemapper(out, new SimpleRemapper(node.name, name)));
        return out.toByteArray();
    }
}
