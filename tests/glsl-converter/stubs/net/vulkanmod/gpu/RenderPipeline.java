package net.vulkanmod.gpu;
import java.util.List; import net.minecraft.resources.ResourceLocation;
public record RenderPipeline(ResourceLocation vertexShader,ResourceLocation fragmentShader,ResourceLocation location,Format vertexFormat){public record Format(List<String> elementAttributeNames){public List<String> getElementAttributeNames(){return elementAttributeNames;}}}
