package com.mojang.blaze3d.systems;
public final class RenderSystem {
    public static boolean onRenderThread = true;
    public static boolean isOnRenderThread() { return onRenderThread; }
}
