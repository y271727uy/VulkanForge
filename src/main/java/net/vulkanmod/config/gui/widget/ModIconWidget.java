package net.vulkanmod.config.gui.widget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.config.gui.ModLogos;
import net.vulkanmod.config.gui.render.GuiRenderer;
import org.jetbrains.annotations.Nullable;

/** The header of a mod's pages in VulkanMod's settings screen sidebar: its icon and name. */
public class ModIconWidget extends VAbstractWidget {
    private static final int ICON_SIZE = 20;

    private final FormattedText modName;
    @Nullable
    private final ResourceLocation icon;

    public ModIconWidget(FormattedText modName, @Nullable ResourceLocation icon, int x, int y, int width, int height) {
        this.setPosition(x, y, width, height);
        this.modName = modName;
        this.icon = icon;
        this.active = false;
    }

    @Override
    public void renderWidget(double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;
        int textX = this.x + 2;
        if (this.icon != null) {
            // Fit the logo in a square, keeping its proportions (mods' logos are often wide banners).
            float aspect = ModLogos.aspect(this.icon);
            int w = aspect >= 1 ? ICON_SIZE : Math.max(1, Math.round(ICON_SIZE * aspect));
            int h = aspect >= 1 ? Math.max(1, Math.round(ICON_SIZE / aspect)) : ICON_SIZE;
            int iconX = this.x + (ICON_SIZE - w) / 2;
            int iconY = this.y + (this.height - h) / 2;
            GuiRenderer.guiGraphics.blit(this.icon, iconX, iconY, 0f, 0f, w, h, w, h);
            textX = this.x + ICON_SIZE + 4;
        }
        int maxWidth = this.x + this.width - textX;
        FormattedText name = font.width(this.modName) > maxWidth
                ? FormattedText.composite(font.substrByWidth(this.modName, maxWidth - font.width("...")), FormattedText.of("..."))
                : this.modName;
        GuiRenderer.drawString(font, Language.getInstance().getVisualOrder(name), textX, this.y + (this.height - 8) / 2, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }
}
