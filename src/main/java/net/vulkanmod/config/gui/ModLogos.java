package net.vulkanmod.config.gui;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.vulkanmod.Initializer;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Mods' logos (the {@code logoFile} of mods.toml) as textures, for the mod headers of VulkanMod's settings screen. */
public final class ModLogos {
    private record Logo(@Nullable ResourceLocation texture, float aspect) {
    }

    private static final Map<String, Logo> LOGOS = new HashMap<>();
    private static final Map<ResourceLocation, Float> ASPECTS = new HashMap<>();

    private ModLogos() {
    }

    /** The mod's logo, loaded on first use (render thread); null when it has none. */
    @Nullable
    public static ResourceLocation logo(String modId) {
        return LOGOS.computeIfAbsent(modId, ModLogos::load).texture();
    }

    /** Width over height of a logo texture loaded here; 1 for any other texture. */
    public static float aspect(ResourceLocation texture) {
        return ASPECTS.getOrDefault(texture, 1.0f);
    }

    private static Logo load(String modId) {
        var container = ModList.get().getModContainerById(modId).orElse(null);
        if (container == null) return new Logo(null, 1.0f);
        var info = container.getModInfo();
        String file = info.getLogoFile().orElse(null);
        if (file == null || file.isBlank()) return new Logo(null, 1.0f);
        try {
            Path path = info.getOwningFile().getFile().findResource(file);
            if (!Files.isRegularFile(path)) return new Logo(null, 1.0f);
            NativeImage image;
            try (InputStream in = Files.newInputStream(path)) {
                image = NativeImage.read(in);
            }
            float aspect = image.getHeight() > 0 ? (float) image.getWidth() / image.getHeight() : 1.0f;
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("vulkanmod",
                    "mod_logo/" + modId.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_"));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
            ASPECTS.put(id, aspect);
            return new Logo(id, aspect);
        } catch (Exception e) {
            Initializer.LOGGER.warn("Could not load the logo of {}", modId, e);
            return new Logo(null, 1.0f);
        }
    }
}
