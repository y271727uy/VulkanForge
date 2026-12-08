package net.vulkanmod.integration.opengl.shader;

/** Device-limit validation over actual linked fragment outputs; no device or GL calls. */
public final class GlFragmentOutputLimits {
    private GlFragmentOutputLimits() { }
    public static boolean validateOutputLimit(GlShaderProgramStore.Executable executable,int limit) {
        if(executable==null||limit<0)return false;
        for(var output:executable.fragmentOutputs()) {
            int location=output.location(),count=output.count();
            // Check the occupied range, not just output variable count. Avoid
            // location+count overflow, and keep deferred dual-source unsupported.
            if(output.index()!=0||location<0||count<1||location>=limit||count>limit-location)return false;
        }
        return true;
    }
}
