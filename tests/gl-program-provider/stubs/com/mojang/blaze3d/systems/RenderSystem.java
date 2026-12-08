package com.mojang.blaze3d.systems;
/** External render-thread gate only; no GL context. */
public final class RenderSystem {
 public static boolean renderThread=true;
 public static void assertOnRenderThread(){if(!renderThread)throw new IllegalStateException("render thread");}
 public static boolean isOnRenderThread(){return renderThread;}
}
