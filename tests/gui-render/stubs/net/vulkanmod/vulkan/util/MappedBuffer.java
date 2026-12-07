package net.vulkanmod.vulkan.util;
public final class MappedBuffer {
    private final float[] values=new float[4];
    public float getFloat(int byteOffset){return values[byteOffset/4];}
    public void set(float... components){System.arraycopy(components,0,values,0,components.length);}
}
