package net.vulkanmod.integration.opengl;

/** Shader boundary recorder only; real fragment-output linking is tested with shaderc separately. */
public final class GlProgramRuntime {
    public static int calls,program,color;
    public static String name;
    public static int result=5;
    public static void glBindFragDataLocation(int p,int c,CharSequence n){calls++;program=p;color=c;name=n.toString();}
    public static int glGetFragDataLocation(int p,CharSequence n){calls++;program=p;name=n.toString();return result;}
    public static int index;
    public static void glBindFragDataLocationIndexed(int p,int c,int i,CharSequence n){calls++;program=p;color=c;index=i;name=n.toString();}
    public static int glGetFragDataIndex(int p,CharSequence n){calls++;program=p;name=n.toString();return result;}
}
