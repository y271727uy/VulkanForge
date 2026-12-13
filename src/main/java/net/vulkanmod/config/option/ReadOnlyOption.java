package net.vulkanmod.config.option;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.vulkanmod.config.gui.render.GuiRenderer;
import net.vulkanmod.config.gui.widget.OptionWidget;

import java.util.function.Supplier;

public final class ReadOnlyOption extends Option<Component> {
    public ReadOnlyOption(Component name, Supplier<Component> value) {
        super(name, ignored -> {}, value, component -> component);
    }

    @Override
    public Component getDisplayedValue() {
        return currentValue();
    }

    @Override
    OptionWidget<?> createWidget() {
        return new OptionWidget<>(this, this.name) {
            @Override
            protected void renderControls(double mouseX, double mouseY) {
                var font = Minecraft.getInstance().font;
                Component value = this.getDisplayedValue();
                int x = this.x + this.width - 8 - font.width(value);
                int y = this.y + (this.height - 8) / 2;
                GuiRenderer.drawString(font, value, x, y, 0xFFA0A0A0);
            }

            @Override
            protected boolean isValidClickButton(int button) {
                return false;
            }

            @Override
            public void onClick(double mouseX, double mouseY) {}

            @Override
            public void onRelease(double mouseX, double mouseY) {}

            @Override
            protected void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {}
        };
    }
}
