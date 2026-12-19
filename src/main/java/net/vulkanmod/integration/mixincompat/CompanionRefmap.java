package net.vulkanmod.integration.mixincompat;

import org.spongepowered.asm.mixin.refmap.IReferenceMapper;

import java.util.Map;
import java.util.Set;

/** Route only generated class references. Keep the source mapper (including Forge's runtime wrapper) intact. */
final class CompanionRefmap implements IReferenceMapper {
    record Origin(String owner, IReferenceMapper mapper, Set<String> runtimeMethods) {
        boolean explicit(String reference) {
            return reference != null && runtimeMethods.contains(reference);
        }
    }

    private final IReferenceMapper host;
    private final Map<String, Origin> origins;

    CompanionRefmap(IReferenceMapper host, Map<String, Origin> origins) {
        this.host = host;
        this.origins = Map.copyOf(origins);
    }

    private Origin origin(String owner) {
        return owner == null ? null : origins.get(owner.replace('.', '/'));
    }

    @Override public String remap(String owner, String reference) {
        var source = origin(owner);
        if (source == null) return host.remap(owner, reference);
        if (source.explicit(reference)) return reference;
        return source.mapper.remap(source.owner, reference);
    }

    @Override public String remapWithContext(String context, String owner, String reference) {
        var source = origin(owner);
        if (source == null) return host.remapWithContext(context, owner, reference);
        if (source.explicit(reference)) return reference;
        return source.mapper.remapWithContext(context, source.owner, reference);
    }

    // The host sets its context on every lookup. The source config owns its own context.
    @Override public void setContext(String context) { host.setContext(context); }
    @Override public String getContext() { return host.getContext(); }
    @Override public String getResourceName() { return host.getResourceName(); }
    @Override public String getStatus() { return host.getStatus(); }
    @Override public boolean isDefault() {
        return host.isDefault() && origins.values().stream().allMatch(o -> o.mapper.isDefault());
    }
}
