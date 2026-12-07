package com.mojang.blaze3d.vertex;
public class BufferBuilder {
 public record DrawState(VertexFormat format,int vertexCount,int indexCount,VertexFormat.Mode mode,VertexFormat.IndexType indexType,boolean sequentialIndex,boolean indexOnly) {}
 public static class RenderedBuffer {
  private final DrawState state; public int releases; public boolean failState; public java.nio.ByteBuffer indices;
  public RenderedBuffer(DrawState state){this.state=state;}
  public DrawState drawState(){if(failState)throw new IllegalStateException("state failure");return state;}
  public java.nio.ByteBuffer vertexBuffer(){return java.nio.ByteBuffer.allocate(64);}
  public java.nio.ByteBuffer indexBuffer(){return indices;}
  public void release(){releases++;test.shaderapply.Trace.events.add("release");}
 }
}
