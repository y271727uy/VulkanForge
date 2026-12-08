package net.vulkanmod.integration.opengl;
public final class GlCompatQueries {
    public static int integerComponentCount(int pname){return 1;}
    public static boolean glGetIntegerv(int pname,java.nio.IntBuffer out){return true;}
    public static int scalar(int pname){return 0;}
}
