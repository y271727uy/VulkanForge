package net.vulkanmod.dev;
import net.vulkanmod.integration.render.RenderStateSnapshot;
/** Assertions use the real snapshot; tracing remains observable without a logger. */
public final class RenderStateValidation {
    public static int boundaryChecks, traces;
    public static void checkBoundary(String owner, RenderStateSnapshot.State expected){
        boundaryChecks++;
        var actual=RenderStateSnapshot.capture().state();
        if(!expected.equals(actual))throw new AssertionError(owner+": "+expected.differences(actual));
    }
    public static void traceBatch(String event,Object source,Object type,int pending,int depth){traces++;}
}
