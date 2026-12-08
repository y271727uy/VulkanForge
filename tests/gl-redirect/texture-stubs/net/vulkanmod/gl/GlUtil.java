package net.vulkanmod.gl;import java.nio.ByteBuffer;public final class GlUtil{
 public static int getGlFormat(int v){return 0x8058;}public static int vulkanFormat(int f,int t){return 37;}public static int getFormatSize(int f,int t){return 4;}
 public static ByteBuffer RGBtoRGBA_buffer(ByteBuffer b){throw new AssertionError("legacy conversion not exercised");}public static ByteBuffer BGRAtoRGBA_buffer(ByteBuffer b){throw new AssertionError("legacy conversion not exercised");}}

