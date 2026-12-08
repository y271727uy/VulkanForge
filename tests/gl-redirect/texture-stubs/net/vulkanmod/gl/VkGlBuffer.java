package net.vulkanmod.gl;import java.nio.ByteBuffer;public final class VkGlBuffer{
 public ByteBuffer data;public boolean mapped;public static VkGlBuffer pack,unpack;
 public static VkGlBuffer getPixelPackBufferBound(){return pack;}public static VkGlBuffer getPixelUnpackBufferBound(){return unpack;}
 public boolean isMapped(){return mapped;}public int byteSize(){return data.remaining();}public ByteBuffer getData(){return data;}void written(){}}

