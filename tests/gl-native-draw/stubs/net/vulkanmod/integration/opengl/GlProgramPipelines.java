package net.vulkanmod.integration.opengl;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.vulkanmod.integration.opengl.shader.GlShaderProgramStore;
import net.vulkanmod.vulkan.shader.VertexInputLayout;
/** Vulkan pipeline boundary: real shader executable and packed layout arrive from production. */
public final class GlProgramPipelines {
    public record Validation(boolean valid,String log) { }
    public static Validation validate(GlShaderProgramStore store,GlShaderProgramStore.Executable executable){
        return new Validation(false,"Offline GPU boundary: device/resource validation unavailable");
    }
    public static boolean rejectNative,failNative,rejectMc;
    public static int nativePrepares,mcPrepares;
    public static VertexInputLayout lastLayout;
    public static GlShaderProgramStore.Executable lastExecutable;
    private static final Object HANDLE=new Object();
    Object prepareNative(GlShaderProgramStore store,GlShaderProgramStore.Executable executable,VertexInputLayout layout){
        nativePrepares++;lastLayout=layout;lastExecutable=executable;
        if(failNative)throw new IllegalStateException("injected pipeline failure");
        if(rejectNative){net.vulkanmod.vulkan.VRenderSystem.getCompatState().errors().record(0x502);return null;}
        return HANDLE;
    }
    Object prepare(GlShaderProgramStore store,GlShaderProgramStore.Executable executable,VertexFormat format){
        mcPrepares++;lastExecutable=executable;return rejectMc?null:HANDLE;
    }
    long created(){return nativePrepares+mcPrepares;}
    void close(){}
}
