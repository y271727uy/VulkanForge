package com.mojang.blaze3d.systems;
import net.vulkanmod.vulkan.VRenderSystem;
import org.joml.Vector3f;
/** Formal RenderSystem contract: setter updates Java color AND Vulkan mapped color. */
public final class RenderSystem {
    private static final Thread OWNER=Thread.currentThread();
    private static final float[] COLOR={1,1,1,1};
    private static final int[] TEXTURES=new int[12];
    public static int colorWrites;
    public static void assertOnRenderThread(){if(Thread.currentThread()!=OWNER)throw new IllegalStateException("wrong render thread");}
    public static float[] getShaderColor(){assertOnRenderThread();return COLOR;}
    public static void setShaderColor(float r,float g,float b,float a){
        assertOnRenderThread();colorWrites++;COLOR[0]=r;COLOR[1]=g;COLOR[2]=b;COLOR[3]=a;
        VRenderSystem.setShaderColor(r,g,b,a);
    }
    public static int getShaderTexture(int slot){return TEXTURES[slot];}
    public static void setShaderTexture(int slot,int id){TEXTURES[slot]=id;}
    public static void setShaderLights(Vector3f first,Vector3f second){
        VRenderSystem.lightDirection0.set(first.x(),first.y(),first.z());
        VRenderSystem.lightDirection1.set(second.x(),second.y(),second.z());
    }
}
