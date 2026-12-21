package net.vulkanmod.config.gui;

import com.google.common.collect.Lists;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.integration.chloride.ChlorideCompat;
import net.vulkanmod.config.UpdateChecker;
import net.vulkanmod.config.gui.render.GuiRenderer;
import net.vulkanmod.config.gui.widget.ModIconWidget;
import net.vulkanmod.config.gui.widget.VAbstractWidget;
import net.vulkanmod.config.gui.widget.VButtonWidget;
import net.vulkanmod.config.option.OptionPage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.vulkan.util.ColorUtil;

import java.util.ArrayList;
import java.util.List;

public class VOptionScreen extends Screen {
    public final static int MARGIN = 20;
    public final static int RED = ColorUtil.ARGB.pack(0.3f, 0.0f, 0.0f, 0.8f);

    private final Screen parent;

    /** The mods whose pages this screen shows, VulkanMod first (see ModSettingsRegistry). */
    private final List<ModSettingsEntry> modSettingsEntries;
    private final List<OptionPage> optionPages;

    private int currentListIdx = 0;

    private int tooltipX;
    private int tooltipY;
    private int tooltipWidth;

    private VButtonWidget supportButton;

    private VButtonWidget doneButton;
    private VButtonWidget applyButton;

    private final List<VButtonWidget> pageButtons = Lists.newArrayList();
    private final List<ModIconWidget> iconWidgets = Lists.newArrayList();

    private static final int SIDEBAR_TOP = 4;
    private static final int PAGE_BUTTON_WIDTH = 80;
    private static final int PAGE_BUTTON_HEIGHT = 20;
    private static final int MOD_HEADER_HEIGHT = 28;
    private int sidebarScroll;
    private int sidebarHeight;
    private final List<VButtonWidget> buttons = Lists.newArrayList();

    public VOptionScreen(Component title, Screen parent) {
        super(title);
        this.parent = parent;

        this.optionPages = new ArrayList<>();
        this.modSettingsEntries = new ArrayList<>(ModSettingsRegistry.INSTANCE.getModEntries());
    }

    private void initOptionsPages() {
        this.optionPages.clear();

        for (var modPageSet : this.modSettingsEntries) {
            modPageSet.initPages();

            this.optionPages.addAll(modPageSet.getPages());
        }
    }

    @Override
    protected void init() {
        this.initOptionsPages();

        int top = 40;
        int bottom = 60;
        int itemHeight = 20;

        int leftMargin = MARGIN + 90;
        int listWidth = Math.min(this.width - leftMargin - MARGIN, 420);
        int listHeight = this.height - top - bottom;

        this.buildLists(leftMargin, top, listWidth, listHeight, itemHeight);

        int x = leftMargin + listWidth + 10;
        int width = this.width - x - 10;
        int y = 50;

        if (width < 200) {
            x = 100;
            width = listWidth;
            y = this.height - bottom + 10;
        }

        this.tooltipX = x;
        this.tooltipY = y;
        this.tooltipWidth = width;

        buildPage();

        this.applyButton.active = false;
    }

    private void buildLists(int left, int top, int listWidth, int listHeight, int itemHeight) {
        for (OptionPage page : this.optionPages) {
            page.createList(left, top, listWidth, listHeight, itemHeight);
            page.updateOptionStates();
        }
    }

    /** Mod headers and their page buttons, scrolled by {@link #sidebarScroll}. */
    private void addPageButtons(int x0, int y0, int width) {
        int x = x0;
        int y = y0 - this.sidebarScroll;
        int j = 0;
        for (var modEntry : this.modSettingsEntries) {
            var pages = modEntry.getPages();
            if (pages.isEmpty()) continue;

            ModIconWidget iconWidget = new ModIconWidget(modEntry.modName, modEntry.getIcon(), x, y, width, MOD_HEADER_HEIGHT);
            this.iconWidgets.add(iconWidget);
            y += MOD_HEADER_HEIGHT;

            for (OptionPage page : pages) {
                final int finalIdx = j;
                VButtonWidget widget = new VButtonWidget(x, y, width, PAGE_BUTTON_HEIGHT, Component.nullToEmpty(page.name), button -> this.setOptionList(finalIdx));
                this.buttons.add(widget);
                this.pageButtons.add(widget);
                this.addWidget(widget);

                y += PAGE_BUTTON_HEIGHT + 1;
                j++;
            }
        }
        this.sidebarHeight = y + this.sidebarScroll - y0;

        this.pageButtons.get(this.currentListIdx).setSelected(true);
    }

    private void buildPage() {
        this.buttons.clear();
        this.pageButtons.clear();
        this.iconWidgets.clear();
        this.clearWidgets();

        this.addPageButtons(MARGIN, SIDEBAR_TOP, PAGE_BUTTON_WIDTH);

        VOptionList currentList = this.optionPages.get(this.currentListIdx).getOptionList();
        this.addWidget(currentList);

        this.addButtons();
    }

    private void addButtons() {
        int rightMargin = 20;
        int buttonHeight = 20;
        int padding = 10;
        int buttonMargin = 5;
        int buttonWidth = minecraft.font.width(CommonComponents.GUI_DONE) + 2 * padding;
        int x0 = (this.width - buttonWidth - rightMargin);
        int y0 = this.height - buttonHeight - 7;

        this.doneButton = new VButtonWidget(
                x0, y0,
                buttonWidth, buttonHeight,
                CommonComponents.GUI_DONE,
                button -> this.minecraft.setScreen(this.parent)
        );

        buttonWidth = minecraft.font.width(Component.translatable("vulkanmod.options.buttons.apply")) + 2 * padding;
        x0 -= (buttonWidth + buttonMargin);
        this.applyButton = new VButtonWidget(
                x0, y0,
                buttonWidth, buttonHeight,
                Component.translatable("vulkanmod.options.buttons.apply"),
                button -> this.applyOptions()
        );

        buttonWidth = minecraft.font.width(Component.translatable("vulkanmod.options.buttons.kofi")) + 10;
        x0 = (this.width - buttonWidth - rightMargin);
        this.supportButton = new VButtonWidget(
                x0, 6,
                buttonWidth, buttonHeight,
                Component.translatable("vulkanmod.options.buttons.kofi"),
                button -> Util.getPlatform().openUri("https://ko-fi.com/xcollateral")
        );

        this.buttons.add(this.applyButton);
        this.buttons.add(this.doneButton);
        this.buttons.add(this.supportButton);

        this.addWidget(this.applyButton);
        this.addWidget(this.doneButton);
        this.addWidget(this.supportButton);

        // Right of the logo, which sits above the page buttons: lined up with the option list.
        int topLeftX = MARGIN + 90;
        // Chloride's settings designs: this screen is one of them; the button moves on to the next, as Chloride's does.
        Component design = ChlorideCompat.designButtonLabel();
        if (design != null) {
            var designButton = new VButtonWidget(topLeftX, 6, minecraft.font.width(design) + 10, buttonHeight, design,
                    button -> ChlorideCompat.nextDesign(this.parent));
            this.buttons.add(designButton);
            this.addWidget(designButton);
        }

        if (UpdateChecker.isUpdateAvailable()) {
            buttonWidth = minecraft.font.width(Component.translatable("vulkanmod.options.buttons.update_available")) + 10;
            var updateButton = new VButtonWidget(
                    x0 - buttonWidth - buttonMargin, 6,
                    buttonWidth, buttonHeight,
                    Component.translatable("vulkanmod.options.buttons.update_available").withStyle(ChatFormatting.UNDERLINE),
                    button -> Util.getPlatform().openUri("https://modrinth.com/mod/vulkanmod")
            );

            this.buttons.add(updateButton);
            this.addWidget(updateButton);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (GuiEventListener element : this.children()) {
            if (element.mouseClicked(mouseX, mouseY, button)) {
                this.setFocused(element);
                if (button == 0) {
                    this.setDragging(true);
                }

                this.updateState();
                return true;
            }
        }

        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.setDragging(false);
        this.updateState();
        return this.getChildAt(mouseX, mouseY)
                .filter(guiEventListener -> guiEventListener.mouseReleased(mouseX, mouseY, button))
                .isPresent();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollDelta) {
        VOptionList currentList = this.optionPages.get(this.currentListIdx).getOptionList();
        if (currentList.isMouseOver(mouseX, mouseY)) {
            return currentList.mouseScrolled(mouseX, mouseY, scrollDelta);
        }

        if (mouseX >= MARGIN && mouseX < MARGIN + PAGE_BUTTON_WIDTH) {
            int max = Math.max(0, this.sidebarHeight - (this.height - SIDEBAR_TOP * 2));
            int scroll = Math.max(0, Math.min(max, this.sidebarScroll - (int) (scrollDelta * 20)));
            if (scroll != this.sidebarScroll) {
                this.sidebarScroll = scroll;
                this.buildPage();
            }
            return true;
        }

        return super.mouseScrolled(mouseX, mouseY, scrollDelta);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float delta) {
        GuiRenderer.guiGraphics = guiGraphics;
        // Backend-neutral: under Vulkan RenderSystem.enableBlend is routed to VRenderSystem by RenderSystemMixin.
        RenderSystem.enableBlend();

        this.renderBackground(guiGraphics);

        VOptionList currentList = this.optionPages.get(this.currentListIdx).getOptionList();
        currentList.updateState(mouseX, mouseY);
        currentList.renderWidget(mouseX, mouseY);
        renderButtons(mouseX, mouseY);

        List<FormattedCharSequence> list = getHoveredButtonTooltip(currentList, mouseX, mouseY);
        if (list != null) {
            this.renderTooltip(list, this.tooltipX, this.tooltipY);
        }
    }

    public void renderButtons(int mouseX, int mouseY) {
        for (var widget : this.iconWidgets) {
            widget.render(mouseX, mouseY);
        }
        for (VButtonWidget button : buttons) {
            button.render(mouseX, mouseY);
        }
    }

    private void renderTooltip(List<FormattedCharSequence> list, int x, int y) {
        int padding = 3;
        int width = GuiRenderer.getMaxTextWidth(this.font, list);
        int height = list.size() * 10;
        float intensity = 0.05f;
        int color = ColorUtil.ARGB.pack(intensity, intensity, intensity, 0.6f);
        GuiRenderer.fill(x - padding, y - padding, x + width + padding, y + height + padding, color);

        color = RED;
        GuiRenderer.renderBorder(x - padding, y - padding, x + width + padding, y + height + padding, 1, color);

        int yOffset = 0;
        for (var text : list) {
            GuiRenderer.drawString(this.font, text, x, y + yOffset, 0xffffffff);
            yOffset += 10;
        }
    }

    private List<FormattedCharSequence> getHoveredButtonTooltip(VOptionList buttonList, int mouseX, int mouseY) {
        VAbstractWidget widget = buttonList.getHoveredWidget(mouseX, mouseY);
        if (widget != null) {
            var tooltip = widget.getTooltip();
            if (tooltip == null)
                return null;

            return this.font.split(tooltip, this.tooltipWidth);
        }
        return null;
    }

    private void updateState() {
        boolean modified = false;
        for (var page : this.optionPages) {
            modified |= page.optionChanged();
        }

        if (modified) {
            for (var page : this.optionPages) {
                page.optionChanged();
            }
        }

        this.applyButton.active = modified;
    }

    private void setOptionList(int i) {
        OptionPage page = this.optionPages.get(i);
        if (page.isExternal()) {
            Screen screen = page.externalScreen(this);
            if (screen != null) {
                this.minecraft.setScreen(screen);
            }
            return;
        }

        this.currentListIdx = i;

        this.buildPage();

        this.pageButtons.get(i).setSelected(true);
    }

    private void applyOptions() {
        List<OptionPage> pages = List.copyOf(this.optionPages);
        for (var page : pages) {
            page.applyOptionChanges();
            page.updateOptionStates();
        }

        for (var modEntry : this.modSettingsEntries) {
            modEntry.runOnApply();
        }
    }
}
