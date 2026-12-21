package net.vulkanmod.mixin.window;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.DisplayData;
import com.mojang.blaze3d.platform.ScreenManager;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.platform.WindowEventHandler;
import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.Initializer;
import net.vulkanmod.config.Config;
import net.vulkanmod.config.Platform;
import net.vulkanmod.config.video.VideoModeManager;
import net.vulkanmod.config.option.Options;
import net.vulkanmod.config.video.VideoModeSet;
import net.vulkanmod.config.video.WindowMode;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.backend.VulkanStartFailure;
import net.vulkanmod.integration.forge.EarlyDisplayBridge;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GLCapabilities;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static org.lwjgl.glfw.GLFW.*;

@Mixin(Window.class)
public abstract class WindowMixin {
    @Mutable @Final @Shadow private long window;

    @Shadow private boolean vsync;
    @Shadow private boolean fullscreen;

    @Shadow @Final private static Logger LOGGER;

    @Shadow private int windowedX;
    @Shadow private int windowedY;
    @Shadow private int windowedWidth;
    @Shadow private int windowedHeight;
    @Shadow private int x;
    @Shadow private int y;
    @Shadow private int width;
    @Shadow private int height;

    @Shadow private int framebufferWidth;
    @Shadow private int framebufferHeight;

    @Shadow @Final private WindowEventHandler eventHandler;

    @Shadow private void onMove(long window, int x, int y) { }

    @Shadow private void onFocus(long window, boolean focused) { }

    @Shadow private void onEnter(long window, boolean entered) { }

    @Shadow public abstract void updateVsync(boolean vsync);

    @Shadow private void updateFullscreen(boolean vsync) { }

    @Shadow private void setMode() { }

    /**
     * Both of Window's GLFW error callbacks (the boot one that crashes, and the default one that logs) get a filter
     * that ignores GLFW's "no context" errors, which only report that a context-bound call did nothing on the
     * GLFW_NO_API window.
     */
    @WrapOperation(method = {"setBootErrorCallback", "setDefaultErrorCallback"}, at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSetErrorCallback(Lorg/lwjgl/glfw/GLFWErrorCallbackI;)Lorg/lwjgl/glfw/GLFWErrorCallback;", remap = false))
    private org.lwjgl.glfw.GLFWErrorCallback vulkanmod$filterNoContextErrors(org.lwjgl.glfw.GLFWErrorCallbackI callback, Operation<org.lwjgl.glfw.GLFWErrorCallback> original) {
        return original.call(net.vulkanmod.integration.opengl.GlfwNoContextErrors.wrap(callback));
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwWindowHint(II)V", remap = false))
    private void skipVanillaWindowHints(int hint, int value, Operation<Void> original) { }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraftforge/fml/loading/ImmediateWindowHandler;setupMinecraftWindow(Ljava/util/function/IntSupplier;Ljava/util/function/IntSupplier;Ljava/util/function/Supplier;Ljava/util/function/LongSupplier;)J", remap = false))
    private long vulkanmod$setupNoApiMinecraftWindow(IntSupplier width, IntSupplier height, Supplier<String> title, LongSupplier monitor, Operation<Long> original) {
        // From here until RenderSystem.initRenderer completes, a failed or crashed start makes the next launch
        // use OpenGL (BackendSelection).
        BackendSelection.markVulkanInitStarted();
        try {
            return this.vulkanmod$createNoApiWindow(width, height, title, monitor);
        } catch (RuntimeException | Error e) {
            VulkanStartFailure.report(e);
            throw e;
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private long vulkanmod$createNoApiWindow(IntSupplier width, IntSupplier height, Supplier<String> title, LongSupplier monitor) {
        GLFW.glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API);

        boolean undecoratedWayland = (Platform.isGnome() | Platform.isWeston() | Platform.isGeneric()) && Platform.isWayLand();
        GLFW.glfwWindowHint(GLFW_DECORATED, undecoratedWayland ? GLFW_FALSE : GLFW_TRUE);
        // While Forge's early window shows the loading screen, keep this window hidden; it is shown once
        // loading finishes so startup looks the same as with OpenGL.
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, EarlyDisplayBridge.isEarlyDisplayActive() ? GLFW_FALSE : GLFW_TRUE);
        GLFW.glfwWindowHint(GLFW.GLFW_MAXIMIZED, EarlyDisplayBridge.isEarlyWindowMaximized() ? GLFW_TRUE : GLFW_FALSE);

        long window = GLFW.glfwCreateWindow(width.getAsInt(), height.getAsInt(), title.get(), monitor.getAsLong(), 0L);
        if (window == 0L) {
            throw new IllegalStateException("Failed to create GLFW_NO_API Minecraft window for Vulkan");
        }

        return window;
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwMakeContextCurrent(J)V", remap = false))
    private void skipOpenGLContext(long window, Operation<Void> original) { }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL;createCapabilities()Lorg/lwjgl/opengl/GLCapabilities;", remap = false))
    private GLCapabilities skipCreateCapabilities(Operation<GLCapabilities> original) {
        return null;
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "<init>", at = @At(value = "RETURN"))
    private void getHandle(WindowEventHandler windowEventHandler, ScreenManager screenManager, DisplayData displayData, String string, String string2, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        VRenderSystem.setWindow(this.window);
    }

    /**
     * Forward vsync changes to the Vulkan swapchain instead of an OpenGL context.
     */
    @WrapMethod(method = "updateVsync")
    private void vulkanmod$updateVsync(boolean vsync, Operation<Void> original) {
        this.vsync = vsync;
        this.vulkanmod$applySwapInterval(vsync);
    }

    // Stable injection target. HEAD/RETURN bracket the swapchain update after the field write.
    @org.spongepowered.asm.mixin.Unique
    private void vulkanmod$applySwapInterval(boolean vsync) {
        Vulkan.setVsync(vsync);
    }

    /**
     * Track fullscreen toggles locally and defer the actual mode switch to the Vulkan window flow.
     */
    @WrapMethod(method = "toggleFullScreen")
    private void vulkanmod$toggleFullScreen(Operation<Void> original) {
        this.fullscreen = !this.fullscreen;
        Options.fullscreenDirty = true;
    }

    /**
     * Present frames without relying on an OpenGL back buffer and handle deferred fullscreen updates.
     */
    @WrapMethod(method = "updateDisplay")
    private void vulkanmod$updateDisplay(Operation<Void> original) {
        RenderSystem.flipFrame(this.window);
        EarlyDisplayBridge.afterFrame();

        if (Options.fullscreenDirty) {
            Options.fullscreenDirty = false;
            this.updateFullscreen(this.vsync);
        }
    }

    /**
     * Defer display resizing until the Vulkan swapchain has been recreated.
     */
    @WrapMethod(method = "updateFullscreen")
    private void vulkanmod$updateFullscreen(boolean vsync, Operation<Void> original) {
        RenderSystem.assertOnRenderThread();

        try {
            this.setMode();
            this.updateVsync(vsync);
        } catch (Exception exception) {
            LOGGER.error("Couldn't toggle fullscreen", exception);
        }
    }

    private boolean wasOnFullscreen = false;

    private static boolean vulkanmod$isValidVideoMode(VideoModeSet.VideoMode videoMode) {
        return videoMode != null && videoMode.width > 0 && videoMode.height > 0 && videoMode.refreshRate > 0;
    }

    private static VideoModeSet.VideoMode vulkanmod$getSafeFullscreenMode(Config config, long monitor) {
        VideoModeSet.VideoMode configuredMode = config != null ? config.videoMode : null;

        if (vulkanmod$isValidVideoMode(configuredMode)) {
            VideoModeSet set = VideoModeManager.getFromVideoMode(configuredMode);
            if (set != null && set.hasRefreshRate(configuredMode.refreshRate)) {
                return configuredMode;
            }
        }

        LOGGER.error("Resolution not supported, using current monitor mode as fallback");
        VideoModeSet.VideoMode currentMode = VideoModeManager.getCurrentVideoMode(monitor);
        if (vulkanmod$isValidVideoMode(currentMode)) {
            return currentMode;
        }

        return VideoModeManager.getFirstAvailable().getVideoMode();
    }

    private void vulkanmod$setWindowMonitor(long monitor, int x, int y, int width, int height, int refreshRate) {
        if (Renderer.getInstance() != null) {
            Vulkan.waitIdle();
        }

        GLFW.glfwSetWindowMonitor(this.window, monitor, x, y, width, height, refreshRate);
        Renderer.scheduleSwapChainUpdate();
    }

    /**
     * Replace vanilla OpenGL window-mode switching with Vulkan-compatible fullscreen and borderless handling.
     */
    @WrapMethod(method = "setMode")
    private void vulkanmod$setMode(Operation<Void> original) {
        Config config = Initializer.CONFIG;
        if (config == null) {
            if (this.fullscreen) {
                long monitor = GLFW.glfwGetPrimaryMonitor();
                VideoModeSet.VideoMode videoMode = vulkanmod$getSafeFullscreenMode(null, monitor);
                this.width = videoMode.width;
                this.height = videoMode.height;
                this.vulkanmod$setWindowMonitor(monitor, 0, 0, this.width, this.height, videoMode.refreshRate);
            } else {
                this.x = this.windowedX;
                this.y = this.windowedY;
                this.width = this.windowedWidth;
                this.height = this.windowedHeight;
                this.vulkanmod$setWindowMonitor(0L, this.x, this.y, this.width, this.height, -1);
                GLFW.glfwSetWindowAttrib(this.window, GLFW_DECORATED, GLFW_TRUE);
            }

            this.wasOnFullscreen = this.fullscreen;
            return;
        }

        long monitor = GLFW.glfwGetPrimaryMonitor();
        if (this.fullscreen) {
            {
                VideoModeSet.VideoMode videoMode = vulkanmod$getSafeFullscreenMode(config, monitor);

                if (!this.wasOnFullscreen) {
                    this.windowedX = this.x;
                    this.windowedY = this.y;
                    this.windowedWidth = this.width;
                    this.windowedHeight = this.height;
                }

                this.x = 0;
                this.y = 0;
                this.width = videoMode.width;
                this.height = videoMode.height;
                this.vulkanmod$setWindowMonitor(monitor, this.x, this.y, this.width, this.height, videoMode.refreshRate);

                this.wasOnFullscreen = true;
            }
        }
        else if (config.windowMode == WindowMode.WINDOWED_FULLSCREEN.mode) {
            VideoModeSet.VideoMode videoMode = VideoModeManager.getOsVideoMode();

            if (!this.wasOnFullscreen) {
                this.windowedX = this.x;
                this.windowedY = this.y;
                this.windowedWidth = this.width;
                this.windowedHeight = this.height;
            }

            int width = videoMode.width;
            int height = videoMode.height;

            GLFW.glfwSetWindowAttrib(this.window, GLFW_DECORATED, GLFW_FALSE);
            this.vulkanmod$setWindowMonitor(0L, 0, 0, width, height, -1);

            this.width = width;
            this.height = height;
            this.wasOnFullscreen = true;
        } else {
            this.x = this.windowedX;
            this.y = this.windowedY;
            this.width = this.windowedWidth;
            this.height = this.windowedHeight;

            this.vulkanmod$setWindowMonitor(0L, this.x, this.y, this.width, this.height, -1);
            GLFW.glfwSetWindowAttrib(this.window, GLFW_DECORATED, GLFW_TRUE);

            this.wasOnFullscreen = false;
        }
    }

    @WrapMethod(method = "onFramebufferResize")
    private void vulkanmod$onFramebufferResize(long window, int width, int height, Operation<Void> original) {
        if (window == this.window) {
            if(width > 0 && height > 0) {
                this.framebufferWidth = width;
                this.framebufferHeight = height;
                Renderer.scheduleSwapChainUpdate();
            }

        }
    }

    @WrapMethod(method = "onResize")
    private void vulkanmod$onResize(long window, int width, int height, Operation<Void> original) {
        if (window != this.window) {
            return;
        }

        boolean sizeChanged = this.width != width || this.height != height;
        this.width = width;
        this.height = height;

        if(width > 0 && height > 0 && sizeChanged) {
            Renderer.scheduleSwapChainUpdate();
        }
    }

}
