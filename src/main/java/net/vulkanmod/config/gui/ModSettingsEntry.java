package net.vulkanmod.config.gui;

import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.config.option.OptionPage;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/** One mod's group of pages on VulkanMod's settings screen: a header (icon and name) and its pages. */
public class ModSettingsEntry {
    public final FormattedText modName;
    @Nullable
    public final Supplier<ResourceLocation> iconSupplier;
    private final Supplier<List<OptionPage>> optionPageSupplier;
    @Nullable
    private final Runnable onApply;

    private ResourceLocation icon;
    private boolean iconLoaded;
    List<OptionPage> pages;

    public ModSettingsEntry(FormattedText modName, @Nullable Supplier<ResourceLocation> iconSupplier,
                            Supplier<List<OptionPage>> optionPageSupplier, @Nullable Runnable onApply) {
        this.modName = modName;
        this.iconSupplier = iconSupplier;
        this.optionPageSupplier = optionPageSupplier;
        this.onApply = onApply;
    }

    /** Builds fresh pages; called on every init of the screen, which rebuilds its widgets. */
    public List<OptionPage> initPages() {
        this.pages = this.optionPageSupplier.get();
        return this.pages;
    }

    public List<OptionPage> getPages() {
        return pages;
    }

    /** Null when the mod has no icon. */
    @Nullable
    public ResourceLocation getIcon() {
        if (!this.iconLoaded) {
            this.iconLoaded = true;
            this.icon = this.iconSupplier != null ? this.iconSupplier.get() : null;
        }

        return icon;
    }

    public void runOnApply() {
        if (onApply != null) {
            onApply.run();
        }
    }
}
