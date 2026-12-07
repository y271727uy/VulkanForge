package net.minecraft.client.renderer;
import java.lang.reflect.Field;
import java.util.*;
import net.vulkanmod.mixin.render.ShaderInstanceM;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
public class ShaderInstance extends ShaderInstanceM {
 public final Map<String,Object> samplers=new HashMap<>(); public final Map<String,com.mojang.blaze3d.shaders.Uniform> uniforms=new HashMap<>(); private final String testName;
 public ShaderInstance(String name,GraphicsPipeline pipeline,String... jsonSamplerOrder){
  testName=name; inject("name",name);inject("blend",new com.mojang.blaze3d.shaders.BlendMode());inject("vulkanmod$pipeline",pipeline);inject("samplerMap",samplers);inject("uniformMap",uniforms);inject("samplerNames",Arrays.asList(jsonSamplerOrder));inject("vertexFormat",new com.mojang.blaze3d.vertex.VertexFormat());
 }
 private void inject(String name,Object value){try{Field f=ShaderInstanceM.class.getDeclaredField(name);f.setAccessible(true);f.set(this,value);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
 public void setSampler(String name,Object value){samplers.put(name,value);}
 public String getName(){return testName;}
}
