package net.vulkanmod.util;

import com.mojang.blaze3d.font.GlyphProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.providers.BitmapProvider;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.Initializer;
import net.vulkanmod.mixin.accessor.FontManagerAccessor;
import net.vulkanmod.mixin.accessor.MinecraftAccessor;

import java.io.IOException;
import java.util.List;
import java.util.Map;

public final class LoadingFontBootstrap {
    private static final int[][] ASCII_GRID = vulkanmod$asciiGrid();
    private static boolean warned;

    private LoadingFontBootstrap() {
    }

    public static boolean ensureDefaultFont(Minecraft minecraft) {
        Map<ResourceLocation, FontSet> fontSets = ((FontManagerAccessor)(Object)((MinecraftAccessor)minecraft).vulkanmod$getFontManager())
                .vulkanmod$getFontSets();

        if (fontSets.containsKey(Minecraft.DEFAULT_FONT)) {
            return true;
        }

        try {
            GlyphProvider provider = new BitmapProvider.Definition(
                    ResourceLocation.fromNamespaceAndPath("minecraft", "font/ascii.png"),
                    8,
                    7,
                    ASCII_GRID
            ).unpack().left().orElseThrow().load(minecraft.getResourceManager());

            FontSet fontSet = new FontSet(minecraft.getTextureManager(), Minecraft.DEFAULT_FONT);
            fontSet.reload(List.of(provider));
            fontSets.put(Minecraft.DEFAULT_FONT, fontSet);
            return true;
        } catch (IOException | RuntimeException exception) {
            if (!warned) {
                warned = true;
                Initializer.LOGGER.warn("Unable to bootstrap Minecraft default font for loading overlay", exception);
            }

            return false;
        }
    }

    private static int[][] vulkanmod$asciiGrid() {
        int[][] grid = new int[16][16];

        for (int row = 0; row < grid.length; ++row) {
            for (int column = 0; column < grid[row].length; ++column) {
                grid[row][column] = row * 16 + column;
            }
        }

        return grid;
    }
}
