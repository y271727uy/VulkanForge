package net.minecraftforge.fml.config;
import java.util.concurrent.ConcurrentHashMap;
public final class ConfigTracker {
    public static final ConfigTracker INSTANCE=new ConfigTracker();
    private final ConcurrentHashMap<String,ModConfig> files=new ConcurrentHashMap<>();
    public ConcurrentHashMap<String,ModConfig> fileMap() {return files;}
}
