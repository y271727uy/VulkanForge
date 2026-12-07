package net.vulkanmod.integration.guideme;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ConfigTracker;
import net.minecraftforge.fml.config.ModConfig;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/** Only GuideME's audited getter callsites use this bridge. No global Forge get() behavior changes. */
public final class GuideMeConfigBridge {
    private static final AtomicLong READS = new AtomicLong(), DEFAULT_READS = new AtomicLong(), LOADED_READS = new AtomicLong();
    private GuideMeConfigBridge() { }

    public static Object read(ForgeConfigSpec.BooleanValue value) {
        Objects.requireNonNull(value, "GuideME config value");
        ForgeConfigSpec owner = null;
        for (ModConfig config : ConfigTracker.INSTANCE.fileMap().values()) {
            if (!"guideme".equals(config.getModId()) || config.getType() != ModConfig.Type.CLIENT) continue;
            if (!(config.getSpec() instanceof ForgeConfigSpec spec))
                throw new IllegalStateException("GuideME CLIENT config uses an unsupported spec");
            if (owner != null && owner != spec)
                throw new IllegalStateException("GuideME has multiple CLIENT specs; refusing ambiguous config read");
            owner = spec;
        }
        if (owner == null) throw new IllegalStateException("GuideME CLIENT config has not been registered");
        Object result;
        if (owner.isLoaded()) {
            result = value.get();
            LOADED_READS.incrementAndGet();
        } else {
            result = value.getDefault();
            DEFAULT_READS.incrementAndGet();
        }
        READS.incrementAndGet();
        return result;
    }

    public static Map<String, Long> diagnostics() {
        return Map.of("reads", READS.get(), "defaultReads", DEFAULT_READS.get(), "loadedReads", LOADED_READS.get());
    }
}
