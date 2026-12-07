package net.vulkanmod.integration.flywheel;

import net.vulkanmod.Initializer;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.integration.CompatEnvironment;
import net.vulkanmod.integration.opengl.GlCompatRuntime;

public final class FlywheelCompatAdapterTest {
    public static void main(String[] args) {
        CompatEnvironment unknown = new CompatEnvironment(true, "99.0", true, "99.0", false, null,
                false, null, false);
        BackendSelection.vulkan = false;
        FlywheelCompatAdapter.observeEnvironment(unknown);
        FlywheelCompatAdapter.prepareBeforeProvider(unknown);
        FlywheelCompatAdapter.verifyProviderIsolation();
        check(!FlywheelCompatAdapter.enforceSelectedBackend(), "OpenGL must not enforce");
        check("[opengl-unmodified]".equals(FlywheelCompatAdapter.currentBackendId()), "OpenGL must not inspect");
        check(Initializer.optionalLoads == 0, "OpenGL must not initialize optional classes");

        BackendSelection.vulkan = true;
        FlywheelCompatAdapter.prepareBeforeProvider(unknown);
        FlywheelCompatAdapter.verifyProviderIsolation();
        check(FlywheelCompatAdapter.prepared(), "unknown version must prepare");
        check("flywheel:off".equals(FlywheelCompatAdapter.currentBackendId()), "unknown version must use off");
        check(Initializer.LOGGER.warnings >= 2, "failed isolation must warn before/after installation");
        check(FlywheelCompatAdapter.policyFailures() >= 2, "diagnostic failures must be recorded");
        check(GlCompatRuntime.isInstalled(), "diagnostic failure must not affect provider sentinel");
        System.out.println("FlywheelCompatAdapterTest PASS (unknown versions, failed isolation warns, OpenGL loads no Flywheel classes)");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
