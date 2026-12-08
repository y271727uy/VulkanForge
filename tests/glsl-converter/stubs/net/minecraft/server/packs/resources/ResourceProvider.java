package net.minecraft.server.packs.resources;
import java.io.*; import net.minecraft.resources.ResourceLocation;
@FunctionalInterface public interface ResourceProvider { BufferedReader openAsReader(ResourceLocation file)throws IOException; }
