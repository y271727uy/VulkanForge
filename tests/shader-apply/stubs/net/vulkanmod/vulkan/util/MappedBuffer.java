package net.vulkanmod.vulkan.util;
public class MappedBuffer {
    public java.nio.ByteBuffer buffer;
    public static MappedBuffer createFromBuffer(java.nio.ByteBuffer b) { MappedBuffer m=new MappedBuffer();m.buffer=b;return m; }
    public void putInt(int offset,int value) { buffer.putInt(offset,value); }
    public void putFloat(int offset,float value) { buffer.putFloat(offset,value); }
    public float getFloat(int offset) { return buffer.getFloat(offset); }
}
