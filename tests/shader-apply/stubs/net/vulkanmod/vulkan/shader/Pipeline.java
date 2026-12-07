package net.vulkanmod.vulkan.shader;
import java.util.*;
import java.util.function.*;
import net.vulkanmod.vulkan.shader.descriptor.*;
public class Pipeline {
 public final String name; private final List<ImageDescriptor> images;
 public Pipeline(String name,ImageDescriptor... images){this.name=name;this.images=List.of(images);}
 public List<ImageDescriptor> getImageDescriptors(){return images;}
 public static class Builder {
  public Builder(com.mojang.blaze3d.vertex.VertexFormat format,String name){}
  public void setUniforms(List<UBO> ubo,Object samplers){}
  public void compileShaders(String n,String v,String f){throw new UnsupportedOperationException("Native shader compilation outside fixture");}
  public GraphicsPipeline createGraphicsPipeline(){throw new UnsupportedOperationException();}
  public void setUniformSupplierGetter(Function<net.vulkanmod.vulkan.shader.layout.Uniform.Info,Supplier<net.vulkanmod.vulkan.util.MappedBuffer>> getter){}
  public void parseBindings(com.google.gson.JsonObject json){}
 }
}
