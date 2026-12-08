package net.minecraftforge.client;

import java.nio.file.Path;
import net.minecraft.resources.ResourceLocation;

/** Isolated path-contract model only; this is NOT the real Forge runtime helper. */
public final class ForgeHooksClient {
 public static ResourceLocation getShaderImportLocation(String basePath,boolean isRelative,String importPath) {
  ResourceLocation loc=ResourceLocation.tryParse(importPath);
  if(loc==null)throw new IllegalArgumentException("Invalid resource: "+importPath);
  String path=Path.of((isRelative?basePath:"shaders/include/")+loc.getPath()).normalize().toString().replace('\\','/');
  ResourceLocation result=ResourceLocation.tryBuild(loc.getNamespace(),path);
  if(result==null)throw new IllegalArgumentException("Invalid normalized import: "+path);
  return result;
 }
}
