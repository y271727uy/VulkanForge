package net.vulkanmod.glredirect.earlydisplay;

import net.vulkanmod.glredirect.MiniJson;
import net.minecraftforge.fml.earlydisplay.DisplayWindow;
import net.minecraftforge.fml.earlydisplay.ElementShader;
import net.minecraftforge.fml.earlydisplay.QuadHelper;
import net.minecraftforge.fml.earlydisplay.RenderElement;
import net.minecraftforge.fml.earlydisplay.SimpleBufferBuilder;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.ImmediateWindowHandler;
import net.minecraftforge.fml.loading.ImmediateWindowProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Replaces the anvil animation in Forge's early loading window with a sprite sheet the player configures in
 * {@code config/vulkanmod/early_loading.json}. It is off by default: only {@code "enabled": true} turns it
 * on; without the file, or without that value, nothing changes.
 * <p>
 * The image is either a file in {@code config/vulkanmod/}, which this service loads before the early window paints its first
 * frame (the window is created just before transformation services are, and its first paint is 50 ms after its
 * render setup), or a resource location, which the game loads from the enabled resource packs once Minecraft's
 * resource manager exists ({@code ForgeLoadingOverlayM}); until then the anvil shows.
 * <p>
 * The game layer reaches this class reflectively ({@code EarlyDisplayBridge}): it lives in the SERVICE layer, which
 * the game is not compiled against. Only JDK types cross that boundary.
 */
public final class EarlyLoadingAnimation {
    public static final String CONFIG_DIRECTORY = "vulkanmod";
    public static final String CONFIG_FILE = "early_loading.json";
    private static final String LEGACY_CONFIG_FILE = "vulkanmod_early_loading.json";
    private static final Logger LOGGER = LogManager.getLogger("VulkanModEarlyLoading");
    private static final Pattern RESOURCE_LOCATION = Pattern.compile("[a-z0-9_.-]{2,}:[a-z0-9_./-]+");
    private static final long INIT_TIMEOUT_MS = 30_000L;
    /** Index Forge adds to an element's texture number to pick its texture unit; the anvil uses number 2. */
    private static final int ANVIL_TEXTURE_NUMBER = 2;

    private static volatile Spec spec;
    private static volatile Active active;

    private EarlyLoadingAnimation() {
    }

    /** The configured animation. {@code image} is a config-relative file or a resource location. */
    private record Spec(String image, int frameWidth, int frameHeight, int frames, int columns, int frametimeMs,
                        float scale) {
        boolean fromResourcePack() {
            return RESOURCE_LOCATION.matcher(image).matches();
        }

        int rows() {
            return (frames + columns - 1) / columns;
        }
    }

    /** The installed animation. {@code rect} is where it was last drawn, in early-framebuffer pixels. */
    private record Active(Spec spec, byte[] png, int texture, int textureWidth, int textureHeight, long startNanos,
                          RenderElement element, float[] rect) {
        int frameAt(long nanos) {
            long elapsedMs = Math.max(0L, (nanos - startNanos) / 1_000_000L);
            return (int)((elapsedMs / spec.frametimeMs()) % spec.frames());
        }
    }

    // ---- service-side start -------------------------------------------------------------------------------------

    /** Called from the transformation service's onLoad: reads the config and, for a file image, installs it. */
    public static void start() {
        Spec configured = readConfig();
        if (configured == null) {
            return;
        }
        spec = configured;
        if (configured.fromResourcePack()) {
            LOGGER.info("Early loading animation {} will be loaded from resource packs", configured.image());
            return;
        }
        byte[] png;
        Path file = configDirectory().resolve(configured.image());
        try {
            png = Files.readAllBytes(file);
        } catch (Exception e) {
            LOGGER.warn("Early loading animation image {} could not be read; keeping Forge's anvil", file, e);
            return;
        }
        DisplayWindow displayWindow = displayWindow();
        if (displayWindow == null) {
            LOGGER.info("Forge early loading window is not in use; early loading animation not installed");
            return;
        }
        // The window's render setup (which creates the anvil) runs on its own thread; wait for it off the main
        // thread, then install on the render thread ahead of its first paint.
        Thread waiter = new Thread(() -> {
            try {
                Future<?> init = (Future<?>) field(DisplayWindow.class, "initializationFuture").get(displayWindow);
                init.get(INIT_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                renderScheduler(displayWindow).execute(() -> installOnRenderThread(displayWindow, png, file.toString()));
            } catch (Throwable t) {
                LOGGER.warn("Unable to install the early loading animation", t);
            }
        }, "VulkanMod early loading animation");
        waiter.setDaemon(true);
        waiter.start();
    }

    /** {@code config/vulkanmod/}: the config and a file image named in it live here. */
    private static Path configDirectory() {
        return FMLPaths.CONFIGDIR.get().resolve(CONFIG_DIRECTORY);
    }

    /**
     * The config file. Older builds read {@code config/vulkanmod_early_loading.json}, with a file image next to it in
     * {@code config/}: both move into {@code config/vulkanmod/} (same rule as the game's ConfigPaths).
     */
    private static Path configPath() {
        Path root = FMLPaths.CONFIGDIR.get();
        Path target = configDirectory().resolve(CONFIG_FILE);
        Path legacy = root.resolve(LEGACY_CONFIG_FILE);
        if (Files.exists(target) || !Files.isRegularFile(legacy)) {
            return target;
        }
        try {
            Files.createDirectories(target.getParent());
            Object parsed = MiniJson.parse(Files.readString(legacy, StandardCharsets.UTF_8));
            if (parsed instanceof Map<?, ?> json && json.get("image") instanceof String image
                    && !RESOURCE_LOCATION.matcher(image.trim()).matches()) {
                Path legacyImage = root.resolve(image.trim()).normalize();
                Path targetImage = configDirectory().resolve(image.trim()).normalize();
                if (legacyImage.startsWith(root) && targetImage.startsWith(configDirectory())
                        && Files.isRegularFile(legacyImage) && !Files.exists(targetImage)) {
                    Files.createDirectories(targetImage.getParent());
                    Files.move(legacyImage, targetImage);
                }
            }
            Files.move(legacy, target);
            LOGGER.info("Moved early loading animation config {} to {}", legacy, target);
            return target;
        } catch (Exception e) {
            LOGGER.warn("Unable to move {} into {}; not using it", legacy, configDirectory(), e);
            return target;
        }
    }

    private static Spec readConfig() {
        Path path = configPath();
        if (!Files.isRegularFile(path)) {
            return null;
        }
        try {
            Object parsed = MiniJson.parse(Files.readString(path, StandardCharsets.UTF_8));
            if (!(parsed instanceof Map<?, ?> json)) {
                throw new IllegalArgumentException("top level must be an object");
            }
            // Off unless the file says "enabled": true; a missing or non-boolean value keeps Forge's anvil.
            if (!Boolean.TRUE.equals(json.get("enabled"))) {
                LOGGER.info("Early loading animation disabled in {} (set \"enabled\": true to use it)", path);
                return null;
            }
            Object image = json.get("image");
            if (!(image instanceof String imageName) || imageName.isBlank()) {
                throw new IllegalArgumentException("\"image\" is required");
            }
            int frameWidth = positiveInt(json, "frame_width", -1);
            int frameHeight = positiveInt(json, "frame_height", -1);
            int frames = positiveInt(json, "frames", 1);
            int columns = positiveInt(json, "columns", 1);
            int frametimeMs = positiveInt(json, "frametime_ms", 50);
            Object scaleValue = json.get("scale");
            float scale = scaleValue instanceof Number n ? n.floatValue() : 1.0F;
            if (!(scale > 0.0F) || scale > 16.0F) {
                throw new IllegalArgumentException("\"scale\" must be in (0, 16]");
            }
            return new Spec(imageName.trim(), frameWidth, frameHeight, frames, Math.min(columns, frames), frametimeMs, scale);
        } catch (Exception e) {
            LOGGER.warn("Invalid {}; keeping Forge's anvil: {}", path, e.getMessage());
            return null;
        }
    }

    private static int positiveInt(Map<?, ?> json, String key, int fallback) {
        Object value = json.get(key);
        if (value == null && fallback > 0) {
            return fallback;
        }
        if (!(value instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())
                || number.longValue() < 1 || number.longValue() > 65536) {
            throw new IllegalArgumentException("\"" + key + "\" must be a whole number from 1 to 65536");
        }
        return number.intValue();
    }

    // ---- game-facing API (called reflectively, JDK types only) --------------------------------------------------

    /** The resource location to load from resource packs, or null when none is configured or one is already shown. */
    public static String resourcePackImage() {
        Spec configured = spec;
        return configured != null && configured.fromResourcePack() && active == null ? configured.image() : null;
    }

    /** Installs PNG bytes loaded from a resource pack into the given early window, on its render thread. */
    public static boolean installResourcePackImage(Object displayWindow, byte[] png) {
        if (!(displayWindow instanceof DisplayWindow window) || spec == null || png == null) {
            return false;
        }
        try {
            String source = spec.image();
            renderScheduler(window).execute(() -> installOnRenderThread(window, png, source));
            return true;
        } catch (Throwable t) {
            LOGGER.warn("Unable to schedule the early loading animation", t);
            return false;
        }
    }

    /**
     * Takes the animation out of the early window. Must run on the early window's render thread. Returns whether
     * anything was removed; {@link #reattach} puts it back at the same place.
     */
    public static boolean detach(Object displayWindow) {
        Active current = active;
        if (current == null || !(displayWindow instanceof DisplayWindow window)) {
            return false;
        }
        try {
            return elements(window).remove(current.element());
        } catch (Throwable t) {
            return false;
        }
    }

    public static void reattach(Object displayWindow) {
        Active current = active;
        if (current == null || !(displayWindow instanceof DisplayWindow window)) {
            return;
        }
        try {
            List<RenderElement> elements = elements(window);
            if (!elements.contains(current.element())) {
                elements.add(Math.min(elements.size(), anvilSlot(elements)), current.element());
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * What the game needs to keep the animation going after the early window is gone: png (byte[]), frame_width,
     * frame_height, frames, columns, frametime_ms (Integer), start_nanos (Long) and rect (float[4] x0, y0, x1, y1 in
     * early-framebuffer pixels). Null when no animation is shown.
     */
    public static Map<String, Object> activeInfo() {
        Active current = active;
        if (current == null) {
            return null;
        }
        Map<String, Object> info = new HashMap<>();
        info.put("png", current.png());
        info.put("frame_width", current.spec().frameWidth());
        info.put("frame_height", current.spec().frameHeight());
        info.put("frames", current.spec().frames());
        info.put("columns", current.spec().columns());
        info.put("frametime_ms", current.spec().frametimeMs());
        info.put("start_nanos", current.startNanos());
        info.put("rect", current.rect().clone());
        return info;
    }

    // ---- early window side ---------------------------------------------------------------------------------------

    private static void installOnRenderThread(DisplayWindow window, byte[] png, String source) {
        if (active != null) {
            return;
        }
        Spec configured = spec;
        long handle = 0L;
        try {
            handle = field(DisplayWindow.class, "window").getLong(window);
            GLFW.glfwMakeContextCurrent(handle);

            int texture;
            int width;
            int height;
            ByteBuffer encoded = MemoryUtil.memAlloc(png.length);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                encoded.put(png).flip();
                IntBuffer w = stack.mallocInt(1);
                IntBuffer h = stack.mallocInt(1);
                IntBuffer channels = stack.mallocInt(1);
                ByteBuffer pixels = STBImage.stbi_load_from_memory(encoded, w, h, channels, 4);
                if (pixels == null) {
                    throw new IllegalArgumentException("not a readable image: " + STBImage.stbi_failure_reason());
                }
                try {
                    width = w.get(0);
                    height = h.get(0);
                    configured = resolveFrameSize(configured, width, height);
                    int maxSize = GL11C.glGetInteger(GL11C.GL_MAX_TEXTURE_SIZE);
                    if (width > maxSize || height > maxSize) {
                        throw new IllegalArgumentException(width + "x" + height + " exceeds the GPU's texture limit "
                                + maxSize + "; lay the frames out in more columns");
                    }
                    GL13C.glActiveTexture(GL13C.GL_TEXTURE0);
                    texture = GL11C.glGenTextures();
                    GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, texture);
                    GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR);
                    GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
                    GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL12C.GL_CLAMP_TO_EDGE);
                    GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL12C.GL_CLAMP_TO_EDGE);
                    GL11C.glPixelStorei(GL11C.GL_UNPACK_ALIGNMENT, 4);
                    GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA8, width, height, 0,
                            GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, pixels);
                    GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, 0);
                } finally {
                    STBImage.stbi_image_free(pixels);
                }
            } finally {
                MemoryUtil.memFree(encoded);
            }

            Object font = field(DisplayWindow.class, "font").get(window);
            int lineSpacing = field(font.getClass(), "lineSpacing").getInt(font);
            int descent = field(font.getClass(), "descent").getInt(font);
            float[] rect = new float[4];
            Spec shown = configured;
            Field globalAlpha = field(RenderElement.class, "globalAlpha");
            Active[] self = new Active[1];
            RenderElement element = newElement((bb, ctx) -> draw(self[0], bb, ctx, lineSpacing, descent, globalAlpha));
            Active installed = new Active(shown, png, texture, width, height, System.nanoTime(), element, rect);
            self[0] = installed;

            List<RenderElement> elements = elements(window);
            int anvil = findAnvil(elements);
            if (anvil >= 0) {
                elements.set(anvil, element);
            } else {
                elements.add(Math.min(elements.size(), anvilSlot(elements)), element);
            }
            active = installed;
            LOGGER.info("Early loading animation installed from {} ({}x{}, {} frames of {}x{}, {} ms each{})", source,
                    width, height, shown.frames(), shown.frameWidth(), shown.frameHeight(), shown.frametimeMs(),
                    anvil >= 0 ? "" : "; anvil not found, added alongside");
        } catch (Throwable t) {
            LOGGER.warn("Unable to install early loading animation from {}; keeping Forge's anvil", source, t);
        } finally {
            if (handle != 0L) {
                GLFW.glfwMakeContextCurrent(0L);
            }
        }
    }

    /** Fills in a missing frame size from the grid and checks that every frame fits in the image. */
    private static Spec resolveFrameSize(Spec s, int width, int height) {
        int frameWidth = s.frameWidth() > 0 ? s.frameWidth() : width / s.columns();
        int frameHeight = s.frameHeight() > 0 ? s.frameHeight() : height / s.rows();
        if (frameWidth < 1 || frameHeight < 1 || frameWidth * s.columns() > width || frameHeight * s.rows() > height) {
            throw new IllegalArgumentException(s.frames() + " frames in " + s.columns() + " columns of " + frameWidth
                    + "x" + frameHeight + " do not fit in a " + width + "x" + height + " image");
        }
        return new Spec(s.image(), frameWidth, frameHeight, s.frames(), s.columns(), s.frametimeMs(), s.scale());
    }

    /** Drawn where Forge draws the anvil: bottom right, its bottom edge one text line above the bottom. */
    private static void draw(Active a, SimpleBufferBuilder bb, RenderElement.DisplayContext ctx, int lineSpacing,
                             int descent, Field globalAlphaField) {
        if (a == null) {
            return;
        }
        Spec s = a.spec();
        float width = s.frameWidth() * s.scale() * ctx.scale();
        float height = s.frameHeight() * s.scale() * ctx.scale();
        float x1 = ctx.scaledWidth();
        float x0 = x1 - width;
        float y1 = ctx.scaledHeight() - descent - lineSpacing;
        float y0 = y1 - height;
        float[] rect = a.rect();
        rect[0] = x0;
        rect[1] = y0;
        rect[2] = x1;
        rect[3] = y1;

        int frame = a.frameAt(System.nanoTime());
        int column = frame % s.columns();
        int row = frame / s.columns();
        // Half a texel in from each edge so linear filtering never picks up the neighbouring frame.
        float u0 = (column * s.frameWidth() + 0.5F) / a.textureWidth();
        float u1 = ((column + 1) * s.frameWidth() - 0.5F) / a.textureWidth();
        float v0 = (row * s.frameHeight() + 0.5F) / a.textureHeight();
        float v1 = ((row + 1) * s.frameHeight() - 0.5F) / a.textureHeight();
        int alpha = 255;
        try {
            alpha = globalAlphaField.getInt(null) & 0xFF;
        } catch (IllegalAccessException ignored) {
        }

        ctx.elementShader().updateTextureUniform(0);
        ctx.elementShader().updateRenderTypeUniform(ElementShader.RenderType.TEXTURE);
        GL13C.glActiveTexture(GL13C.GL_TEXTURE0);
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, a.texture());
        bb.begin(SimpleBufferBuilder.Format.POS_TEX_COLOR, SimpleBufferBuilder.Mode.QUADS);
        QuadHelper.loadQuad(bb, x0, x1, y0, y1, u0, u1, v0, v1, alpha << 24 | 0xFFFFFF);
        bb.draw();
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, 0);
    }

    @FunctionalInterface
    private interface Painter {
        void paint(SimpleBufferBuilder bb, RenderElement.DisplayContext ctx);
    }

    /**
     * A RenderElement drawing with the given painter. Its Initializer and Renderer interfaces are package-private, so
     * they are implemented with proxies, which Java defines in Forge's package for that reason.
     */
    private static RenderElement newElement(Painter painter) throws ReflectiveOperationException {
        ClassLoader loader = RenderElement.class.getClassLoader();
        Class<?> rendererType = Class.forName(RenderElement.class.getName() + "$Renderer", false, loader);
        Class<?> initializerType = Class.forName(RenderElement.class.getName() + "$Initializer", false, loader);
        Object renderer = Proxy.newProxyInstance(loader, new Class<?>[]{rendererType}, handler(args -> {
            painter.paint((SimpleBufferBuilder) args[0], (RenderElement.DisplayContext) args[1]);
            return null;
        }, "accept"));
        Object initializer = Proxy.newProxyInstance(loader, new Class<?>[]{initializerType}, handler(args -> renderer, "get"));
        Constructor<RenderElement> constructor = RenderElement.class.getConstructor(initializerType);
        return constructor.newInstance(initializer);
    }

    private interface Call {
        Object call(Object[] args);
    }

    private static InvocationHandler handler(Call call, String methodName) {
        return (proxy, method, args) -> {
            if (method.getName().equals(methodName)) {
                return call.call(args);
            }
            return switch (method.getName()) {
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "VulkanMod early loading animation";
                default -> throw new UnsupportedOperationException(method.getName());
            };
        };
    }

    /**
     * The anvil element: its renderer is the lambda Forge's initializeTexture builds, which captures the texture
     * number (2 for the anvil, 3 squirrel, 4 "monag") and the image size.
     */
    private static int findAnvil(List<RenderElement> elements) {
        try {
            Field rendererField = field(RenderElement.class, "renderer");
            for (int i = 0; i < elements.size(); i++) {
                Object renderer = rendererField.get(elements.get(i));
                if (renderer == null || Proxy.isProxyClass(renderer.getClass())) continue;
                boolean anvilNumber = false;
                boolean imageSize = false;
                for (Field f : renderer.getClass().getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    if (f.getType() == int.class && f.getInt(renderer) == ANVIL_TEXTURE_NUMBER) anvilNumber = true;
                    if (f.getType() == int[].class) imageSize = true;
                }
                if (anvilNumber && imageSize) return i;
            }
        } catch (Throwable t) {
            LOGGER.debug("Unable to inspect early window elements", t);
        }
        return -1;
    }

    /** Where Forge puts the anvil: first, after the squirrel when that is shown (log, version, memory, bars follow). */
    private static int anvilSlot(List<RenderElement> elements) {
        return Math.max(0, elements.size() - 5);
    }

    @SuppressWarnings("unchecked")
    private static List<RenderElement> elements(DisplayWindow window) throws ReflectiveOperationException {
        return (List<RenderElement>) field(DisplayWindow.class, "elements").get(window);
    }

    private static ScheduledExecutorService renderScheduler(DisplayWindow window) throws ReflectiveOperationException {
        return (ScheduledExecutorService) field(DisplayWindow.class, "renderScheduler").get(window);
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** Forge's early window, unwrapping the provider wrapper newer Forge builds (47.4.2x) put around it. */
    private static DisplayWindow displayWindow() {
        try {
            Object provider = field(ImmediateWindowHandler.class, "provider").get(null);
            for (int depth = 0; depth < 4 && provider != null; depth++) {
                if (provider instanceof DisplayWindow window) {
                    return window;
                }
                Object inner = null;
                for (Field f : provider.getClass().getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && ImmediateWindowProvider.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        inner = f.get(provider);
                        break;
                    }
                }
                provider = inner;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.debug("Unable to find Forge's early loading window", e);
        }
        return null;
    }
}
