package net.minecraft.client;
public class Minecraft {
 private static final Minecraft INSTANCE=new Minecraft(); public final GameRenderer gameRenderer=new GameRenderer();
 public static Minecraft getInstance(){return INSTANCE;}
 public com.mojang.blaze3d.platform.Window getWindow(){return new com.mojang.blaze3d.platform.Window();}
 public static class GameRenderer { public net.minecraft.client.renderer.ShaderInstance getShader(Object s){return null;} public LightTexture lightTexture(){return null;} }
 public static class LightTexture implements net.vulkanmod.mixin.texture.update.LightTextureAccessor { public void turnOnLightLayer(){} public net.minecraft.client.renderer.texture.DynamicTexture vulkanmod$getLightTexture(){return null;} }
}
