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
