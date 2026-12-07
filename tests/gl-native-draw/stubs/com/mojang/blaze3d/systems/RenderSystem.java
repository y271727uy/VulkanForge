package com.mojang.blaze3d.systems;
public final class RenderSystem {
    public static int assertions;
    public static void assertOnRenderThread(){assertions++;}
}
