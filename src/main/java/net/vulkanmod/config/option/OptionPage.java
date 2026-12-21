package net.vulkanmod.config.option;

import net.vulkanmod.config.gui.OptionBlock;
import net.vulkanmod.config.gui.VOptionList;

public class OptionPage {
    public final String name;
    OptionBlock[] optionBlocks;
    private VOptionList optionList;

    /** For a page that opens a screen of its own instead of listing options; null otherwise. */
    @org.jetbrains.annotations.Nullable
    private final java.util.function.Function<net.minecraft.client.gui.screens.Screen, net.minecraft.client.gui.screens.Screen> screenOpener;

    public OptionPage(String name, OptionBlock[] optionBlocks) {
        this.name = name;
        this.optionBlocks = optionBlocks;
        this.screenOpener = null;
    }

    private OptionPage(String name,
                       java.util.function.Function<net.minecraft.client.gui.screens.Screen, net.minecraft.client.gui.screens.Screen> screenOpener) {
        this.name = name;
        this.optionBlocks = new OptionBlock[0];
        this.screenOpener = screenOpener;
    }

    /**
     * A page whose button opens another screen (given the settings screen as its parent), like Embeddium's shader
     * pack tab. The opener may return null to stay.
     */
    public static OptionPage external(String name,
                                      java.util.function.Function<net.minecraft.client.gui.screens.Screen, net.minecraft.client.gui.screens.Screen> screenOpener) {
        return new OptionPage(name, java.util.Objects.requireNonNull(screenOpener));
    }

    /** The screen this page opens, or null for an ordinary page (or when the opener has none). */
    @org.jetbrains.annotations.Nullable
    public net.minecraft.client.gui.screens.Screen externalScreen(net.minecraft.client.gui.screens.Screen parent) {
        return this.screenOpener == null ? null : this.screenOpener.apply(parent);
    }

    public boolean isExternal() {
        return this.screenOpener != null;
    }

    public void createList(int x, int y, int width, int height, int itemHeight) {
        this.optionList = new VOptionList(x, y, width, height, itemHeight);
        this.optionList.addAll(optionBlocks);
    }

    public VOptionList getOptionList() {
        return this.optionList;
    }

    public boolean optionChanged() {
        boolean changed = false;
        for (var block : this.optionBlocks) {
            for (var option : block.options()) {
                if (option.isChanged())
                    changed = true;
            }
        }
        return changed;
    }

    public void applyOptionChanges() {
        for (var block : this.optionBlocks) {
            for (var option : block.options()) {
                if (option.isChanged()) {
                    option.apply();
                }
            }
        }
    }

    public void updateOptionStates() {
        for (var block : this.optionBlocks) {
            for (var option : block.options()) {
                option.updateActiveState();
            }
        }
    }
}
