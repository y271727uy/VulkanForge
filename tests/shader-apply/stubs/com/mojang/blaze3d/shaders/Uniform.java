package com.mojang.blaze3d.shaders;
public class Uniform {
 public Object value; public int writes;
 public void set(Object v){value=v;writes++;}
 public void set(float... v){value=v.clone();writes++;}
 public void set(int v){value=v;writes++;}
 public int getType(){return 4;}
 public java.nio.IntBuffer getIntBuffer(){return java.nio.IntBuffer.allocate(16);}
 public java.nio.FloatBuffer getFloatBuffer(){return java.nio.FloatBuffer.allocate(16);}
}
