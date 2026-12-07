package com.mojang.blaze3d.systems;
import net.minecraft.client.renderer.ShaderInstance;
public class RenderSystem {
 public static ShaderInstance shader; public static final int[] textures=new int[12];
 public static final org.joml.Matrix4f model=new org.joml.Matrix4f(),projection=new org.joml.Matrix4f(),texture=new org.joml.Matrix4f();
 public static final org.joml.Matrix3f inverse=new org.joml.Matrix3f();
 public static void assertOnRenderThread(){}
 public static ShaderInstance getShader(){return shader;}
 public static int getShaderTexture(int slot){return textures[slot];}
 public static void setShaderTexture(int slot,int id){if(slot>=0&&slot<textures.length)textures[slot]=id;test.shaderapply.Trace.events.add("rsTexture:"+slot+":"+id);}
 public static org.joml.Matrix4f getModelViewMatrix(){return model;}
 public static org.joml.Matrix4f getProjectionMatrix(){return projection;}
 public static org.joml.Matrix4f getTextureMatrix(){return texture;}
 public static org.joml.Matrix3f getInverseViewRotationMatrix(){return inverse;}
 public static float[] getShaderColor(){return new float[]{.1f,.2f,.3f,.4f};}
 public static float getShaderGlintAlpha(){return .6f;}
 public static float getShaderFogStart(){return 2;}
 public static float getShaderFogEnd(){return 30;}
 public static float[] getShaderFogColor(){return new float[]{.3f,.4f,.5f,1};}
 public record FogShape(int index){public int getIndex(){return index;}}
 public static FogShape getShaderFogShape(){return new FogShape(1);}
 public static float getShaderLineWidth(){return 3;}
 public static float getShaderGameTime(){return .7f;}
 public static void setupShaderLights(ShaderInstance shader){if(shader.LIGHT0_DIRECTION!=null)shader.LIGHT0_DIRECTION.set(1f,0f,0f);if(shader.LIGHT1_DIRECTION!=null)shader.LIGHT1_DIRECTION.set(0f,1f,0f);}
}
