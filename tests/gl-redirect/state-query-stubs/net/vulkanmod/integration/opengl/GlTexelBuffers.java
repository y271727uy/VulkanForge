package net.vulkanmod.integration.opengl;
/** State-query boundary: no buffer texture has a data store in this suite. */
public final class GlTexelBuffers {
 private GlTexelBuffers(){}
 public static int maxTexels(){return 65536;}
 public static int dataStoreBinding(){return 0;}
}
