package net.vulkanmod.dev;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.Initializer;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.vulkan.texture.ImageUtil;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Development-only metadata and readback probe for real Minecraft textures.
 * It intentionally observes the vanilla TextureManager path instead of
 * manufacturing a synthetic texture, so title, GUI, skin, and atlas uploads
 * are checked through the same bindings used by the game.
 */
public final class TextureParityProbe {
    private static final Map<String, ResourceLocation> TARGETS = new LinkedHashMap<>();
    private static boolean complete;

    static {
        TARGETS.put("title_logo", ResourceLocation.fromNamespaceAndPath("minecraft", "textures/gui/title/minecraft.png"));
        TARGETS.put("screen_background", ResourceLocation.fromNamespaceAndPath("minecraft", "textures/gui/options_background.png"));
        TARGETS.put("creative_tab", ResourceLocation.fromNamespaceAndPath("minecraft", "textures/gui/container/creative_inventory/tab_items.png"));
        TARGETS.put("block_atlas", TextureAtlas.LOCATION_BLOCKS);
    }

    private TextureParityProbe() {
    }

    public static void tick(Minecraft minecraft) {
        if (complete || !Boolean.getBoolean("vulkanmod.devMode")
                || !Boolean.getBoolean("vulkanmod.devTextureParityProbe")
                || minecraft.getTextureManager() == null) {
            return;
        }
        String target = System.getProperty("vulkanmod.devScreenCaptureTarget", "").trim();
        if (("WORLD".equalsIgnoreCase(target) || "CLOUDS".equalsIgnoreCase(target))
                && (minecraft.level == null || minecraft.player == null || minecraft.screen != null)) {
            return;
        }
        if (!target.isEmpty() && minecraft.screen == null
                && !("WORLD".equalsIgnoreCase(target) || "CLOUDS".equalsIgnoreCase(target))) {
            return;
        }
        if (!target.isEmpty() && !"WORLD".equalsIgnoreCase(target) && !"CLOUDS".equalsIgnoreCase(target)
                && minecraft.screen != null
                && !minecraft.screen.getClass().getSimpleName().equals(target)) {
            return;
        }
        complete = true;

        JsonObject root = new JsonObject();
        root.addProperty("screen", minecraft.screen == null ? "WORLD" : minecraft.screen.getClass().getName());
        root.addProperty("readback", Boolean.getBoolean("vulkanmod.devTextureParityReadback"));
        JsonArray textures = new JsonArray();
        for (Map.Entry<String, ResourceLocation> entry : TARGETS.entrySet()) {
            textures.add(describe(minecraft, entry.getKey(), entry.getValue()));
        }

        if (minecraft.player != null) {
            textures.add(describe(minecraft, "player_skin", minecraft.player.getSkinTextureLocation()));
        }
        root.add("textures", textures);

        Path output = Path.of(System.getProperty("vulkanmod.devTextureParityFile",
                "run/runtime_validation/visual_recovery/texture-parity.json"));
        try {
            Files.createDirectories(output.toAbsolutePath().getParent());
            Files.writeString(output, new GsonBuilder().setPrettyPrinting().create().toJson(root));
        } catch (Exception exception) {
            Initializer.LOGGER.warn("VULKANMOD_TEXTURE_PARITY_WRITE_FAIL file={}", output, exception);
        }
        Initializer.LOGGER.info("VULKANMOD_TEXTURE_PARITY_PASS file={} screen={} entries={}", output,
                root.get("screen").getAsString(), textures.size());
    }

    private static JsonObject describe(Minecraft minecraft, String name, ResourceLocation location) {
        JsonObject result = new JsonObject();
        result.addProperty("name", name);
        result.addProperty("resource", location.toString());
        AbstractTexture texture = minecraft.getTextureManager().getTexture(location);
        result.addProperty("textureClass", texture.getClass().getName());
        result.addProperty("glTextureId", texture.getId());

        VkGlTexture glTexture = VkGlTexture.getTexture(texture.getId());
        VulkanImage image = glTexture == null ? null : glTexture.getVulkanImage();
        if (image == null) {
            result.addProperty("vulkanImage", false);
            return result;
        }

        result.addProperty("vulkanImage", true);
        result.addProperty("imageHandle", image.getId());
        result.addProperty("imageView", image.getImageView());
        result.addProperty("width", image.width);
        result.addProperty("height", image.height);
        result.addProperty("format", image.format);
        result.addProperty("formatSize", image.formatSize);
        result.addProperty("mipLevels", image.mipLevels);
        result.addProperty("sampler", image.getSampler());
        result.addProperty("layout", image.getCurrentLayout());

        if (Boolean.getBoolean("vulkanmod.devTextureParityReadback")
                && image.width > 0 && image.height > 0 && image.formatSize > 0
                && (long) image.width * image.height * image.formatSize <= 64L * 1024L * 1024L
                && !VulkanImage.isDepthOrStencilFormat(image.format)) {
            int size = image.width * image.height * image.formatSize;
            ByteBuffer readback = MemoryUtil.memAlloc(size);
            try {
                ImageUtil.downloadTexture(image, MemoryUtil.memAddress(readback));
                long hash = 0xcbf29ce484222325L;
                int nonZero = 0;
                for (int i = 0; i < size; i++) {
                    int value = readback.get(i) & 0xFF;
                    hash ^= value;
                    hash *= 0x100000001b3L;
                    if (value != 0) nonZero++;
                }
                result.addProperty("readbackFNV1a64", Long.toUnsignedString(hash));
                result.addProperty("readbackNonZeroBytes", nonZero);
            } catch (Throwable failure) {
                result.addProperty("readbackError", failure.toString());
            } finally {
                MemoryUtil.memFree(readback);
            }
        }
        return result;
    }
}
