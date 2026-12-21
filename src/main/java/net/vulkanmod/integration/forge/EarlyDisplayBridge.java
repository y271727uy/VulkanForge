package net.vulkanmod.integration.forge;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.fml.earlydisplay.DisplayWindow;
import net.minecraftforge.fml.loading.ImmediateWindowHandler;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.system.JNI;
import org.lwjgl.system.Library;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.SharedLibrary;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Keeps Forge's early loading window on screen for the whole startup under the Vulkan backend.
 * <p>
 * With OpenGL, Forge hands its early window (and GL context) over to Minecraft and {@code ForgeLoadingOverlay}
 * keeps drawing the early-display scene into it. The Vulkan backend needs its own {@code GLFW_NO_API} window,
 * so instead the Minecraft window is created hidden, the early window keeps rendering on its own thread and GL
 * context until resource loading finishes, and only then is the Vulkan window shown and the early window torn
 * down. The early-display classes live outside the game layer and cannot be mixed into, hence reflection.
 * <p>
 * Every GL call here runs on the early display's render thread with its context current: the main thread has
 * no GL context under Vulkan.
 */
public final class EarlyDisplayBridge {
    private static final Logger LOGGER = LogManager.getLogger("VulkanMod");
    private static final ResourceLocation MOJANG_LOGO = new ResourceLocation("textures/gui/title/mojangstudios.png");
    private static final long CAPTURE_TIMEOUT_MS = 2000L;

    private EarlyDisplayBridge() {
    }

    // Published by the early GL thread only after it has detached its context.
    private static volatile long detachedWindow;
    // Render thread only. The overlay may stop receiving render calls before the window handoff.
    private static BooleanSupplier pendingHandoff;

    public static void watchHandoff(BooleanSupplier completed) {
        pendingHandoff = completed;
    }

    public static void afterFrame() {
        long window = detachedWindow;
        if (window != 0L) {
            detachedWindow = 0L;
            GLFW.glfwDestroyWindow(window);
        }
        if (pendingHandoff != null && pendingHandoff.getAsBoolean()) {
            pendingHandoff = null;
        }
    }

    /** Whether Forge's early loading window is in use (it is replaced by a dummy provider when disabled). */
    public static boolean isEarlyDisplayActive() {
        return earlyDisplayWindow() != null;
    }

    /**
     * Whether the early window is maximized (Forge's {@code earlyWindowMaximized}, the launcher's maximized flag, or
     * the player maximizing it while loading). With OpenGL Minecraft keeps that window and so its state; the Vulkan
     * window has to be created the same way.
     */
    public static boolean isEarlyWindowMaximized() {
        DisplayWindow displayWindow = earlyDisplayWindow();
        if (displayWindow == null) {
            return false;
        }
        try {
            long window = windowHandle(displayWindow);
            return window != 0L && GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static DisplayWindow earlyDisplayWindow() {
        try {
            Field providerField = ImmediateWindowHandler.class.getDeclaredField("provider");
            providerField.setAccessible(true);
            return unwrapDisplayWindow(providerField.get(null));
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Unable to query Forge early display provider; assuming it is inactive", e);
            return null;
        }
    }

    /**
     * Newer Forge builds (47.4.2x) wrap the provider ({@code ImmediateWindowHandler$Wrapper}, field {@code delegate}).
     * Follows any field holding another {@link ImmediateWindowProvider} rather than a specific wrapper class, so
     * both older and newer Forge (and further wrapping) resolve to the real {@code DisplayWindow}.
     */
    private static DisplayWindow unwrapDisplayWindow(Object provider) throws IllegalAccessException {
        for (int depth = 0; depth < 4 && provider != null; depth++) {
            if (provider instanceof DisplayWindow displayWindow) {
                return displayWindow;
            }
            Object inner = null;
            for (Field field : provider.getClass().getDeclaredFields()) {
                if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        && net.minecraftforge.fml.loading.ImmediateWindowProvider.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    inner = field.get(provider);
                    break;
                }
            }
            provider = inner;
        }
        return null;
    }

    /**
     * Gives the early window its Mojang logo element. Forge passes Minecraft's texture id, which only exists in the
     * early window's context when that context is shared with Minecraft (OpenGL backend), so the logo is uploaded
     * again into the early window's own context.
     */
    public static void addMojangLogo(DisplayWindow displayWindow, ResourceManager resources) {
        int width;
        int height;
        ByteBuffer pixels;
        try (InputStream in = resources.open(MOJANG_LOGO); NativeImage image = NativeImage.read(in)) {
            width = image.getWidth();
            height = image.getHeight();
            pixels = MemoryUtil.memAlloc(width * height * 4);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    // NativeImage packs ABGR, i.e. RGBA bytes in little-endian memory order.
                    pixels.putInt((y * width + x) * 4, image.getPixelRGBA(x, y));
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Unable to load Mojang logo for the early loading window", e);
            return;
        }

        try {
            long window = windowHandle(displayWindow);
            renderScheduler(displayWindow).execute(() -> {
                try {
                    GLFW.glfwMakeContextCurrent(window);
                    int texture = GL11C.glGenTextures();
                    GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, texture);
                    GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR);
                    GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
                    GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL12C.GL_CLAMP_TO_EDGE);
                    GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL12C.GL_CLAMP_TO_EDGE);
                    GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA8, width, height, 0,
                            GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, pixels);
                    GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, 0);
                    displayWindow.addMojangTexture(texture);
                } catch (Throwable t) {
                    LOGGER.warn("Unable to upload Mojang logo to the early loading window", t);
                } finally {
                    GLFW.glfwMakeContextCurrent(0L);
                    MemoryUtil.memFree(pixels);
                }
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            MemoryUtil.memFree(pixels);
            LOGGER.warn("Unable to schedule Mojang logo upload for the early loading window", e);
        }
    }

    /**
     * Pixels of the early window's scene framebuffer, top row first, plus the layout data needed to place it. When a
     * custom early loading animation is shown, it is left out of {@code image} and described by {@code animation},
     * so the Vulkan window can keep it moving while the scene fades.
     */
    public record SceneSnapshot(NativeImage image, int sceneWidth, int sceneHeight, int sceneScale, int backgroundArgb,
                                @org.jetbrains.annotations.Nullable EarlyAnimation animation) {
    }

    /**
     * The custom early loading animation (see the GL redirect service's {@code EarlyLoadingAnimation}): its sprite
     * sheet, grid, timing, and where it sits in the early framebuffer ({@code x0..y1}, framebuffer pixels).
     */
    public record EarlyAnimation(NativeImage sheet, int frameWidth, int frameHeight, int frames, int columns,
                                 int frametimeMs, long startNanos, float x0, float y0, float x1, float y1) {
        public int frameAt(long nanos) {
            long elapsedMs = Math.max(0L, (nanos - startNanos) / 1_000_000L);
            return (int)((elapsedMs / frametimeMs) % frames);
        }
    }

    private static final String ANIMATION_CLASS = "net.vulkanmod.glredirect.earlydisplay.EarlyLoadingAnimation";
    private static Class<?> animationClass;
    private static boolean animationClassLooked;

    /**
     * The service-layer animation class. The game is not compiled against the service, so it is found in
     * ModLauncher's SERVICE layer; null when the GL redirect service is not installed.
     */
    private static Class<?> animationClass() {
        if (!animationClassLooked) {
            animationClassLooked = true;
            try {
                var layer = cpw.mods.modlauncher.Launcher.INSTANCE.findLayerManager()
                        .flatMap(m -> m.getLayer(cpw.mods.modlauncher.api.IModuleLayerManager.Layer.SERVICE))
                        .orElse(null);
                if (layer != null) {
                    for (Module module : layer.modules()) {
                        if (module.getPackages().contains("net.vulkanmod.glredirect") && module.getClassLoader() != null) {
                            animationClass = Class.forName(ANIMATION_CLASS, true, module.getClassLoader());
                            break;
                        }
                    }
                }
            } catch (Throwable t) {
                LOGGER.debug("Early loading animation support unavailable", t);
            }
        }
        return animationClass;
    }

    private static Object callAnimation(String method, Class<?>[] types, Object... args) {
        Class<?> owner = animationClass();
        if (owner == null) {
            return null;
        }
        try {
            return owner.getMethod(method, types).invoke(null, args);
        } catch (Throwable t) {
            LOGGER.debug("Early loading animation call {} failed", method, t);
            return null;
        }
    }

    /**
     * Installs the early loading animation from the enabled resource packs, when the config names a resource location
     * (a file image is installed by the service before the early window's first frame). Until this runs the early
     * window shows Forge's anvil.
     */
    public static void installResourcePackAnimation(DisplayWindow displayWindow, ResourceManager resources) {
        Object image = callAnimation("resourcePackImage", new Class<?>[0]);
        if (!(image instanceof String location)) {
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(location);
        if (id == null) {
            LOGGER.warn("Early loading animation image {} is not a valid resource location", location);
            return;
        }
        byte[] png;
        try (InputStream in = resources.open(id)) {
            png = in.readAllBytes();
        } catch (Exception e) {
            LOGGER.warn("Early loading animation {} is not in any enabled resource pack; keeping Forge's anvil", location);
            return;
        }
        callAnimation("installResourcePackImage", new Class<?>[]{Object.class, byte[].class}, displayWindow, png);
    }

    @SuppressWarnings("unchecked")
    private static EarlyAnimation activeAnimation() {
        if (!(callAnimation("activeInfo", new Class<?>[0]) instanceof java.util.Map<?, ?> info)) {
            return null;
        }
        try {
            float[] rect = (float[]) info.get("rect");
            if (rect[2] <= rect[0] || rect[3] <= rect[1]) {
                return null; // never drawn yet
            }
            // Not read(byte[]): that copies the whole file onto LWJGL's 64 KB MemoryStack; the stream path uses the heap.
            NativeImage sheet = NativeImage.read(new java.io.ByteArrayInputStream((byte[]) info.get("png")));
            return new EarlyAnimation(sheet, (Integer) info.get("frame_width"), (Integer) info.get("frame_height"),
                    (Integer) info.get("frames"), (Integer) info.get("columns"), (Integer) info.get("frametime_ms"),
                    (Long) info.get("start_nanos"), rect[0], rect[1], rect[2], rect[3]);
        } catch (Exception | OutOfMemoryError e) {
            LOGGER.warn("Unable to carry the early loading animation into the fade-out", e);
            return null;
        }
    }

    /**
     * Reads back the early window's current scene (logo, progress bars, ...) so the Vulkan window can show the very
     * same frame while it fades out, as {@code ForgeLoadingOverlay} does with OpenGL. Returns {@code null} on failure.
     */
    public static SceneSnapshot captureScene(DisplayWindow displayWindow) {
        try {
            var context = displayWindow.context();
            int sceneWidth = context.width();
            int sceneHeight = context.height();
            int sceneScale = context.scale();
            int width = sceneWidth * sceneScale;
            int height = sceneHeight * sceneScale;
            var background = context.colourScheme().background();
            int backgroundArgb = 0xFF000000 | background.red() << 16 | background.green() << 8 | background.blue();

            long window = windowHandle(displayWindow);
            int texture = displayWindow.getFramebufferTextureId();
            // A timed-out readback can still be writing. The task holds this buffer until it exits.
            ByteBuffer pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder());
            renderScheduler(displayWindow).submit(() -> {
                boolean detached = false;
                try {
                    GLFW.glfwMakeContextCurrent(window);
                    // A custom animation keeps moving in the Vulkan window, drawn over the snapshot, so the
                    // snapshot is repainted without it. The window itself still shows it until it is retired.
                    detached = Boolean.TRUE.equals(callAnimation("detach", new Class<?>[]{Object.class}, displayWindow));
                    if (detached) {
                        displayWindow.render(255);
                    }
                    GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, texture);
                    GL11C.glPixelStorei(GL11C.GL_PACK_ALIGNMENT, 4);
                    GL11C.glGetTexImage(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, pixels);
                    GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, 0);
                } finally {
                    if (detached) {
                        callAnimation("reattach", new Class<?>[]{Object.class}, displayWindow);
                    }
                    GLFW.glfwMakeContextCurrent(0L);
                }
            }).get(CAPTURE_TIMEOUT_MS, TimeUnit.MILLISECONDS);

            // The scene is painted with a top-left origin, so the first texture row is the top of the image.
            NativeImage image = new NativeImage(width, height, false);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    image.setPixelRGBA(x, y, pixels.getInt((y * width + x) * 4));
                }
            }
            return new SceneSnapshot(image, sceneWidth, sceneHeight, sceneScale, backgroundArgb, activeAnimation());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            LOGGER.warn("Unable to capture Forge early loading window for the fade-out", e);
            return null;
        }
    }

    /** Shows the Vulkan window where the early window is, so the swap does not move anything on screen. */
    public static void showMinecraftWindow(long minecraftWindow, DisplayWindow displayWindow) {
        try {
            long earlyWindow = windowHandle(displayWindow);
            boolean windowed = GLFW.glfwGetWindowMonitor(minecraftWindow) == 0L
                    && GLFW.glfwGetWindowAttrib(minecraftWindow, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_FALSE
                    && GLFW.glfwGetWindowAttrib(earlyWindow, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_FALSE;
            // Windows animates a window that appears or disappears (zoom + fade); both windows animating
            // at once reads as a jump, so the swap is made instant.
            disableWindowTransitions(minecraftWindow);
            disableWindowTransitions(earlyWindow);
            if (earlyWindow != 0L && windowed) {
                int[] x = new int[1];
                int[] y = new int[1];
                GLFW.glfwGetWindowPos(earlyWindow, x, y);
                GLFW.glfwSetWindowPos(minecraftWindow, x[0], y[0]);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.debug("Unable to align the Vulkan window with the early loading window", e);
        }
        GLFW.glfwShowWindow(minecraftWindow);
        GLFW.glfwFocusWindow(minecraftWindow);
    }

    private static final int DWMWA_TRANSITIONS_FORCEDISABLED = 3;
    private static long dwmSetWindowAttribute = -1L;

    /** Turns off the DWM show/hide animation of a window; no-op outside Windows or when unavailable. */
    private static void disableWindowTransitions(long glfwWindow) {
        if (glfwWindow == 0L || Platform.get() != Platform.WINDOWS) {
            return;
        }
        try {
            if (dwmSetWindowAttribute == -1L) {
                SharedLibrary dwmapi = Library.loadNative(EarlyDisplayBridge.class, "org.lwjgl", "dwmapi");
                dwmSetWindowAttribute = dwmapi.getFunctionAddress("DwmSetWindowAttribute");
            }
            long hwnd = GLFWNativeWin32.glfwGetWin32Window(glfwWindow);
            if (dwmSetWindowAttribute == 0L || hwnd == 0L) {
                return;
            }
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer disabled = stack.ints(1);
                JNI.callPPI(hwnd, DWMWA_TRANSITIONS_FORCEDISABLED, MemoryUtil.memAddress(disabled), Integer.BYTES,
                        dwmSetWindowAttribute);
            }
        } catch (Throwable t) {
            dwmSetWindowAttribute = 0L;
            LOGGER.debug("Unable to disable window transitions", t);
        }
    }

    /**
     * Retires the early window: its render loop is stopped, its GL resources are freed on its own thread, then the
     * window is destroyed on the main thread as GLFW requires.
     */
    public static void retire(DisplayWindow displayWindow) {
        try {
            long window = windowHandle(displayWindow);
            if (window == 0L) return;
            GLFW.glfwHideWindow(window);

            Field tickField = DisplayWindow.class.getDeclaredField("windowTick");
            tickField.setAccessible(true);
            Object tick = tickField.get(displayWindow);
            if (tick instanceof ScheduledFuture<?> future) {
                future.cancel(false);
            }

            renderScheduler(displayWindow).execute(() -> {
                try {
                    GLFW.glfwMakeContextCurrent(window);
                    displayWindow.close();
                } catch (Throwable t) {
                    LOGGER.warn("Unable to close Forge early display resources", t);
                } finally {
                    GLFW.glfwMakeContextCurrent(0L);
                    detachedWindow = window;
                }
            });
        } catch (Exception e) {
            LOGGER.warn("Unable to shut down Forge early loading window cleanly", e);
        }
    }

    private static long windowHandle(DisplayWindow displayWindow) throws ReflectiveOperationException {
        Field windowField = DisplayWindow.class.getDeclaredField("window");
        windowField.setAccessible(true);
        return windowField.getLong(displayWindow);
    }

    private static ScheduledExecutorService renderScheduler(DisplayWindow displayWindow) throws ReflectiveOperationException {
        Field schedulerField = DisplayWindow.class.getDeclaredField("renderScheduler");
        schedulerField.setAccessible(true);
        return (ScheduledExecutorService) schedulerField.get(displayWindow);
    }
}
