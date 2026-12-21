package probe;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.platform.container.ContainerHandleVirtual;
import org.spongepowered.asm.launch.platform.container.IContainerHandle;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.*;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.*;

/** Minimal service for a standalone JVM. Never put on the game classpath. */
@SuppressWarnings({"unchecked", "deprecation"})
public final class TestService extends MixinServiceAbstract implements IClassProvider, IClassBytecodeProvider, IGlobalPropertyService {
    public static class Plugin implements org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin {
        public void onLoad(String pkg) {}
        public String getRefMapperConfig() { return null; }
        public boolean shouldApplyMixin(String target, String mixin) { return true; }
        public void acceptTargets(Set<String> mine, Set<String> others) {}
        public List<String> getMixins() {
            var generated = net.vulkanmod.integration.mixinrepair.MixinCompat.companions(this);
            if (generated.size() > 1) throw new AssertionError("missing or duplicate target registered");
            return generated;
        }
        public void preApply(String target, ClassNode node, String name, org.spongepowered.asm.mixin.extensibility.IMixinInfo info) {
            if (!name.startsWith("net.vulkanmod.mixin.testhost.generated.Split_") || !target.endsWith("$Fresh")
                    || info.getTargetClasses().size() != 1 || !info.getConfig().getName().equals("live-companion.mixins.json"))
                throw new AssertionError("Unexpected companion " + name + " -> " + target);
            try {
                var getter = info.getConfig().getClass().getDeclaredMethod("getReferenceMapper");
                getter.setAccessible(true);
                var mapper = (org.spongepowered.asm.mixin.refmap.IReferenceMapper) getter.invoke(info.getConfig());
                if (!"alternate()I".equals(mapper.remapWithContext("alternate", name, "legacyValue()I"))
                        || !"mapped()I".equals(mapper.remap(info.getClassRef(), "legacyValue()I"))
                        || !"renamed()I".equals(mapper.remap(info.getClassRef(), "renamed()I"))
                        || !"hostValue()I".equals(mapper.remap("net/vulkanmod/mixin/testhost/Existing", "legacyValue()I"))
                        || !"unknown()V".equals(mapper.remap(name, "unknown()V")))
                    throw new AssertionError("companion refmap isolation");
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
        public void postApply(String target, ClassNode node, String name, org.spongepowered.asm.mixin.extensibility.IMixinInfo info) {}
    }
    private record Key(String name) implements IPropertyKey {}
    private static final Map<IPropertyKey, Object> PROPERTIES = new HashMap<>();

    public String getName() { return "VulkanForge test"; }
    public boolean isValid() { return true; }
    public IClassProvider getClassProvider() { return this; }
    public IClassBytecodeProvider getBytecodeProvider() { return this; }
    public ITransformerProvider getTransformerProvider() { return null; }
    public IClassTracker getClassTracker() { return null; }
    public IMixinAuditTrail getAuditTrail() { return null; }
    public Collection<String> getPlatformAgents() { return List.of(); }
    public IContainerHandle getPrimaryContainer() { return new ContainerHandleVirtual("test"); }
    public InputStream getResourceAsStream(String path) { return getClass().getClassLoader().getResourceAsStream(path); }
    public URL[] getClassPath() { return new URL[0]; }
    public Class<?> findClass(String name) throws ClassNotFoundException { return findClass(name, false); }
    public Class<?> findClass(String name, boolean init) throws ClassNotFoundException {
        return Class.forName(name, init, getClass().getClassLoader());
    }
    public Class<?> findAgentClass(String name, boolean init) throws ClassNotFoundException { return findClass(name, init); }
    public ClassNode getClassNode(String name) throws ClassNotFoundException, IOException { return getClassNode(name, false); }
    public ClassNode getClassNode(String name, boolean transform) throws ClassNotFoundException, IOException {
        try (var in = getResourceAsStream(name.replace('.', '/') + ".class")) {
            if (in == null) throw new ClassNotFoundException(name);
            var node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }
    public IPropertyKey resolveKey(String name) { return new Key(name); }
    public <T> T getProperty(IPropertyKey key) { return (T) PROPERTIES.get(key); }
    public void setProperty(IPropertyKey key, Object value) { PROPERTIES.put(key, value); }
    public <T> T getProperty(IPropertyKey key, T missing) { return (T) PROPERTIES.getOrDefault(key, missing); }
    public String getPropertyString(IPropertyKey key, String missing) { return (String) PROPERTIES.getOrDefault(key, missing); }
    public IMixinTransformer transformer() { return getInternal(IMixinTransformerFactory.class).createTransformer(); }
}
