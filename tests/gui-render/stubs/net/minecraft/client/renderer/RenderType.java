package net.minecraft.client.renderer;
/** Deliberately identity-keyed, like production RenderType keys. */
public final class RenderType {
    private final String name;
    public RenderType(String name){this.name=name;}
    @Override public String toString(){return name;}
}
