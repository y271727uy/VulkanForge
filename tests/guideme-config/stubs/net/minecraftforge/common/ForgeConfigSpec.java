package net.minecraftforge.common;
public final class ForgeConfigSpec {
    private boolean loaded;
    public ForgeConfigSpec(boolean loaded) { this.loaded=loaded; }
    public boolean isLoaded() { return loaded; }
    public void setLoaded(boolean value) { loaded=value; }
    public static final class BooleanValue {
        public final ForgeConfigSpec spec;
        public final boolean defaultValue;
        public boolean current;
        public int gets, defaults;
        public RuntimeException getFailure;
        public BooleanValue(ForgeConfigSpec spec,boolean defaultValue) {this.spec=spec;this.defaultValue=defaultValue;this.current=!defaultValue;}
        public Object get() { gets++; if(!spec.isLoaded()) throw new IllegalStateException("Fixture catches forbidden early get");if(getFailure!=null)throw getFailure;return current; }
        public Boolean getDefault() {defaults++;return defaultValue;}
    }
}
