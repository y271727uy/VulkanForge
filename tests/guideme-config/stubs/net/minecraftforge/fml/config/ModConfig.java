package net.minecraftforge.fml.config;
public final class ModConfig {
    public enum Type { CLIENT,COMMON,SERVER }
    private final String id; private final Type type; private final Object spec;
    public ModConfig(String id,Type type,Object spec) {this.id=id;this.type=type;this.spec=spec;}
    public String getModId() {return id;}
    public Type getType() {return type;}
    @SuppressWarnings("unchecked") public <T> T getSpec() {return (T)spec;}
}
